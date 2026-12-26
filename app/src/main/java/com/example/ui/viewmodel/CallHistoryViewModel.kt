package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.bluetooth.ConnectedPeer
import com.example.data.local.entities.CallHistoryEntity
import com.example.data.local.entities.CallHistoryStatus
import com.example.data.local.entities.CallType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class CallHistoryFilter(val label: String) {
    ALL("All"),
    MISSED("Missed"),
    INCOMING("Incoming"),
    OUTGOING("Outgoing"),
}

class CallHistoryViewModel(
    private val container: AppContainer,
) : ViewModel() {
    private val _filter = MutableStateFlow(CallHistoryFilter.ALL)
    val filter: StateFlow<CallHistoryFilter> = _filter.asStateFlow()

    val connectedPeers: StateFlow<List<ConnectedPeer>> = container.connectionManager.connectedPeers

    val calls: StateFlow<List<CallHistoryEntity>> = combine(
        container.callHistoryRepository.allCalls,
        _filter,
    ) { allCalls, activeFilter ->
        when (activeFilter) {
            CallHistoryFilter.ALL -> allCalls
            CallHistoryFilter.MISSED -> allCalls.filter {
                it.callStatus == CallHistoryStatus.MISSED ||
                    it.callStatus == CallHistoryStatus.REJECTED ||
                    it.callStatus == CallHistoryStatus.FAILED
            }
            CallHistoryFilter.INCOMING -> allCalls.filter { it.callType == CallType.INCOMING }
            CallHistoryFilter.OUTGOING -> allCalls.filter { it.callType == CallType.OUTGOING }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    fun setFilter(filter: CallHistoryFilter) {
        _filter.value = filter
    }

    fun deleteCall(callId: String) {
        viewModelScope.launch {
            container.callHistoryRepository.deleteCall(callId)
        }
    }

    fun clearAll() {
        viewModelScope.launch {
            container.callHistoryRepository.clearAll()
        }
    }
}
