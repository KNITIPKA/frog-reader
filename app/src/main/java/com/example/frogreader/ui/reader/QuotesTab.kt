package com.example.frogreader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.pluralText
import com.example.frogreader.ui.profile.EmptyQuotesAndBookmarks
import com.example.frogreader.ui.profile.PassageOrder
import com.example.frogreader.ui.profile.QuoteCard
import com.example.frogreader.ui.profile.SavedPassageSheet
import com.example.frogreader.ui.profile.itemMotion
import com.example.frogreader.ui.profile.rememberMoving
import com.example.frogreader.ui.profile.rowShape
import com.example.frogreader.ui.profile.sortedQuotes

/** What the Quotes tab can do with one quote of the open book. */
internal class QuoteActions(
    val onOpen: (Quote) -> Unit,
    val onCopy: (Quote) -> Unit,
    val onNote: (Quote) -> Unit,
    val onRecolor: (Quote, QuoteColor) -> Unit,
    val onRemove: (Quote) -> Unit,
)

/** Colors to choose from, in the order of the menu. One color alone gives nothing to choose. */
internal fun quoteFilterColors(quotes: List<Quote>): List<QuoteColor> =
    QuoteColor.entries.filter { color -> quotes.any { it.color == color } }.takeIf { it.size > 1 }.orEmpty()

/** The chosen color while it still can be chosen, otherwise null: all quotes. */
internal fun activeQuoteFilter(chosen: QuoteColor?, quotes: List<Quote>): QuoteColor? = chosen?.takeIf { it in quoteFilterColors(quotes) }

/** The quotes of the open book, with their colors, notes, order and a filter by color. */
@Composable
internal fun QuotesTab(
    ready: ReaderState.Ready,
    book: Book?,
    colors: ReaderColors,
    newestFirst: Boolean,
    onNewestFirst: (Boolean) -> Unit,
    actions: QuoteActions,
) = QuoteList(
    book, book?.quotes.orEmpty(), colors, newestFirst, onNewestFirst, actions,
    placeOf = { quote -> ready.chapterTitles.getOrNull(quote.chapterIndex)?.takeIf { it.isNotBlank() } ?: stringResource(R.string.reader_chapter_n, quote.chapterIndex + 1) },
    // A quote whose words are no longer in this file has nowhere to go, but keeps everything else.
    canOpen = { it.startItem >= 0 },
) { EmptyQuotesAndBookmarks(Modifier, "", R.drawable.ic_fr_quote, R.string.quotes_bookmarks_empty_book_quotes, R.string.reader_quotes_empty) {} }

/** Saved passages as tiles under a filter by color and their order. Shared by books and PDF. */
@Composable
internal fun QuoteList(
    book: Book?,
    quotes: List<Quote>,
    colors: ReaderColors,
    newestFirst: Boolean,
    onNewestFirst: (Boolean) -> Unit,
    actions: QuoteActions,
    placeOf: @Composable (Quote) -> String,
    canOpen: (Quote) -> Boolean,
    countText: Int = R.plurals.quotes_bookmarks_quotes_count,
    empty: @Composable () -> Unit,
) {
    if (book == null || quotes.isEmpty()) return LazyColumn(Modifier.fillMaxSize()) { item { empty() } }
    val haptics = LocalFrogHaptics.current
    var chosen by rememberSaveable(book.id) { mutableStateOf<QuoteColor?>(null) }
    val filter = activeQuoteFilter(chosen, quotes)
    // Forgotten for good, so that a restored quote does not bring the filter back.
    LaunchedEffect(filter) { chosen = filter }
    val shown = remember(quotes, newestFirst, filter) { sortedQuotes(quotes.filter { filter == null || it.color == filter }, newestFirst) }
    val moving = rememberMoving(shown.map { it.id })
    // The quote itself is looked up, so a removed one closes its panel.
    var menuFor by rememberSaveable(book.id) { mutableStateOf<String?>(null) }

    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        // The tools scroll away with the list: the half-open panel has little room.
        item("tools", contentType = "tools") {
            Row(Modifier.padding(start = 6.dp, end = 2.dp, top = 9.dp, bottom = 7.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                val inUse = quoteFilterColors(quotes)
                if (inUse.isEmpty()) Text(
                    pluralText(countText, quotes.size, quotes.size), Modifier.weight(1f).padding(start = 4.dp),
                    fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium, color = colors.onChromeVariant,
                ) else QuoteFilter(inUse, filter, colors, Modifier.weight(1f)) { haptics.tick(); chosen = it }
                if (quotes.size > 1) PassageOrder(newestFirst, onNewestFirst, Modifier.padding(start = 8.dp), labelled = inUse.isEmpty(), color = colors.control)
            }
        }
        itemsIndexed(shown, key = { _, quote -> "quote:${quote.id}" }, contentType = { _, _ -> "quote" }) { index, quote ->
            val anchored = canOpen(quote)
            QuoteCard(
                quote, placeOf(quote), rowShape(index == 0, index == shown.lastIndex, PanelCorner), busy = false,
                onNote = { actions.onNote(quote) }, onMore = { menuFor = quote.id }, modifier = itemMotion(moving),
                color = colors.tile,
                problem = if (anchored) null else stringResource(R.string.quotes_bookmarks_unlinked_quote),
                onOpen = if (anchored) ({ actions.onOpen(quote) }) else null,
            )
        }
    }
    quotes.firstOrNull { it.id == menuFor }?.let { quote ->
        SavedPassageSheet(book, quote, null, busy = false, onOpen = null, onEditThoughts = { actions.onNote(quote) },
            onRecolor = { actions.onRecolor(quote, it) }, onRemove = { actions.onRemove(quote) }, onDismiss = { menuFor = null },
            placeName = placeOf(quote), onCopy = { actions.onCopy(quote) })
    }
}

/** All, then a dot for every color in use. The chosen one carries a check mark, as in the selection menu. */
@Composable
private fun QuoteFilter(inUse: List<QuoteColor>, current: QuoteColor?, colors: ReaderColors, modifier: Modifier, onChoose: (QuoteColor?) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.horizontalScroll(rememberScrollState()).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
        val press = remember { MutableInteractionSource() }
        val all = current == null
        Box(Modifier.heightIn(min = 48.dp).pressScale(press).selectable(all, press, null, role = Role.RadioButton) { onChoose(null) }
            .padding(end = 6.dp), Alignment.Center) {
            Text(
                stringResource(R.string.quote_filter_all),
                Modifier.background(if (all) colors.selectedControl else colors.control, CircleShape).padding(horizontal = 16.dp, vertical = 7.dp),
                color = if (all) colors.onSelectedControl else scheme.onSurface,
                fontSize = 13.5.sp, lineHeight = 18.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold,
            )
        }
        inUse.forEach { color ->
            val source = remember(color) { MutableInteractionSource() }
            val name = quoteColorLabel(color)
            Box(
                Modifier.size(42.dp, 48.dp).pressScale(source)
                    .selectable(color == current, source, ripple(bounded = false, radius = 22.dp), role = Role.RadioButton) { onChoose(color) }
                    .semantics { contentDescription = name },
                Alignment.Center,
            ) {
                Box(Modifier.size(26.dp).background(colors.quoteInk(color), CircleShape), Alignment.Center) {
                    if (color == current) Icon(frogIcon(R.drawable.ic_fr_check), null, Modifier.size(16.dp), tint = colors.chrome)
                }
            }
        }
    }
}
