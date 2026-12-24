package com.example.frogreader.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.ReadingStats
import com.example.frogreader.data.SettingsRepository
import com.example.frogreader.data.StatsRepository
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class StatsViewModel(
    statsRepository: StatsRepository,
    settingsRepository: SettingsRepository,
    bookRepository: BookRepository,
) : ViewModel() {

    val stats: StateFlow<ReadingStats> = statsRepository.stats

    /** Null until read: standing in with the default goal would draw every ring wrong for a moment. */
    val appSettings: StateFlow<AppSettings?> = settingsRepository.appSettings
        .stateIn(viewModelScope, SharingStarted.Eagerly, settingsRepository.latestAppSettings)

    val readingLog = bookRepository.readingLog
    val today = flow {
        while (true) {
            emit(LocalDate.now())
            delay(30_000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocalDate.now())

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as FrogReaderApp
                StatsViewModel(app.statsRepository, app.settingsRepository, app.bookRepository)
            }
        }
    }
}
