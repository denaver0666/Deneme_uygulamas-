package com.yunusemredogan.veresiye.ui.groups

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.logic.CustomerGroupValidator
import com.yunusemredogan.veresiye.domain.model.CustomerGroup

data class GroupManagementDialogState(
    val showNewGroupInput: Boolean = false,
    val newGroupName: String = "",
    @StringRes val newGroupErrorRes: Int? = null,
    val editingGroup: CustomerGroup? = null,
    val editingName: String = "",
    @StringRes val editingErrorRes: Int? = null,
    val deletingGroup: CustomerGroup? = null,
    val isSubmitting: Boolean = false,
)

/**
 * Müşteri listesi "Gruplar" alt sayfası (ModalBottomSheet):
 * - Başlık yanında "+ Yeni grup" düğmesi
 * - Grup listesi: satıra dokununca o gruba göre filtreler (seçili grup işaretlidir)
 * - Her satırda düzenle (kalem) ve sil (çöp kutusu) ikonları
 * - Grup yeniden adlandırma ve müşterileri silmeden grupsuz bırakan onay diyalogları
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupsBottomSheet(
    groups: List<CustomerGroup>,
    selectedGroupId: Long?,
    state: GroupManagementDialogState,
    onSelectGroupFilter: (Long) -> Unit,
    onToggleNewGroupInput: () -> Unit,
    onNewGroupNameChange: (String) -> Unit,
    onAddGroup: () -> Unit,
    onStartRenameGroup: (CustomerGroup) -> Unit,
    onEditingGroupNameChange: (String) -> Unit,
    onConfirmRenameGroup: () -> Unit,
    onCancelRenameGroup: () -> Unit,
    onRequestDeleteGroup: (CustomerGroup) -> Unit,
    onConfirmDeleteGroup: () -> Unit,
    onCancelDeleteGroup: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = {
            if (!state.isSubmitting) onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("groups_bottom_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.sheet_groups_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = onToggleNewGroupInput,
                    enabled = !state.isSubmitting,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("groups_sheet_new_group_button"),
                ) {
                    Text(
                        text = stringResource(R.string.action_new_group_short),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            if (state.showNewGroupInput) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = state.newGroupName,
                        onValueChange = { raw ->
                            onNewGroupNameChange(raw.take(CustomerGroupValidator.MAX_NAME_LENGTH + 5))
                        },
                        enabled = !state.isSubmitting,
                        singleLine = true,
                        isError = state.newGroupErrorRes != null,
                        label = {
                            Text(
                                text = stringResource(R.string.field_group_name_label),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.field_group_name_placeholder),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                        supportingText = state.newGroupErrorRes?.let { errRes ->
                            {
                                Text(
                                    text = stringResource(errRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.testTag("group_add_error_text"),
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("group_new_name_input"),
                    )

                    Button(
                        onClick = onAddGroup,
                        enabled = !state.isSubmitting,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .heightIn(min = 52.dp)
                            .testTag("group_add_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.action_add_group),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (groups.isEmpty()) {
                Text(
                    text = stringResource(R.string.sheet_groups_empty_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(vertical = 8.dp)
                        .testTag("groups_empty_text"),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    groups.forEach { group ->
                        val isSelected = selectedGroupId == group.id
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("group_manage_row_${group.id}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !state.isSubmitting) {
                                        onSelectGroupFilter(group.id)
                                    }
                                    .padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = stringResource(R.string.cd_group_selected),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Text(
                                    text = group.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { onStartRenameGroup(group) },
                                    enabled = !state.isSubmitting,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("group_rename_button_${group.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = stringResource(R.string.cd_rename_group),
                                    )
                                }
                                IconButton(
                                    onClick = { onRequestDeleteGroup(group) },
                                    enabled = !state.isSubmitting,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("group_delete_button_${group.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = stringResource(R.string.cd_delete_group),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val editingGroup = state.editingGroup
    if (editingGroup != null) {
        AlertDialog(
            onDismissRequest = {
                if (!state.isSubmitting) onCancelRenameGroup()
            },
            modifier = Modifier.testTag("group_rename_dialog"),
            containerColor = MaterialTheme.colorScheme.surface,
            shape = MaterialTheme.shapes.large,
            title = {
                Text(
                    text = stringResource(R.string.dialog_rename_group_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                OutlinedTextField(
                    value = state.editingName,
                    onValueChange = { raw ->
                        onEditingGroupNameChange(raw.take(CustomerGroupValidator.MAX_NAME_LENGTH + 5))
                    },
                    enabled = !state.isSubmitting,
                    singleLine = true,
                    isError = state.editingErrorRes != null,
                    label = { Text(stringResource(R.string.field_group_name_label)) },
                    supportingText = state.editingErrorRes?.let { errRes ->
                        {
                            Text(
                                text = stringResource(errRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("group_rename_input"),
                )
            },
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onCancelRenameGroup,
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Button(
                        onClick = onConfirmRenameGroup,
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("group_rename_save_button"),
                    ) {
                        Text(stringResource(R.string.action_save))
                    }
                }
            },
        )
    }

    val deletingGroup = state.deletingGroup
    if (deletingGroup != null) {
        AlertDialog(
            onDismissRequest = {
                if (!state.isSubmitting) onCancelDeleteGroup()
            },
            modifier = Modifier.testTag("group_delete_confirm_dialog"),
            containerColor = MaterialTheme.colorScheme.surface,
            shape = MaterialTheme.shapes.large,
            title = {
                Text(
                    text = stringResource(R.string.dialog_delete_group_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.dialog_delete_group_message, deletingGroup.name),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onCancelDeleteGroup,
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("group_delete_cancel_button"),
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Button(
                        onClick = onConfirmDeleteGroup,
                        enabled = !state.isSubmitting,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("group_delete_confirm_button"),
                    ) {
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(stringResource(R.string.action_delete_group))
                    }
                }
            },
        )
    }
}
