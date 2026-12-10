package com.flowread.app.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.flowread.app.domain.AppSettings
import com.flowread.app.remoteAdminManager
import com.flowread.app.settingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = application.settingsRepository
    private val remote = application.remoteAdminManager

    init {
        remote.ensureStarted()
    }

    val settings = repository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppSettings(),
    )

    val remoteStatus = remote.status

    fun setAutoMic(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoMic(enabled) }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { repository.setSpeechRate(rate) }
    }

    fun setRemoteAdmin(enabled: Boolean) {
        viewModelScope.launch { repository.setRemoteAdmin(enabled) }
    }
}
