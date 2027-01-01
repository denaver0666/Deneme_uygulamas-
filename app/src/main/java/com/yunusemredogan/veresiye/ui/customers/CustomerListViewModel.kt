package com.yunusemredogan.veresiye.ui.customers

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.logic.CustomerGroupValidationError
import com.yunusemredogan.veresiye.domain.logic.CustomerGroupValidator
import com.yunusemredogan.veresiye.domain.logic.CustomerListRules
import com.yunusemredogan.veresiye.domain.logic.CustomerSearchFilter
import com.yunusemredogan.veresiye.domain.logic.SingleFlightSubmitter
import com.yunusemredogan.veresiye.domain.logic.SubmitAttempt
import com.yunusemredogan.veresiye.domain.logic.runCatchingSafe
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import com.yunusemredogan.veresiye.domain.model.CustomerMutationResult
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.DeleteGroupResult
import com.yunusemredogan.veresiye.domain.model.GroupMutationResult
import com.yunusemredogan.veresiye.domain.model.TaxNumberValidator
import com.yunusemredogan.veresiye.domain.repository.LedgerRepository
import com.yunusemredogan.veresiye.domain.summary.LedgerSummarySnapshot
import com.yunusemredogan.veresiye.domain.summary.SummaryCalculator
import com.yunusemredogan.veresiye.ui.groups.GroupManagementDialogState
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.TimeZone

enum class MainTab {
    SUMMARY,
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
    val selectedGroupId: Long? = null,
    val showInlineNewGroup: Boolean = false,
    val inlineNewGroupName: String = "",
    @StringRes val inlineNewGroupErrorRes: Int? = null,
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
    val groups: List<CustomerGroup> = emptyList(),
    val groupNamesById: Map<Long, String> = emptyMap(),
    val selectedGroupId: Long? = null,
    val visibleCustomers: List<CustomerWithBalance> = emptyList(),
    val summarySnapshot: LedgerSummarySnapshot = LedgerSummarySnapshot(),
    val isLoaded: Boolean = false,
    val addDialog: CustomerFormDialogState? = null,
    val duplicateWarning: DuplicateCustomerWarningState? = null,
    val groupManagementDialog: GroupManagementDialogState? = null,
    @StringRes val snackbarMessageRes: Int? = null,
)

private data class CustomerListControls(
    val selectedTab: MainTab = MainTab.CUSTOMERS,
    val searchQuery: String = "",
    val selectedGroupId: Long? = null,
    val isBackupReminderDismissed: Boolean = false,
    val addDialog: CustomerFormDialogState? = null,
    val duplicateWarning: DuplicateCustomerWarningState? = null,
    val groupManagementDialog: GroupManagementDialogState? = null,
    @StringRes val snackbarMessageRes: Int? = null,
)

