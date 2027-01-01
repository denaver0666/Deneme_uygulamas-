package com.yunusemredogan.veresiye.ui.detail

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.logic.CustomerGroupValidator
import com.yunusemredogan.veresiye.domain.logic.CustomerListRules
import com.yunusemredogan.veresiye.domain.logic.DateValidationError
import com.yunusemredogan.veresiye.domain.logic.DateValidationResult
import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
import com.yunusemredogan.veresiye.domain.logic.MoneyParseError
import com.yunusemredogan.veresiye.domain.logic.MoneyParseResult
import com.yunusemredogan.veresiye.domain.logic.RefundEntryRules
import com.yunusemredogan.veresiye.domain.logic.SingleFlightSubmitter
import com.yunusemredogan.veresiye.domain.logic.SubmitAttempt
import com.yunusemredogan.veresiye.domain.logic.TurkishAmountInputFormatter
import com.yunusemredogan.veresiye.domain.logic.TurkishMoneyParser
import com.yunusemredogan.veresiye.domain.logic.runCatchingSafe
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.ArchiveCustomerResult
import com.yunusemredogan.veresiye.domain.model.CappedPaymentResult
import com.yunusemredogan.veresiye.domain.model.CorrectionResult
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import com.yunusemredogan.veresiye.domain.model.CustomerMutationResult
import com.yunusemredogan.veresiye.domain.model.EntryMutationResult
import com.yunusemredogan.veresiye.domain.model.GroupMutationResult
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.PaymentMethod
import com.yunusemredogan.veresiye.domain.model.TaxNumberValidator
import com.yunusemredogan.veresiye.domain.model.UnarchiveCustomerResult
import com.yunusemredogan.veresiye.domain.model.ValidationReason
import com.yunusemredogan.veresiye.domain.repository.LedgerRepository
import com.yunusemredogan.veresiye.domain.statement.StatementCalculator
import com.yunusemredogan.veresiye.domain.statement.StatementPeriodType
import com.yunusemredogan.veresiye.ui.customers.CustomerFormDialogState
import com.yunusemredogan.veresiye.ui.customers.CustomerListViewModel
import com.yunusemredogan.veresiye.ui.customers.DuplicateCustomerWarningState
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.TimeZone
import kotlin.math.abs

sealed interface EntryFormMode {
    data object AddDebt : EntryFormMode
    data object AddPayment : EntryFormMode
    data class AddRefund(val maxRefundableKurus: Long) : EntryFormMode
    data class Correct(val originalEntryId: Long) : EntryFormMode
}

data class EntryFormDialogState(
    val mode: EntryFormMode,
    val entryType: LedgerEntryType,
    val paymentMethod: PaymentMethod = PaymentMethod.CASH,
    val amountInput: String = "",
    val entryDateUtcMillis: Long,
    val dueDateUtcMillis: Long? = null,
    val note: String = "",
    val reversalReason: String = "",
    @StringRes val amountErrorRes: Int? = null,
    val amountErrorArg: String? = null,
    @StringRes val dateErrorRes: Int? = null,
    @StringRes val submitErrorRes: Int? = null,
    val showEntryDatePicker: Boolean = false,
    val showDueDatePicker: Boolean = false,
    val isSubmitting: Boolean = false,
)

data class OverpaymentDialogState(
    val enteredAmountKurus: Long,
    val currentDebtKurus: Long,
    val entryDateUtcMillis: Long,
    val note: String,
    val paymentMethod: PaymentMethod = PaymentMethod.CASH,
    @StringRes val submitErrorRes: Int? = null,
    val isSubmitting: Boolean = false,
) {
    val canReturnChange: Boolean
        get() = currentDebtKurus > 0L

    val excessAmountKurus: Long
        get() = (enteredAmountKurus - currentDebtKurus).coerceAtLeast(0L)
}

data class ReversalDialogState(
    val targetEntry: LedgerEntry,
    val reason: String = "",
    @StringRes val submitErrorRes: Int? = null,
    val isSubmitting: Boolean = false,
)

data class ArchiveDialogState(
    val customerName: String,
    val isUnarchive: Boolean,
    @StringRes val submitErrorRes: Int? = null,
    val isSubmitting: Boolean = false,
)

data class DetailSnackbarMessage(
    @StringRes val messageRes: Int,
    val formattedArgs: List<String> = emptyList(),
)

data class CustomerGroupPickerState(
    val showInlineNewGroup: Boolean = false,
    val inlineNewGroupName: String = "",
    @StringRes val inlineNewGroupErrorRes: Int? = null,
    val isSubmitting: Boolean = false,
)

data class CustomerDetailUiState(
    val isLoaded: Boolean = false,
    val customer: Customer? = null,
    val groups: List<CustomerGroup> = emptyList(),
    val customerGroupName: String? = null,
    val balanceKurus: Long = 0L,
    val entries: List<LedgerEntry> = emptyList(),
    val reversedEntryIds: Set<Long> = emptySet(),
    val entryDialog: EntryFormDialogState? = null,
    val overpaymentDialog: OverpaymentDialogState? = null,
    val reversalDialog: ReversalDialogState? = null,
    val editCustomerDialog: CustomerFormDialogState? = null,
    val duplicateEditWarning: DuplicateCustomerWarningState? = null,
    val archiveDialog: ArchiveDialogState? = null,
    val statementDialog: StatementExportDialogState? = null,
    val groupPicker: CustomerGroupPickerState? = null,
    val snackbarMessage: DetailSnackbarMessage? = null,
)

private data class CustomerDetailDialogs(
    val entryDialog: EntryFormDialogState? = null,
    val overpaymentDialog: OverpaymentDialogState? = null,
    val reversalDialog: ReversalDialogState? = null,
    val editCustomerDialog: CustomerFormDialogState? = null,
    val duplicateEditWarning: DuplicateCustomerWarningState? = null,
    val archiveDialog: ArchiveDialogState? = null,
    val statementDialog: StatementExportDialogState? = null,
    val groupPicker: CustomerGroupPickerState? = null,
    val snackbarMessage: DetailSnackbarMessage? = null,
)

