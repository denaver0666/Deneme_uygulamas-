package com.yunusemredogan.veresiye

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yunusemredogan.veresiye.data.backup.BackupDestinationCheckResult
import com.yunusemredogan.veresiye.data.backup.BackupFileManager
import com.yunusemredogan.veresiye.data.local.DatabaseOpenResult
import com.yunusemredogan.veresiye.data.local.LocalLedgerRepository
import com.yunusemredogan.veresiye.data.local.VeresiyeDatabaseProvider
import com.yunusemredogan.veresiye.data.security.AndroidKeystoreAesGcmCipher
import com.yunusemredogan.veresiye.data.security.DatabaseKeyManager
import com.yunusemredogan.veresiye.domain.backup.BackupCryptoResult
import com.yunusemredogan.veresiye.domain.backup.BackupError
import com.yunusemredogan.veresiye.domain.backup.EncryptedBackupCrypto
import com.yunusemredogan.veresiye.domain.backup.Pbkdf2Sha256KeyDeriver
import com.yunusemredogan.veresiye.domain.model.ArchiveCustomerResult
import com.yunusemredogan.veresiye.domain.model.CustomerMutationResult
import com.yunusemredogan.veresiye.domain.model.EntryMutationResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore

/**
 * 5. Aşama emülatör testleri:
 * - Gerçek SQLCipher + Keystore veritabanında tam yedek alma, geri okuma doğrulama ve geri yükleme
 * - Bakiyeler, arşivli müşteriler, para iadeleri ve iptal bağlantılarının birebir korunması
 * - Yanlış şifre ve bozuk dosyada mevcut veritabanına dokunulmaması
 * - Yarıda kalan (hata fırlatan) geri yükleme işleminde transaction rollback ile eski verinin %100 korunması
 * - Cihazda platform PBKDF2 ile saf HmacSHA256 (Android 7 yolu) birebir anahtar eşitliği
 * - Birleştirilmiş manifestte depolama veya INTERNET izni bulunmaması
 */
@RunWith(AndroidJUnit4::class)
class BackupRestoreInstrumentedTest {

