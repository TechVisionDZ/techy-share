package com.techvisiondz.techyshare.presentation.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.techvisiondz.techyshare.domain.model.TransferRecord
import com.techvisiondz.techyshare.domain.repository.TransferHistoryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HistoryUiState(
    val records: List<TransferRecord> = emptyList(),
    val selectedTabIndex: Int = 0,
    val searchQuery: String = "",
    val showClearConfirmation: Boolean = false
) {
    val filteredRecords: List<TransferRecord>
        get() {
            val byTab = when (selectedTabIndex) {
                1 -> records.filter { !it.isIncoming }
                2 -> records.filter { it.isIncoming }
                else -> records
            }
            return if (searchQuery.isBlank()) {
                byTab
            } else {
                byTab.filter {
                    it.fileName.contains(searchQuery, ignoreCase = true) ||
                            it.peerDeviceName.contains(searchQuery, ignoreCase = true)
                }
            }
        }
}

class HistoryViewModel(
    private val historyRepository: TransferHistoryRepository
) : ViewModel() {

    private val _selectedTabIndex = MutableStateFlow(0)
    private val _searchQuery = MutableStateFlow("")
    private val _showClearConfirmation = MutableStateFlow(false)

    val uiState: StateFlow<HistoryUiState> = combine(
        historyRepository.getHistory(),
        _selectedTabIndex,
        _searchQuery,
        _showClearConfirmation
    ) { records, tabIndex, query, showDialog ->
        HistoryUiState(
            records = records,
            selectedTabIndex = tabIndex,
            searchQuery = query,
            showClearConfirmation = showDialog
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HistoryUiState()
    )

    fun selectTab(index: Int) {
        _selectedTabIndex.value = index
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun showClearConfirmationDialog() {
        _showClearConfirmation.value = true
    }

    fun hideClearConfirmationDialog() {
        _showClearConfirmation.value = false
    }

    fun confirmClearHistory() {
        viewModelScope.launch {
            historyRepository.clearHistory()
            _showClearConfirmation.value = false
        }
    }
}
