package com.techvisiondz.techyshare.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.techvisiondz.techyshare.connectivity.ConnectivityManager
import com.techvisiondz.techyshare.connectivity.model.ConnectivityState
import com.techvisiondz.techyshare.domain.model.TransferRecord
import com.techvisiondz.techyshare.domain.repository.TransferHistoryRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class HomeUiState(
    val connectivityState: ConnectivityState = ConnectivityState(),
    val recentTransfers: List<TransferRecord> = emptyList()
)

class HomeViewModel(
    connectivityManager: ConnectivityManager,
    historyRepository: TransferHistoryRepository
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = combine(
        connectivityManager.state,
        historyRepository.getHistory()
    ) { connState, history ->
        HomeUiState(
            connectivityState = connState,
            recentTransfers = history.take(5)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HomeUiState()
    )
}