    private lateinit var context: Context
    private lateinit var testKeyDir: File
    private lateinit var testBackupDir: File
    private val testDbName = "veresiye_stage5_backup_test.db"
    private val testKeyAlias = "veresiye_stage5_backup_key_v1"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        testKeyDir = File(context.noBackupFilesDir, "stage5_test_keys")
        testBackupDir = File(context.cacheDir, "stage5_test_backups")
        cleanUp()
        testKeyDir.mkdirs()
        testBackupDir.mkdirs()
    }

    @After
    fun tearDown() {
        cleanUp()
    }

    private fun cleanUp() {
        VeresiyeDatabaseProvider.clearCachedInstanceForTesting()
        context.deleteDatabase(testDbName)
        val dbFile = context.getDatabasePath(testDbName)
        listOf(
            dbFile,
            File("${dbFile.path}-wal"),
            File("${dbFile.path}-shm"),
            File("${dbFile.path}-journal"),
        ).forEach { it.delete() }
        testKeyDir.deleteRecursively()
        testBackupDir.deleteRecursively()
        try {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (keyStore.containsAlias(testKeyAlias)) {
                keyStore.deleteEntry(testKeyAlias)
            }
        } catch (_: Exception) {
            // Test temizliği
        }
    }

    private fun openTestRepository(): Pair<LocalLedgerRepository, () -> Unit> {
        val keyManager = DatabaseKeyManager(
            keyDirectory = testKeyDir,
            databaseFilesExist = { VeresiyeDatabaseProvider.hasAnyDatabaseFiles(context, testDbName) },
            cipher = AndroidKeystoreAesGcmCipher(keyAlias = testKeyAlias),
        )
        val opened = VeresiyeDatabaseProvider.openEncryptedDatabase(
            context = context,
            databaseName = testDbName,
            keyManager = keyManager,
        )
        assertTrue("Şifreli veritabanı açılmalıdır: $opened", opened is DatabaseOpenResult.Opened)
        val db = (opened as DatabaseOpenResult.Opened).database
        return LocalLedgerRepository(db) to { db.close() }
    }

    @Test
    fun encryptedBackupAndRestore_preservesCustomersBalancesAndReversalLinksExactly() = runTest {
        val (repo, closeDb) = openTestRepository()
        try {
            val baseDate = 1_700_000_000_000L

            // 1. Zengin veri kümesi oluştur (özel karakterli ad/not, aktif + arşivli müşteri, borç, tahsilat, iade, iptal)
            val aliId = (
                repo.addCustomer(
                    name = "Ali \"Bakkal\" Şahin 🏪",
                    phone = "0532 000 11 22",
                    nowMillis = baseDate,
                ) as CustomerMutationResult.Success
                ).customerId

            val veliId = (
                repo.addCustomer(
                    name = "Veli Öztürk (Arşiv)",
                    phone = null,
                    nowMillis = baseDate + 1_000L,
                ) as CustomerMutationResult.Success
                ).customerId

            val aliDebt1 = (
                repo.addDebt(
                    customerId = aliId,
                    amountKurus = 25_050L,
                    entryDateMillis = baseDate,
                    dueDateMillis = baseDate + 86_400_000L * 5,
                    note = "Un, şeker\n2. satır \"not\" \\ fiş 🧾",
                    nowMillis = baseDate + 2_000L,
                ) as EntryMutationResult.Success
                ).entryId

            val aliPay1 = (
                repo.addPayment(
                    customerId = aliId,
                    amountKurus = 30_050L,
                    entryDateMillis = baseDate,
                    note = "Fazla ödeme",
                    nowMillis = baseDate + 3_000L,
                ) as EntryMutationResult.Success
                ).entryId

            // 50 TL alacağın 20 TL'sini iade et -> bakiye -30 TL
            assertTrue(
                repo.addRefund(
                    customerId = aliId,
                    amountKurus = 2_000L,
                    entryDateMillis = baseDate,
                    note = "Elden nakit",
                    nowMillis = baseDate + 4_000L,
                ) is EntryMutationResult.Success,
            )

            // aliPay1 kaydını iptal et -> yeni bakiye 25_050 + 2_000 = 27_050 kuruş
            val reversalId = (
                repo.reverseEntry(
                    entryId = aliPay1,
                    reasonNote = "Hatalı tahsilat iptali",
                    nowMillis = baseDate + 5_000L,
                ) as EntryMutationResult.Success
                ).entryId

            // Arşivli müşteri: borç + tam tahsilat -> bakiye 0 -> arşivle
            assertTrue(
                repo.addDebt(veliId, 10_000L, baseDate, note = "Eski borç", nowMillis = baseDate + 6_000L)
                    is EntryMutationResult.Success,
            )
            assertTrue(
                repo.addPayment(veliId, 10_000L, baseDate, note = "Tam ödeme", nowMillis = baseDate + 7_000L)
                    is EntryMutationResult.Success,
            )
            assertEquals(ArchiveCustomerResult.Archived, repo.archiveCustomer(veliId, nowMillis = baseDate + 8_000L))

            val originalSnapshot = repo.exportBackupSnapshot(
                exportedAtMillis = baseDate + 10_000L,
                appVersionName = "1.0",
            )
            val originalAliBalance = repo.getCustomerBalanceKurus(aliId)
            val originalTotalReceivable = repo.observeActiveTotalReceivableKurus().first()
            assertEquals(27_050L, originalAliBalance)
            assertEquals(27_050L, originalTotalReceivable)

            // 2. SAF CreateDocument gibi 0 bayt boş dosya oluştur, şifreli yedeği yaz ve geri okuma doğrulamasını geç
            val backupFile = File(testBackupDir, "test-yedek.veresiye").apply {
                assertTrue(createNewFile())
            }
            val backupUri = Uri.fromFile(backupFile).toString()
            val fileManager = BackupFileManager(context)
            assertEquals(
                BackupDestinationCheckResult.ConfirmedEmpty,
                fileManager.checkDestinationIsEmpty(backupUri),
            )
            val password = "EsnafŞifre2026!".toCharArray()

            val writeResult = fileManager.writeAndVerifyEncryptedBackup(
                uriString = backupUri,
                payload = originalSnapshot,
                passwordChars = password.copyOf(),
            )
            assertTrue("Yedek yazma ve geri okuma doğrulaması başarılı olmalıdır: $writeResult", writeResult is BackupCryptoResult.Success)
            assertTrue(backupFile.exists())

            // 3. Mevcut veritabanını tamamen farklı verilerle değiştir
            val tempCustomerId = (
                repo.addCustomer("Geçici Müşteri", "0555", nowMillis = baseDate + 20_000L)
                    as CustomerMutationResult.Success
                ).customerId
            repo.addDebt(tempCustomerId, 999_900L, baseDate, note = "Silinecek", nowMillis = baseDate + 21_000L)
            assertEquals(3, repo.getCurrentRecordCounts().customerCount)

            // 4. Yanlış şifre ve bozuk dosya mevcut veritabanına HİÇ dokunmamalı
            val wrongPassRead = fileManager.readAndValidateBackup(backupUri, "YanlisSifre999".toCharArray())
            assertEquals(BackupCryptoResult.Failure(BackupError.InvalidPasswordOrCorrupted), wrongPassRead)
            assertEquals(3, repo.getCurrentRecordCounts().customerCount)

            val corruptFile = File(testBackupDir, "corrupt.veresiye").apply {
                writeBytes(backupFile.readBytes().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0x55).toByte() })
            }
            val corruptRead = fileManager.readAndValidateBackup(
                Uri.fromFile(corruptFile).toString(),
                password.copyOf(),
            )
            assertEquals(BackupCryptoResult.Failure(BackupError.InvalidPasswordOrCorrupted), corruptRead)
            assertEquals(3, repo.getCurrentRecordCounts().customerCount)

            // 5. Doğru şifreyle çöz ve atomik olarak geri yükle
            val validRead = fileManager.readAndValidateBackup(backupUri, password.copyOf())
            assertTrue("Doğru şifreyle çözümleme başarılı olmalıdır: $validRead", validRead is BackupCryptoResult.Success)
            val validatedBackup = (validRead as BackupCryptoResult.Success).value

            repo.replaceAllDataFromBackup(validatedBackup.payload)

            // 6. Geri yüklenen veriler orijinal anlık görüntüyle %100 aynı olmalı
            val restoredSnapshot = repo.exportBackupSnapshot(
                exportedAtMillis = baseDate + 10_000L,
                appVersionName = "1.0",
            )
            assertEquals(originalSnapshot, restoredSnapshot)
            assertEquals(originalAliBalance, repo.getCustomerBalanceKurus(aliId))
            assertEquals(0L, repo.getCustomerBalanceKurus(veliId))
            assertEquals(originalTotalReceivable, repo.observeActiveTotalReceivableKurus().first())

            val restoredAliEntries = repo.observeCustomerEntries(aliId).first()
            val restoredReversal = restoredAliEntries.first { it.id == reversalId }
            assertEquals(aliPay1, restoredReversal.reversesEntryId)
            assertEquals(aliDebt1, restoredAliEntries.first { it.id == aliDebt1 }.id)
        } finally {
            closeDb()
        }
    }

    @Test
    fun restore_interruptedMidTransaction_rollsBackAndPreservesOldDataCompletely() = runTest {
        val (repo, closeDb) = openTestRepository()
        try {
            val baseDate = 1_700_000_000_000L

            // Mevcut (eski) veriler
            val oldCustomerId = (
                repo.addCustomer("Eski Müşteri Hasan", "0500 111 22 33", nowMillis = baseDate)
                    as CustomerMutationResult.Success
                ).customerId
            val oldDebtId = (
                repo.addDebt(oldCustomerId, 45_000L, baseDate, note = "Korunacak borç", nowMillis = baseDate + 1_000L)
                    as EntryMutationResult.Success
                ).entryId
            val oldReversalId = (
                repo.reverseEntry(oldDebtId, reasonNote = "Eski iptal", nowMillis = baseDate + 2_000L)
                    as EntryMutationResult.Success
                ).entryId
            val oldNewDebtId = (
                repo.addDebt(oldCustomerId, 12_500L, baseDate, note = "Güncel borç", nowMillis = baseDate + 3_000L)
                    as EntryMutationResult.Success
                ).entryId

            val beforeFailureSnapshot = repo.exportBackupSnapshot(baseDate + 4_000L, "1.0")

            // Geri yüklenecek farklı bir geçerli yedek oluştur
            val incomingPayload = beforeFailureSnapshot.copy(
                customers = listOf(
                    beforeFailureSnapshot.customers.first().copy(
                        id = 500L,
                        name = "Yeni Müşteri (Yarıda Kalacak)",
                    ),
                ),
                ledgerEntries = emptyList(),
            )

            // Silme + ekleme tamamlandıktan hemen sonra commit öncesi hata fırlat -> rollback olmalı
            try {
                repo.replaceAllDataFromBackupInternal(
                    payload = incomingPayload,
                    beforeCommitHook = {
                        throw IllegalStateException("Simüle edilmiş yazma kesintisi")
                    },
                )
                fail("Kesinti hatası fırlatılmalıydı")
            } catch (_: IllegalStateException) {
                // Beklenen kesinti
            }

            // Eski verilerin tamamı (müşteri, 3 hareket, iptal bağlantısı ve bakiye) aynen korunmuş olmalı!
            val afterFailureSnapshot = repo.exportBackupSnapshot(baseDate + 4_000L, "1.0")
            assertEquals(beforeFailureSnapshot, afterFailureSnapshot)
            assertEquals(12_500L, repo.getCustomerBalanceKurus(oldCustomerId))
            val entries = repo.observeCustomerEntries(oldCustomerId).first()
            assertEquals(3, entries.size)
            assertEquals(oldDebtId, entries.first { it.id == oldReversalId }.reversesEntryId)
            assertTrue(entries.any { it.id == oldNewDebtId })
        } finally {
            closeDb()
        }
    }

    @Test
    fun pbkdf2Sha256_platformAndPureHmacFallbackMatchOnDevice() {
        val password = "TürkçeŞifre2026!ğüşıöç".toCharArray()
        val salt = "0123456789abcdef".toByteArray(StandardCharsets.UTF_8)

        val pureKey = Pbkdf2Sha256KeyDeriver.deriveKeyPureHmacSha256(
            passwordChars = password,
            salt = salt,
            iterations = 1_000,
            keyLengthBytes = 32,
        )
        val platformKey = Pbkdf2Sha256KeyDeriver.deriveKeyPlatformOrNull(
            passwordChars = password,
            salt = salt,
            iterations = 1_000,
            keyLengthBytes = 32,
        )
        if (platformKey != null) {
            assertArrayEquals(pureKey, platformKey)
        }
        val activeKey = Pbkdf2Sha256KeyDeriver.deriveKey(
            passwordChars = password,
            salt = salt,
            iterations = 1_000,
            keyLengthBytes = 32,
        )
        assertArrayEquals(pureKey, activeKey)
    }

    @Test
    fun mergedManifest_stillHasNoStorageOrInternetPermissions() {
        @Suppress("DEPRECATION")
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val requested = packageInfo.requestedPermissions?.toSet().orEmpty()

        assertFalse("INTERNET izni kesinlikle bulunmamalıdır", requested.contains(Manifest.permission.INTERNET))
        assertFalse(
            "READ_EXTERNAL_STORAGE izni eklenmemelidir (SAF kullanılır)",
            requested.contains(Manifest.permission.READ_EXTERNAL_STORAGE),
        )
        assertFalse(
            "WRITE_EXTERNAL_STORAGE izni eklenmemelidir (SAF kullanılır)",
            requested.contains(Manifest.permission.WRITE_EXTERNAL_STORAGE),
        )
        assertFalse(
            "READ_MEDIA_IMAGES izni eklenmemelidir",
            requested.contains("android.permission.READ_MEDIA_IMAGES"),
        )
        assertFalse(
            "ACCESS_NETWORK_STATE izni eklenmemelidir",
            requested.contains(Manifest.permission.ACCESS_NETWORK_STATE),
        )
    }

    @Test
    fun backupFileManager_refusesToOverwriteNonEmptyOrUnverifiableFiles() = runTest {
        val (repo, closeDb) = openTestRepository()
        try {
            val payload = repo.exportBackupSnapshot(
                exportedAtMillis = 1_700_000_000_000L,
                appVersionName = "1.0",
            )
            val fileManager = BackupFileManager(context)

            // 1. Dolu (var olan) dosya -> NonEmptyExistingFile dönmeli, üzerine yazılmamalı, silinmemeli
            val existingContent = "BU_ESKI_ONEMLI_DOSYA".toByteArray(StandardCharsets.UTF_8)
            val existingFile = File(testBackupDir, "mevcut-dosya.veresiye").apply {
                writeBytes(existingContent)
            }
            val existingUri = Uri.fromFile(existingFile).toString()

            assertEquals(
                BackupDestinationCheckResult.NonEmptyExistingFile,
                fileManager.checkDestinationIsEmpty(existingUri),
            )
            val writeAttempt = fileManager.writeAndVerifyEncryptedBackup(
                uriString = existingUri,
                payload = payload,
                passwordChars = "GucluSifre123!".toCharArray(),
            )
            assertEquals(
                BackupCryptoResult.Failure(BackupError.ExistingFileNotEmpty),
                writeAttempt,
            )
            assertTrue("Var olan dosya silinmemelidir", existingFile.exists())
            assertArrayEquals(
                "Var olan dosyanın içeriği tek bayt bile değişmemelidir",
                existingContent,
                existingFile.readBytes(),
            )

            // 2. Okunamayan / olmayan dosya -> Unverifiable dönmeli ve yazma reddedilmeli
            val missingFile = File(testBackupDir, "olmayan-dosya.veresiye")
            val missingUri = Uri.fromFile(missingFile).toString()
            assertEquals(
                BackupDestinationCheckResult.Unverifiable,
                fileManager.checkDestinationIsEmpty(missingUri),
            )
            val unverifiableWrite = fileManager.writeAndVerifyEncryptedBackup(
                uriString = missingUri,
                payload = payload,
                passwordChars = "GucluSifre123!".toCharArray(),
            )
            assertEquals(
                BackupCryptoResult.Failure(BackupError.DestinationUnverifiable),
                unverifiableWrite,
            )
            assertFalse("Doğrulanamayan konumda dosya oluşturulmamalıdır", missingFile.exists())
        } finally {
            closeDb()
        }
    }
}
