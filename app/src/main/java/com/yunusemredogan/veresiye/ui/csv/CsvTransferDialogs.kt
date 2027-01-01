package com.yunusemredogan.veresiye.ui.csv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.csv.CsvDelimiter
import com.yunusemredogan.veresiye.domain.csv.CsvEncoding
import com.yunusemredogan.veresiye.domain.csv.CsvErrorReason
import com.yunusemredogan.veresiye.domain.csv.CsvExportType
import com.yunusemredogan.veresiye.domain.csv.CsvInvalidRow
import com.yunusemredogan.veresiye.domain.csv.CsvParsedTable
import com.yunusemredogan.veresiye.domain.csv.CsvSkippedReason
import com.yunusemredogan.veresiye.domain.csv.CsvSkippedRow
import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.ui.lock.LocalAppLocked
import com.yunusemredogan.veresiye.ui.theme.VeresiyeTheme

private const val MAX_PREVIEW_LIST_ITEMS = 25

/**
 * 6. Aşama tüm CSV dışa ve içe aktarma pencerelerini yönetir.
 * LocalAppLocked == true iken HİÇBİR pencere ekrana çizilmez; kilit açılınca kaldığı yerden geri gelir.
 */
@Composable
fun CsvTransferDialogs(
    uiState: CsvTransferUiState,
    onConfirmExportWarning: (CsvExportType) -> Unit,
    onBackupBeforeImport: () -> Unit,
    onChooseImportFile: () -> Unit,
    onNameColumnChange: (Int) -> Unit,
    onPhoneColumnChange: (Int?) -> Unit,
    onBalanceColumnChange: (Int?) -> Unit,
    onHasHeaderRowChange: (Boolean) -> Unit,
    onProceedToPreview: () -> Unit,
    onToggleIncludeDuplicates: (Boolean) -> Unit,
    onBackToMapping: () -> Unit,
    onConfirmImport: () -> Unit,
    onCancelDialog: () -> Unit,
    onDismissCleanupWarning: () -> Unit,
    onDismissDestinationRejected: () -> Unit,
    onDismissErrorDialog: () -> Unit,
) {
    if (LocalAppLocked.current) return

    val busyPhase = uiState.busyPhase
    if (busyPhase != null) {
        CsvProgressDialog(phase = busyPhase)
        return
    }

    when (val step = uiState.step) {
        CsvDialogStep.Idle,
        is CsvDialogStep.PendingExportExecution,
        is CsvDialogStep.PendingImportSourceLoad,
        -> Unit
        is CsvDialogStep.ExportWarningConfirm -> {
            CsvExportWarningDialog(
                exportType = step.exportType,
                onDismiss = onCancelDialog,
                onConfirm = { onConfirmExportWarning(step.exportType) },
            )
        }
        is CsvDialogStep.ImportStartNotice -> {
            CsvImportStartNoticeDialog(
                state = step,
                onBackupFirst = onBackupBeforeImport,
                onChooseFile = onChooseImportFile,
                onDismiss = onCancelDialog,
            )
        }
        is CsvDialogStep.ImportColumnMapping -> {
            CsvColumnMappingDialog(
                state = step,
                onNameColumnChange = onNameColumnChange,
                onPhoneColumnChange = onPhoneColumnChange,
                onBalanceColumnChange = onBalanceColumnChange,
                onHasHeaderRowChange = onHasHeaderRowChange,
                onProceed = onProceedToPreview,
                onDismiss = onCancelDialog,
            )
        }
        is CsvDialogStep.ImportPreview -> {
            CsvImportPreviewDialog(
                state = step,
                onToggleIncludeDuplicates = onToggleIncludeDuplicates,
                onBackToMapping = onBackToMapping,
                onConfirmImport = onConfirmImport,
                onDismiss = onCancelDialog,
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
                    text = stringResource(R.string.dialog_csv_cleanup_warning_body),
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            confirmButton = {
                Button(
                    onClick = onDismissCleanupWarning,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("csv_cleanup_warning_ok_button"),
                ) {
                    Text(text = stringResource(R.string.action_understood))
                }
            },
            modifier = Modifier.testTag("csv_cleanup_warning_dialog"),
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
                        .testTag("csv_destination_rejected_ok_button"),
                ) {
                    Text(text = stringResource(R.string.action_understood))
                }
            },
            modifier = Modifier.testTag("csv_destination_rejected_dialog"),
        )
    }

    val errorDialogRes = uiState.errorDialogMessageRes
    if (errorDialogRes != null) {
        AlertDialog(
            onDismissRequest = onDismissErrorDialog,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.dialog_csv_error_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = stringResource(errorDialogRes),
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            confirmButton = {
                Button(
                    onClick = onDismissErrorDialog,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("csv_error_dialog_ok_button"),
                ) {
                    Text(text = stringResource(R.string.action_understood))
                }
            },
            modifier = Modifier.testTag("csv_error_dialog"),
        )
    }
}

