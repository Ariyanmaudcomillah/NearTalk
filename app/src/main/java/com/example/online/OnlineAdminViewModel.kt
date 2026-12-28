package com.example.online

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OnlineAdminUiState(
    val isLoading: Boolean = false,
    val snapshot: AdminDashboardSnapshot = AdminDashboardSnapshot(),
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

class OnlineAdminViewModel(
    private val onlineRepo: OnlineRepository,
) : ViewModel() {

    private val adminRepo = OnlineAdminRepository(onlineRepo)

    private val _uiState = MutableStateFlow(OnlineAdminUiState())
    val uiState: StateFlow<OnlineAdminUiState> = _uiState.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            adminRepo.loadDashboard()
                .onSuccess { snap ->
                    _uiState.update { it.copy(isLoading = false, snapshot = snap) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "Failed to load admin data") }
                }
        }
    }

    fun updateReportStatus(reportId: String, status: String) {
        viewModelScope.launch {
            adminRepo.updateReportStatus(reportId, status)
                .onSuccess {
                    _uiState.update { it.copy(statusMessage = "Report marked $status") }
                    refresh()
                }
                .onFailure { e -> _uiState.update { it.copy(errorMessage = e.message) } }
        }
    }

    fun updateUserStatus(userId: String, status: String) {
        viewModelScope.launch {
            adminRepo.updateUserStatus(userId, status)
                .onSuccess {
                    _uiState.update { it.copy(statusMessage = "User set to $status") }
                    refresh()
                }
                .onFailure { e -> _uiState.update { it.copy(errorMessage = e.message) } }
        }
    }

    fun deleteModerationEvent(eventId: String) {
        viewModelScope.launch {
            adminRepo.deleteModerationEvent(eventId)
                .onSuccess {
                    _uiState.update { it.copy(statusMessage = "Moderation event deleted") }
                    refresh()
                }
                .onFailure { e -> _uiState.update { it.copy(errorMessage = e.message) } }
        }
    }

    fun saveSettings(
        adminUid: String,
        retentionHours: Int,
        maxMessageLength: Int,
        queueExpiryMinutes: Int,
        rateLimitPerMinute: Int,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            adminRepo.saveSettings(adminUid, retentionHours, maxMessageLength, queueExpiryMinutes, rateLimitPerMinute)
                .onSuccess {
                    _uiState.update { it.copy(isLoading = false, statusMessage = "Settings saved") }
                    refresh()
                }
                .onFailure { e -> _uiState.update { it.copy(isLoading = false, errorMessage = e.message) } }
        }
    }

    fun cleanExpired(adminUid: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            adminRepo.cleanExpiredData(adminUid)
                .onSuccess { count ->
                    _uiState.update { it.copy(isLoading = false, statusMessage = "Cleaned $count expired records") }
                    refresh()
                }
                .onFailure { e -> _uiState.update { it.copy(isLoading = false, errorMessage = e.message) } }
        }
    }

    fun wipeLegacyData(adminUid: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            adminRepo.wipeLegacyData(adminUid)
                .onSuccess { count ->
                    _uiState.update { it.copy(isLoading = false, statusMessage = "Wiped $count legacy documents (admin kept)") }
                    refresh()
                }
                .onFailure { e -> _uiState.update { it.copy(isLoading = false, errorMessage = e.message) } }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }
}
