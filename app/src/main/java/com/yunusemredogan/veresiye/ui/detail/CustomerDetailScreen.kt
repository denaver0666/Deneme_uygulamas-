package com.yunusemredogan.veresiye.ui.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.CurrencyLira
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.data.statement.StatementActionResult
import com.yunusemredogan.veresiye.data.statement.StatementShareAndPrintManager
import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
import com.yunusemredogan.veresiye.domain.logic.RefundEntryRules
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.PaymentMethod
import com.yunusemredogan.veresiye.domain.statement.StatementCalculator
import com.yunusemredogan.veresiye.domain.statement.StatementPeriodType
import com.yunusemredogan.veresiye.ui.customers.CustomerFormDialog
import com.yunusemredogan.veresiye.ui.customers.DuplicateCustomerWarningDialog
import com.yunusemredogan.veresiye.ui.lock.LocalAppLocked
import com.yunusemredogan.veresiye.ui.theme.VeresiyeTheme
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerDetailScreen(
    uiState: CustomerDetailUiState,
    todayUtcMidnightMillis: Long,
    businessName: String = "",
    onNavigateBack: () -> Unit,
    onOpenAddDebt: () -> Unit,
    onOpenAddPayment: () -> Unit,
    onOpenAddRefund: () -> Unit,
    onOpenCorrectEntry: (LedgerEntry) -> Unit,
    onOpenReversal: (LedgerEntry) -> Unit,
    onOpenEditCustomer: () -> Unit,
    onRequestArchiveToggle: () -> Unit,
    onEntryTypeChange: (LedgerEntryType) -> Unit,
    onPaymentMethodChange: (PaymentMethod) -> Unit = {},
    onAmountChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onCorrectionReasonChange: (String) -> Unit,
    onOpenEntryDatePicker: () -> Unit,
    onDismissEntryDatePicker: () -> Unit,
    onEntryDateSelected: (Long) -> Unit,
    onOpenDueDatePicker: () -> Unit,
    onDismissDueDatePicker: () -> Unit,
    onDueDateSelected: (Long) -> Unit,
    onClearDueDate: () -> Unit,
    onDismissEntryDialog: () -> Unit,
    onSaveEntry: () -> Unit,
    onOverpaymentKeepCredit: () -> Unit,
    onOverpaymentReturnChange: () -> Unit,
    onOverpaymentCancelToEdit: () -> Unit,
    onReversalReasonChange: (String) -> Unit,
    onDismissReversalDialog: () -> Unit,
    onConfirmReversal: () -> Unit,
    onEditCustomerNameChange: (String) -> Unit,
    onEditCustomerPhoneChange: (String) -> Unit,
    onEditCustomerAccountTypeChange: (AccountType) -> Unit = {},
    onEditCustomerCompanyTitleChange: (String) -> Unit = {},
    onEditCustomerTaxOfficeChange: (String) -> Unit = {},
    onEditCustomerTaxNumberChange: (String) -> Unit = {},
    onEditCustomerGroupSelected: (Long?) -> Unit = {},
    onToggleEditFormInlineNewGroup: () -> Unit = {},
    onEditFormInlineNewGroupNameChange: (String) -> Unit = {},
    onCreateInlineGroupInEditForm: () -> Unit = {},
    onDismissEditCustomerDialog: () -> Unit,
    onSaveCustomerEdit: () -> Unit,
    onDismissDuplicateEditWarning: () -> Unit,
    onConfirmDuplicateEdit: () -> Unit,
    onDismissArchiveDialog: () -> Unit,
    onConfirmArchiveToggle: () -> Unit,
    onOpenStatementDialog: () -> Unit = {},
    onDismissStatementDialog: () -> Unit = {},
    onStatementPeriodTypeSelected: (StatementPeriodType) -> Unit = {},
    onOpenStatementStartDatePicker: () -> Unit = {},
    onDismissStatementStartDatePicker: () -> Unit = {},
    onStatementStartDateSelected: (Long) -> Unit = {},
    onOpenStatementEndDatePicker: () -> Unit = {},
    onDismissStatementEndDatePicker: () -> Unit = {},
    onStatementEndDateSelected: (Long) -> Unit = {},
    onStatementError: (Int) -> Unit = {},
    onSnackbarShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val isAppLocked = LocalAppLocked.current

    LaunchedEffect(isAppLocked) {
        if (isAppLocked) {
            snackbarHostState.currentSnackbarData?.dismiss()
        }
    }

    LaunchedEffect(uiState.snackbarMessage, isAppLocked) {
        if (isAppLocked) return@LaunchedEffect
        val message = uiState.snackbarMessage ?: return@LaunchedEffect
        val text = if (message.formattedArgs.isEmpty()) {
            context.getString(message.messageRes)
        } else {
            context.getString(message.messageRes, *message.formattedArgs.toTypedArray())
        }
        snackbarHostState.showSnackbar(text)
        onSnackbarShown()
    }

    val customer = uiState.customer

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("customer_detail_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = {
            if (!isAppLocked) {
                SnackbarHost(hostState = snackbarHostState)
            }
        },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("detail_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back_button),
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = customer?.name ?: stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("detail_customer_name"),
                        )
                        if (customer?.phone != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Phone,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = customer.phone,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                },
                actions = {
                    if (customer != null) {
                        IconButton(
                            onClick = onOpenEditCustomer,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("detail_edit_customer_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.cd_edit_customer),
                            )
                        }
                        IconButton(
                            onClick = onRequestArchiveToggle,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("detail_archive_customer_button"),
                        ) {
                            Icon(
                                imageVector = if (customer.isArchived) {
                                    Icons.Rounded.Unarchive
                                } else {
                                    Icons.Rounded.Archive
                                },
                                contentDescription = stringResource(
                                    if (customer.isArchived) {
                                        R.string.cd_unarchive_customer
                                    } else {
                                        R.string.cd_archive_customer
                                    },
                                ),
                            )
                        }
                    }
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
            if (uiState.isLoaded && customer == null) {
                CustomerNotFoundContent(onNavigateBack = onNavigateBack)
            } else if (customer != null) {
                CustomerDetailContent(
                    customer = customer,
                    customerGroupName = uiState.customerGroupName,
                    balanceKurus = uiState.balanceKurus,
                    entries = uiState.entries,
                    reversedEntryIds = uiState.reversedEntryIds,
                    onOpenAddDebt = onOpenAddDebt,
                    onOpenAddPayment = onOpenAddPayment,
                    onOpenAddRefund = onOpenAddRefund,
                    onOpenStatement = onOpenStatementDialog,
                    onRequestUnarchive = onRequestArchiveToggle,
                    onOpenReversal = onOpenReversal,
                    onOpenCorrectEntry = onOpenCorrectEntry,
                )
            }
        }
    }

    val entryDialog = uiState.entryDialog
    if (!isAppLocked && entryDialog != null) {
        EntryFormDialog(
            state = entryDialog,
            todayUtcMidnightMillis = todayUtcMidnightMillis,
            onEntryTypeChange = onEntryTypeChange,
            onPaymentMethodChange = onPaymentMethodChange,
            onAmountChange = onAmountChange,
            onNoteChange = onNoteChange,
            onCorrectionReasonChange = onCorrectionReasonChange,
            onOpenEntryDatePicker = onOpenEntryDatePicker,
            onDismissEntryDatePicker = onDismissEntryDatePicker,
            onEntryDateSelected = onEntryDateSelected,
            onOpenDueDatePicker = onOpenDueDatePicker,
            onDismissDueDatePicker = onDismissDueDatePicker,
            onDueDateSelected = onDueDateSelected,
            onClearDueDate = onClearDueDate,
            onDismiss = onDismissEntryDialog,
            onSave = onSaveEntry,
        )
    }

    val overpaymentDialog = uiState.overpaymentDialog
    if (!isAppLocked && overpaymentDialog != null) {
        OverpaymentDecisionDialog(
            state = overpaymentDialog,
            onKeepCredit = onOverpaymentKeepCredit,
            onReturnChange = onOverpaymentReturnChange,
            onCancelToEdit = onOverpaymentCancelToEdit,
        )
    }

    val reversalDialog = uiState.reversalDialog
    if (!isAppLocked && reversalDialog != null) {
        ReversalConfirmationDialog(
            state = reversalDialog,
            onReasonChange = onReversalReasonChange,
            onDismiss = onDismissReversalDialog,
            onConfirm = onConfirmReversal,
        )
    }

    val editCustomerDialog = uiState.editCustomerDialog
    if (!isAppLocked && editCustomerDialog != null) {
        CustomerFormDialog(
            titleRes = R.string.dialog_edit_customer_title,
            state = editCustomerDialog,
            onNameChange = onEditCustomerNameChange,
            onPhoneChange = onEditCustomerPhoneChange,
            onAccountTypeChange = onEditCustomerAccountTypeChange,
            onCompanyTitleChange = onEditCustomerCompanyTitleChange,
            onTaxOfficeChange = onEditCustomerTaxOfficeChange,
            onTaxNumberChange = onEditCustomerTaxNumberChange,
            groups = uiState.groups,
            onGroupSelected = onEditCustomerGroupSelected,
            onToggleInlineNewGroup = onToggleEditFormInlineNewGroup,
            onInlineNewGroupNameChange = onEditFormInlineNewGroupNameChange,
            onCreateInlineNewGroup = onCreateInlineGroupInEditForm,
            onDismiss = onDismissEditCustomerDialog,
            onSave = onSaveCustomerEdit,
        )
    }

    val duplicateEditWarning = uiState.duplicateEditWarning
    if (!isAppLocked && duplicateEditWarning != null) {
        DuplicateCustomerWarningDialog(
            state = duplicateEditWarning,
            onDismiss = onDismissDuplicateEditWarning,
            onConfirmProceed = onConfirmDuplicateEdit,
        )
    }

    val archiveDialog = uiState.archiveDialog
    if (!isAppLocked && archiveDialog != null) {
        ArchiveConfirmationDialog(
            state = archiveDialog,
            onDismiss = onDismissArchiveDialog,
            onConfirm = onConfirmArchiveToggle,
        )
    }

    val statementDialog = uiState.statementDialog
    if (!isAppLocked && statementDialog != null && customer != null) {
        val statementPreview = remember(
            customer,
            uiState.entries,
            statementDialog.periodType,
            statementDialog.customStartUtcMillis,
            statementDialog.customEndUtcMillis,
            todayUtcMidnightMillis,
            businessName,
        ) {
            StatementCalculator.calculateStatement(
                customer = customer,
                entries = uiState.entries,
                periodType = statementDialog.periodType,
                generatedAtUtcMidnightMillis = todayUtcMidnightMillis,
                businessName = businessName,
                customStartUtcMidnightMillis = statementDialog.customStartUtcMillis,
                customEndUtcMidnightMillis = statementDialog.customEndUtcMillis,
            )
        }
        StatementExportDialog(
            state = statementDialog,
            todayUtcMidnightMillis = todayUtcMidnightMillis,
            periodLabel = statementPreview.periodLabel,
            matchingEntryCount = statementPreview.lines.size,
            onPeriodTypeSelected = onStatementPeriodTypeSelected,
            onOpenStartDatePicker = onOpenStatementStartDatePicker,
            onDismissStartDatePicker = onDismissStatementStartDatePicker,
            onStartDateSelected = onStatementStartDateSelected,
            onOpenEndDatePicker = onOpenStatementEndDatePicker,
            onDismissEndDatePicker = onDismissStatementEndDatePicker,
            onEndDateSelected = onStatementEndDateSelected,
            onSharePdf = {
                when (val result = StatementShareAndPrintManager.shareStatementPdf(context, statementPreview)) {
                    StatementActionResult.Success -> onDismissStatementDialog()
                    is StatementActionResult.Error -> onStatementError(result.messageRes)
                }
            },
            onPrintPdf = {
                when (val result = StatementShareAndPrintManager.printStatementPdf(context, statementPreview)) {
                    StatementActionResult.Success -> onDismissStatementDialog()
                    is StatementActionResult.Error -> onStatementError(result.messageRes)
                }
            },
            onDismiss = onDismissStatementDialog,
        )
    }
}

