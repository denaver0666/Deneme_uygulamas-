package com.yunusemredogan.veresiye.ui.setup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yunusemredogan.veresiye.BuildConfig
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.model.DatabaseErrorCode
import com.yunusemredogan.veresiye.domain.model.DatabaseOpenState
import com.yunusemredogan.veresiye.ui.theme.VeresiyeDefteriTheme
import com.yunusemredogan.veresiye.ui.theme.VeresiyeTheme

private data class CompletedCheckItem(
    val id: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
)

private data class PendingStageItem(
    val id: String,
    val titleRes: Int,
    val descriptionRes: Int,
)

@Composable
fun SetupStatusScreen(
    databaseState: DatabaseOpenState,
    onRetryOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("setup_status_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            when (databaseState) {
                is DatabaseOpenState.Loading -> {
                    DatabaseLoadingContent()
                }
                is DatabaseOpenState.Error -> {
                    DatabaseErrorContent(
                        errorCode = databaseState.code,
                        onRetryOpen = onRetryOpen,
                    )
                }
                is DatabaseOpenState.Ready -> {
                    StageTwoReadyContent(cipherVersion = databaseState.cipherVersion)
                }
            }
        }
    }
}

@Composable
private fun DatabaseLoadingContent() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 600.dp)
            .padding(24.dp)
            .testTag("database_loading_view"),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp),
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.stage_loading_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.stage_loading_desc),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DatabaseErrorContent(
    errorCode: DatabaseErrorCode,
    onRetryOpen: () -> Unit,
) {
    val semanticColors = VeresiyeTheme.semanticColors
    val reasonRes = when (errorCode) {
        DatabaseErrorCode.ERR_DB_MISSING -> R.string.db_error_reason_db_missing
        DatabaseErrorCode.ERR_KEY_MISSING -> R.string.db_error_reason_key_missing
        DatabaseErrorCode.ERR_KEY_CORRUPT -> R.string.db_error_reason_key_corrupt
        DatabaseErrorCode.ERR_KEY_DECRYPT -> R.string.db_error_reason_key_decrypt
        DatabaseErrorCode.ERR_KEYSTORE_UNAVAILABLE -> R.string.db_error_reason_keystore
        DatabaseErrorCode.ERR_SQLCIPHER_LOAD -> R.string.db_error_reason_sqlcipher
        DatabaseErrorCode.ERR_DB_OPEN -> R.string.db_error_reason_db_open
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("database_error_view"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "error_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = semanticColors.debtContainer,
                ),
                border = BorderStroke(1.5.dp, semanticColors.debt),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = semanticColors.debt.copy(alpha = 0.16f),
                            modifier = Modifier.size(48.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = stringResource(R.string.cd_db_error_icon),
                                    tint = semanticColors.debt,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.db_error_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = semanticColors.onDebtContainer,
                        )
                    }

                    Text(
                        text = stringResource(R.string.db_error_data_safe_notice),
                        style = MaterialTheme.typography.titleMedium,
                        color = semanticColors.onDebtContainer,
                    )

                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, semanticColors.debt.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.db_error_do_not_delete_warning),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(16.dp),
                        )
                    }

                    Text(
                        text = stringResource(reasonRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = semanticColors.onDebtContainer,
                    )

                    Text(
                        text = stringResource(R.string.db_error_code_label, errorCode.name),
                        style = MaterialTheme.typography.labelLarge,
                        color = semanticColors.debt,
                        modifier = Modifier.testTag("database_error_code_text"),
                    )

                    Button(
                        onClick = onRetryOpen,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("database_retry_button"),
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.db_error_retry_button),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StageTwoReadyContent(
    cipherVersion: String,
) {
    val completedChecks = listOf(
        CompletedCheckItem(
            id = "check_encrypted_db",
            title = stringResource(R.string.stage_check_encrypted_db_title),
            description = stringResource(R.string.stage_check_encrypted_db_desc, cipherVersion),
            icon = Icons.Rounded.Lock,
        ),
        CompletedCheckItem(
            id = "check_app_id",
            title = stringResource(R.string.stage_check_app_id_title),
            description = stringResource(R.string.stage_check_app_id_desc),
            icon = Icons.Rounded.Fingerprint,
        ),
        CompletedCheckItem(
            id = "check_offline",
            title = stringResource(R.string.stage_check_offline_title),
            description = stringResource(R.string.stage_check_offline_desc),
            icon = Icons.Rounded.WifiOff,
        ),
        CompletedCheckItem(
            id = "check_backup_off",
            title = stringResource(R.string.stage_check_backup_title),
            description = stringResource(R.string.stage_check_backup_desc),
            icon = Icons.Rounded.CloudOff,
        ),
        CompletedCheckItem(
            id = "check_theme",
            title = stringResource(R.string.stage_check_theme_title),
            description = stringResource(R.string.stage_check_theme_desc),
            icon = Icons.Rounded.FormatSize,
        ),
        CompletedCheckItem(
            id = "check_min_sdk",
            title = stringResource(R.string.stage_check_min_sdk_title),
            description = stringResource(R.string.stage_check_min_sdk_desc),
            icon = Icons.Rounded.Devices,
        ),
    )

    val pendingStages = listOf(
        PendingStageItem(
            id = "pending_stage_3",
            titleRes = R.string.stage_three_pending_title,
            descriptionRes = R.string.stage_three_pending_desc,
        ),
        PendingStageItem(
            id = "pending_stage_4",
            titleRes = R.string.stage_four_pending_title,
            descriptionRes = R.string.stage_four_pending_desc,
        ),
        PendingStageItem(
            id = "pending_stage_5_6",
            titleRes = R.string.stage_five_pending_title,
            descriptionRes = R.string.stage_five_pending_desc,
        ),
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("stage_two_checklist_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "hero_header") {
            HeroHeaderCard()
        }

        item(key = "completed_section_header") {
            Spacer(modifier = Modifier.height(4.dp))
            SectionHeaderRow(
                title = stringResource(R.string.stage_completed_section_title),
                badgeText = stringResource(R.string.stage_completed_badge),
                isCompleted = true,
            )
        }

        items(
            items = completedChecks,
            key = { it.id },
        ) { item ->
            CompletedCheckCard(item = item)
        }

        item(key = "pending_section_header") {
            Spacer(modifier = Modifier.height(8.dp))
            SectionHeaderRow(
                title = stringResource(R.string.stage_pending_section_title),
                badgeText = stringResource(R.string.stage_pending_badge),
                isCompleted = false,
            )
        }

        items(
            items = pendingStages,
            key = { it.id },
        ) { stage ->
            PendingStageCard(item = stage)
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun HeroHeaderCard() {
    val semanticColors = VeresiyeTheme.semanticColors

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(
                brush = Brush.linearGradient(
                    colors = listOf(
                        semanticColors.headerGradientStart,
                        semanticColors.headerGradientEnd,
                    ),
                ),
            )
            .padding(20.dp)
            .testTag("stage_two_hero_card"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = semanticColors.onHeader.copy(alpha = 0.16f),
                    modifier = Modifier.size(52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Book,
                            contentDescription = stringResource(R.string.cd_app_ledger_icon),
                            tint = semanticColors.onHeader,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = semanticColors.onHeader.copy(alpha = 0.18f),
                    ) {
                        Text(
                            text = stringResource(R.string.stage_two_badge),
                            style = MaterialTheme.typography.labelMedium,
                            color = semanticColors.onHeader,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = semanticColors.onHeader,
                    )
                }
            }

            Text(
                text = stringResource(R.string.stage_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = semanticColors.onHeader.copy(alpha = 0.92f),
            )

            Surface(
                shape = MaterialTheme.shapes.small,
                color = semanticColors.onHeader.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "${stringResource(R.string.stage_app_id_label)}: ${BuildConfig.APPLICATION_ID}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = semanticColors.onHeader,
                        modifier = Modifier.testTag("stage_application_id_text"),
                    )
                    Text(
                        text = "${stringResource(R.string.stage_version_label)}: ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodySmall,
                        color = semanticColors.onHeader.copy(alpha = 0.85f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    badgeText: String,
    isCompleted: Boolean,
) {
    val semanticColors = VeresiyeTheme.semanticColors
    val badgeBg = if (isCompleted) {
        semanticColors.collectionContainer
    } else {
        semanticColors.warningContainer
    }
    val badgeFg = if (isCompleted) {
        semanticColors.onCollectionContainer
    } else {
        semanticColors.onWarningContainer
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = badgeBg,
        ) {
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelMedium,
                color = badgeFg,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun CompletedCheckCard(
    item: CompletedCheckItem,
) {
    val semanticColors = VeresiyeTheme.semanticColors

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(item.id),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = semanticColors.collectionContainer,
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        tint = semanticColors.collection,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = stringResource(R.string.cd_status_completed),
                        tint = semanticColors.collection,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = item.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PendingStageCard(
    item: PendingStageItem,
) {
    val semanticColors = VeresiyeTheme.semanticColors

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(item.id),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = semanticColors.warningContainer,
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Schedule,
                        contentDescription = stringResource(R.string.cd_status_pending),
                        tint = semanticColors.warning,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(item.titleRes),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(item.descriptionRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SetupStatusScreenReadyPreview() {
    VeresiyeDefteriTheme {
        SetupStatusScreen(
            databaseState = DatabaseOpenState.Ready(cipherVersion = "4.20.0 community"),
            onRetryOpen = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SetupStatusScreenErrorPreview() {
    VeresiyeDefteriTheme {
        SetupStatusScreen(
            databaseState = DatabaseOpenState.Error(DatabaseErrorCode.ERR_KEY_MISSING),
            onRetryOpen = {},
        )
    }
}
