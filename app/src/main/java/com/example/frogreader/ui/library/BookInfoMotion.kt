package com.example.frogreader.ui.library

import com.example.frogreader.ui.motion.rememberLast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.frogreader.ui.motion.FrogMotion
import kotlin.math.roundToInt

/**
 * Long text that opens from its first lines. The text never reflows while it moves: only the edge under it
 * travels, and [more] rides on that edge. Whether there is more is known in the first frame already.
 */
@Composable
internal fun UnfoldingText(
    text: String,
    foldedLines: Int,
    expanded: Boolean,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    gap: Dp = 4.dp,
    more: @Composable () -> Unit,
) {
    val open = animateFloatAsState(if (expanded) 1f else 0f, FrogMotion.move(.0005f), label = "unfoldingText")
    val whole by remember { derivedStateOf { open.value > 0f } }
    val fold = remember(text, foldedLines) { TextFold(foldedLines) }
    Column(modifier) {
        SelectionContainer(
            Modifier.fillMaxWidth().clipToBounds().layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val folded = minOf(fold.height, placeable.height)
                val height = folded + ((placeable.height - folded) * open.value.coerceIn(0f, 1f)).roundToInt()
                layout(placeable.width, height) { placeable.place(0, 0) }
            },
        ) {
            Text(
                text = text,
                style = style,
                color = color,
                maxLines = if (expanded || whole) Int.MAX_VALUE else foldedLines,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = fold::read,
            )
        }
        Box(Modifier.layout { measurable, constraints ->
            if (!fold.long) return@layout layout(0, 0) {}
            val placeable = measurable.measure(constraints)
            val space = gap.roundToPx()
            layout(placeable.width, placeable.height + space) { placeable.place(0, space) }
        }) { more() }
    }
}

private class TextFold(private val lines: Int) {
    /** Filled while the text is measured and read right after it, in the same pass. */
    var height = 0
        private set
    var long by mutableStateOf(false)
        private set

    fun read(result: TextLayoutResult) {
        val cut = result.hasVisualOverflow
        long = cut || result.lineCount > lines
        height = if (!cut && long) result.getLineBottom(lines - 1).roundToInt() else result.size.height
    }
}

/**
 * A group that opens into a longer version of itself. What both versions share stays solid: the new rows
 * fade in over the old ones, and fade away from them.
 */
@Composable
internal fun Revealing(expanded: Boolean, modifier: Modifier = Modifier, content: @Composable (Boolean) -> Unit) {
    AnimatedContent(
        targetState = expanded,
        modifier = modifier,
        transitionSpec = {
            val transform = if (targetState) fadeIn(FrogMotion.fadeAlpha) togetherWith ExitTransition.KeepUntilTransitionsFinished
            else EnterTransition.None togetherWith fadeOut(FrogMotion.fadeAlpha)
            transform.apply { targetContentZIndex = if (targetState) 1f else -1f } using SizeTransform { _, _ -> FrogMotion.moveSize }
        },
        label = "revealing",
    ) { content(it) }
}

/**
 * How many rows of a long group to have on the page. A page is not a lazy list: a few hundred rows
 * at once would hold up a frame, so the rows below the screen join over the next frames.
 */
@Composable
internal fun rememberGrowingCount(total: Int, open: Boolean, first: Int = 12, step: Int = 6): Int {
    var count by remember(total) { mutableIntStateOf(first) }
    LaunchedEffect(total, open) {
        if (!open) return@LaunchedEffect
        while (count < total) {
            withFrameNanos {}
            count += step
        }
    }
    return minOf(count, total)
}

/** The spinner in front of a button's label while its work runs. */
@Composable
internal fun RowScope.BusyMark(busy: Boolean) {
    AnimatedVisibility(
        busy,
        enter = expandHorizontally(FrogMotion.resize) + fadeIn(FrogMotion.fadeAlpha),
        exit = shrinkHorizontally(FrogMotion.resize) + fadeOut(FrogMotion.fadeAlpha),
    ) {
        CircularProgressIndicator(Modifier.padding(end = 8.dp).size(16.dp), strokeWidth = 2.dp)
    }
}

/** The outline of an editor field: it gathers and lets go instead of switching. */
@Composable
internal fun Modifier.fieldOutline(color: Color, width: Dp, corner: Dp): Modifier {
    // From nothing it starts as itself, not as black.
    val visible = rememberLast(color.takeIf { it.alpha > 0f }) ?: MaterialTheme.colorScheme.primary
    val shown = animateColorAsState(if (color.alpha > 0f) color else visible.copy(alpha = 0f), FrogMotion.fade(), label = "outline")
    val stroke = animateDpAsState(width, FrogMotion.quick(), label = "outlineWidth")
    return drawWithContent {
        drawContent()
        val line = stroke.value.toPx()
        if (shown.value.alpha > 0f) drawRoundRect(
            color = shown.value,
            topLeft = Offset(line / 2, line / 2),
            size = Size(size.width - line, size.height - line),
            cornerRadius = CornerRadius(corner.toPx() - line / 2),
            style = Stroke(line),
        )
    }
}

/** Chips that make room: a new one lands, a removed one goes in its place, then the rest close the gap. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalSharedTransitionApi::class)
@Composable
internal fun GlidingChips(
    items: List<String>,
    gap: Dp,
    lineGap: Dp = gap,
    last: (@Composable () -> Unit)? = null,
    chip: @Composable (String) -> Unit,
) {
    val row = remember { ChipRow(items) }
    val chips = row.follow(items)
    Box(Modifier.animateContentSize(FrogMotion.resize)) {
        LookaheadScope {
            val glide = Modifier.animateBounds(this, boundsTransform = { _, _ -> ChipGlide })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(lineGap)) {
                chips.forEach { entry ->
                    key(entry.id) {
                        AnimatedVisibility(entry.presence, glide, FrogMotion.appear(), FrogMotion.vanish()) { chip(entry.item) }
                    }
                }
                if (last != null) key("last") { Box(glide) { last() } }
            }
        }
    }
}

private val ChipGlide = FrogMotion.move(Rect.VisibilityThreshold)

private class Chip(val item: String, val id: String, present: Boolean) {
    val presence = MutableTransitionState(present).apply { targetState = true }
    val gone get() = !presence.targetState && !presence.currentState && presence.isIdle
}

private class ChipRow(first: List<String>) {
    private var chips = named(first).map { (id, item) -> Chip(item, id, true) }

    /** The chips as they should be now, with the leaving ones kept beside the neighbour they had. */
    fun follow(items: List<String>): List<Chip> {
        val known = chips.associateBy { it.id }
        val next = named(items).map { (id, item) ->
            known[id]?.also { it.presence.targetState = true } ?: Chip(item, id, false)
        }.toMutableList()
        val staying = next.mapTo(HashSet()) { it.id }
        chips.forEachIndexed { index, chip ->
            if (chip.id in staying) return@forEachIndexed
            chip.presence.targetState = false
            if (!chip.gone) next.add(if (index == 0) 0 else next.indexOf(chips[index - 1]) + 1, chip)
        }
        chips = next
        return next
    }

    /** The same word twice is two chips. */
    private fun named(items: List<String>): List<Pair<String, String>> {
        val seen = HashMap<String, Int>()
        return items.map { item -> (item + "#" + seen.merge(item, 1, Int::plus)) to item }
    }
}
