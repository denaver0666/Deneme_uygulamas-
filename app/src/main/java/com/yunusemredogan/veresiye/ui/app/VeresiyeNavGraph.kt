package com.yunusemredogan.veresiye.ui.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.yunusemredogan.veresiye.domain.repository.LedgerRepository
import com.yunusemredogan.veresiye.ui.customers.CustomerListScreen
import com.yunusemredogan.veresiye.ui.customers.CustomerListViewModel
import com.yunusemredogan.veresiye.ui.detail.CustomerDetailScreen
import com.yunusemredogan.veresiye.ui.detail.CustomerDetailViewModel

const val ROUTE_CUSTOMER_LIST = "customer_list"
const val ARG_CUSTOMER_ID = "customerId"
const val ROUTE_CUSTOMER_DETAIL = "customer_detail/{$ARG_CUSTOMER_ID}"

fun customerDetailRoute(customerId: Long): String = "customer_detail/$customerId"

@Composable
fun VeresiyeNavGraph(
    repository: LedgerRepository,
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = ROUTE_CUSTOMER_LIST,
    ) {
        composable(route = ROUTE_CUSTOMER_LIST) {
            val viewModel: CustomerListViewModel = viewModel(
                factory = CustomerListViewModel.provideFactory(repository),
            )
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            CustomerListScreen(
                uiState = uiState,
                onTabSelected = viewModel::onTabSelected,
                onSearchQueryChange = viewModel::onSearchQueryChange,
                onClearSearch = viewModel::onClearSearch,
                onOpenAddCustomer = viewModel::openAddCustomerDialog,
                onDismissAddCustomer = viewModel::dismissAddCustomerDialog,
                onAddCustomerNameChange = viewModel::onAddCustomerNameChange,
                onAddCustomerPhoneChange = viewModel::onAddCustomerPhoneChange,
                onSaveNewCustomer = { viewModel.saveNewCustomer() },
                onDismissDuplicateWarning = viewModel::dismissDuplicateWarning,
                onConfirmDuplicateAdd = viewModel::confirmDuplicateAddCustomer,
                onCustomerClick = { customerId ->
                    navController.navigate(customerDetailRoute(customerId)) {
                        launchSingleTop = true
                    }
                },
                onSnackbarShown = viewModel::clearSnackbarMessage,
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
                onNavigateBack = { navController.popBackStack() },
                onOpenAddDebt = viewModel::openAddDebtDialog,
                onOpenAddPayment = viewModel::openAddPaymentDialog,
                onOpenAddRefund = viewModel::openAddRefundDialog,
                onOpenCorrectEntry = viewModel::openCorrectEntryDialog,
                onOpenReversal = viewModel::openReversalDialog,
                onOpenEditCustomer = viewModel::openEditCustomerDialog,
                onRequestArchiveToggle = viewModel::requestArchiveToggle,
                onEntryTypeChange = viewModel::onEntryTypeChange,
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
                onDismissEditCustomerDialog = viewModel::dismissEditCustomerDialog,
                onSaveCustomerEdit = { viewModel.saveCustomerEdit() },
                onDismissDuplicateEditWarning = viewModel::dismissDuplicateEditWarning,
                onConfirmDuplicateEdit = viewModel::confirmDuplicateEditCustomer,
                onDismissArchiveDialog = viewModel::dismissArchiveDialog,
                onConfirmArchiveToggle = viewModel::confirmArchiveToggle,
                onSnackbarShown = viewModel::clearSnackbarMessage,
            )
        }
    }
}
