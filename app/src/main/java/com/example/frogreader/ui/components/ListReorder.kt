package com.example.frogreader.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import kotlin.math.max
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Where the row at [index] would stand if the drag ended now. */
internal fun indexAfterDrop(index: Int, from: Int, target: Int): Int = when {
    index == from -> target
    index in (from + 1)..target -> index - 1
    index in target until from -> index + 1
    else -> index
}

/**
 * How far a waiting row steps aside, in units of the dragged row's height. With [firstStays] the first card
 * never moves: while it is itself dragged its place stays reserved, so the rows below the drop point make
 * room instead.
 */
internal fun stepAside(index: Int, from: Int, target: Int, firstStays: Boolean): Int = when {
    index == from || target == from || firstStays && index == 0 -> 0
    firstStays && from == 0 -> if (index > target) 1 else 0
    index in (from + 1)..target -> -1
    index in target until from -> 1
    else -> 0
}

/**
 * Carrying a row of a lazy list to another place, the same in every list. The order changes once, on release:
 * until then the other rows only step aside visually, and nothing changes size or place under the finger.
 *
 * The held row is painted where the finger is, whatever happens to its slot: the list may scroll it far away.
 * On release every visible row flies from where it was painted to its new slot. The flight is computed in
 * viewport coordinates, so a new order, new heights and a scroll correction arriving in any frame cannot make
 * a row jump. A row can be caught again in mid-flight: it goes on from where it is seen.
 *
 * [listIndex] tells which list item a row is. [firstStays] is for a list with a large first card.
 */
@Stable
internal class ListReorder(
    val list: LazyListState,
    private val firstStays: Boolean = false,
    private val listIndex: (Int) -> Int = { it },
) {
    /** The row under the finger. */
    var id by mutableStateOf<String?>(null)
        private set
    var from by mutableIntStateOf(-1)
        private set
    var target by mutableIntStateOf(-1)
        private set
    /** The large first card has shrunk to a row under the finger. */
    var compact by mutableStateOf(false)
        private set
    /** The row flying to its slot after release. */
    var landingId by mutableStateOf<String?>(null)
        private set
    val active: Boolean get() = id != null || landingId != null

    /** Height of the dragged row with the gap below it. */
    var rowStep by mutableFloatStateOf(0f)
    /** The lazy list itself, for places on the screen. */
    var bounds: LayoutCoordinates? = null
    private var top by mutableFloatStateOf(0f)
    private var startTop = 0f
    private var startY = 0f
    private var pointerY = 0f
    private var morphDistance = 0f
    private var limits: IntRange? = null
    private var limitKeys: Pair<Any?, Any?> = null to null
    private var flights by mutableStateOf<Map<Any, Float>>(emptyMap())
    private var flight by mutableStateOf(Animatable(0f))
    /** Where each row was last seen, in viewport coordinates. */
    private val painted = HashMap<Any, Float>()

    /**
     * Takes row [index] with the finger at [pointer] in the viewport. It may be put down within [within] only,
     * whose first and last rows are [edges].
     */
    fun start(
        key: String, index: Int, pointer: Float, morphAfter: Float = 32f,
        within: IntRange? = null, edges: Pair<Any?, Any?> = null to null,
    ): Boolean {
        val item = slot(key) ?: return false
        if (id != null) return false
        val seen = translation(key, 0f)
        painted.clear()
        flights = flights - key
        landingId = null
        from = index
        target = index
        compact = false
        limits = within
        limitKeys = edges
        top = item.offset + seen
        startTop = top
        pointerY = pointer
        startY = pointer
        rowStep = (item.size + list.layoutInfo.mainAxisItemSpacing).toFloat()
        morphDistance = morphAfter
        id = key
        return true
    }

    /** A place on the screen as [start] and [translation] count it. */
    fun inViewport(rootY: Float): Float =
        rootY - (bounds?.takeIf { it.isAttached }?.positionInRoot()?.y ?: 0f) + list.layoutInfo.viewportStartOffset

    fun dragBy(delta: Float) {
        if (id == null) return
        top += delta
        pointerY += delta
        if (firstStays && from == 0) {
            val moved = top - startTop
            // Two thresholds: a finger resting on the border must not flip the card back and forth.
            compact = if (compact) moved > morphDistance / 3 || target > 0 else moved > morphDistance
        }
    }

    /** Where the held row is shown: it does not leave the rows it may be put among. */
    private fun shownTop(): Float {
        if (limits == null) return top
        val low = slot(limitKeys.first ?: return top)?.offset?.toFloat() ?: Float.NEGATIVE_INFINITY
        val high = slot(limitKeys.second ?: return top)?.let { it.offset + it.size + list.layoutInfo.mainAxisItemSpacing - rowStep }
            ?: Float.POSITIVE_INFINITY
        return top.coerceIn(low, max(low, high))
    }

    /** Returns true when the drop position changed. A neighbour gives way when half of it is covered. */
    fun updateTarget(keys: List<String>): Boolean {
        val key = id ?: return false
        if (from !in keys.indices || keys[from] != key) return false
        val upper = shownTop()
        val lower = upper + rowStep
        val visible = list.layoutInfo.visibleItemsInfo.associateBy { it.key }
        val firstVisible = keys.indices.firstOrNull { it != from && keys[it] in visible } ?: return false
        var next = keys.indices.count { index ->
            val item = visible[keys[index]]
            when {
                index == from -> false
                item == null -> index < firstVisible
                index < from -> item.offset + item.size / 2f <= upper
                else -> item.offset + item.size / 2f < lower
            }
        }
        limits?.let { next = next.coerceIn(it) }
        if (next == target) return false
        target = next
        return true
    }

    fun asideOf(index: Int): Float = if (id == null) 0f else stepAside(index, from, target, firstStays) * rowStep

    fun indexIfDropped(index: Int): Int = if (id == null) index else indexAfterDrop(index, from, target)

    /**
     * Layer offset of a list item. [aside] is its own animated step aside, [grip] keeps the handle of a shrinking
     * card under the finger. [place] is where the list has really put it, for a row that may be out of its view.
     */
    fun translation(key: Any, aside: Float, grip: Float = 0f, place: Float? = null): Float {
        if (!active) return 0f
        val slot = place ?: slot(key)?.offset?.toFloat() ?: return 0f
        val start = flights[key]
        val value = when {
            key == id -> shownTop() - slot + grip
            else -> (if (start != null) lerp(start, slot, flight.value) - slot else 0f) + (if (id != null) aside else 0f)
        }
        painted[key] = slot + value
        return value
    }

    fun release(landAt: Int) {
        val key = id ?: return
        flights = list.layoutInfo.visibleItemsInfo.associate { it.key to (painted[it.key] ?: it.offset.toFloat()) } +
            (key to (painted[key] ?: shownTop()))
        flight = Animatable(0f)
        target = landAt
        landingId = key
        id = null
    }

    /** Waits until the list shows the new order, then lets every row fly home. */
    suspend fun settle(key: String, landAt: Int) {
        val flight = flight
        try {
            withTimeoutOrNull(600) { snapshotFlow { slot(key)?.index }.first { it == listIndex(landAt) } }
            flight.animateTo(1f, FrogMotion.move(.001f))
        } finally {
            if (flight === this.flight) {
                // Another row may be in the finger by now: its drag goes on.
                if (id == null) stop() else flights = emptyMap()
            }
        }
    }

    fun stop() {
        id = null
        landingId = null
        flights = emptyMap()
        limits = null
        from = -1
        target = -1
        compact = false
    }

    /**
     * How fast the list runs towards the edge the finger is near. A row taken right at the edge does not start
     * the list by itself: only what the finger has moved towards the edge counts.
     */
    fun scrollSpeed(edge: Float, maxSpeed: Float): Float {
        val layout = list.layoutInfo
        val start = layout.viewportStartOffset + layout.beforeContentPadding
        val end = layout.viewportEndOffset - layout.afterContentPadding
        val up = minOf(start + edge - pointerY, startY - pointerY)
        val down = minOf(pointerY - end + edge, pointerY - startY)
        return when {
            up > 0f && !reached(limitKeys.first) { it.offset >= start } -> -maxSpeed * (up / edge).coerceAtMost(1f)
            down > 0f && !reached(limitKeys.second) { it.offset + it.size <= end } -> maxSpeed * (down / edge).coerceAtMost(1f)
            else -> 0f
        }
    }

    /** The last row this one may go to is already in full view: running on would only carry it out of sight. */
    private fun reached(key: Any?, inView: (LazyListItemInfo) -> Boolean): Boolean =
        limits != null && key != null && slot(key)?.let(inView) == true

    private fun slot(key: Any) = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
}

