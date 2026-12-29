package com.example.frogreader.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat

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
    val currentEntryIndex = remember(entries, currentChapter, currentNavigationIndex, entriesOverride) {
        currentNavigationIndex?.takeIf { it in entries.indices }
            ?: if (entriesOverride != null) null else entries.indexOfFirst { entry ->
                (entry.target as? ReaderNavigationTarget.ReadingOrder)?.chapterIndex == currentChapter
            }.takeIf { it >= 0 }
    }
    Column(Modifier.fillMaxSize()) {
        if (!ready.globalCoordinatesReady) ContentsLoading(stringResource(R.string.reader_loading_chapters), Modifier.padding(top = 8.dp))
        if (entries.isEmpty() && emptyState != null) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                emptyState()
            }
        } else {
            ContentsList(
                tree = remember(entries) { ReaderContentsTree(entries.map { it.depth }) },
                current = currentEntryIndex, colors = colors, openRequest = openRequest,
                titleOf = { index -> entries[index].title ?: stringResource(R.string.reader_chapter_n, index + 1) },
                pageOf = { index ->
                    (entries[index].target as? ReaderNavigationTarget.ReadingOrder)
                        ?.chapterIndex?.let { chapterStartPages?.getOrNull(it) }
                        ?.takeIf { it >= 0 }
                },
                onOpen = { onChapterClick(entries[it].target) },
                // Keep the Markdown outline anchored while navigating its headings.
                followCurrent = ready.book.format != BookFormat.MD,
                modifier = Modifier.weight(1f),
            )
        }
    }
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
