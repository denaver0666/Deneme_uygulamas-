package com.yunusemredogan.veresiye

import android.Manifest
import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yunusemredogan.veresiye.data.backup.BackupDestinationCheckResult
import com.yunusemredogan.veresiye.data.csv.CsvFileManager
import com.yunusemredogan.veresiye.data.local.DatabaseOpenResult
import com.yunusemredogan.veresiye.data.local.LocalLedgerRepository
import com.yunusemredogan.veresiye.data.local.VeresiyeDatabaseProvider
import com.yunusemredogan.veresiye.data.preferences.AppPreferencesRepository
import com.yunusemredogan.veresiye.data.security.AndroidKeystoreAesGcmCipher
import com.yunusemredogan.veresiye.data.security.DatabaseKeyManager
import com.yunusemredogan.veresiye.domain.csv.CsvCodec
import com.yunusemredogan.veresiye.domain.csv.CsvExporter
import com.yunusemredogan.veresiye.domain.csv.CsvImportAnalyzer
import com.yunusemredogan.veresiye.domain.csv.CsvImportCandidate
import com.yunusemredogan.veresiye.domain.csv.CsvResult
import com.yunusemredogan.veresiye.domain.csv.CsvTransferError
import com.yunusemredogan.veresiye.domain.model.CustomerMutationResult
import com.yunusemredogan.veresiye.domain.model.EntryMutationResult
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore

/**
 * 6. Aşama emülatör testleri:
 * - Gerçek SQLCipher veritabanında dışa aktarılan müşteri listesinin boş deftere içe aktarıldığında
 *   ad, +90 telefon, baştaki normal tek tırnak ('Ali) ve bakiyeleri birebir koruduğu
 * - İçe aktarmanın yalnızca ekleme yaptığı, mevcut kayıtları değiştirmediği/silmediği
 * - İşlem ortasında hata olursa tek Room transaction geri alımıyla hiçbir satırın eklenmediği
 * - Gerçek CsvFileManager'ın dolu veya doğrulanamayan hedef dosyalara yazmadığı ve silmediği
 * - Ayarlar'dan CSV dosya seçicilerinin çökmeden açıldığı ve yeni izin eklenmediği
 */
