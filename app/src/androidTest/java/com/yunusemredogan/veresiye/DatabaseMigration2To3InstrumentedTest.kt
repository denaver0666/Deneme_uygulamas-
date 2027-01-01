package com.yunusemredogan.veresiye

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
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
import com.yunusemredogan.veresiye.domain.backup.BackupPayload
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerMutationResult
import com.yunusemredogan.veresiye.domain.model.DeleteGroupResult
import com.yunusemredogan.veresiye.domain.model.EntryMutationResult
import com.yunusemredogan.veresiye.domain.model.GroupMutationResult
import com.yunusemredogan.veresiye.domain.model.PaymentMethod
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
import java.security.KeyStore

/**
 * 1.2.0 sürümü cihaz/emülatör testleri:
 * - Room MigrationTestHelper ile 2.json -> 3.json ve 1.json -> 2.json -> 3.json şema geçişi doğrulaması
 * - Müşteri grubu ekleme, ad değiştirme, müşteriye atama ve silme (müşteri ve hareketler silinmez, groupId = null olur)
 * - Şifreli v3 yedek alma/geri yükleme (gruplar korunur) ve v1/v2 yedeği geri yükleme (müşteriler grupsuz gelir)
 * - Birleştirilmiş manifestte INTERNET izni bulunmaması
 */
@RunWith(AndroidJUnit4::class)
class DatabaseMigration2To3InstrumentedTest {

