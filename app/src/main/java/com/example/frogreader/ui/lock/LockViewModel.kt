package com.example.frogreader.ui.lock

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.example.frogreader.data.AppLockDelay

/**
 * Holds the unlocked flag across configuration changes (dies with the
 * process, so a fresh app start is always locked).
 */
class LockViewModel(
    private val clockMillis: () -> Long = SystemClock::elapsedRealtime,
) : ViewModel() {
    var unlocked by mutableStateOf(false)
    private var lastStoppedAtMillis: Long? = null

    /**
     * Starts one background interval; a later ON_START consumes it once. While locked there is nothing to count:
     * the system's own PIN screen covers the app too, and must not lock it again right after it was opened.
     */
    fun onAppStopped() {
        if (unlocked) lastStoppedAtMillis = clockMillis()
    }

    /** True when the coming ON_START will lock, so that not a single frame shows what is behind. */
    fun mustRelock(delay: AppLockDelay): Boolean {
        val stoppedAt = lastStoppedAtMillis ?: return false
        return delay == AppLockDelay.IMMEDIATE || clockMillis() - stoppedAt >= delay.durationMillis
    }

    fun onAppStarted(delay: AppLockDelay) {
        if (mustRelock(delay)) unlocked = false
        lastStoppedAtMillis = null
    }
}