@Composable
private fun CsvProgressDialog(phase: CsvBusyPhase) {
    val messageRes = when (phase) {
        CsvBusyPhase.EXPORTING -> R.string.csv_progress_exporting
        CsvBusyPhase.READING_AND_PARSING -> R.string.csv_progress_reading
        CsvBusyPhase.IMPORTING_DATABASE -> R.string.csv_progress_importing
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
        modifier = Modifier.testTag("csv_progress_dialog"),
    )
}

@Composable
private fun CsvExportWarningDialog(
    exportType: CsvExportType,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val bodyRes = if (exportType == CsvExportType.LEDGER_ENTRIES) {
        R.string.dialog_csv_export_warning_entries_body
    } else {
        R.string.dialog_csv_export_warning_customers_body
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = VeresiyeTheme.semanticColors.warning,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.dialog_csv_export_warning_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Text(
                text = stringResource(bodyRes),
                style = MaterialTheme.typography.bodyLarge,
            )
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("csv_export_warning_cancel_button"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("csv_export_warning_confirm_button"),
            ) {
                Text(stringResource(R.string.action_csv_continue_export))
            }
        },
        modifier = Modifier.testTag("csv_export_warning_dialog"),
    )
}

@Composable
private fun CsvImportStartNoticeDialog(
    state: CsvDialogStep.ImportStartNotice,
    onBackupFirst: () -> Unit,
    onChooseFile: () -> Unit,
    onDismiss: () -> Unit,
) {
    val semanticColors = VeresiyeTheme.semanticColors

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.UploadFile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.dialog_csv_import_notice_title),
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
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.dialog_csv_import_authority_warning),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = semanticColors.onWarningContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }

                Text(
                    text = stringResource(R.string.dialog_csv_import_scope_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (state.existingCounts.hasAnyRecords) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.dialog_csv_import_backup_recommend,
                                    state.existingCounts.customerCount,
                                    state.existingCounts.entryCount,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            OutlinedButton(
                                onClick = onBackupFirst,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("csv_import_backup_first_button"),
                            ) {
                                Text(stringResource(R.string.action_csv_backup_first))
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("csv_import_notice_cancel_button"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = onChooseFile,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("csv_import_choose_file_button"),
            ) {
                Text(stringResource(R.string.action_csv_choose_file))
            }
        },
        modifier = Modifier.testTag("csv_import_notice_dialog"),
    )
}

@Composable
private fun CsvColumnMappingDialog(
    state: CsvDialogStep.ImportColumnMapping,
    onNameColumnChange: (Int) -> Unit,
    onPhoneColumnChange: (Int?) -> Unit,
    onBalanceColumnChange: (Int?) -> Unit,
    onHasHeaderRowChange: (Boolean) -> Unit,
    onProceed: () -> Unit,
    onDismiss: () -> Unit,
) {
    val table = state.table
    val columnCount = table.maxColumnCount.coerceAtLeast(1)
    val columnLabels = remember(table, state.mapping.hasHeaderRow) {
        buildColumnLabels(table, state.mapping.hasHeaderRow)
    }

    val encodingLabel = when (table.encoding) {
        CsvEncoding.UTF_8_BOM -> stringResource(R.string.csv_encoding_utf8_bom)
        CsvEncoding.UTF_8 -> stringResource(R.string.csv_encoding_utf8)
        CsvEncoding.WINDOWS_1254 -> stringResource(R.string.csv_encoding_win1254)
    }
    val delimiterLabel = when (table.delimiter) {
        CsvDelimiter.SEMICOLON -> stringResource(R.string.csv_delimiter_semicolon)
        CsvDelimiter.COMMA -> stringResource(R.string.csv_delimiter_comma)
        CsvDelimiter.TAB -> stringResource(R.string.csv_delimiter_tab)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.dialog_csv_mapping_title),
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
                    text = stringResource(
                        R.string.csv_mapping_detected_info,
                        encodingLabel,
                        delimiterLabel,
                        table.rows.size,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.csv_mapping_header_toggle),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = state.mapping.hasHeaderRow,
                        onCheckedChange = onHasHeaderRowChange,
                        modifier = Modifier.testTag("csv_mapping_header_switch"),
                    )
                }

                ColumnSelectorField(
                    label = stringResource(R.string.csv_mapping_name_label),
                    columnCount = columnCount,
                    columnLabels = columnLabels,
                    selectedIndex = state.mapping.nameColumnIndex,
                    allowNone = false,
                    onSelected = { idx -> if (idx != null) onNameColumnChange(idx) },
                    testTag = "csv_mapping_name_selector",
                )

                ColumnSelectorField(
                    label = stringResource(R.string.csv_mapping_phone_label),
                    columnCount = columnCount,
                    columnLabels = columnLabels,
                    selectedIndex = state.mapping.phoneColumnIndex,
                    allowNone = true,
                    onSelected = onPhoneColumnChange,
                    testTag = "csv_mapping_phone_selector",
                )

                ColumnSelectorField(
                    label = stringResource(R.string.csv_mapping_balance_label),
                    columnCount = columnCount,
                    columnLabels = columnLabels,
                    selectedIndex = state.mapping.balanceColumnIndex,
                    allowNone = true,
                    onSelected = onBalanceColumnChange,
                    testTag = "csv_mapping_balance_selector",
                )

                // İlk birkaç satırın kompakt önizlemesi
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.csv_mapping_sample_title),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        val sampleStart = if (state.mapping.hasHeaderRow) 1 else 0
                        val sampleRows = table.rows.drop(sampleStart).take(3)
                        sampleRows.forEach { row ->
                            val namePreview = row.getOrNull(state.mapping.nameColumnIndex).orEmpty()
                            val phonePreview = state.mapping.phoneColumnIndex?.let { row.getOrNull(it) }.orEmpty()
                            val balPreview = state.mapping.balanceColumnIndex?.let { row.getOrNull(it) }.orEmpty()
                            val lineText = listOf(namePreview, phonePreview, balPreview)
                                .filter { it.isNotBlank() }
                                .joinToString(" • ")
                            Text(
                                text = lineText.ifBlank { "—" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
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
                    .testTag("csv_mapping_cancel_button"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = onProceed,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("csv_mapping_preview_button"),
            ) {
                Text(stringResource(R.string.action_csv_show_preview))
            }
        },
        modifier = Modifier.testTag("csv_mapping_dialog"),
    )
}

