package com.example.frogreader.ui.reader

import android.content.Context
import androidx.core.content.edit

/**
 * How long this reader takes to decide about the way back. Learned on the phone from the times the button was used,
 * a handful of numbers without books or places, and never sent anywhere or put into a backup.
 */
class ReaderReturnHabits(saved: List<Long> = emptyList(), private val save: (List<Long>) -> Unit = {}) {
    private val decisions = ArrayDeque(saved.filter { it in 0..Longest }.takeLast(Remembered))

    /** How long the button waits over text that stands still. */
    val patience: Long
        get() {
            if (decisions.size < Enough) return Usual
            // Longer than nearly all of the decisions took, but one odd pause does not count.
            val slow = decisions.sorted()[(decisions.size - 1) * 9 / 10]
            return (slow * 3 / 2).coerceIn(Shortest, Longest)
        }

    /** The button was used [after] it stood there, or, when [missed], had to be brought back first. */
    fun used(after: Long, missed: Boolean) {
        val decision = (if (missed) patience else after).coerceIn(0, Longest)
        if (decisions.size == Remembered) decisions.removeFirst()
        decisions.addLast(decision)
        save(decisions.toList())
    }

    companion object {
        const val Usual = 10_000L
        const val Shortest = 6_000L
        const val Longest = 20_000L
        private const val Enough = 5
        private const val Remembered = 20
        private const val Key = "decisions"

        fun of(context: Context): ReaderReturnHabits {
            val prefs = context.getSharedPreferences("reader_return_habits", Context.MODE_PRIVATE)
            val saved = runCatching { prefs.getString(Key, null) }.getOrNull().orEmpty().split(',').mapNotNull(String::toLongOrNull)
            return ReaderReturnHabits(saved) { decisions -> prefs.edit { putString(Key, decisions.joinToString(",")) } }
        }
    }
}
