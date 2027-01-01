package com.yunusemredogan.veresiye.ui.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.yunusemredogan.veresiye.domain.repository.LedgerRepository
import com.yunusemredogan.veresiye.ui.backup.BackupRestoreUiState
import com.yunusemredogan.veresiye.ui.csv.CsvTransferUiState
import com.yunusemredogan.veresiye.ui.customers.AboutScreen
import com.yunusemredogan.veresiye.ui.customers.CustomerListScreen
import com.yunusemredogan.veresiye.ui.customers.CustomerListViewModel
import com.yunusemredogan.veresiye.ui.detail.CustomerDetailScreen
import com.yunusemredogan.veresiye.ui.detail.CustomerDetailViewModel
import com.yunusemredogan.veresiye.ui.legal.LegalDocumentScreen
import com.yunusemredogan.veresiye.ui.legal.LegalDocumentType
import com.yunusemredogan.veresiye.ui.lock.AppLockAndSettingsUiState
import com.yunusemredogan.veresiye.ui.lock.AppLockScreen
import com.yunusemredogan.veresiye.ui.lock.LocalAppLocked
import com.yunusemredogan.veresiye.ui.settings.SettingsScreen
import com.yunusemredogan.veresiye.ui.summary.OverdueCustomersScreen
import com.yunusemredogan.veresiye.ui.summary.OverdueCustomersViewModel

const val ROUTE_CUSTOMER_LIST = "customer_list"
const val ROUTE_OVERDUE_LIST = "overdue_list"
const val ARG_CUSTOMER_ID = "customerId"
const val ROUTE_CUSTOMER_DETAIL = "customer_detail/{$ARG_CUSTOMER_ID}"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_ABOUT = "about"
const val ROUTE_PRIVACY_POLICY = "privacy_policy"
const val ROUTE_TERMS_OF_USE = "terms_of_use"

fun customerDetailRoute(customerId: Long): String = "customer_detail/$customerId"

/**
 * Uygulama kilitliyken tüm içeriği, ayrı pencereli diyalogları (AlertDialog, DatePickerDialog)
 * ve snackbar mesajlarını ekrandan, dokunmadan ve erişilebilirlik ağacından tamamen kaldırır;
 * kilit açıldığında gezinme yığınını ve yarım kalan form bilgilerini aynen geri getirir.
 */
@Composable
fun VeresiyeLockContainer(
    lockUiState: AppLockAndSettingsUiState,
    onRequestUnlock: () -> Unit,
    onOpenDeviceSecuritySettings: () -> Unit,
    onDisableLockAsRecovery: () -> Unit,
    content: @Composable () -> Unit,
) {
    val isLocked = lockUiState.isLocked

    CompositionLocalProvider(LocalAppLocked provides isLocked) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = if (isLocked) {
                    Modifier
                        .fillMaxSize()
                        .clearAndSetSemantics {}
                        .layout { _, _ -> layout(0, 0) {} }
                } else {
                    Modifier.fillMaxSize()
                },
            ) {
                content()
            }

            if (isLocked) {
                AppLockScreen(
                    uiState = lockUiState,
                    onRequestUnlock = onRequestUnlock,
                    onOpenDeviceSecuritySettings = onOpenDeviceSecuritySettings,
                    onDisableLockAsRecovery = onDisableLockAsRecovery,
                )
            }
        }
    }
}