@Composable
private fun ColumnSelectorField(
    label: String,
    columnCount: Int,
    columnLabels: List<String>,
    selectedIndex: Int?,
    allowNone: Boolean,
    onSelected: (Int?) -> Unit,
    testTag: String,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedText = if (selectedIndex == null) {
        stringResource(R.string.csv_mapping_column_none)
    } else {
        val headerName = columnLabels.getOrNull(selectedIndex).orEmpty()
        if (headerName.isNotBlank()) {
            stringResource(R.string.csv_mapping_column_numbered, selectedIndex + 1, headerName)
        } else {
            stringResource(R.string.csv_mapping_column_unnamed, selectedIndex + 1)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(testTag),
            ) {
                Text(
                    text = selectedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = null,
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                if (allowNone) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.csv_mapping_column_none)) },
                        onClick = {
                            expanded = false
                            onSelected(null)
                        },
                    )
                }
                for (index in 0 until columnCount) {
                    val headerName = columnLabels.getOrNull(index).orEmpty()
                    val itemText = if (headerName.isNotBlank()) {
                        stringResource(R.string.csv_mapping_column_numbered, index + 1, headerName)
                    } else {
                        stringResource(R.string.csv_mapping_column_unnamed, index + 1)
                    }
                    DropdownMenuItem(
                        text = { Text(itemText) },
                        onClick = {
                            expanded = false
                            onSelected(index)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CsvImportPreviewDialog(
    state: CsvDialogStep.ImportPreview,
    onToggleIncludeDuplicates: (Boolean) -> Unit,
    onBackToMapping: () -> Unit,
    onConfirmImport: () -> Unit,
    onDismiss: () -> Unit,
) {
    val preview = state.preview
    val semanticColors = VeresiyeTheme.semanticColors

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.dialog_csv_preview_title),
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
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CsvSummaryRow(
                            label = stringResource(R.string.csv_preview_to_import_label),
                            value = stringResource(R.string.csv_preview_count_value, preview.importableCount),
                            emphasize = true,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        CsvSummaryRow(
                            label = stringResource(R.string.csv_preview_skipped_label),
                            value = stringResource(R.string.csv_preview_count_value, preview.skippedCount),
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        CsvSummaryRow(
                            label = stringResource(R.string.csv_preview_invalid_label),
                            value = stringResource(R.string.csv_preview_count_value, preview.invalidCount),
                        )
                        if (preview.totalPositiveDebtKurus > 0L) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            CsvSummaryRow(
                                label = stringResource(R.string.csv_preview_total_debt_label),
                                value = BalanceCalculator.formatKurusAsTurkishLira(preview.totalPositiveDebtKurus),
                            )
                        }
                        if (preview.totalNegativeCreditKurus > 0L) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            CsvSummaryRow(
                                label = stringResource(R.string.csv_preview_total_credit_label),
                                value = BalanceCalculator.formatKurusAsTurkishLira(preview.totalNegativeCreditKurus),
                            )
                        }
                    }
                }

                if (preview.newGroupCount > 0) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("csv_preview_new_groups_notice"),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.csv_preview_new_groups_notice,
                                    preview.newGroupCount,
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Text(
                                text = preview.newGroupNamesToCreate.take(MAX_PREVIEW_LIST_ITEMS).joinToString(", "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.csv_preview_append_only_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (preview.skippedCount > 0 || state.includeDuplicates) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = semanticColors.warningContainer,
                        border = BorderStroke(1.dp, semanticColors.warning.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.csv_preview_include_duplicates_label),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = semanticColors.onWarningContainer,
                                )
                                Text(
                                    text = stringResource(R.string.csv_preview_include_duplicates_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semanticColors.onWarningContainer,
                                )
                            }
                            Switch(
                                checked = state.includeDuplicates,
                                onCheckedChange = onToggleIncludeDuplicates,
                                modifier = Modifier.testTag("csv_preview_include_duplicates_switch"),
                            )
                        }
                    }
                }

                if (preview.invalidRows.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(
                                R.string.csv_preview_invalid_section_title,
                                preview.invalidCount,
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        preview.invalidRows.take(MAX_PREVIEW_LIST_ITEMS).forEach { row ->
                            Text(
                                text = formatInvalidRowLine(row),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (preview.invalidCount > MAX_PREVIEW_LIST_ITEMS) {
                            Text(
                                text = stringResource(
                                    R.string.csv_preview_more_rows_notice,
                                    preview.invalidCount - MAX_PREVIEW_LIST_ITEMS,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (preview.skippedDuplicates.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(
                                R.string.csv_preview_skipped_section_title,
                                preview.skippedCount,
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        preview.skippedDuplicates.take(MAX_PREVIEW_LIST_ITEMS).forEach { row ->
                            Text(
                                text = formatSkippedRowLine(row),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (preview.skippedCount > MAX_PREVIEW_LIST_ITEMS) {
                            Text(
                                text = stringResource(
                                    R.string.csv_preview_more_rows_notice,
                                    preview.skippedCount - MAX_PREVIEW_LIST_ITEMS,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (preview.importableCount == 0) {
                    Text(
                        text = stringResource(R.string.csv_preview_no_importable_rows),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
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
                onClick = onBackToMapping,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("csv_preview_back_button"),
            ) {
                Text(stringResource(R.string.action_csv_back_to_mapping))
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmImport,
                enabled = preview.importableCount > 0,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("csv_preview_confirm_button"),
            ) {
                Text(
                    text = stringResource(
                        R.string.action_csv_confirm_import,
                        preview.importableCount,
                    ),
                )
            }
        },
        modifier = Modifier.testTag("csv_preview_dialog"),
    )
}

@Composable
private fun formatInvalidRowLine(row: CsvInvalidRow): String {
    val balancePreview = row.rawBalance.orEmpty()
    val detail = when (row.reason) {
        CsvErrorReason.MISSING_NAME_COLUMN -> stringResource(R.string.csv_err_missing_name_col)
        CsvErrorReason.BLANK_NAME -> stringResource(R.string.csv_err_blank_name)
        CsvErrorReason.AMBIGUOUS_AMOUNT_USE_COMMA -> stringResource(R.string.csv_err_ambiguous_amount, balancePreview)
        CsvErrorReason.AMOUNT_TOO_MANY_DECIMALS -> stringResource(R.string.csv_err_too_many_decimals, balancePreview)
        CsvErrorReason.AMOUNT_TOO_LARGE -> stringResource(R.string.csv_err_amount_too_large, balancePreview)
        CsvErrorReason.INVALID_AMOUNT_FORMAT -> stringResource(R.string.csv_err_invalid_amount, balancePreview)
    }
    return stringResource(R.string.csv_row_line_prefix, row.sourceLineNumber, detail)
}

@Composable
private fun formatSkippedRowLine(row: CsvSkippedRow): String {
    val detail = when (row.reason) {
        CsvSkippedReason.DUPLICATE_EXISTING_CUSTOMER -> {
            stringResource(R.string.csv_skip_duplicate_existing, row.rawName)
        }
        CsvSkippedReason.DUPLICATE_IN_FILE -> {
            stringResource(R.string.csv_skip_duplicate_in_file, row.rawName)
        }
    }
    return stringResource(R.string.csv_row_line_prefix, row.sourceLineNumber, detail)
}

@Composable
private fun CsvSummaryRow(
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

private fun buildColumnLabels(
    table: CsvParsedTable,
    hasHeaderRow: Boolean,
): List<String> {
    val colCount = table.maxColumnCount.coerceAtLeast(1)
    val firstRow = if (hasHeaderRow) table.rows.firstOrNull().orEmpty() else emptyList()
    return List(colCount) { idx ->
        firstRow.getOrNull(idx)?.trim().orEmpty()
    }
}
