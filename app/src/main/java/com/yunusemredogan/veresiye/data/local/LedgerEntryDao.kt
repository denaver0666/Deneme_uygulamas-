package com.yunusemredogan.veresiye.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Hesap hareketleri erişimi. Kayıtlar kalıcı olarak silinmez veya değiştirilmez;
 * düzeltme için ters kayıt (REVERSAL) ve gerekirse yeni kayıt eklenir.
 */
@Dao
interface LedgerEntryDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEntry(entry: LedgerEntryEntity): Long

    @Query("SELECT * FROM ledger_entries WHERE id = :entryId LIMIT 1")
    suspend fun getEntryById(entryId: Long): LedgerEntryEntity?

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM ledger_entries WHERE reverses_entry_id = :targetEntryId
        )
        """,
    )
    suspend fun existsReversalFor(targetEntryId: Long): Boolean

    @Query(
        """
        SELECT COALESCE(SUM(signed_amount_kurus), 0)
        FROM ledger_entries
        WHERE customer_id = :customerId
        """,
    )
    suspend fun getCustomerBalanceKurus(customerId: Long): Long

    @Query(
        """
        SELECT * FROM ledger_entries
        WHERE customer_id = :customerId
        ORDER BY entry_date_millis DESC, id DESC
        """,
    )
    fun observeEntriesForCustomer(customerId: Long): Flow<List<LedgerEntryEntity>>

    @Query(
        """
        SELECT le.* FROM ledger_entries le
        INNER JOIN customers c ON c.id = le.customer_id
        WHERE c.is_archived = 0
        ORDER BY le.customer_id ASC, le.entry_date_millis ASC, le.created_at_millis ASC, le.id ASC
        """,
    )
    suspend fun getActiveCustomerEntriesOnce(): List<LedgerEntryEntity>

    @Query(
        """
        SELECT le.* FROM ledger_entries le
        INNER JOIN customers c ON c.id = le.customer_id
        WHERE c.is_archived = 0
        ORDER BY le.customer_id ASC, le.entry_date_millis ASC, le.created_at_millis ASC, le.id ASC
        """,
    )
    fun observeActiveCustomerEntries(): Flow<List<LedgerEntryEntity>>

    // --- 5. Aşama: Yalnızca şifreli yedekleme ve atomik geri yükleme içindir ---

    @Query("SELECT * FROM ledger_entries ORDER BY id ASC")
    suspend fun getAllEntriesForBackup(): List<LedgerEntryEntity>

    @Query("SELECT COUNT(*) FROM ledger_entries")
    suspend fun getEntryCountForBackup(): Int

    @Query("DELETE FROM ledger_entries WHERE reverses_entry_id IS NOT NULL")
    suspend fun deleteAllReversalEntriesForRestore()

    @Query("DELETE FROM ledger_entries")
    suspend fun deleteAllRemainingEntriesForRestore()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEntriesForRestore(entries: List<LedgerEntryEntity>)
}
