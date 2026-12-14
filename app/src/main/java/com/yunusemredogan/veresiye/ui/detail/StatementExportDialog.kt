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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
import com.yunusemredogan.veresiye.domain.statement.StatementPeriodType

data class StatementExportDialogState(
    val periodType: StatementPeriodType = StatementPeriodType.ALL,
    val customStartUtcMillis: Long,
    val customEndUtcMillis: Long,
    val showStartDatePicker: Boolean = false,
    val showEndDatePicker: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StatementExportDialog(
    state: StatementExportDialogState,
    todayUtcMidnightMillis: Long,
    periodLabel: String,
    matchingEntryCount: Int,
    onPeriodTypeSelected: (StatementPeriodType) -> Unit,
    onOpenStartDatePicker: () -> Unit,
    onDismissStartDatePicker: () -> Unit,
    onStartDateSelected: (Long) -> Unit,
    onOpenEndDatePicker: () -> Unit,
    onDismissEndDatePicker: () -> Unit,
    onEndDateSelected: (Long) -> Unit,
    onSharePdf: () -> Unit,
    onPrintPdf: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("statement_export_dialog"),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        title = {
            Text(
                text = stringResource(R.string.dialog_statement_title),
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
                Text(
                    text = stringResource(R.string.statement_period_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatementPeriodChip(
                        label = stringResource(R.string.statement_period_all),
                        selected = state.periodType == StatementPeriodType.ALL,
                        onClick = { onPeriodTypeSelected(StatementPeriodType.ALL) },
                        testTag = "statement_period_all_chip",
                    )
                    StatementPeriodChip(
                        label = stringResource(R.string.statement_period_this_month),
                        selected = state.periodType == StatementPeriodType.THIS_MONTH,
                        onClick = { onPeriodTypeSelected(StatementPeriodType.THIS_MONTH) },
                        testTag = "statement_period_this_month_chip",
                    )
                    StatementPeriodChip(
                        label = stringResource(R.string.statement_period_last_3_months),
                        selected = state.periodType == StatementPeriodType.LAST_3_MONTHS,
                        onClick = { onPeriodTypeSelected(StatementPeriodType.LAST_3_MONTHS) },
                        testTag = "statement_period_last_3_months_chip",
                    )
                    StatementPeriodChip(
                        label = stringResource(R.string.statement_period_custom),
                        selected = state.periodType == StatementPeriodType.CUSTOM_RANGE,
                        onClick = { onPeriodTypeSelected(StatementPeriodType.CUSTOM_RANGE) },
                        testTag = "statement_period_custom_chip",
                    )
                }

                if (state.periodType == StatementPeriodType.CUSTOM_RANGE) {
                    StatementDateRow(
                        label = stringResource(R.string.statement_start_date_label),
                        valueText = LedgerDateUtil.formatUtcDateTurkish(state.customStartUtcMillis),
                        onSelectClick = onOpenStartDatePicker,
                        testTag = "statement_start_date_button",
                    )
                    StatementDateRow(
                        label = stringResource(R.string.statement_end_date_label),
                        valueText = LedgerDateUtil.formatUtcDateTurkish(state.customEndUtcMillis),
                        onSelectClick = onOpenEndDatePicker,
                        testTag = "statement_end_date_button",
                    )
                }

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = if (matchingEntryCount > 0) {
                                stringResource(
                                    R.string.statement_summary_entries_count,
                                    periodLabel,
                                    matchingEntryCount,
                                )
                            } else {
                                stringResource(R.string.statement_summary_empty_period)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("statement_summary_text"),
                        )
                        Text(
                            text = stringResource(R.string.statement_disclaimer_preview),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onSharePdf,
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag("statement_share_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_statement_share),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }

                    OutlinedButton(
                        onClick = onPrintPdf,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag("statement_print_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Print,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_statement_print),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("statement_cancel_button"),
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        },
    )

    if (state.showStartDatePicker && state.periodType == StatementPeriodType.CUSTOM_RANGE) {
        val normalizedToday = remember(todayUtcMidnightMillis) {
            LedgerDateUtil.normalizePickerUtcMillis(todayUtcMidnightMillis)
        }
        val startPickerState = rememberDatePickerState(
            initialSelectedDateMillis = state.customStartUtcMillis.coerceAtMost(normalizedToday),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    return LedgerDateUtil.normalizePickerUtcMillis(utcTimeMillis) <= normalizedToday
                }
            },
        )
        DatePickerDialog(
            onDismissRequest = onDismissStartDatePicker,
            confirmButton = {
                TextButton(
                    onClick = {
                        val selected = startPickerState.selectedDateMillis
                        if (selected != null) {
                            onStartDateSelected(selected)
                        } else {
                            onDismissStartDatePicker()
                        }
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("statement_start_picker_confirm"),
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissStartDatePicker,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) {
            DatePicker(
                state = startPickerState,
                title = {
                    Text(
                        text = stringResource(R.string.date_picker_statement_start_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 24.dp),
                    )
                },
            )
        }
    }

    if (state.showEndDatePicker && state.periodType == StatementPeriodType.CUSTOM_RANGE) {
        val normalizedToday = remember(todayUtcMidnightMillis) {
            LedgerDateUtil.normalizePickerUtcMillis(todayUtcMidnightMillis)
        }
        val endPickerState = rememberDatePickerState(
            initialSelectedDateMillis = state.customEndUtcMillis.coerceAtMost(normalizedToday),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    return LedgerDateUtil.normalizePickerUtcMillis(utcTimeMillis) <= normalizedToday
                }
            },
        )
        DatePickerDialog(
            onDismissRequest = onDismissEndDatePicker,
            confirmButton = {
                TextButton(
                    onClick = {
                        val selected = endPickerState.selectedDateMillis
                        if (selected != null) {
                            onEndDateSelected(selected)
                        } else {
                            onDismissEndDatePicker()
                        }
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("statement_end_picker_confirm"),
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissEndDatePicker,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) {
            DatePicker(
                state = endPickerState,
                title = {
                    Text(
                        text = stringResource(R.string.date_picker_statement_end_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 24.dp),
                    )
                },
            )
        }
    }
}

@Composable
private fun StatementPeriodChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(testTag),
    )
}

@Composable
private fun StatementDateRow(
    label: String,
    valueText: String,
    onSelectClick: () -> Unit,
    testTag: String,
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
                modifier = Modifier.size(20.dp),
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
            OutlinedButton(
                onClick = onSelectClick,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(testTag),
            ) {
                Text(
                    text = stringResource(R.string.action_select_date),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}
