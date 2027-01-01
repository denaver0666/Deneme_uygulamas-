package com.yunusemredogan.veresiye.ui.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
import com.yunusemredogan.veresiye.domain.logic.TurkishAmountInputFormatter
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.PaymentMethod
import com.yunusemredogan.veresiye.ui.theme.VeresiyeTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EntryFormDialog(
    state: EntryFormDialogState,
    todayUtcMidnightMillis: Long,
    onEntryTypeChange: (LedgerEntryType) -> Unit,
    onPaymentMethodChange: (PaymentMethod) -> Unit = {},
    onAmountChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onCorrectionReasonChange: (String) -> Unit,
    onOpenEntryDatePicker: () -> Unit,
    onDismissEntryDatePicker: () -> Unit,
    onEntryDateSelected: (Long) -> Unit,
    onOpenDueDatePicker: () -> Unit,
    onDismissDueDatePicker: () -> Unit,
    onDueDateSelected: (Long) -> Unit,
    onClearDueDate: () -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    val semanticColors = VeresiyeTheme.semanticColors
    val isRefundMode = state.mode is EntryFormMode.AddRefund
    val showDueDateField = !isRefundMode && state.entryType == LedgerEntryType.DEBT
    val showPaymentMethodField = !isRefundMode && state.entryType == LedgerEntryType.PAYMENT

    val titleRes = when (state.mode) {
        EntryFormMode.AddDebt -> R.string.dialog_add_debt_title
        EntryFormMode.AddPayment -> R.string.dialog_add_payment_title
        is EntryFormMode.AddRefund -> R.string.dialog_add_refund_title
        is EntryFormMode.Correct -> R.string.dialog_correct_entry_title
    }

    AlertDialog(
        onDismissRequest = {
            if (!state.isSubmitting) onDismiss()
        },
        modifier = Modifier.testTag("entry_form_dialog"),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        title = {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.submitErrorRes != null) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("entry_form_submit_error"),
                    ) {
                        Text(
                            text = stringResource(state.submitErrorRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                if (state.mode is EntryFormMode.AddRefund) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = semanticColors.warningContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.dialog_add_refund_info,
                                BalanceCalculator.formatKurusAsTurkishLira(state.mode.maxRefundableKurus),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = semanticColors.onWarningContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                if (state.mode is EntryFormMode.Correct) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = semanticColors.warningContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.dialog_correct_entry_info),
                            style = MaterialTheme.typography.bodySmall,
                            color = semanticColors.onWarningContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.field_entry_type_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FilterChip(
                                selected = state.entryType == LedgerEntryType.DEBT,
                                onClick = { if (!state.isSubmitting) onEntryTypeChange(LedgerEntryType.DEBT) },
                                enabled = !state.isSubmitting,
                                label = {
                                    Text(
                                        text = stringResource(R.string.entry_type_debt),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = semanticColors.debtContainer,
                                    selectedLabelColor = semanticColors.onDebtContainer,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("entry_type_debt_chip"),
                            )
                            FilterChip(
                                selected = state.entryType == LedgerEntryType.PAYMENT,
                                onClick = { if (!state.isSubmitting) onEntryTypeChange(LedgerEntryType.PAYMENT) },
                                enabled = !state.isSubmitting,
                                label = {
                                    Text(
                                        text = stringResource(R.string.entry_type_payment),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = semanticColors.collectionContainer,
                                    selectedLabelColor = semanticColors.onCollectionContainer,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("entry_type_payment_chip"),
                            )
                        }
                    }
                }

                var amountFieldValue by remember(state.mode) {
                    mutableStateOf(
                        TextFieldValue(
                            text = state.amountInput,
                            selection = TextRange(state.amountInput.length),
                        ),
                    )
                }
                LaunchedEffect(state.amountInput) {
                    if (amountFieldValue.text != state.amountInput) {
                        amountFieldValue = TextFieldValue(
                            text = state.amountInput,
                            selection = TextRange(state.amountInput.length),
                        )
                    }
                }

                OutlinedTextField(
                    value = amountFieldValue,
                    onValueChange = { incoming ->
                        if (incoming.text == amountFieldValue.text) {
                            amountFieldValue = incoming
                        } else {
                            val formatted = TurkishAmountInputFormatter.formatWithCursor(
                                previousText = amountFieldValue.text,
                                previousCursor = amountFieldValue.selection.end,
                                newText = incoming.text,
                                newCursor = incoming.selection.end,
                            )
                            amountFieldValue = TextFieldValue(
                                text = formatted.text,
                                selection = TextRange(formatted.cursorOffset),
                            )
                            if (formatted.text != state.amountInput) {
                                onAmountChange(formatted.text)
                            }
                        }
                    },
                    enabled = !state.isSubmitting,
                    singleLine = true,
                    isError = state.amountErrorRes != null,
                    label = {
                        Text(
                            text = stringResource(R.string.field_amount_label),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.field_amount_placeholder),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    },
                    supportingText = {
                        if (state.amountErrorRes != null) {
                            val errorText = if (state.amountErrorArg != null) {
                                stringResource(state.amountErrorRes, state.amountErrorArg)
                            } else {
                                stringResource(state.amountErrorRes)
                            }
                            Text(
                                text = errorText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("entry_amount_error_text"),
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.field_amount_helper),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    textStyle = MaterialTheme.typography.titleMedium,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("entry_amount_input"),
                )

                // Ödeme Türü (yalnızca Tahsilat ekleme/düzeltmede; tek dokunuşla seçim)
                if (showPaymentMethodField) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.field_payment_method_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PaymentMethod.entries.forEach { method ->
                                val labelRes = when (method) {
                                    PaymentMethod.CASH -> R.string.payment_method_cash
                                    PaymentMethod.CARD -> R.string.payment_method_card
                                    PaymentMethod.BANK_TRANSFER -> R.string.payment_method_bank_transfer
                                    PaymentMethod.OTHER -> R.string.payment_method_other
                                }
                                FilterChip(
                                    selected = state.paymentMethod == method,
                                    onClick = { if (!state.isSubmitting) onPaymentMethodChange(method) },
                                    enabled = !state.isSubmitting,
                                    label = {
                                        Text(
                                            text = stringResource(labelRes),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = semanticColors.collectionContainer,
                                        selectedLabelColor = semanticColors.onCollectionContainer,
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("payment_method_chip_${method.name.lowercase()}"),
                                )
                            }
                        }
                    }
                }

                // İşlem Tarihi Seçici
                DateFieldCard(
                    label = stringResource(R.string.field_entry_date_label),
                    valueText = LedgerDateUtil.formatUtcDateTurkish(state.entryDateUtcMillis),
                    enabled = !state.isSubmitting,
                    onSelectClick = onOpenEntryDatePicker,
                    onClearClick = null,
                    selectButtonTag = "entry_date_select_button",
                    clearButtonTag = null,
                )

                // Vade Tarihi (yalnızca normal Borç kayıtlarında; Para İadesi ve Tahsilatta gösterilmez)
                if (showDueDateField) {
                    DateFieldCard(
                        label = stringResource(R.string.field_due_date_label),
                        valueText = state.dueDateUtcMillis?.let {
                            LedgerDateUtil.formatUtcDateTurkish(it)
                        } ?: stringResource(R.string.field_due_date_not_set),
                        enabled = !state.isSubmitting,
                        onSelectClick = onOpenDueDatePicker,
                        onClearClick = if (state.dueDateUtcMillis != null) onClearDueDate else null,
                        selectButtonTag = "due_date_select_button",
                        clearButtonTag = "due_date_clear_button",
                    )
                }

                if (state.dateErrorRes != null) {
                    Text(
                        text = stringResource(state.dateErrorRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("entry_date_error_text"),
                    )
                }

                OutlinedTextField(
                    value = state.note,
                    onValueChange = onNoteChange,
                    enabled = !state.isSubmitting,
                    maxLines = 3,
                    label = {
                        Text(
                            text = stringResource(R.string.field_note_label),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    },
                    placeholder = {
                        Text(
                            text = stringResource(
                                if (isRefundMode) {
                                    R.string.field_refund_note_placeholder
                                } else {
                                    R.string.field_note_placeholder
                                },
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyLarge,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = if (state.mode is EntryFormMode.Correct) ImeAction.Next else ImeAction.Done,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("entry_note_input"),
                )

                if (state.mode is EntryFormMode.Correct) {
                    OutlinedTextField(
                        value = state.reversalReason,
                        onValueChange = onCorrectionReasonChange,
                        enabled = !state.isSubmitting,
                        maxLines = 2,
                        label = {
                            Text(
                                text = stringResource(R.string.field_correction_reason_label),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.field_correction_reason_placeholder),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        },
                        textStyle = MaterialTheme.typography.bodyLarge,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("entry_correction_reason_input"),
                    )
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !state.isSubmitting,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("entry_form_cancel_button"),
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                val saveColor = when {
                    isRefundMode -> semanticColors.warning
                    state.entryType == LedgerEntryType.DEBT -> semanticColors.debt
                    else -> semanticColors.collection
                }

                Button(
                    onClick = onSave,
                    enabled = !state.isSubmitting,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = saveColor,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("entry_form_save_button"),
                ) {
                    if (state.isSubmitting) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_saving),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.action_save),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        },
    )

    // İşlem Tarihi Takvimi (Gelecek günler takvimde seçilemez)
    if (state.showEntryDatePicker) {
        val normalizedToday = remember(todayUtcMidnightMillis) {
            LedgerDateUtil.normalizePickerUtcMillis(todayUtcMidnightMillis)
        }
        val entryDatePickerState = rememberDatePickerState(
            initialSelectedDateMillis = state.entryDateUtcMillis.coerceAtMost(normalizedToday),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    return LedgerDateUtil.normalizePickerUtcMillis(utcTimeMillis) <= normalizedToday
                }
            },
        )
        DatePickerDialog(
            onDismissRequest = onDismissEntryDatePicker,
            confirmButton = {
                TextButton(
                    onClick = {
                        val selected = entryDatePickerState.selectedDateMillis
                        if (selected != null) {
                            onEntryDateSelected(selected)
                        } else {
                            onDismissEntryDatePicker()
                        }
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("entry_date_picker_confirm"),
                ) {
                    Text(
                        text = stringResource(R.string.action_confirm),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissEntryDatePicker,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            },
        ) {
            DatePicker(
                state = entryDatePickerState,
                title = {
                    Text(
                        text = stringResource(R.string.date_picker_entry_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 24.dp),
                    )
                },
            )
        }
    }

    // Vade Tarihi Takvimi (İşlem tarihinden önceki günler takvimde seçilemez)
    if (state.showDueDatePicker && showDueDateField) {
        val minDueDate = remember(state.entryDateUtcMillis) {
            LedgerDateUtil.normalizePickerUtcMillis(state.entryDateUtcMillis)
        }
        val initialDueSelection = (state.dueDateUtcMillis ?: minDueDate).coerceAtLeast(minDueDate)
        val dueDatePickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialDueSelection,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    return LedgerDateUtil.normalizePickerUtcMillis(utcTimeMillis) >= minDueDate
                }
            },
        )
        DatePickerDialog(
            onDismissRequest = onDismissDueDatePicker,
            confirmButton = {
                TextButton(
                    onClick = {
                        val selected = dueDatePickerState.selectedDateMillis
                        if (selected != null) {
                            onDueDateSelected(selected)
                        } else {
                            onDismissDueDatePicker()
                        }
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("due_date_picker_confirm"),
                ) {
                    Text(
                        text = stringResource(R.string.action_confirm),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissDueDatePicker,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            },
        ) {
            DatePicker(
                state = dueDatePickerState,
                title = {
                    Text(
                        text = stringResource(R.string.date_picker_due_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 24.dp),
                    )
                },
            )
        }
    }
}

@Composable
private fun DateFieldCard(
    label: String,
    valueText: String,
    enabled: Boolean,
    onSelectClick: () -> Unit,
    onClearClick: (() -> Unit)?,
    selectButtonTag: String,
    clearButtonTag: String?,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CalendarMonth,
                contentDescription = stringResource(R.string.cd_calendar_icon),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (onClearClick != null && clearButtonTag != null) {
                IconButton(
                    onClick = onClearClick,
                    enabled = enabled,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag(clearButtonTag),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_clear_due_date),
                    )
                }
            }
            OutlinedButton(
                onClick = onSelectClick,
                enabled = enabled,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(selectButtonTag),
            ) {
                Text(
                    text = stringResource(R.string.action_select_date),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}
