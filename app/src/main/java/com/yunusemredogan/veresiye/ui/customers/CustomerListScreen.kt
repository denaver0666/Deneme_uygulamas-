package com.yunusemredogan.veresiye.ui.customers

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.yunusemredogan.veresiye.BuildConfig
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.backup.BackupReminderPolicy
import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.ui.backup.BackupRestoreUiState
import com.yunusemredogan.veresiye.ui.csv.CsvTransferUiState
import com.yunusemredogan.veresiye.ui.groups.GroupsBottomSheet
import com.yunusemredogan.veresiye.ui.lock.AppLockAndSettingsUiState
import com.yunusemredogan.veresiye.ui.lock.LocalAppLocked
import com.yunusemredogan.veresiye.ui.summary.SummaryTabContent
import com.yunusemredogan.veresiye.ui.theme.AppIcons
import com.yunusemredogan.veresiye.ui.theme.VeresiyeTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerListScreen(
    uiState: CustomerListUiState,
    settingsUiState: AppLockAndSettingsUiState,
    backupUiState: BackupRestoreUiState = BackupRestoreUiState(),
    csvUiState: CsvTransferUiState = CsvTransferUiState(),
    isActiveRoute: Boolean = true,
    onTabSelected: (MainTab) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onGroupFilterSelected: (Long?) -> Unit = {},
    onSelectGroupFilterFromSheet: (Long?) -> Unit = onGroupFilterSelected,
    onOpenGroupManagement: () -> Unit = {},
    onDismissGroupManagement: () -> Unit = {},
    onToggleGroupSheetNewGroup: () -> Unit = {},
    onNewGroupNameChange: (String) -> Unit = {},
    onAddGroup: () -> Unit = {},
    onStartRenameGroup: (CustomerGroup) -> Unit = {},
    onEditingGroupNameChange: (String) -> Unit = {},
    onConfirmRenameGroup: () -> Unit = {},
    onCancelRenameGroup: () -> Unit = {},
    onRequestDeleteGroup: (CustomerGroup) -> Unit = {},
    onConfirmDeleteGroup: () -> Unit = {},
    onCancelDeleteGroup: () -> Unit = {},
    onOpenOverdueList: () -> Unit = {},
    onOpenAddCustomer: () -> Unit,
    onDismissAddCustomer: () -> Unit,
    onAddCustomerNameChange: (String) -> Unit,
    onAddCustomerPhoneChange: (String) -> Unit,
    onAddCustomerAccountTypeChange: (AccountType) -> Unit = {},
    onAddCustomerCompanyTitleChange: (String) -> Unit = {},
    onAddCustomerTaxOfficeChange: (String) -> Unit = {},
    onAddCustomerTaxNumberChange: (String) -> Unit = {},
    onAddCustomerGroupSelected: (Long?) -> Unit = {},
    onToggleAddFormInlineNewGroup: () -> Unit = {},
    onAddFormInlineNewGroupNameChange: (String) -> Unit = {},
    onCreateInlineGroupInAddForm: () -> Unit = {},
    onSaveNewCustomer: () -> Unit,
    onDismissDuplicateWarning: () -> Unit,
    onConfirmDuplicateAdd: () -> Unit,
    onCustomerClick: (Long) -> Unit,
    onStartBackup: () -> Unit = {},
    onDismissBackupReminder: () -> Unit = {},
    onSnackbarShown: () -> Unit,
    onSettingsMessageShown: () -> Unit,
    onBackupMessageShown: () -> Unit = {},
    onCsvMessageShown: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onOpenPrivacyPolicy: () -> Unit = {},
    onOpenTermsOfUse: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val isAppLocked = LocalAppLocked.current

    LaunchedEffect(isAppLocked) {
        if (isAppLocked) {
            snackbarHostState.currentSnackbarData?.dismiss()
            if (drawerState.isOpen) {
                drawerState.snapTo(DrawerValue.Closed)
            }
        }
    }

    BackHandler(enabled = drawerState.isOpen && !isAppLocked) {
        coroutineScope.launch {
            drawerState.close()
        }
    }

    LaunchedEffect(uiState.snackbarMessageRes, isAppLocked, isActiveRoute) {
        if (isAppLocked || !isActiveRoute) return@LaunchedEffect
        val messageRes = uiState.snackbarMessageRes ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(context.getString(messageRes))
        onSnackbarShown()
    }

    LaunchedEffect(settingsUiState.settingsMessageRes, isAppLocked, isActiveRoute) {
        if (isAppLocked || !isActiveRoute) return@LaunchedEffect
        val messageRes = settingsUiState.settingsMessageRes ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(context.getString(messageRes))
        onSettingsMessageShown()
    }

    LaunchedEffect(backupUiState.statusMessageRes, isAppLocked, isActiveRoute) {
        if (isAppLocked || !isActiveRoute) return@LaunchedEffect
        val messageRes = backupUiState.statusMessageRes ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(context.getString(messageRes))
        onBackupMessageShown()
    }

    LaunchedEffect(csvUiState.statusMessage, isAppLocked, isActiveRoute) {
        if (isAppLocked || !isActiveRoute) return@LaunchedEffect
        val status = csvUiState.statusMessage ?: return@LaunchedEffect
        val formatted = if (status.argInt != null) {
            context.getString(status.messageRes, status.argInt)
        } else {
            context.getString(status.messageRes)
        }
        snackbarHostState.showSnackbar(formatted)
        onCsvMessageShown()
    }

    val topBarTitleRes = when (uiState.selectedTab) {
        MainTab.SUMMARY -> R.string.nav_tab_summary
        MainTab.CUSTOMERS -> R.string.nav_tab_customers
        MainTab.ARCHIVE -> R.string.nav_tab_archive
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !isAppLocked,
        drawerContent = {
            MainNavigationDrawerSheet(
                onOpenSettings = {
                    coroutineScope.launch {
                        drawerState.close()
                        onOpenSettings()
                    }
                },
                onOpenAbout = {
                    coroutineScope.launch {
                        drawerState.close()
                        onOpenAbout()
                    }
                },
                onOpenPrivacyPolicy = {
                    coroutineScope.launch {
                        drawerState.close()
                        onOpenPrivacyPolicy()
                    }
                },
                onOpenTermsOfUse = {
                    coroutineScope.launch {
                        drawerState.close()
                        onOpenTermsOfUse()
                    }
                },
            )
        },
        modifier = modifier.fillMaxSize(),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 600.dp

            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("customer_list_screen"),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        navigationIcon = {
                            IconButton(
                                onClick = {
                                    if (!isAppLocked) {
                                        coroutineScope.launch {
                                            drawerState.open()
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("main_menu_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Menu,
                                    contentDescription = stringResource(R.string.cd_open_menu),
                                )
                            }
                        },
                        title = {
                            Text(
                                text = stringResource(topBarTitleRes),
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("main_top_bar_title"),
                            )
                        },
                    )
                },
                snackbarHost = {
                    if (!isAppLocked) {
                        SnackbarHost(hostState = snackbarHostState)
                    }
                },
                bottomBar = {
                    if (!useNavigationRail) {
                        MainBottomNavigationBar(
                            selectedTab = uiState.selectedTab,
                            onTabSelected = onTabSelected,
                        )
                    }
                },
                floatingActionButton = {
                    if (uiState.selectedTab == MainTab.CUSTOMERS) {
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
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (useNavigationRail) {
                        MainNavigationRail(
                            selectedTab = uiState.selectedTab,
                            onTabSelected = onTabSelected,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        when (uiState.selectedTab) {
                            MainTab.SUMMARY -> {
                                SummaryTabContent(
                                    snapshot = uiState.summarySnapshot,
                                    groupNamesById = uiState.groupNamesById,
                                    isLoaded = uiState.isLoaded,
                                    onOpenOverdueList = onOpenOverdueList,
                                    onCustomerClick = onCustomerClick,
                                )
                            }
                            MainTab.CUSTOMERS, MainTab.ARCHIVE -> {
                                CustomerDirectoryContent(
                                    uiState = uiState,
                                    lastBackupAtMillis = settingsUiState.lastBackupAtMillis,
                                    isBackupBusy = backupUiState.isBusy,
                                    onSearchQueryChange = onSearchQueryChange,
                                    onClearSearch = onClearSearch,
                                    onGroupFilterSelected = onGroupFilterSelected,
                                    onOpenGroupManagement = onOpenGroupManagement,
                                    onCustomerClick = onCustomerClick,
                                    onStartBackup = onStartBackup,
                                    onDismissBackupReminder = onDismissBackupReminder,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val dialogState = uiState.addDialog
    if (!isAppLocked && dialogState != null) {
        CustomerFormDialog(
            titleRes = R.string.dialog_add_customer_title,
            state = dialogState,
            onNameChange = onAddCustomerNameChange,
            onPhoneChange = onAddCustomerPhoneChange,
            onAccountTypeChange = onAddCustomerAccountTypeChange,
            onCompanyTitleChange = onAddCustomerCompanyTitleChange,
            onTaxOfficeChange = onAddCustomerTaxOfficeChange,
            onTaxNumberChange = onAddCustomerTaxNumberChange,
            groups = uiState.groups,
            onGroupSelected = onAddCustomerGroupSelected,
            onToggleInlineNewGroup = onToggleAddFormInlineNewGroup,
            onInlineNewGroupNameChange = onAddFormInlineNewGroupNameChange,
            onCreateInlineNewGroup = onCreateInlineGroupInAddForm,
            onDismiss = onDismissAddCustomer,
            onSave = onSaveNewCustomer,
        )
    }

    val duplicateWarning = uiState.duplicateWarning
    if (!isAppLocked && duplicateWarning != null) {
        DuplicateCustomerWarningDialog(
            state = duplicateWarning,
            onDismiss = onDismissDuplicateWarning,
            onConfirmProceed = onConfirmDuplicateAdd,
        )
    }

    val groupManagementDialog = uiState.groupManagementDialog
    if (!isAppLocked && groupManagementDialog != null) {
        GroupsBottomSheet(
            groups = uiState.groups,
            selectedGroupId = uiState.selectedGroupId,
            state = groupManagementDialog,
            onSelectGroupFilter = { groupId -> onSelectGroupFilterFromSheet(groupId) },
            onToggleNewGroupInput = onToggleGroupSheetNewGroup,
            onNewGroupNameChange = onNewGroupNameChange,
            onAddGroup = onAddGroup,
            onStartRenameGroup = onStartRenameGroup,
            onEditingGroupNameChange = onEditingGroupNameChange,
            onConfirmRenameGroup = onConfirmRenameGroup,
            onCancelRenameGroup = onCancelRenameGroup,
            onRequestDeleteGroup = onRequestDeleteGroup,
            onConfirmDeleteGroup = onConfirmDeleteGroup,
            onCancelDeleteGroup = onCancelDeleteGroup,
            onDismiss = onDismissGroupManagement,
        )
    }
}

@Composable
private fun MainNavigationDrawerSheet(
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onOpenTermsOfUse: () -> Unit,
) {
    ModalDrawerSheet(
        modifier = Modifier
            .widthIn(max = 320.dp)
            .testTag("main_navigation_drawer"),
        drawerContainerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.about_version_label, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            NavigationDrawerItem(
                label = {
                    Text(
                        text = stringResource(R.string.nav_tab_settings),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                selected = false,
                onClick = onOpenSettings,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null,
                    )
                },
                modifier = Modifier
                    .padding(NavigationDrawerItemDefaults.ItemPadding)
                    .heightIn(min = 52.dp)
                    .testTag("drawer_item_settings"),
            )

            NavigationDrawerItem(
                label = {
                    Text(
                        text = stringResource(R.string.nav_tab_about),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                selected = false,
                onClick = onOpenAbout,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                    )
                },
                modifier = Modifier
                    .padding(NavigationDrawerItemDefaults.ItemPadding)
                    .heightIn(min = 52.dp)
                    .testTag("drawer_item_about"),
            )

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            Text(
                text = stringResource(R.string.drawer_section_legal),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )

            NavigationDrawerItem(
                label = {
                    Text(
                        text = stringResource(R.string.about_privacy_policy_button),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                selected = false,
                onClick = onOpenPrivacyPolicy,
                icon = {
                    Icon(
                        imageVector = AppIcons.PrivacyTip,
                        contentDescription = null,
                    )
                },
                modifier = Modifier
                    .padding(NavigationDrawerItemDefaults.ItemPadding)
                    .heightIn(min = 52.dp)
                    .testTag("drawer_item_privacy_policy"),
            )

            NavigationDrawerItem(
                label = {
                    Text(
                        text = stringResource(R.string.about_terms_of_use_button),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                selected = false,
                onClick = onOpenTermsOfUse,
                icon = {
                    Icon(
                        imageVector = AppIcons.Gavel,
                        contentDescription = null,
                    )
                },
                modifier = Modifier
                    .padding(NavigationDrawerItemDefaults.ItemPadding)
                    .heightIn(min = 52.dp)
                    .testTag("drawer_item_terms_of_use"),
            )
        }
    }
}

@Composable
private fun MainBottomNavigationBar(
    selectedTab: MainTab,
    onTabSelected: (MainTab) -> Unit,
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("main_bottom_nav"),
    ) {
        NavigationBarItem(
            selected = selectedTab == MainTab.SUMMARY,
            onClick = { onTabSelected(MainTab.SUMMARY) },
            icon = {
                Icon(
                    imageVector = AppIcons.Assessment,
                    contentDescription = null,
                )
            },
            label = {
                Text(
                    text = stringResource(R.string.nav_tab_summary),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            modifier = Modifier.testTag("nav_item_summary"),
        )
        NavigationBarItem(
            selected = selectedTab == MainTab.CUSTOMERS,
            onClick = { onTabSelected(MainTab.CUSTOMERS) },
            icon = {
                Icon(
                    imageVector = AppIcons.People,
                    contentDescription = null,
                )
            },
            label = {
                Text(
                    text = stringResource(R.string.nav_tab_customers),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            modifier = Modifier.testTag("nav_item_customers"),
        )
        NavigationBarItem(
            selected = selectedTab == MainTab.ARCHIVE,
            onClick = { onTabSelected(MainTab.ARCHIVE) },
            icon = {
                Icon(
                    imageVector = AppIcons.Inventory2,
                    contentDescription = null,
                )
            },
            label = {
                Text(
                    text = stringResource(R.string.nav_tab_archive),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            modifier = Modifier.testTag("nav_item_archive"),
        )
    }
}

@Composable
private fun MainNavigationRail(
    selectedTab: MainTab,
    onTabSelected: (MainTab) -> Unit,
) {
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("main_nav_rail"),
    ) {
        NavigationRailItem(
            selected = selectedTab == MainTab.SUMMARY,
            onClick = { onTabSelected(MainTab.SUMMARY) },
            icon = {
                Icon(
                    imageVector = AppIcons.Assessment,
                    contentDescription = null,
                )
            },
            label = {
                Text(
                    text = stringResource(R.string.nav_tab_summary),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            modifier = Modifier.testTag("nav_item_summary"),
        )
        NavigationRailItem(
            selected = selectedTab == MainTab.CUSTOMERS,
            onClick = { onTabSelected(MainTab.CUSTOMERS) },
            icon = {
                Icon(
                    imageVector = AppIcons.People,
                    contentDescription = null,
                )
            },
            label = {
                Text(
                    text = stringResource(R.string.nav_tab_customers),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            modifier = Modifier.testTag("nav_item_customers"),
        )
        NavigationRailItem(
            selected = selectedTab == MainTab.ARCHIVE,
            onClick = { onTabSelected(MainTab.ARCHIVE) },
            icon = {
                Icon(
                    imageVector = AppIcons.Inventory2,
                    contentDescription = null,
                )
            },
            label = {
                Text(
                    text = stringResource(R.string.nav_tab_archive),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            modifier = Modifier.testTag("nav_item_archive"),
        )
    }
}

@Composable
private fun CustomerDirectoryContent(
    uiState: CustomerListUiState,
    lastBackupAtMillis: Long?,
    isBackupBusy: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onGroupFilterSelected: (Long?) -> Unit,
    onOpenGroupManagement: () -> Unit,
    onCustomerClick: (Long) -> Unit,
    onStartBackup: () -> Unit,
    onDismissBackupReminder: () -> Unit,
) {
    val isArchiveTab = uiState.selectedTab == MainTab.ARCHIVE
    val showBackupReminder = remember(
        isArchiveTab,
        uiState.isLoaded,
        uiState.hasAnyRecords,
        uiState.earliestCustomerCreatedAtMillis,
        uiState.isBackupReminderDismissed,
        lastBackupAtMillis,
    ) {
        !isArchiveTab &&
            uiState.isLoaded &&
            !uiState.isBackupReminderDismissed &&
            BackupReminderPolicy.shouldRemindBackup(
                hasAnyRecords = uiState.hasAnyRecords,
                earliestCustomerCreatedAtMillis = uiState.earliestCustomerCreatedAtMillis,
                lastBackupAtMillis = lastBackupAtMillis,
                nowMillis = System.currentTimeMillis(),
            )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("customer_list"),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = if (isArchiveTab) 24.dp else 120.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header_card") {
            if (isArchiveTab) {
                ArchiveHeaderCard(archivedCount = uiState.archivedCount)
            } else {
                TotalReceivableHeroCard(
                    totalReceivableKurus = uiState.totalReceivableKurus,
                    activeCount = uiState.activeCount,
                    debtorCount = uiState.debtorCount,
                )
            }
        }

        if (showBackupReminder) {
            item(key = "backup_reminder_card") {
                BackupReminderCard(
                    lastBackupAtMillis = lastBackupAtMillis,
                    isBackupBusy = isBackupBusy,
                    onBackupClick = onStartBackup,
                    onDismissClick = onDismissBackupReminder,
                )
            }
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

        if (!isArchiveTab) {
            item(key = "group_filter_row") {
                val activeGroupName = uiState.selectedGroupId?.let { uiState.groupNamesById[it] }
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_group_filter_row"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    item(key = "filter_all") {
                        FilterChip(
                            selected = uiState.selectedGroupId == null,
                            onClick = { onGroupFilterSelected(null) },
                            label = { Text(stringResource(R.string.group_filter_all)) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("group_filter_all_chip"),
                        )
                    }
                    item(key = "groups_button") {
                        AssistChip(
                            onClick = onOpenGroupManagement,
                            leadingIcon = {
                                Icon(
                                    imageVector = AppIcons.Label,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            label = { Text(stringResource(R.string.action_groups)) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("groups_sheet_open_chip"),
                        )
                    }
                    if (activeGroupName != null) {
                        item(key = "active_group_filter") {
                            InputChip(
                                selected = true,
                                onClick = { onGroupFilterSelected(null) },
                                label = {
                                    Text(
                                        text = stringResource(R.string.group_active_filter_chip, activeGroupName),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.cd_clear_group_filter),
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("active_group_filter_chip"),
                            )
                        }
                    }
                }
            }
        }

        if (uiState.isLoaded && uiState.visibleCustomers.isEmpty()) {
            item(key = "empty_state") {
                EmptyCustomersCard(
                    hasSearchQuery = uiState.searchQuery.isNotBlank(),
                    hasGroupFilter = !isArchiveTab && uiState.selectedGroupId != null,
                    showArchived = isArchiveTab,
                )
            }
        } else {
            items(
                items = uiState.visibleCustomers,
                key = { it.customer.id },
            ) { item ->
                CustomerListCard(
                    item = item,
                    groupName = item.customer.groupId?.let { uiState.groupNamesById[it] },
                    onClick = { onCustomerClick(item.customer.id) },
                )
            }
        }
    }
}

@Composable
private fun BackupReminderCard(
    lastBackupAtMillis: Long?,
    isBackupBusy: Boolean,
    onBackupClick: () -> Unit,
    onDismissClick: () -> Unit,
) {
    val semanticColors = VeresiyeTheme.semanticColors
    val formattedLastBackup = remember(lastBackupAtMillis) {
        lastBackupAtMillis?.let { BackupReminderPolicy.formatLocalDateTimeTurkish(it) }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("backup_reminder_card"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = semanticColors.warningContainer,
        ),
        border = BorderStroke(1.dp, semanticColors.warning.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Backup,
                    contentDescription = stringResource(R.string.cd_backup_icon),
                    tint = semanticColors.warning,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.backup_reminder_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = semanticColors.onWarningContainer,
                )
            }

            Text(
                text = if (formattedLastBackup != null) {
                    stringResource(R.string.backup_reminder_overdue_desc, formattedLastBackup)
                } else {
                    stringResource(R.string.backup_reminder_never_desc)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = semanticColors.onWarningContainer,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDismissClick,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("backup_reminder_dismiss_button"),
                ) {
                    Text(stringResource(R.string.action_backup_reminder_later))
                }
                Button(
                    onClick = onBackupClick,
                    enabled = !isBackupBusy,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("backup_reminder_action_button"),
                ) {
                    Text(stringResource(R.string.action_backup_now))
                }
            }
        }
    }
}

@Composable
private fun ArchiveHeaderCard(
    archivedCount: Int,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("archive_header_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(46.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AppIcons.Inventory2,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.archive_header_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.archive_header_summary, archivedCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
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
                            imageVector = AppIcons.Book,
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

internal const val CUSTOMER_CARD_NAME_MAX_LINES = 2

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CustomerListCard(
    item: CustomerWithBalance,
    groupName: String? = null,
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 76.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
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
                            imageVector = when {
                                item.customer.isArchived -> AppIcons.Inventory2
                                item.customer.accountType == AccountType.COMPANY -> AppIcons.Business
                                else -> Icons.Rounded.Person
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
                    Text(
                        text = item.customer.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = CUSTOMER_CARD_NAME_MAX_LINES,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_card_name_${item.customer.id}"),
                    )

                    if (item.customer.accountType == AccountType.COMPANY && !item.customer.companyTitle.isNullOrBlank()) {
                        Text(
                            text = item.customer.companyTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("customer_card_company_title_${item.customer.id}"),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Phone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(14.dp),
                        )
                        Text(
                            text = item.customer.phone ?: stringResource(R.string.customer_phone_not_set),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("customer_card_phone_${item.customer.id}"),
                        )
                    }
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(22.dp),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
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
                    if (item.customer.accountType == AccountType.COMPANY) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.testTag("customer_card_company_badge_${item.customer.id}"),
                        ) {
                            Text(
                                text = stringResource(R.string.badge_company),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            )
                        }
                    }
                    if (groupName != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.testTag("customer_card_group_badge_${item.customer.id}"),
                        ) {
                            Text(
                                text = groupName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            )
                        }
                    }
                    if (item.customer.isArchived) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Text(
                                text = stringResource(R.string.badge_archived),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            )
                        }
                    }
                }

                Text(
                    text = BalanceCalculator.formatKurusAsTurkishLira(balance),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = badgeTextColor,
                    modifier = Modifier.testTag("customer_card_balance_${item.customer.id}"),
                )
            }
        }
    }
}

@Composable
private fun EmptyCustomersCard(
    hasSearchQuery: Boolean,
    hasGroupFilter: Boolean,
    showArchived: Boolean,
) {
    val titleRes = when {
        hasSearchQuery -> R.string.empty_search_results_title
        hasGroupFilter -> R.string.empty_group_filter_title
        showArchived -> R.string.empty_archived_customers_title
        else -> R.string.empty_active_customers_title
    }
    val descRes = when {
        hasSearchQuery -> R.string.empty_search_results_desc
        hasGroupFilter -> R.string.empty_group_filter_desc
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
                        imageVector = if (showArchived) AppIcons.Inventory2 else Icons.Rounded.Person,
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