@RunWith(AndroidJUnit4::class)
class CsvTransferInstrumentedTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var context: Context
    private lateinit var testKeyDirSource: File
    private lateinit var testKeyDirTarget: File
    private lateinit var testCsvDir: File
    private val sourceDbName = "veresiye_stage6_csv_source.db"
    private val targetDbName = "veresiye_stage6_csv_target.db"
    private val sourceKeyAlias = "veresiye_stage6_csv_source_key"
    private val targetKeyAlias = "veresiye_stage6_csv_target_key"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        testKeyDirSource = File(context.noBackupFilesDir, "stage6_source_keys")
        testKeyDirTarget = File(context.noBackupFilesDir, "stage6_target_keys")
        testCsvDir = File(context.cacheDir, "stage6_csv_files")
        cleanUp()
        testKeyDirSource.mkdirs()
        testKeyDirTarget.mkdirs()
        testCsvDir.mkdirs()

        val prefs = AppPreferencesRepository(context)
        runBlocking {
            prefs.setAppLockEnabled(false)
            prefs.setDueNotificationsEnabled(false)
        }
    }

    @After
    fun tearDown() {
        cleanUp()
    }

    private fun cleanUp() {
        VeresiyeDatabaseProvider.clearCachedInstanceForTesting()
        listOf(sourceDbName, targetDbName).forEach { name ->
            context.deleteDatabase(name)
            val dbFile = context.getDatabasePath(name)
            listOf(
                dbFile,
                File("${dbFile.path}-wal"),
                File("${dbFile.path}-shm"),
                File("${dbFile.path}-journal"),
            ).forEach { it.delete() }
        }
        testKeyDirSource.deleteRecursively()
        testKeyDirTarget.deleteRecursively()
        testCsvDir.deleteRecursively()
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            listOf(sourceKeyAlias, targetKeyAlias).forEach { alias ->
                if (ks.containsAlias(alias)) ks.deleteEntry(alias)
            }
        } catch (_: Exception) {
            // Test temizliği
        }
    }

    private fun openRepo(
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
        assertTrue("Şifreli veritabanı açılmalıdır: $opened", opened is DatabaseOpenResult.Opened)
        val db = (opened as DatabaseOpenResult.Opened).database
        return LocalLedgerRepository(db) to { db.close() }
    }

    @Test
    fun exportCustomersToCsv_andImportIntoEmptyEncryptedDb_matchesNamesPhonesAndBalancesExactly() = runTest {
        val baseDate = 1_700_000_000_000L
        val (sourceRepo, closeSource) = openRepo(sourceDbName, testKeyDirSource, sourceKeyAlias)
        val exportedBytes: ByteArray
        try {
            val c1 = (sourceRepo.addCustomer("Şükran Öztürk", "+90 532 123 45 67", baseDate) as CustomerMutationResult.Success).customerId
            val c2 = (sourceRepo.addCustomer("'Ali O'Connor", "+90 555 000 11 22", baseDate) as CustomerMutationResult.Success).customerId
            val c3 = (sourceRepo.addCustomer("Mehmet Sıfır", "0212 333 44 55", baseDate) as CustomerMutationResult.Success).customerId

            assertTrue(sourceRepo.addDebt(c1, 250_75L, baseDate, null, "Malzeme", baseDate) is EntryMutationResult.Success)
            assertTrue(sourceRepo.addPayment(c2, 80_25L, baseDate, "Peşin avans", baseDate) is EntryMutationResult.Success)

            val snapshot = sourceRepo.readExportSnapshot()
            exportedBytes = CsvExporter.exportCustomersCsv(snapshot.customersWithBalance)
        } finally {
            closeSource()
        }

        // Boş hedef veritabanına içe aktar
        val (targetRepo, closeTarget) = openRepo(targetDbName, testKeyDirTarget, targetKeyAlias)
        try {
            val parsed = (CsvCodec.parseCsvBytes(exportedBytes) as CsvResult.Success).value
            val mapping = CsvImportAnalyzer.guessInitialMapping(parsed)
            val preview = (
                CsvImportAnalyzer.analyzeImport(
                    table = parsed,
                    mapping = mapping,
                    existingCustomers = targetRepo.getAllCustomersForDuplicateCheck(),
                    includeDuplicates = false,
                ) as CsvResult.Success
            ).value

            assertEquals(3, preview.importableCount)
            val inserted = targetRepo.importCsvCustomersAtomic(
                candidates = preview.toImport,
                entryDateUtcMidnightMillis = baseDate,
                nowMillis = baseDate + 1_000L,
            )
            assertEquals(3, inserted)

            val importedCustomers = targetRepo.observeCustomersWithBalance(includeArchived = true).first()
            val byName = importedCustomers.associateBy { it.customer.name }

            assertEquals("+90 532 123 45 67", byName["Şükran Öztürk"]?.customer?.phone)
            assertEquals(250_75L, byName["Şükran Öztürk"]?.balanceKurus)
            val c1Entries = targetRepo.observeCustomerEntries(byName["Şükran Öztürk"]!!.customer.id).first()
            assertEquals(1, c1Entries.size)
            assertEquals(LedgerEntryType.DEBT, c1Entries.single().entryType)
            assertEquals(CsvImportAnalyzer.DEVIR_NOTE, c1Entries.single().note)

            assertEquals("+90 555 000 11 22", byName["'Ali O'Connor"]?.customer?.phone)
            assertEquals(-80_25L, byName["'Ali O'Connor"]?.balanceKurus)
            val c2Entries = targetRepo.observeCustomerEntries(byName["'Ali O'Connor"]!!.customer.id).first()
            assertEquals(1, c2Entries.size)
            assertEquals(LedgerEntryType.PAYMENT, c2Entries.single().entryType)
            assertEquals(CsvImportAnalyzer.DEVIR_NOTE, c2Entries.single().note)

            assertEquals("0212 333 44 55", byName["Mehmet Sıfır"]?.customer?.phone)
            assertEquals(0L, byName["Mehmet Sıfır"]?.balanceKurus)
            val c3Entries = targetRepo.observeCustomerEntries(byName["Mehmet Sıfır"]!!.customer.id).first()
            assertTrue("Sıfır bakiyeli müşteri için hareket açılmamalıdır", c3Entries.isEmpty())
        } finally {
            closeTarget()
        }
    }

    @Test
    fun csvImport_isAppendOnly_andRollsBackCompletelyOnMidTransactionFailure() = runTest {
        val baseDate = 1_700_000_000_000L
        val (repo, closeDb) = openRepo(sourceDbName, testKeyDirSource, sourceKeyAlias)
        try {
            val existingId = (repo.addCustomer("Mevcut Müşteri", "0532 000 00 00", baseDate) as CustomerMutationResult.Success).customerId
            assertTrue(repo.addDebt(existingId, 100_00L, baseDate, null, "Eski borç", baseDate) is EntryMutationResult.Success)

            val candidates = listOf(
                CsvImportCandidate(2, "Yeni Bir", "0533 111 11 11", 50_00L),
                CsvImportCandidate(3, "Yeni İki", null, -20_00L),
            )

            try {
                repo.importCsvCustomersAtomicInternal(
                    candidates = candidates,
                    entryDateUtcMidnightMillis = baseDate,
                    nowMillis = baseDate + 500L,
                    beforeCommitHook = { throw IllegalStateException("Simüle edilen transaction hatası") },
                )
                fail("beforeCommitHook hatası fırlatılmalıdır")
            } catch (_: IllegalStateException) {
                // Beklenen rollback
            }

            // Rollback sonrası tek müşteri ve tek hareket aynen kalmalı
            val countsAfterRollback = repo.getCurrentRecordCountsForCsv()
            assertEquals(1, countsAfterRollback.customerCount)
            assertEquals(1, countsAfterRollback.entryCount)
            assertEquals(100_00L, repo.getCustomerBalanceKurus(existingId))

            // Başarılı içe aktarma mevcut kayda dokunmadan yalnızca yeni kayıtları eklemeli
            val added = repo.importCsvCustomersAtomic(candidates, baseDate, baseDate + 1_000L)
            assertEquals(2, added)
            val countsAfterSuccess = repo.getCurrentRecordCountsForCsv()
            assertEquals(3, countsAfterSuccess.customerCount)
            assertEquals(3, countsAfterSuccess.entryCount)
            assertEquals(100_00L, repo.getCustomerBalanceKurus(existingId))
        } finally {
            closeDb()
        }
    }

    @Test
    fun csvFileManager_neverOverwritesOrDeletesNonEmptyOrUnverifiableFiles() {
        val manager = CsvFileManager(context)
        val nonEmptyFile = File(testCsvDir, "existing_important.csv").apply {
            writeText("mevcut-veri")
        }
        val uriString = Uri.fromFile(nonEmptyFile).toString()

        assertEquals(
            BackupDestinationCheckResult.NonEmptyExistingFile,
            manager.checkDestinationIsEmpty(uriString),
        )
        assertEquals(
            CsvResult.Failure(CsvTransferError.ExistingFileNotEmpty),
            manager.writeCsvBytes(uriString, CsvExporter.exportImportTemplateCsv()),
        )
        assertTrue(nonEmptyFile.exists())
        assertEquals("mevcut-veri", nonEmptyFile.readText())

        // Doğrulanamayan URI
        assertEquals(
            BackupDestinationCheckResult.Unverifiable,
            manager.checkDestinationIsEmpty("content://nonexistent.authority/doc/99"),
        )
        assertEquals(
            CsvResult.Failure(CsvTransferError.DestinationUnverifiable),
            manager.writeCsvBytes("content://nonexistent.authority/doc/99", CsvExporter.exportImportTemplateCsv()),
        )
    }

    @Test
    fun settings_csvPickersLaunchWithoutCrashing_andManifestHasNoStorageOrInternetPermissions() {
        // Birleştirilmiş manifest kontrolü: depolama veya INTERNET izni eklenmemeli
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val requested = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertFalse(Manifest.permission.INTERNET in requested)
        assertFalse(Manifest.permission.READ_EXTERNAL_STORAGE in requested)
        assertFalse(Manifest.permission.WRITE_EXTERNAL_STORAGE in requested)

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val cancelledResult = Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)

        val createDocFilter = IntentFilter(Intent.ACTION_CREATE_DOCUMENT).apply {
            addDataType("*/*")
        }
        val createDocMonitor = instrumentation.addMonitor(createDocFilter, cancelledResult, true)
        val openDocFilter = IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply {
            addDataType("*/*")
        }
        val openDocMonitor = instrumentation.addMonitor(openDocFilter, cancelledResult, true)

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            composeRule.waitUntil(timeoutMillis = 20_000L) {
                composeRule.onAllNodesWithTag("main_menu_button")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeRule.onNodeWithTag("main_menu_button").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag("drawer_item_settings")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeRule.onNodeWithTag("drawer_item_settings").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag("settings_tab_content")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }

            // 1. Örnek boş şablon -> doğrudan ACTION_CREATE_DOCUMENT açılmalı
            composeRule.onNodeWithTag("settings_tab_content")
                .performScrollToNode(hasTestTag("settings_csv_template_button"))
            composeRule.onNodeWithTag("settings_csv_template_button").performClick()
            composeRule.waitForIdle()
            assertEquals(1, createDocMonitor.hits)

            // 2. Müşteri listesi dışa aktarma -> şifresiz uyarı penceresi -> onay -> ACTION_CREATE_DOCUMENT
            composeRule.onNodeWithTag("settings_tab_content")
                .performScrollToNode(hasTestTag("settings_csv_export_customers_button"))
            composeRule.onNodeWithTag("settings_csv_export_customers_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                composeRule.onAllNodesWithTag("csv_export_warning_confirm_button")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeRule.onNodeWithTag("csv_export_warning_confirm_button").performClick()
            composeRule.waitForIdle()
            assertEquals(2, createDocMonitor.hits)

            // 3. Müşteri içe aktarma -> yetki uyarısı -> dosya seç -> ACTION_OPEN_DOCUMENT
            composeRule.onNodeWithTag("settings_tab_content")
                .performScrollToNode(hasTestTag("settings_csv_import_button"))
            composeRule.onNodeWithTag("settings_csv_import_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                composeRule.onAllNodesWithTag("csv_import_choose_file_button")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeRule.onNodeWithTag("csv_import_choose_file_button").performClick()
            composeRule.waitForIdle()
            assertEquals(1, openDocMonitor.hits)
        } finally {
            instrumentation.removeMonitor(createDocMonitor)
            instrumentation.removeMonitor(openDocMonitor)
            scenario.close()
        }
    }
}
