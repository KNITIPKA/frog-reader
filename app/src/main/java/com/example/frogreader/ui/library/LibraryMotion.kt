package com.example.frogreader.ui.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import com.example.frogreader.ui.motion.FrogMotion

// What a tile or a row shows only while books are being picked. Until then none of it holds an
// animation: a scrolling grid composes tiles by the dozen.

private val NotSelected: State<Float> = mutableFloatStateOf(0f)

/** How much of the selection ring is showing. A tile that scrolls in already ticked just has it. */
@Composable
internal fun selectionAmount(selected: Boolean): State<Float> {
    val atFirst = remember { selected }
    val used = remember { booleanArrayOf(selected) }
    if (selected) used[0] = true
    if (!used[0]) return NotSelected
    val amount = remember { Animatable(if (atFirst) 1f else 0f, .004f) }
    LaunchedEffect(selected) { amount.animateTo(if (selected) 1f else 0f, FrogMotion.fade(.004f)) }
    return amount.asState()
}

/** The round tick that lands on a cover when selection starts. */
@Composable
internal fun SelectionMark(selecting: Boolean, selected: Boolean, modifier: Modifier = Modifier) {
    val shown = remember { MutableTransitionState(selecting) }
    shown.targetState = selecting
    if (!shown.currentState && !shown.targetState) return
    AnimatedVisibility(shown, modifier, enter = FrogMotion.appear(), exit = FrogMotion.vanish()) {
        SelectionCheck(selected)
    }
}

/** The end of a row: a tick while books are being picked, its usual facts otherwise. */
@Composable
internal fun SelectingSwap(selecting: Boolean, content: @Composable (Boolean) -> Unit) {
    val state = remember { MutableTransitionState(selecting) }
    state.targetState = selecting
    if (!selecting && !state.currentState && state.isIdle) return content(false)
    rememberTransition(state, "selecting").AnimatedContent(
        transitionSpec = { swapInPlace() },
        contentAlignment = Alignment.CenterEnd,
    ) { content(it) }
}

/** One short thing replacing another, its neighbours making room without a jump. */
internal fun swapInPlace(): ContentTransform = FrogMotion.swap().let {
    ContentTransform(it.targetContentEnter, it.initialContentExit, sizeTransform = SizeTransform(clip = false) { _, _ -> FrogMotion.resize })
}

/** A lazy item that fades in and out and moves to its new place. */
@Composable
internal fun LazyItemScope.moving(): Modifier = Modifier.animateItem(FrogMotion.fadeAlpha, FrogMotion.itemPlacement, FrogMotion.fadeAlpha)

/** A background that turns into another color without composing anything on the way. */
@Composable
internal fun Modifier.animatedFill(color: Color): Modifier {
    val fill = animateColorAsState(color, FrogMotion.fade(), label = "fill")
    return drawBehind { drawRect(fill.value) }
}

/**
 * Keys for tiles standing in rows. When one tile comes or goes, every tile after it moves a place along,
 * and those at the end of a row would fly across all the others to the start of the next one. Such a tile
 * gets a new key: it fades out where it was and in where it belongs, while its neighbours just step aside.
 */
@Composable
internal fun rememberTileKeys(ids: List<String>, columns: Int): (String) -> String {
    val keys = remember { TileKeys() }
    keys.arrange(ids, columns)
    return keys::of
}

private class TileKeys {
    private var ids = emptyList<String>()
    private var columns = 0
    private val moves = HashMap<String, Int>()

    fun arrange(ids: List<String>, columns: Int) {
        if (ids === this.ids && columns == this.columns) return
        if (columns == this.columns) for (index in changedRow(this.ids, ids, columns)) moves.merge(ids[index], 1, Int::plus)
        this.ids = ids
        this.columns = columns
    }

    fun of(id: String): String = moves[id]?.let { "$id#$it" } ?: id
}

/** Places in [new] of the tiles that got into another row because one tile was added or taken away. */
internal fun changedRow(old: List<String>, new: List<String>, columns: Int): List<Int> {
    val added = new.size - old.size
    if (columns < 2 || added !in -1..1 || added == 0) return emptyList()
    val same = old.indices.firstOrNull { it > new.lastIndex || old[it] != new[it] } ?: old.size
    val oldFrom = if (added < 0) same + 1 else same
    val newFrom = if (added > 0) same + 1 else same
    if (old.subList(oldFrom, old.size) != new.subList(newFrom, new.size)) return emptyList()
    val edge = if (added > 0) 0 else columns - 1
    return (newFrom..new.lastIndex).filter { it % columns == edge }
}
