package com.example.frogreader.data

import android.content.Context
import android.os.Looper
import androidx.room3.withReadTransaction
import androidx.room3.withWriteTransaction
import com.example.frogreader.data.db.DatabaseManager
import com.example.frogreader.data.db.buildReadingStats
import com.example.frogreader.data.db.toEntities
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import com.example.frogreader.data.model.GoalHistory
import java.time.LocalDate

/** Per-day reading time, keyed by ISO date ("2026-07-09"). */
@Serializable
data class ReadingStats(
    val dailySeconds: Map<String, Long> = emptyMap(),
    /** End of the latest qualified foreground reading. */
    val lastReadAtMillis: Long? = null,
) {
    fun secondsOn(date: LocalDate): Long = dailySeconds[date.toString()] ?: 0L
}

class StatsRepository(
    context: Context? = null,
    filesRootOverride: File? = null,
    private val asyncInitialLoad: Boolean = false,
) {
    private val filesRoot: File = filesRootOverride
        ?: requireNotNull(context) { "StatsRepository needs a Context or a files root" }.filesDir
    private val mutex = Mutex()
    private val loadLock = Any()
    private val warmupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var loaded = false

    @Volatile
    private var initialLoadDeferred: Deferred<Unit>? = null

    internal var isOnMainThreadForTests: (() -> Boolean)? = null

    private fun isOnMainThread(): Boolean =
        isOnMainThreadForTests?.invoke() ?: runCatching {
            Looper.getMainLooper()?.thread === Thread.currentThread()
        }.getOrDefault(false)

    private val _isLoaded = MutableStateFlow(!asyncInitialLoad)
    val isLoaded: StateFlow<Boolean> get() = _isLoaded.asStateFlow()

    private val _stats = MutableStateFlow(ReadingStats())
    val stats: StateFlow<ReadingStats>
        get() {
            if (!loaded) {
                if (asyncInitialLoad && isOnMainThread()) {
                    startWarmup()
                } else {
                    loadInitialStatsBlocking()
                }
            }
            return _stats.asStateFlow()
        }

    /**
     * Starts loading initial reading stats asynchronously on `Dispatchers.IO`.
     * Idempotent: repeated calls share the same in-flight or completed [Deferred].
     */
    fun startWarmup(scope: CoroutineScope = warmupScope): Deferred<Unit> {
        if (loaded) return COMPLETED_UNIT
        initialLoadDeferred?.takeIf { !it.isCancelled }?.let { return it }
        synchronized(loadLock) {
            if (loaded) return COMPLETED_UNIT
            initialLoadDeferred?.takeIf { !it.isCancelled }?.let { return it }
            var self: Deferred<Unit>? = null
            val deferred = scope.async(Dispatchers.IO) {
                try {
                    loadInitialStatsSuspend()
                } catch (e: Throwable) {
                    synchronized(loadLock) {
                        if (initialLoadDeferred === self) {
                            initialLoadDeferred = null
                        }
                    }
                    throw e
                }
            }
            self = deferred
            initialLoadDeferred = deferred
            return deferred
        }
    }

    /** Suspends without `runBlocking` until initial reading stats have been loaded. */
    suspend fun awaitLoaded() {
        if (loaded) return
        startWarmup().await()
    }

    private suspend fun loadInitialStatsSuspend() {
        mutex.withLock {
            if (loaded) return
            val initial = DatabaseManager.withSwapLock(filesRoot) { db ->
                db.withReadTransaction {
                    val dao = db.statsAndAchievementsDao()
                    buildReadingStats(dao.getAllDailyStats(), dao.getStatsMeta())
                }
            }
            _stats.value = initial
            loaded = true
            _isLoaded.value = true
        }
    }

    private fun loadInitialStatsBlocking() {
        if (loaded) return
        runBlocking(Dispatchers.IO) {
            startWarmup().await()
        }
    }

    suspend fun addSeconds(date: LocalDate, seconds: Long, lastReadAtMillis: Long? = null) {
        if (seconds <= 0) return
        withContext(Dispatchers.IO) {
            mutex.withLock {
                // Publish the committed database state so another writer's increments are retained.
                val updated = DatabaseManager.withSwapLock(filesRoot) { db ->
                    db.withWriteTransaction {
                        val dao = db.statsAndAchievementsDao()
                        dao.addReadingSecondsForDate(
                            isoDate = date.toString(),
                            deltaSeconds = seconds,
                            lastReadAtMillis = lastReadAtMillis,
                        )
                        buildReadingStats(dao.getAllDailyStats(), dao.getStatsMeta())
                    }
                }
                _stats.value = updated
                loaded = true
                _isLoaded.value = true
            }
        }
    }

    /** Caller holds BookRepository's write lock; publish both models after its shared transaction. */
    internal suspend fun updateWithBookTransaction(
        bookFilesRoot: File,
        block: suspend () -> ReadingStats,
    ) {
        require(filesRoot.canonicalFile == bookFilesRoot.canonicalFile) { "Reading counters must share one database." }
        mutex.withLock {
            _stats.value = block()
            loaded = true
            _isLoaded.value = true
        }
    }

    /** Swaps the whole history in SQLite. */
    suspend fun replaceAll(replacement: ReadingStats) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val (daily, meta) = replacement.toEntities()
                DatabaseManager.withSwapLock(filesRoot) { db ->
                    db.withWriteTransaction {
                        db.statsAndAchievementsDao().replaceAllStats(daily, meta)
                    }
                }
                _stats.value = replacement
                loaded = true
                _isLoaded.value = true
            }
        }
    }

    /** Reloads stats from the active SQLite database (e.g. after hot-swap backup restore). */
    suspend fun reloadFromDatabase() = withContext(Dispatchers.IO) {
        mutex.withLock { reloadStatsLocked() }
    }

    private suspend fun reloadStatsLocked() {
        val reloaded = DatabaseManager.withSwapLock(filesRoot) { db ->
            db.withReadTransaction {
                val dao = db.statsAndAchievementsDao()
                buildReadingStats(dao.getAllDailyStats(), dao.getStatsMeta())
            }
        }
        _stats.value = reloaded
        loaded = true
        _isLoaded.value = true
    }

    /** Keep pending increments behind the restored database and its matching in-memory state. */
    internal suspend fun <T> withRestoreLock(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            val result = runCatching { block() }
            val refreshed = runCatching {
                withContext(NonCancellable) { reloadStatsLocked() }
            }
            result.exceptionOrNull()?.let { failure ->
                refreshed.exceptionOrNull()?.let(failure::addSuppressed)
                throw failure
            }
            refreshed.getOrThrow()
            result.getOrThrow()
        }
    }

    companion object {
        private val COMPLETED_UNIT: Deferred<Unit> = CompletableDeferred(Unit)
    }
}

/**
 * Consecutive days (ending today, or yesterday if today isn't counted yet)
 * that met the target in effect on each day.
 */
fun ReadingStats.streakDays(history: GoalHistory, today: LocalDate): Int {
    fun reached(day: LocalDate) = secondsOn(day) >= history.minutesOn(day) * 60L
    var streak = 0
    var day = today
    if (!reached(day)) day = day.minusDays(1)
    while (reached(day)) {
        streak++
        day = day.minusDays(1)
    }
    return streak
}