class CustomerListViewModel(
    private val repository: LedgerRepository,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val timeZoneProvider: () -> TimeZone = { TimeZone.getDefault() },
) : ViewModel() {

    private val controls = MutableStateFlow(CustomerListControls())
    private val addCustomerSubmitter = SingleFlightSubmitter()
    private val groupMutationSubmitter = SingleFlightSubmitter()

    @Volatile
    private var latestAllCustomers: List<Customer> = emptyList()

    @Volatile
    private var latestGroups: List<CustomerGroup> = emptyList()

    val uiState: StateFlow<CustomerListUiState> = combine(
        repository.observeCustomersWithBalance(includeArchived = true).onEach { list ->
            latestAllCustomers = list.map { it.customer }
        },
        repository.observeActiveTotalReceivableKurus(),
        repository.observeActiveCustomerEntries(),
        repository.observeGroups().onEach { groups ->
            latestGroups = groups
        },
        controls,
    ) { allCustomers, totalReceivableKurus, activeEntries, groups, ctrl ->
        val activeCustomers = CustomerListRules.sortCustomers(
            allCustomers.filter { !it.customer.isArchived },
        )
        val archivedCustomers = CustomerListRules.sortCustomers(
            allCustomers.filter { it.customer.isArchived },
        )
        val groupNamesById = groups.associate { it.id to it.name }
        val effectiveGroupFilterId = ctrl.selectedGroupId?.takeIf { groupNamesById.containsKey(it) }

        val baseList = when (ctrl.selectedTab) {
            MainTab.CUSTOMERS -> {
                if (effectiveGroupFilterId != null) {
                    activeCustomers.filter { it.customer.groupId == effectiveGroupFilterId }
                } else {
                    activeCustomers
                }
            }
            MainTab.ARCHIVE -> archivedCustomers
            MainTab.SUMMARY, MainTab.SETTINGS, MainTab.ABOUT -> emptyList()
        }
        val filtered = CustomerSearchFilter.filter(
            customers = baseList,
            rawQuery = ctrl.searchQuery,
            groupNamesById = groupNamesById,
        )
        val earliestCustomerCreatedAt = allCustomers.minOfOrNull { it.customer.createdAtMillis }
        val summarySnapshot = SummaryCalculator.calculate(
            customers = activeCustomers.map { it.customer },
            entries = activeEntries,
            nowMillis = nowProvider(),
            timeZone = timeZoneProvider(),
        )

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
            groups = groups,
            groupNamesById = groupNamesById,
            selectedGroupId = effectiveGroupFilterId,
            visibleCustomers = filtered,
            summarySnapshot = summarySnapshot,
            isLoaded = true,
            addDialog = ctrl.addDialog,
            duplicateWarning = ctrl.duplicateWarning,
            groupManagementDialog = ctrl.groupManagementDialog,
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

    fun onGroupFilterSelected(groupId: Long?) {
        controls.update { it.copy(selectedGroupId = groupId) }
    }

    // --- Müşteri Ekleme Formu ---

    fun openAddCustomerDialog() {
        controls.update {
            it.copy(
                addDialog = CustomerFormDialogState(selectedGroupId = it.selectedGroupId),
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

    fun onAddCustomerGroupSelected(groupId: Long?) {
        controls.update { state ->
            val dialog = state.addDialog ?: return@update state
            state.copy(
                addDialog = dialog.copy(
                    selectedGroupId = groupId,
                    submitErrorRes = null,
                ),
            )
        }
    }

    fun onToggleAddFormInlineNewGroup() {
        controls.update { state ->
            val dialog = state.addDialog ?: return@update state
            state.copy(
                addDialog = dialog.copy(
                    showInlineNewGroup = !dialog.showInlineNewGroup,
                    inlineNewGroupName = "",
                    inlineNewGroupErrorRes = null,
                ),
            )
        }
    }

    fun onAddFormInlineNewGroupNameChange(name: String) {
        controls.update { state ->
            val dialog = state.addDialog ?: return@update state
            state.copy(
                addDialog = dialog.copy(
                    inlineNewGroupName = name,
                    inlineNewGroupErrorRes = null,
                ),
            )
        }
    }

    fun onCreateInlineGroupInAddForm() {
        val dialog = controls.value.addDialog ?: return
        val rawName = dialog.inlineNewGroupName
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = groupMutationSubmitter.runIfIdle {
                runCatchingSafe {
                    repository.addGroup(name = rawName, nowMillis = nowProvider())
                }
            }
            if (attempt is SubmitAttempt.Executed) {
                attempt.value.fold(
                    onSuccess = { res ->
                        when (res) {
                            is GroupMutationResult.Success -> {
                                controls.update { state ->
                                    val current = state.addDialog ?: return@update state
                                    state.copy(
                                        addDialog = current.copy(
                                            selectedGroupId = res.groupId,
                                            showInlineNewGroup = false,
                                            inlineNewGroupName = "",
                                            inlineNewGroupErrorRes = null,
                                        ),
                                    )
                                }
                            }
                            is GroupMutationResult.ValidationError -> {
                                controls.update { state ->
                                    val current = state.addDialog ?: return@update state
                                    state.copy(
                                        addDialog = current.copy(
                                            inlineNewGroupErrorRes = mapGroupValidationError(res.error),
                                        ),
                                    )
                                }
                            }
                            GroupMutationResult.GroupNotFound -> Unit
                        }
                    },
                    onFailure = {
                        controls.update { state ->
                            val current = state.addDialog ?: return@update state
                            state.copy(
                                addDialog = current.copy(
                                    inlineNewGroupErrorRes = R.string.error_database_write_failed,
                                ),
                            )
                        }
                    },
                )
            }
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

        // Kaydedilmemiş satır içi yeni grup adı kontrolü:
        // - Boş veya 41+ karakter ise kaydı durdurup açık hata göster.
        // - Mevcut grupla (Türkçe harf duyarsız, kırpılmış) aynıysa yeni grup oluşturma, mevcut grubu ata.
        // - Geçerli ve yeni ise kayıt sırasında oluşturup müşteriye ata.
        var preResolvedGroupId: Long? = dialog.selectedGroupId
        var pendingNewGroupName: String? = null
        if (dialog.showInlineNewGroup) {
            val trimmedGroupName = dialog.inlineNewGroupName.trim()
            if (trimmedGroupName.isEmpty()) {
                controls.update { state ->
                    val current = state.addDialog ?: return@update state
                    state.copy(
                        addDialog = current.copy(
                            inlineNewGroupErrorRes = R.string.error_group_name_blank,
                        ),
                    )
                }
                return
            }
            if (trimmedGroupName.length > CustomerGroupValidator.MAX_NAME_LENGTH) {
                controls.update { state ->
                    val current = state.addDialog ?: return@update state
                    state.copy(
                        addDialog = current.copy(
                            inlineNewGroupErrorRes = R.string.error_group_name_too_long,
                        ),
                    )
                }
                return
            }
            val normalizedCandidate = CustomerGroupValidator.normalizeForComparison(trimmedGroupName)
            val existingMatch = latestGroups.firstOrNull {
                CustomerGroupValidator.normalizeForComparison(it.name) == normalizedCandidate
            }
            if (existingMatch != null) {
                preResolvedGroupId = existingMatch.id
                pendingNewGroupName = null
            } else {
                pendingNewGroupName = trimmedGroupName
            }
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

        val nowMillis = nowProvider()
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = addCustomerSubmitter.runIfIdle {
                controls.update { state ->
                    val current = state.addDialog ?: return@update state
                    state.copy(
                        addDialog = current.copy(
                            isSubmitting = true,
                            nameErrorRes = null,
                            inlineNewGroupErrorRes = null,
                            submitErrorRes = null,
                        ),
                    )
                }
                runCatchingSafe {
                    val finalGroupId: Long? = if (pendingNewGroupName != null) {
                        when (val groupRes = repository.addGroup(name = pendingNewGroupName, nowMillis = nowMillis)) {
                            is GroupMutationResult.Success -> groupRes.groupId
                            is GroupMutationResult.ValidationError -> {
                                val retryMatch = latestGroups.firstOrNull {
                                    CustomerGroupValidator.normalizeForComparison(it.name) ==
                                        CustomerGroupValidator.normalizeForComparison(pendingNewGroupName)
                                }
                                if (retryMatch != null) {
                                    retryMatch.id
                                } else {
                                    return@runCatchingSafe InlineAddGroupFailure(
                                        mapGroupValidationError(groupRes.error),
                                    )
                                }
                            }
                            GroupMutationResult.GroupNotFound -> preResolvedGroupId
                        }
                    } else {
                        preResolvedGroupId
                    }

                    val isCompany = dialog.accountType == AccountType.COMPANY
                    repository.addCustomer(
                        name = cleanName,
                        phone = dialog.phone,
                        nowMillis = nowMillis,
                        accountType = dialog.accountType,
                        companyTitle = if (isCompany) dialog.companyTitle else null,
                        taxOffice = if (isCompany) dialog.taxOffice else null,
                        taxNumber = if (isCompany) dialog.taxNumber else null,
                        groupId = finalGroupId,
                    )
                }
            }

            when (attempt) {
                SubmitAttempt.IgnoredAlreadyInFlight -> Unit
                is SubmitAttempt.Executed -> {
                    attempt.value.fold(
                        onSuccess = { outcome ->
                            when (outcome) {
                                is InlineAddGroupFailure -> {
                                    controls.update { state ->
                                        val current = state.addDialog ?: return@update state
                                        state.copy(
                                            addDialog = current.copy(
                                                isSubmitting = false,
                                                inlineNewGroupErrorRes = outcome.errorRes,
                                            ),
                                        )
                                    }
                                }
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

    private data class InlineAddGroupFailure(@StringRes val errorRes: Int)

    // --- Gruplar Alt Sayfası (Filtreleme ve Yönetim) ---

    fun openGroupManagementDialog() {
        controls.update {
            it.copy(groupManagementDialog = GroupManagementDialogState())
        }
    }

    fun dismissGroupManagementDialog() {
        val current = controls.value.groupManagementDialog ?: return
        if (current.isSubmitting) return
        controls.update { it.copy(groupManagementDialog = null) }
    }

    fun toggleGroupSheetNewGroupInput() {
        controls.update { state ->
            val sheet = state.groupManagementDialog ?: return@update state
            state.copy(
                groupManagementDialog = sheet.copy(
                    showNewGroupInput = !sheet.showNewGroupInput,
                    newGroupName = "",
                    newGroupErrorRes = null,
                ),
            )
        }
    }

    fun selectGroupFilterFromSheet(groupId: Long?) {
        val current = controls.value.groupManagementDialog
        if (current?.isSubmitting == true) return
        controls.update {
            it.copy(
                selectedGroupId = groupId,
                groupManagementDialog = null,
            )
        }
    }

    fun onNewGroupNameChange(name: String) {
        controls.update { state ->
            val dialog = state.groupManagementDialog ?: return@update state
            state.copy(
                groupManagementDialog = dialog.copy(
                    newGroupName = name,
                    newGroupErrorRes = null,
                ),
            )
        }
    }

    fun addGroupFromManagement() {
        val dialog = controls.value.groupManagementDialog ?: return
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = groupMutationSubmitter.runIfIdle {
                controls.update { state ->
                    val current = state.groupManagementDialog ?: return@update state
                    state.copy(groupManagementDialog = current.copy(isSubmitting = true, newGroupErrorRes = null))
                }
                runCatchingSafe {
                    repository.addGroup(name = dialog.newGroupName, nowMillis = nowProvider())
                }
            }
            if (attempt is SubmitAttempt.Executed) {
                attempt.value.fold(
                    onSuccess = { res ->
                        when (res) {
                            is GroupMutationResult.Success -> {
                                controls.update { state ->
                                    val current = state.groupManagementDialog ?: return@update state
                                    state.copy(
                                        groupManagementDialog = current.copy(
                                            showNewGroupInput = false,
                                            newGroupName = "",
                                            newGroupErrorRes = null,
                                            isSubmitting = false,
                                        ),
                                        snackbarMessageRes = R.string.msg_group_added,
                                    )
                                }
                            }
                            is GroupMutationResult.ValidationError -> {
                                controls.update { state ->
                                    val current = state.groupManagementDialog ?: return@update state
                                    state.copy(
                                        groupManagementDialog = current.copy(
                                            newGroupErrorRes = mapGroupValidationError(res.error),
                                            isSubmitting = false,
                                        ),
                                    )
                                }
                            }
                            GroupMutationResult.GroupNotFound -> {
                                controls.update { state ->
                                    state.copy(
                                        groupManagementDialog = state.groupManagementDialog?.copy(isSubmitting = false),
                                    )
                                }
                            }
                        }
                    },
                    onFailure = {
                        controls.update { state ->
                            state.copy(
                                groupManagementDialog = state.groupManagementDialog?.copy(
                                    isSubmitting = false,
                                    newGroupErrorRes = R.string.error_database_write_failed,
                                ),
                            )
                        }
                    },
                )
            }
        }
    }

    fun startRenameGroup(group: CustomerGroup) {
        controls.update { state ->
            val dialog = state.groupManagementDialog ?: return@update state
            state.copy(
                groupManagementDialog = dialog.copy(
                    editingGroup = group,
                    editingName = group.name,
                    editingErrorRes = null,
                ),
            )
        }
    }

    fun onEditingGroupNameChange(name: String) {
        controls.update { state ->
            val dialog = state.groupManagementDialog ?: return@update state
            state.copy(
                groupManagementDialog = dialog.copy(
                    editingName = name,
                    editingErrorRes = null,
                ),
            )
        }
    }

    fun cancelRenameGroup() {
        controls.update { state ->
            val dialog = state.groupManagementDialog ?: return@update state
            state.copy(
                groupManagementDialog = dialog.copy(
                    editingGroup = null,
                    editingName = "",
                    editingErrorRes = null,
                ),
            )
        }
    }

    fun confirmRenameGroup() {
        val dialog = controls.value.groupManagementDialog ?: return
        val target = dialog.editingGroup ?: return
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = groupMutationSubmitter.runIfIdle {
                controls.update { state ->
                    val current = state.groupManagementDialog ?: return@update state
                    state.copy(groupManagementDialog = current.copy(isSubmitting = true, editingErrorRes = null))
                }
                runCatchingSafe {
                    repository.renameGroup(groupId = target.id, newName = dialog.editingName)
                }
            }
            if (attempt is SubmitAttempt.Executed) {
                attempt.value.fold(
                    onSuccess = { res ->
                        when (res) {
                            is GroupMutationResult.Success -> {
                                controls.update { state ->
                                    val current = state.groupManagementDialog ?: return@update state
                                    state.copy(
                                        groupManagementDialog = current.copy(
                                            editingGroup = null,
                                            editingName = "",
                                            editingErrorRes = null,
                                            isSubmitting = false,
                                        ),
                                        snackbarMessageRes = R.string.msg_group_renamed,
                                    )
                                }
                            }
                            is GroupMutationResult.ValidationError -> {
                                controls.update { state ->
                                    val current = state.groupManagementDialog ?: return@update state
                                    state.copy(
                                        groupManagementDialog = current.copy(
                                            editingErrorRes = mapGroupValidationError(res.error),
                                            isSubmitting = false,
                                        ),
                                    )
                                }
                            }
                            GroupMutationResult.GroupNotFound -> {
                                controls.update { state ->
                                    val current = state.groupManagementDialog ?: return@update state
                                    state.copy(
                                        groupManagementDialog = current.copy(
                                            editingGroup = null,
                                            editingName = "",
                                            editingErrorRes = null,
                                            isSubmitting = false,
                                        ),
                                    )
                                }
                            }
                        }
                    },
                    onFailure = {
                        controls.update { state ->
                            state.copy(
                                groupManagementDialog = state.groupManagementDialog?.copy(
                                    isSubmitting = false,
                                    editingErrorRes = R.string.error_database_write_failed,
                                ),
                            )
                        }
                    },
                )
            }
        }
    }

    fun requestDeleteGroup(group: CustomerGroup) {
        controls.update { state ->
            val dialog = state.groupManagementDialog ?: return@update state
            state.copy(groupManagementDialog = dialog.copy(deletingGroup = group))
        }
    }

    fun cancelDeleteGroup() {
        controls.update { state ->
            val dialog = state.groupManagementDialog ?: return@update state
            state.copy(groupManagementDialog = dialog.copy(deletingGroup = null))
        }
    }

    fun confirmDeleteGroup() {
        val dialog = controls.value.groupManagementDialog ?: return
        val target = dialog.deletingGroup ?: return
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = groupMutationSubmitter.runIfIdle {
                controls.update { state ->
                    val current = state.groupManagementDialog ?: return@update state
                    state.copy(groupManagementDialog = current.copy(isSubmitting = true))
                }
                runCatchingSafe {
                    repository.deleteGroup(groupId = target.id)
                }
            }
            if (attempt is SubmitAttempt.Executed) {
                attempt.value.fold(
                    onSuccess = { res ->
                        controls.update { state ->
                            val current = state.groupManagementDialog
                            state.copy(
                                selectedGroupId = if (state.selectedGroupId == target.id) null else state.selectedGroupId,
                                groupManagementDialog = current?.copy(
                                    deletingGroup = null,
                                    isSubmitting = false,
                                ),
                                snackbarMessageRes = if (res is DeleteGroupResult.Deleted) {
                                    R.string.msg_group_deleted
                                } else {
                                    null
                                },
                            )
                        }
                    },
                    onFailure = {
                        controls.update { state ->
                            state.copy(
                                groupManagementDialog = state.groupManagementDialog?.copy(
                                    deletingGroup = null,
                                    isSubmitting = false,
                                ),
                                snackbarMessageRes = R.string.error_database_write_failed,
                            )
                        }
                    },
                )
            }
        }
    }

    fun clearSnackbarMessage() {
        controls.update { it.copy(snackbarMessageRes = null) }
    }

    companion object {
        @StringRes
        fun mapGroupValidationError(error: CustomerGroupValidationError): Int = when (error) {
            CustomerGroupValidationError.BLANK_NAME -> R.string.error_group_name_blank
            CustomerGroupValidationError.NAME_TOO_LONG -> R.string.error_group_name_too_long
            CustomerGroupValidationError.DUPLICATE_NAME -> R.string.error_group_name_duplicate
        }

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
