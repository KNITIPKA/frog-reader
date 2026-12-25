package com.example.frogreader.ui.profile

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.Bookmark
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.TickOnSwipe
import com.example.frogreader.ui.motion.rememberResort
import com.example.frogreader.ui.reader.quoteDocumentLocation
import com.example.frogreader.ui.theme.dockSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.sheetControl
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** How far the book card has slid under the title bar. The tabs below it stay in place. */
@Stable
internal class CollapsingBookCard(initial: Float) {
    var offset by mutableFloatStateOf(initial)
    var height by mutableIntStateOf(0)
    val fraction: Float get() = if (height == 0) 0f else (-offset / height).coerceIn(0f, 1f)

    /** Scrolling down hides the card first; it returns only when [list] is back at its top. */
    fun connection(list: () -> LazyListState) = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            if (available.y < 0f && (offset < 0f || list().canScrollForward)) consume(available.y) else Offset.Zero

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            if (available.y > 0f) consume(available.y) else Offset.Zero
    }

    private fun consume(delta: Float): Offset {
        val before = offset
        offset = (before + delta).coerceIn(-height.toFloat(), 0f)
        return Offset(0f, offset - before)
    }
}

/** Saved passages of one book: its card, two tabs, a count with the order, and the list. */
@Composable
internal fun SavedPassagesPage(
    annotations: BookQuotesAndBookmarks,
    card: CollapsingBookCard,
    coverOf: (Book) -> File?,
    query: String,
    initialTab: Int?,
    newestFirst: Boolean,
    bookmarksNewestFirst: Boolean,
    busy: Boolean,
    onToggleOrder: (quotes: Boolean) -> Unit,
    onClearSearch: () -> Unit,
    onOpen: (Quote?, Bookmark?) -> Unit,
    onEditThoughts: (Quote) -> Unit,
    onRecolor: (Quote, QuoteColor) -> Unit,
    onRemove: (Quote?, Bookmark?) -> Unit,
    onBookInfo: () -> Unit,
) {
    val book = annotations.book
    val pager = rememberPagerState(initialPage = initialTab ?: if (book.quotes.isEmpty()) 1 else 0) { 2 }
    val lists = listOf(rememberLazyListState(), rememberLazyListState())
    val scope = rememberCoroutineScope()
    val haptics = LocalFrogHaptics.current
    TickOnSwipe(pager)
    val locked = rememberSlow(busy)
    val connection = remember(card) { card.connection { lists[pager.currentPage] } }
    // Ids survive rotation; the passage itself is looked up, so a removed one closes its panel.
    var openQuote by rememberSaveable { mutableStateOf<String?>(null) }
    var openBookmark by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().nestedScroll(connection)) {
        Box(Modifier.fillMaxWidth().clipToBounds().layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            card.height = placeable.height
            val offset = card.offset.roundToInt().coerceIn(-placeable.height, 0)
            layout(placeable.width, placeable.height + offset) { placeable.placeRelative(0, offset) }
        }) { BookCard(book, coverOf) }
        // The tab answers at once, not when its page is halfway in.
        PassageTabs(pager.targetPage, annotations.quoteCount, annotations.bookmarkCount, card) { page ->
            if (page != pager.targetPage) haptics.tick()
            scope.launch { pager.animateScrollToPage(page, animationSpec = FrogMotion.move(.5f)) }
        }
        val quotesShown = pager.targetPage == 0
        val resort = rememberResort(annotations)
        PassageToolbar(
            shown = if (quotesShown) annotations.quotes.size else annotations.bookmarks.size,
            total = if (quotesShown) annotations.quoteCount else annotations.bookmarkCount,
            quotes = quotesShown, searching = query.isNotBlank(),
            newestFirst = if (quotesShown) newestFirst else bookmarksNewestFirst,
        ) {
            haptics.tick()
            val list = lists[pager.targetPage]
            resort({ list.requestScrollToItem(0) }) { onToggleOrder(quotesShown) }
        }
        HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.Top) { page ->
            val moving = rememberMoving(if (page == 0) annotations.quotes.map { it.id } else annotations.bookmarks.map { it.bookmark.id }) && !resort.running
            LazyColumn(Modifier.fillMaxSize().then(resort.modifier), lists[page], PaddingValues(16.dp, 2.dp, 16.dp, 24.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (book.fileName == null) item("missing", contentType = "missing_hint") { MissingBookHint(itemMotion(moving), onBookInfo) }
                if (page == 0) {
                    if (annotations.quotes.isEmpty()) item("empty", contentType = "empty") {
                        EmptyQuotesAndBookmarks(itemMotion(moving), query, R.drawable.ic_fr_quote, R.string.quotes_bookmarks_empty_book_quotes,
                            R.string.quotes_bookmarks_empty_quotes_hint, onClearSearch)
                    }
                    itemsIndexed(annotations.quotes, key = { _, quote -> "quote:${quote.id}" }, contentType = { _, _ -> "quote" }) { index, quote ->
                        val location = remember(book, quote) { quoteDocumentLocation(book, quote) }
                        QuoteCard(quote, savedPassageLocationLabel(book, location, quote.chapterIndex),
                            rowShape(index == 0, index == annotations.quotes.lastIndex, 24.dp), locked,
                            onNote = { if (!busy) onEditThoughts(quote) }, onMore = { openQuote = quote.id }, modifier = itemMotion(moving),
                            problem = if (location == null) stringResource(R.string.quotes_bookmarks_unlinked_quote) else null)
                    }
                } else {
                    if (annotations.bookmarks.isEmpty()) item("empty", contentType = "empty") {
                        EmptyQuotesAndBookmarks(itemMotion(moving), query, R.drawable.ic_fr_bookmark, R.string.quotes_bookmarks_empty_book_bookmarks,
                            R.string.quotes_bookmarks_empty_bookmarks_hint, onClearSearch)
                    }
                    itemsIndexed(annotations.bookmarks, key = { _, entry -> "bookmark:${entry.bookmark.id}" },
                        contentType = { _, _ -> "bookmark" }) { index, entry ->
                        BookmarkRow(entry, rowShape(index == 0, index == annotations.bookmarks.lastIndex, 24.dp),
                            onOpen = { onOpen(null, entry.bookmark) }, onBookInfo = onBookInfo,
                            onMore = { openBookmark = entry.bookmark.id }, modifier = itemMotion(moving))
                    }
                }
            }
        }
    }
    val quote = openQuote?.let { id -> book.quotes.firstOrNull { it.id == id } }
    val bookmark = openBookmark?.let { id -> book.bookmarks.firstOrNull { it.id == id } }
    if (quote != null || bookmark != null) SavedPassageSheet(book, quote, bookmark, busy,
        onOpen = { onOpen(quote, bookmark) },
        onEditThoughts = { quote?.let(onEditThoughts) },
        onRecolor = { color -> quote?.let { onRecolor(it, color) } },
        onRemove = { onRemove(quote, bookmark) },
        onDismiss = { openQuote = null; openBookmark = null })
}

