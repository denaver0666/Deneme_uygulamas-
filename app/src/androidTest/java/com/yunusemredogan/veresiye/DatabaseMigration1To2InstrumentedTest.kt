package com.yunusemredogan.veresiye

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yunusemredogan.veresiye.data.local.DatabaseOpenResult
import com.yunusemredogan.veresiye.data.local.LocalLedgerRepository
import com.yunusemredogan.veresiye.data.local.VeresiyeDatabase
import com.yunusemredogan.veresiye.data.local.VeresiyeDatabaseProvider
import com.yunusemredogan.veresiye.data.security.AndroidKeystoreAesGcmCipher
import com.yunusemredogan.veresiye.data.security.DatabaseKeyManager
import com.yunusemredogan.veresiye.data.statement.StatementCacheCleaner
import com.yunusemredogan.veresiye.data.statement.StatementPdfGenerator
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerMutationResult
import com.yunusemredogan.veresiye.domain.model.EntryMutationResult
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.PaymentMethod
import com.yunusemredogan.veresiye.domain.statement.StatementCalculator
import com.yunusemredogan.veresiye.domain.statement.StatementPeriodType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore

/**
 * 1.1.0 sürümü cihaz/emülatör testleri:
 * - Room MigrationTestHelper ile 1.json -> 2.json şema geçişi doğrulaması (tüm eski veriler korunur)
 * - Şifreli veritabanında Firma hesap türü, Ödeme Türü ve Ters Kayıt (REVERSAL) ödeme türü koruması
 * - Android PdfDocument ile çok sayfalı PDF üretimi, %PDF- başlığı, PdfRenderer sayfa doğrulaması ve cache temizliği
 * - Birleştirilmiş manifestte INTERNET izni bulunmaması
 */
@RunWith(AndroidJUnit4::class)
class DatabaseMigration1To2InstrumentedTest {

