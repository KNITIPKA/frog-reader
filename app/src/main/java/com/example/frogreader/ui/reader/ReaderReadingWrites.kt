package com.example.frogreader.ui.reader

/** Failed operations stay at the front, so completion cannot overtake unsaved time. */
internal class ReaderReadingWriteQueue {
    private val writes = ArrayDeque<suspend () -> Unit>()
    private var draining = false
    val isEmpty: Boolean get() = writes.isEmpty()
    fun add(write: suspend () -> Unit) { writes.addLast(write) }

    /**
     * One at a time: a write may queue another and ask for a drain itself while it is still at the front. Going
     * through the queue again from there would run it twice, so the drain already under way takes the new one too.
     */
    suspend fun drain() {
        if (draining) return
        draining = true
        try {
            while (writes.isNotEmpty()) {
                writes.first().invoke()
                writes.removeFirst()
            }
        } finally {
            draining = false
        }
    }
}
