package com.yunusemredogan.veresiye.ui.customers

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.logic.CustomerListRules
import com.yunusemredogan.veresiye.domain.logic.CustomerSearchFilter
import com.yunusemredogan.veresiye.domain.logic.SingleFlightSubmitter
import com.yunusemredogan.veresiye.domain.logic.SubmitAttempt
import com.yunusemredogan.veresiye.domain.logic.runCatchingSafe
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerMutationResult
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.TaxNumberValidator
import com.yunusemredogan.veresiye.domain.repository.LedgerRepository
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MainTab {
    CUSTOMERS,
    ARCHIVE,
    SETTINGS,
    ABOUT,
}

data class CustomerFormDialogState(
    val name: String = "",
    val phone: String = "",
    val accountType: AccountType = AccountType.INDIVIDUAL,
    val companyTitle: String = "",
    val taxOffice: String = "",
    val taxNumber: String = "",
    @StringRes val nameErrorRes: Int? = null,
    @StringRes val submitErrorRes: Int? = null,
    val isSubmitting: Boolean = false,
)

data class CustomerListUiState(
    val selectedTab: MainTab = MainTab.CUSTOMERS,
    val totalReceivableKurus: Long = 0L,
    val activeCount: Int = 0,
    val debtorCount: Int = 0,
    val archivedCount: Int = 0,
    val hasAnyRecords: Boolean = false,
    val earliestCustomerCreatedAtMillis: Long? = null,
    val isBackupReminderDismissed: Boolean = false,
    val searchQuery: String = "",
    val visibleCustomers: List<CustomerWithBalance> = emptyList(),
    val isLoaded: Boolean = false,
    val addDialog: CustomerFormDialogState? = null,
    val duplicateWarning: DuplicateCustomerWarningState? = null,
    @StringRes val snackbarMessageRes: Int? = null,
)

private data class CustomerListControls(
    val selectedTab: MainTab = MainTab.CUSTOMERS,
    val searchQuery: String = "",
    val isBackupReminderDismissed: Boolean = false,
    val addDialog: CustomerFormDialogState? = null,
    val duplicateWarning: DuplicateCustomerWarningState? = null,
    @StringRes val snackbarMessageRes: Int? = null,
)

