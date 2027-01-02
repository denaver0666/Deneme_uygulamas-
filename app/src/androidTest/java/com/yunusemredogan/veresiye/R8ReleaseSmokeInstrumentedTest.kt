package com.yunusemredogan.veresiye

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.yunusemredogan.veresiye.data.backup.BackupFileManager
import com.yunusemredogan.veresiye.data.local.DatabaseOpenResult
import com.yunusemredogan.veresiye.data.local.LocalLedgerRepository
import com.yunusemredogan.veresiye.data.local.VeresiyeDatabaseProvider
import com.yunusemredogan.veresiye.data.notification.DueDebtCheckWorker
import com.yunusemredogan.veresiye.data.preferences.AppPreferencesRepository
import com.yunusemredogan.veresiye.data.security.AndroidKeystoreAesGcmCipher
import com.yunusemredogan.veresiye.data.security.DatabaseKeyManager
import com.yunusemredogan.veresiye.data.statement.StatementCacheCleaner
import com.yunusemredogan.veresiye.data.statement.StatementPdfGenerator
import com.yunusemredogan.veresiye.domain.backup.BackupCryptoResult
import com.yunusemredogan.veresiye.domain.csv.CsvCodec
import com.yunusemredogan.veresiye.domain.csv.CsvExporter
import com.yunusemredogan.veresiye.domain.csv.CsvImportAnalyzer
import com.yunusemredogan.veresiye.domain.csv.CsvResult
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.CustomerMutationResult
import com.yunusemredogan.veresiye.domain.model.EntryMutationResult
import com.yunusemredogan.veresiye.domain.model.GroupMutationResult
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.PaymentMethod
import com.yunusemredogan.veresiye.domain.statement.StatementCalculator
import com.yunusemredogan.veresiye.domain.statement.StatementPeriodType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore

/**
 * R8 kod/kaynak küçültme açık (`minifiedTest` — `release` ile birebir aynı ProGuard/R8 ayarları)
 * derleme üzerinde kritik üretim akışlarını doğrulayan uçtan uca enstrümante duman testi.
 *
 * Yalnızca üretim uygulamasının gerçek giriş noktalarını çağırır:
 * 1. Şifreli SQLCipher + Room v3 aç/yaz/oku ve kalıcı enum dönüştürücüleri
 * 2. Şifreli yedek dışa aktarma + geri yükleme (round-trip)
 * 3. CSV dışa aktarma + içe aktarma (round-trip)
 * 4. PDF ekstre üretimi + FileProvider URI çözümü
 * 5. MainActivity + DataStore uygulama kilidi aktif açılış akışı
 * 6. DueDebtCheckWorker WorkManager yansıma ile örnekleme ve yürütme
 */
@RunWith(AndroidJUnit4::class)
class R8ReleaseSmokeInstrumentedTest {

    private lateinit var context: Context
    private lateinit var keyDirPrimary: File
    private lateinit var keyDirCsvTarget: File
    private lateinit var backupDir: File