class CustomerDetailViewModel(
    private val repository: LedgerRepository,
    private val customerId: Long,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val timeZoneProvider: () -> TimeZone = { TimeZone.getDefault() },
) : ViewModel() {

    private val dialogs = MutableStateFlow(CustomerDetailDialogs())
    private val mutationSubmitter = SingleFlightSubmitter()
    private val groupSubmitter = SingleFlightSubmitter()

    @Volatile
    private var latestBalanceKurus: Long = 0L

    @Volatile
    private var latestAllCustomers: List<Customer> = emptyList()

    @Volatile
    private var latestGroups: List<CustomerGroup> = emptyList()

    val uiState: StateFlow<CustomerDetailUiState> = combine(
        repository.observeCustomer(customerId),
        repository.observeCustomerEntries(customerId),
        repository.observeCustomersWithBalance(includeArchived = true).onEach { list ->
            latestAllCustomers = list.map { it.customer }
        },
        repository.observeGroups().onEach { groups ->
            latestGroups = groups
        },
        dialogs,
    ) { customer, entries, _, groups, dialogState ->
        val balance = BalanceCalculator.calculateCustomerBalanceKurus(entries)
        latestBalanceKurus = balance
        val reversedIds = entries.mapNotNull { it.reversesEntryId }.toSet()
        val groupName = customer?.groupId?.let { gid -> groups.firstOrNull { it.id == gid }?.name }

        CustomerDetailUiState(
            isLoaded = true,
            customer = customer,
            groups = groups,
            customerGroupName = groupName,
            balanceKurus = balance,
            entries = entries,
            reversedEntryIds = reversedIds,
            entryDialog = dialogState.entryDialog,
            overpaymentDialog = dialogState.overpaymentDialog,
            reversalDialog = dialogState.reversalDialog,
            editCustomerDialog = dialogState.editCustomerDialog,
            duplicateEditWarning = dialogState.duplicateEditWarning,
            archiveDialog = dialogState.archiveDialog,
            statementDialog = dialogState.statementDialog,
            groupPicker = dialogState.groupPicker,
            snackbarMessage = dialogState.snackbarMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = CustomerDetailUiState(),
    )

    fun currentTodayUtcMidnightMillis(): Long {
        return LedgerDateUtil.todayUtcMidnightMillis(
            nowMillis = nowProvider(),
            timeZone = timeZoneProvider(),
        )
    }

    // --- Borç / Tahsilat / Para İadesi / Düzeltme Formu ---

    fun openAddDebtDialog() {
        val today = currentTodayUtcMidnightMillis()
        dialogs.update {
            it.copy(
                entryDialog = EntryFormDialogState(
                    mode = EntryFormMode.AddDebt,
                    entryType = LedgerEntryType.DEBT,
                    entryDateUtcMillis = today,
                ),
                overpaymentDialog = null,
            )
        }
    }

    fun openAddPaymentDialog() {
        val today = currentTodayUtcMidnightMillis()
        dialogs.update {
            it.copy(
                entryDialog = EntryFormDialogState(
                    mode = EntryFormMode.AddPayment,
                    entryType = LedgerEntryType.PAYMENT,
                    entryDateUtcMillis = today,
                ),
                overpaymentDialog = null,
            )
        }
    }

    fun openAddRefundDialog() {
        val creditKurus = (-latestBalanceKurus).coerceAtLeast(0L)
        if (creditKurus <= 0L) return
        val today = currentTodayUtcMidnightMillis()
        dialogs.update {
            it.copy(
                entryDialog = EntryFormDialogState(
                    mode = EntryFormMode.AddRefund(maxRefundableKurus = creditKurus),
                    entryType = LedgerEntryType.DEBT,
                    entryDateUtcMillis = today,
                    dueDateUtcMillis = null,
                ),
                overpaymentDialog = null,
            )
        }
    }

    fun openCorrectEntryDialog(entry: LedgerEntry) {
        if (entry.entryType == LedgerEntryType.REVERSAL) return
        // Para iadesi kaydı düzeltilemez; yalnızca iptal edilebilir.
        if (RefundEntryRules.isRefundEntry(entry)) return
        val initialType = entry.entryType
        val positiveKurus = abs(entry.signedAmountKurus)
        val normalizedEntryDate = LedgerDateUtil.normalizePickerUtcMillis(entry.entryDateMillis)
        val normalizedDueDate = entry.dueDateMillis?.let { LedgerDateUtil.normalizePickerUtcMillis(it) }

        dialogs.update {
            it.copy(
                entryDialog = EntryFormDialogState(
                    mode = EntryFormMode.Correct(originalEntryId = entry.id),
                    entryType = initialType,
                    paymentMethod = entry.paymentMethod ?: PaymentMethod.CASH,
                    amountInput = TurkishAmountInputFormatter.format(
                        TurkishMoneyParser.formatKurusForInput(positiveKurus),
                    ),
                    entryDateUtcMillis = normalizedEntryDate,
                    dueDateUtcMillis = if (initialType == LedgerEntryType.DEBT) normalizedDueDate else null,
                    note = entry.note.orEmpty(),
                    reversalReason = "",
                ),
                overpaymentDialog = null,
            )
        }
    }

    fun dismissEntryDialog() {
        val current = dialogs.value.entryDialog ?: return
        if (current.isSubmitting) return
        dialogs.update { it.copy(entryDialog = null, overpaymentDialog = null) }
    }

    fun onEntryTypeChange(newType: LedgerEntryType) {
        if (newType == LedgerEntryType.REVERSAL) return
        dialogs.update { state ->
            val dialog = state.entryDialog ?: return@update state
            if (dialog.mode !is EntryFormMode.Correct) return@update state
            state.copy(
                entryDialog = dialog.copy(
                    entryType = newType,
                    dueDateUtcMillis = if (newType == LedgerEntryType.DEBT) dialog.dueDateUtcMillis else null,
                    dateErrorRes = null,
                    submitErrorRes = null,
                ),
            )
        }
    }

    fun onPaymentMethodChange(method: PaymentMethod) {
        dialogs.update { state ->
            val dialog = state.entryDialog ?: return@update state
            if (dialog.mode is EntryFormMode.AddRefund || dialog.entryType != LedgerEntryType.PAYMENT) {
                return@update state
            }
            state.copy(
                entryDialog = dialog.copy(
                    paymentMethod = method,
                    submitErrorRes = null,
                ),
            )
        }
    }

    fun onAmountInputChange(input: String) {
        val formatted = TurkishAmountInputFormatter.format(input)
        dialogs.update { state ->
            val dialog = state.entryDialog ?: return@update state
            state.copy(
                entryDialog = dialog.copy(
                    amountInput = formatted,
                    amountErrorRes = null,
                    amountErrorArg = null,
                    submitErrorRes = null,
                ),
            )
        }
    }

    fun onNoteInputChange(note: String) {
        dialogs.update { state ->
            val dialog = state.entryDialog ?: return@update state
            state.copy(entryDialog = dialog.copy(note = note, submitErrorRes = null))
        }
    }

    fun onCorrectionReasonChange(reason: String) {
        dialogs.update { state ->
            val dialog = state.entryDialog ?: return@update state
            state.copy(entryDialog = dialog.copy(reversalReason = reason, submitErrorRes = null))
        }
    }

    fun openEntryDatePicker() {
        dialogs.update { state ->
            val dialog = state.entryDialog ?: return@update state
            state.copy(entryDialog = dialog.copy(showEntryDatePicker = true))
        }
    }

    fun dismissEntryDatePicker() {
        dialogs.update { state ->
            val dialog = state.entryDialog ?: return@update state
            state.copy(entryDialog = dialog.copy(showEntryDatePicker = false))
        }
    }

    fun onEntryDateSelected(pickerUtcMillis: Long) {
        val normalized = LedgerDateUtil.normalizePickerUtcMillis(pickerUtcMillis)
        val today = currentTodayUtcMidnightMillis()
        dialogs.update { state ->
            val dialog = state.entryDialog ?: return@update state
            val supportsDueDate = dialog.mode !is EntryFormMode.AddRefund &&
                dialog.entryType == LedgerEntryType.DEBT
            val effectiveDue = if (supportsDueDate) dialog.dueDateUtcMillis else null
            val dateError = validateDateErrorRes(normalized, effectiveDue, today)
            state.copy(
                entryDialog = dialog.copy(
                    entryDateUtcMillis = normalized,
                    dateErrorRes = dateError,
                    submitErrorRes = null,
                    showEntryDatePicker = false,
                ),
            )
        }
    }

    fun openDueDatePicker() {
        dialogs.update { state ->
            val dialog = state.entryDialog ?: return@update state
            if (dialog.mode is EntryFormMode.AddRefund || dialog.entryType != LedgerEntryType.DEBT) {
                return@update state
            }
            state.copy(entryDialog = dialog.copy(showDueDatePicker = true))
        }
    }

    fun dismissDueDatePicker() {
        dialogs.update { state ->
            val dialog = state.entryDialog ?: return@update state
            state.copy(entryDialog = dialog.copy(showDueDatePicker = false))
        }
    }

    fun onDueDateSelected(pickerUtcMillis: Long) {
        val normalizedDue = LedgerDateUtil.normalizePickerUtcMillis(pickerUtcMillis)
        val today = currentTodayUtcMidnightMillis()
        dialogs.update { state ->
            val dialog = state.entryDialog ?: return@update state
            val dateError = validateDateErrorRes(dialog.entryDateUtcMillis, normalizedDue, today)
            state.copy(
                entryDialog = dialog.copy(
                    dueDateUtcMillis = normalizedDue,
                    dateErrorRes = dateError,
                    submitErrorRes = null,
                    showDueDatePicker = false,
                ),
            )
        }
    }

    fun clearDueDate() {
        val today = currentTodayUtcMidnightMillis()
        dialogs.update { state ->
            val dialog = state.entryDialog ?: return@update state
            val dateError = validateDateErrorRes(dialog.entryDateUtcMillis, null, today)
            state.copy(
                entryDialog = dialog.copy(
                    dueDateUtcMillis = null,
                    dateErrorRes = dateError,
                    submitErrorRes = null,
                ),
            )
        }
    }

    fun saveEntry() {
        val dialog = dialogs.value.entryDialog ?: return

        val parsedAmount = when (val result = TurkishMoneyParser.parseToKurus(dialog.amountInput)) {
            is MoneyParseResult.Valid -> result.kurus
            is MoneyParseResult.Invalid -> {
                dialogs.update { state ->
                    val current = state.entryDialog ?: return@update state
                    state.copy(
                        entryDialog = current.copy(
                            amountErrorRes = mapMoneyErrorRes(result.error),
                            amountErrorArg = null,
                            submitErrorRes = null,
                        ),
                    )
                }
                return
            }
        }

        val nowMillis = nowProvider()
        val todayUtcMidnight = LedgerDateUtil.todayUtcMidnightMillis(nowMillis, timeZoneProvider())
        val supportsDueDate = dialog.mode !is EntryFormMode.AddRefund &&
            dialog.entryType == LedgerEntryType.DEBT
        val effectiveDueDate = if (supportsDueDate) dialog.dueDateUtcMillis else null
        val dateErrorRes = validateDateErrorRes(dialog.entryDateUtcMillis, effectiveDueDate, todayUtcMidnight)
        if (dateErrorRes != null) {
            dialogs.update { state ->
                val current = state.entryDialog ?: return@update state
                state.copy(entryDialog = current.copy(dateErrorRes = dateErrorRes, submitErrorRes = null))
            }
            return
        }

        val normalizedEntryDate = LedgerDateUtil.normalizePickerUtcMillis(dialog.entryDateUtcMillis)
        val normalizedDueDate = effectiveDueDate?.let { LedgerDateUtil.normalizePickerUtcMillis(it) }

        when (val mode = dialog.mode) {
            EntryFormMode.AddDebt -> {
                executeAddDebt(
                    amountKurus = parsedAmount,
                    entryDateMillis = normalizedEntryDate,
                    dueDateMillis = normalizedDueDate,
                    note = dialog.note,
                    nowMillis = nowMillis,
                )
            }
            EntryFormMode.AddPayment -> {
                val currentBalance = latestBalanceKurus
                val isOverpayment = currentBalance <= 0L || parsedAmount > currentBalance
                if (isOverpayment) {
                    dialogs.update { state ->
                        state.copy(
                            overpaymentDialog = OverpaymentDialogState(
                                enteredAmountKurus = parsedAmount,
                                currentDebtKurus = currentBalance.coerceAtLeast(0L),
                                entryDateUtcMillis = normalizedEntryDate,
                                note = dialog.note,
                                paymentMethod = dialog.paymentMethod,
                            ),
                        )
                    }
                    return
                }
                executeAddPayment(
                    amountKurus = parsedAmount,
                    entryDateMillis = normalizedEntryDate,
                    note = dialog.note,
                    paymentMethod = dialog.paymentMethod,
                    nowMillis = nowMillis,
                )
            }
            is EntryFormMode.AddRefund -> {
                val currentCredit = (-latestBalanceKurus).coerceAtLeast(0L)
                if (currentCredit <= 0L) {
                    dialogs.update { state ->
                        val current = state.entryDialog ?: return@update state
                        state.copy(
                            entryDialog = current.copy(
                                amountErrorRes = R.string.error_refund_no_credit,
                                amountErrorArg = null,
                                submitErrorRes = null,
                            ),
                        )
                    }
                    return
                }
                if (parsedAmount > currentCredit) {
                    dialogs.update { state ->
                        val current = state.entryDialog ?: return@update state
                        state.copy(
                            entryDialog = current.copy(
                                amountErrorRes = R.string.error_refund_exceeds_credit,
                                amountErrorArg = BalanceCalculator.formatKurusAsTurkishLira(currentCredit),
                                submitErrorRes = null,
                            ),
                        )
                    }
                    return
                }
                executeAddRefund(
                    amountKurus = parsedAmount,
                    entryDateMillis = normalizedEntryDate,
                    note = dialog.note,
                    nowMillis = nowMillis,
                )
            }
            is EntryFormMode.Correct -> {
                executeCorrectEntry(
                    originalEntryId = mode.originalEntryId,
                    newEntryType = dialog.entryType,
                    newAmountKurus = parsedAmount,
                    newEntryDateMillis = normalizedEntryDate,
                    newDueDateMillis = normalizedDueDate,
                    newNote = dialog.note,
                    reversalNote = dialog.reversalReason,
                    newPaymentMethod = if (dialog.entryType == LedgerEntryType.PAYMENT) {
                        dialog.paymentMethod
                    } else {
                        null
                    },
                    nowMillis = nowMillis,
                )
            }
        }
    }

    // --- Fazla Tahsilat Karar Penceresi ---

    fun dismissOverpaymentDialog() {
        val current = dialogs.value.overpaymentDialog ?: return
        if (current.isSubmitting) return
        // Vazgeç, tutarı düzelteyim: onay penceresi kapanır, tahsilat formu açık kalır.
        dialogs.update { it.copy(overpaymentDialog = null) }
    }

    fun confirmOverpaymentKeepCredit() {
        val overpay = dialogs.value.overpaymentDialog ?: return
        val nowMillis = nowProvider()

        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = mutationSubmitter.runIfIdle {
                setOverpaymentSubmitting(true)
                runCatchingSafe {
                    repository.addPayment(
                        customerId = customerId,
                        amountKurus = overpay.enteredAmountKurus,
                        entryDateMillis = overpay.entryDateUtcMillis,
                        note = overpay.note,
                        paymentMethod = overpay.paymentMethod,
                        nowMillis = nowMillis,
                    )
                }
            }

            if (attempt is SubmitAttempt.Executed) {
                attempt.value.fold(
                    onSuccess = { result ->
                        handleEntryMutationResult(result, R.string.msg_payment_added)
                    },
                    onFailure = {
                        dialogs.update { state ->
                            state.copy(
                                overpaymentDialog = state.overpaymentDialog?.copy(
                                    isSubmitting = false,
                                    submitErrorRes = R.string.error_database_write_failed,
                                ),
                                entryDialog = state.entryDialog?.copy(isSubmitting = false),
                            )
                        }
                    },
                )
            }
        }
    }

    fun confirmOverpaymentReturnChange() {
        val overpay = dialogs.value.overpaymentDialog ?: return
        if (!overpay.canReturnChange) return
        val nowMillis = nowProvider()

        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = mutationSubmitter.runIfIdle {
                setOverpaymentSubmitting(true)
                runCatchingSafe {
                    repository.addPaymentCappedToCurrentDebt(
                        customerId = customerId,
                        tenderedAmountKurus = overpay.enteredAmountKurus,
                        entryDateMillis = overpay.entryDateUtcMillis,
                        note = overpay.note,
                        paymentMethod = overpay.paymentMethod,
                        nowMillis = nowMillis,
                    )
                }
            }

            if (attempt is SubmitAttempt.Executed) {
                attempt.value.fold(
                    onSuccess = { result -> handleCappedPaymentResult(result) },
                    onFailure = {
                        dialogs.update { state ->
                            state.copy(
                                overpaymentDialog = state.overpaymentDialog?.copy(
                                    isSubmitting = false,
                                    submitErrorRes = R.string.error_database_write_failed,
                                ),
                                entryDialog = state.entryDialog?.copy(isSubmitting = false),
                            )
                        }
                    },
                )
            }
        }
    }

    private fun executeAddDebt(
        amountKurus: Long,
        entryDateMillis: Long,
        dueDateMillis: Long?,
        note: String,
        nowMillis: Long,
    ) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = mutationSubmitter.runIfIdle {
                setEntryDialogSubmitting(true)
                runCatchingSafe {
                    repository.addDebt(
                        customerId = customerId,
                        amountKurus = amountKurus,
                        entryDateMillis = entryDateMillis,
                        dueDateMillis = dueDateMillis,
                        note = note,
                        nowMillis = nowMillis,
                    )
                }
            }
            if (attempt is SubmitAttempt.Executed) {
                attempt.value.fold(
                    onSuccess = { handleEntryMutationResult(it, R.string.msg_debt_added) },
                    onFailure = { showEntryFormDatabaseError() },
                )
            }
        }
    }

    private fun executeAddPayment(
        amountKurus: Long,
        entryDateMillis: Long,
        note: String,
        paymentMethod: PaymentMethod,
        nowMillis: Long,
    ) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = mutationSubmitter.runIfIdle {
                setEntryDialogSubmitting(true)
                runCatchingSafe {
                    repository.addPayment(
                        customerId = customerId,
                        amountKurus = amountKurus,
                        entryDateMillis = entryDateMillis,
                        note = note,
                        paymentMethod = paymentMethod,
                        nowMillis = nowMillis,
                    )
                }
            }
            if (attempt is SubmitAttempt.Executed) {
                attempt.value.fold(
                    onSuccess = { handleEntryMutationResult(it, R.string.msg_payment_added) },
                    onFailure = { showEntryFormDatabaseError() },
                )
            }
        }
    }

    private fun executeAddRefund(
        amountKurus: Long,
        entryDateMillis: Long,
        note: String,
        nowMillis: Long,
    ) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = mutationSubmitter.runIfIdle {
                setEntryDialogSubmitting(true)
                runCatchingSafe {
                    repository.addRefund(
                        customerId = customerId,
                        amountKurus = amountKurus,
                        entryDateMillis = entryDateMillis,
                        note = note,
                        nowMillis = nowMillis,
                    )
                }
            }
            if (attempt is SubmitAttempt.Executed) {
                attempt.value.fold(
                    onSuccess = { handleEntryMutationResult(it, R.string.msg_refund_added) },
                    onFailure = { showEntryFormDatabaseError() },
                )
            }
        }
    }

    private fun executeCorrectEntry(
        originalEntryId: Long,
        newEntryType: LedgerEntryType,
        newAmountKurus: Long,
        newEntryDateMillis: Long,
        newDueDateMillis: Long?,
        newNote: String,
        reversalNote: String,
        newPaymentMethod: PaymentMethod?,
        nowMillis: Long,
    ) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = mutationSubmitter.runIfIdle {
                setEntryDialogSubmitting(true)
                runCatchingSafe {
                    repository.correctEntry(
                        originalEntryId = originalEntryId,
                        newEntryType = newEntryType,
                        newAmountKurus = newAmountKurus,
                        newEntryDateMillis = newEntryDateMillis,
                        newDueDateMillis = newDueDateMillis,
                        newNote = newNote,
                        reversalNote = reversalNote,
                        newPaymentMethod = newPaymentMethod,
                        nowMillis = nowMillis,
                    )
                }
            }
            if (attempt is SubmitAttempt.Executed) {
                attempt.value.fold(
                    onSuccess = { handleCorrectionResult(it) },
                    onFailure = { showEntryFormDatabaseError() },
                )
            }
        }
    }

    private fun setEntryDialogSubmitting(isSubmitting: Boolean) {
        dialogs.update { state ->
            val current = state.entryDialog ?: return@update state
            state.copy(
                entryDialog = current.copy(
                    isSubmitting = isSubmitting,
                    amountErrorRes = null,
                    amountErrorArg = null,
                    dateErrorRes = null,
                    submitErrorRes = null,
                ),
            )
        }
    }

    private fun setOverpaymentSubmitting(isSubmitting: Boolean) {
        dialogs.update { state ->
            state.copy(
                overpaymentDialog = state.overpaymentDialog?.copy(
                    isSubmitting = isSubmitting,
                    submitErrorRes = null,
                ),
                entryDialog = state.entryDialog?.copy(isSubmitting = isSubmitting),
            )
        }
    }

    private fun showEntryFormDatabaseError() {
        dialogs.update { state ->
            state.copy(
                entryDialog = state.entryDialog?.copy(
                    isSubmitting = false,
                    submitErrorRes = R.string.error_database_write_failed,
                ),
                overpaymentDialog = null,
            )
        }
    }

    private fun handleCappedPaymentResult(result: CappedPaymentResult) {
        when (result) {
            is CappedPaymentResult.Success -> {
                val message = if (result.changeReturnedKurus > 0L) {
                    DetailSnackbarMessage(
                        messageRes = R.string.msg_payment_capped_with_change,
                        formattedArgs = listOf(
                            BalanceCalculator.formatKurusAsTurkishLira(result.recordedAmountKurus),
                            BalanceCalculator.formatKurusAsTurkishLira(result.changeReturnedKurus),
                        ),
                    )
                } else {
                    DetailSnackbarMessage(R.string.msg_payment_added)
                }
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        overpaymentDialog = null,
                        snackbarMessage = message,
                    )
                }
            }
            is CappedPaymentResult.ValidationError -> {
                dialogs.update { state ->
                    val current = state.entryDialog
                    val updatedEntry = current?.let {
                        when (result.reason) {
                            ValidationReason.ENTRY_DATE_IN_FUTURE -> it.copy(
                                isSubmitting = false,
                                dateErrorRes = R.string.error_entry_date_future,
                            )
                            ValidationReason.DUE_DATE_BEFORE_ENTRY_DATE -> it.copy(
                                isSubmitting = false,
                                dateErrorRes = R.string.error_due_date_before_entry,
                            )
                            else -> it.copy(
                                isSubmitting = false,
                                amountErrorRes = R.string.error_amount_zero,
                            )
                        }
                    }
                    state.copy(
                        overpaymentDialog = null,
                        entryDialog = updatedEntry,
                    )
                }
            }
            CappedPaymentResult.NoDebtToPay -> {
                dialogs.update { state ->
                    state.copy(
                        overpaymentDialog = null,
                        entryDialog = state.entryDialog?.copy(
                            isSubmitting = false,
                            submitErrorRes = R.string.error_no_debt_to_pay,
                        ),
                    )
                }
            }
            CappedPaymentResult.CustomerArchived -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        overpaymentDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.error_customer_archived),
                    )
                }
            }
            CappedPaymentResult.CustomerNotFound -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        overpaymentDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.error_customer_not_found),
                    )
                }
            }
        }
    }

    private fun handleEntryMutationResult(
        result: EntryMutationResult,
        @StringRes successMessageRes: Int,
    ) {
        when (result) {
            is EntryMutationResult.Success -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        overpaymentDialog = null,
                        snackbarMessage = DetailSnackbarMessage(successMessageRes),
                    )
                }
            }
            is EntryMutationResult.ValidationError -> {
                dialogs.update { state ->
                    val current = state.entryDialog ?: return@update state
                    val updated = when (result.reason) {
                        ValidationReason.ENTRY_DATE_IN_FUTURE -> current.copy(
                            isSubmitting = false,
                            dateErrorRes = R.string.error_entry_date_future,
                        )
                        ValidationReason.DUE_DATE_BEFORE_ENTRY_DATE -> current.copy(
                            isSubmitting = false,
                            dateErrorRes = R.string.error_due_date_before_entry,
                        )
                        else -> current.copy(
                            isSubmitting = false,
                            amountErrorRes = R.string.error_amount_zero,
                        )
                    }
                    state.copy(entryDialog = updated, overpaymentDialog = null)
                }
            }
            EntryMutationResult.NoCreditToRefund -> {
                dialogs.update { state ->
                    val current = state.entryDialog ?: return@update state
                    state.copy(
                        entryDialog = current.copy(
                            isSubmitting = false,
                            amountErrorRes = R.string.error_refund_no_credit,
                            amountErrorArg = null,
                        ),
                        overpaymentDialog = null,
                    )
                }
            }
            is EntryMutationResult.RefundExceedsCredit -> {
                dialogs.update { state ->
                    val current = state.entryDialog ?: return@update state
                    state.copy(
                        entryDialog = current.copy(
                            isSubmitting = false,
                            amountErrorRes = R.string.error_refund_exceeds_credit,
                            amountErrorArg = BalanceCalculator.formatKurusAsTurkishLira(result.maxRefundableKurus),
                        ),
                        overpaymentDialog = null,
                    )
                }
            }
            EntryMutationResult.CustomerArchived -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        overpaymentDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.error_customer_archived),
                    )
                }
            }
            EntryMutationResult.CustomerNotFound -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        overpaymentDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.error_customer_not_found),
                    )
                }
            }
            EntryMutationResult.EntryNotFound -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        overpaymentDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.error_entry_not_found),
                    )
                }
            }
            EntryMutationResult.CannotReverseReversal -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        overpaymentDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.error_cannot_reverse_reversal),
                    )
                }
            }
            EntryMutationResult.AlreadyReversed -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        overpaymentDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.error_already_reversed),
                    )
                }
            }
        }
    }

    private fun handleCorrectionResult(result: CorrectionResult) {
        when (result) {
            is CorrectionResult.Success -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.msg_entry_corrected),
                    )
                }
            }
            is CorrectionResult.ValidationError -> {
                dialogs.update { state ->
                    val current = state.entryDialog ?: return@update state
                    val updated = when (result.reason) {
                        ValidationReason.ENTRY_DATE_IN_FUTURE -> current.copy(
                            isSubmitting = false,
                            dateErrorRes = R.string.error_entry_date_future,
                        )
                        ValidationReason.DUE_DATE_BEFORE_ENTRY_DATE -> current.copy(
                            isSubmitting = false,
                            dateErrorRes = R.string.error_due_date_before_entry,
                        )
                        else -> current.copy(
                            isSubmitting = false,
                            amountErrorRes = R.string.error_amount_zero,
                        )
                    }
                    state.copy(entryDialog = updated)
                }
            }
            CorrectionResult.CannotCorrectRefund -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.error_cannot_correct_refund),
                    )
                }
            }
            CorrectionResult.CustomerArchived -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.error_customer_archived),
                    )
                }
            }
            CorrectionResult.CustomerNotFound -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.error_customer_not_found),
                    )
                }
            }
            CorrectionResult.EntryNotFound -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.error_entry_not_found),
                    )
                }
            }
            CorrectionResult.CannotReverseReversal -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.error_cannot_reverse_reversal),
                    )
                }
            }
            CorrectionResult.AlreadyReversed -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.error_already_reversed),
                    )
                }
            }
        }
    }

    // --- Onaylı İptal ---

    fun openReversalDialog(entry: LedgerEntry) {
        if (entry.entryType == LedgerEntryType.REVERSAL) return
        dialogs.update {
            it.copy(reversalDialog = ReversalDialogState(targetEntry = entry))
        }
    }

    fun dismissReversalDialog() {
        val current = dialogs.value.reversalDialog ?: return
        if (current.isSubmitting) return
        dialogs.update { it.copy(reversalDialog = null) }
    }

    fun onReversalReasonChange(reason: String) {
        dialogs.update { state ->
            val current = state.reversalDialog ?: return@update state
            state.copy(reversalDialog = current.copy(reason = reason, submitErrorRes = null))
        }
    }

    fun confirmReversal() {
        val dialog = dialogs.value.reversalDialog ?: return
        val nowMillis = nowProvider()

        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = mutationSubmitter.runIfIdle {
                dialogs.update { state ->
                    val current = state.reversalDialog ?: return@update state
                    state.copy(reversalDialog = current.copy(isSubmitting = true, submitErrorRes = null))
                }
                runCatchingSafe {
                    repository.reverseEntry(
                        entryId = dialog.targetEntry.id,
                        reasonNote = dialog.reason,
                        nowMillis = nowMillis,
                    )
                }
            }

            if (attempt is SubmitAttempt.Executed) {
                attempt.value.fold(
                    onSuccess = { result ->
                        val messageRes = when (result) {
                            is EntryMutationResult.Success -> R.string.msg_entry_reversed
                            EntryMutationResult.CannotReverseReversal -> R.string.error_cannot_reverse_reversal
                            EntryMutationResult.AlreadyReversed -> R.string.error_already_reversed
                            EntryMutationResult.CustomerArchived -> R.string.error_customer_archived
                            EntryMutationResult.EntryNotFound -> R.string.error_entry_not_found
                            EntryMutationResult.CustomerNotFound -> R.string.error_customer_not_found
                            EntryMutationResult.NoCreditToRefund,
                            is EntryMutationResult.RefundExceedsCredit,
                            is EntryMutationResult.ValidationError,
                            -> R.string.error_generic_operation
                        }
                        dialogs.update {
                            it.copy(
                                reversalDialog = null,
                                snackbarMessage = DetailSnackbarMessage(messageRes),
                            )
                        }
                    },
                    onFailure = {
                        dialogs.update { state ->
                            state.copy(
                                reversalDialog = state.reversalDialog?.copy(
                                    isSubmitting = false,
                                    submitErrorRes = R.string.error_database_write_failed,
                                ),
                            )
                        }
                    },
                )
            }
        }
    }

    // --- Müşteri Düzenleme (Çakışan İsim Kontrolü + Hata Yakalama) ---

    fun openEditCustomerDialog() {
        val customer = uiState.value.customer ?: return
        dialogs.update {
            it.copy(
                editCustomerDialog = CustomerFormDialogState(
                    name = customer.name,
                    phone = customer.phone.orEmpty(),
                    accountType = customer.accountType,
                    companyTitle = customer.companyTitle.orEmpty(),
                    taxOffice = customer.taxOffice.orEmpty(),
                    taxNumber = customer.taxNumber.orEmpty(),
                    selectedGroupId = customer.groupId,
                ),
                duplicateEditWarning = null,
            )
        }
    }

    fun dismissEditCustomerDialog() {
        val current = dialogs.value.editCustomerDialog ?: return
        if (current.isSubmitting) return
        dialogs.update { it.copy(editCustomerDialog = null, duplicateEditWarning = null) }
    }

    fun onEditCustomerNameChange(name: String) {
        dialogs.update { state ->
            val current = state.editCustomerDialog ?: return@update state
            state.copy(
                editCustomerDialog = current.copy(
                    name = name,
                    nameErrorRes = null,
                    submitErrorRes = null,
                ),
            )
        }
    }

    fun onEditCustomerPhoneChange(phone: String) {
        dialogs.update { state ->
            val current = state.editCustomerDialog ?: return@update state
            state.copy(editCustomerDialog = current.copy(phone = phone, submitErrorRes = null))
        }
    }

    fun onEditCustomerAccountTypeChange(accountType: AccountType) {
        dialogs.update { state ->
            val current = state.editCustomerDialog ?: return@update state
            state.copy(
                editCustomerDialog = current.copy(
                    accountType = accountType,
                    submitErrorRes = null,
                ),
            )
        }
    }

    fun onEditCustomerCompanyTitleChange(companyTitle: String) {
        dialogs.update { state ->
            val current = state.editCustomerDialog ?: return@update state
            state.copy(
                editCustomerDialog = current.copy(
                    companyTitle = companyTitle,
                    submitErrorRes = null,
                ),
            )
        }
    }

    fun onEditCustomerTaxOfficeChange(taxOffice: String) {
        dialogs.update { state ->
            val current = state.editCustomerDialog ?: return@update state
            state.copy(
                editCustomerDialog = current.copy(
                    taxOffice = taxOffice,
                    submitErrorRes = null,
                ),
            )
        }
    }

    fun onEditCustomerTaxNumberChange(taxNumber: String) {
        val sanitized = TaxNumberValidator.sanitizeDigits(taxNumber)
        dialogs.update { state ->
            val current = state.editCustomerDialog ?: return@update state
            state.copy(
                editCustomerDialog = current.copy(
                    taxNumber = sanitized,
                    submitErrorRes = null,
                ),
            )
        }
    }

    fun onEditCustomerGroupSelected(groupId: Long?) {
        dialogs.update { state ->
            val current = state.editCustomerDialog ?: return@update state
            state.copy(
                editCustomerDialog = current.copy(
                    selectedGroupId = groupId,
                    submitErrorRes = null,
                ),
            )
        }
    }

    fun onToggleEditFormInlineNewGroup() {
        dialogs.update { state ->
            val current = state.editCustomerDialog ?: return@update state
            state.copy(
                editCustomerDialog = current.copy(
                    showInlineNewGroup = !current.showInlineNewGroup,
                    inlineNewGroupName = "",
                    inlineNewGroupErrorRes = null,
                ),
            )
        }
    }

    fun onEditFormInlineNewGroupNameChange(name: String) {
        dialogs.update { state ->
            val current = state.editCustomerDialog ?: return@update state
            state.copy(
                editCustomerDialog = current.copy(
                    inlineNewGroupName = name,
                    inlineNewGroupErrorRes = null,
                ),
            )
        }
    }

    fun onCreateInlineGroupInEditForm() {
        val dialog = dialogs.value.editCustomerDialog ?: return
        val rawName = dialog.inlineNewGroupName
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = groupSubmitter.runIfIdle {
                runCatchingSafe {
                    repository.addGroup(name = rawName, nowMillis = nowProvider())
                }
            }
            if (attempt is SubmitAttempt.Executed) {
                attempt.value.fold(
                    onSuccess = { res ->
                        when (res) {
                            is GroupMutationResult.Success -> {
                                dialogs.update { state ->
                                    val current = state.editCustomerDialog ?: return@update state
                                    state.copy(
                                        editCustomerDialog = current.copy(
                                            selectedGroupId = res.groupId,
                                            showInlineNewGroup = false,
                                            inlineNewGroupName = "",
                                            inlineNewGroupErrorRes = null,
                                        ),
                                    )
                                }
                            }
                            is GroupMutationResult.ValidationError -> {
                                dialogs.update { state ->
                                    val current = state.editCustomerDialog ?: return@update state
                                    state.copy(
                                        editCustomerDialog = current.copy(
                                            inlineNewGroupErrorRes = CustomerListViewModel.mapGroupValidationError(res.error),
                                        ),
                                    )
                                }
                            }
                            GroupMutationResult.GroupNotFound -> Unit
                        }
                    },
                    onFailure = {
                        dialogs.update { state ->
                            val current = state.editCustomerDialog ?: return@update state
                            state.copy(
                                editCustomerDialog = current.copy(
                                    inlineNewGroupErrorRes = R.string.error_database_write_failed,
                                ),
                            )
                        }
                    },
                )
            }
        }
    }

    fun dismissDuplicateEditWarning() {
        dialogs.update { it.copy(duplicateEditWarning = null) }
    }

    fun confirmDuplicateEditCustomer() {
        dialogs.update { it.copy(duplicateEditWarning = null) }
        saveCustomerEdit(forceDuplicate = true)
    }

    fun saveCustomerEdit(forceDuplicate: Boolean = false) {
        val dialog = dialogs.value.editCustomerDialog ?: return
        val cleanName = BalanceCalculator.normalizeCustomerName(dialog.name)
        if (cleanName == null) {
            dialogs.update { state ->
                val current = state.editCustomerDialog ?: return@update state
                state.copy(editCustomerDialog = current.copy(nameErrorRes = R.string.error_customer_name_blank))
            }
            return
        }

        // Kaydedilmemiş satır içi yeni grup adı kontrolü:
        // - Boş veya 41+ karakter ise kaydı durdurup açık hata göster.
        // - Mevcut grupla (Türkçe harf duyarsız, kırpılmış) aynıysa yeni grup oluşturma, mevcut grubu ata.
        // - Geçerli ve yeni ise kayıt sırasında oluşturup müşteriye ata.
        var preResolvedGroupId: Long? = dialog.selectedGroupId
        var pendingNewGroupName: String? = null
        if (dialog.showInlineNewGroup) {
            val trimmedGroupName = dialog.inlineNewGroupName.trim()
            if (trimmedGroupName.isEmpty()) {
                dialogs.update { state ->
                    val current = state.editCustomerDialog ?: return@update state
                    state.copy(
                        editCustomerDialog = current.copy(
                            inlineNewGroupErrorRes = R.string.error_group_name_blank,
                        ),
                    )
                }
                return
            }
            if (trimmedGroupName.length > CustomerGroupValidator.MAX_NAME_LENGTH) {
                dialogs.update { state ->
                    val current = state.editCustomerDialog ?: return@update state
                    state.copy(
                        editCustomerDialog = current.copy(
                            inlineNewGroupErrorRes = R.string.error_group_name_too_long,
                        ),
                    )
                }
                return
            }
            val normalizedCandidate = CustomerGroupValidator.normalizeForComparison(trimmedGroupName)
            val existingMatch = latestGroups.firstOrNull {
                CustomerGroupValidator.normalizeForComparison(it.name) == normalizedCandidate
            }
            if (existingMatch != null) {
                preResolvedGroupId = existingMatch.id
                pendingNewGroupName = null
            } else {
                pendingNewGroupName = trimmedGroupName
            }
        }

        if (!forceDuplicate) {
            val duplicates = CustomerListRules.findDuplicateNameMatches(
                allCustomers = latestAllCustomers,
                candidateName = cleanName,
                excludeCustomerId = customerId,
            )
            if (duplicates.isNotEmpty()) {
                dialogs.update {
                    it.copy(
                        duplicateEditWarning = DuplicateCustomerWarningState(
                            candidateName = cleanName,
                            hasActiveMatch = duplicates.any { match -> !match.isArchived },
                            hasArchivedMatch = duplicates.any { match -> match.isArchived },
                            isEditMode = true,
                        ),
                    )
                }
                return
            }
        }

        val nowMillis = nowProvider()
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = mutationSubmitter.runIfIdle {
                dialogs.update { state ->
                    val current = state.editCustomerDialog ?: return@update state
                    state.copy(
                        editCustomerDialog = current.copy(
                            isSubmitting = true,
                            nameErrorRes = null,
                            inlineNewGroupErrorRes = null,
                            submitErrorRes = null,
                        ),
                    )
                }
                runCatchingSafe {
                    val finalGroupId: Long? = if (pendingNewGroupName != null) {
                        when (val groupRes = repository.addGroup(name = pendingNewGroupName, nowMillis = nowMillis)) {
                            is GroupMutationResult.Success -> groupRes.groupId
                            is GroupMutationResult.ValidationError -> {
                                // Eşzamanlı yarışta aynı grup zaten eklendiyse onu seç; aksi halde durdur
                                val retryMatch = latestGroups.firstOrNull {
                                    CustomerGroupValidator.normalizeForComparison(it.name) ==
                                        CustomerGroupValidator.normalizeForComparison(pendingNewGroupName)
                                }
                                if (retryMatch != null) {
                                    retryMatch.id
                                } else {
                                    return@runCatchingSafe InlineGroupResolutionFailure(
                                        CustomerListViewModel.mapGroupValidationError(groupRes.error),
                                    )
                                }
                            }
                            GroupMutationResult.GroupNotFound -> preResolvedGroupId
                        }
                    } else {
                        preResolvedGroupId
                    }

                    val isCompany = dialog.accountType == AccountType.COMPANY
                    repository.updateCustomer(
                        customerId = customerId,
                        name = cleanName,
                        phone = dialog.phone,
                        nowMillis = nowMillis,
                        accountType = dialog.accountType,
                        companyTitle = if (isCompany) dialog.companyTitle else null,
                        taxOffice = if (isCompany) dialog.taxOffice else null,
                        taxNumber = if (isCompany) dialog.taxNumber else null,
                        groupId = finalGroupId,
                    )
                }
            }

            if (attempt is SubmitAttempt.Executed) {
                attempt.value.fold(
                    onSuccess = { outcome ->
                        when (outcome) {
                            is InlineGroupResolutionFailure -> {
                                dialogs.update { state ->
                                    val current = state.editCustomerDialog ?: return@update state
                                    state.copy(
                                        editCustomerDialog = current.copy(
                                            isSubmitting = false,
                                            inlineNewGroupErrorRes = outcome.errorRes,
                                        ),
                                    )
                                }
                            }
                            is CustomerMutationResult.Success -> {
                                dialogs.update {
                                    it.copy(
                                        editCustomerDialog = null,
                                        duplicateEditWarning = null,
                                        snackbarMessage = DetailSnackbarMessage(R.string.msg_customer_updated),
                                    )
                                }
                            }
                            is CustomerMutationResult.ValidationError -> {
                                dialogs.update { state ->
                                    val current = state.editCustomerDialog ?: return@update state
                                    state.copy(
                                        editCustomerDialog = current.copy(
                                            isSubmitting = false,
                                            nameErrorRes = R.string.error_customer_name_blank,
                                        ),
                                    )
                                }
                            }
                            CustomerMutationResult.CustomerNotFound -> {
                                dialogs.update {
                                    it.copy(
                                        editCustomerDialog = null,
                                        duplicateEditWarning = null,
                                        snackbarMessage = DetailSnackbarMessage(R.string.error_customer_not_found),
                                    )
                                }
                            }
                        }
                    },
                    onFailure = {
                        dialogs.update { state ->
                            state.copy(
                                editCustomerDialog = state.editCustomerDialog?.copy(
                                    isSubmitting = false,
                                    submitErrorRes = R.string.error_database_write_failed,
                                ),
                            )
                        }
                    },
                )
            }
        }
    }

    // --- Müşteri Detayından Hızlı Grup Seçimi / Değiştirme ---

    fun openGroupPicker() {
        if (uiState.value.customer == null) return
        dialogs.update {
            it.copy(groupPicker = CustomerGroupPickerState())
        }
    }

    fun dismissGroupPicker() {
        val current = dialogs.value.groupPicker ?: return
        if (current.isSubmitting) return
        dialogs.update { it.copy(groupPicker = null) }
    }

    fun onToggleGroupPickerInlineNewGroup() {
        dialogs.update { state ->
            val picker = state.groupPicker ?: return@update state
            state.copy(
                groupPicker = picker.copy(
                    showInlineNewGroup = !picker.showInlineNewGroup,
                    inlineNewGroupName = "",
                    inlineNewGroupErrorRes = null,
                ),
            )
        }
    }

    fun onGroupPickerInlineNewGroupNameChange(name: String) {
        dialogs.update { state ->
            val picker = state.groupPicker ?: return@update state
            state.copy(
                groupPicker = picker.copy(
                    inlineNewGroupName = name,
                    inlineNewGroupErrorRes = null,
                ),
            )
        }
    }

    fun assignCustomerGroup(groupId: Long?) {
        val customer = uiState.value.customer ?: return
        val nowMillis = nowProvider()
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = mutationSubmitter.runIfIdle {
                dialogs.update { state ->
                    state.copy(groupPicker = state.groupPicker?.copy(isSubmitting = true))
                }
                runCatchingSafe {
                    val isCompany = customer.accountType == AccountType.COMPANY
                    repository.updateCustomer(
                        customerId = customer.id,
                        name = customer.name,
                        phone = customer.phone,
                        nowMillis = nowMillis,
                        accountType = customer.accountType,
                        companyTitle = if (isCompany) customer.companyTitle else null,
                        taxOffice = if (isCompany) customer.taxOffice else null,
                        taxNumber = if (isCompany) customer.taxNumber else null,
                        groupId = groupId,
                    )
                }
            }
            if (attempt is SubmitAttempt.Executed) {
                attempt.value.fold(
                    onSuccess = { mutationResult ->
                        when (mutationResult) {
                            is CustomerMutationResult.Success -> {
                                dialogs.update {
                                    it.copy(
                                        groupPicker = null,
                                        snackbarMessage = DetailSnackbarMessage(R.string.msg_customer_group_updated),
                                    )
                                }
                            }
                            CustomerMutationResult.CustomerNotFound -> {
                                dialogs.update {
                                    it.copy(
                                        groupPicker = null,
                                        snackbarMessage = DetailSnackbarMessage(R.string.error_customer_not_found),
                                    )
                                }
                            }
                            is CustomerMutationResult.ValidationError -> {
                                dialogs.update { state ->
                                    state.copy(
                                        groupPicker = state.groupPicker?.copy(isSubmitting = false),
                                        snackbarMessage = DetailSnackbarMessage(R.string.error_generic_operation),
                                    )
                                }
                            }
                        }
                    },
                    onFailure = {
                        dialogs.update { state ->
                            state.copy(
                                groupPicker = state.groupPicker?.copy(isSubmitting = false),
                                snackbarMessage = DetailSnackbarMessage(R.string.error_database_write_failed),
                            )
                        }
                    },
                )
            }
        }
    }

    fun createAndAssignGroupFromPicker() {
        val picker = dialogs.value.groupPicker ?: return
        val customer = uiState.value.customer ?: return
        val trimmed = picker.inlineNewGroupName.trim()
        if (trimmed.isEmpty()) {
            dialogs.update { state ->
                val current = state.groupPicker ?: return@update state
                state.copy(groupPicker = current.copy(inlineNewGroupErrorRes = R.string.error_group_name_blank))
            }
            return
        }
        if (trimmed.length > CustomerGroupValidator.MAX_NAME_LENGTH) {
            dialogs.update { state ->
                val current = state.groupPicker ?: return@update state
                state.copy(groupPicker = current.copy(inlineNewGroupErrorRes = R.string.error_group_name_too_long))
            }
            return
        }

        val normalizedCandidate = CustomerGroupValidator.normalizeForComparison(trimmed)
        val existingMatch = latestGroups.firstOrNull {
            CustomerGroupValidator.normalizeForComparison(it.name) == normalizedCandidate
        }
        if (existingMatch != null) {
            assignCustomerGroup(existingMatch.id)
            return
        }

        val nowMillis = nowProvider()
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = mutationSubmitter.runIfIdle {
                dialogs.update { state ->
                    val current = state.groupPicker ?: return@update state
                    state.copy(
                        groupPicker = current.copy(
                            isSubmitting = true,
                            inlineNewGroupErrorRes = null,
                        ),
                    )
                }
                runCatchingSafe {
                    when (val groupRes = repository.addGroup(name = trimmed, nowMillis = nowMillis)) {
                        is GroupMutationResult.Success -> {
                            val isCompany = customer.accountType == AccountType.COMPANY
                            repository.updateCustomer(
                                customerId = customer.id,
                                name = customer.name,
                                phone = customer.phone,
                                nowMillis = nowMillis,
                                accountType = customer.accountType,
                                companyTitle = if (isCompany) customer.companyTitle else null,
                                taxOffice = if (isCompany) customer.taxOffice else null,
                                taxNumber = if (isCompany) customer.taxNumber else null,
                                groupId = groupRes.groupId,
                            )
                        }
                        is GroupMutationResult.ValidationError -> {
                            InlineGroupResolutionFailure(
                                CustomerListViewModel.mapGroupValidationError(groupRes.error),
                            )
                        }
                        GroupMutationResult.GroupNotFound -> CustomerMutationResult.CustomerNotFound
                    }
                }
            }
            if (attempt is SubmitAttempt.Executed) {
                attempt.value.fold(
                    onSuccess = { outcome ->
                        when (outcome) {
                            is InlineGroupResolutionFailure -> {
                                dialogs.update { state ->
                                    val current = state.groupPicker ?: return@update state
                                    state.copy(
                                        groupPicker = current.copy(
                                            isSubmitting = false,
                                            inlineNewGroupErrorRes = outcome.errorRes,
                                        ),
                                    )
                                }
                            }
                            is CustomerMutationResult.Success -> {
                                dialogs.update {
                                    it.copy(
                                        groupPicker = null,
                                        snackbarMessage = DetailSnackbarMessage(R.string.msg_customer_group_updated),
                                    )
                                }
                            }
                            CustomerMutationResult.CustomerNotFound -> {
                                dialogs.update {
                                    it.copy(
                                        groupPicker = null,
                                        snackbarMessage = DetailSnackbarMessage(R.string.error_customer_not_found),
                                    )
                                }
                            }
                            is CustomerMutationResult.ValidationError -> {
                                dialogs.update { state ->
                                    state.copy(
                                        groupPicker = state.groupPicker?.copy(isSubmitting = false),
                                        snackbarMessage = DetailSnackbarMessage(R.string.error_generic_operation),
                                    )
                                }
                            }
                        }
                    },
                    onFailure = {
                        dialogs.update { state ->
                            state.copy(
                                groupPicker = state.groupPicker?.copy(isSubmitting = false),
                                snackbarMessage = DetailSnackbarMessage(R.string.error_database_write_failed),
                            )
                        }
                    },
                )
            }
        }
    }

    private data class InlineGroupResolutionFailure(@StringRes val errorRes: Int)

    // --- Onaylı Arşivleme / Arşivden Çıkarma ---

    fun requestArchiveToggle() {
        val state = uiState.value
        val customer = state.customer ?: return

        if (!customer.isArchived && !BalanceCalculator.canArchiveCustomer(state.balanceKurus)) {
            dialogs.update {
                it.copy(
                    snackbarMessage = DetailSnackbarMessage(
                        messageRes = R.string.error_archive_nonzero_balance,
                        formattedArgs = listOf(BalanceCalculator.formatKurusAsTurkishLira(state.balanceKurus)),
                    ),
                )
            }
            return
        }

        dialogs.update {
            it.copy(
                archiveDialog = ArchiveDialogState(
                    customerName = customer.name,
                    isUnarchive = customer.isArchived,
                ),
            )
        }
    }

    fun dismissArchiveDialog() {
        val current = dialogs.value.archiveDialog ?: return
        if (current.isSubmitting) return
        dialogs.update { it.copy(archiveDialog = null) }
    }

    fun confirmArchiveToggle() {
        val dialog = dialogs.value.archiveDialog ?: return
        val nowMillis = nowProvider()

        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (dialog.isUnarchive) {
                val attempt = mutationSubmitter.runIfIdle {
                    setArchiveSubmitting(true)
                    runCatchingSafe { repository.unarchiveCustomer(customerId, nowMillis) }
                }
                if (attempt is SubmitAttempt.Executed) {
                    attempt.value.fold(
                        onSuccess = { res ->
                            val msg = when (res) {
                                UnarchiveCustomerResult.Unarchived,
                                UnarchiveCustomerResult.AlreadyActive,
                                -> DetailSnackbarMessage(R.string.msg_customer_unarchived)
                                UnarchiveCustomerResult.CustomerNotFound ->
                                    DetailSnackbarMessage(R.string.error_customer_not_found)
                            }
                            dialogs.update { it.copy(archiveDialog = null, snackbarMessage = msg) }
                        },
                        onFailure = {
                            dialogs.update { state ->
                                state.copy(
                                    archiveDialog = state.archiveDialog?.copy(
                                        isSubmitting = false,
                                        submitErrorRes = R.string.error_database_write_failed,
                                    ),
                                )
                            }
                        },
                    )
                }
            } else {
                val attempt = mutationSubmitter.runIfIdle {
                    setArchiveSubmitting(true)
                    runCatchingSafe { repository.archiveCustomer(customerId, nowMillis) }
                }
                if (attempt is SubmitAttempt.Executed) {
                    attempt.value.fold(
                        onSuccess = { res ->
                            val msg = when (res) {
                                ArchiveCustomerResult.Archived,
                                ArchiveCustomerResult.AlreadyArchived,
                                -> DetailSnackbarMessage(R.string.msg_customer_archived)
                                is ArchiveCustomerResult.NonZeroBalance -> DetailSnackbarMessage(
                                    messageRes = R.string.error_archive_nonzero_balance,
                                    formattedArgs = listOf(BalanceCalculator.formatKurusAsTurkishLira(res.balanceKurus)),
                                )
                                ArchiveCustomerResult.CustomerNotFound ->
                                    DetailSnackbarMessage(R.string.error_customer_not_found)
                            }
                            dialogs.update { it.copy(archiveDialog = null, snackbarMessage = msg) }
                        },
                        onFailure = {
                            dialogs.update { state ->
                                state.copy(
                                    archiveDialog = state.archiveDialog?.copy(
                                        isSubmitting = false,
                                        submitErrorRes = R.string.error_database_write_failed,
                                    ),
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    private fun setArchiveSubmitting(isSubmitting: Boolean) {
        dialogs.update { state ->
            val current = state.archiveDialog ?: return@update state
            state.copy(archiveDialog = current.copy(isSubmitting = isSubmitting, submitErrorRes = null))
        }
    }

    // --- PDF Ekstre Penceresi ---

    fun openStatementDialog() {
        val today = currentTodayUtcMidnightMillis()
        val monthRange = StatementCalculator.resolveDateRange(
            periodType = StatementPeriodType.THIS_MONTH,
            todayUtcMidnightMillis = today,
        )
        dialogs.update {
            it.copy(
                statementDialog = StatementExportDialogState(
                    periodType = StatementPeriodType.ALL,
                    customStartUtcMillis = monthRange.startUtcMidnightMillis ?: today,
                    customEndUtcMillis = today,
                ),
            )
        }
    }

    fun dismissStatementDialog() {
        dialogs.update { it.copy(statementDialog = null) }
    }

    fun onStatementPeriodTypeSelected(periodType: StatementPeriodType) {
        dialogs.update { state ->
            val current = state.statementDialog ?: return@update state
            state.copy(
                statementDialog = current.copy(
                    periodType = periodType,
                    showStartDatePicker = false,
                    showEndDatePicker = false,
                ),
            )
        }
    }

    fun openStatementStartDatePicker() {
        dialogs.update { state ->
            val current = state.statementDialog ?: return@update state
            state.copy(statementDialog = current.copy(showStartDatePicker = true))
        }
    }

    fun dismissStatementStartDatePicker() {
        dialogs.update { state ->
            val current = state.statementDialog ?: return@update state
            state.copy(statementDialog = current.copy(showStartDatePicker = false))
        }
    }

    fun onStatementStartDateSelected(pickerUtcMillis: Long) {
        val normalized = LedgerDateUtil.normalizePickerUtcMillis(pickerUtcMillis)
        dialogs.update { state ->
            val current = state.statementDialog ?: return@update state
            val adjustedEnd = if (normalized > current.customEndUtcMillis) normalized else current.customEndUtcMillis
            state.copy(
                statementDialog = current.copy(
                    customStartUtcMillis = normalized,
                    customEndUtcMillis = adjustedEnd,
                    showStartDatePicker = false,
                ),
            )
        }
    }

    fun openStatementEndDatePicker() {
        dialogs.update { state ->
            val current = state.statementDialog ?: return@update state
            state.copy(statementDialog = current.copy(showEndDatePicker = true))
        }
    }

    fun dismissStatementEndDatePicker() {
        dialogs.update { state ->
            val current = state.statementDialog ?: return@update state
            state.copy(statementDialog = current.copy(showEndDatePicker = false))
        }
    }

    fun onStatementEndDateSelected(pickerUtcMillis: Long) {
        val normalized = LedgerDateUtil.normalizePickerUtcMillis(pickerUtcMillis)
        dialogs.update { state ->
            val current = state.statementDialog ?: return@update state
            val adjustedStart = if (normalized < current.customStartUtcMillis) normalized else current.customStartUtcMillis
            state.copy(
                statementDialog = current.copy(
                    customStartUtcMillis = adjustedStart,
                    customEndUtcMillis = normalized,
                    showEndDatePicker = false,
                ),
            )
        }
    }

    fun showStatementError(@StringRes messageRes: Int) {
        dialogs.update {
            it.copy(
                statementDialog = null,
                snackbarMessage = DetailSnackbarMessage(messageRes),
            )
        }
    }

    fun clearSnackbarMessage() {
        dialogs.update { it.copy(snackbarMessage = null) }
    }

    @StringRes
    private fun validateDateErrorRes(
        entryDateUtcMidnight: Long,
        dueDateUtcMidnight: Long?,
        todayUtcMidnight: Long,
    ): Int? {
        return when (
            val check = LedgerDateUtil.validateEntryAndDueDate(
                entryDateUtcMidnight = entryDateUtcMidnight,
                dueDateUtcMidnight = dueDateUtcMidnight,
                todayUtcMidnight = todayUtcMidnight,
            )
        ) {
            DateValidationResult.Valid -> null
            is DateValidationResult.Invalid -> when (check.error) {
                DateValidationError.ENTRY_DATE_IN_FUTURE -> R.string.error_entry_date_future
                DateValidationError.DUE_DATE_BEFORE_ENTRY_DATE -> R.string.error_due_date_before_entry
            }
        }
    }

    @StringRes
    private fun mapMoneyErrorRes(error: MoneyParseError): Int = when (error) {
        MoneyParseError.EMPTY -> R.string.error_amount_empty
        MoneyParseError.NEGATIVE_NOT_ALLOWED -> R.string.error_amount_negative
        MoneyParseError.ZERO_NOT_ALLOWED -> R.string.error_amount_zero
        MoneyParseError.USE_COMMA_FOR_KURUS -> R.string.error_amount_use_comma
        MoneyParseError.TOO_MANY_FRACTION_DIGITS -> R.string.error_amount_too_many_decimals
        MoneyParseError.INVALID_FORMAT -> R.string.error_amount_invalid
        MoneyParseError.TOO_LARGE -> R.string.error_amount_too_large
    }

    companion object {
        fun provideFactory(
            repository: LedgerRepository,
            customerId: Long,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return CustomerDetailViewModel(
                    repository = repository,
                    customerId = customerId,
                ) as T
            }
        }
    }
}
