package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.domain.logic.CustomerListRules
import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
import com.yunusemredogan.veresiye.domain.logic.RefundEntryRules
import com.yunusemredogan.veresiye.domain.model.ArchiveCustomerResult
import com.yunusemredogan.veresiye.domain.model.CappedPaymentResult
import com.yunusemredogan.veresiye.domain.model.CorrectionResult
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerMutationResult
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.EntryMutationResult
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.UnarchiveCustomerResult
import com.yunusemredogan.veresiye.domain.repository.LedgerRepository
import com.yunusemredogan.veresiye.ui.customers.CustomerListViewModel
import com.yunusemredogan.veresiye.ui.detail.CustomerDetailViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class StageThreeRefinementTest {

    private val testDispatcher = StandardTestDispatcher()
    private val fixedNow = LedgerDateUtil.toUtcMidnightMillis(2026, 5, 15) + 12 * 3_600_000L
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
    fun `customer sorting puts highest debtors first then sorts rest alphabetically in Turkish`() {
        val customers = listOf(
            customerWithBalance(1L, "Zeynep Ak", 0L),
            customerWithBalance(2L, "Çetin Demir", 10_000L),
            customerWithBalance(3L, "Ahmet Yılmaz", 25_000L),
            customerWithBalance(4L, "Şakir Öz", -5_000L),
            customerWithBalance(5L, "İsmail Kaya", 10_000L),
            customerWithBalance(6L, "Bora Can", 0L),
            customerWithBalance(7L, "Cemil Ak", -1_000L),
        )

        val sorted = CustomerListRules.sortCustomers(customers)
        assertEquals(
            listOf(
                "Ahmet Yılmaz", // 250 TL borç (en yüksek)
                "Çetin Demir",  // 100 TL borç (eşit borç -> Ç < İ)
                "İsmail Kaya",  // 100 TL borç
                "Bora Can",     // borçlu değil -> B
                "Cemil Ak",     // borçlu değil -> C
                "Şakir Öz",     // borçlu değil -> Ş
                "Zeynep Ak",    // borçlu değil -> Z
            ),
            sorted.map { it.customer.name },
        )
    }

    @Test
    fun `duplicate customer name check matches archived customers Turkish case insensitively`() = runTest(testDispatcher) {
        val repo = InMemoryFakeLedgerRepository(
            initialCustomers = listOf(
                Customer(1L, "İsmail Işık", null, isArchived = false, createdAtMillis = 1L, updatedAtMillis = 1L),
                Customer(2L, "Şakir Özdemir", null, isArchived = true, createdAtMillis = 1L, updatedAtMillis = 1L),
            ),
        )
        val viewModel = CustomerListViewModel(repository = repo, nowProvider = { fixedNow })
        advanceUntilIdle()

        // Arşivli müşteriyle Türkçe büyük/küçük harf duyarsız çakışma
        viewModel.openAddCustomerDialog()
        viewModel.onAddCustomerNameChange("  şakir   ÖZDEMİR ")
        viewModel.saveNewCustomer()
        advanceUntilIdle()

        val warning = viewModel.uiState.value.duplicateWarning
        assertNotNull("Arşivli müşteriyle aynı isim uyarısı açılmalı", warning)
        assertTrue(warning!!.hasArchivedMatch)
        assertFalse(warning.hasActiveMatch)
        assertEquals(2, repo.customersFlow.value.size)

        // Vazgeç -> uyarı kapanır, form açık kalır ve kayıt yapılmaz
        viewModel.dismissDuplicateWarning()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.duplicateWarning)
        assertNotNull(viewModel.uiState.value.addDialog)
        assertEquals(2, repo.customersFlow.value.size)

        // Tekrar kaydet -> "Yine de ekle" onaylanınca kaydedilir
        viewModel.saveNewCustomer()
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.duplicateWarning)

        viewModel.confirmDuplicateAddCustomer()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.duplicateWarning)
        assertNull(viewModel.uiState.value.addDialog)
        assertEquals(3, repo.customersFlow.value.size)
    }

    @Test
    fun `overpayment with positive debt shows all 3 options and return change records only debt`() = runTest(testDispatcher) {
        val repo = InMemoryFakeLedgerRepository(
            initialCustomers = listOf(
                Customer(1L, "Ali Veli", null, false, 1L, 1L),
            ),
            initialEntries = listOf(
                LedgerEntry(10L, 1L, LedgerEntryType.DEBT, 10_000L, fixedNow, null, "Ekmek", null, fixedNow),
            ),
        )
        val viewModel = CustomerDetailViewModel(
            repository = repo,
            customerId = 1L,
            nowProvider = { fixedNow },
            timeZoneProvider = { istanbulTz },
        )
        advanceUntilIdle()

        viewModel.openAddPaymentDialog()
        viewModel.onAmountInputChange("150,00")
        viewModel.saveEntry()
        advanceUntilIdle()

        val overpay = viewModel.uiState.value.overpaymentDialog
        assertNotNull("Fazla tahsilat onay penceresi açılmalı", overpay)
        assertTrue("Borç olduğu için para üstü seçeneği görünmeli", overpay!!.canReturnChange)
        assertEquals(15_000L, overpay.enteredAmountKurus)
        assertEquals(10_000L, overpay.currentDebtKurus)
        assertEquals(5_000L, overpay.excessAmountKurus)

        // c) Vazgeç, tutarı düzelteyim -> onay kapanır, form 150,00 ile açık kalır
        viewModel.dismissOverpaymentDialog()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.overpaymentDialog)
        assertEquals("150,00", viewModel.uiState.value.entryDialog?.amountInput)

        // Tekrar kaydet -> b) Para üstünü geri verdim -> yalnızca 100 TL tahsilat kaydedilir, bakiye 0 olur
        viewModel.saveEntry()
        advanceUntilIdle()
        viewModel.confirmOverpaymentReturnChange()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.overpaymentDialog)
        assertNull(viewModel.uiState.value.entryDialog)
        assertEquals(0L, viewModel.uiState.value.balanceKurus)
        assertEquals(10_000L, repo.lastCappedRecordedKurus)
        assertEquals(5_000L, repo.lastCappedChangeKurus)
    }

    @Test
    fun `overpayment with zero debt hides return change option and keep credit records full amount`() = runTest(testDispatcher) {
        val repo = InMemoryFakeLedgerRepository(
            initialCustomers = listOf(
                Customer(1L, "Ayşe Demir", null, false, 1L, 1L),
            ),
            initialEntries = emptyList(),
        )
        val viewModel = CustomerDetailViewModel(
            repository = repo,
            customerId = 1L,
            nowProvider = { fixedNow },
            timeZoneProvider = { istanbulTz },
        )
        advanceUntilIdle()

        viewModel.openAddPaymentDialog()
        viewModel.onAmountInputChange("50,00")
        viewModel.saveEntry()
        advanceUntilIdle()

        val overpay = viewModel.uiState.value.overpaymentDialog
        assertNotNull(overpay)
        assertFalse("Borç yoksa para üstünü geri verdim seçeneği gizli olmalı", overpay!!.canReturnChange)

        // a) Fazlası müşterinin alacağı olarak kalsın -> -50,00 TL bakiye
        viewModel.confirmOverpaymentKeepCredit()
        advanceUntilIdle()
        assertEquals(-5_000L, viewModel.uiState.value.balanceKurus)
    }

    @Test
    fun `refund flow enforces credit limit, saves DEBT with Para iadesi note, and blocks correction`() = runTest(testDispatcher) {
        val repo = InMemoryFakeLedgerRepository(
            initialCustomers = listOf(
                Customer(1L, "Hasan Kaya", null, false, 1L, 1L),
            ),
            initialEntries = listOf(
                LedgerEntry(10L, 1L, LedgerEntryType.PAYMENT, -5_000L, fixedNow, null, "Peşin", null, fixedNow),
            ),
        )
        val viewModel = CustomerDetailViewModel(
            repository = repo,
            customerId = 1L,
            nowProvider = { fixedNow },
            timeZoneProvider = { istanbulTz },
        )
        advanceUntilIdle()

        // 50 TL alacağı var; 60 TL iade reddedilmeli
        viewModel.openAddRefundDialog()
        viewModel.onAmountInputChange("60,00")
        viewModel.saveEntry()
        advanceUntilIdle()
        assertEquals(R.string.error_refund_exceeds_credit, viewModel.uiState.value.entryDialog?.amountErrorRes)
        assertEquals(-5_000L, viewModel.uiState.value.balanceKurus)

        // 50 TL iade kabul edilmeli -> DEBT türü, vadesiz, "Para iadesi" notuyla bakiye 0 olur
        viewModel.onAmountInputChange("50,00")
        viewModel.onNoteInputChange("Elden verildi")
        viewModel.saveEntry()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.entryDialog)
        assertEquals(0L, viewModel.uiState.value.balanceKurus)
        val refundEntry = repo.entriesFlow.value.last()
        assertEquals(LedgerEntryType.DEBT, refundEntry.entryType)
        assertEquals(5_000L, refundEntry.signedAmountKurus)
        assertNull(refundEntry.dueDateMillis)
        assertEquals("Para iadesi - Elden verildi", refundEntry.note)
        assertTrue(RefundEntryRules.isRefundEntry(refundEntry))

        // Para iadesi kaydında Düzelt kapalı olmalı
        viewModel.openCorrectEntryDialog(refundEntry)
        advanceUntilIdle()
        assertNull("Para iadesi kaydı için düzeltme penceresi açılmamalı", viewModel.uiState.value.entryDialog)

        // Ancak İptal Et açık olmalı
        viewModel.openReversalDialog(refundEntry)
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.reversalDialog)
    }

    @Test
    fun `database write failure never crashes and keeps every form or dialog open with error message`() = runTest(testDispatcher) {
        val repo = InMemoryFakeLedgerRepository(
            initialCustomers = listOf(
                Customer(1L, "Test Müşteri", "0532 000 00 00", false, 1L, 1L),
                Customer(2L, "Arşivli Müşteri", null, true, 1L, 1L),
            ),
            initialEntries = listOf(
                LedgerEntry(10L, 1L, LedgerEntryType.DEBT, 5_000L, fixedNow, null, "Borç", null, fixedNow),
            ),
            throwOnWrite = true,
        )

        // 1. Yeni müşteri ekleme hatası
        val listVm = CustomerListViewModel(repository = repo, nowProvider = { fixedNow })
        advanceUntilIdle()
        listVm.openAddCustomerDialog()
        listVm.onAddCustomerNameChange("Yeni Kişi")
        listVm.saveNewCustomer()
        advanceUntilIdle()
        assertNotNull("Hata halinde müşteri ekleme formu açık kalmalı", listVm.uiState.value.addDialog)
        assertEquals("Yeni Kişi", listVm.uiState.value.addDialog?.name)
        assertEquals(R.string.error_database_write_failed, listVm.uiState.value.addDialog?.submitErrorRes)
        assertFalse(listVm.uiState.value.addDialog!!.isSubmitting)

        val detailVm = CustomerDetailViewModel(
            repository = repo,
            customerId = 1L,
            nowProvider = { fixedNow },
            timeZoneProvider = { istanbulTz },
        )
        advanceUntilIdle()

        // 2. Borç ekleme hatası
        detailVm.openAddDebtDialog()
        detailVm.onAmountInputChange("40,00")
        detailVm.saveEntry()
        advanceUntilIdle()
        assertNotNull(detailVm.uiState.value.entryDialog)
        assertEquals("40,00", detailVm.uiState.value.entryDialog?.amountInput)
        assertEquals(R.string.error_database_write_failed, detailVm.uiState.value.entryDialog?.submitErrorRes)
        detailVm.dismissEntryDialog()

        // 3. İptal etme hatası
        val entry = repo.entriesFlow.value.first()
        detailVm.openReversalDialog(entry)
        detailVm.onReversalReasonChange("Yanlış kayıt")
        detailVm.confirmReversal()
        advanceUntilIdle()
        assertNotNull(detailVm.uiState.value.reversalDialog)
        assertEquals("Yanlış kayıt", detailVm.uiState.value.reversalDialog?.reason)
        assertEquals(R.string.error_database_write_failed, detailVm.uiState.value.reversalDialog?.submitErrorRes)
        detailVm.dismissReversalDialog()

        // 4. Düzeltme hatası
        detailVm.openCorrectEntryDialog(entry)
        detailVm.onAmountInputChange("60,00")
        detailVm.saveEntry()
        advanceUntilIdle()
        assertNotNull(detailVm.uiState.value.entryDialog)
        assertEquals("60,00", detailVm.uiState.value.entryDialog?.amountInput)
        assertEquals(R.string.error_database_write_failed, detailVm.uiState.value.entryDialog?.submitErrorRes)
        detailVm.dismissEntryDialog()

        // 5. Müşteri düzenleme hatası
        detailVm.openEditCustomerDialog()
        detailVm.onEditCustomerNameChange("Güncel İsim")
        detailVm.saveCustomerEdit()
        advanceUntilIdle()
        assertNotNull(detailVm.uiState.value.editCustomerDialog)
        assertEquals("Güncel İsim", detailVm.uiState.value.editCustomerDialog?.name)
        assertEquals(R.string.error_database_write_failed, detailVm.uiState.value.editCustomerDialog?.submitErrorRes)
        detailVm.dismissEditCustomerDialog()

        // 6. Arşivden çıkarma hatası (Müşteri 2 arşivli)
        val archivedVm = CustomerDetailViewModel(
            repository = repo,
            customerId = 2L,
            nowProvider = { fixedNow },
            timeZoneProvider = { istanbulTz },
        )
        advanceUntilIdle()
        archivedVm.requestArchiveToggle()
        archivedVm.confirmArchiveToggle()
        advanceUntilIdle()
        assertNotNull(archivedVm.uiState.value.archiveDialog)
        assertEquals(R.string.error_database_write_failed, archivedVm.uiState.value.archiveDialog?.submitErrorRes)

        // 7. Arşivleme hatası (bakiyesi 0 olan müşteri 3)
        repo.customersFlow.value = repo.customersFlow.value + Customer(3L, "Sıfır Bakiye", null, false, 1L, 1L)
        val zeroVm = CustomerDetailViewModel(
            repository = repo,
            customerId = 3L,
            nowProvider = { fixedNow },
            timeZoneProvider = { istanbulTz },
        )
        advanceUntilIdle()
        zeroVm.requestArchiveToggle()
        zeroVm.confirmArchiveToggle()
        advanceUntilIdle()
        assertNotNull(zeroVm.uiState.value.archiveDialog)
        assertEquals(R.string.error_database_write_failed, zeroVm.uiState.value.archiveDialog?.submitErrorRes)
    }

    private fun customerWithBalance(id: Long, name: String, balanceKurus: Long): CustomerWithBalance {
        return CustomerWithBalance(
            customer = Customer(id, name, null, false, 1L, 1L),
            balanceKurus = balanceKurus,
        )
    }

    private class InMemoryFakeLedgerRepository(
        initialCustomers: List<Customer> = emptyList(),
        initialEntries: List<LedgerEntry> = emptyList(),
        private val throwOnWrite: Boolean = false,
    ) : LedgerRepository {
        val customersFlow = MutableStateFlow(initialCustomers)
        val entriesFlow = MutableStateFlow(initialEntries)
        private var nextId = 100L

        var lastCappedRecordedKurus: Long? = null
        var lastCappedChangeKurus: Long? = null

        private fun failIfConfigured() {
            if (throwOnWrite) throw IllegalStateException("Simulated SQLite write error")
        }

        override fun observeCustomersWithBalance(includeArchived: Boolean): Flow<List<CustomerWithBalance>> {
            return customersFlow.map { customers ->
                customers
                    .filter { includeArchived || !it.isArchived }
                    .map { customer ->
                        val balance = entriesFlow.value
                            .filter { it.customerId == customer.id }
                            .sumOf { it.signedAmountKurus }
                        CustomerWithBalance(customer, balance)
                    }
            }
        }

        override fun observeCustomer(customerId: Long): Flow<Customer?> {
            return customersFlow.map { list -> list.firstOrNull { it.id == customerId } }
        }

        override fun observeCustomerEntries(customerId: Long): Flow<List<LedgerEntry>> {
            return entriesFlow.map { list -> list.filter { it.customerId == customerId } }
        }

        override fun observeActiveTotalReceivableKurus(): Flow<Long> = MutableStateFlow(0L)

        override fun observeActiveCustomerEntries(): Flow<List<LedgerEntry>> = entriesFlow

        override fun observeGroups(): Flow<List<com.yunusemredogan.veresiye.domain.model.CustomerGroup>> =
            MutableStateFlow(emptyList())

        override suspend fun getCustomerBalanceKurus(customerId: Long): Long {
            return entriesFlow.value.filter { it.customerId == customerId }.sumOf { it.signedAmountKurus }
        }

        override suspend fun addGroup(
            name: String,
            nowMillis: Long,
        ): com.yunusemredogan.veresiye.domain.model.GroupMutationResult {
            failIfConfigured()
            return com.yunusemredogan.veresiye.domain.model.GroupMutationResult.Success(nextId++)
        }

        override suspend fun renameGroup(
            groupId: Long,
            newName: String,
        ): com.yunusemredogan.veresiye.domain.model.GroupMutationResult {
            failIfConfigured()
            return com.yunusemredogan.veresiye.domain.model.GroupMutationResult.Success(groupId)
        }

        override suspend fun deleteGroup(
            groupId: Long,
        ): com.yunusemredogan.veresiye.domain.model.DeleteGroupResult {
            failIfConfigured()
            return com.yunusemredogan.veresiye.domain.model.DeleteGroupResult.Deleted
        }

        override suspend fun addCustomer(
            name: String,
            phone: String?,
            nowMillis: Long,
            accountType: com.yunusemredogan.veresiye.domain.model.AccountType,
            companyTitle: String?,
            taxOffice: String?,
            taxNumber: String?,
            groupId: Long?,
        ): CustomerMutationResult {
            failIfConfigured()
            val id = nextId++
            customersFlow.value = customersFlow.value + Customer(
                id = id,
                name = name,
                phone = phone,
                isArchived = false,
                createdAtMillis = nowMillis,
                updatedAtMillis = nowMillis,
                accountType = accountType,
                companyTitle = companyTitle,
                taxOffice = taxOffice,
                taxNumber = taxNumber,
                groupId = groupId,
            )
            return CustomerMutationResult.Success(id)
        }

        override suspend fun updateCustomer(
            customerId: Long,
            name: String,
            phone: String?,
            nowMillis: Long,
            accountType: com.yunusemredogan.veresiye.domain.model.AccountType,
            companyTitle: String?,
            taxOffice: String?,
            taxNumber: String?,
            groupId: Long?,
        ): CustomerMutationResult {
            failIfConfigured()
            customersFlow.value = customersFlow.value.map {
                if (it.id == customerId) {
                    it.copy(
                        name = name,
                        phone = phone,
                        accountType = accountType,
                        companyTitle = companyTitle,
                        taxOffice = taxOffice,
                        taxNumber = taxNumber,
                        groupId = groupId,
                        updatedAtMillis = nowMillis,
                    )
                } else {
                    it
                }
            }
            return CustomerMutationResult.Success(customerId)
        }

        override suspend fun archiveCustomer(customerId: Long, nowMillis: Long): ArchiveCustomerResult {
            failIfConfigured()
            return ArchiveCustomerResult.Archived
        }

        override suspend fun unarchiveCustomer(customerId: Long, nowMillis: Long): UnarchiveCustomerResult {
            failIfConfigured()
            return UnarchiveCustomerResult.Unarchived
        }

        override suspend fun addDebt(
            customerId: Long,
            amountKurus: Long,
            entryDateMillis: Long,
            dueDateMillis: Long?,
            note: String?,
            nowMillis: Long,
        ): EntryMutationResult {
            failIfConfigured()
            val id = nextId++
            entriesFlow.value = entriesFlow.value + LedgerEntry(
                id, customerId, LedgerEntryType.DEBT, amountKurus, entryDateMillis, dueDateMillis, note, null, nowMillis,
            )
            return EntryMutationResult.Success(id)
        }

        override suspend fun addPayment(
            customerId: Long,
            amountKurus: Long,
            entryDateMillis: Long,
            note: String?,
            nowMillis: Long,
            paymentMethod: com.yunusemredogan.veresiye.domain.model.PaymentMethod?,
        ): EntryMutationResult {
            failIfConfigured()
            val id = nextId++
            entriesFlow.value = entriesFlow.value + LedgerEntry(
                id = id,
                customerId = customerId,
                entryType = LedgerEntryType.PAYMENT,
                signedAmountKurus = -amountKurus,
                entryDateMillis = entryDateMillis,
                dueDateMillis = null,
                note = note,
                reversesEntryId = null,
                createdAtMillis = nowMillis,
                paymentMethod = paymentMethod,
            )
            return EntryMutationResult.Success(id)
        }

        override suspend fun addPaymentCappedToCurrentDebt(
            customerId: Long,
            tenderedAmountKurus: Long,
            entryDateMillis: Long,
            note: String?,
            nowMillis: Long,
            paymentMethod: com.yunusemredogan.veresiye.domain.model.PaymentMethod?,
        ): CappedPaymentResult {
            failIfConfigured()
            val currentBalance = getCustomerBalanceKurus(customerId)
            if (currentBalance <= 0L) return CappedPaymentResult.NoDebtToPay
            val recorded = minOf(tenderedAmountKurus, currentBalance)
            val change = tenderedAmountKurus - recorded
            lastCappedRecordedKurus = recorded
            lastCappedChangeKurus = change
            val id = nextId++
            entriesFlow.value = entriesFlow.value + LedgerEntry(
                id = id,
                customerId = customerId,
                entryType = LedgerEntryType.PAYMENT,
                signedAmountKurus = -recorded,
                entryDateMillis = entryDateMillis,
                dueDateMillis = null,
                note = note,
                reversesEntryId = null,
                createdAtMillis = nowMillis,
                paymentMethod = paymentMethod,
            )
            return CappedPaymentResult.Success(id, recorded, change)
        }

        override suspend fun addRefund(
            customerId: Long,
            amountKurus: Long,
            entryDateMillis: Long,
            note: String?,
            nowMillis: Long,
        ): EntryMutationResult {
            failIfConfigured()
            val currentBalance = getCustomerBalanceKurus(customerId)
            if (currentBalance >= 0L) return EntryMutationResult.NoCreditToRefund
            val maxRefund = -currentBalance
            if (amountKurus > maxRefund) return EntryMutationResult.RefundExceedsCredit(maxRefund)
            val id = nextId++
            entriesFlow.value = entriesFlow.value + LedgerEntry(
                id = id,
                customerId = customerId,
                entryType = LedgerEntryType.DEBT,
                signedAmountKurus = amountKurus,
                entryDateMillis = entryDateMillis,
                dueDateMillis = null,
                note = RefundEntryRules.buildRefundNote(note),
                reversesEntryId = null,
                createdAtMillis = nowMillis,
            )
            return EntryMutationResult.Success(id)
        }

        override suspend fun reverseEntry(
            entryId: Long,
            reasonNote: String?,
            nowMillis: Long,
        ): EntryMutationResult {
            failIfConfigured()
            return EntryMutationResult.Success(nextId++)
        }

        override suspend fun correctEntry(
            originalEntryId: Long,
            newEntryType: LedgerEntryType,
            newAmountKurus: Long,
            newEntryDateMillis: Long,
            newDueDateMillis: Long?,
            newNote: String?,
            reversalNote: String?,
            nowMillis: Long,
            newPaymentMethod: com.yunusemredogan.veresiye.domain.model.PaymentMethod?,
        ): CorrectionResult {
            failIfConfigured()
            return CorrectionResult.Success(nextId++, nextId++)
        }
    }
}
