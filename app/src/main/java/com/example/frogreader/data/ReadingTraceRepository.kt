package com.example.frogreader.data

import android.util.Log
import com.example.frogreader.data.db.DatabaseManager
import com.example.frogreader.data.db.InsightView
import com.example.frogreader.data.db.ReadingTrace
import com.example.frogreader.data.db.TraceDao
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Everything the reader left behind while reading, as Statistics looks at it. */
data class TraceHistory(
    /** Oldest first. */
    val traces: List<ReadingTrace> = emptyList(),
    val wordsRead: Long = 0,
    val views: Map<String, InsightView> = emptyMap(),
)

/**
 * Keeps the small events of reading on the phone. They only feed Statistics, so a failed write is dropped in silence:
 * it must never stand in the way of reading, unlike the reading time in [BookRepository].
 */
class ReadingTraceRepository(
    private val filesRoot: File,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    /** [traces] is asked for in the background: it may still have text to look through. */
    fun record(traces: () -> List<ReadingTrace>): Job = scope.launch {
        val rows = runCatching(traces).getOrNull()?.takeIf { it.isNotEmpty() } ?: return@launch
        write { append(rows) }
    }

    fun seen(kind: String, day: LocalDate): Job = quietly { seen(kind, day.toString()) }

    fun opened(kind: String): Job = quietly { opened(kind) }

    suspend fun history(limit: Int = MAX_TRACES): TraceHistory = withContext(Dispatchers.IO) {
        DatabaseManager.withSwapLock(filesRoot) { db ->
            val dao = db.traceDao()
            TraceHistory(dao.latest(limit).asReversed(), dao.wordsRead(), dao.views().associateBy { it.kind })
        }
    }

    private fun quietly(change: suspend TraceDao.() -> Unit): Job = scope.launch { write(change) }

    private suspend fun write(change: suspend TraceDao.() -> Unit) {
        try {
            DatabaseManager.withSwapLock(filesRoot) { db -> db.traceDao().change() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("ReadingTraces", "Not recorded: " + error.javaClass.simpleName)
        }
    }

    private companion object {
        /** About half a year of daily reading. */
        const val MAX_TRACES = 20_000
    }
}