    private val migration2To3DbName = "veresiye_migration_2_3_test.db"
    private val migration1To3DbName = "veresiye_migration_1_3_test.db"
    private val encryptedTestDbName = "veresiye_v120_encrypted_test.db"
    private val encryptedTestKeyAlias = "veresiye_v120_test_key_v1"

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
        context.deleteDatabase(migration2To3DbName)
        context.deleteDatabase(migration1To3DbName)
        context.deleteDatabase(encryptedTestDbName)
        File(context.noBackupFilesDir, "v120_test_keys").deleteRecursively()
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
    fun migrate2To3_preservesAllV2DataAddsCustomerGroupsTableAndLeavesExistingCustomersUngrouped() {
        // 1. Sürüm 2 veritabanını 2.json şemasıyla oluştur ve şahıs + firma + ödeme türlü kayıt ekle
        helper.createDatabase(migration2To3DbName, 2).apply {
            execSQL(
                """
                INSERT INTO customers
                (id, name, phone, is_archived, created_at_millis, updated_at_millis, account_type, company_title, tax_office, tax_number)
                VALUES
                (1, 'Ahmet Bakkal', '0532 111 22 33', 0, 1700000000000, 1700000000000, 'INDIVIDUAL', NULL, NULL, NULL),
                (2, 'Mehmet Yılmaz', '0212 444 55 66', 0, 1700000001000, 1700000001000, 'COMPANY', 'Yılmaz Gıda Ltd.', 'Kadıköy', '1234567890')
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO ledger_entries
                (id, customer_id, entry_type, signed_amount_kurus, entry_date_millis, due_date_millis, note, reverses_entry_id, created_at_millis, payment_method)
                VALUES (10, 2, 'PAYMENT', -15000, 1700000100000, NULL, 'Kart tahsilatı', NULL, 1700000100000, 'CARD')
                """.trimIndent(),
            )
            close()
        }

        // 2. MIGRATION_2_3 çalıştır ve Room 3.json şemasıyla birebir doğrula
        val dbV3 = helper.runMigrationsAndValidate(
            migration2To3DbName,
            3,
            true,
            VeresiyeDatabase.MIGRATION_2_3,
        )

        dbV3.query(
            "SELECT id, name, account_type, company_title, group_id FROM customers ORDER BY id ASC",
        ).use { cursor ->
            assertEquals(2, cursor.count)
            assertTrue(cursor.moveToFirst())
            assertEquals(1L, cursor.getLong(0))
            assertEquals("Ahmet Bakkal", cursor.getString(1))
            assertEquals("INDIVIDUAL", cursor.getString(2))
            assertTrue(cursor.isNull(4))

            assertTrue(cursor.moveToNext())
            assertEquals(2L, cursor.getLong(0))
            assertEquals("Mehmet Yılmaz", cursor.getString(1))
            assertEquals("COMPANY", cursor.getString(2))
            assertEquals("Yılmaz Gıda Ltd.", cursor.getString(3))
            assertTrue("Mevcut müşteriler migration sonrası grupsuz (NULL) kalmalıdır", cursor.isNull(4))
        }

        // customer_groups tablosu çalışır durumda olmalı
        dbV3.execSQL(
            "INSERT INTO customer_groups (id, name, created_at_millis) VALUES (5, 'Toptan', 1700000200000)",
        )
        dbV3.query("SELECT id, name FROM customer_groups").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(5L, cursor.getLong(0))
            assertEquals("Toptan", cursor.getString(1))
        }
        dbV3.close()
    }

    @Test
    fun migrate1To2To3_chainedMigrationPreservesAllV1Records() {
        helper.createDatabase(migration1To3DbName, 1).apply {
            execSQL(
                """
                INSERT INTO customers (id, name, phone, is_archived, created_at_millis, updated_at_millis)
                VALUES (1, 'Eski Sürüm Müşteri', '0532 000 00 00', 0, 1700000000000, 1700000000000)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO ledger_entries
                (id, customer_id, entry_type, signed_amount_kurus, entry_date_millis, due_date_millis, note, reverses_entry_id, created_at_millis)
                VALUES (10, 1, 'DEBT', 42500, 1700000000000, NULL, 'v1 borç', NULL, 1700000000000)
                """.trimIndent(),
            )
            close()
        }

        val dbV3 = helper.runMigrationsAndValidate(
            migration1To3DbName,
            3,
            true,
            VeresiyeDatabase.MIGRATION_1_2,
            VeresiyeDatabase.MIGRATION_2_3,
        )

        dbV3.query(
            "SELECT id, name, account_type, group_id FROM customers WHERE id = 1",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Eski Sürüm Müşteri", cursor.getString(1))
            assertEquals("INDIVIDUAL", cursor.getString(2))
            assertTrue(cursor.isNull(3))
        }

        dbV3.query(
            "SELECT signed_amount_kurus, payment_method FROM ledger_entries WHERE id = 10",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(42_500L, cursor.getLong(0))
            assertTrue(cursor.isNull(1))
        }
        dbV3.close()
    }

    @Test
    fun encryptedDatabaseV3_groupCrudDeleteLeavesCustomersIntact_andBackupV3AndV1RestoreWork() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val keyDir = File(context.noBackupFilesDir, "v120_test_keys").apply { mkdirs() }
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

            // 1. Grup oluştur, aynı ismi (Türkçe büyük/küçük harf) reddet, yeniden adlandır
            val groupRes = repo.addGroup("İstanbul Toptan", nowMillis = 1_700_000_000_000L)
            assertTrue(groupRes is GroupMutationResult.Success)
            val groupId = (groupRes as GroupMutationResult.Success).groupId

            assertEquals(
                GroupMutationResult.ValidationError(
                    com.yunusemredogan.veresiye.domain.logic.CustomerGroupValidationError.DUPLICATE_NAME,
                ),
                repo.addGroup("istanbul toptan"),
            )
            assertEquals(
                GroupMutationResult.Success(groupId),
                repo.renameGroup(groupId, "Toptan Bayiler"),
            )

            // 2. Müşteriyi gruba ata ve borç ekle
            val customerRes = repo.addCustomer(
                name = "Kaya Ticaret",
                phone = "0532 111 22 33",
                accountType = AccountType.COMPANY,
                companyTitle = "Kaya Ticaret Ltd.",
                groupId = groupId,
            )
            assertTrue(customerRes is CustomerMutationResult.Success)
            val customerId = (customerRes as CustomerMutationResult.Success).customerId

            assertTrue(
                repo.addDebt(
                    customerId = customerId,
                    amountKurus = 25_000L,
                    entryDateMillis = 1_700_000_000_000L,
                    note = "Toptan mal",
                ) is EntryMutationResult.Success,
            )

            // 3. v3 yedek dışa aktarma schemaVersion=3 ve grupları içermeli
            val v3Snapshot = repo.exportBackupSnapshot(1_700_000_010_000L, "1.2.0")
            assertEquals(3, v3Snapshot.schemaVersion)
            assertEquals(1, v3Snapshot.customerGroups.size)
            assertEquals("Toptan Bayiler", v3Snapshot.customerGroups.single().name)
            assertEquals(groupId, v3Snapshot.customers.single().groupId)

            // 4. Grubu sil -> müşteri ve hareketleri SİLİNMEMELİ, sadece groupId == null olmalı
            assertEquals(DeleteGroupResult.Deleted, repo.deleteGroup(groupId))
            assertTrue(repo.observeGroups().first().isEmpty())
            val customerAfterDelete = repo.observeCustomer(customerId).first()!!
            assertNull("Grup silinince müşteri grupsuz kalmalıdır", customerAfterDelete.groupId)
            assertEquals(25_000L, repo.getCustomerBalanceKurus(customerId))

            // 5. v3 yedeği geri yükle -> grup ve atama geri gelmeli
            repo.replaceAllDataFromBackup(v3Snapshot)
            assertEquals(1, repo.observeGroups().first().size)
            assertEquals(groupId, repo.observeCustomer(customerId).first()!!.groupId)

            // 6. Eski v2 yedeği (grupsuz) geri yükle -> müşteri grupsuz olarak geri gelmeli
            val legacyV2Payload = BackupPayload(
                backupFormatVersion = 1,
                schemaVersion = 2,
                exportedAtMillis = 1_700_000_020_000L,
                appVersionName = "1.1.0",
                customerGroups = emptyList(),
                customers = listOf(
                    Customer(
                        id = 10L,
                        name = "Eski Yedek Müşterisi",
                        phone = null,
                        isArchived = false,
                        createdAtMillis = 1_700_000_000_000L,
                        updatedAtMillis = 1_700_000_000_000L,
                        groupId = null,
                    ),
                ),
                ledgerEntries = emptyList(),
            )
            repo.replaceAllDataFromBackup(legacyV2Payload)
            assertTrue(repo.observeGroups().first().isEmpty())
            val restoredLegacy = repo.observeCustomer(10L).first()!!
            assertEquals("Eski Yedek Müşterisi", restoredLegacy.name)
            assertNull(restoredLegacy.groupId)
        } finally {
            db.close()
        }
    }

    @Test
    fun mergedManifest_v120_hasNoInternetPermission() {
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
