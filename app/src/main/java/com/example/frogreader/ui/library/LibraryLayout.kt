package com.example.frogreader.ui.library

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.LibraryViewMode

// Numbers below come straight from the 412x916dp design mock, 1:1.
internal fun libraryColumnGap(columns: Int) = when (columns) {
    3 -> 12.dp
    4 -> 9.dp
    else -> 7.dp
}

internal fun libraryRowGap(columns: Int) = when (columns) {
    3 -> 18.dp
    4 -> 15.dp
    else -> 13.dp
}

// The bar and its background reverse together, retaining velocity on quick direction changes.
internal fun libraryDockMotion(visible: Boolean) = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = if (visible) 720f else 600f,
    visibilityThreshold = .002f,
)

// Fast scrolling can outrun the time-based spring. Give both bars a shared
// lower bound based on actual consumed pixels, without relaying out the books.
@Stable
internal class LibraryBarMotion(private val hidden: State<Float>) {
    var limit by mutableStateOf<State<Float>?>(null)
    var bottomClearance by mutableStateOf<State<Int>?>(null)
    private var pushed by androidx.compose.runtime.mutableFloatStateOf(0f)
    private var generation = 0
    val value: Float get() = maxOf(hidden.value, pushed).coerceIn(0f, limit?.value ?: 1f)

    fun push(distance: Float, height: Float) {
        if (distance <= 0f || height <= 0f) return
        generation++
        if (pushed < 1f) pushed = (pushed + distance / height).coerceAtMost(1f)
    }

    suspend fun release() {
        // Leave ordinary spring reversals alone. A new drag invalidates any
        // pending animation frame even before the next composition cancels it.
        if (pushed <= hidden.value) return reset()
        val token = ++generation
        pushed = value
        if (pushed == 0f) return
        androidx.compose.animation.core.animate(pushed, 0f, animationSpec = libraryDockMotion(true)) { v, _ ->
            if (generation == token) pushed = v
        }
    }

    fun reset() {
        generation++
        pushed = 0f
    }
}

internal val LocalLibraryBarMotion = androidx.compose.runtime.staticCompositionLocalOf<LibraryBarMotion?> { null }

internal fun gridTileCorner(columns: Int): Dp = when (columns) {
    3 -> 14.dp
    4 -> 11.dp
    else -> 9.dp
}

internal fun libraryHeaderColumns(mode: LibraryViewMode, columns: Int): Int =
    if (mode == LibraryViewMode.LIST) 3 else columns.coerceIn(3, 5)

internal fun libraryHeaderCorner(mode: LibraryViewMode, columns: Int): Dp =
    gridTileCorner(libraryHeaderColumns(mode, columns))

internal val ShelfTileShape = RoundedCornerShape(14.dp)

internal val MiniCoverShape = RoundedCornerShape(7.dp)

