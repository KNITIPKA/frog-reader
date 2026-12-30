package com.example.frogreader.data

import android.util.Log
import kotlinx.coroutines.CancellationException
import java.io.IOException

/**
 * Stores a choice that is only a convenience. When the phone has no room for it, the choice goes back to what was
 * stored; the app must not close over it.
 */
internal suspend fun keepsRunning(store: suspend () -> Unit) {
    try {
        store()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: IOException) {
        Log.w("FrogReader", "Could not store a setting", failure)
    }
}
