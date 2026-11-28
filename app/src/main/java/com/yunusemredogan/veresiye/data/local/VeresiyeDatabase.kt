package com.yunusemredogan.veresiye.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        CustomerEntity::class,
        LedgerEntryEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(LedgerConverters::class)
abstract class VeresiyeDatabase : RoomDatabase() {
    abstract fun customerDao(): CustomerDao
    abstract fun ledgerEntryDao(): LedgerEntryDao

    companion object {
        const val DATABASE_NAME = "veresiye_defteri.db"
    }
}
