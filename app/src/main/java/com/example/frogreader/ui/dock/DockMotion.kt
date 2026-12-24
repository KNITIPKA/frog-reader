package com.example.frogreader.ui.dock

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.example.frogreader.ui.motion.FrogMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal const val DockGap = 3f

/** A place along the dock: a part of its width plus a distance in dp, so any dock width fits. */
internal data class DockEdge(val part: Float, val dp: Float) {
    fun px(width: Float, density: Float) = part * width + dp * density
}

internal data class DockSpan(val start: DockEdge, val end: DockEdge) {
    companion object {
        val Converter = TwoWayConverter<DockSpan, AnimationVector4D>(
            { AnimationVector4D(it.start.part, it.start.dp, it.end.part, it.end.dp) },
            { DockSpan(DockEdge(it.v1, it.v2), DockEdge(it.v3, it.v4)) },
        )
        fun at(edge: DockEdge) = DockSpan(edge, edge)
    }
}

/** Resting places of a row of tiles. A null weight means a fixed width in dp. */
internal fun dockSpans(items: List<DockItem>): List<DockSpan> {
    val fixed = items.sumOf { (it.width?.value ?: 0f).toDouble() }.toFloat() + DockGap * (items.size - 1)
    val weights = items.sumOf { (if (it.width == null) it.weight else 0f).toDouble() }.toFloat()
    var part = 0f
    var dp = 0f
    return items.map { item ->
        val start = DockEdge(part, dp)
        val share = if (item.width == null) item.weight / weights else 0f
        part += share
        dp += item.width?.value ?: (-fixed * share)
        DockSpan(start, DockEdge(part, dp)).also { dp += DockGap }
    }
}

/**
 * Which tile on stage becomes which new one: an index into [stage], or -1 for a tile that has to appear.
 * Order never crosses. The same action wins, then the same icon ("+" opens into "+ Add a book"),
 * then the chosen tab, which is what a single button grows out of.
 */
internal fun matchDockTiles(stage: List<DockItem>, next: List<DockItem>): IntArray {
    val size = minOf(stage.size, next.size)
    if (size == 0) return IntArray(next.size) { -1 }
    val shrinking = stage.size >= next.size
    val large = if (shrinking) stage else next
    val small = if (shrinking) next else stage
    var best: IntArray? = null
    var bestScore = Float.NEGATIVE_INFINITY
    fun visit(chosen: IntArray, count: Int, from: Int) {
        if (count == size) {
            var score = 0f
            chosen.forEachIndexed { i, at -> score += likeness(large[at], small[i]) }
            // Between equals: a lone tile comes from the middle, a pair from the outer ends.
            score += if (size == 1) -kotlin.math.abs(chosen[0] - (large.size - 1) / 2f) * .01f
            else (chosen.last() - chosen.first()) * .01f
            if (score > bestScore) { bestScore = score; best = chosen.copyOf() }
            return
        }
        for (at in from..large.size - (size - count)) {
            chosen[count] = at
            visit(chosen, count + 1, at + 1)
        }
    }
    visit(IntArray(size), 0, 0)
    val places = checkNotNull(best)
    return if (shrinking) places else IntArray(next.size) { index -> places.indexOf(index) }
}

private fun likeness(a: DockItem, b: DockItem): Float = when {
    a.key == b.key -> 8f
    a.icon == b.icon -> 4f
    a.selected && (b.selected || b.tone != DockTone.TAB) -> 2f
    b.selected && a.tone != DockTone.TAB -> 2f
    else -> 0f
}

/** The seam between two neighbours, or the end of the dock: its outline never moves. */
internal fun dockSeam(left: DockEdge?, right: DockEdge?): DockEdge = when {
    left == null -> DockEdge(0f, 0f)
    right == null -> DockEdge(1f, 0f)
    else -> DockEdge((left.part + right.part) / 2, (left.dp + right.dp) / 2)
}

/** One spring for shape, color and text, so neighbours keep their gap the whole way. */
internal fun <T> dockSpring(threshold: T? = null) = FrogMotion.move(threshold)

/** A tile on stage. It outlives its actions: [turnInto] changes what it says while it keeps moving. */
@Stable
internal class DockTile(val id: Int, item: DockItem, span: DockSpan) {
    var item by mutableStateOf(item)
        private set
    /** The face that is fading out. */
    var previous by mutableStateOf<DockItem?>(null)
        private set
    /** Where the tile is going. */
    var target by mutableStateOf(span)
        private set
    /** The last place it had to itself: text is measured for this width, not for a passing one. */
    var rest by mutableStateOf(span)
        private set
    var leaving by mutableStateOf(false)
        private set
    val span = Animatable(span, DockSpan.Converter, DockSpan(DockEdge(.0001f, .02f), DockEdge(.0001f, .02f)))
    /** From the old words and icon to the new ones. */
    val blend = Animatable(1f, visibilityThreshold = .002f)
    /** From the old colors to the new ones: a button can turn off without saying anything new. */
    private val tint = Animatable(1f, visibilityThreshold = .002f)
    var previousStrength = 1f
        private set
    var fromIcon = Offset.Zero
        private set
    /** Written by layout: the icon centre and size as last placed. */
    var placedIcon = Offset.Zero
    private var fromContainer = Color.Unspecified
    private var fromInk = Color.Unspecified
    private var fromTurn = 0f

