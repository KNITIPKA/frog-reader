package com.example.frogreader.data

import java.io.File

/**
 * While a backup copies the files of the library, those that stop being needed are deleted after it, not under it.
 * Deleting and editing books goes on as usual meanwhile.
 */
internal class AssetHold {
    private data class Stamp(val modified: Long, val length: Long)

    /** What one backup needs: everything, until it has listed its files. */
    internal inner class Hold {
        private var files: Set<File>? = null

        fun needs(file: File) = files?.contains(file) ?: true

        /** Whatever is not listed goes at once: every highlight in a PDF leaves a whole old copy of it behind. */
        fun only(listed: Collection<File>) = synchronized(this@AssetHold) {
            files = listed.toSet()
            release()
        }
    }

    private val waiting = LinkedHashMap<File, Stamp>()
    private val holds = ArrayList<Hold>()

    fun delete(file: File): Boolean = synchronized(this) {
        if (holds.none { it.needs(file) }) return file.delete()
        if (!file.isFile) return false
        waiting[file] = Stamp(file.lastModified(), file.length())
        true
    }

    suspend fun <T> during(work: suspend (Hold) -> T): T {
        val hold = Hold()
        synchronized(this) { holds += hold }
        try {
            return work(hold)
        } finally {
            synchronized(this) {
                holds -= hold
                release()
            }
        }
    }

    private fun release() {
        val free = waiting.entries.iterator()
        while (free.hasNext()) {
            val (file, stamp) = free.next()
            if (holds.any { it.needs(file) }) continue
            // A file written anew under the same name is somebody's again.
            if (Stamp(file.lastModified(), file.length()) == stamp) file.delete()
            free.remove()
        }
    }
}
