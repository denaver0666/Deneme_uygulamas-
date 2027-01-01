package com.yunusemredogan.veresiye.ui.summary

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.summary.CollectionBreakdown
import com.yunusemredogan.veresiye.domain.summary.LedgerSummarySnapshot
import com.yunusemredogan.veresiye.ui.theme.VeresiyeTheme

@Composable
fun SummaryTabContent(
    snapshot: LedgerSummarySnapshot,
    groupNamesById: Map<Long, String>,
    isLoaded: Boolean,
    onOpenOverdueList: () -> Unit,
    onCustomerClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("summary_tab_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "summary_header") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.summary_screen_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.summary_screen_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (isLoaded && !snapshot.hasAnyActiveCustomers && !snapshot.hasAnyActiveEntries) {
            item(key = "summary_empty") {
                SummaryEmptyStateCard()
            }
        } else {
            item(key = "total_receivable") {
                SummaryTotalReceivableCard(
                    totalReceivableKurus = snapshot.totalReceivableKurus,
                    activeDebtorCount = snapshot.activeDebtorCount,
                    activeCustomerCount = snapshot.activeCustomerCount,
                )
            }

            item(key = "overdue_summary") {
                SummaryOverdueCard(
                    overdueTotalKurus = snapshot.overdueTotalKurus,
                    overdueCustomerCount = snapshot.overdueCustomerCount,
                    onClick = onOpenOverdueList,
                )
            }

            item(key = "today_collections") {
                SummaryCollectionCard(
                    titleRes = R.string.summary_today_collections_title,
                    emptyHintRes = R.string.summary_today_collections_empty,
                    icon = Icons.Rounded.Today,
                    breakdown = snapshot.todayCollections,
                    cardTag = "summary_today_collections_card",
                    totalAmountTag = "summary_today_collections_amount",
                )
            }

            item(key = "month_collections") {
                SummaryCollectionCard(
                    titleRes = R.string.summary_month_collections_title,
                    emptyHintRes = R.string.summary_month_collections_empty,
                    icon = Icons.Rounded.Payments,
                    breakdown = snapshot.thisMonthCollections,
                    cardTag = "summary_month_collections_card",
                    totalAmountTag = "summary_month_collections_amount",
                )
            }

            item(key = "top_debtors") {
                SummaryTopDebtorsCard(
                    topDebtors = snapshot.topDebtors,
                    groupNamesById = groupNamesById,
                    onCustomerClick = onCustomerClick,
                )
            }
        }
    }
}

