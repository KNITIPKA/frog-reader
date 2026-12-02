package com.example.frogreader.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.StorageClearResult
import com.example.frogreader.data.StorageOptimizationResult
import com.example.frogreader.data.StorageRepository
import com.example.frogreader.data.StorageSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

/**
 * Thin operational seam so [StorageViewModel] can be tested deterministically
 * without touching disk or Room while production wires [StorageRepository].
 */
internal interface StorageOperations {
    suspend fun measure(): StorageSnapshot
    suspend fun clearReaderCache(): StorageClearResult
    suspend fun optimizeExistingLibrary(
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): StorageOptimizationResult
}

private class RepositoryStorageOperations(
    private val repository: StorageRepository,
) : StorageOperations {
    override suspend fun measure(): StorageSnapshot = repository.measure()

    override suspend fun clearReaderCache(): StorageClearResult = repository.clearReaderCache()

    override suspend fun optimizeExistingLibrary(
        onProgress: (done: Int, total: Int) -> Unit,
    ): StorageOptimizationResult = repository.optimizeExistingLibrary(onProgress)
}

sealed interface StorageOperation {
    data object Idle : StorageOperation
    data object ClearingCache : StorageOperation
    data class Optimizing(val done: Int, val total: Int) : StorageOperation
}

data class StorageUiState(
    val snapshot: StorageSnapshot? = null,
    val isMeasuring: Boolean = false,
    val activeOperation: StorageOperation = StorageOperation.Idle,
    val loadError: String? = null,
) {
    val isBusy: Boolean
        get() = activeOperation != StorageOperation.Idle
}

enum class StorageFailureAction {
    CLEAR_CACHE,
    OPTIMIZE,
}

sealed interface StorageEvent {
    data class CacheCleared(val freedBytes: Long) : StorageEvent
    data class LibraryOptimized(
        val fb2Compressed: Int,
        val coversOptimized: Int,
        val freedBytes: Long,
    ) : StorageEvent
    data class OperationFailed(
        val action: StorageFailureAction,
        val message: String,
    ) : StorageEvent
}

/**
 * Drives the Storage settings screen: measuring disk usage, clearing
 * regenerable reader caches, and compacting legacy FB2/cover files with live
 * progress and single-flight concurrency protection.
 */
class StorageViewModel internal constructor(
    private val operations: StorageOperations,
) : ViewModel() {

    constructor(repository: StorageRepository) : this(RepositoryStorageOperations(repository))

    private val _uiState = MutableStateFlow(StorageUiState())
    val uiState: StateFlow<StorageUiState> = _uiState.asStateFlow()

    private val _events = Channel<StorageEvent>(Channel.BUFFERED)
    val events: Flow<StorageEvent> = _events.receiveAsFlow()

    private val operationMutex = Mutex()
    private var measureJob: Job? = null
    private var snapshotGeneration = 0L

    /**
     * Measures current storage usage unless a mutation is already in progress
     * or a measurement is already running.
     */
    fun refresh() {
        if (operationMutex.isLocked || measureJob?.isActive == true) return
        val generation = ++snapshotGeneration
        measureJob = viewModelScope.launch {
            _uiState.update { it.copy(isMeasuring = true, loadError = null) }
            try {
                val measured = operations.measure()
                if (generation == snapshotGeneration) {
                    _uiState.update {
                        it.copy(
                            snapshot = measured,
                            isMeasuring = false,
                            loadError = null,
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                if (generation == snapshotGeneration) {
                    _uiState.update { it.copy(isMeasuring = false) }
                }
                throw cancelled
            } catch (error: Exception) {
                if (generation == snapshotGeneration) {
                    _uiState.update {
                        it.copy(
                            isMeasuring = false,
                            loadError = error.readable(),
                        )
                    }
                }
            } finally {
                if (generation == snapshotGeneration) {
                    measureJob = null
                }
            }
        }
    }

    /** Losslessly clears regenerable reader caches and emits a summary snackbar event. */
    fun clearReaderCache() {
        launchExclusiveOperation(
            initialOperation = StorageOperation.ClearingCache,
            failureAction = StorageFailureAction.CLEAR_CACHE,
        ) {
            val result = operations.clearReaderCache()
            _uiState.update {
                it.copy(
                    snapshot = result.snapshot,
                    loadError = null,
                )
            }
            _events.trySend(StorageEvent.CacheCleared(result.freedBytes))
        }
    }

    /** Compacts uncompressed FB2 files and oversized covers with live progress. */
    fun optimizeExistingLibrary() {
        val expectedTotal = _uiState.value.snapshot?.optimization?.totalItems ?: 0
        launchExclusiveOperation(
            initialOperation = StorageOperation.Optimizing(done = 0, total = expectedTotal),
            failureAction = StorageFailureAction.OPTIMIZE,
        ) {
            val result = operations.optimizeExistingLibrary { done, total ->
                _uiState.update { current ->
                    if (current.activeOperation is StorageOperation.Optimizing) {
                        current.copy(activeOperation = StorageOperation.Optimizing(done = done, total = total))
                    } else {
                        current
                    }
                }
            }
            _uiState.update {
                it.copy(
                    snapshot = result.snapshot,
                    loadError = null,
                )
            }
            _events.trySend(
                StorageEvent.LibraryOptimized(
                    fb2Compressed = result.fb2Compressed,
                    coversOptimized = result.coversOptimized,
                    freedBytes = result.freedBytes,
                ),
            )
        }
    }

    private fun launchExclusiveOperation(
        initialOperation: StorageOperation,
        failureAction: StorageFailureAction,
        block: suspend () -> Unit,
    ) {
        if (!operationMutex.tryLock()) return
        // Supersede any in-flight measurement so stale disk reads cannot overwrite
        // the fresh post-operation snapshot.
        snapshotGeneration++
        measureJob?.cancel()
        measureJob = null
        _uiState.update {
            it.copy(
                isMeasuring = false,
                activeOperation = initialOperation,
            )
        }
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _events.trySend(StorageEvent.OperationFailed(failureAction, error.readable()))
            } finally {
                _uiState.update { it.copy(activeOperation = StorageOperation.Idle) }
                operationMutex.unlock()
            }
        }
    }

    private fun Throwable.readable(): String =
        message?.takeIf { it.isNotBlank() } ?: (this::class.simpleName ?: "unknown error")

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as FrogReaderApp
                StorageViewModel(StorageRepository(app, app.bookRepository))
            }
        }
    }
}
