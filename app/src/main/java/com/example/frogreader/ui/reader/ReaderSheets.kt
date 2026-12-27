package com.example.frogreader.ui.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.profile.rowShape

/**
 * Contents / bookmarks / quotes tabs, shown inside the pull-up panel of the
 * bottom bar (same surface as the reader settings — no modal sheet).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderPanelsContent(
    colorScheme: ColorScheme,
    ready: ReaderState.Ready,
    book: Book?,
    currentChapter: Int,
    chapterStartPages: List<Int>?,
    modifier: Modifier = Modifier,
    onChapterClick: (ReaderNavigationTarget) -> Unit,
    colors: ReaderColors,
    quoteActions: QuoteActions,
    quotesNewestFirst: Boolean,
    onQuotesNewestFirst: (Boolean) -> Unit,
    bookmarks: ReaderBookmarks,
    /** Exact nav anchor when one spine chapter contains several subchapters. */
    currentNavigationIndex: Int? = null,
    /** Current flat item index in [ready.items], used to highlight headings inside a bundle note. */
    currentFlatIndex: Int = 0,
    /** Changes when the Contents button opens the panel again. */
    openRequest: Int = 0,
) {
    val isBundle = ready.book.isMarkdownBundle
    val tabs = remember(isBundle) { ReaderPanelTab.entries.filter { isBundle || it != ReaderPanelTab.VAULT } }
    val defaultTab = tabs.indexOf(ReaderPanelTab.CONTENTS)
    var tab by rememberSaveable(ready.book.id, isBundle) { mutableIntStateOf(defaultTab) }
    LaunchedEffect(openRequest, defaultTab) { tab = defaultTab }

    val bundleNoteHeadings = remember(isBundle, ready.items, ready.chapterStarts, currentChapter) {
        if (isBundle) markdownBundleNoteHeadings(ready.items, ready.chapterStarts, currentChapter) else emptyList()
    }
    val bundleCurrentHeadingIndex = remember(isBundle, bundleNoteHeadings, currentFlatIndex) {
        if (!isBundle) null
        else bundleNoteHeadings.indexOfLast { entry ->
            val target = entry.target as? ReaderNavigationTarget.ReadingOrder
            target != null && target.flatItemIndex <= currentFlatIndex
        }.takeIf { it >= 0 }
    }

    // Match the reader surface even while the app-wide theme is transitioning.
    MaterialTheme(colorScheme = colorScheme) {
        Column(modifier.fillMaxSize()) {
            // Read as a whole: one row, whatever the length of the words or the size of the system text.
            SettingsGroup { ReaderPanelTabs(tabs, tab.coerceIn(0, tabs.lastIndex), colors) { tab = it } }

            Box(Modifier.weight(1f)) {
                when (tabs[tab.coerceIn(0, tabs.lastIndex)]) {
                    ReaderPanelTab.VAULT -> MarkdownBundleVaultTab(
                        ready = ready,
                        colors = colors,
                        currentChapter = currentChapter,
                        onOpenNote = onChapterClick,
                    )
                    ReaderPanelTab.CONTENTS -> if (isBundle) ContentsTab(
                        ready = ready,
                        colors = colors,
                        currentChapter = currentChapter,
                        chapterStartPages = null,
                        onChapterClick = onChapterClick,
                        currentNavigationIndex = bundleCurrentHeadingIndex,
                        openRequest = openRequest,
                        entriesOverride = bundleNoteHeadings,
                        emptyState = {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = stringResource(R.string.reader_contents_no_headings),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(10.dp))
                                TextButton(onClick = { tab = 0 }) {
                                    Text(stringResource(R.string.reader_open_vault))
                                }
                            }
                        },
                    )
                    else ContentsTab(ready, colors, currentChapter, chapterStartPages, onChapterClick, currentNavigationIndex, openRequest)
                    ReaderPanelTab.BOOKMARKS -> BookmarksTab(book?.bookmarks.orEmpty(), colors, bookmarks)
                    ReaderPanelTab.QUOTES -> QuotesTab(ready, book, colors, quotesNewestFirst, onQuotesNewestFirst, quoteActions)
                }
            }
        }
    }
}

