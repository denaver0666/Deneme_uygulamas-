package com.yunusemredogan.veresiye

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yunusemredogan.veresiye.data.local.DatabaseOpenResult
import com.yunusemredogan.veresiye.data.local.LedgerEntryEntity
import com.yunusemredogan.veresiye.data.local.LocalLedgerRepository
import com.yunusemredogan.veresiye.data.local.VeresiyeDatabaseProvider
import com.yunusemredogan.veresiye.data.security.AndroidKeystoreAesGcmCipher
import com.yunusemredogan.veresiye.data.security.DatabaseKeyManager
import com.yunusemredogan.veresiye.domain.model.ArchiveCustomerResult
import com.yunusemredogan.veresiye.domain.model.CorrectionResult
import com.yunusemredogan.veresiye.domain.model.CustomerMutationResult
import com.yunusemredogan.veresiye.domain.model.DatabaseErrorCode
import com.yunusemredogan.veresiye.domain.model.EntryMutationResult
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.UnarchiveCustomerResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore

/**
 * Gerçek Android cihazında/emülatöründe Room + SQLCipher + Android Keystore şifreli
 * veritabanını uçtan uca test eder.
 */
@RunWith(AndroidJUnit4::class)
class EncryptedDatabaseInstrumentedTest {

    private lateinit var context: Context
    private lateinit var testKeyDir: File
    private val testDbName = "veresiye_instrumented_test.db"
    private val testKeyAlias = "veresiye_instrumented_test_key_alias_v1"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        testKeyDir = File(context.noBackupFilesDir, "instrumented_test_keys")
        cleanUpTestArtifacts()
        testKeyDir.mkdirs()
    }

    @After
    fun tearDown() {
        cleanUpTestArtifacts()
    }

    private fun cleanUpTestArtifacts() {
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
        try {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (keyStore.containsAlias(testKeyAlias)) {
                keyStore.deleteEntry(testKeyAlias)
            }
        } catch (_: Exception) {
            // Test temizliği
        }
    }

    private fun createTestKeyManager(): DatabaseKeyManager = DatabaseKeyManager(
        keyDirectory = testKeyDir,
        databaseFilesExist = { VeresiyeDatabaseProvider.hasAnyDatabaseFiles(context, testDbName) },
        cipher = AndroidKeystoreAesGcmCipher(keyAlias = testKeyAlias),
    )

    @Test
    fun encryptedDatabase_enforcesBalanceReversalArchiveAndRealEncryption() = runTest {
        val keyManager = createTestKeyManager()
        val opened = VeresiyeDatabaseProvider.openEncryptedDatabase(
            context = context,
            databaseName = testDbName,
            keyManager = keyManager,
        )
        assertTrue("Şifreli veritabanı açılmalıdır: $opened", opened is DatabaseOpenResult.Opened)
        val db = (opened as DatabaseOpenResult.Opened).database
        assertTrue("SQLCipher sürümü boş olmamalıdır", opened.cipherVersion.isNotBlank())

        val repository = LocalLedgerRepository(db)

        // 1. Müşteri adı zorunlu, telefon isteğe bağlı
        val blankCustomer = repository.addCustomer(name = "   ", phone = null)
        assertTrue(blankCustomer is CustomerMutationResult.ValidationError)

        val addedCustomer = repository.addCustomer(name = "Mehmet Bakkal", phone = null)
        assertTrue(addedCustomer is CustomerMutationResult.Success)
        val customerId = (addedCustomer as CustomerMutationResult.Success).customerId

        // 2. Borç ve tahsilat kuruş olarak kaydedilir, bakiye hesaplanır
        val debtResult = repository.addDebt(
            customerId = customerId,
            amountKurus = 15_050L,
            entryDateMillis = 1_700_000_000_000L,
            note = "Un ve şeker",
        )
        assertTrue(debtResult is EntryMutationResult.Success)
        val debtId = (debtResult as EntryMutationResult.Success).entryId

        val paymentResult = repository.addPayment(
            customerId = customerId,
            amountKurus = 5_050L,
            entryDateMillis = 1_700_000_100_000L,
            note = "Nakit tahsilat",
        )
        assertTrue(paymentResult is EntryMutationResult.Success)

        assertEquals(10_000L, repository.getCustomerBalanceKurus(customerId))
        assertEquals(10_000L, repository.observeActiveTotalReceivableKurus().first())

        // 3. Bakiyesi sıfır olmayan müşteri arşivlenemez
        val archiveNonZero = repository.archiveCustomer(customerId)
        assertEquals(ArchiveCustomerResult.NonZeroBalance(10_000L), archiveNonZero)

        // 4. İptal kaydı eklenir; REVERSAL tekrar iptal edilemez; aynı kayıt iki kez iptal edilemez
        val reversalResult = repository.reverseEntry(debtId, reasonNote = "Yanlış tutar")
        assertTrue(reversalResult is EntryMutationResult.Success)
        val reversalId = (reversalResult as EntryMutationResult.Success).entryId

        val reverseOfReversal = repository.reverseEntry(reversalId, reasonNote = "Tekrar iptal denemesi")
        assertEquals(EntryMutationResult.CannotReverseReversal, reverseOfReversal)

        val doubleReversal = repository.reverseEntry(debtId, reasonNote = "İkinci iptal denemesi")
        assertEquals(EntryMutationResult.AlreadyReversed, doubleReversal)

        // Veritabanı UNIQUE indeksini doğrudan DAO üzerinden de doğrula
        try {
            db.ledgerEntryDao().insertEntry(
                LedgerEntryEntity(
                    customerId = customerId,
                    entryType = LedgerEntryType.REVERSAL,
                    signedAmountKurus = -15_050L,
                    entryDateMillis = 1_700_000_200_000L,
                    dueDateMillis = null,
                    note = "Doğrudan çift iptal",
                    reversesEntryId = debtId,
                    createdAtMillis = 1_700_000_200_000L,
                ),
            )
            fail("reverses_entry_id UNIQUE indeksi ikinci iptali reddetmeliydi")
        } catch (_: SQLiteConstraintException) {
            // Beklenen veritabanı kısıtlaması
        }

        // 5. Düzeltme (atomik transaction: ödeme iptali + doğru tutar) ile bakiyeyi sıfırla
        val paymentId = (paymentResult as EntryMutationResult.Success).entryId
        val correction = repository.correctEntry(
            originalEntryId = paymentId,
            newEntryType = LedgerEntryType.DEBT,
            newAmountKurus = 2_500L,
            newEntryDateMillis = 1_700_000_300_000L,
            newNote = "Düzeltilmiş borç",
            reversalNote = "Ödeme düzeltmesi",
        )
        assertTrue(correction is CorrectionResult.Success)
        assertEquals(2_500L, repository.getCustomerBalanceKurus(customerId))

        // Kalan 25,00 TL tahsil edilince bakiye 0 olur ve arşivleme izin verir
        assertTrue(
            repository.addPayment(customerId, 2_500L, 1_700_000_400_000L) is EntryMutationResult.Success,
        )
        assertEquals(0L, repository.getCustomerBalanceKurus(customerId))
        assertEquals(ArchiveCustomerResult.Archived, repository.archiveCustomer(customerId))
        assertEquals(UnarchiveCustomerResult.Unarchived, repository.unarchiveCustomer(customerId))

        // Geçmişte hiçbir kayıt silinmemiş olmalı (1 borç + 1 tahsilat + 1 iptal + 2 düzeltme + 1 son tahsilat = 6)
        assertEquals(6, repository.observeCustomerEntries(customerId).first().size)

        db.close()

        // 6. Ham dosya düz metin "SQLite format 3" başlığını İÇERMEMELİDİR (gerçek şifreleme kanıtı)
        val dbFile = context.getDatabasePath(testDbName)
        assertTrue(dbFile.exists())
        val header = dbFile.inputStream().use { input ->
            val buf = ByteArray(16)
            val read = input.read(buf)
            buf.copyOf(read.coerceAtLeast(0))
        }
        val sqlitePlainHeader = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        assertFalse(
            "Veritabanı dosyası şifresiz SQLite başlığı taşımamalıdır",
            header.contentEquals(sqlitePlainHeader),
        )

        // 7. Yanlış anahtarla açılış başarısız olmalı ve veriyi SIFIRLAMAMALIDIR
        val wrongKey = ByteArray(32) { 0x7F }
        val wrongOpen = VeresiyeDatabaseProvider.openWithRawPassphrase(
            context = context,
            databaseName = testDbName,
            passphraseBytes = wrongKey,
        )
        assertEquals(DatabaseOpenResult.Failed(DatabaseErrorCode.ERR_DB_OPEN), wrongOpen)

        // Doğru Keystore anahtarıyla tekrar açınca tüm 6 kayıt hâlâ durmalıdır
        val reopened = VeresiyeDatabaseProvider.openEncryptedDatabase(
            context = context,
            databaseName = testDbName,
            keyManager = keyManager,
        )
        assertTrue(reopened is DatabaseOpenResult.Opened)
        val reopenedDb = (reopened as DatabaseOpenResult.Opened).database
        val reopenedRepo = LocalLedgerRepository(reopenedDb)
        assertEquals(6, reopenedRepo.observeCustomerEntries(customerId).first().size)
        reopenedDb.close()

        // 8. Veritabanı dosyası varken anahtar dosyası silinirse yeni anahtar üretilmez, ERR_KEY_MISSING döner
        val keyFile = File(testKeyDir, DatabaseKeyManager.DEFAULT_KEY_FILE_NAME)
        val savedKeyBackup = keyFile.readBytes()
        assertTrue(keyFile.delete())

        val missingKeyOpen = VeresiyeDatabaseProvider.openEncryptedDatabase(
            context = context,
            databaseName = testDbName,
            keyManager = keyManager,
        )
        assertEquals(DatabaseOpenResult.Failed(DatabaseErrorCode.ERR_KEY_MISSING), missingKeyOpen)
        assertFalse("Yeni anahtar üretilmemelidir", keyFile.exists())
        assertTrue("Mevcut veritabanı dosyası silinmemelidir", dbFile.exists())

        // 9. Kurulum tamamlandıktan sonra veritabanı dosyası kaybolursa boş DB oluşturulmaz, ERR_DB_MISSING döner
        keyFile.writeBytes(savedKeyBackup)
        assertTrue(keyManager.isSetupCompleted())
        context.deleteDatabase(testDbName)
        listOf(
            dbFile,
            File("${dbFile.path}-wal"),
            File("${dbFile.path}-shm"),
            File("${dbFile.path}-journal"),
        ).forEach { it.delete() }
        assertFalse(VeresiyeDatabaseProvider.hasAnyDatabaseFiles(context, testDbName))

        val missingDbOpen = VeresiyeDatabaseProvider.openEncryptedDatabase(
            context = context,
            databaseName = testDbName,
            keyManager = keyManager,
        )
        assertEquals(DatabaseOpenResult.Failed(DatabaseErrorCode.ERR_DB_MISSING), missingDbOpen)
        assertFalse(
            "Kurulum sonrası kaybolan veritabanının yerine sessizce boş veritabanı oluşturulmamalıdır",
            VeresiyeDatabaseProvider.hasAnyDatabaseFiles(context, testDbName),
        )
    }

    @Test
    fun encryptedDatabase_enforcesTransactionChecksForCappedPaymentAndRefundRules() = runTest {
        val keyManager = createTestKeyManager()
        val opened = VeresiyeDatabaseProvider.openEncryptedDatabase(
            context = context,
            databaseName = testDbName,
            keyManager = keyManager,
        )
        assertTrue(opened is DatabaseOpenResult.Opened)
        val db = (opened as DatabaseOpenResult.Opened).database
        val repository = LocalLedgerRepository(db)

        val customerId = (repository.addCustomer("Veli Demir", null) as CustomerMutationResult.Success).customerId
        val entryDate = 1_700_000_000_000L

        // Borç yokken para üstülü tahsilat transaction içinde reddedilmeli
        assertEquals(
            com.yunusemredogan.veresiye.domain.model.CappedPaymentResult.NoDebtToPay,
            repository.addPaymentCappedToCurrentDebt(customerId, 10_000L, entryDate),
        )

        // 100 TL borç ekle, 150 TL ile "para üstünü geri verdim" çağır -> yalnız 100 TL tahsilat, 50 TL para üstü
        assertTrue(repository.addDebt(customerId, 10_000L, entryDate) is EntryMutationResult.Success)
        val capped = repository.addPaymentCappedToCurrentDebt(customerId, 15_000L, entryDate, "Nakit")
        assertTrue(capped is com.yunusemredogan.veresiye.domain.model.CappedPaymentResult.Success)
        val cappedSuccess = capped as com.yunusemredogan.veresiye.domain.model.CappedPaymentResult.Success
        assertEquals(10_000L, cappedSuccess.recordedAmountKurus)
        assertEquals(5_000L, cappedSuccess.changeReturnedKurus)
        assertEquals(0L, repository.getCustomerBalanceKurus(customerId))

        // Alacak yokken para iadesi reddedilmeli
        assertEquals(
            EntryMutationResult.NoCreditToRefund,
            repository.addRefund(customerId, 1_000L, entryDate),
        )

        // 50 TL fazla tahsilatla müşteri alacaklı (-50 TL) olsun
        assertTrue(repository.addPayment(customerId, 5_000L, entryDate) is EntryMutationResult.Success)
        assertEquals(-5_000L, repository.getCustomerBalanceKurus(customerId))

        // 60 TL para iadesi transaction içinde üst sınırdan reddedilmeli
        assertEquals(
            EntryMutationResult.RefundExceedsCredit(5_000L),
            repository.addRefund(customerId, 6_000L, entryDate),
        )

        // 50 TL para iadesi kabul edilmeli -> DEBT türü, vadesiz, "Para iadesi" notlu, bakiye 0
        val refundResult = repository.addRefund(customerId, 5_000L, entryDate, "Elden")
        assertTrue(refundResult is EntryMutationResult.Success)
        val refundId = (refundResult as EntryMutationResult.Success).entryId
        assertEquals(0L, repository.getCustomerBalanceKurus(customerId))

        val savedRefund = repository.observeCustomerEntries(customerId).first().first { it.id == refundId }
        assertEquals(LedgerEntryType.DEBT, savedRefund.entryType)
        assertEquals(null, savedRefund.dueDateMillis)
        assertEquals("Para iadesi - Elden", savedRefund.note)

        // Para iadesi kaydına Düzeltme reddedilmeli; İptal Et izin vermeli
        assertEquals(
            CorrectionResult.CannotCorrectRefund,
            repository.correctEntry(
                originalEntryId = refundId,
                newEntryType = LedgerEntryType.DEBT,
                newAmountKurus = 2_000L,
                newEntryDateMillis = entryDate,
            ),
        )
        assertTrue(repository.reverseEntry(refundId, "İade iptali") is EntryMutationResult.Success)
        assertEquals(-5_000L, repository.getCustomerBalanceKurus(customerId))

        db.close()
    }
}
