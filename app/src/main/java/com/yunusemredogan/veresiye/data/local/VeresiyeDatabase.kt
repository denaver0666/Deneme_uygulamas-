package com.yunusemredogan.veresiye.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CustomerGroupEntity::class,
        CustomerEntity::class,
        LedgerEntryEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
@TypeConverters(LedgerConverters::class)
abstract class VeresiyeDatabase : RoomDatabase() {
    abstract fun customerGroupDao(): CustomerGroupDao
    abstract fun customerDao(): CustomerDao
    abstract fun ledgerEntryDao(): LedgerEntryDao

    companion object {
        const val DATABASE_NAME = "veresiye_defteri.db"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customers ADD COLUMN account_type TEXT NOT NULL DEFAULT 'INDIVIDUAL'")
                db.execSQL("ALTER TABLE customers ADD COLUMN company_title TEXT")
                db.execSQL("ALTER TABLE customers ADD COLUMN tax_office TEXT")
                db.execSQL("ALTER TABLE customers ADD COLUMN tax_number TEXT")
                db.execSQL("ALTER TABLE ledger_entries ADD COLUMN payment_method TEXT")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `customer_groups` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `created_at_millis` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_customer_groups_name` ON `customer_groups` (`name`)",
                )
                db.execSQL("ALTER TABLE `customers` ADD COLUMN `group_id` INTEGER")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_customers_group_id` ON `customers` (`group_id`)",
                )
            }
        }
    }
}
