package com.example.frogreader.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.BackupFrequency
import com.example.frogreader.data.FailedBackup
import com.example.frogreader.data.SettingsRepository
import com.example.frogreader.data.keepsRunning
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal data class SettingsState(
    val app: AppSettings,
    val backupFrequency: BackupFrequency,
    val lastBackupAt: Long?,
    val backupProblem: FailedBackup?,
)

class SettingsViewModel(private val settingsRepository: SettingsRepository) : ViewModel() {

    /** Null until read from disk. */
    internal val state: StateFlow<SettingsState?> = combine(
        settingsRepository.appSettings,
        settingsRepository.backupFrequency,
        settingsRepository.lastBackupAt,
        settingsRepository.backupProblem,
        ::SettingsState,
    ).stateIn(viewModelScope, SharingStarted.Eagerly, settingsRepository.latestAppSettings?.let {
        SettingsState(it, settingsRepository.latestBackupFrequency, settingsRepository.latestBackupAt, settingsRepository.latestBackupProblem)
    })

    fun update(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { keepsRunning { settingsRepository.updateApp(transform) } }
    }

    fun setShowReaderLoadHud(enabled: Boolean) {
        viewModelScope.launch { keepsRunning { settingsRepository.setShowReaderLoadHud(enabled) } }
    }

    /** External-app dialogs await persistence so a failed choice stays editable and is reported. */
    suspend fun saveExternalApp(transform: (AppSettings) -> AppSettings) {
        settingsRepository.updateApp(transform)
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as FrogReaderApp
                SettingsViewModel(app.settingsRepository)
            }
        }
    }
}
