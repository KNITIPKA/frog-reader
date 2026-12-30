package com.example.frogreader.ui.settings

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

/**
 * The backup or restore that is running, for as long as the app lives: leaving Settings must neither throw a finished
 * archive away nor stop a restore halfway. Coming back shows how far it is, or how it ended.
 */
internal class BackupOperation(private val scope: CoroutineScope) {
    val state = MutableStateFlow<BackupViewModel.State>(BackupViewModel.State.Idle)
    private val single = Mutex()
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    /** One at a time, and there is no pretend cancel: later taps are ignored until this one is complete. */
    fun start(block: suspend () -> Unit) {
        if (!single.tryLock()) return
        _running.value = true
        scope.launch {
            try {
                block()
            } finally {
                _running.value = false
                single.unlock()
            }
        }
    }

    /** A result nobody dismissed is old news on the next visit. */
    fun leave() {
        if (!_running.value) state.value = BackupViewModel.State.Idle
    }
}
