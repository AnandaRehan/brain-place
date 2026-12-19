package com.ehan.brainplace.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ehan.brainplace.BrainPlaceApp
import com.ehan.brainplace.data.settings.AppLanguage
import com.ehan.brainplace.data.settings.AppSettings
import com.ehan.brainplace.data.settings.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as BrainPlaceApp).container.settings

    val settings: StateFlow<AppSettings> = repository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    fun setSystemPrompt(value: String) {
        viewModelScope.launch { repository.setSystemPrompt(value.take(4000)) }
    }

    fun setTemperature(value: Float) {
        viewModelScope.launch { repository.setTemperature(value) }
    }

    fun setTopP(value: Float) {
        viewModelScope.launch { repository.setTopP(value) }
    }

    fun setMaxTokens(value: Int) {
        viewModelScope.launch { repository.setMaxTokens(value) }
    }

    fun setContextSize(value: Int) {
        viewModelScope.launch { repository.setContextSize(value) }
    }

    fun setThemeMode(value: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(value) }
    }

    fun setLanguage(value: AppLanguage) {
        viewModelScope.launch { repository.setLanguage(value) }
    }

    fun resetDefaults() {
        viewModelScope.launch { repository.resetDefaults() }
    }
}
