package com.yunusemredogan.veresiye.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Müşteri tablosu erişimi. Kalıcı silme (DELETE) sorgusu kasıtlı olarak tanımlanmamıştır.
 */
@Dao
interface CustomerDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCustomer(customer: CustomerEntity): Long

    @Query(
        """
        UPDATE customers
        SET name = :name,
            phone = :phone,
            account_type = :accountType,
            company_title = :companyTitle,
            tax_office = :taxOffice,
            tax_number = :taxNumber,
            group_id = :groupId,
            updated_at_millis = :updatedAtMillis
        WHERE id = :customerId
        """,
    )
    suspend fun updateCustomerDetails(
        customerId: Long,
        name: String,
        phone: String?,
        accountType: com.yunusemredogan.veresiye.domain.model.AccountType,
        companyTitle: String?,
        taxOffice: String?,
        taxNumber: String?,
        groupId: Long?,
        updatedAtMillis: Long,
    ): Int

    @Query("UPDATE customers SET group_id = NULL WHERE group_id = :groupId")
    suspend fun clearGroupForCustomers(groupId: Long): Int

    @Query(
        """
        UPDATE customers
        SET is_archived = :isArchived, updated_at_millis = :updatedAtMillis
        WHERE id = :customerId
        """,
    )
    suspend fun setArchived(
        customerId: Long,
        isArchived: Boolean,
        updatedAtMillis: Long,
    ): Int

    @Query("SELECT * FROM customers WHERE id = :customerId LIMIT 1")
    suspend fun getCustomerById(customerId: Long): CustomerEntity?

    @Query("SELECT * FROM customers WHERE id = :customerId LIMIT 1")
    fun observeCustomerById(customerId: Long): Flow<CustomerEntity?>

    @Query(
        """
        SELECT c.*, COALESCE(SUM(le.signed_amount_kurus), 0) AS balance_kurus
        FROM customers c
        LEFT JOIN ledger_entries le ON le.customer_id = c.id
        WHERE (:includeArchived = 1 OR c.is_archived = 0)
        GROUP BY c.id
        ORDER BY c.is_archived ASC, c.name COLLATE NOCASE ASC
        """,
    )
    fun observeCustomersWithBalance(includeArchived: Boolean): Flow<List<CustomerWithBalanceRow>>

    @Query(
        """
        SELECT COALESCE(SUM(customer_balance), 0)
        FROM (
            SELECT COALESCE(SUM(le.signed_amount_kurus), 0) AS customer_balance
            FROM customers c
            LEFT JOIN ledger_entries le ON le.customer_id = c.id
            WHERE c.is_archived = 0
            GROUP BY c.id
            HAVING customer_balance > 0
        )
        """,
    )
    fun observeActiveTotalReceivableKurus(): Flow<Long>

    @Query("SELECT * FROM customers WHERE is_archived = 0")
    suspend fun getActiveCustomersOnce(): List<CustomerEntity>

    // --- 5. Aşama: Yalnızca şifreli yedekleme ve atomik geri yükleme içindir ---

    @Query("SELECT * FROM customers ORDER BY id ASC")
    suspend fun getAllCustomersForBackup(): List<CustomerEntity>

    @Query("SELECT COUNT(*) FROM customers")
    suspend fun getCustomerCountForBackup(): Int

    @Query("DELETE FROM customers")
    suspend fun deleteAllCustomersForRestore()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCustomersForRestore(customers: List<CustomerEntity>)
}
