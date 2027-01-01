package com.yunusemredogan.veresiye.domain.repository

import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.ArchiveCustomerResult
import com.yunusemredogan.veresiye.domain.model.CappedPaymentResult
import com.yunusemredogan.veresiye.domain.model.CorrectionResult
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import com.yunusemredogan.veresiye.domain.model.CustomerMutationResult
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.DeleteGroupResult
import com.yunusemredogan.veresiye.domain.model.EntryMutationResult
import com.yunusemredogan.veresiye.domain.model.GroupMutationResult
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.PaymentMethod
import com.yunusemredogan.veresiye.domain.model.UnarchiveCustomerResult
import kotlinx.coroutines.flow.Flow

/**
 * Veri erişim arayüzü.
 * İlk sürümde tamamen yerel şifreli Room veritabanıyla çalışır; ileride ekranlara dokunmadan
 * isteğe bağlı kimlik doğrulamalı HTTPS sunucu katmanı bu arayüzün arkasına eklenebilir.
 * Kalıcı müşteri/hareket silme (delete) yöntemi kasıtlı olarak yoktur; yalnızca müşteri grubu
 * etiketi kaldırılabilir ve bağlı müşteriler grupsuz kalır.
 */
interface LedgerRepository {
    fun observeCustomersWithBalance(includeArchived: Boolean = false): Flow<List<CustomerWithBalance>>
    fun observeCustomer(customerId: Long): Flow<Customer?>
    fun observeCustomerEntries(customerId: Long): Flow<List<LedgerEntry>>
    fun observeActiveTotalReceivableKurus(): Flow<Long>
    fun observeActiveCustomerEntries(): Flow<List<LedgerEntry>>
    fun observeGroups(): Flow<List<CustomerGroup>>

    suspend fun getCustomerBalanceKurus(customerId: Long): Long

    suspend fun addGroup(
        name: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): GroupMutationResult

    suspend fun renameGroup(
        groupId: Long,
        newName: String,
    ): GroupMutationResult

    suspend fun deleteGroup(
        groupId: Long,
    ): DeleteGroupResult

    suspend fun addCustomer(
        name: String,
        phone: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
        accountType: AccountType = AccountType.INDIVIDUAL,
        companyTitle: String? = null,
        taxOffice: String? = null,
        taxNumber: String? = null,
        groupId: Long? = null,
    ): CustomerMutationResult

    suspend fun updateCustomer(
        customerId: Long,
        name: String,
        phone: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
        accountType: AccountType = AccountType.INDIVIDUAL,
        companyTitle: String? = null,
        taxOffice: String? = null,
        taxNumber: String? = null,
        groupId: Long? = null,
    ): CustomerMutationResult

    suspend fun archiveCustomer(
        customerId: Long,
        nowMillis: Long = System.currentTimeMillis(),
    ): ArchiveCustomerResult

    suspend fun unarchiveCustomer(
        customerId: Long,
        nowMillis: Long = System.currentTimeMillis(),
    ): UnarchiveCustomerResult

    suspend fun addDebt(
        customerId: Long,
        amountKurus: Long,
        entryDateMillis: Long,
        dueDateMillis: Long? = null,
        note: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ): EntryMutationResult

    suspend fun addPayment(
        customerId: Long,
        amountKurus: Long,
        entryDateMillis: Long,
        note: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
        paymentMethod: PaymentMethod? = null,
    ): EntryMutationResult

    suspend fun addPaymentCappedToCurrentDebt(
        customerId: Long,
        tenderedAmountKurus: Long,
        entryDateMillis: Long,
        note: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
        paymentMethod: PaymentMethod? = null,
    ): CappedPaymentResult

    suspend fun addRefund(
        customerId: Long,
        amountKurus: Long,
        entryDateMillis: Long,
        note: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ): EntryMutationResult

    suspend fun reverseEntry(
        entryId: Long,
        reasonNote: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ): EntryMutationResult

    suspend fun correctEntry(
        originalEntryId: Long,
        newEntryType: LedgerEntryType,
        newAmountKurus: Long,
        newEntryDateMillis: Long,
        newDueDateMillis: Long? = null,
        newNote: String? = null,
        reversalNote: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
        newPaymentMethod: PaymentMethod? = null,
    ): CorrectionResult
}
