package com.yunusemredogan.veresiye.ui.customers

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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.ui.theme.VeresiyeTheme

@Composable
fun CustomerListScreen(
    uiState: CustomerListUiState,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onFilterChange: (Boolean) -> Unit,
    onOpenAddCustomer: () -> Unit,
    onDismissAddCustomer: () -> Unit,
    onAddCustomerNameChange: (String) -> Unit,
    onAddCustomerPhoneChange: (String) -> Unit,
    onSaveNewCustomer: () -> Unit,
    onCustomerClick: (Long) -> Unit,
    onSnackbarShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(uiState.snackbarMessageRes) {
        val messageRes = uiState.snackbarMessageRes ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(context.getString(messageRes))
        onSnackbarShown()
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("customer_list_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onOpenAddCustomer,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .heightIn(min = 56.dp)
                    .testTag("add_customer_fab"),
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.cd_add_customer),
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.action_add_customer),
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .testTag("customer_list"),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "summary_card") {
                    TotalReceivableHeroCard(
                        totalReceivableKurus = uiState.totalReceivableKurus,
                        activeCount = uiState.activeCount,
                        debtorCount = uiState.debtorCount,
                    )
                }

                item(key = "search_bar") {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        textStyle = MaterialTheme.typography.bodyLarge,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.search_customers_placeholder),
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.cd_search_icon),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        trailingIcon = if (uiState.searchQuery.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = onClearSearch,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("clear_search_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.cd_clear_search),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("customer_search_input"),
                    )
                }

                item(key = "filter_chips") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FilterChip(
                            selected = !uiState.showArchived,
                            onClick = { onFilterChange(false) },
                            label = {
                                Text(
                                    text = stringResource(R.string.filter_active_customers, uiState.activeCount),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("filter_active_chip"),
                        )

                        FilterChip(
                            selected = uiState.showArchived,
                            onClick = { onFilterChange(true) },
                            label = {
                                Text(
                                    text = stringResource(R.string.filter_archived_customers, uiState.archivedCount),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("filter_archived_chip"),
                        )
                    }
                }

                if (uiState.isLoaded && uiState.visibleCustomers.isEmpty()) {
                    item(key = "empty_state") {
                        EmptyCustomersCard(
                            hasSearchQuery = uiState.searchQuery.isNotBlank(),
                            showArchived = uiState.showArchived,
                        )
                    }
                } else {
                    items(
                        items = uiState.visibleCustomers,
                        key = { it.customer.id },
                    ) { item ->
                        CustomerListCard(
                            item = item,
                            onClick = { onCustomerClick(item.customer.id) },
                        )
                    }
                }
            }
        }
    }

    val dialogState = uiState.addDialog
    if (dialogState != null) {
        CustomerFormDialog(
            titleRes = R.string.dialog_add_customer_title,
            state = dialogState,
            onNameChange = onAddCustomerNameChange,
            onPhoneChange = onAddCustomerPhoneChange,
            onDismiss = onDismissAddCustomer,
            onSave = onSaveNewCustomer,
        )
    }
}

@Composable
private fun TotalReceivableHeroCard(
    totalReceivableKurus: Long,
    activeCount: Int,
    debtorCount: Int,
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
            .testTag("total_receivable_card"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
                            imageVector = Icons.Rounded.Book,
                            contentDescription = stringResource(R.string.cd_ledger_icon),
                            tint = semanticColors.onHeader,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        color = semanticColors.onHeader.copy(alpha = 0.92f),
                    )
                    Text(
                        text = stringResource(R.string.total_receivable_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = semanticColors.onHeader.copy(alpha = 0.78f),
                    )
                }
            }

            Text(
                text = BalanceCalculator.formatKurusAsTurkishLira(totalReceivableKurus),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = semanticColors.onHeader,
                modifier = Modifier.testTag("total_receivable_amount"),
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = semanticColors.onHeader.copy(alpha = 0.14f),
            ) {
                Text(
                    text = stringResource(
                        R.string.total_receivable_active_summary,
                        activeCount,
                        debtorCount,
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
private fun CustomerListCard(
    item: CustomerWithBalance,
    onClick: () -> Unit,
) {
    val semanticColors = VeresiyeTheme.semanticColors
    val balance = item.balanceKurus

    val badgeContainerColor = when {
        balance > 0L -> semanticColors.debtContainer
        balance < 0L -> semanticColors.collectionContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val badgeTextColor = when {
        balance > 0L -> semanticColors.debt
        balance < 0L -> semanticColors.collection
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusLabelRes = when {
        balance > 0L -> R.string.balance_label_debt
        balance < 0L -> R.string.balance_label_credit
        else -> R.string.balance_label_settled
    }

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customer_card_${item.customer.id}"),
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
                .heightIn(min = 76.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = if (item.customer.isArchived) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
                modifier = Modifier.size(46.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (item.customer.isArchived) {
                            Icons.Rounded.Inventory2
                        } else {
                            Icons.Rounded.Person
                        },
                        contentDescription = null,
                        tint = if (item.customer.isArchived) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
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
                        text = item.customer.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.customer.isArchived) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Text(
                                text = stringResource(R.string.badge_archived),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Phone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = item.customer.phone ?: stringResource(R.string.customer_phone_not_set),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = BalanceCalculator.formatKurusAsTurkishLira(balance),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = badgeTextColor,
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeContainerColor,
                ) {
                    Text(
                        text = stringResource(statusLabelRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeTextColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun EmptyCustomersCard(
    hasSearchQuery: Boolean,
    showArchived: Boolean,
) {
    val titleRes = when {
        hasSearchQuery -> R.string.empty_search_results_title
        showArchived -> R.string.empty_archived_customers_title
        else -> R.string.empty_active_customers_title
    }
    val descRes = when {
        hasSearchQuery -> R.string.empty_search_results_desc
        showArchived -> R.string.empty_archived_customers_desc
        else -> R.string.empty_active_customers_desc
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .testTag("empty_customers_card"),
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
                        imageVector = if (showArchived) Icons.Rounded.Inventory2 else Icons.Rounded.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(descRes),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
