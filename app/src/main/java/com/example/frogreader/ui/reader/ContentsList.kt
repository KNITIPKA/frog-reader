package com.example.frogreader.ui.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.profile.rowShape

/**
 * A table of contents as a collapsible tree: parts contain books contain chapters. Group rows expand or collapse
 * their subtree with the chevron; every row still jumps to its place, and the right edge shows the page it starts on.
 * Shared by books and PDF.
 */
@Composable
internal fun ContentsList(
    tree: ReaderContentsTree,
    current: Int?,
    colors: ReaderColors,
    titleOf: @Composable (Int) -> String,
    /** The zero-based page an entry starts on, or null while it is not known. */
    pageOf: (Int) -> Int?,
    onOpen: (Int) -> Unit,
    modifier: Modifier = Modifier,
    canOpen: (Int) -> Boolean = { true },
    /** Changes when the list is asked for again: it opens on the current entry. */
    openRequest: Int = 0,
    followCurrent: Boolean = true,
    /** Stands under the last row. */
    footer: (@Composable () -> Unit)? = null,
) {
    val collapsed = remember(tree) {
        val expanded = current?.let { tree.ancestorsOf(it) + it }.orEmpty().toSet()
        mutableStateMapOf<Int, Boolean>().apply {
            tree.isGroup.indices.forEach { index ->
                if (tree.isGroup[index]) put(index, index !in expanded)
            }
        }
    }
    val visibleIndices by remember(tree, collapsed) {
        derivedStateOf { tree.visibleIndices { collapsed[it] == true } }
    }
    val haptics = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = tree.visiblePositionOf(current, visibleIndices),
    )
    var previousOpenRequest by remember(tree) { mutableIntStateOf(Int.MIN_VALUE) }
    LaunchedEffect(tree, current, openRequest, followCurrent) {
        val opening = previousOpenRequest != openRequest
        if (!opening && !followCurrent) return@LaunchedEffect
        var revealedRows = false
        current?.let { entry ->
            (tree.ancestorsOf(entry) + entry).forEach { index ->
                if (tree.isGroup[index] && collapsed[index] != false) {
                    collapsed[index] = false
                    revealedRows = true
                }
            }
        }
        if (revealedRows) withFrameNanos { }
        val visible = tree.visibleIndices { collapsed[it] == true }
        if (visible.isEmpty()) return@LaunchedEffect
        val target = tree.visiblePositionOf(current, visible)
        previousOpenRequest = openRequest
        if (opening) {
            listState.scrollToCentre(target)
        } else if (listState.layoutInfo.visibleItemsInfo.none { it.index == target }) {
            // A tapped row stays under the finger. Only bring the current row
            // into view if navigation elsewhere moved it outside this viewport.
            listState.glideToCentre(target)
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier.fillMaxWidth().padding(top = 8.dp)
            .clip(RoundedCornerShape(topStart = PanelCorner, topEnd = PanelCorner)),
    ) {
        itemsIndexed(
            items = visibleIndices,
            key = { _, index -> index },
            contentType = { _, index -> if (tree.isGroup[index]) "group" else "chapter" },
        ) { visibleIndex, index ->
            val group = tree.isGroup[index]
            val isCurrent = index == current
            val previous = visibleIndices.getOrNull(visibleIndex - 1)
            val startsSection = group || previous != null && tree.parent[previous] != tree.parent[index]
            val title = titleOf(index)
            val titleParts = remember(title, group) {
                if (group) contentsGroupTitle(title) else null to title.replace('\n', ' ')
            }
            val rowBackground = animateColorAsState(
                contentsRowBackground(colors, current = isCurrent, group = group),
                animationSpec = FrogMotion.fade(),
                label = "contentsCurrentRow",
            )
            // Joined tiles as in settings. A step inwards expresses hierarchy, and a single
            // fill marks the current location; no duplicate stripe or check badge.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (startsSection && visibleIndex > 0) 6.dp else 0.dp)
                    .clip(rowShape(visibleIndex == 0, visibleIndex == visibleIndices.lastIndex, PanelCorner))
                    .drawBehind { drawRect(rowBackground.value) }
                    .semantics { selected = isCurrent }
                    .then(if (canOpen(index)) Modifier.clickable { onOpen(index) } else Modifier)
                    .heightIn(min = 48.dp)
                    .padding(start = 16.dp + 14.dp * tree.depth[index].coerceAtMost(4), end = if (group) 2.dp else 16.dp),
            ) {
                Column(Modifier.weight(1f).padding(vertical = if (group) 14.dp else 12.dp)) {
                    titleParts.first?.let { prefix ->
                        Text(
                            text = prefix,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.primary,
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    Text(
                        text = titleParts.second,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (group || isCurrent && followCurrent) {
                            FontWeight.SemiBold
                        } else {
                            FontWeight.Normal
                        },
                        color = scheme.onSurface,
                    )
                }
                val page = pageOf(index)
                if (page != null) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "${page + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
                if (group) {
                    val isCollapsed = collapsed[index] == true
                    val rotation = animateFloatAsState(if (isCollapsed) 0f else 180f, label = "contentsChevron")
                    IconButton(onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        collapsed[index] = !isCollapsed
                    }) {
                        Icon(
                            Icons.Rounded.ExpandMore,
                            contentDescription = stringResource(
                                if (isCollapsed) R.string.reader_expand_section else R.string.reader_collapse_section,
                            ),
                            tint = scheme.primary,
                            modifier = Modifier.graphicsLayer { rotationZ = rotation.value },
                        )
                    }
                }
            }
        }
        if (footer != null) item("footer", contentType = "footer") { footer() }
    }
}

/** A quiet line while the contents are being read out of the file. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ContentsLoading(text: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LoadingIndicator(Modifier.size(24.dp), color = scheme.primary)
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
    }
}

/** The rows around the one being read are what the list is opened for, so it lies in the middle. */
private suspend fun LazyListState.scrollToCentre(index: Int) {
    scrollToItem(index)
    scrollToItem(index, centreOffset(index))
}

/** A far row is approached from close by: hundreds of chapters flying past say nothing. */
private suspend fun LazyListState.glideToCentre(index: Int) {
    val near = 12
    if (index > firstVisibleItemIndex + near) scrollToItem(index - near)
    else if (index < firstVisibleItemIndex - near) scrollToItem(index + near)
    animateScrollToItem(index, centreOffset(index))
}

private fun LazyListState.centreOffset(index: Int): Int {
    val view = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
    val row = layoutInfo.visibleItemsInfo.let { rows -> rows.firstOrNull { it.index == index } ?: rows.firstOrNull() }
    return -((view - (row?.size ?: 0)) / 2).coerceAtLeast(0)
}
