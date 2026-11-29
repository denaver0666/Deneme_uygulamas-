package com.yunusemredogan.veresiye.ui.backup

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.backup.BackupReminderPolicy
import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.ui.lock.LocalAppLocked
import com.yunusemredogan.veresiye.ui.theme.VeresiyeTheme

/**
 * Tüm yedekleme ve geri yükleme diyaloglarını tek noktadan yönetir.
 * LocalAppLocked == true iken HİÇBİR pencere ekrana çizilmez; kilit açılınca kaldığı yerden geri gelir.
 */
@Composable
fun BackupRestoreDialogs(
    uiState: BackupRestoreUiState,
    onBackupPasswordChange: (String) -> Unit,
    onBackupConfirmPasswordChange: (String) -> Unit,
    onCancelBackupPassword: () -> Unit,
    onSubmitBackup: () -> Unit,
    onRestorePasswordChange: (String) -> Unit,
    onCancelRestore: () -> Unit,
    onSubmitRestoreDecrypt: () -> Unit,
    onBackupCurrentFirst: () -> Unit,
    onProceedFromRestorePreview: () -> Unit,
    onBackToRestorePreview: () -> Unit,
    onConfirmFinalRestoreOverwrite: () -> Unit,
    onDismissCleanupWarning: () -> Unit,
    onDismissDestinationRejected: () -> Unit = {},
) {
    if (LocalAppLocked.current) return

    val busyPhase = uiState.busyPhase
    if (busyPhase != null) {
        BackupProgressDialog(phase = busyPhase)
        return
    }

    when (val step = uiState.step) {
        BackupDialogStep.Idle -> Unit
        is BackupDialogStep.BackupEnterPassword -> {
            BackupPasswordDialog(
                state = step,
                onPasswordChange = onBackupPasswordChange,
                onConfirmPasswordChange = onBackupConfirmPasswordChange,
                onDismiss = onCancelBackupPassword,
                onSubmit = onSubmitBackup,
            )
        }
        is BackupDialogStep.RestoreEnterPassword -> {
            RestorePasswordDialog(
                state = step,
                onPasswordChange = onRestorePasswordChange,
                onDismiss = onCancelRestore,
                onSubmit = onSubmitRestoreDecrypt,
            )
        }
        is BackupDialogStep.RestorePreview -> {
            RestoreSummaryDialog(
                state = step,
                onBackupCurrentFirst = onBackupCurrentFirst,
                onProceed = onProceedFromRestorePreview,
                onDismiss = onCancelRestore,
            )
        }
        is BackupDialogStep.RestoreFinalConfirm -> {
            RestoreFinalConfirmDialog(
                state = step,
                onBack = onBackToRestorePreview,
                onConfirmOverwrite = onConfirmFinalRestoreOverwrite,
            )
        }
    }

    if (uiState.showCleanupWarningDialog) {
        AlertDialog(
            onDismissRequest = onDismissCleanupWarning,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = VeresiyeTheme.semanticColors.warning,
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.dialog_backup_cleanup_warning_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.dialog_backup_cleanup_warning_body),
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            confirmButton = {
                Button(
                    onClick = onDismissCleanupWarning,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("backup_cleanup_warning_ok_button"),
                ) {
                    Text(text = stringResource(R.string.action_understood))
                }
            },
            modifier = Modifier.testTag("backup_cleanup_warning_dialog"),
        )
    }

    val rejectedMessageRes = uiState.destinationRejectedMessageRes
    if (rejectedMessageRes != null) {
        AlertDialog(
            onDismissRequest = onDismissDestinationRejected,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = VeresiyeTheme.semanticColors.warning,
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.dialog_backup_destination_rejected_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = stringResource(rejectedMessageRes),
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            confirmButton = {
                Button(
                    onClick = onDismissDestinationRejected,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("backup_destination_rejected_ok_button"),
                ) {
                    Text(text = stringResource(R.string.action_understood))
                }
            },
            modifier = Modifier.testTag("backup_destination_rejected_dialog"),
        )
    }
}

