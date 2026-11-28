package com.yunusemredogan.veresiye.ui.detail

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.logic.DateValidationError
import com.yunusemredogan.veresiye.domain.logic.DateValidationResult
import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
import com.yunusemredogan.veresiye.domain.logic.MoneyParseError
import com.yunusemredogan.veresiye.domain.logic.MoneyParseResult
import com.yunusemredogan.veresiye.domain.logic.SingleFlightSubmitter
import com.yunusemredogan.veresiye.domain.logic.SubmitAttempt
import com.yunusemredogan.veresiye.domain.logic.TurkishMoneyParser
import com.yunusemredogan.veresiye.domain.model.ArchiveCustomerResult
import com.yunusemredogan.veresiye.domain.model.CorrectionResult
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerMutationResult
import com.yunusemredogan.veresiye.domain.model.EntryMutationResult
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.UnarchiveCustomerResult
import com.yunusemredogan.veresiye.domain.model.ValidationReason
import com.yunusemredogan.veresiye.domain.repository.LedgerRepository
import com.yunusemredogan.veresiye.ui.customers.CustomerFormDialogState
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.TimeZone
import kotlin.math.abs

sealed interface EntryFormMode {
    data object AddDebt : EntryFormMode
    data object AddPayment : EntryFormMode
    data class Correct(val originalEntryId: Long) : EntryFormMode
}

data class EntryFormDialogState(
    val mode: EntryFormMode,
    val entryType: LedgerEntryType,
    val amountInput: String = "",
    val entryDateUtcMillis: Long,
    val dueDateUtcMillis: Long? = null,
    val note: String = "",
    val reversalReason: String = "",
    @StringRes val amountErrorRes: Int? = null,
    @StringRes val dateErrorRes: Int? = null,
    val showEntryDatePicker: Boolean = false,
    val showDueDatePicker: Boolean = false,
    val isSubmitting: Boolean = false,
)

data class ReversalDialogState(
    val targetEntry: LedgerEntry,
    val reason: String = "",
    val isSubmitting: Boolean = false,
)

data class ArchiveDialogState(
    val customerName: String,
    val isUnarchive: Boolean,
    val isSubmitting: Boolean = false,
)

data class DetailSnackbarMessage(
    @StringRes val messageRes: Int,
    val formattedArg: String? = null,
)

data class CustomerDetailUiState(
    val isLoaded: Boolean = false,
    val customer: Customer? = null,
    val balanceKurus: Long = 0L,
    val entries: List<LedgerEntry> = emptyList(),
    val reversedEntryIds: Set<Long> = emptySet(),
    val entryDialog: EntryFormDialogState? = null,
    val reversalDialog: ReversalDialogState? = null,
    val editCustomerDialog: CustomerFormDialogState? = null,
    val archiveDialog: ArchiveDialogState? = null,
    val snackbarMessage: DetailSnackbarMessage? = null,
)

