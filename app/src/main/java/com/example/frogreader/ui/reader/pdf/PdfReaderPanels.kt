package com.example.frogreader.ui.reader.pdf

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.Bookmark
import com.example.frogreader.data.model.DocumentLocation
import com.example.frogreader.data.model.PdfOutline
import com.example.frogreader.data.model.PdfOutlineEntry
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.components.ButtonTone
import com.example.frogreader.ui.components.FrogButton
import com.example.frogreader.ui.profile.EmptyQuotesAndBookmarks
import com.example.frogreader.ui.reader.BookmarksTab
import com.example.frogreader.ui.reader.ContentsList
import com.example.frogreader.ui.reader.ContentsLoading
import com.example.frogreader.ui.reader.GlyphPart
import com.example.frogreader.ui.reader.GlyphPose
import com.example.frogreader.ui.reader.PanelHint
import com.example.frogreader.ui.reader.PanelTab
import com.example.frogreader.ui.reader.QuoteActions
import com.example.frogreader.ui.reader.QuoteList
import com.example.frogreader.ui.reader.ReaderBookmarks
import com.example.frogreader.ui.reader.ReaderColors
import com.example.frogreader.ui.reader.ReaderContentsTree
import com.example.frogreader.ui.reader.ReaderGlyph
import com.example.frogreader.ui.reader.ReaderPanelTab
import com.example.frogreader.ui.reader.ReaderPanelTabs
import com.example.frogreader.ui.reader.SettingsGroup
import com.example.frogreader.ui.reader.bookmarkDocumentLocation
import com.example.frogreader.ui.reader.quoteDocumentLocation

/** One-based input is converted only to a genuine PDF page, never a chapter. */
internal fun pdfPageIndexFromInput(input: String, pageCount: Int): Int? =
    input.trim().toIntOrNull()?.takeIf { it in 1..pageCount }?.minus(1)

/** Pick the closest preceding target; source order breaks ties between headings on one page. */
internal fun currentPdfOutlineIndex(entries: List<PdfOutlineEntry>, currentPage: Int, pageCount: Int): Int {
    var currentIndex = -1
    var closestPage = -1
    entries.forEachIndexed { index, entry ->
        val page = entry.pageIndex
        if (page != null && page in 0 until pageCount && page <= currentPage && page >= closestPage) {
            currentIndex = index
            closestPage = page
        }
    }
    return currentIndex
}

/** The sections of the two panels of a PDF, with the icons and movements of the panel of a book. */
internal enum class PdfPanelTab(override val label: Int, override val glyph: ReaderGlyph, override val fills: Boolean) : PanelTab {
    CHAPTERS(R.string.pdf_panel_chapters, ReaderPanelTab.CONTENTS.glyph, false),
    PAGES(R.string.pdf_panel_pages, PdfTabGlyphs.Pages, true),
    HIGHLIGHTS(R.string.pdf_saved_highlights, ReaderPanelTab.QUOTES.glyph, true),
    NOTES(R.string.pdf_saved_notes, PdfTabGlyphs.Note, true),
    BOOKMARKS(R.string.pdf_panel_bookmarks, ReaderPanelTab.BOOKMARKS.glyph, true),
}

private val ContentsTabs = listOf(PdfPanelTab.CHAPTERS, PdfPanelTab.PAGES)
private val SavedTabs = listOf(PdfPanelTab.HIGHLIGHTS, PdfPanelTab.NOTES, PdfPanelTab.BOOKMARKS)

/** Shapes from Lucide 1.17.0, as in `ReaderGlyphs`. */
private object PdfTabGlyphs {
    private val Filled = GlyphPose(fill = 1f)

    val Pages = ReaderGlyph(
        GlyphPart("M4 3h5q1 0 1 1v5q0 1-1 1h-5q-1 0-1-1v-5q0-1 1-1Z", on = Filled, push = Offset(-2f, -2f)),
        GlyphPart("M15 3h5q1 0 1 1v5q0 1-1 1h-5q-1 0-1-1v-5q0-1 1-1Z", on = Filled, push = Offset(2f, -2f)),
        GlyphPart("M15 14h5q1 0 1 1v5q0 1-1 1h-5q-1 0-1-1v-5q0-1 1-1Z", on = Filled, push = Offset(2f, 2f)),
        GlyphPart("M4 14h5q1 0 1 1v5q0 1-1 1h-5q-1 0-1-1v-5q0-1 1-1Z", on = Filled, push = Offset(-2f, 2f)),
    )
    val Note = ReaderGlyph(
        GlyphPart("M16 3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V8Z", on = Filled, push = Offset(0f, -2f), pushTurn = -14f),
        GlyphPart("M15 3v4a2 2 0 0 0 2 2h4", push = Offset(0f, -2f), pushTurn = -14f),
    )
}

