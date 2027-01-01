package com.yunusemredogan.veresiye

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yunusemredogan.veresiye.domain.logic.LockAuthFailureReason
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
import com.yunusemredogan.veresiye.ui.app.VeresiyeLockContainer
import com.yunusemredogan.veresiye.ui.detail.CustomerDetailScreen
import com.yunusemredogan.veresiye.ui.detail.CustomerDetailViewModel
import com.yunusemredogan.veresiye.ui.lock.AppLockAndSettingsUiState
import com.yunusemredogan.veresiye.ui.theme.VeresiyeDefteriTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Açık bir Tahsilat formu (AlertDialog) ve tarih seçici (DatePickerDialog) varken uygulama
 * kilitlendiğinde hiçbir formun, pencerenin veya alttaki bilginin görünmediğini, geri tuşunun
 * kilidi aşamadığını ve kilit açılınca girilmiş form bilgilerinin eksiksiz geri geldiğini doğrular.
 */
@RunWith(AndroidJUnit4::class)
class AppLockDialogPreservationInstrumentedTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun lockedState_hidesOpenPaymentDialogAndDatePicker_blocksBackPress_andPreservesFormAfterUnlock() {
        val sampleCustomer = Customer(
            id = 1L,
            name = "Ahmet Bakkal",
            phone = "0532 111 22 33",
            isArchived = false,
            createdAtMillis = 1_700_000_000_000L,
            updatedAtMillis = 1_700_000_000_000L,
        )
        val repository = SingleCustomerFakeRepository(sampleCustomer)
        val detailViewModel = CustomerDetailViewModel(
            repository = repository,
            customerId = sampleCustomer.id,
        )

        var lockState by mutableStateOf(
            AppLockAndSettingsUiState(
                isSettingsLoaded = true,
                appLockEnabled = true,
                isLocked = false,
                isDeviceSecure = true,
            ),
        )
        var recoveryClicked = false

        composeRule.setContent {
            VeresiyeDefteriTheme {
                val detailUiState by detailViewModel.uiState.collectAsStateWithLifecycle()

                VeresiyeLockContainer(
                    lockUiState = lockState,
                    onRequestUnlock = {},
                    onOpenDeviceSecuritySettings = {},
                    onDisableLockAsRecovery = {
                        recoveryClicked = true
                        lockState = lockState.copy(appLockEnabled = false, isLocked = false)
                    },
                ) {
                    CustomerDetailScreen(
                        uiState = detailUiState,
                        todayUtcMidnightMillis = detailViewModel.currentTodayUtcMidnightMillis(),
                        onNavigateBack = {},
                        onOpenAddDebt = detailViewModel::openAddDebtDialog,
                        onOpenAddPayment = detailViewModel::openAddPaymentDialog,
                        onOpenAddRefund = detailViewModel::openAddRefundDialog,
                        onOpenCorrectEntry = detailViewModel::openCorrectEntryDialog,
                        onOpenReversal = detailViewModel::openReversalDialog,
                        onOpenEditCustomer = detailViewModel::openEditCustomerDialog,
                        onRequestArchiveToggle = detailViewModel::requestArchiveToggle,
                        onEntryTypeChange = detailViewModel::onEntryTypeChange,
                        onAmountChange = detailViewModel::onAmountInputChange,
                        onNoteChange = detailViewModel::onNoteInputChange,
                        onCorrectionReasonChange = detailViewModel::onCorrectionReasonChange,
                        onOpenEntryDatePicker = detailViewModel::openEntryDatePicker,
                        onDismissEntryDatePicker = detailViewModel::dismissEntryDatePicker,
                        onEntryDateSelected = detailViewModel::onEntryDateSelected,
                        onOpenDueDatePicker = detailViewModel::openDueDatePicker,
                        onDismissDueDatePicker = detailViewModel::dismissDueDatePicker,
                        onDueDateSelected = detailViewModel::onDueDateSelected,
                        onClearDueDate = detailViewModel::clearDueDate,
                        onDismissEntryDialog = detailViewModel::dismissEntryDialog,
                        onSaveEntry = detailViewModel::saveEntry,
                        onOverpaymentKeepCredit = detailViewModel::confirmOverpaymentKeepCredit,
                        onOverpaymentReturnChange = detailViewModel::confirmOverpaymentReturnChange,
                        onOverpaymentCancelToEdit = detailViewModel::dismissOverpaymentDialog,
                        onReversalReasonChange = detailViewModel::onReversalReasonChange,
                        onDismissReversalDialog = detailViewModel::dismissReversalDialog,
                        onConfirmReversal = detailViewModel::confirmReversal,
                        onEditCustomerNameChange = detailViewModel::onEditCustomerNameChange,
                        onEditCustomerPhoneChange = detailViewModel::onEditCustomerPhoneChange,
                        onDismissEditCustomerDialog = detailViewModel::dismissEditCustomerDialog,
                        onSaveCustomerEdit = { detailViewModel.saveCustomerEdit() },
                        onDismissDuplicateEditWarning = detailViewModel::dismissDuplicateEditWarning,
                        onConfirmDuplicateEdit = detailViewModel::confirmDuplicateEditCustomer,
                        onDismissArchiveDialog = detailViewModel::dismissArchiveDialog,
                        onConfirmArchiveToggle = detailViewModel::confirmArchiveToggle,
                        onSnackbarShown = detailViewModel::clearSnackbarMessage,
                    )
                }
            }
        }

