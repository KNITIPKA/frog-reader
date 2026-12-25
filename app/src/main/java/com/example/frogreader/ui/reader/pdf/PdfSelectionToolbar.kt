@file:OptIn(androidx.pdf.ExperimentalPdfApi::class)

package com.example.frogreader.ui.reader.pdf

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.pdf.PdfPoint
import androidx.pdf.compose.PdfViewerState
import androidx.pdf.selection.model.TextSelection
import com.example.frogreader.R
import com.example.frogreader.data.model.PdfTextBounds
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.reader.QuoteNoteDraft
import com.example.frogreader.ui.reader.ReaderColors
import com.example.frogreader.ui.reader.SelectionMenu
import com.example.frogreader.ui.reader.SelectionMenuShape
import com.example.frogreader.ui.reader.selectionMenuPalette
import com.example.frogreader.ui.reader.selection.PillSide
import com.example.frogreader.ui.reader.selection.SelectionHitRules
import kotlin.math.abs
import kotlin.math.roundToInt

private data class ToolbarSelection(val text: String, val bounds: List<PdfTextBounds>, val anchor: Rect)

/** The same words selected again give the same boxes, up to rounding in the saved copy. */
internal fun List<PdfTextBounds>.sameAs(other: List<PdfTextBounds>): Boolean = size == other.size && zip(other).all { (a, b) ->
    a.pageIndex == b.pageIndex && abs(a.left - b.left) < .5f && abs(a.top - b.top) < .5f &&
        abs(a.right - b.right) < .5f && abs(a.bottom - b.bottom) < .5f
}

