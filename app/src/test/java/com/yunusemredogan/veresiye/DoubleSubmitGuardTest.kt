package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
import com.yunusemredogan.veresiye.domain.logic.SingleFlightSubmitter
import com.yunusemredogan.veresiye.domain.logic.SubmitAttempt
import com.yunusemredogan.veresiye.domain.model.ArchiveCustomerResult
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class DoubleSubmitGuardTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `SingleFlightSubmitter blocks concurrent second call and releases lock after finish`() = runTest {
        val submitter = SingleFlightSubmitter()
        val gate = CompletableDeferred<Unit>()
        val executionCount = AtomicInteger(0)

        val first = async {
            submitter.runIfIdle {
                executionCount.incrementAndGet()
                gate.await()
                "kaydedildi"
            }
        }
        testScheduler.runCurrent()

        assertTrue(submitter.isSubmitting)
        val second = submitter.runIfIdle {
            executionCount.incrementAndGet()
            "ikinci"
        }
        assertEquals(SubmitAttempt.IgnoredAlreadyInFlight, second)

        gate.complete(Unit)
        assertEquals(SubmitAttempt.Executed("kaydedildi"), first.await())
        assertFalse(submitter.isSubmitting)
        assertEquals(1, executionCount.get())

        // İşlem bittikten sonraki yeni istek kabul edilmelidir
        val third = submitter.runIfIdle {
            executionCount.incrementAndGet()
            "ucuncu"
        }
        assertEquals(SubmitAttempt.Executed("ucuncu"), third)
        assertEquals(2, executionCount.get())
    }

    @Test
    fun `SingleFlightSubmitter releases lock even if block throws exception`() = runTest {
        val submitter = SingleFlightSubmitter()
        var caught = false
        try {
            submitter.runIfIdle {
                throw IllegalStateException("beklenmeyen hata")
            }
        } catch (_: IllegalStateException) {
            caught = true
        }
        assertTrue(caught)
        assertFalse(submitter.isSubmitting)

        val afterError = submitter.runIfIdle { "duzeldi" }
        assertEquals(SubmitAttempt.Executed("duzeldi"), afterError)
    }

    @Test
    fun `CustomerListViewModel rapid double tap on Save creates only one customer`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        val fakeRepo = SuspendingFakeLedgerRepository(writeGate = gate)
        val viewModel = CustomerListViewModel(repository = fakeRepo)

        viewModel.openAddCustomerDialog()
        viewModel.onAddCustomerNameChange("Ayşe Kaya")
        viewModel.onAddCustomerPhoneChange("0532 111 22 33")

        // Kaydet butonuna arka arkaya hızlıca 3 kez basılmasını simüle et
        viewModel.saveNewCustomer()
        viewModel.saveNewCustomer()
        viewModel.saveNewCustomer()

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, fakeRepo.addCustomerCallCount.get())
    }

    @Test
    fun `CustomerDetailViewModel rapid double tap on Save creates only one debt entry`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        val fakeRepo = SuspendingFakeLedgerRepository(writeGate = gate)
        val fixedNow = LedgerDateUtil.toUtcMidnightMillis(2026, 5, 15) + 12 * 3_600_000L
        val viewModel = CustomerDetailViewModel(
            repository = fakeRepo,
            customerId = 1L,
            nowProvider = { fixedNow },
            timeZoneProvider = { TimeZone.getTimeZone("Europe/Istanbul") },
        )

        viewModel.openAddDebtDialog()
        viewModel.onAmountInputChange("125,50")
        viewModel.onNoteInputChange("Un")

        // Kaydet butonuna arka arkaya hızlıca 3 kez basılmasını simüle et
        viewModel.saveEntry()
        viewModel.saveEntry()
        viewModel.saveEntry()

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, fakeRepo.addDebtCallCount.get())
        assertEquals(12_550L, fakeRepo.lastAddedDebtKurus)
    }

    private class SuspendingFakeLedgerRepository(
        private val writeGate: CompletableDeferred<Unit>,
    ) : LedgerRepository {
        val addCustomerCallCount = AtomicInteger(0)
        val addDebtCallCount = AtomicInteger(0)
        var lastAddedDebtKurus: Long? = null

        private val customers = MutableStateFlow(
            listOf(
                Customer(
                    id = 1L,
                    name = "Test Müşteri",
                    phone = null,
                    isArchived = false,
                    createdAtMillis = 1L,
                    updatedAtMillis = 1L,
                ),
            ),
        )
        private val entries = MutableStateFlow<List<LedgerEntry>>(emptyList())

        override fun observeCustomersWithBalance(includeArchived: Boolean): Flow<List<CustomerWithBalance>> {
            return customers.map { list ->
                list.map { CustomerWithBalance(it, 0L) }
            }
        }

        override fun observeCustomer(customerId: Long): Flow<Customer?> {
            return customers.map { list -> list.firstOrNull { it.id == customerId } }
        }

        override fun observeCustomerEntries(customerId: Long): Flow<List<LedgerEntry>> = entries

        override fun observeActiveTotalReceivableKurus(): Flow<Long> = MutableStateFlow(0L)

        override fun observeActiveCustomerEntries(): Flow<List<LedgerEntry>> = entries

        override fun observeGroups(): Flow<List<com.yunusemredogan.veresiye.domain.model.CustomerGroup>> =
            MutableStateFlow(emptyList())

        override suspend fun getCustomerBalanceKurus(customerId: Long): Long = 0L

        override suspend fun addGroup(
            name: String,
            nowMillis: Long,
        ): com.yunusemredogan.veresiye.domain.model.GroupMutationResult =
            com.yunusemredogan.veresiye.domain.model.GroupMutationResult.Success(1L)

        override suspend fun renameGroup(
            groupId: Long,
            newName: String,
        ): com.yunusemredogan.veresiye.domain.model.GroupMutationResult =
            com.yunusemredogan.veresiye.domain.model.GroupMutationResult.Success(groupId)

        override suspend fun deleteGroup(
            groupId: Long,
        ): com.yunusemredogan.veresiye.domain.model.DeleteGroupResult =
            com.yunusemredogan.veresiye.domain.model.DeleteGroupResult.Deleted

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
            addCustomerCallCount.incrementAndGet()
            writeGate.await()
            return CustomerMutationResult.Success(2L)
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
        ): CustomerMutationResult = CustomerMutationResult.Success(customerId)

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
        ): EntryMutationResult {
            addDebtCallCount.incrementAndGet()
            lastAddedDebtKurus = amountKurus
            writeGate.await()
            return EntryMutationResult.Success(10L)
        }

        override suspend fun addPayment(
            customerId: Long,
            amountKurus: Long,
            entryDateMillis: Long,
            note: String?,
            nowMillis: Long,
            paymentMethod: com.yunusemredogan.veresiye.domain.model.PaymentMethod?,
        ): EntryMutationResult = EntryMutationResult.Success(11L)

        override suspend fun addPaymentCappedToCurrentDebt(
            customerId: Long,
            tenderedAmountKurus: Long,
            entryDateMillis: Long,
            note: String?,
            nowMillis: Long,
            paymentMethod: com.yunusemredogan.veresiye.domain.model.PaymentMethod?,
        ): com.yunusemredogan.veresiye.domain.model.CappedPaymentResult =
            com.yunusemredogan.veresiye.domain.model.CappedPaymentResult.NoDebtToPay

        override suspend fun addRefund(
            customerId: Long,
            amountKurus: Long,
            entryDateMillis: Long,
            note: String?,
            nowMillis: Long,
        ): EntryMutationResult = EntryMutationResult.NoCreditToRefund

        override suspend fun reverseEntry(
            entryId: Long,
            reasonNote: String?,
            nowMillis: Long,
        ): EntryMutationResult = EntryMutationResult.Success(12L)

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
        ): CorrectionResult = CorrectionResult.Success(13L, 14L)
    }
}