/**
 * The table of contents as a collapsible tree: parts contain books contain
 * chapters (chapter depths come from the file's own hierarchy). Group rows
 * expand/collapse their subtree with the chevron; every row still jumps to
 * its chapter, and the right edge shows the page it starts on.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ContentsTab(
    ready: ReaderState.Ready,
    colors: ReaderColors,
    currentChapter: Int,
    chapterStartPages: List<Int>?,
    onChapterClick: (ReaderNavigationTarget) -> Unit,
    currentNavigationIndex: Int?,
    openRequest: Int,
    entriesOverride: List<ReaderNavigationEntry>? = null,
    emptyState: (@Composable () -> Unit)? = null,
) {
    val entries = entriesOverride ?: ready.navigation
    val tree = remember(entries) { ReaderContentsTree(entries.map { it.depth }) }
    val currentEntryIndex = remember(entries, currentChapter, currentNavigationIndex, entriesOverride) {
        currentNavigationIndex?.takeIf { it in entries.indices }
            ?: if (entriesOverride != null) null else entries.indexOfFirst { entry ->
                (entry.target as? ReaderNavigationTarget.ReadingOrder)?.chapterIndex == currentChapter
            }.takeIf { it >= 0 }
    }
    val collapsed = remember(tree) {
        val expanded = currentEntryIndex?.let { tree.ancestorsOf(it) + it }.orEmpty().toSet()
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
    val followCurrentEntry = ready.book.format != BookFormat.MD
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = tree.visiblePositionOf(currentEntryIndex, visibleIndices),
    )
    var previousOpenRequest by remember(tree) { mutableIntStateOf(Int.MIN_VALUE) }
    LaunchedEffect(tree, currentEntryIndex, openRequest, followCurrentEntry) {
        val opening = previousOpenRequest != openRequest
        // Keep the Markdown outline anchored while navigating its headings.
        if (!opening && !followCurrentEntry) return@LaunchedEffect
        var revealedRows = false
        currentEntryIndex?.let { current ->
            (tree.ancestorsOf(current) + current).forEach { index ->
                if (tree.isGroup[index] && collapsed[index] != false) {
                    collapsed[index] = false
                    revealedRows = true
                }
            }
        }
        if (revealedRows) withFrameNanos { }
        val visible = tree.visibleIndices { collapsed[it] == true }
        if (visible.isEmpty()) return@LaunchedEffect
        val target = tree.visiblePositionOf(currentEntryIndex, visible)
        previousOpenRequest = openRequest
        if (opening) {
            listState.scrollToCentre(target)
        } else if (listState.layoutInfo.visibleItemsInfo.none { it.index == target }) {
            // A tapped row stays under the finger. Only bring the current row
            // into view if navigation elsewhere moved it outside this viewport.
            listState.glideToCentre(target)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(topStart = PanelCorner, topEnd = PanelCorner)),
    ) {
        if (!ready.globalCoordinatesReady) Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LoadingIndicator(Modifier.size(24.dp), color = scheme.primary)
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.reader_loading_chapters),
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant,
            )
        }
        if (entries.isEmpty() && emptyState != null) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                emptyState()
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) {
                itemsIndexed(
                    items = visibleIndices,
                    key = { _, index -> index },
                    contentType = { _, index -> if (tree.isGroup[index]) "group" else "chapter" },
                ) { visibleIndex, index ->
                    val entry = entries[index]
                    val group = tree.isGroup[index]
                    val isCurrent = index == currentEntryIndex
                    val previous = visibleIndices.getOrNull(visibleIndex - 1)
                    val startsSection = group || previous != null && tree.parent[previous] != tree.parent[index]
                    val title = entry.title ?: stringResource(R.string.reader_chapter_n, index + 1)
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
                            .clickable { onChapterClick(entry.target) }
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
                                fontWeight = if (group || isCurrent && followCurrentEntry) {
                                    FontWeight.SemiBold
                                } else {
                                    FontWeight.Normal
                                },
                                color = scheme.onSurface,
                            )
                        }
                        val page = (entry.target as? ReaderNavigationTarget.ReadingOrder)
                            ?.chapterIndex?.let { chapterStartPages?.getOrNull(it) }
                            ?.takeIf { it >= 0 }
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
            }
        }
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

/**
 * Reader sheets stay this much shorter than the window on purpose: when a
 * sheet grows to full height in this material3 alpha, expanding it misaligns
 * the sheet's hit targets and its controls stop responding to taps. Keeping
 * the sheet below the status bar avoids that regime entirely; anything that
 * doesn't fit scrolls inside the sheet.
 */
@Composable
internal fun sheetMaxContentHeight(): Dp =
    with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() - 140.dp }.coerceAtLeast(0.dp)