@Composable
private fun BackupProgressDialog(phase: BackupBusyPhase) {
    val messageRes = when (phase) {
        BackupBusyPhase.ENCRYPTING_AND_VERIFYING -> R.string.backup_progress_encrypting
        BackupBusyPhase.DECRYPTING_AND_VALIDATING -> R.string.backup_progress_decrypting
        BackupBusyPhase.RESTORING_DATABASE -> R.string.backup_progress_restoring
    }

    AlertDialog(
        onDismissRequest = { /* İşlem sürerken kapatılamaz */ },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
        title = {
            Text(
                text = stringResource(R.string.backup_progress_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(vertical = 8.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(32.dp),
                    strokeWidth = 3.dp,
                )
                Text(
                    text = stringResource(messageRes),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {},
        modifier = Modifier.testTag("backup_progress_dialog"),
    )
}

@Composable
private fun BackupPasswordDialog(
    state: BackupDialogStep.BackupEnterPassword,
    onPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
) {
    var passwordVisible by remember { mutableStateOf(false) }
    val semanticColors = VeresiyeTheme.semanticColors

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.dialog_backup_password_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = semanticColors.warningContainer,
                    border = BorderStroke(1.dp, semanticColors.warning.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_password_forget_warning"),
                ) {
                    Text(
                        text = stringResource(R.string.dialog_backup_password_warning),
                        style = MaterialTheme.typography.bodyMedium,
                        color = semanticColors.onWarningContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }

                OutlinedTextField(
                    value = state.password,
                    onValueChange = onPasswordChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.field_backup_password_label)) },
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                    trailingIcon = {
                        IconButton(
                            onClick = { passwordVisible = !passwordVisible },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = if (passwordVisible) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = stringResource(R.string.cd_password_visibility),
                            )
                        }
                    },
                    isError = state.errorRes != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_password_input"),
                )

                OutlinedTextField(
                    value = state.confirmPassword,
                    onValueChange = onConfirmPasswordChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.field_backup_password_confirm_label)) },
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                    isError = state.errorRes != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_password_confirm_input"),
                )

                val errorRes = state.errorRes
                if (errorRes != null) {
                    val errorText = if (state.errorArgInt != null) {
                        stringResource(errorRes, state.errorArgInt)
                    } else {
                        stringResource(errorRes)
                    }
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("backup_password_error_text"),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("backup_password_cancel_button"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("backup_password_submit_button"),
            ) {
                Text(stringResource(R.string.action_encrypt_and_save_backup))
            }
        },
        modifier = Modifier.testTag("backup_password_dialog"),
    )
}

@Composable
private fun RestorePasswordDialog(
    state: BackupDialogStep.RestoreEnterPassword,
    onPasswordChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
) {
    var passwordVisible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.dialog_restore_password_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.dialog_restore_password_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = state.password,
                    onValueChange = onPasswordChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.field_restore_password_label)) },
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                    trailingIcon = {
                        IconButton(
                            onClick = { passwordVisible = !passwordVisible },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = if (passwordVisible) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = stringResource(R.string.cd_password_visibility),
                            )
                        }
                    },
                    isError = state.errorRes != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("restore_password_input"),
                )

                val errorRes = state.errorRes
                if (errorRes != null) {
                    val errorText = if (state.errorArgInt != null) {
                        stringResource(errorRes, state.errorArgInt)
                    } else {
                        stringResource(errorRes)
                    }
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("restore_password_error_text"),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("restore_password_cancel_button"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("restore_password_submit_button"),
            ) {
                Text(stringResource(R.string.action_decrypt_and_inspect_backup))
            }
        },
        modifier = Modifier.testTag("restore_password_dialog"),
    )
}

