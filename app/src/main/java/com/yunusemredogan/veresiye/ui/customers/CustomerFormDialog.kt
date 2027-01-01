package com.yunusemredogan.veresiye.ui.customers

import androidx.annotation.StringRes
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.logic.CustomerGroupValidator
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import com.yunusemredogan.veresiye.domain.model.TaxNumberValidator
import com.yunusemredogan.veresiye.ui.theme.VeresiyeTheme

data class DuplicateCustomerWarningState(
    val candidateName: String,
    val hasActiveMatch: Boolean,
    val hasArchivedMatch: Boolean,
    val isEditMode: Boolean = false,
)

/**
 * Yeni müşteri ekleme ve mevcut müşteri bilgilerini düzenleme için ortak erişilebilir pencere.
 * Ad Soyad (zorunlu), Telefon (isteğe bağlı), Hesap Türü (Şahıs / Firma) ve Firma seçilince
 * isteğe bağlı firma unvanı, vergi dairesi ve vergi/TC no alanlarını içerir.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomerFormDialog(
    @StringRes titleRes: Int,
    state: CustomerFormDialogState,
    onNameChange: (String) -> Unit,
    onPhoneChange: (String) -> Unit,
    onAccountTypeChange: (AccountType) -> Unit = {},
    onCompanyTitleChange: (String) -> Unit = {},
    onTaxOfficeChange: (String) -> Unit = {},
    onTaxNumberChange: (String) -> Unit = {},
    groups: List<CustomerGroup> = emptyList(),
    onGroupSelected: (Long?) -> Unit = {},
    onToggleInlineNewGroup: () -> Unit = {},
    onInlineNewGroupNameChange: (String) -> Unit = {},
    onCreateInlineNewGroup: () -> Unit = {},
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    val semanticColors = VeresiyeTheme.semanticColors
    val showTaxNumberSoftWarning = state.accountType == AccountType.COMPANY &&
        TaxNumberValidator.shouldShowLengthWarning(state.taxNumber)

    AlertDialog(
        onDismissRequest = {
            if (!state.isSubmitting) onDismiss()
        },
        modifier = Modifier.testTag("customer_form_dialog"),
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
                            .testTag("customer_form_submit_error"),
                    ) {
                        Text(
                            text = stringResource(state.submitErrorRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.field_account_type_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FilterChip(
                            selected = state.accountType == AccountType.INDIVIDUAL,
                            onClick = { if (!state.isSubmitting) onAccountTypeChange(AccountType.INDIVIDUAL) },
                            enabled = !state.isSubmitting,
                            label = {
                                Text(
                                    text = stringResource(R.string.account_type_individual),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("account_type_individual_chip"),
                        )
                        FilterChip(
                            selected = state.accountType == AccountType.COMPANY,
                            onClick = { if (!state.isSubmitting) onAccountTypeChange(AccountType.COMPANY) },
                            enabled = !state.isSubmitting,
                            label = {
                                Text(
                                    text = stringResource(R.string.account_type_company),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("account_type_company_chip"),
                        )
                    }
                }

                OutlinedTextField(
                    value = state.name,
                    onValueChange = onNameChange,
                    enabled = !state.isSubmitting,
                    singleLine = true,
                    isError = state.nameErrorRes != null,
                    label = {
                        Text(
                            text = stringResource(R.string.field_customer_name_label),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.field_customer_name_placeholder),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    },
                    supportingText = state.nameErrorRes?.let { errorRes ->
                        {
                            Text(
                                text = stringResource(errorRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("customer_name_error_text"),
                            )
                        }
                    },
                    textStyle = MaterialTheme.typography.bodyLarge,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_name_input"),
                )

                OutlinedTextField(
                    value = state.phone,
                    onValueChange = onPhoneChange,
                    enabled = !state.isSubmitting,
                    singleLine = true,
                    label = {
                        Text(
                            text = stringResource(R.string.field_customer_phone_label),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.field_customer_phone_placeholder),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyLarge,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Phone,
                        imeAction = if (state.accountType == AccountType.COMPANY) {
                            ImeAction.Next
                        } else {
                            ImeAction.Done
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_phone_input"),
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.field_customer_group_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = state.selectedGroupId == null,
                            onClick = { if (!state.isSubmitting) onGroupSelected(null) },
                            enabled = !state.isSubmitting,
                            label = { Text(stringResource(R.string.group_option_none)) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("customer_group_none_chip"),
                        )
                        groups.forEach { group ->
                            FilterChip(
                                selected = state.selectedGroupId == group.id,
                                onClick = { if (!state.isSubmitting) onGroupSelected(group.id) },
                                enabled = !state.isSubmitting,
                                label = { Text(group.name) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("customer_group_chip_${group.id}"),
                            )
                        }
                        AssistChip(
                            onClick = { if (!state.isSubmitting) onToggleInlineNewGroup() },
                            enabled = !state.isSubmitting,
                            label = { Text(stringResource(R.string.action_add_group_inline)) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("customer_group_add_inline_button"),
                        )
                    }

                    if (state.showInlineNewGroup) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = state.inlineNewGroupName,
                                onValueChange = { raw ->
                                    onInlineNewGroupNameChange(raw.take(CustomerGroupValidator.MAX_NAME_LENGTH + 5))
                                },
                                enabled = !state.isSubmitting,
                                singleLine = true,
                                isError = state.inlineNewGroupErrorRes != null,
                                label = { Text(stringResource(R.string.field_group_name_label)) },
                                placeholder = { Text(stringResource(R.string.field_group_name_placeholder)) },
                                supportingText = state.inlineNewGroupErrorRes?.let { errRes ->
                                    {
                                        Text(
                                            text = stringResource(errRes),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.testTag("customer_group_inline_error_text"),
                                        )
                                    }
                                },
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Words,
                                    imeAction = ImeAction.Done,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("customer_group_inline_input"),
                            )
                            Button(
                                onClick = onCreateInlineNewGroup,
                                enabled = !state.isSubmitting,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .heightIn(min = 52.dp)
                                    .testTag("customer_group_inline_save_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = stringResource(R.string.action_add_group),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

                if (state.accountType == AccountType.COMPANY) {
                    OutlinedTextField(
                        value = state.companyTitle,
                        onValueChange = onCompanyTitleChange,
                        enabled = !state.isSubmitting,
                        singleLine = true,
                        label = {
                            Text(
                                text = stringResource(R.string.field_company_title_label),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.field_company_title_placeholder),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        },
                        textStyle = MaterialTheme.typography.bodyLarge,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_company_title_input"),
                    )

                    OutlinedTextField(
                        value = state.taxOffice,
                        onValueChange = onTaxOfficeChange,
                        enabled = !state.isSubmitting,
                        singleLine = true,
                        label = {
                            Text(
                                text = stringResource(R.string.field_tax_office_label),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.field_tax_office_placeholder),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        },
                        textStyle = MaterialTheme.typography.bodyLarge,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_tax_office_input"),
                    )

                    OutlinedTextField(
                        value = state.taxNumber,
                        onValueChange = { raw ->
                            onTaxNumberChange(TaxNumberValidator.sanitizeDigits(raw))
                        },
                        enabled = !state.isSubmitting,
                        singleLine = true,
                        label = {
                            Text(
                                text = stringResource(R.string.field_tax_number_label),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.field_tax_number_placeholder),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        },
                        supportingText = if (showTaxNumberSoftWarning) {
                            {
                                Text(
                                    text = stringResource(R.string.warning_tax_number_length),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semanticColors.warning,
                                    modifier = Modifier.testTag("customer_tax_number_warning_text"),
                                )
                            }
                        } else {
                            null
                        },
                        textStyle = MaterialTheme.typography.bodyLarge,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_tax_number_input"),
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
                        .testTag("customer_form_cancel_button"),
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                Button(
                    onClick = onSave,
                    enabled = !state.isSubmitting,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("customer_form_save_button"),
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
}

@Composable
fun DuplicateCustomerWarningDialog(
    state: DuplicateCustomerWarningState,
    onDismiss: () -> Unit,
    onConfirmProceed: () -> Unit,
) {
    val messageRes = when {
        state.hasActiveMatch && state.hasArchivedMatch -> R.string.dialog_duplicate_customer_both_msg
        state.hasArchivedMatch -> R.string.dialog_duplicate_customer_archived_msg
        else -> R.string.dialog_duplicate_customer_active_msg
    }
    val confirmButtonRes = if (state.isEditMode) {
        R.string.action_save_anyway
    } else {
        R.string.action_add_anyway
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("duplicate_customer_warning_dialog"),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        title = {
            Text(
                text = stringResource(R.string.dialog_duplicate_customer_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = stringResource(messageRes, state.candidateName),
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
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("duplicate_customer_cancel_button"),
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                Button(
                    onClick = onConfirmProceed,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("duplicate_customer_confirm_button"),
                ) {
                    Text(
                        text = stringResource(confirmButtonRes),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        },
    )
}
