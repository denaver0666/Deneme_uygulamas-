package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.domain.logic.CustomerGroupValidationResult
import com.yunusemredogan.veresiye.domain.logic.CustomerGroupValidator
import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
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
import com.yunusemredogan.veresiye.domain.repository.LedgerRepository
import com.yunusemredogan.veresiye.ui.customers.CustomerListViewModel
import com.yunusemredogan.veresiye.ui.detail.CustomerDetailViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class CustomerGroupAssignmentViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val fixedNow = LedgerDateUtil.toUtcMidnightMillis(2026, 6, 1) + 10 * 3_600_000L
    private val istanbulTz = TimeZone.getTimeZone("Europe/Istanbul")

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `existing v1_1_0 customer can be assigned changed and ungrouped from detail picker and immediately reflects in list filter`() =
        runTest(testDispatcher) {
            val legacyCustomer = Customer(
                id = 1L,
                name = "Ahmet Yılmaz",
                phone = "0532 111 22 33",
                isArchived = false,
                createdAtMillis = 1_000L,
                updatedAtMillis = 1_000L,
                accountType = AccountType.COMPANY,
                companyTitle = "Yılmaz Gıda Ltd. Şti.",
                taxOffice = "Kadıköy",
                taxNumber = "1234567890",
                groupId = null, // 1.1.0'dan gelen mevcut müşteri
            )
            val repo = GroupAwareFakeLedgerRepository(
                initialCustomers = listOf(legacyCustomer),
                initialGroups = listOf(
                    CustomerGroup(id = 10L, name = "İstanbul Toptan", createdAtMillis = 500L),
                    CustomerGroup(id = 20L, name = "Mahalle", createdAtMillis = 600L),
                ),
            )
            val listVm = CustomerListViewModel(repo, nowProvider = { fixedNow }, timeZoneProvider = { istanbulTz })
            val detailVm = CustomerDetailViewModel(repo, customerId = 1L, nowProvider = { fixedNow }, timeZoneProvider = { istanbulTz })
            advanceUntilIdle()

            // Başlangıçta müşteri grupsuz ve "İstanbul Toptan" filtresinde görünmüyor
            assertNull(detailVm.uiState.value.customerGroupName)
            listVm.openGroupManagementDialog()
            listVm.selectGroupFilterFromSheet(10L)
            advanceUntilIdle()
            assertNull(listVm.uiState.value.groupManagementDialog)
            assertEquals(10L, listVm.uiState.value.selectedGroupId)
            assertEquals(0, listVm.uiState.value.visibleCustomers.size)

            // 1) Müşteri detayındaki "Grup" satırından hızlı seçiciyle "İstanbul Toptan" ata
            detailVm.openGroupPicker()
            advanceUntilIdle()
            assertNotNull(detailVm.uiState.value.groupPicker)

            detailVm.assignCustomerGroup(10L)
            advanceUntilIdle()

            assertNull(detailVm.uiState.value.groupPicker)
            assertEquals("İstanbul Toptan", detailVm.uiState.value.customerGroupName)
            assertEquals(10L, detailVm.uiState.value.customer?.groupId)
            // Diğer firma bilgileri bozulmamalı
            assertEquals("Yılmaz Gıda Ltd. Şti.", detailVm.uiState.value.customer?.companyTitle)
            assertEquals("1234567890", detailVm.uiState.value.customer?.taxNumber)
            // Listeye ve aktif filtreye anında yansımalı
            assertEquals(listOf(1L), listVm.uiState.value.visibleCustomers.map { it.customer.id })

            // 2) Başka gruba ("Mahalle") değiştir
            detailVm.openGroupPicker()
            detailVm.assignCustomerGroup(20L)
            advanceUntilIdle()

            assertEquals("Mahalle", detailVm.uiState.value.customerGroupName)
            // "İstanbul Toptan" filtresinden düşmeli, "Mahalle" filtresinde görünmeli
            assertEquals(0, listVm.uiState.value.visibleCustomers.size)
            listVm.onGroupFilterSelected(20L)
            advanceUntilIdle()
            assertEquals(listOf(1L), listVm.uiState.value.visibleCustomers.map { it.customer.id })

            // 3) "Grupsuz" yap
            detailVm.openGroupPicker()
            detailVm.assignCustomerGroup(null)
            advanceUntilIdle()

            assertNull(detailVm.uiState.value.customerGroupName)
            assertNull(detailVm.uiState.value.customer?.groupId)
            assertEquals(0, listVm.uiState.value.visibleCustomers.size)
            listVm.onGroupFilterSelected(null)
            advanceUntilIdle()
            assertEquals(listOf(1L), listVm.uiState.value.visibleCustomers.map { it.customer.id })
        }

    @Test
    fun `existing customer edit form assigns changes and clears group and immediately reflects in list`() =
        runTest(testDispatcher) {
            val repo = GroupAwareFakeLedgerRepository(
                initialCustomers = listOf(
                    Customer(1L, "Ayşe Demir", null, false, 1_000L, 1_000L, groupId = null),
                ),
                initialGroups = listOf(
                    CustomerGroup(10L, "Perakende", 500L),
                    CustomerGroup(20L, "Toptan", 600L),
                ),
            )
            val listVm = CustomerListViewModel(repo, nowProvider = { fixedNow }, timeZoneProvider = { istanbulTz })
            val detailVm = CustomerDetailViewModel(repo, customerId = 1L, nowProvider = { fixedNow }, timeZoneProvider = { istanbulTz })
            advanceUntilIdle()

            // Düzenleme formundan grup ata
            detailVm.openEditCustomerDialog()
            detailVm.onEditCustomerGroupSelected(10L)
            detailVm.saveCustomerEdit()
            advanceUntilIdle()

            assertNull(detailVm.uiState.value.editCustomerDialog)
            assertEquals(10L, detailVm.uiState.value.customer?.groupId)
            assertEquals("Perakende", detailVm.uiState.value.customerGroupName)

            listVm.onGroupFilterSelected(10L)
            advanceUntilIdle()
            assertEquals(listOf(1L), listVm.uiState.value.visibleCustomers.map { it.customer.id })

            // Düzenleme formundan başka gruba değiştir
            detailVm.openEditCustomerDialog()
            detailVm.onEditCustomerGroupSelected(20L)
            detailVm.saveCustomerEdit()
            advanceUntilIdle()
            assertEquals("Toptan", detailVm.uiState.value.customerGroupName)
            assertEquals(0, listVm.uiState.value.visibleCustomers.size)

            // Düzenleme formundan "Grupsuz" yap
            detailVm.openEditCustomerDialog()
            detailVm.onEditCustomerGroupSelected(null)
            detailVm.saveCustomerEdit()
            advanceUntilIdle()
            assertNull(detailVm.uiState.value.customer?.groupId)
            assertNull(detailVm.uiState.value.customerGroupName)
        }

    @Test
    fun `unsaved inline group matching existing group Turkish case insensitively assigns existing without duplicate or error`() =
        runTest(testDispatcher) {
            val repo = GroupAwareFakeLedgerRepository(
                initialCustomers = listOf(
                    Customer(1L, "Mehmet Kaya", null, false, 1_000L, 1_000L, groupId = null),
                ),
                initialGroups = listOf(
                    CustomerGroup(10L, "İstanbul Toptan", 500L),
                ),
            )
            val listVm = CustomerListViewModel(repo, nowProvider = { fixedNow }, timeZoneProvider = { istanbulTz })
            val detailVm = CustomerDetailViewModel(repo, customerId = 1L, nowProvider = { fixedNow }, timeZoneProvider = { istanbulTz })
            advanceUntilIdle()

            // 1) Mevcut müşteri düzenlemede satır içi yeni grup alanına mevcut grubun adını
            //    farklı büyük/küçük harf ve boşluklarla yazıp '+' basmadan doğrudan Kaydet'e bas
            detailVm.openEditCustomerDialog()
            detailVm.onToggleEditFormInlineNewGroup()
            detailVm.onEditFormInlineNewGroupNameChange("   istanbul toptan   ")
            detailVm.saveCustomerEdit()
            advanceUntilIdle()

            // Yeni grup OLUŞTURULMAMALI, hata verilmemeli, mevcut 10L grubu atanmalı
            assertEquals(1, repo.groupsFlow.value.size)
            assertNull(detailVm.uiState.value.editCustomerDialog)
            assertEquals(10L, detailVm.uiState.value.customer?.groupId)
            assertEquals("İstanbul Toptan", detailVm.uiState.value.customerGroupName)

            // 2) Yeni müşteri ekleme formunda da aynı kural geçerli
            listVm.openAddCustomerDialog()
            listVm.onAddCustomerNameChange("Fatma Şahin")
            listVm.onToggleAddFormInlineNewGroup()
            listVm.onAddFormInlineNewGroupNameChange("  İSTANBUL TOPTAN  ")
            listVm.saveNewCustomer()
            advanceUntilIdle()

            assertEquals(1, repo.groupsFlow.value.size)
            assertNull(listVm.uiState.value.addDialog)
            val added = repo.customersFlow.value.first { it.name == "Fatma Şahin" }
            assertEquals(10L, added.groupId)
        }

    @Test
    fun `unsaved inline group with blank or too long name blocks save and shows clear error`() =
        runTest(testDispatcher) {
            val repo = GroupAwareFakeLedgerRepository(
                initialCustomers = listOf(
                    Customer(1L, "Mehmet Kaya", null, false, 1_000L, 1_000L, groupId = null),
                ),
            )
            val listVm = CustomerListViewModel(repo, nowProvider = { fixedNow }, timeZoneProvider = { istanbulTz })
            val detailVm = CustomerDetailViewModel(repo, customerId = 1L, nowProvider = { fixedNow }, timeZoneProvider = { istanbulTz })
            advanceUntilIdle()

            // Düzenlemede boş satır içi grup adı -> kayıt durur, açık hata
            detailVm.openEditCustomerDialog()
            detailVm.onToggleEditFormInlineNewGroup()
            detailVm.onEditFormInlineNewGroupNameChange("   ")
            detailVm.saveCustomerEdit()
            advanceUntilIdle()

            assertNotNull(detailVm.uiState.value.editCustomerDialog)
            assertEquals(R.string.error_group_name_blank, detailVm.uiState.value.editCustomerDialog?.inlineNewGroupErrorRes)
            assertNull(detailVm.uiState.value.customer?.groupId)

            // Düzenlemede 41+ karakter satır içi grup adı -> kayıt durur, açık hata
            detailVm.onEditFormInlineNewGroupNameChange("A".repeat(41))
            detailVm.saveCustomerEdit()
            advanceUntilIdle()

            assertNotNull(detailVm.uiState.value.editCustomerDialog)
            assertEquals(R.string.error_group_name_too_long, detailVm.uiState.value.editCustomerDialog?.inlineNewGroupErrorRes)
            assertEquals(0, repo.groupsFlow.value.size)

            // Yeni müşteri eklemede boş / 41+ karakter -> kayıt durur, müşteri eklenmez
            listVm.openAddCustomerDialog()
            listVm.onAddCustomerNameChange("Yeni Müşteri")
            listVm.onToggleAddFormInlineNewGroup()
            listVm.onAddFormInlineNewGroupNameChange(" ")
            listVm.saveNewCustomer()
            advanceUntilIdle()

            assertNotNull(listVm.uiState.value.addDialog)
            assertEquals(R.string.error_group_name_blank, listVm.uiState.value.addDialog?.inlineNewGroupErrorRes)
            assertEquals(1, repo.customersFlow.value.size)

            listVm.onAddFormInlineNewGroupNameChange("B".repeat(41))
            listVm.saveNewCustomer()
            advanceUntilIdle()

            assertNotNull(listVm.uiState.value.addDialog)
            assertEquals(R.string.error_group_name_too_long, listVm.uiState.value.addDialog?.inlineNewGroupErrorRes)
            assertEquals(1, repo.customersFlow.value.size)
        }

    @Test
    fun `unsaved inline brand new valid group name creates group and assigns it on save`() =
        runTest(testDispatcher) {
            val repo = GroupAwareFakeLedgerRepository(
                initialCustomers = listOf(
                    Customer(1L, "Hasan Ak", null, false, 1_000L, 1_000L, groupId = null),
                ),
            )
            val detailVm = CustomerDetailViewModel(repo, customerId = 1L, nowProvider = { fixedNow }, timeZoneProvider = { istanbulTz })
            advanceUntilIdle()

            detailVm.openEditCustomerDialog()
            detailVm.onToggleEditFormInlineNewGroup()
            detailVm.onEditFormInlineNewGroupNameChange("Fırın Bayileri")
            detailVm.saveCustomerEdit()
            advanceUntilIdle()

            assertNull(detailVm.uiState.value.editCustomerDialog)
            assertEquals(1, repo.groupsFlow.value.size)
            assertEquals("Fırın Bayileri", detailVm.uiState.value.customerGroupName)
            assertEquals(repo.groupsFlow.value.first().id, detailVm.uiState.value.customer?.groupId)
        }

    @Test
    fun `creating new customer with selected group continues working and deleting group ungroups customers`() =
        runTest(testDispatcher) {
            val repo = GroupAwareFakeLedgerRepository(
                initialGroups = listOf(CustomerGroup(10L, "Şarküteri", 500L)),
            )
            val listVm = CustomerListViewModel(repo, nowProvider = { fixedNow }, timeZoneProvider = { istanbulTz })
            advanceUntilIdle()

            listVm.openAddCustomerDialog()
            listVm.onAddCustomerNameChange("Zeynep Çelik")
            listVm.onAddCustomerGroupSelected(10L)
            listVm.saveNewCustomer()
            advanceUntilIdle()

            assertNull(listVm.uiState.value.addDialog)
            listVm.openGroupManagementDialog()
            listVm.selectGroupFilterFromSheet(10L)
            advanceUntilIdle()
            assertEquals(listOf("Zeynep Çelik"), listVm.uiState.value.visibleCustomers.map { it.customer.name })

            // Grubu silince müşteri silinmez, grupsuz kalır ve filtre temizlenir
            listVm.openGroupManagementDialog()
            listVm.requestDeleteGroup(CustomerGroup(10L, "Şarküteri", 500L))
            listVm.confirmDeleteGroup()
            advanceUntilIdle()

            assertNull(listVm.uiState.value.selectedGroupId)
            assertEquals(1, repo.customersFlow.value.size)
            assertNull(repo.customersFlow.value.first().groupId)
            assertEquals(listOf("Zeynep Çelik"), listVm.uiState.value.visibleCustomers.map { it.customer.name })
        }

    private class GroupAwareFakeLedgerRepository(
        initialCustomers: List<Customer> = emptyList(),
        initialGroups: List<CustomerGroup> = emptyList(),
    ) : LedgerRepository {
        val customersFlow = MutableStateFlow(initialCustomers)
        val groupsFlow = MutableStateFlow(CustomerGroupValidator.sortGroupsTurkish(initialGroups))
        private val entriesFlow = MutableStateFlow<List<LedgerEntry>>(emptyList())
        private var nextCustomerId = (initialCustomers.maxOfOrNull { it.id } ?: 0L) + 1L
        private var nextGroupId = (initialGroups.maxOfOrNull { it.id } ?: 0L) + 1L

        override fun observeCustomersWithBalance(includeArchived: Boolean): Flow<List<CustomerWithBalance>> =
            combine(customersFlow, entriesFlow) { customers, entries ->
                customers
                    .filter { includeArchived || !it.isArchived }
                    .map { customer ->
                        val balance = entries.filter { it.customerId == customer.id }.sumOf { it.signedAmountKurus }
                        CustomerWithBalance(customer = customer, balanceKurus = balance)
                    }
            }

        override fun observeCustomer(customerId: Long): Flow<Customer?> =
            customersFlow.map { list -> list.firstOrNull { it.id == customerId } }

        override fun observeCustomerEntries(customerId: Long): Flow<List<LedgerEntry>> =
            entriesFlow.map { list -> list.filter { it.customerId == customerId } }

        override fun observeActiveTotalReceivableKurus(): Flow<Long> = MutableStateFlow(0L)

        override fun observeActiveCustomerEntries(): Flow<List<LedgerEntry>> = entriesFlow

        override fun observeGroups(): Flow<List<CustomerGroup>> = groupsFlow

        override suspend fun getCustomerBalanceKurus(customerId: Long): Long = 0L

        override suspend fun addGroup(name: String, nowMillis: Long): GroupMutationResult {
            val validation = CustomerGroupValidator.validate(name, groupsFlow.value)
            return when (validation) {
                is CustomerGroupValidationResult.Invalid -> GroupMutationResult.ValidationError(validation.error)
                is CustomerGroupValidationResult.Valid -> {
                    val id = nextGroupId++
                    val created = CustomerGroup(id = id, name = validation.normalizedName, createdAtMillis = nowMillis)
                    groupsFlow.update { CustomerGroupValidator.sortGroupsTurkish(it + created) }
                    GroupMutationResult.Success(id)
                }
            }
        }

        override suspend fun renameGroup(groupId: Long, newName: String): GroupMutationResult {
            val existing = groupsFlow.value.firstOrNull { it.id == groupId } ?: return GroupMutationResult.GroupNotFound
            val validation = CustomerGroupValidator.validate(newName, groupsFlow.value, excludingGroupId = groupId)
            return when (validation) {
                is CustomerGroupValidationResult.Invalid -> GroupMutationResult.ValidationError(validation.error)
                is CustomerGroupValidationResult.Valid -> {
                    groupsFlow.update { list ->
                        CustomerGroupValidator.sortGroupsTurkish(
                            list.map { if (it.id == existing.id) it.copy(name = validation.normalizedName) else it },
                        )
                    }
                    GroupMutationResult.Success(existing.id)
                }
            }
        }

        override suspend fun deleteGroup(groupId: Long): DeleteGroupResult {
            if (groupsFlow.value.none { it.id == groupId }) return DeleteGroupResult.GroupNotFound
            groupsFlow.update { list -> list.filterNot { it.id == groupId } }
            customersFlow.update { list ->
                list.map { if (it.groupId == groupId) it.copy(groupId = null) else it }
            }
            return DeleteGroupResult.Deleted
        }

        override suspend fun addCustomer(
            name: String,
            phone: String?,
            nowMillis: Long,
            accountType: AccountType,
            companyTitle: String?,
            taxOffice: String?,
            taxNumber: String?,
            groupId: Long?,
        ): CustomerMutationResult {
            val id = nextCustomerId++
            val resolvedGroupId = groupId?.takeIf { gid -> groupsFlow.value.any { it.id == gid } }
            val created = Customer(
                id = id,
                name = name.trim(),
                phone = phone?.trim()?.ifEmpty { null },
                isArchived = false,
                createdAtMillis = nowMillis,
                updatedAtMillis = nowMillis,
                accountType = accountType,
                companyTitle = companyTitle?.trim()?.ifEmpty { null },
                taxOffice = taxOffice?.trim()?.ifEmpty { null },
                taxNumber = taxNumber?.trim()?.ifEmpty { null },
                groupId = resolvedGroupId,
            )
            customersFlow.update { it + created }
            return CustomerMutationResult.Success(id)
        }

        override suspend fun updateCustomer(
            customerId: Long,
            name: String,
            phone: String?,
            nowMillis: Long,
            accountType: AccountType,
            companyTitle: String?,
            taxOffice: String?,
            taxNumber: String?,
            groupId: Long?,
        ): CustomerMutationResult {
            val existing = customersFlow.value.firstOrNull { it.id == customerId }
                ?: return CustomerMutationResult.CustomerNotFound
            val resolvedGroupId = groupId?.takeIf { gid -> groupsFlow.value.any { it.id == gid } }
            val updated = existing.copy(
                name = name.trim(),
                phone = phone?.trim()?.ifEmpty { null },
                updatedAtMillis = nowMillis,
                accountType = accountType,
                companyTitle = companyTitle?.trim()?.ifEmpty { null },
                taxOffice = taxOffice?.trim()?.ifEmpty { null },
                taxNumber = taxNumber?.trim()?.ifEmpty { null },
                groupId = resolvedGroupId,
            )
            customersFlow.update { list -> list.map { if (it.id == customerId) updated else it } }
            return CustomerMutationResult.Success(customerId)
        }

        override suspend fun archiveCustomer(customerId: Long, nowMillis: Long): ArchiveCustomerResult =
            ArchiveCustomerResult.Archived

        override suspend fun unarchiveCustomer(customerId: Long, nowMillis: Long): UnarchiveCustomerResult =
            UnarchiveCustomerResult.Unarchived

        override suspend fun addDebt(
            customerId: Long,
            amountKurus: Long,
            entryDateMillis: Long,
            dueDateMillis: Long?,
            note: String?,
            nowMillis: Long,
        ): EntryMutationResult = EntryMutationResult.Success(1L)

        override suspend fun addPayment(
            customerId: Long,
            amountKurus: Long,
            entryDateMillis: Long,
            note: String?,
            nowMillis: Long,
            paymentMethod: PaymentMethod?,
        ): EntryMutationResult = EntryMutationResult.Success(1L)

        override suspend fun addPaymentCappedToCurrentDebt(
            customerId: Long,
            tenderedAmountKurus: Long,
            entryDateMillis: Long,
            note: String?,
            nowMillis: Long,
            paymentMethod: PaymentMethod?,
        ): CappedPaymentResult = CappedPaymentResult.NoDebtToPay

        override suspend fun addRefund(
            customerId: Long,
            amountKurus: Long,
            entryDateMillis: Long,
            note: String?,
            nowMillis: Long,
        ): EntryMutationResult = EntryMutationResult.Success(1L)

        override suspend fun reverseEntry(
            entryId: Long,
            reasonNote: String?,
            nowMillis: Long,
        ): EntryMutationResult = EntryMutationResult.Success(1L)

        override suspend fun correctEntry(
            originalEntryId: Long,
            newEntryType: LedgerEntryType,
            newAmountKurus: Long,
            newEntryDateMillis: Long,
            newDueDateMillis: Long?,
            newNote: String?,
            reversalNote: String?,
            nowMillis: Long,
            newPaymentMethod: PaymentMethod?,
        ): CorrectionResult = CorrectionResult.Success(1L, 2L)
    }
}