private data class CustomerDetailDialogs(
    val entryDialog: EntryFormDialogState? = null,
    val reversalDialog: ReversalDialogState? = null,
    val editCustomerDialog: CustomerFormDialogState? = null,
    val archiveDialog: ArchiveDialogState? = null,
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

    val uiState: StateFlow<CustomerDetailUiState> = combine(
        repository.observeCustomer(customerId),
        repository.observeCustomerEntries(customerId),
        dialogs,
    ) { customer, entries, dialogState ->
        val balance = BalanceCalculator.calculateCustomerBalanceKurus(entries)
        val reversedIds = entries.mapNotNull { it.reversesEntryId }.toSet()

        CustomerDetailUiState(
            isLoaded = true,
            customer = customer,
            balanceKurus = balance,
            entries = entries,
            reversedEntryIds = reversedIds,
            entryDialog = dialogState.entryDialog,
            reversalDialog = dialogState.reversalDialog,
            editCustomerDialog = dialogState.editCustomerDialog,
            archiveDialog = dialogState.archiveDialog,
            snackbarMessage = dialogState.snackbarMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = CustomerDetailUiState(),
    )

    fun currentTodayUtcMidnightMillis(): Long {
        return LedgerDateUtil.todayUtcMidnightMillis(
            nowMillis = nowProvider(),
            timeZone = timeZoneProvider(),
        )
    }

    // --- Borç / Tahsilat / Düzeltme Formu ---

    fun openAddDebtDialog() {
        val today = currentTodayUtcMidnightMillis()
        dialogs.update {
            it.copy(
                entryDialog = EntryFormDialogState(
                    mode = EntryFormMode.AddDebt,
                    entryType = LedgerEntryType.DEBT,
                    entryDateUtcMillis = today,
                ),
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
            )
        }
    }

    fun openCorrectEntryDialog(entry: LedgerEntry) {
        if (entry.entryType == LedgerEntryType.REVERSAL) return
        val initialType = entry.entryType
        val positiveKurus = abs(entry.signedAmountKurus)
        val normalizedEntryDate = LedgerDateUtil.normalizePickerUtcMillis(entry.entryDateMillis)
        val normalizedDueDate = entry.dueDateMillis?.let { LedgerDateUtil.normalizePickerUtcMillis(it) }

        dialogs.update {
            it.copy(
                entryDialog = EntryFormDialogState(
                    mode = EntryFormMode.Correct(originalEntryId = entry.id),
                    entryType = initialType,
                    amountInput = TurkishMoneyParser.formatKurusForInput(positiveKurus),
                    entryDateUtcMillis = normalizedEntryDate,
                    dueDateUtcMillis = if (initialType == LedgerEntryType.DEBT) normalizedDueDate else null,
                    note = entry.note.orEmpty(),
                    reversalReason = "",
                ),
            )
        }
    }

    fun dismissEntryDialog() {
        val current = dialogs.value.entryDialog ?: return
        if (current.isSubmitting) return
        dialogs.update { it.copy(entryDialog = null) }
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
                ),
            )
        }
    }

    fun onAmountInputChange(input: String) {
        dialogs.update { state ->
            val dialog = state.entryDialog ?: return@update state
            state.copy(
                entryDialog = dialog.copy(
                    amountInput = input,
                    amountErrorRes = null,
                ),
            )
        }
    }

    fun onNoteInputChange(note: String) {
        dialogs.update { state ->
            val dialog = state.entryDialog ?: return@update state
            state.copy(entryDialog = dialog.copy(note = note))
        }
    }

    fun onCorrectionReasonChange(reason: String) {
        dialogs.update { state ->
            val dialog = state.entryDialog ?: return@update state
            state.copy(entryDialog = dialog.copy(reversalReason = reason))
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
            val effectiveDue = if (dialog.entryType == LedgerEntryType.DEBT) dialog.dueDateUtcMillis else null
            val dateError = validateDateErrorRes(normalized, effectiveDue, today)
            state.copy(
                entryDialog = dialog.copy(
                    entryDateUtcMillis = normalized,
                    dateErrorRes = dateError,
                    showEntryDatePicker = false,
                ),
            )
        }
    }

    fun openDueDatePicker() {
        dialogs.update { state ->
            val dialog = state.entryDialog ?: return@update state
            if (dialog.entryType != LedgerEntryType.DEBT) return@update state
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
                    state.copy(entryDialog = current.copy(amountErrorRes = mapMoneyErrorRes(result.error)))
                }
                return
            }
        }

        val nowMillis = nowProvider()
        val todayUtcMidnight = LedgerDateUtil.todayUtcMidnightMillis(nowMillis, timeZoneProvider())
        val effectiveDueDate = if (dialog.entryType == LedgerEntryType.DEBT) dialog.dueDateUtcMillis else null
        val dateErrorRes = validateDateErrorRes(dialog.entryDateUtcMillis, effectiveDueDate, todayUtcMidnight)
        if (dateErrorRes != null) {
            dialogs.update { state ->
                val current = state.entryDialog ?: return@update state
                state.copy(entryDialog = current.copy(dateErrorRes = dateErrorRes))
            }
            return
        }

        val normalizedEntryDate = LedgerDateUtil.normalizePickerUtcMillis(dialog.entryDateUtcMillis)
        val normalizedDueDate = effectiveDueDate?.let { LedgerDateUtil.normalizePickerUtcMillis(it) }

        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            when (val mode = dialog.mode) {
                EntryFormMode.AddDebt -> {
                    val attempt = mutationSubmitter.runIfIdle {
                        setEntryDialogSubmitting(true)
                        repository.addDebt(
                            customerId = customerId,
                            amountKurus = parsedAmount,
                            entryDateMillis = normalizedEntryDate,
                            dueDateMillis = normalizedDueDate,
                            note = dialog.note,
                            nowMillis = nowMillis,
                        )
                    }
                    if (attempt is SubmitAttempt.Executed) {
                        handleEntryMutationResult(attempt.value, R.string.msg_debt_added)
                    }
                }
                EntryFormMode.AddPayment -> {
                    val attempt = mutationSubmitter.runIfIdle {
                        setEntryDialogSubmitting(true)
                        repository.addPayment(
                            customerId = customerId,
                            amountKurus = parsedAmount,
                            entryDateMillis = normalizedEntryDate,
                            note = dialog.note,
                            nowMillis = nowMillis,
                        )
                    }
                    if (attempt is SubmitAttempt.Executed) {
                        handleEntryMutationResult(attempt.value, R.string.msg_payment_added)
                    }
                }
                is EntryFormMode.Correct -> {
                    val attempt = mutationSubmitter.runIfIdle {
                        setEntryDialogSubmitting(true)
                        repository.correctEntry(
                            originalEntryId = mode.originalEntryId,
                            newEntryType = dialog.entryType,
                            newAmountKurus = parsedAmount,
                            newEntryDateMillis = normalizedEntryDate,
                            newDueDateMillis = normalizedDueDate,
                            newNote = dialog.note,
                            reversalNote = dialog.reversalReason,
                            nowMillis = nowMillis,
                        )
                    }
                    if (attempt is SubmitAttempt.Executed) {
                        handleCorrectionResult(attempt.value)
                    }
                }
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
                    dateErrorRes = null,
                ),
            )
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
                    state.copy(entryDialog = updated)
                }
            }
            EntryMutationResult.CustomerArchived -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.error_customer_archived),
                    )
                }
            }
            EntryMutationResult.CustomerNotFound -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.error_customer_not_found),
                    )
                }
            }
            EntryMutationResult.EntryNotFound -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.error_entry_not_found),
                    )
                }
            }
            EntryMutationResult.CannotReverseReversal -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
                        snackbarMessage = DetailSnackbarMessage(R.string.error_cannot_reverse_reversal),
                    )
                }
            }
            EntryMutationResult.AlreadyReversed -> {
                dialogs.update {
                    it.copy(
                        entryDialog = null,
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
            state.copy(reversalDialog = current.copy(reason = reason))
        }
    }

    fun confirmReversal() {
        val dialog = dialogs.value.reversalDialog ?: return
        val nowMillis = nowProvider()

        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = mutationSubmitter.runIfIdle {
                dialogs.update { state ->
                    val current = state.reversalDialog ?: return@update state
                    state.copy(reversalDialog = current.copy(isSubmitting = true))
                }
                repository.reverseEntry(
                    entryId = dialog.targetEntry.id,
                    reasonNote = dialog.reason,
                    nowMillis = nowMillis,
                )
            }

            if (attempt is SubmitAttempt.Executed) {
                val messageRes = when (attempt.value) {
                    is EntryMutationResult.Success -> R.string.msg_entry_reversed
                    EntryMutationResult.CannotReverseReversal -> R.string.error_cannot_reverse_reversal
                    EntryMutationResult.AlreadyReversed -> R.string.error_already_reversed
                    EntryMutationResult.CustomerArchived -> R.string.error_customer_archived
                    EntryMutationResult.EntryNotFound -> R.string.error_entry_not_found
                    EntryMutationResult.CustomerNotFound -> R.string.error_customer_not_found
                    is EntryMutationResult.ValidationError -> R.string.error_generic_operation
                }
                dialogs.update {
                    it.copy(
                        reversalDialog = null,
                        snackbarMessage = DetailSnackbarMessage(messageRes),
                    )
                }
            }
        }
    }

    // --- Müşteri Düzenleme ---

    fun openEditCustomerDialog() {
        val customer = uiState.value.customer ?: return
        dialogs.update {
            it.copy(
                editCustomerDialog = CustomerFormDialogState(
                    name = customer.name,
                    phone = customer.phone.orEmpty(),
                ),
            )
        }
    }

    fun dismissEditCustomerDialog() {
        val current = dialogs.value.editCustomerDialog ?: return
        if (current.isSubmitting) return
        dialogs.update { it.copy(editCustomerDialog = null) }
    }

    fun onEditCustomerNameChange(name: String) {
        dialogs.update { state ->
            val current = state.editCustomerDialog ?: return@update state
            state.copy(editCustomerDialog = current.copy(name = name, nameErrorRes = null))
        }
    }

    fun onEditCustomerPhoneChange(phone: String) {
        dialogs.update { state ->
            val current = state.editCustomerDialog ?: return@update state
            state.copy(editCustomerDialog = current.copy(phone = phone))
        }
    }

    fun saveCustomerEdit() {
        val dialog = dialogs.value.editCustomerDialog ?: return
        val cleanName = BalanceCalculator.normalizeCustomerName(dialog.name)
        if (cleanName == null) {
            dialogs.update { state ->
                val current = state.editCustomerDialog ?: return@update state
                state.copy(editCustomerDialog = current.copy(nameErrorRes = R.string.error_customer_name_blank))
            }
            return
        }

        val nowMillis = nowProvider()
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = mutationSubmitter.runIfIdle {
                dialogs.update { state ->
                    val current = state.editCustomerDialog ?: return@update state
                    state.copy(editCustomerDialog = current.copy(isSubmitting = true, nameErrorRes = null))
                }
                repository.updateCustomer(
                    customerId = customerId,
                    name = cleanName,
                    phone = dialog.phone,
                    nowMillis = nowMillis,
                )
            }

            if (attempt is SubmitAttempt.Executed) {
                when (attempt.value) {
                    is CustomerMutationResult.Success -> {
                        dialogs.update {
                            it.copy(
                                editCustomerDialog = null,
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
                                snackbarMessage = DetailSnackbarMessage(R.string.error_customer_not_found),
                            )
                        }
                    }
                }
            }
        }
    }

    // --- Onaylı Arşivleme / Arşivden Çıkarma ---

    fun requestArchiveToggle() {
        val state = uiState.value
        val customer = state.customer ?: return

        // Bakiyesi sıfır olmayan müşteri için daha onay penceresi açmadan net uyarı göster
        if (!customer.isArchived && !BalanceCalculator.canArchiveCustomer(state.balanceKurus)) {
            dialogs.update {
                it.copy(
                    snackbarMessage = DetailSnackbarMessage(
                        messageRes = R.string.error_archive_nonzero_balance,
                        formattedArg = BalanceCalculator.formatKurusAsTurkishLira(state.balanceKurus),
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
                    repository.unarchiveCustomer(customerId, nowMillis)
                }
                if (attempt is SubmitAttempt.Executed) {
                    val msg = when (attempt.value) {
                        UnarchiveCustomerResult.Unarchived,
                        UnarchiveCustomerResult.AlreadyActive,
                        -> DetailSnackbarMessage(R.string.msg_customer_unarchived)
                        UnarchiveCustomerResult.CustomerNotFound ->
                            DetailSnackbarMessage(R.string.error_customer_not_found)
                    }
                    dialogs.update { it.copy(archiveDialog = null, snackbarMessage = msg) }
                }
            } else {
                val attempt = mutationSubmitter.runIfIdle {
                    setArchiveSubmitting(true)
                    repository.archiveCustomer(customerId, nowMillis)
                }
                if (attempt is SubmitAttempt.Executed) {
                    val msg = when (val res = attempt.value) {
                        ArchiveCustomerResult.Archived,
                        ArchiveCustomerResult.AlreadyArchived,
                        -> DetailSnackbarMessage(R.string.msg_customer_archived)
                        is ArchiveCustomerResult.NonZeroBalance -> DetailSnackbarMessage(
                            messageRes = R.string.error_archive_nonzero_balance,
                            formattedArg = BalanceCalculator.formatKurusAsTurkishLira(res.balanceKurus),
                        )
                        ArchiveCustomerResult.CustomerNotFound ->
                            DetailSnackbarMessage(R.string.error_customer_not_found)
                    }
                    dialogs.update { it.copy(archiveDialog = null, snackbarMessage = msg) }
                }
            }
        }
    }

    private fun setArchiveSubmitting(isSubmitting: Boolean) {
        dialogs.update { state ->
            val current = state.archiveDialog ?: return@update state
            state.copy(archiveDialog = current.copy(isSubmitting = isSubmitting))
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