class CustomerListViewModel(
    private val repository: LedgerRepository,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    private val controls = MutableStateFlow(CustomerListControls())
    private val addCustomerSubmitter = SingleFlightSubmitter()

    @Volatile
    private var latestAllCustomers: List<Customer> = emptyList()

    val uiState: StateFlow<CustomerListUiState> = combine(
        repository.observeCustomersWithBalance(includeArchived = true).onEach { list ->
            latestAllCustomers = list.map { it.customer }
        },
        repository.observeActiveTotalReceivableKurus(),
        controls,
    ) { allCustomers, totalReceivableKurus, ctrl ->
        val activeCustomers = CustomerListRules.sortCustomers(
            allCustomers.filter { !it.customer.isArchived },
        )
        val archivedCustomers = CustomerListRules.sortCustomers(
            allCustomers.filter { it.customer.isArchived },
        )
        val baseList = when (ctrl.selectedTab) {
            MainTab.CUSTOMERS -> activeCustomers
            MainTab.ARCHIVE -> archivedCustomers
            MainTab.SETTINGS, MainTab.ABOUT -> emptyList()
        }
        val filtered = CustomerSearchFilter.filter(baseList, ctrl.searchQuery)
        val earliestCustomerCreatedAt = allCustomers.minOfOrNull { it.customer.createdAtMillis }

        CustomerListUiState(
            selectedTab = ctrl.selectedTab,
            totalReceivableKurus = totalReceivableKurus,
            activeCount = activeCustomers.size,
            debtorCount = activeCustomers.count { it.balanceKurus > 0L },
            archivedCount = archivedCustomers.size,
            hasAnyRecords = allCustomers.isNotEmpty(),
            earliestCustomerCreatedAtMillis = earliestCustomerCreatedAt,
            isBackupReminderDismissed = ctrl.isBackupReminderDismissed,
            searchQuery = ctrl.searchQuery,
            visibleCustomers = filtered,
            isLoaded = true,
            addDialog = ctrl.addDialog,
            duplicateWarning = ctrl.duplicateWarning,
            snackbarMessageRes = ctrl.snackbarMessageRes,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = CustomerListUiState(),
    )

    fun dismissBackupReminder() {
        controls.update { it.copy(isBackupReminderDismissed = true) }
    }

    fun onTabSelected(tab: MainTab) {
        controls.update { it.copy(selectedTab = tab) }
    }

    fun onSearchQueryChange(query: String) {
        controls.update { it.copy(searchQuery = query) }
    }

    fun onClearSearch() {
        controls.update { it.copy(searchQuery = "") }
    }

    fun openAddCustomerDialog() {
        controls.update {
            it.copy(
                addDialog = CustomerFormDialogState(),
                duplicateWarning = null,
            )
        }
    }

    fun dismissAddCustomerDialog() {
        val current = controls.value.addDialog ?: return
        if (current.isSubmitting) return
        controls.update { it.copy(addDialog = null, duplicateWarning = null) }
    }

    fun onAddCustomerNameChange(name: String) {
        controls.update { state ->
            val dialog = state.addDialog ?: return@update state
            state.copy(
                addDialog = dialog.copy(
                    name = name,
                    nameErrorRes = null,
                    submitErrorRes = null,
                ),
            )
        }
    }

    fun onAddCustomerPhoneChange(phone: String) {
        controls.update { state ->
            val dialog = state.addDialog ?: return@update state
            state.copy(
                addDialog = dialog.copy(
                    phone = phone,
                    submitErrorRes = null,
                ),
            )
        }
    }

    fun onAddCustomerAccountTypeChange(accountType: AccountType) {
        controls.update { state ->
            val dialog = state.addDialog ?: return@update state
            state.copy(
                addDialog = dialog.copy(
                    accountType = accountType,
                    submitErrorRes = null,
                ),
            )
        }
    }

    fun onAddCustomerCompanyTitleChange(companyTitle: String) {
        controls.update { state ->
            val dialog = state.addDialog ?: return@update state
            state.copy(
                addDialog = dialog.copy(
                    companyTitle = companyTitle,
                    submitErrorRes = null,
                ),
            )
        }
    }

    fun onAddCustomerTaxOfficeChange(taxOffice: String) {
        controls.update { state ->
            val dialog = state.addDialog ?: return@update state
            state.copy(
                addDialog = dialog.copy(
                    taxOffice = taxOffice,
                    submitErrorRes = null,
                ),
            )
        }
    }

    fun onAddCustomerTaxNumberChange(taxNumber: String) {
        val sanitized = TaxNumberValidator.sanitizeDigits(taxNumber)
        controls.update { state ->
            val dialog = state.addDialog ?: return@update state
            state.copy(
                addDialog = dialog.copy(
                    taxNumber = sanitized,
                    submitErrorRes = null,
                ),
            )
        }
    }

    fun dismissDuplicateWarning() {
        controls.update { it.copy(duplicateWarning = null) }
    }

    fun confirmDuplicateAddCustomer() {
        controls.update { it.copy(duplicateWarning = null) }
        saveNewCustomer(forceDuplicate = true)
    }

    fun saveNewCustomer(forceDuplicate: Boolean = false) {
        val dialog = controls.value.addDialog ?: return
        val cleanName = BalanceCalculator.normalizeCustomerName(dialog.name)
        if (cleanName == null) {
            controls.update { state ->
                val current = state.addDialog ?: return@update state
                state.copy(addDialog = current.copy(nameErrorRes = R.string.error_customer_name_blank))
            }
            return
        }

        if (!forceDuplicate) {
            val duplicates = CustomerListRules.findDuplicateNameMatches(
                allCustomers = latestAllCustomers,
                candidateName = cleanName,
            )
            if (duplicates.isNotEmpty()) {
                controls.update {
                    it.copy(
                        duplicateWarning = DuplicateCustomerWarningState(
                            candidateName = cleanName,
                            hasActiveMatch = duplicates.any { match -> !match.isArchived },
                            hasArchivedMatch = duplicates.any { match -> match.isArchived },
                            isEditMode = false,
                        ),
                    )
                }
                return
            }
        }

        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = addCustomerSubmitter.runIfIdle {
                controls.update { state ->
                    val current = state.addDialog ?: return@update state
                    state.copy(
                        addDialog = current.copy(
                            isSubmitting = true,
                            nameErrorRes = null,
                            submitErrorRes = null,
                        ),
                    )
                }
                runCatchingSafe {
                    val isCompany = dialog.accountType == AccountType.COMPANY
                    repository.addCustomer(
                        name = cleanName,
                        phone = dialog.phone,
                        accountType = dialog.accountType,
                        companyTitle = if (isCompany) dialog.companyTitle else null,
                        taxOffice = if (isCompany) dialog.taxOffice else null,
                        taxNumber = if (isCompany) dialog.taxNumber else null,
                        nowMillis = nowProvider(),
                    )
                }
            }

            when (attempt) {
                SubmitAttempt.IgnoredAlreadyInFlight -> Unit
                is SubmitAttempt.Executed -> {
                    attempt.value.fold(
                        onSuccess = { mutationResult ->
                            when (mutationResult) {
                                is CustomerMutationResult.Success -> {
                                    controls.update {
                                        it.copy(
                                            addDialog = null,
                                            duplicateWarning = null,
                                            selectedTab = MainTab.CUSTOMERS,
                                            snackbarMessageRes = R.string.msg_customer_added,
                                        )
                                    }
                                }
                                is CustomerMutationResult.ValidationError -> {
                                    controls.update { state ->
                                        val current = state.addDialog ?: return@update state
                                        state.copy(
                                            addDialog = current.copy(
                                                isSubmitting = false,
                                                nameErrorRes = R.string.error_customer_name_blank,
                                            ),
                                        )
                                    }
                                }
                                CustomerMutationResult.CustomerNotFound -> {
                                    controls.update { state ->
                                        state.copy(
                                            addDialog = state.addDialog?.copy(
                                                isSubmitting = false,
                                                submitErrorRes = R.string.error_generic_operation,
                                            ),
                                        )
                                    }
                                }
                            }
                        },
                        onFailure = {
                            controls.update { state ->
                                state.copy(
                                    addDialog = state.addDialog?.copy(
                                        isSubmitting = false,
                                        submitErrorRes = R.string.error_database_write_failed,
                                    ),
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    fun clearSnackbarMessage() {
        controls.update { it.copy(snackbarMessageRes = null) }
    }

    companion object {
        fun provideFactory(
            repository: LedgerRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return CustomerListViewModel(repository = repository) as T
            }
        }
    }
}
