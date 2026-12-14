package com.yunusemredogan.veresiye.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CustomerEntity::class,
        LedgerEntryEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(LedgerConverters::class)
abstract class VeresiyeDatabase : RoomDatabase() {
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
    }
}
