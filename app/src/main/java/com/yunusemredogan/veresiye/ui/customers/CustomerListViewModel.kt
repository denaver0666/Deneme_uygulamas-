package com.yunusemredogan.veresiye.ui.customers

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.logic.CustomerSearchFilter
import com.yunusemredogan.veresiye.domain.logic.SingleFlightSubmitter
import com.yunusemredogan.veresiye.domain.logic.SubmitAttempt
import com.yunusemredogan.veresiye.domain.model.CustomerMutationResult
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.repository.LedgerRepository
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CustomerFormDialogState(
    val name: String = "",
    val phone: String = "",
    @StringRes val nameErrorRes: Int? = null,
    val isSubmitting: Boolean = false,
)

data class CustomerListUiState(
    val totalReceivableKurus: Long = 0L,
    val activeCount: Int = 0,
    val debtorCount: Int = 0,
    val archivedCount: Int = 0,
    val searchQuery: String = "",
    val showArchived: Boolean = false,
    val visibleCustomers: List<CustomerWithBalance> = emptyList(),
    val isLoaded: Boolean = false,
    val addDialog: CustomerFormDialogState? = null,
    @StringRes val snackbarMessageRes: Int? = null,
)

private data class CustomerListControls(
    val searchQuery: String = "",
    val showArchived: Boolean = false,
    val addDialog: CustomerFormDialogState? = null,
    @StringRes val snackbarMessageRes: Int? = null,
)

class CustomerListViewModel(
    private val repository: LedgerRepository,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    private val controls = MutableStateFlow(CustomerListControls())
    private val addCustomerSubmitter = SingleFlightSubmitter()

    val uiState: StateFlow<CustomerListUiState> = combine(
        repository.observeCustomersWithBalance(includeArchived = true),
        repository.observeActiveTotalReceivableKurus(),
        controls,
    ) { allCustomers, totalReceivableKurus, ctrl ->
        val activeCustomers = allCustomers.filter { !it.customer.isArchived }
        val archivedCustomers = allCustomers.filter { it.customer.isArchived }
        val baseList = if (ctrl.showArchived) archivedCustomers else activeCustomers
        val filtered = CustomerSearchFilter.filter(baseList, ctrl.searchQuery)

        CustomerListUiState(
            totalReceivableKurus = totalReceivableKurus,
            activeCount = activeCustomers.size,
            debtorCount = activeCustomers.count { it.balanceKurus > 0L },
            archivedCount = archivedCustomers.size,
            searchQuery = ctrl.searchQuery,
            showArchived = ctrl.showArchived,
            visibleCustomers = filtered,
            isLoaded = true,
            addDialog = ctrl.addDialog,
            snackbarMessageRes = ctrl.snackbarMessageRes,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = CustomerListUiState(),
    )

    fun onSearchQueryChange(query: String) {
        controls.update { it.copy(searchQuery = query) }
    }

    fun onClearSearch() {
        controls.update { it.copy(searchQuery = "") }
    }

    fun onFilterChange(showArchived: Boolean) {
        controls.update { it.copy(showArchived = showArchived) }
    }

    fun openAddCustomerDialog() {
        controls.update {
            it.copy(addDialog = CustomerFormDialogState())
        }
    }

    fun dismissAddCustomerDialog() {
        val current = controls.value.addDialog ?: return
        if (current.isSubmitting) return
        controls.update { it.copy(addDialog = null) }
    }

    fun onAddCustomerNameChange(name: String) {
        controls.update { state ->
            val dialog = state.addDialog ?: return@update state
            state.copy(
                addDialog = dialog.copy(
                    name = name,
                    nameErrorRes = null,
                ),
            )
        }
    }

    fun onAddCustomerPhoneChange(phone: String) {
        controls.update { state ->
            val dialog = state.addDialog ?: return@update state
            state.copy(addDialog = dialog.copy(phone = phone))
        }
    }

    fun saveNewCustomer() {
        val dialog = controls.value.addDialog ?: return
        val cleanName = BalanceCalculator.normalizeCustomerName(dialog.name)
        if (cleanName == null) {
            controls.update { state ->
                val current = state.addDialog ?: return@update state
                state.copy(addDialog = current.copy(nameErrorRes = R.string.error_customer_name_blank))
            }
            return
        }

        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = addCustomerSubmitter.runIfIdle {
                controls.update { state ->
                    val current = state.addDialog ?: return@update state
                    state.copy(addDialog = current.copy(isSubmitting = true, nameErrorRes = null))
                }
                repository.addCustomer(
                    name = cleanName,
                    phone = dialog.phone,
                    nowMillis = nowProvider(),
                )
            }

            when (attempt) {
                SubmitAttempt.IgnoredAlreadyInFlight -> Unit
                is SubmitAttempt.Executed -> {
                    when (attempt.value) {
                        is CustomerMutationResult.Success -> {
                            controls.update {
                                it.copy(
                                    addDialog = null,
                                    showArchived = false,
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
                                    addDialog = state.addDialog?.copy(isSubmitting = false),
                                    snackbarMessageRes = R.string.error_generic_operation,
                                )
                            }
                        }
                    }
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