    fun container(colors: DockColors) = blended(fromContainer, colors.container(item))

    fun ink(colors: DockColors) = blended(fromInk, colors.ink(item))

    fun turn(): Float {
        val now = item.turn?.invoke() ?: 0f
        return now + (fromTurn - now) * (1f - tint.value)
    }

    private fun blended(from: Color, to: Color): Color {
        val amount = tint.value.coerceIn(0f, 1f)
        return if (amount == 1f || from == Color.Unspecified) to else lerp(from, to, amount)
    }

    fun show(next: DockItem, colors: DockColors, scope: CoroutineScope, animate: Boolean) {
        val old = item
        val sameFace = old.icon == next.icon && old.label == next.label && old.busy == next.busy
        val sameLook = old.tone == next.tone && old.enabled == next.enabled &&
            (old.selected == next.selected || next.selection != null) && (old.selection == null) == (next.selection == null)
        if (!animate || (sameFace && sameLook)) {
            item = next
            if (!animate) scope.launch { tint.snapTo(1f); blend.snapTo(1f); previous = null }
            return
        }
        fromContainer = container(colors)
        fromInk = ink(colors)
        fromTurn = turn()
        item = next
        // Undispatched: the very next drawing must already start from the old look.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            tint.snapTo(0f)
            tint.animateTo(1f, dockSpring(.002f))
        }
        if (sameFace) return
        fromIcon = placedIcon
        previousStrength = appearing(blend.value)
        previous = old
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            blend.snapTo(0f)
            blend.animateTo(1f, dockSpring(.002f))
            previous = null
        }
    }

    fun move(to: DockSpan, leaving: Boolean, scope: CoroutineScope, animate: Boolean): Job {
        target = to
        if (!leaving) rest = to
        this.leaving = leaving
        return scope.launch { if (animate) span.animateTo(to, dockSpring()) else span.snapTo(to) }
    }

    /**
     * 0 to 1 while a lone icon gains words or loses them, null for any other change. Icon and words
     * then share this one value, so the pair stays centred instead of the icon leaving on its own.
     */
    fun unfolding(): Float? {
        val old = previous ?: return null
        if ((old.label == null) == (item.label == null) || old.icon != item.icon) return null
        val x = (blend.value / .6f).coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    companion object {
        /** The new text waits until the old one has mostly gone. */
        fun appearing(blend: Float) = ((blend - .3f) / .6f).coerceIn(0f, 1f)
        fun vanishing(blend: Float) = (1f - blend / .45f).coerceIn(0f, 1f)
    }
}

/** Turns one set of actions into the next. Interrupting it continues from what is on screen. */
@Stable
internal class DockStage(items: List<DockItem>) {
    private var nextId = 0
    val tiles = mutableStateListOf<DockTile>()

    init { reset(items) }

    private fun reset(items: List<DockItem>) {
        tiles.clear()
        dockSpans(items).forEachIndexed { index, span -> tiles += DockTile(nextId++, items[index], span) }
    }

    /** [animate] is off while nobody can see the dock. */
    fun show(items: List<DockItem>, colors: DockColors, scope: CoroutineScope, animate: Boolean) {
        // Keep the last tiles: they slide away together with the dock.
        if (items.isEmpty()) return
        val live = tiles.filterNot { it.leaving }
        val spans = dockSpans(items)
        if (live.size == items.size && live.indices.all { live[it].item.key == items[it].key && live[it].target == spans[it] }) {
            live.forEachIndexed { index, tile -> tile.show(items[index], colors, scope, animate) }
            return
        }
        if (!animate) return reset(items)
        val stage = tiles.toList()
        val match = matchDockTiles(stage.map { it.item }, items)
        val row = items.indices.map { index ->
            stage.getOrNull(match[index]) ?: run {
                val left = (index - 1 downTo 0).firstOrNull { match[it] >= 0 }?.let { stage[match[it]].span.value.end }
                val right = (index + 1..items.lastIndex).firstOrNull { match[it] >= 0 }?.let { stage[match[it]].span.value.start }
                DockTile(nextId++, items[index], DockSpan.at(dockSeam(left, right)))
            }
        }
        val leaving = stage.withIndex().filter { it.index !in match }
        // Leaving tiles close at the seam their neighbours will meet at.
        leaving.forEach { (at, tile) ->
            val left = items.indices.lastOrNull { match[it] in 0..<at }?.let { spans[it].end }
            val right = items.indices.firstOrNull { match[it] > at }?.let { spans[it].start }
            val job = tile.move(DockSpan.at(dockSeam(left, right)), leaving = true, scope, animate = true)
            job.invokeOnCompletion { error -> if (error == null && tile.leaving) tiles.remove(tile) }
        }
        row.forEachIndexed { index, tile ->
            tile.show(items[index], colors, scope, animate = true)
            tile.move(spans[index], leaving = false, scope, animate = true)
        }
        // Screen order is also reading order for TalkBack.
        val order = leaving.map { it.value } + row
        tiles.clear()
        tiles.addAll(order.sortedBy { it.target.start.part * 10_000f + it.target.start.dp })
    }
}