    private val primaryDbName = "veresiye_r8_smoke_primary.db"
    private val csvTargetDbName = "veresiye_r8_smoke_csv_target.db"
    private val primaryKeyAlias = "veresiye_r8_smoke_primary_key_v1"
    private val csvTargetKeyAlias = "veresiye_r8_smoke_csv_target_key_v1"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        keyDirPrimary = File(context.noBackupFilesDir, "r8_smoke_primary_keys")
        keyDirCsvTarget = File(context.noBackupFilesDir, "r8_smoke_csv_target_keys")
        backupDir = File(context.cacheDir, "r8_smoke_backups")
        cleanUpArtifacts()
        keyDirPrimary.mkdirs()
        keyDirCsvTarget.mkdirs()
        backupDir.mkdirs()
    }

    @After
    fun tearDown() {
        runBlocking {
            val prefs = AppPreferencesRepository(context)
            prefs.setAppLockEnabled(false)
            prefs.setDueNotificationsEnabled(false)
        }
        StatementCacheCleaner.clearAll(context)
        cleanUpArtifacts()
    }

    private fun cleanUpArtifacts() {
        listOf(primaryDbName, csvTargetDbName).forEach { dbName ->
            context.deleteDatabase(dbName)
            val dbFile = context.getDatabasePath(dbName)
            listOf(
                dbFile,
                File("${dbFile.path}-wal"),
                File("${dbFile.path}-shm"),
                File("${dbFile.path}-journal"),
            ).forEach { it.delete() }
        }
        keyDirPrimary.deleteRecursively()
        keyDirCsvTarget.deleteRecursively()
        backupDir.deleteRecursively()
        try {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            listOf(primaryKeyAlias, csvTargetKeyAlias).forEach { alias ->
                if (keyStore.containsAlias(alias)) {
                    keyStore.deleteEntry(alias)
                }
            }
        } catch (_: Exception) {
            // Test temizliği
        }
    }

    private fun openIsolatedRepository(
        dbName: String,
        keyDir: File,
        keyAlias: String,
    ): Pair<LocalLedgerRepository, () -> Unit> {
        val keyManager = DatabaseKeyManager(
            keyDirectory = keyDir,
            databaseFilesExist = { VeresiyeDatabaseProvider.hasAnyDatabaseFiles(context, dbName) },
            cipher = AndroidKeystoreAesGcmCipher(keyAlias = keyAlias),
        )
        val opened = VeresiyeDatabaseProvider.openEncryptedDatabase(
            context = context,
            databaseName = dbName,
            keyManager = keyManager,
        )
        assertTrue("R8 altında şifreli veritabanı açılmalıdır: $opened", opened is DatabaseOpenResult.Opened)
        val db = (opened as DatabaseOpenResult.Opened).database
        return LocalLedgerRepository(db) to { db.close() }
    }

    @Test
    fun r8Smoke_encryptedDbBackupCsvAndPdfWorkEndToEnd() = runTest {
        val baseDate = 1_700_000_000_000L
        val (repo, closePrimary) = openIsolatedRepository(primaryDbName, keyDirPrimary, primaryKeyAlias)
        val csvBytes: ByteArray
        try {
            // 1. Grup + Müşteri (COMPANY) + Borç + Tahsilat (CARD) — SQLCipher + Room v3 + Enum dönüştürücüleri
            val groupResult = repo.addGroup(name = "Toptancılar", nowMillis = baseDate)
            assertTrue("Grup eklenmelidir: $groupResult", groupResult is GroupMutationResult.Success)
            val groupId = (groupResult as GroupMutationResult.Success).groupId

            val customerResult = repo.addCustomer(
                name = "Yıldız Gıda",
                phone = "+90 532 111 22 33",
                accountType = AccountType.COMPANY,
                companyTitle = "Yıldız Gıda Ltd. Şti.",
                taxOffice = "Kadıköy",
                taxNumber = "1234567890",
                groupId = groupId,
                nowMillis = baseDate + 1_000L,
            )
            assertTrue("Müşteri eklenmelidir: $customerResult", customerResult is CustomerMutationResult.Success)
            val insertedCustomer = repo.observeCustomersWithBalance(includeArchived = true).first().single().customer
            val customerId = insertedCustomer.id

            assertTrue(
                repo.addDebt(
                    customerId = customerId,
                    amountKurus = 150_000L,
                    entryDateMillis = baseDate,
                    dueDateMillis = baseDate + 86_400_000L * 7,
                    note = "Toptan un faturası",
                    nowMillis = baseDate + 2_000L,
                ) is EntryMutationResult.Success,
            )
            assertTrue(
                repo.addPayment(
                    customerId = customerId,
                    amountKurus = 50_000L,
                    entryDateMillis = baseDate,
                    note = "Kısmi kart tahsilatı",
                    nowMillis = baseDate + 3_000L,
                    paymentMethod = PaymentMethod.CARD,
                ) is EntryMutationResult.Success,
            )

            val savedWithBalance = repo.observeCustomersWithBalance(includeArchived = true).first().single()
            assertEquals(100_000L, savedWithBalance.balanceKurus)
            val savedCustomer = savedWithBalance.customer
            assertEquals(AccountType.COMPANY, savedCustomer.accountType)
            assertEquals(groupId, savedCustomer.groupId)

            val savedEntries = repo.observeCustomerEntries(customerId).first()
            assertEquals(2, savedEntries.size)
            assertTrue(savedEntries.any { it.entryType == LedgerEntryType.DEBT })
            assertTrue(savedEntries.any { it.entryType == LedgerEntryType.PAYMENT && it.paymentMethod == PaymentMethod.CARD })

            // 2. Şifreli Yedek dışa aktarma + geri yükleme (round-trip)
            val originalSnapshot = repo.exportBackupSnapshot(
                exportedAtMillis = baseDate + 5_000L,
                appVersionName = BuildConfig.VERSION_NAME,
            )
            val backupFile = File(backupDir, "r8-smoke.veresiye").apply {
                assertTrue(createNewFile())
            }
            val backupUri = Uri.fromFile(backupFile).toString()
            val backupFileManager = BackupFileManager(context)
            val password = "R8TestSifre2027!".toCharArray()

            val writeResult = backupFileManager.writeAndVerifyEncryptedBackup(
                uriString = backupUri,
                payload = originalSnapshot,
                passwordChars = password.copyOf(),
            )
            assertTrue("Şifreli yedek yazılmalıdır: $writeResult", writeResult is BackupCryptoResult.Success)

            val readResult = backupFileManager.readAndValidateBackup(
                uriString = backupUri,
                passwordChars = password.copyOf(),
            )
            assertTrue("Şifreli yedek okunmalıdır: $readResult", readResult is BackupCryptoResult.Success)
            val validated = (readResult as BackupCryptoResult.Success).value
            repo.replaceAllDataFromBackup(validated.payload)

            val restoredSnapshot = repo.exportBackupSnapshot(
                exportedAtMillis = baseDate + 5_000L,
                appVersionName = BuildConfig.VERSION_NAME,
            )
            assertEquals(originalSnapshot, restoredSnapshot)

            // 3. PDF ekstre üretimi + FileProvider URI çözümü
            val statement = StatementCalculator.calculateStatement(
                customer = savedCustomer,
                entries = savedEntries,
                periodType = StatementPeriodType.ALL,
                generatedAtUtcMidnightMillis = baseDate,
                businessName = "Test Esnaf",
                customStartUtcMidnightMillis = null,
                customEndUtcMidnightMillis = null,
            )
            val pdfFile = StatementCacheCleaner.createFreshTempPdfFile(
                context = context,
                customerId = savedCustomer.id,
                nowMillis = baseDate,
            )
            FileOutputStream(pdfFile).use { out ->
                StatementPdfGenerator.writePdfToStream(statement, out)
            }
            assertTrue("PDF dosyası boş olmamalıdır", pdfFile.exists() && pdfFile.length() > 100L)
            val pdfHeader = pdfFile.inputStream().use { stream ->
                ByteArray(5).also { stream.read(it) }.decodeToString()
            }
            assertEquals("%PDF-", pdfHeader)

            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                pdfFile,
            )
            assertEquals("content", contentUri.scheme)

            // 4. CSV dışa aktarma hazırlığı
            val exportSnapshot = repo.readExportSnapshot()
            val groupNames = exportSnapshot.groups.associate { it.id to it.name }
            csvBytes = CsvExporter.exportCustomersCsv(
                customersWithBalance = exportSnapshot.customersWithBalance,
                groupNamesById = groupNames,
            )
            assertTrue("CSV çıktısı dolu olmalıdır", csvBytes.isNotEmpty())
        } finally {
            closePrimary()
        }

        // 4b. CSV boş hedef veritabanına içe aktarma (round-trip)
        val (targetRepo, closeTarget) = openIsolatedRepository(csvTargetDbName, keyDirCsvTarget, csvTargetKeyAlias)
        try {
            val parsed = (CsvCodec.parseCsvBytes(csvBytes) as CsvResult.Success).value
            val mapping = CsvImportAnalyzer.guessInitialMapping(parsed)
            val preview = (
                CsvImportAnalyzer.analyzeImport(
                    table = parsed,
                    mapping = mapping,
                    existingCustomers = targetRepo.getAllCustomersForDuplicateCheck(),
                    includeDuplicates = false,
                ) as CsvResult.Success
            ).value
            assertEquals(1, preview.importableCount)
            val importedCount = targetRepo.importCsvCustomersAtomic(
                candidates = preview.toImport,
                entryDateUtcMidnightMillis = baseDate,
                nowMillis = baseDate + 10_000L,
            )
            assertEquals(1, importedCount)
            val imported = targetRepo.observeCustomersWithBalance(includeArchived = true).first().single()
            assertEquals("Yıldız Gıda", imported.customer.name)
            assertEquals(100_000L, imported.balanceKurus)
        } finally {
            closeTarget()
        }
    }

    @Test
    fun r8Smoke_mainActivityLaunchesWithAppLockEnabled() {
        runBlocking {
            AppPreferencesRepository(context).setAppLockEnabled(true)
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            scenario.onActivity { activity ->
                assertTrue("MainActivity aktif olmalıdır", !activity.isFinishing && !activity.isDestroyed)
            }
        }
    }

    @Test
    fun r8Smoke_dueDebtCheckWorkerInstantiatesAndRuns() = runTest {
        val worker = TestListenableWorkerBuilder<DueDebtCheckWorker>(context).build()
        val result = worker.doWork()
        assertEquals(ListenableWorker.Result.success(), result)
    }
}