@Composable
private fun PdfPanel(
    tabs: List<PdfPanelTab>, selected: Int, colors: ReaderColors, onSelect: (Int) -> Unit, modifier: Modifier, content: @Composable (PdfPanelTab) -> Unit,
) {
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        SettingsGroup { ReaderPanelTabs(tabs, selected, colors, onSelect) }
        Box(Modifier.weight(1f)) { content(tabs[selected]) }
    }
}

/** Contents drawer: the embedded outline, and page thumbnails (not implemented yet). */
@Composable
internal fun PdfContentsPanel(
    bookId: String,
    pageCount: Int,
    currentPage: Int,
    colors: ReaderColors,
    onPageNavigate: (Int) -> Unit,
    outlineState: PdfOutlineState = PdfOutlineState.Idle,
    onLoadOutline: () -> Unit = {},
    onRetryOutline: () -> Unit = {},
    initialTab: PdfPanelTab = PdfPanelTab.CHAPTERS,
    modifier: Modifier = Modifier,
) {
    var selected by rememberSaveable(bookId) { mutableIntStateOf(ContentsTabs.indexOf(initialTab)) }
    LaunchedEffect(bookId, selected) {
        if (ContentsTabs[selected] == PdfPanelTab.CHAPTERS) onLoadOutline()
    }
    PdfPanel(ContentsTabs, selected, colors, { selected = it }, modifier) { tab ->
        if (tab == PdfPanelTab.CHAPTERS) PdfContents(outlineState, pageCount, currentPage, colors, onPageNavigate, onRetryOutline)
        else PdfPanelNote(R.drawable.ic_fr_layout_grid, R.string.pdf_page_previews_title, R.string.pdf_page_previews_soon)
    }
}

/** An icon, a title and a line of explanation in place of a list; scrolls in a panel that is only half open. */
@Composable
private fun PdfPanelNote(icon: Int, title: Int, hint: Int, action: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        EmptyQuotesAndBookmarks(Modifier, "", icon, title, hint) {}
        action?.invoke()
    }
}

/** PDF passages stay in one saved collection, with separate views for highlights and notes. */
@Composable
internal fun PdfSavedPanel(
    book: Book,
    pageCount: Int,
    currentPage: Int,
    colors: ReaderColors,
    onNavigate: (DocumentLocation.Pdf) -> Unit,
    onBookmark: () -> Unit,
    onRemoveBookmark: (Bookmark) -> Unit,
    onRemoveQuote: (String) -> Unit,
    onCopy: (String) -> Unit,
    onQuoteNote: (Quote) -> Unit = {},
    onQuoteColor: (String, QuoteColor) -> Unit = { _, _ -> },
    quotesNewestFirst: Boolean = false,
    onQuotesNewestFirst: (Boolean) -> Unit = {},
    bookmarksNewestFirst: Boolean = false,
    onBookmarksNewestFirst: (Boolean) -> Unit = {},
    initialTab: PdfPanelTab = PdfPanelTab.HIGHLIGHTS,
    modifier: Modifier = Modifier,
) {
    var selected by rememberSaveable(book.id) { mutableIntStateOf(SavedTabs.indexOf(initialTab)) }
    val resources = LocalResources.current
    fun DocumentLocation?.onPage() = (this as? DocumentLocation.Pdf)?.takeIf { it.pageIndex in 0 until pageCount }
    PdfPanel(SavedTabs, selected, colors, { selected = it }, modifier.imePadding()) { tab ->
        if (tab == PdfPanelTab.BOOKMARKS) {
            // A bookmark whose page this file does not have is shown as lost. What is saved stays as it was.
            val saved = remember(book.bookmarks, pageCount) {
                book.bookmarks.map { it.copy(orphaned = it.orphaned || bookmarkDocumentLocation(book, it).onPage() == null) }
            }
            BookmarksTab(
                saved, colors,
                ReaderBookmarks(
                    here = saved.firstOrNull { !it.orphaned && bookmarkDocumentLocation(book, it).onPage()?.pageIndex == currentPage },
                    chapterOf = { bookmark -> bookmarkDocumentLocation(book, bookmark).onPage()?.let { resources.getString(R.string.saved_passage_pdf_page, it.pageIndex + 1) } },
                    onToggleHere = { onBookmark() },
                    onOpen = { bookmark -> bookmarkDocumentLocation(book, bookmark).onPage()?.let(onNavigate) },
                    onRemove = { shown -> book.bookmarks.firstOrNull { it.id == shown.id }?.let(onRemoveBookmark) },
                    newestFirst = bookmarksNewestFirst, onNewestFirst = onBookmarksNewestFirst,
                ),
            )
        } else key(tab) {
            val notes = tab == PdfPanelTab.NOTES
            QuoteList(
                book, remember(book.quotes, notes) { book.quotes.filter { !it.note.isNullOrBlank() == notes } },
                colors, quotesNewestFirst, onQuotesNewestFirst,
                QuoteActions(
                    onOpen = { quote -> quoteDocumentLocation(book, quote).onPage()?.let(onNavigate) },
                    onCopy = { onCopy(it.text) }, onNote = onQuoteNote,
                    onRecolor = { quote, color -> onQuoteColor(quote.id, color) }, onRemove = { onRemoveQuote(it.id) },
                ),
                placeOf = { quote ->
                    quoteDocumentLocation(book, quote).onPage()?.let { stringResource(R.string.saved_passage_pdf_page, it.pageIndex + 1) }
                        ?: stringResource(R.string.saved_passage_location_unavailable)
                },
                canOpen = { quoteDocumentLocation(book, it).onPage() != null },
                countText = if (notes) R.plurals.pdf_saved_notes_count else R.plurals.pdf_saved_highlights_count,
            ) {
                if (notes) EmptyQuotesAndBookmarks(Modifier, "", R.drawable.ic_fr_sticky_note, R.string.pdf_saved_notes_empty, R.string.pdf_saved_notes_hint) {}
                else EmptyQuotesAndBookmarks(Modifier, "", R.drawable.ic_fr_quote, R.string.pdf_saved_highlights_empty, R.string.pdf_saved_highlights_hint) {}
            }
        }
    }
}

