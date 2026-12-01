package com.yunusemredogan.veresiye.ui.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.logic.RefundEntryRules
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.ui.theme.VeresiyeTheme
import kotlin.math.abs

@Composable
fun OverpaymentDecisionDialog(
    state: OverpaymentDialogState,
    onKeepCredit: () -> Unit,
    onReturnChange: () -> Unit,
    onCancelToEdit: () -> Unit,
) {
    val semanticColors = VeresiyeTheme.semanticColors
    val enteredText = BalanceCalculator.formatKurusAsTurkishLira(state.enteredAmountKurus)
    val debtText = BalanceCalculator.formatKurusAsTurkishLira(state.currentDebtKurus)
    val excessText = BalanceCalculator.formatKurusAsTurkishLira(state.excessAmountKurus)

    AlertDialog(
        onDismissRequest = {
            if (!state.isSubmitting) onCancelToEdit()
        },
        modifier = Modifier.testTag("overpayment_decision_dialog"),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        title = {
            Text(
                text = stringResource(R.string.dialog_overpayment_title),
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
                    InlineDialogErrorBanner(
                        message = stringResource(state.submitErrorRes),
                        tag = "overpayment_submit_error",
                    )
                }

                Text(
                    text = if (state.canReturnChange) {
                        stringResource(
                            R.string.dialog_overpayment_with_debt_msg,
                            enteredText,
                            debtText,
                            excessText,
                        )
                    } else {
                        stringResource(
                            R.string.dialog_overpayment_no_debt_msg,
                            enteredText,
                        )
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Button(
                    onClick = onKeepCredit,
                    enabled = !state.isSubmitting,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = semanticColors.collection,
                        contentColor = MaterialTheme.colorScheme.onTertiary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("overpayment_keep_credit_button"),
                ) {
                    Text(
                        text = stringResource(R.string.overpayment_option_keep_credit),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                if (state.canReturnChange) {
                    Button(
                        onClick = onReturnChange,
                        enabled = !state.isSubmitting,
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("overpayment_return_change_button"),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.overpayment_option_return_change,
                                debtText,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }

                OutlinedButton(
                    onClick = onCancelToEdit,
                    enabled = !state.isSubmitting,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("overpayment_cancel_edit_button"),
                ) {
                    Text(
                        text = stringResource(R.string.overpayment_option_cancel_edit),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        },
        confirmButton = {},
    )
}

@Composable
fun ReversalConfirmationDialog(
    state: ReversalDialogState,
    onReasonChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val semanticColors = VeresiyeTheme.semanticColors
    val amountText = BalanceCalculator.formatKurusAsTurkishLira(abs(state.targetEntry.signedAmountKurus))
    val typeText = when {
        RefundEntryRules.isRefundEntry(state.targetEntry) -> stringResource(R.string.entry_type_refund)
        state.targetEntry.entryType == LedgerEntryType.DEBT -> stringResource(R.string.entry_type_debt)
        state.targetEntry.entryType == LedgerEntryType.PAYMENT -> stringResource(R.string.entry_type_payment)
        else -> stringResource(R.string.entry_type_reversal)
    }

    AlertDialog(
        onDismissRequest = {
            if (!state.isSubmitting) onDismiss()
        },
        modifier = Modifier.testTag("reversal_confirm_dialog"),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        title = {
            Text(
                text = stringResource(R.string.dialog_reverse_title),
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
                    InlineDialogErrorBanner(
                        message = stringResource(state.submitErrorRes),
                        tag = "reversal_submit_error",
                    )
                }

                Text(
                    text = stringResource(R.string.dialog_reverse_message, amountText, typeText),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = state.reason,
                    onValueChange = onReasonChange,
                    enabled = !state.isSubmitting,
                    maxLines = 2,
                    label = {
                        Text(
                            text = stringResource(R.string.field_reverse_reason_label),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.field_reverse_reason_placeholder),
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
                        .testTag("reversal_reason_input"),
                )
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
                        .testTag("reversal_cancel_button"),
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                Button(
                    onClick = onConfirm,
                    enabled = !state.isSubmitting,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = semanticColors.debt,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("reversal_confirm_button"),
                ) {
                    if (state.isSubmitting) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onError,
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
                            text = stringResource(R.string.entry_action_reverse),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        },
    )
}

@Composable
fun ArchiveConfirmationDialog(
    state: ArchiveDialogState,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val titleRes = if (state.isUnarchive) {
        R.string.dialog_unarchive_title
    } else {
        R.string.dialog_archive_title
    }
    val messageRes = if (state.isUnarchive) {
        R.string.dialog_unarchive_message
    } else {
        R.string.dialog_archive_message
    }
    val confirmTextRes = if (state.isUnarchive) {
        R.string.action_unarchive_customer
    } else {
        R.string.action_archive_customer
    }

    AlertDialog(
        onDismissRequest = {
            if (!state.isSubmitting) onDismiss()
        },
        modifier = Modifier.testTag("archive_confirm_dialog"),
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
                    InlineDialogErrorBanner(
                        message = stringResource(state.submitErrorRes),
                        tag = "archive_submit_error",
                    )
                }

                Text(
                    text = stringResource(messageRes, state.customerName),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                        .testTag("archive_cancel_button"),
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                Button(
                    onClick = onConfirm,
                    enabled = !state.isSubmitting,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("archive_confirm_button"),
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
                            text = stringResource(confirmTextRes),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun InlineDialogErrorBanner(
    message: String,
    tag: String,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(12.dp),
        )
    }
}
