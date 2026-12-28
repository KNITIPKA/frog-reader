package com.example.frogreader.data.importing

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat

/**
 * The files another app hands over with "Open with" or "Share".
 *
 * Any app can send such an intent, so only `content://` addresses of others are taken. A `file://` one, or one of
 * our own provider, could name the app's private files and have the app read them for the sender.
 */
internal fun incomingFiles(intent: Intent, ownPackage: String): List<Uri> {
    val files = when (intent.action) {
        Intent.ACTION_VIEW -> listOf(intent.data)
        Intent.ACTION_SEND -> listOf(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE ->
            IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else -> emptyList()
    }
    return files.filterNotNull().filter { file ->
        // "10@authority" is the same provider seen from another user profile.
        val authority = file.authority?.substringAfterLast('@').orEmpty()
        file.scheme == ContentResolver.SCHEME_CONTENT && authority.isNotEmpty() &&
            authority != ownPackage && !authority.startsWith("$ownPackage.")
    }.distinct().take(MaxFiles)
}

private const val MaxFiles = 1_000