@Composable
private fun PdfContents(
    state: PdfOutlineState, pageCount: Int, currentPage: Int, colors: ReaderColors, onNavigate: (Int) -> Unit, onRetry: () -> Unit,
) {
    when (state) {
        PdfOutlineState.Idle, PdfOutlineState.Loading -> ContentsLoading(stringResource(R.string.pdf_outline_loading), Modifier.padding(top = 8.dp))
        PdfOutlineState.Error -> PdfPanelNote(R.drawable.ic_fr_circle_alert, R.string.pdf_outline_error, R.string.pdf_outline_error_hint) {
            FrogButton(onRetry, Modifier.offset(y = (-20).dp), tone = ButtonTone.QUIET) { Text(stringResource(R.string.pdf_outline_retry)) }
        }
        is PdfOutlineState.Ready ->
            if (state.outline.entries.isEmpty()) PdfPanelNote(R.drawable.ic_fr_list, R.string.pdf_outline_empty, R.string.pdf_outline_empty_hint)
            else PdfOutlineList(state.outline, pageCount, currentPage, colors, onNavigate)
    }
}

@Composable
private fun PdfOutlineList(outline: PdfOutline, pageCount: Int, currentPage: Int, colors: ReaderColors, onNavigate: (Int) -> Unit) {
    val entries = outline.entries
    fun pageOf(index: Int) = entries[index].pageIndex?.takeIf { it in 0 until pageCount }
    var tapped by remember(entries) { mutableStateOf<PdfOutlineSelection?>(null) }
    val tappedPage = tapped?.let { entries[it.index].pageIndex }
    // A distant page may need its dimensions loaded first. Keep the exact row selected
    // while waiting and when multiple headings share the destination page.
    val chosen = tapped?.takeIf { currentPage == tappedPage || currentPage == it.sourcePage }?.index
    LaunchedEffect(tapped, currentPage) {
        val selection = tapped ?: return@LaunchedEffect
        tapped = when (currentPage) {
            tappedPage -> selection.copy(sourcePage = null)
            selection.sourcePage -> selection
            else -> null
        }
    }
    val onPage = remember(entries, currentPage, pageCount) { currentPdfOutlineIndex(entries, currentPage, pageCount) }
    ContentsList(
        tree = remember(entries) { ReaderContentsTree(entries.map { it.depth }) },
        current = (chosen ?: onPage).takeIf { it >= 0 }, colors = colors,
        titleOf = { entries[it].title.ifBlank { stringResource(R.string.pdf_outline_untitled) } },
        pageOf = ::pageOf, canOpen = { pageOf(it) != null },
        onOpen = { index ->
            pageOf(index)?.let { page ->
                tapped = PdfOutlineSelection(index, currentPage)
                onNavigate(page)
            }
        },
        footer = if (!outline.truncated) null else ({
            Text(stringResource(R.string.pdf_outline_truncated), Modifier.fillMaxWidth().padding(16.dp), color = colors.onChromeVariant, style = PanelHint)
        }),
    )
}

private data class PdfOutlineSelection(val index: Int, val sourcePage: Int?)