/** Measured and positioned in one layout pass, including the very first visible frame. */
@Composable
internal fun PdfSelectionToolbar(
    selection: TextSelection?, visible: Boolean, viewer: PdfViewerState, viewport: IntSize,
    colors: ReaderColors, quotes: List<Quote>, onRemoveQuotes: (Set<String>) -> Unit,
    onQuote: (String, List<PdfTextBounds>, QuoteColor) -> Unit, onRecolor: (String, QuoteColor) -> Unit,
    onNote: (QuoteNoteDraft) -> Unit, copy: (String) -> Unit,
    translate: (String) -> Unit, define: (String) -> Unit, externalSearch: (String) -> Unit,
    sourcePageIndex: Int? = null,
) {
    val container = remember(colors) { selectionMenuPalette(colors) }.container
    val current = selection?.takeIf { visible && it.text.isNotBlank() }?.let { selected ->
        val visibleBounds = selected.bounds.mapNotNull { rect ->
            val start = viewer.pdfPointToVisibleOffset(PdfPoint(rect.pageNum, rect.left, rect.top))
            val end = viewer.pdfPointToVisibleOffset(PdfPoint(rect.pageNum, rect.right, rect.bottom))
            if (!start.x.isFinite() || !start.y.isFinite() || !end.x.isFinite() || !end.y.isFinite()) null
            else Rect(start, end).intersect(Rect(0f, 0f, viewport.width.toFloat(), viewport.height.toFloat()))
                .takeUnless { it.isEmpty }
        }
        if (visibleBounds.isEmpty()) null else ToolbarSelection(
            selected.text.toString(),
            selected.bounds.map { PdfTextBounds(sourcePageIndex ?: it.pageNum, it.left, it.top, it.right, it.bottom) },
            Rect(visibleBounds.minOf { it.left }, visibleBounds.minOf { it.top },
                visibleBounds.maxOf { it.right }, visibleBounds.maxOf { it.bottom }),
        )
    }
    // Keep the last content and anchor for the short exit, even after native selection is cleared.
    var retained by remember { mutableStateOf<ToolbarSelection?>(null) }
    SideEffect { if (current != null) retained = current }
    val displayed = current ?: retained
    val enabled = current != null
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val insets = WindowInsets.pdfControlsSafeInsets
    val gap = with(density) { 12.dp.toPx() }
    val handle = with(density) { SelectionHitRules.HANDLE_REACH.toPx() }
    val top = insets.getTop(density) + gap
    val bottom = insets.getBottom(density) + gap
    val left = insets.getLeft(density, direction) + gap
    val right = insets.getRight(density, direction) + gap

    AnimatedVisibility(visible = enabled, enter = fadeIn(tween(100)), exit = fadeOut(tween(90))) {
        if (displayed == null) return@AnimatedVisibility
        val overlapping = quotes.filter { quote -> quote.pdfSelection.any { saved -> displayed.bounds.any { bounds ->
            bounds.pageIndex == saved.pageIndex && bounds.left < saved.right && saved.left < bounds.right &&
                bounds.top < saved.bottom && saved.top < bounds.bottom
        } } }
        val saved = overlapping.lastOrNull { displayed.bounds.sameAs(it.pdfSelection) }
        val scale by transition.animateFloat(
            transitionSpec = { tween(if (targetState == EnterExitState.Visible) 180 else 90, easing = FastOutSlowInEasing) },
            label = "PDF selection menu scale",
        ) { if (it == EnterExitState.Visible) 1f else 0.92f }
        Layout(
            modifier = Modifier.fillMaxSize().then(if (enabled) Modifier else Modifier.clearAndSetSemantics {}),
            content = {
                Surface(shape = SelectionMenuShape, color = container, contentColor = colors.onChrome,
                    shadowElevation = 6.dp) {
                    SelectionMenu(
                        colors = colors,
                        current = saved?.color,
                        onColor = { color ->
                            if (enabled) {
                                when (saved?.color) {
                                    null -> onQuote(displayed.text, displayed.bounds, color)
                                    color -> Unit
                                    else -> onRecolor(saved.id, color)
                                }
                                viewer.clearCurrentSelection()
                            }
                        },
                        onSearch = { if (enabled) externalSearch(displayed.text) },
                        onDefine = { if (enabled) define(displayed.text) },
                        onTranslate = { if (enabled) translate(displayed.text) },
                        onCopy = { if (enabled) { copy(displayed.text); viewer.clearCurrentSelection() } },
                        // A note on saved words joins them and keeps their color, instead of a second highlight on top.
                        noteLabel = stringResource(if (saved?.note.isNullOrBlank()) R.string.quote_note_add else R.string.quote_note_edit),
                        onNote = { if (enabled) {
                            onNote(saved?.let(QuoteNoteDraft::of) ?: QuoteNoteDraft(displayed.text, displayed.bounds))
                            viewer.clearCurrentSelection()
                        } },
                        deleteLabel = overlapping.size.takeIf { it > 0 }
                            ?.let { pluralStringResource(R.plurals.pdf_selection_delete_highlights, it, it) },
                        onDelete = { if (enabled) {
                            onRemoveQuotes(overlapping.map { it.id }.toSet())
                            viewer.clearCurrentSelection()
                        } },
                    )
                }
            },
        ) { measurables, constraints ->
            // Never feed onSizeChanged back into composition: that gives placement a stale size
            // for one frame. Measure the actual actions (including the optional delete row) here.
            val pill = measurables.single().measure(constraints.copy(
                minWidth = 0, minHeight = 0,
                maxWidth = (constraints.maxWidth - left - right).toInt().coerceAtLeast(0),
                maxHeight = (constraints.maxHeight - top - bottom).toInt().coerceAtLeast(0),
            ))
            val side = SelectionHitRules.toolbarSide(displayed.anchor, pill.height.toFloat(),
                constraints.maxHeight.toFloat(), gap, handle, top, bottom)
            val position = SelectionHitRules.toolbarOffset(displayed.anchor, pill.width.toFloat(), pill.height.toFloat(),
                constraints.maxWidth.toFloat(), gap, handle, top, left, right, side)
            val y = position.y.coerceAtMost((constraints.maxHeight - bottom - pill.height).coerceAtLeast(top))
            layout(constraints.maxWidth, constraints.maxHeight) {
                pill.placeWithLayer(position.x.roundToInt(), y.roundToInt()) {
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(
                        ((displayed.anchor.center.x - position.x) / pill.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                        if (side == PillSide.ABOVE) 1f else 0f,
                    )
                }
            }
        }
    }
}