@Composable
private fun SummaryEmptyStateCard() {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .testTag("summary_empty_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(60.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Assessment,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            Text(
                text = stringResource(R.string.summary_empty_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.summary_empty_desc),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SummaryTotalReceivableCard(
    totalReceivableKurus: Long,
    activeDebtorCount: Int,
    activeCustomerCount: Int,
) {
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
            .testTag("summary_total_receivable_card"),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = semanticColors.onHeader.copy(alpha = 0.16f),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.AccountBalanceWallet,
                            contentDescription = null,
                            tint = semanticColors.onHeader,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.summary_total_receivable_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = semanticColors.onHeader.copy(alpha = 0.92f),
                )
            }

            Text(
                text = BalanceCalculator.formatKurusAsTurkishLira(totalReceivableKurus),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = semanticColors.onHeader,
                modifier = Modifier.testTag("summary_total_receivable_amount"),
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = semanticColors.onHeader.copy(alpha = 0.14f),
            ) {
                Text(
                    text = stringResource(
                        R.string.summary_active_debtors_summary,
                        activeDebtorCount,
                        activeCustomerCount,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = semanticColors.onHeader,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun SummaryOverdueCard(
    overdueTotalKurus: Long,
    overdueCustomerCount: Int,
    onClick: () -> Unit,
) {
    val semanticColors = VeresiyeTheme.semanticColors
    val hasOverdue = overdueCustomerCount > 0 && overdueTotalKurus > 0L

    val containerColor = if (hasOverdue) {
        semanticColors.debtContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val borderColor = if (hasOverdue) {
        semanticColors.debt.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val accentColor = if (hasOverdue) {
        semanticColors.debt
    } else {
        semanticColors.collection
    }
    val contentColor = if (hasOverdue) {
        semanticColors.onDebtContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("summary_overdue_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 84.dp)
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (hasOverdue) {
                    semanticColors.debt.copy(alpha = 0.14f)
                } else {
                    semanticColors.collectionContainer
                },
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (hasOverdue) Icons.Rounded.EventBusy else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.summary_overdue_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                )
                Text(
                    text = BalanceCalculator.formatKurusAsTurkishLira(overdueTotalKurus),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (hasOverdue) semanticColors.debt else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("summary_overdue_amount"),
                )
                Text(
                    text = if (hasOverdue) {
                        stringResource(R.string.summary_overdue_debtors_action, overdueCustomerCount)
                    } else {
                        stringResource(R.string.summary_overdue_none_hint)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (hasOverdue) contentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = stringResource(R.string.cd_open_overdue_list),
                tint = if (hasOverdue) contentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun SummaryCollectionCard(
    @StringRes titleRes: Int,
    @StringRes emptyHintRes: Int,
    icon: ImageVector,
    breakdown: CollectionBreakdown,
    cardTag: String,
    totalAmountTag: String,
) {
    val semanticColors = VeresiyeTheme.semanticColors

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(cardTag),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = semanticColors.collectionContainer,
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = semanticColors.collection,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(titleRes),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = BalanceCalculator.formatKurusAsTurkishLira(breakdown.totalKurus),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (breakdown.totalKurus > 0L) {
                            semanticColors.collection
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.testTag(totalAmountTag),
                    )
                }
            }

            if (!breakdown.hasAnyNonZero) {
                Text(
                    text = stringResource(emptyHintRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CollectionMethodRow(
                        labelRes = R.string.payment_method_cash,
                        amountKurus = breakdown.cashKurus,
                    )
                    CollectionMethodRow(
                        labelRes = R.string.payment_method_card,
                        amountKurus = breakdown.cardKurus,
                    )
                    CollectionMethodRow(
                        labelRes = R.string.payment_method_bank_transfer,
                        amountKurus = breakdown.bankTransferKurus,
                    )
                    CollectionMethodRow(
                        labelRes = R.string.payment_method_other,
                        amountKurus = breakdown.otherKurus,
                    )
                    CollectionMethodRow(
                        labelRes = R.string.payment_method_unspecified,
                        amountKurus = breakdown.unspecifiedKurus,
                    )
                }
            }
        }
    }
}

@Composable
private fun CollectionMethodRow(
    @StringRes labelRes: Int,
    amountKurus: Long,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = BalanceCalculator.formatKurusAsTurkishLira(amountKurus),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (amountKurus != 0L) FontWeight.SemiBold else FontWeight.Normal,
            color = if (amountKurus != 0L) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SummaryTopDebtorsCard(
    topDebtors: List<CustomerWithBalance>,
    groupNamesById: Map<Long, String>,
    onCustomerClick: (Long) -> Unit,
) {
    val semanticColors = VeresiyeTheme.semanticColors

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("summary_top_debtors_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Groups,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.summary_top_debtors_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (topDebtors.isEmpty()) {
                Text(
                    text = stringResource(R.string.summary_top_debtors_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                topDebtors.forEachIndexed { index, item ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    val groupName = item.customer.groupId?.let { groupNamesById[it] }
                    Surface(
                        onClick = { onCustomerClick(item.customer.id) },
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("summary_top_debtor_row_${item.customer.id}"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = semanticColors.debtContainer,
                                modifier = Modifier.size(28.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${index + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = semanticColors.debt,
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = item.customer.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (item.customer.accountType == AccountType.COMPANY &&
                                    !item.customer.companyTitle.isNullOrBlank()
                                ) {
                                    Text(
                                        text = item.customer.companyTitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (groupName != null) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.tertiaryContainer,
                                        ) {
                                            Text(
                                                text = groupName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            Text(
                                text = BalanceCalculator.formatKurusAsTurkishLira(item.balanceKurus),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = semanticColors.debt,
                            )

                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