/** Runs the list and moves the drop position while a row is in the finger. */
@Composable
internal fun ReorderEffect(reorder: ListReorder, keys: List<String>) {
    val density = LocalDensity.current
    val haptics = LocalFrogHaptics.current
    val currentKeys by rememberUpdatedState(keys)
    LaunchedEffect(reorder, reorder.id) {
        if (reorder.id == null) return@LaunchedEffect
        val edge = with(density) { 64.dp.toPx() }
        val maxSpeed = with(density) { 750.dp.toPx() }
        var previous = withFrameNanos { it }
        while (reorder.id != null) {
            val now = withFrameNanos { it }
            val seconds = ((now - previous) / 1_000_000_000f).coerceAtMost(.032f)
            previous = now
            val scroll = reorder.scrollSpeed(edge, maxSpeed) * seconds
            if (scroll != 0f) reorder.list.scrollBy(scroll)
            if (reorder.updateTarget(currentKeys)) haptics.detent()
        }
    }
}

/** For the lazy list itself. */
internal fun Modifier.reorderBounds(reorder: ListReorder): Modifier = onGloballyPositioned { reorder.bounds = it }

/** Places row [index] for a drag: under the finger, aside, or on its way home. */
@Composable
internal fun Modifier.reorderRow(reorder: ListReorder, key: String, index: Int, grip: () -> Float = { 0f }): Modifier {
    val dragging = reorder.id != null
    val carried = reorder.id == key || reorder.landingId == key
    val aside = animateFloatAsState(reorder.asideOf(index), if (dragging) FrogMotion.quick(.5f) else snap(), label = "step aside")
    // The finger's gesture lives in this row: keep it alive when the list runs its slot out of view.
    val pinnable = LocalPinnableContainer.current
    DisposableEffect(carried, pinnable) {
        val pin = if (carried) pinnable?.pin() else null
        onDispose { pin?.release() }
    }
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            // Read first and always: each time the list lays itself out anew, this row asks again where it has been put.
            val start = if (carried) reorder.list.layoutInfo.viewportStartOffset else 0
            val place = if (!carried) null else coordinates?.let { own ->
                reorder.bounds?.takeIf { it.isAttached && own.isAttached }?.let { it.localPositionOf(own, Offset.Zero).y + start }
            }
            placeable.placeWithLayer(0, 0) { translationY = reorder.translation(key, aside.value, grip(), place) }
        }
    }
}
