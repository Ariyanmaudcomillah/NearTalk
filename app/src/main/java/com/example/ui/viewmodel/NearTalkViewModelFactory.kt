package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.AppContainer

class NearTalkViewModelFactory(
    private val container: AppContainer,
) : ViewModelProvider.Factory {
    val appContainer: AppContainer get() = container

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return when {
            modelClass.isAssignableFrom(MainViewModel::class.java) -> MainViewModel(container) as T
            modelClass.isAssignableFrom(NearbyViewModel::class.java) -> NearbyViewModel(container) as T
            modelClass.isAssignableFrom(ChatListViewModel::class.java) -> ChatListViewModel(container) as T
            modelClass.isAssignableFrom(ChatViewModel::class.java) -> ChatViewModel(container) as T
            modelClass.isAssignableFrom(CallHistoryViewModel::class.java) -> CallHistoryViewModel(container) as T
            modelClass.isAssignableFrom(SettingsViewModel::class.java) -> SettingsViewModel(container) as T
            modelClass.isAssignableFrom(RadarViewModel::class.java) -> RadarViewModel(container) as T
            modelClass.isAssignableFrom(FindFriendViewModel::class.java) -> FindFriendViewModel(container) as T
            modelClass.isAssignableFrom(WatchTogetherViewModel::class.java) -> WatchTogetherViewModel(container) as T
            modelClass.isAssignableFrom(LocationViewModel::class.java) -> LocationViewModel(container) as T
            modelClass.isAssignableFrom(FastShareViewModel::class.java) -> FastShareViewModel(container) as T
            else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