@Composable
private fun RestoreSummaryDialog(
    state: BackupDialogStep.RestorePreview,
    onBackupCurrentFirst: () -> Unit,
    onProceed: () -> Unit,
    onDismiss: () -> Unit,
) {
    val summary = state.validatedBackup.summary
    val semanticColors = VeresiyeTheme.semanticColors
    val formattedDate = remember(summary.exportedAtMillis) {
        BackupReminderPolicy.formatLocalDateTimeTurkish(summary.exportedAtMillis)
    }
    val customerValue = if (summary.archivedCustomerCount > 0) {
        stringResource(
            R.string.restore_summary_customers_value,
            summary.totalCustomerCount,
            summary.archivedCustomerCount,
        )
    } else {
        stringResource(
            R.string.restore_summary_customers_value_no_archived,
            summary.totalCustomerCount,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.dialog_restore_summary_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SummaryRow(
                            label = stringResource(R.string.restore_summary_date_label),
                            value = formattedDate,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SummaryRow(
                            label = stringResource(R.string.restore_summary_customers_label),
                            value = customerValue,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SummaryRow(
                            label = stringResource(R.string.restore_summary_entries_label),
                            value = stringResource(R.string.restore_summary_entries_value, summary.entryCount),
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SummaryRow(
                            label = stringResource(R.string.restore_summary_receivable_label),
                            value = BalanceCalculator.formatKurusAsTurkishLira(summary.totalReceivableKurus),
                            emphasize = true,
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.restore_replace_mode_notice),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (state.existingCounts.hasAnyRecords) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = semanticColors.warningContainer,
                        border = BorderStroke(1.dp, semanticColors.warning.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("restore_existing_data_warning"),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.restore_existing_data_warning,
                                    state.existingCounts.customerCount,
                                    state.existingCounts.entryCount,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = semanticColors.onWarningContainer,
                            )
                            OutlinedButton(
                                onClick = onBackupCurrentFirst,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("restore_backup_current_first_button"),
                            ) {
                                Text(stringResource(R.string.action_backup_current_first))
                            }
                        }
                    }
                }

                val errorRes = state.errorRes
                if (errorRes != null) {
                    Text(
                        text = stringResource(errorRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("restore_summary_cancel_button"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = onProceed,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("restore_summary_proceed_button"),
            ) {
                Text(
                    text = stringResource(
                        if (state.existingCounts.hasAnyRecords) {
                            R.string.action_continue_to_replace
                        } else {
                            R.string.action_restore_empty_db_now
                        },
                    ),
                )
            }
        },
        modifier = Modifier.testTag("restore_summary_dialog"),
    )
}

@Composable
private fun RestoreFinalConfirmDialog(
    state: BackupDialogStep.RestoreFinalConfirm,
    onBack: () -> Unit,
    onConfirmOverwrite: () -> Unit,
) {
    val summary = state.validatedBackup.summary
    val formattedDate = remember(summary.exportedAtMillis) {
        BackupReminderPolicy.formatLocalDateTimeTurkish(summary.exportedAtMillis)
    }

    AlertDialog(
        onDismissRequest = onBack,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.dialog_restore_final_confirm_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(
                        R.string.dialog_restore_final_confirm_desc,
                        state.existingCounts.customerCount,
                        state.existingCounts.entryCount,
                        formattedDate,
                        summary.totalCustomerCount,
                        summary.entryCount,
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                )
                val errorRes = state.errorRes
                if (errorRes != null) {
                    Text(
                        text = stringResource(errorRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onBack,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("restore_final_cancel_button"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmOverwrite,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("restore_final_confirm_button"),
            ) {
                Text(stringResource(R.string.action_confirm_replace_all))
            }
        },
        modifier = Modifier.testTag("restore_final_confirm_dialog"),
    )
}

@Composable
private fun SummaryRow(
    label: String,
    value: String,
    emphasize: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = if (emphasize) {
                MaterialTheme.typography.titleMedium
            } else {
                MaterialTheme.typography.bodyLarge
            },
            fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
