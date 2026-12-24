package com.example.frogreader.ui.library

/** Gesture intent, independent of item count, scroll position and fling physics. */
internal class LibraryDockScrollState(
    private val hideThreshold: Float,
    private val showThreshold: Float,
) {
    var visible: Boolean = true
        private set
    private var distance = 0f

    fun onDrag(deltaY: Float, canHide: Boolean = true, contact: Boolean = false): Boolean {
        if (!deltaY.isFinite() || deltaY == 0f) return visible
        if ((distance < 0f && deltaY > 0f) || (distance > 0f && deltaY < 0f)) {
            distance = 0f
        }
        distance = (distance + deltaY).coerceIn(-hideThreshold, showThreshold)
        if (visible && canHide && deltaY < 0f && (contact || distance <= -hideThreshold)) {
            visible = false
            distance = 0f
        } else if (!visible && distance >= showThreshold) {
            visible = true
            distance = 0f
        }
        return visible
    }

    fun setVisible(value: Boolean) {
        visible = value
        endGesture()
    }

    fun endGesture() {
        distance = 0f
    }

    fun reset() {
        visible = true
        endGesture()
    }
}

/** Offsets share the grid's coordinate system, including negative top padding.
 * A null firstRowOffset means the initial row has left the viewport entirely. */
internal fun libraryBarLimit(firstRowOffset: Int?, viewportStart: Int, height: Int): Float {
    if (height <= 0) return 0f
    if (firstRowOffset == null) return 1f
    val rowTop = firstRowOffset - viewportStart
    return ((height - rowTop).toFloat() / height).coerceIn(0f, 1f)
}

/** A header moving flush with the first cover has no overlap yet. */
internal fun libraryHeaderShadowFraction(
    limit: Float, hidden: Float, height: Float, ramp: Float, profileProgress: Float,
): Float {
    val overlap = (limit - hidden) * height
    return (overlap / ramp).coerceIn(0f, 1f) * (1f - hidden) * (1f - profileProgress)
}

/** The last row clears the floating controls before the scroll reaches the end. */
internal fun libraryDockShadeFraction(
    height: Float, clearance: Int, ramp: Float, profileProgress: Float,
): Float = ((height - clearance) / ramp).coerceIn(0f, 1f) * (1f - profileProgress)

/**
 * While both ends are on screen, compare the actual content span (including
 * dock clearance) with the viewport. The top inset is deliberately excluded:
 * we need enough travel to move the first row all the way to the top.
 */
internal fun libraryCanCollapse(
    firstTop: Int, lastBottom: Int, afterPadding: Int, viewportHeight: Int,
): Boolean = lastBottom - firstTop + afterPadding >= viewportHeight

/** Interpolate only the shared navigation row. Library scroll state stays untouched. */
internal fun libraryDockHidden(hidden: Float, page: Float): Float =
    hidden * (1f - page.coerceIn(0f, 1f))