        // 1. Tahsilat formunu aç, tutar ve not yaz, ardından tarih seçiciyi de aç
        composeRule.onNodeWithTag("add_payment_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("entry_form_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("entry_amount_input").performTextInput("125,50")
        composeRule.onNodeWithTag("entry_note_input").performTextInput("Elden nakit")
        composeRule.onNodeWithTag("entry_date_select_button").performClick()
        composeRule.onNodeWithTag("entry_date_picker_confirm").assertIsDisplayed()

        // 2. Uygulama kilitlensin (isDeviceSecure = true, geçici/lockout hatası dahil)
        composeRule.runOnUiThread {
            lockState = lockState.copy(
                isLocked = true,
                isDeviceSecure = true,
                lockFailureReason = LockAuthFailureReason.LOCKOUT,
            )
        }
        composeRule.waitForIdle()

        // Kilit ekranı görünmeli; tahsilat diyalogu, tarih seçici ve müşteri adı tamamen gizlenmiş olmalı
        composeRule.onNodeWithTag("app_lock_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("unlock_button").assertIsDisplayed()
        composeRule.onNodeWithTag("entry_form_dialog").assertDoesNotExist()
        composeRule.onNodeWithTag("entry_date_picker_confirm").assertDoesNotExist()
        composeRule.onNodeWithTag("entry_amount_input").assertDoesNotExist()
        composeRule.onNodeWithText("Ahmet Bakkal").assertDoesNotExist()
        composeRule.onNodeWithText("125,50").assertDoesNotExist()
        composeRule.onNodeWithText("Elden nakit").assertDoesNotExist()

        // Çok fazla yanlış deneme (LOCKOUT) durumunda kurtarma düğmesi ASLA görünmemeli
        composeRule.onNodeWithTag("lock_disable_recovery_button").assertDoesNotExist()

        // 3. Geri tuşuna basılsa bile kilit aşılmamalı
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_lock_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("entry_form_dialog").assertDoesNotExist()

        // 4. Kilit açılınca açık tahsilat formu ve tarih seçici tüm yazılanlarla geri gelmeli
        composeRule.runOnUiThread {
            lockState = lockState.copy(
                isLocked = false,
                lockFailureReason = LockAuthFailureReason.NONE,
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("app_lock_screen").assertDoesNotExist()
        composeRule.onNodeWithTag("entry_date_picker_confirm").assertIsDisplayed()
        // Tarih seçiciyi onaylayıp tahsilat formundaki yazılan değerleri doğrula
        composeRule.onNodeWithTag("entry_date_picker_confirm").performClick()
        composeRule.onNodeWithTag("entry_form_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("entry_amount_input").assertTextContains("125,50")
        composeRule.onNodeWithTag("entry_note_input").assertTextContains("Elden nakit")

        // 5. Telefonda gerçekten hiç ekran kilidi kalmadığında (isDeviceSecure = false) kurtarma seçeneği görünür
        composeRule.runOnUiThread {
            lockState = lockState.copy(
                isLocked = true,
                isDeviceSecure = false,
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lock_disable_recovery_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(recoveryClicked)
        composeRule.onNodeWithTag("app_lock_screen").assertDoesNotExist()
        composeRule.onNodeWithTag("entry_form_dialog").assertIsDisplayed()
    }
}

private class SingleCustomerFakeRepository(
    customer: Customer,
) : LedgerRepository {
    private val customerFlow = MutableStateFlow<Customer?>(customer)
    private val entriesFlow = MutableStateFlow<List<LedgerEntry>>(emptyList())
    private val allCustomersFlow = MutableStateFlow(
        listOf(CustomerWithBalance(customer = customer, balanceKurus = 20_000L)),
    )

    override fun observeCustomersWithBalance(includeArchived: Boolean): Flow<List<CustomerWithBalance>> =
        allCustomersFlow

    override fun observeActiveTotalReceivableKurus(): Flow<Long> = MutableStateFlow(20_000L)

    override fun observeActiveCustomerEntries(): Flow<List<LedgerEntry>> = entriesFlow

    override fun observeGroups(): Flow<List<com.yunusemredogan.veresiye.domain.model.CustomerGroup>> =
        MutableStateFlow(emptyList())

    override fun observeCustomer(customerId: Long): Flow<Customer?> = customerFlow

    override fun observeCustomerEntries(customerId: Long): Flow<List<LedgerEntry>> = entriesFlow

    override suspend fun getCustomerBalanceKurus(customerId: Long): Long = 20_000L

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
    ): CustomerMutationResult = CustomerMutationResult.Success(1L)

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
    ): EntryMutationResult = EntryMutationResult.Success(10L)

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
    ): CappedPaymentResult = CappedPaymentResult.Success(11L, tenderedAmountKurus, 0L)

    override suspend fun addRefund(
        customerId: Long,
        amountKurus: Long,
        entryDateMillis: Long,
        note: String?,
        nowMillis: Long,
    ): EntryMutationResult = EntryMutationResult.Success(12L)

    override suspend fun reverseEntry(
        entryId: Long,
        reasonNote: String?,
        nowMillis: Long,
    ): EntryMutationResult = EntryMutationResult.Success(13L)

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
    ): CorrectionResult = CorrectionResult.Success(14L, 15L)
}