@Composable
fun VeresiyeNavGraph(
    repository: LedgerRepository,
    settingsUiState: AppLockAndSettingsUiState = AppLockAndSettingsUiState(isSettingsLoaded = true),
    backupUiState: BackupRestoreUiState = BackupRestoreUiState(),
    csvUiState: CsvTransferUiState = CsvTransferUiState(),
    onRequestAppLockToggle: (Boolean) -> Unit = {},
    onRequestAllowScreenshotsToggle: (Boolean) -> Unit = {},
    onDueNotificationsToggle: (Boolean) -> Unit = {},
    onNotificationPermissionDenied: () -> Unit = {},
    onSaveBusinessName: (String) -> Unit = {},
    onStartBackup: () -> Unit = {},
    onStartRestore: () -> Unit = {},
    onExportCustomersCsv: () -> Unit = {},
    onExportEntriesCsv: () -> Unit = {},
    onStartCsvImport: () -> Unit = {},
    onDownloadCsvTemplate: () -> Unit = {},
    onSettingsMessageShown: () -> Unit = {},
    onBackupMessageShown: () -> Unit = {},
    onCsvMessageShown: () -> Unit = {},
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = ROUTE_CUSTOMER_LIST,
    ) {
        composable(route = ROUTE_CUSTOMER_LIST) { backStackEntry ->
            val viewModel: CustomerListViewModel = viewModel(
                factory = CustomerListViewModel.provideFactory(repository),
            )
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val lifecycleState by backStackEntry.lifecycle.currentStateFlow.collectAsStateWithLifecycle()

            CustomerListScreen(
                uiState = uiState,
                settingsUiState = settingsUiState,
                backupUiState = backupUiState,
                csvUiState = csvUiState,
                isActiveRoute = lifecycleState.isAtLeast(Lifecycle.State.RESUMED),
                onTabSelected = viewModel::onTabSelected,
                onSearchQueryChange = viewModel::onSearchQueryChange,
                onClearSearch = viewModel::onClearSearch,
                onGroupFilterSelected = viewModel::onGroupFilterSelected,
                onSelectGroupFilterFromSheet = viewModel::selectGroupFilterFromSheet,
                onOpenGroupManagement = viewModel::openGroupManagementDialog,
                onDismissGroupManagement = viewModel::dismissGroupManagementDialog,
                onToggleGroupSheetNewGroup = viewModel::toggleGroupSheetNewGroupInput,
                onNewGroupNameChange = viewModel::onNewGroupNameChange,
                onAddGroup = viewModel::addGroupFromManagement,
                onStartRenameGroup = viewModel::startRenameGroup,
                onEditingGroupNameChange = viewModel::onEditingGroupNameChange,
                onConfirmRenameGroup = viewModel::confirmRenameGroup,
                onCancelRenameGroup = viewModel::cancelRenameGroup,
                onRequestDeleteGroup = viewModel::requestDeleteGroup,
                onConfirmDeleteGroup = viewModel::confirmDeleteGroup,
                onCancelDeleteGroup = viewModel::cancelDeleteGroup,
                onOpenOverdueList = {
                    navController.navigate(ROUTE_OVERDUE_LIST) {
                        launchSingleTop = true
                    }
                },
                onOpenAddCustomer = viewModel::openAddCustomerDialog,
                onDismissAddCustomer = viewModel::dismissAddCustomerDialog,
                onAddCustomerNameChange = viewModel::onAddCustomerNameChange,
                onAddCustomerPhoneChange = viewModel::onAddCustomerPhoneChange,
                onAddCustomerAccountTypeChange = viewModel::onAddCustomerAccountTypeChange,
                onAddCustomerCompanyTitleChange = viewModel::onAddCustomerCompanyTitleChange,
                onAddCustomerTaxOfficeChange = viewModel::onAddCustomerTaxOfficeChange,
                onAddCustomerTaxNumberChange = viewModel::onAddCustomerTaxNumberChange,
                onAddCustomerGroupSelected = viewModel::onAddCustomerGroupSelected,
                onToggleAddFormInlineNewGroup = viewModel::onToggleAddFormInlineNewGroup,
                onAddFormInlineNewGroupNameChange = viewModel::onAddFormInlineNewGroupNameChange,
                onCreateInlineGroupInAddForm = viewModel::onCreateInlineGroupInAddForm,
                onSaveNewCustomer = { viewModel.saveNewCustomer() },
                onDismissDuplicateWarning = viewModel::dismissDuplicateWarning,
                onConfirmDuplicateAdd = viewModel::confirmDuplicateAddCustomer,
                onCustomerClick = { customerId ->
                    navController.navigate(customerDetailRoute(customerId)) {
                        launchSingleTop = true
                    }
                },
                onStartBackup = onStartBackup,
                onDismissBackupReminder = viewModel::dismissBackupReminder,
                onSnackbarShown = viewModel::clearSnackbarMessage,
                onSettingsMessageShown = onSettingsMessageShown,
                onBackupMessageShown = onBackupMessageShown,
                onCsvMessageShown = onCsvMessageShown,
                onOpenSettings = {
                    navController.navigate(ROUTE_SETTINGS) {
                        launchSingleTop = true
                    }
                },
                onOpenAbout = {
                    navController.navigate(ROUTE_ABOUT) {
                        launchSingleTop = true
                    }
                },
                onOpenPrivacyPolicy = {
                    navController.navigate(ROUTE_PRIVACY_POLICY) {
                        launchSingleTop = true
                    }
                },
                onOpenTermsOfUse = {
                    navController.navigate(ROUTE_TERMS_OF_USE) {
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(route = ROUTE_SETTINGS) { backStackEntry ->
            val lifecycleState by backStackEntry.lifecycle.currentStateFlow.collectAsStateWithLifecycle()

            SettingsScreen(
                uiState = settingsUiState,
                backupUiState = backupUiState,
                csvUiState = csvUiState,
                isActiveRoute = lifecycleState.isAtLeast(Lifecycle.State.RESUMED),
                onNavigateBack = { navController.popBackStack() },
                onRequestAppLockToggle = onRequestAppLockToggle,
                onRequestAllowScreenshotsToggle = onRequestAllowScreenshotsToggle,
                onDueNotificationsToggle = onDueNotificationsToggle,
                onNotificationPermissionDenied = onNotificationPermissionDenied,
                onSaveBusinessName = onSaveBusinessName,
                onStartBackup = onStartBackup,
                onStartRestore = onStartRestore,
                onExportCustomersCsv = onExportCustomersCsv,
                onExportEntriesCsv = onExportEntriesCsv,
                onStartCsvImport = onStartCsvImport,
                onDownloadCsvTemplate = onDownloadCsvTemplate,
                onSettingsMessageShown = onSettingsMessageShown,
                onBackupMessageShown = onBackupMessageShown,
                onCsvMessageShown = onCsvMessageShown,
            )
        }

        composable(route = ROUTE_ABOUT) {
            AboutScreen(
                onNavigateBack = { navController.popBackStack() },
                onOpenPrivacyPolicy = {
                    navController.navigate(ROUTE_PRIVACY_POLICY) {
                        launchSingleTop = true
                    }
                },
                onOpenTermsOfUse = {
                    navController.navigate(ROUTE_TERMS_OF_USE) {
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(route = ROUTE_OVERDUE_LIST) {
            val viewModel: OverdueCustomersViewModel = viewModel(
                factory = OverdueCustomersViewModel.provideFactory(repository),
            )
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            OverdueCustomersScreen(
                uiState = uiState,
                onNavigateBack = { navController.popBackStack() },
                onCustomerClick = { customerId ->
                    navController.navigate(customerDetailRoute(customerId)) {
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(
            route = ROUTE_CUSTOMER_DETAIL,
            arguments = listOf(
                navArgument(ARG_CUSTOMER_ID) {
                    type = NavType.LongType
                },
            ),
        ) { backStackEntry ->
            val customerId = backStackEntry.arguments?.getLong(ARG_CUSTOMER_ID) ?: -1L
            val viewModel: CustomerDetailViewModel = viewModel(
                factory = CustomerDetailViewModel.provideFactory(
                    repository = repository,
                    customerId = customerId,
                ),
            )
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            CustomerDetailScreen(
                uiState = uiState,
                todayUtcMidnightMillis = viewModel.currentTodayUtcMidnightMillis(),
                businessName = settingsUiState.businessName,
                onNavigateBack = { navController.popBackStack() },
                onOpenAddDebt = viewModel::openAddDebtDialog,
                onOpenAddPayment = viewModel::openAddPaymentDialog,
                onOpenAddRefund = viewModel::openAddRefundDialog,
                onOpenCorrectEntry = viewModel::openCorrectEntryDialog,
                onOpenReversal = viewModel::openReversalDialog,
                onOpenEditCustomer = viewModel::openEditCustomerDialog,
                onRequestArchiveToggle = viewModel::requestArchiveToggle,
                onEntryTypeChange = viewModel::onEntryTypeChange,
                onPaymentMethodChange = viewModel::onPaymentMethodChange,
                onAmountChange = viewModel::onAmountInputChange,
                onNoteChange = viewModel::onNoteInputChange,
                onCorrectionReasonChange = viewModel::onCorrectionReasonChange,
                onOpenEntryDatePicker = viewModel::openEntryDatePicker,
                onDismissEntryDatePicker = viewModel::dismissEntryDatePicker,
                onEntryDateSelected = viewModel::onEntryDateSelected,
                onOpenDueDatePicker = viewModel::openDueDatePicker,
                onDismissDueDatePicker = viewModel::dismissDueDatePicker,
                onDueDateSelected = viewModel::onDueDateSelected,
                onClearDueDate = viewModel::clearDueDate,
                onDismissEntryDialog = viewModel::dismissEntryDialog,
                onSaveEntry = viewModel::saveEntry,
                onOverpaymentKeepCredit = viewModel::confirmOverpaymentKeepCredit,
                onOverpaymentReturnChange = viewModel::confirmOverpaymentReturnChange,
                onOverpaymentCancelToEdit = viewModel::dismissOverpaymentDialog,
                onReversalReasonChange = viewModel::onReversalReasonChange,
                onDismissReversalDialog = viewModel::dismissReversalDialog,
                onConfirmReversal = viewModel::confirmReversal,
                onEditCustomerNameChange = viewModel::onEditCustomerNameChange,
                onEditCustomerPhoneChange = viewModel::onEditCustomerPhoneChange,
                onEditCustomerAccountTypeChange = viewModel::onEditCustomerAccountTypeChange,
                onEditCustomerCompanyTitleChange = viewModel::onEditCustomerCompanyTitleChange,
                onEditCustomerTaxOfficeChange = viewModel::onEditCustomerTaxOfficeChange,
                onEditCustomerTaxNumberChange = viewModel::onEditCustomerTaxNumberChange,
                onEditCustomerGroupSelected = viewModel::onEditCustomerGroupSelected,
                onToggleEditFormInlineNewGroup = viewModel::onToggleEditFormInlineNewGroup,
                onEditFormInlineNewGroupNameChange = viewModel::onEditFormInlineNewGroupNameChange,
                onCreateInlineGroupInEditForm = viewModel::onCreateInlineGroupInEditForm,
                onDismissEditCustomerDialog = viewModel::dismissEditCustomerDialog,
                onSaveCustomerEdit = { viewModel.saveCustomerEdit() },
                onDismissDuplicateEditWarning = viewModel::dismissDuplicateEditWarning,
                onConfirmDuplicateEdit = viewModel::confirmDuplicateEditCustomer,
                onDismissArchiveDialog = viewModel::dismissArchiveDialog,
                onConfirmArchiveToggle = viewModel::confirmArchiveToggle,
                onOpenStatementDialog = viewModel::openStatementDialog,
                onDismissStatementDialog = viewModel::dismissStatementDialog,
                onStatementPeriodTypeSelected = viewModel::onStatementPeriodTypeSelected,
                onOpenStatementStartDatePicker = viewModel::openStatementStartDatePicker,
                onDismissStatementStartDatePicker = viewModel::dismissStatementStartDatePicker,
                onStatementStartDateSelected = viewModel::onStatementStartDateSelected,
                onOpenStatementEndDatePicker = viewModel::openStatementEndDatePicker,
                onDismissStatementEndDatePicker = viewModel::dismissStatementEndDatePicker,
                onStatementEndDateSelected = viewModel::onStatementEndDateSelected,
                onStatementError = viewModel::showStatementError,
                onOpenGroupPicker = viewModel::openGroupPicker,
                onDismissGroupPicker = viewModel::dismissGroupPicker,
                onAssignCustomerGroup = viewModel::assignCustomerGroup,
                onToggleGroupPickerInlineNewGroup = viewModel::onToggleGroupPickerInlineNewGroup,
                onGroupPickerInlineNewGroupNameChange = viewModel::onGroupPickerInlineNewGroupNameChange,
                onCreateAndAssignGroupFromPicker = viewModel::createAndAssignGroupFromPicker,
                onSnackbarShown = viewModel::clearSnackbarMessage,
            )
        }

        composable(route = ROUTE_PRIVACY_POLICY) {
            LegalDocumentScreen(
                documentType = LegalDocumentType.PRIVACY_POLICY,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(route = ROUTE_TERMS_OF_USE) {
            LegalDocumentScreen(
                documentType = LegalDocumentType.TERMS_OF_USE,
                onNavigateBack = { navController.popBackStack() },
            )
        }
    }
}
