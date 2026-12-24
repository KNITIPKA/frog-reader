package com.example.frogreader.ui.library

/** Position 0 is hidden, 1 fits the books and 2 fills the available viewport. */
internal class ShelfStops {
    var peek = 0f
    var full = 0f

    fun height(position: Float): Float =
        if (position <= 1f) position * peek else peek + (position - 1f) * (full - peek)

    fun move(position: Float, delta: Float): Float {
        if (full <= peek || peek <= 0f || !delta.isFinite()) return position
        return position((height(position) - delta).coerceIn(0f, full))
    }

    /** Where the panel is when this many pixels of it show. */
    fun position(height: Float): Float =
        if (height <= peek || full <= peek) height / peek.coerceAtLeast(1f) else 1f + (height - peek) / (full - peek)

    fun settle(position: Float, wasFull: Boolean, velocityDp: Float): Int = when {
        velocityDp < -750f -> if (position < 0.7f) 1 else 2
        position < 0.68f -> 0
        velocityDp > 750f -> if (wasFull) 1 else 0
        position >= (if (wasFull) 1.65f else 1.35f) -> 2
        else -> 1
    }
}