@Composable
private fun CustomerDetailContent(
    customer: Customer,
    customerGroupName: String?,
    balanceKurus: Long,
    entries: List<LedgerEntry>,
    reversedEntryIds: Set<Long>,
    onOpenAddDebt: () -> Unit,
    onOpenAddPayment: () -> Unit,
    onOpenAddRefund: () -> Unit,
    onOpenStatement: () -> Unit,
    onRequestUnarchive: () -> Unit,
    onOpenReversal: (LedgerEntry) -> Unit,
    onOpenCorrectEntry: (LedgerEntry) -> Unit,
) {
    val semanticColors = VeresiyeTheme.semanticColors
    val hasCompanyDetails = customer.accountType == AccountType.COMPANY && (
        !customer.companyTitle.isNullOrBlank() ||
            !customer.taxOffice.isNullOrBlank() ||
            !customer.taxNumber.isNullOrBlank()
        )

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("customer_detail_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "balance_card") {
            CustomerBalanceCard(
                balanceKurus = balanceKurus,
                isArchived = customer.isArchived,
                isCompany = customer.accountType == AccountType.COMPANY,
                groupName = customerGroupName,
            )
        }

        if (hasCompanyDetails) {
            item(key = "company_info_card") {
                CompanyInfoCard(customer = customer)
            }
        }

        if (customer.isArchived) {
            item(key = "archived_banner") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("archived_customer_banner"),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = semanticColors.warningContainer,
                    ),
                    border = BorderStroke(1.dp, semanticColors.warning.copy(alpha = 0.5f)),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.archived_customer_banner_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = semanticColors.onWarningContainer,
                        )
                        Text(
                            text = stringResource(R.string.archived_customer_banner_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = semanticColors.onWarningContainer,
                        )
                        Button(
                            onClick = onRequestUnarchive,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("banner_unarchive_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Unarchive,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.action_unarchive_customer),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        } else {
            item(key = "primary_actions") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = onOpenAddDebt,
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = semanticColors.debt,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .testTag("add_debt_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddCircle,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.action_add_debt),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }

                        Button(
                            onClick = onOpenAddPayment,
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = semanticColors.collection,
                                contentColor = MaterialTheme.colorScheme.onTertiary,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .testTag("add_payment_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Payments,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.action_add_payment),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }

                    // Müşteri alacaklıysa (bakiye < 0) Para İadesi düğmesini göster
                    if (balanceKurus < 0L) {
                        Button(
                            onClick = onOpenAddRefund,
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = semanticColors.warning,
                                contentColor = MaterialTheme.colorScheme.onSecondary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .testTag("add_refund_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CurrencyLira,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.action_add_refund),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }

        item(key = "statement_action") {
            OutlinedButton(
                onClick = onOpenStatement,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("detail_open_statement_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PictureAsPdf,
                    contentDescription = stringResource(R.string.cd_statement_icon),
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.action_open_statement),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        item(key = "history_header") {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.ledger_history_section_title, entries.size),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.testTag("ledger_history_header"),
            )
        }

        if (entries.isEmpty()) {
            item(key = "history_empty") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ledger_history_empty_card"),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.ledger_history_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(R.string.ledger_history_empty_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            items(
                items = entries,
                key = { it.id },
            ) { entry ->
                val isReversed = reversedEntryIds.contains(entry.id)
                val isRefund = RefundEntryRules.isRefundEntry(entry)
                val canReverse = !customer.isArchived &&
                    entry.entryType != LedgerEntryType.REVERSAL &&
                    !isReversed
                // Para iadesi kaydında Düzelt kapalıdır; yalnızca İptal Et gösterilir.
                val canCorrect = canReverse && !isRefund

                LedgerEntryCard(
                    entry = entry,
                    isRefund = isRefund,
                    isReversed = isReversed,
                    canReverse = canReverse,
                    canCorrect = canCorrect,
                    onReverseClick = { onOpenReversal(entry) },
                    onCorrectClick = { onOpenCorrectEntry(entry) },
                )
            }
        }

        item(key = "bottom_space") {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun CompanyInfoCard(
    customer: Customer,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("detail_company_info_card"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Business,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.detail_company_info_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (!customer.companyTitle.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.detail_company_title_row, customer.companyTitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (!customer.taxOffice.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.detail_company_tax_office_row, customer.taxOffice),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!customer.taxNumber.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.detail_company_tax_number_row, customer.taxNumber),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomerBalanceCard(
    balanceKurus: Long,
    isArchived: Boolean,
    isCompany: Boolean,
    groupName: String? = null,
) {
    val semanticColors = VeresiyeTheme.semanticColors
    val containerColor = when {
        balanceKurus > 0L -> semanticColors.debtContainer
        balanceKurus < 0L -> semanticColors.collectionContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = when {
        balanceKurus > 0L -> semanticColors.onDebtContainer
        balanceKurus < 0L -> semanticColors.onCollectionContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val accentColor = when {
        balanceKurus > 0L -> semanticColors.debt
        balanceKurus < 0L -> semanticColors.collection
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val hintRes = when {
        balanceKurus > 0L -> R.string.customer_balance_debt_hint
        balanceKurus < 0L -> R.string.customer_balance_credit_hint
        else -> R.string.customer_balance_settled_hint
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customer_balance_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.customer_balance_card_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = contentColor,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (isCompany) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.testTag("detail_company_badge"),
                        ) {
                            Text(
                                text = stringResource(R.string.badge_company),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    if (groupName != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.testTag("detail_group_badge"),
                        ) {
                            Text(
                                text = groupName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    if (isArchived) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                        ) {
                            Text(
                                text = stringResource(R.string.badge_archived),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            Text(
                text = BalanceCalculator.formatKurusAsTurkishLira(balanceKurus),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = accentColor,
                modifier = Modifier.testTag("customer_balance_amount"),
            )

            Text(
                text = stringResource(hintRes),
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LedgerEntryCard(
    entry: LedgerEntry,
    isRefund: Boolean,
    isReversed: Boolean,
    canReverse: Boolean,
    canCorrect: Boolean,
    onReverseClick: () -> Unit,
    onCorrectClick: () -> Unit,
) {
    val semanticColors = VeresiyeTheme.semanticColors

    val typeLabelRes = when {
        isRefund -> R.string.entry_type_refund
        entry.entryType == LedgerEntryType.DEBT -> R.string.entry_type_debt
        entry.entryType == LedgerEntryType.PAYMENT -> R.string.entry_type_payment
        else -> R.string.entry_type_reversal
    }

    val paymentMethodLabelRes: Int? = when {
        entry.entryType == LedgerEntryType.PAYMENT -> when (entry.paymentMethod) {
            PaymentMethod.CASH -> R.string.payment_method_cash
            PaymentMethod.CARD -> R.string.payment_method_card
            PaymentMethod.BANK_TRANSFER -> R.string.payment_method_bank_transfer
            PaymentMethod.OTHER -> R.string.payment_method_other
            null -> R.string.payment_method_unspecified
        }
        entry.entryType == LedgerEntryType.REVERSAL && entry.paymentMethod != null -> when (entry.paymentMethod) {
            PaymentMethod.CASH -> R.string.payment_method_cash
            PaymentMethod.CARD -> R.string.payment_method_card
            PaymentMethod.BANK_TRANSFER -> R.string.payment_method_bank_transfer
            PaymentMethod.OTHER -> R.string.payment_method_other
        }
        else -> null
    }

    val badgeContainerColor = when {
        isRefund -> semanticColors.warningContainer
        entry.entryType == LedgerEntryType.DEBT -> semanticColors.debtContainer
        entry.entryType == LedgerEntryType.PAYMENT -> semanticColors.collectionContainer
        else -> semanticColors.warningContainer
    }
    val badgeTextColor = when {
        isRefund -> semanticColors.warning
        entry.entryType == LedgerEntryType.DEBT -> semanticColors.debt
        entry.entryType == LedgerEntryType.PAYMENT -> semanticColors.collection
        else -> semanticColors.warning
    }

    val amountPrefix = when {
        entry.signedAmountKurus > 0L -> "+"
        entry.signedAmountKurus < 0L -> "-"
        else -> ""
    }
    val formattedAmount = "$amountPrefix${BalanceCalculator.formatKurusAsTurkishLira(abs(entry.signedAmountKurus))}"

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ledger_entry_card_${entry.id}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (isReversed || entry.entryType == LedgerEntryType.REVERSAL) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                FlowRow(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = badgeContainerColor,
                    ) {
                        Text(
                            text = stringResource(typeLabelRes),
                            style = MaterialTheme.typography.labelMedium,
                            color = badgeTextColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }

                    if (paymentMethodLabelRes != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.testTag("entry_payment_method_badge_${entry.id}"),
                        ) {
                            Text(
                                text = stringResource(paymentMethodLabelRes),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    if (isReversed) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Text(
                                text = stringResource(R.string.entry_badge_reversed),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }

                Text(
                    text = formattedAmount,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isReversed) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        badgeTextColor
                    },
                    textDecoration = if (isReversed) TextDecoration.LineThrough else TextDecoration.None,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(
                        R.string.entry_date_prefix,
                        LedgerDateUtil.formatUtcDateTurkish(entry.entryDateMillis),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (entry.dueDateMillis != null && !isRefund) {
                    Text(
                        text = stringResource(
                            R.string.entry_due_date_prefix,
                            LedgerDateUtil.formatUtcDateTurkish(entry.dueDateMillis),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = semanticColors.warning,
                    )
                }
            }

            if (entry.reversesEntryId != null) {
                Text(
                    text = stringResource(R.string.entry_reverses_ref, entry.reversesEntryId),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!entry.note.isNullOrBlank()) {
                Text(
                    text = entry.note,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (canReverse) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onReverseClick,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("entry_reverse_button_${entry.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Undo,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.entry_action_reverse),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }

                    if (canCorrect) {
                        OutlinedButton(
                            onClick = onCorrectClick,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("entry_correct_button_${entry.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.entry_action_correct),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomerNotFoundContent(
    onNavigateBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 600.dp)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Rounded.RestoreFromTrash,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.customer_not_found_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.customer_not_found_desc),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onNavigateBack,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .heightIn(min = 52.dp)
                .testTag("not_found_back_button"),
        ) {
            Text(
                text = stringResource(R.string.action_back_to_list),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}