    private val migrationDbName = "veresiye_migration_1_2_test.db"
    private val encryptedTestDbName = "veresiye_v110_encrypted_test.db"
    private val encryptedTestKeyAlias = "veresiye_v110_test_key_v1"

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        VeresiyeDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @After
    fun tearDown() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        VeresiyeDatabaseProvider.clearCachedInstanceForTesting()
        context.deleteDatabase(migrationDbName)
        context.deleteDatabase(encryptedTestDbName)
        File(context.noBackupFilesDir, "v110_test_keys").deleteRecursively()
        StatementCacheCleaner.clearAll(context)
        try {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (keyStore.containsAlias(encryptedTestKeyAlias)) {
                keyStore.deleteEntry(encryptedTestKeyAlias)
            }
        } catch (_: Exception) {
            // Test temizliği
        }
    }

    @Test
    fun migrate1To2_preservesAllExistingCustomersAndEntriesWithExpectedDefaults() {
        // 1. Sürüm 1 veritabanını 1.json şemasıyla oluştur ve eski kayıtlar ekle
        helper.createDatabase(migrationDbName, 1).apply {
            execSQL(
                """
                INSERT INTO customers (id, name, phone, is_archived, created_at_millis, updated_at_millis)
                VALUES (1, 'Ahmet Bakkal', '0532 111 22 33', 0, 1700000000000, 1700000000000)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO ledger_entries
                (id, customer_id, entry_type, signed_amount_kurus, entry_date_millis, due_date_millis, note, reverses_entry_id, created_at_millis)
                VALUES (10, 1, 'DEBT', 25050, 1700000000000, NULL, 'Eski borç', NULL, 1700000000000)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO ledger_entries
                (id, customer_id, entry_type, signed_amount_kurus, entry_date_millis, due_date_millis, note, reverses_entry_id, created_at_millis)
                VALUES (11, 1, 'PAYMENT', -10050, 1700000100000, NULL, 'Eski tahsilat', NULL, 1700000100000)
                """.trimIndent(),
            )
            close()
        }

        // 2. MIGRATION_1_2 çalıştır ve Room 2.json şemasıyla birebir doğrula
        val dbV2 = helper.runMigrationsAndValidate(
            migrationDbName,
            2,
            true,
            VeresiyeDatabase.MIGRATION_1_2,
        )

        dbV2.query(
            "SELECT id, name, phone, account_type, company_title, tax_office, tax_number FROM customers WHERE id = 1",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1L, cursor.getLong(0))
            assertEquals("Ahmet Bakkal", cursor.getString(1))
            assertEquals("0532 111 22 33", cursor.getString(2))
            assertEquals("INDIVIDUAL", cursor.getString(3))
            assertTrue(cursor.isNull(4))
            assertTrue(cursor.isNull(5))
            assertTrue(cursor.isNull(6))
        }

        dbV2.query(
            "SELECT id, entry_type, signed_amount_kurus, note, payment_method FROM ledger_entries ORDER BY id ASC",
        ).use { cursor ->
            assertEquals(2, cursor.count)
            assertTrue(cursor.moveToFirst())
            assertEquals(10L, cursor.getLong(0))
            assertEquals("DEBT", cursor.getString(1))
            assertEquals(25_050L, cursor.getLong(2))
            assertEquals("Eski borç", cursor.getString(3))
            assertTrue("Eski kayıtlarda payment_method NULL kalmalıdır", cursor.isNull(4))

            assertTrue(cursor.moveToNext())
            assertEquals(11L, cursor.getLong(0))
            assertEquals("PAYMENT", cursor.getString(1))
            assertEquals(-10_050L, cursor.getLong(2))
            assertEquals("Eski tahsilat", cursor.getString(3))
            assertTrue("Eski tahsilatlarda payment_method NULL kalmalıdır", cursor.isNull(4))
        }
        dbV2.close()
    }

    @Test
    fun encryptedDatabaseV2_persistsCompanyFieldsPaymentMethodAndPreservesMethodOnReversal() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val keyDir = File(context.noBackupFilesDir, "v110_test_keys").apply { mkdirs() }
        val keyManager = DatabaseKeyManager(
            keyDirectory = keyDir,
            databaseFilesExist = { VeresiyeDatabaseProvider.hasAnyDatabaseFiles(context, encryptedTestDbName) },
            cipher = AndroidKeystoreAesGcmCipher(keyAlias = encryptedTestKeyAlias),
        )
        val opened = VeresiyeDatabaseProvider.openEncryptedDatabase(
            context = context,
            databaseName = encryptedTestDbName,
            keyManager = keyManager,
        )
        assertTrue(opened is DatabaseOpenResult.Opened)
        val db = (opened as DatabaseOpenResult.Opened).database
        try {
            val repo = LocalLedgerRepository(db)

            val added = repo.addCustomer(
                name = "Kaya Yapı",
                phone = "0212 555 00 11",
                accountType = AccountType.COMPANY,
                companyTitle = "Kaya Yapı Malzemeleri A.Ş.",
                taxOffice = "Beşiktaş",
                taxNumber = "1234567890",
            )
            assertTrue(added is CustomerMutationResult.Success)
            val customerId = (added as CustomerMutationResult.Success).customerId

            val savedCustomer = repo.observeCustomer(customerId).first()!!
            assertEquals(AccountType.COMPANY, savedCustomer.accountType)
            assertEquals("Kaya Yapı Malzemeleri A.Ş.", savedCustomer.companyTitle)
            assertEquals("Beşiktaş", savedCustomer.taxOffice)
            assertEquals("1234567890", savedCustomer.taxNumber)

            val payRes = repo.addPayment(
                customerId = customerId,
                amountKurus = 12_500L,
                entryDateMillis = 1_700_000_000_000L,
                note = "Kredi kartı",
                paymentMethod = PaymentMethod.CARD,
            )
            assertTrue(payRes is EntryMutationResult.Success)
            val paymentId = (payRes as EntryMutationResult.Success).entryId

            val revRes = repo.reverseEntry(paymentId, reasonNote = "Çift çekim iptali")
            assertTrue(revRes is EntryMutationResult.Success)
            val reversalId = (revRes as EntryMutationResult.Success).entryId

            val entries = repo.observeCustomerEntries(customerId).first()
            val savedPayment = entries.first { it.id == paymentId }
            val savedReversal = entries.first { it.id == reversalId }
            assertEquals(PaymentMethod.CARD, savedPayment.paymentMethod)
            assertEquals(
                "Ters kayıt orijinal tahsilatın ödeme türünü korumalıdır",
                PaymentMethod.CARD,
                savedReversal.paymentMethod,
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun statementPdfGenerator_createsValidMultiPagePdfAndCacheCleanerRemovesTempFiles() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val customer = Customer(
            id = 42L,
            name = "Zeynep Şahin",
            phone = "0532 999 88 77",
            isArchived = false,
            createdAtMillis = 1_700_000_000_000L,
            updatedAtMillis = 1_700_000_000_000L,
            accountType = AccountType.COMPANY,
            companyTitle = "Şahin Gıda Paz. Ltd. Şti.",
            taxOffice = "Üsküdar",
            taxNumber = "1234567890",
        )
        val entries = (1L..50L).map { idx ->
            LedgerEntry(
                id = idx,
                customerId = 42L,
                entryType = if (idx % 2L == 1L) LedgerEntryType.DEBT else LedgerEntryType.PAYMENT,
                signedAmountKurus = if (idx % 2L == 1L) 15_000L else -5_000L,
                entryDateMillis = 1_700_000_000_000L + idx * 86_400_000L,
                dueDateMillis = null,
                note = "Türkçe karakterli açıklama ğüşiöç #$idx",
                reversesEntryId = null,
                createdAtMillis = idx * 1_000L,
                paymentMethod = if (idx % 2L == 0L) PaymentMethod.BANK_TRANSFER else null,
            )
        }
        val statement = StatementCalculator.calculateStatement(
            customer = customer,
            entries = entries,
            periodType = StatementPeriodType.ALL,
            generatedAtUtcMidnightMillis = 1_710_000_000_000L,
            businessName = "Örnek Esnaf Ticaret",
        )

        val tempFile = StatementCacheCleaner.createFreshTempPdfFile(context, customer.id)
        FileOutputStream(tempFile).use { out ->
            StatementPdfGenerator.writePdfToStream(statement, out)
        }

        assertTrue(tempFile.exists())
        assertTrue(tempFile.length() > 1000L)
        val header = tempFile.inputStream().use { input ->
            val buf = ByteArray(5)
            input.read(buf)
            String(buf, Charsets.US_ASCII)
        }
        assertEquals("%PDF-", header)

        ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                assertTrue("50 hareketli ekstre çok sayfalı olmalıdır", renderer.pageCount >= 2)
            }
        }

        // Cache temizleyici tüm geçici ekstre PDF'lerini silmelidir
        StatementCacheCleaner.clearAll(context)
        assertFalse(tempFile.exists())
    }

    @Test
    fun mergedManifest_stillDoesNotRequestInternetPermission() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        @Suppress("DEPRECATION")
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val requested = packageInfo.requestedPermissions?.toSet().orEmpty()
        assertFalse(
            "INTERNET izni kesinlikle eklenmemelidir",
            requested.contains(Manifest.permission.INTERNET),
        )
    }
}
