package com.example.frogreader.ui.reader

import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Remembers on disk which book is being prepared. A book that takes the whole app down with it leaves its mark
 * behind; without one the library would prepare the same book, and fall again, at every start.
 *
 * [folder] belongs to one version of the app: the next version may well manage the book.
 */
internal class WarmupMarks(private val folder: File) {
    private val swept by lazy {
        folder.parentFile?.listFiles()?.forEach { if (it != folder) it.deleteRecursively() }
    }

    private val running = HashMap<String, Int>()

    /** Runs [work] unless [bookId] has already ended the app [AttemptsAllowed] times in a row. */
    suspend fun guard(bookId: String, work: suspend () -> Unit) {
        val mark = markOf(bookId)
        val allowed = withContext(Dispatchers.IO) {
            swept
            synchronized(running) {
                // The same book prepared for two reasons at once can only end the app once.
                val already = running[bookId] ?: 0
                val attempts = mark.failedAttempts()
                val allowed = already > 0 || attempts < AttemptsAllowed
                if (allowed) running[bookId] = already + 1
                if (allowed && already == 0) runCatching { folder.mkdirs(); mark.writeText("${attempts + 1}") }
                allowed
            }
        }
        if (!allowed) return
        try {
            work()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // Not even a lack of memory for a book nobody has opened may close the app. Opening the book will meet
            // the same problem and can say so.
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                synchronized(running) {
                    val left = (running.remove(bookId) ?: 1) - 1
                    if (left > 0) running[bookId] = left else mark.delete()
                }
            }
        }
    }

    /** The book was opened and read: whatever ended the app before was not its fault. */
    suspend fun forgive(bookId: String) = withContext(Dispatchers.IO) {
        synchronized(running) { if (bookId !in running) markOf(bookId).delete() }
    }

    suspend fun allows(bookId: String): Boolean = withContext(Dispatchers.IO) {
        markOf(bookId).failedAttempts() < AttemptsAllowed
    }

    private fun markOf(bookId: String) = File(folder, UUID.nameUUIDFromBytes(bookId.toByteArray()).toString())

    private fun File.failedAttempts(): Int = runCatching { if (isFile) readText().trim().toInt() else 0 }.getOrDefault(0)

    private companion object {
        /** The system may also have stopped the app at that very moment, which is not the fault of the book. */
        const val AttemptsAllowed = 2
    }
}