@Composable
private fun BookCard(book: Book, coverOf: (Book) -> File?) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 3.dp).fillMaxWidth()
            .background(colors.dockSurface, RoundedCornerShape(24.dp, 24.dp, 6.dp, 6.dp)).padding(horizontal = 15.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        AnnotationBookCover(book, coverOf, 42.dp, 62.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(book.title, fontSize = 17.sp, lineHeight = 21.sp, letterSpacing = (-.3).sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            book.author?.takeIf { it.isNotBlank() }?.let {
                Text(it, fontSize = 13.5.sp, lineHeight = 18.sp, letterSpacing = 0.sp, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun PassageTabs(selected: Int, quotes: Int, bookmarks: Int, card: CollapsingBookCard, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        listOf(R.string.reader_quotes to quotes, R.string.reader_bookmarks to bookmarks).forEachIndexed { index, (label, count) ->
            val active = index == selected
            val ink by animateColorAsState(if (active) colors.onHighlightSurface else colors.onSurfaceVariant, FrogMotion.fade(), label = "tab ink")
            val fill = animateColorAsState(if (active) colors.highlightSurface else colors.dockSurface, FrogMotion.fade(), label = "tab fill")
            val badge = animateColorAsState(if (active) colors.onHighlightSurface.copy(alpha = .14f) else colors.sheetControl, FrogMotion.fade(), label = "tab badge")
            Row(
                Modifier.weight(1f).heightIn(min = 46.dp)
                    .graphicsLayer {
                        // Read here, so scrolling the card away only reshapes the corners.
                        val top = lerp(6.dp, 18.dp, card.fraction)
                        val bottom = lerp(24.dp, 18.dp, card.fraction)
                        shape = if (index == 0) RoundedCornerShape(top, 6.dp, 6.dp, bottom) else RoundedCornerShape(6.dp, top, bottom, 6.dp)
                        clip = true
                    }
                    .drawBehind { drawRect(fill.value) }
                    .selectable(active, role = Role.Tab) { onSelect(index) }.padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(label), Modifier.weight(1f, fill = false), fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.sp,
                    fontWeight = FontWeight.SemiBold, color = ink)
                Box(Modifier.defaultMinSize(22.dp, 20.dp)
                    .clip(CircleShape).drawBehind { drawRect(badge.value) }
                    .padding(horizontal = 6.dp), Alignment.Center) {
                    Swapping(count, alignment = Alignment.Center) {
                        Text(it.toString(), fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, color = ink)
                    }
                }
            }
        }
    }
}

@Composable
internal fun PassageToolbar(shown: Int, total: Int, quotes: Boolean, searching: Boolean, newestFirst: Boolean,
    modifier: Modifier = Modifier.padding(start = 22.dp, end = 14.dp), onToggleOrder: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.animateContentSize(FrogMotion.resize)) {
    if (total == 0) return@Box Spacer(Modifier.height(8.dp))
    val all = pluralStringResource(if (quotes) R.plurals.quotes_bookmarks_quotes_count else R.plurals.quotes_bookmarks_bookmarks_count, total, total)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Swapping(if (searching) stringResource(R.string.quotes_bookmarks_found, shown, all) else all, Modifier.weight(1f)) {
            Text(it, fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium, color = colors.onSurfaceVariant)
        }
        TextButton(onToggleOrder, Modifier.heightIn(min = 44.dp), enabled = shown > 1, contentPadding = PaddingValues(horizontal = 11.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant, disabledContentColor = colors.onSurfaceVariant)) {
            Swap(if (newestFirst) R.drawable.ic_fr_clock_arrow_down else R.drawable.ic_fr_book_open) {
                Icon(frogIcon(it), null, Modifier.size(15.dp), tint = colors.primary)
            }
            Spacer(Modifier.width(6.dp))
            Swapping(stringResource(if (newestFirst) R.string.quotes_bookmarks_newest_first else R.string.quotes_bookmarks_book_order)) {
                Text(it, fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    }
}
