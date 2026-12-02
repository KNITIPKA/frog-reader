package com.example.frogreader.ui.reader.pdf

import android.content.Context
import androidx.pdf.PdfSandboxHandle
import androidx.pdf.SandboxedPdfLoader
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps AndroidX's isolated PDF sandbox process warm while the app is in the foreground and
 * contains PDF books, cutting cold process-fork latency when opening a PDF. Releases the binding
 * shortly after the app moves to the background or immediately on memory pressure.
 */
internal class PdfSandboxWarmup(
    private val context: Context,
    private val startInitialization: (Context) -> PdfSandboxHandle = { appContext ->
        SandboxedPdfLoader.startInitialization(appContext)
    },
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val backgroundReleaseDelayMillis: Long = DEFAULT_RELEASE_DELAY_MILLIS,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val lock = Any()
    private var startedActivities = 0
    private var shouldWarm = false
    private var handle: PdfSandboxHandle? = null
    private var warming = false
    private var releaseJob: Job? = null

    fun markPdfLibraryPresent() {
        val startNow = synchronized(lock) {
            shouldWarm = true
            startedActivities > 0 && handle == null && !warming
        }
        if (startNow) launchWarmup()
    }

    fun onActivityStarted() {
        val startNow = synchronized(lock) {
            startedActivities++
            releaseJob?.cancel()
            releaseJob = null
            shouldWarm && handle == null && !warming
        }
        if (startNow) launchWarmup()
    }

    fun onActivityStopped() {
        val scheduleRelease = synchronized(lock) {
            startedActivities = (startedActivities - 1).coerceAtLeast(0)
            startedActivities == 0 && (handle != null || warming)
        }
        if (scheduleRelease) {
            val job = scope.launch {
                delay(backgroundReleaseDelayMillis)
                releaseIfBackgrounded()
            }
            synchronized(lock) {
                releaseJob?.cancel()
                if (startedActivities == 0) releaseJob = job else job.cancel()
            }
        }
    }

    fun releaseNow() {
        val toClose = synchronized(lock) {
            releaseJob?.cancel()
            releaseJob = null
            warming = false
            handle.also { handle = null }
        }
        runCatching { toClose?.close() }
    }

    private fun releaseIfBackgrounded() {
        val toClose = synchronized(lock) {
            if (startedActivities > 0) return
            releaseJob = null
            warming = false
            handle.also { handle = null }
        }
        runCatching { toClose?.close() }
    }

    private fun launchWarmup() {
        synchronized(lock) {
            if (handle != null || warming || startedActivities <= 0) return
            warming = true
        }
        scope.launch {
            val created = runCatching { startInitialization(context.applicationContext ?: context) }.getOrNull()
            val discard = synchronized(lock) {
                warming = false
                if (created != null && startedActivities > 0 && handle == null) {
                    handle = created
                    null
                } else created
            }
            runCatching { discard?.close() }
        }
    }

    private companion object {
        const val DEFAULT_RELEASE_DELAY_MILLIS = 15_000L
    }
}
