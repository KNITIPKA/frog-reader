package com.example.frogreader.data.importing

import android.system.ErrnoException
import android.system.OsConstants
import com.example.frogreader.data.parser.BookTooLargeException
import com.example.frogreader.data.parser.ProtectedBookException
import java.io.FileNotFoundException

/** A file that did not become a book, and why, in the terms the user can act on. */
data class ImportFailure(val fileName: String, val reason: Reason) {
    enum class Reason {
        /** Copy-protected by the shop it was bought in. */
        PROTECTED,
        TOO_LARGE,

        /** The file is gone, or the app it lives in no longer lets us read it. */
        UNAVAILABLE,

        /** The phone has no room left. */
        NO_SPACE,

        /** Damaged, or not a book at all. */
        UNREADABLE,
    }

    companion object {
        fun reasonOf(error: Throwable): Reason {
            val causes = generateSequence(error) { it.cause }.take(8).toList()
            return when {
                causes.any { it is ProtectedBookException } -> Reason.PROTECTED
                causes.any { it is BookTooLargeException || it is OutOfMemoryError } -> Reason.TOO_LARGE
                causes.any { (it is ErrnoException && it.errno == OsConstants.ENOSPC) || it.message?.contains("ENOSPC") == true } ->
                    Reason.NO_SPACE
                causes.any { it is FileNotFoundException || it is SecurityException } -> Reason.UNAVAILABLE
                else -> Reason.UNREADABLE
            }
        }
    }
}
