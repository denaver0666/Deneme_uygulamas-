package com.yunusemredogan.veresiye.ui.summary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yunusemredogan.veresiye.domain.repository.LedgerRepository
import com.yunusemredogan.veresiye.domain.summary.OverdueCustomerItem
import com.yunusemredogan.veresiye.domain.summary.SummaryCalculator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.util.TimeZone

data class OverdueCustomersUiState(
    val isLoaded: Boolean = false,
    val overdueTotalKurus: Long = 0L,
    val overdueCustomers: List<OverdueCustomerItem> = emptyList(),
    val groupNamesById: Map<Long, String> = emptyMap(),
)

class OverdueCustomersViewModel(
    repository: LedgerRepository,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val timeZoneProvider: () -> TimeZone = { TimeZone.getDefault() },
    computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    val uiState: StateFlow<OverdueCustomersUiState> = combine(
        repository.observeCustomersWithBalance(includeArchived = false),
        repository.observeActiveCustomerEntries(),
        repository.observeGroups(),
    ) { activeCustomers, activeEntries, groups ->
        val summary = SummaryCalculator.calculate(
            customers = activeCustomers.map { it.customer },
            entries = activeEntries,
            nowMillis = nowProvider(),
            timeZone = timeZoneProvider(),
        )
        OverdueCustomersUiState(
            isLoaded = true,
            overdueTotalKurus = summary.overdueTotalKurus,
            overdueCustomers = summary.overdueCustomers,
            groupNamesById = groups.associate { it.id to it.name },
        )
    }
        .flowOn(computeDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = OverdueCustomersUiState(),
        )

    companion object {
        fun provideFactory(
            repository: LedgerRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return OverdueCustomersViewModel(repository = repository) as T
            }
        }
    }
}
