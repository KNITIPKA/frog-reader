package com.example.frogreader.ui.profile

import android.text.format.DateFormat
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.DocumentLocation
import com.example.frogreader.data.model.Quote
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.library.BookCover
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.reader.bookmarkDocumentLocation
import com.example.frogreader.ui.reader.quoteColorLabel
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.LiterataFamily
import com.example.frogreader.ui.theme.dockSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.quoteInk
import com.example.frogreader.ui.theme.sheetControl
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun AnnotationBookCover(book: Book, coverOf: (Book) -> File?, width: Dp, height: Dp) {
    val file = remember(book.id, book.coverFileName) { coverOf(book) }
    Box(Modifier.size(width, height).clip(RoundedCornerShape(8.dp))) {
        BookCover(book, file, titleSize = 7.sp, padding = 5.dp)
    }
}

private const val FoldedQuoteLines = 7
private const val FoldedQuoteSlack = 2
private val CardStart = 28.dp
private val CardEnd = 16.dp
private val BlankLines = Regex("\\n\\s*\\n")

/**
 * A saved quote as a list shows it. The text joins paragraphs with a blank line, and in verse every line is one:
 * here such a break is a new line with a small gap. Copying and sharing use the saved text itself.
 */
internal fun quoteForDisplay(text: String): AnnotatedString {
    val paragraphs = text.split(BlankLines)
    if (paragraphs.size == 1) return AnnotatedString(text)
    return buildAnnotatedString {
        paragraphs.forEachIndexed { index, paragraph ->
            if (index > 0) withStyle(ParagraphStyle(lineHeight = 6.sp)) { withStyle(SpanStyle(fontSize = 3.sp)) { append(" ") } }
            withStyle(ParagraphStyle()) { append(paragraph) }
        }
    }
}

/**
 * One saved quote, the same in the profile, inside a book and in PDF: the bar and the spoken place carry its color.
 * A tap opens the place when there is [onOpen], otherwise it unfolds a long quote.
 */
@Composable
internal fun QuoteCard(
    quote: Quote, place: String, shape: Shape, busy: Boolean, onNote: () -> Unit, onMore: () -> Unit,
    modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.dockSurface,
    problem: String? = null, onOpen: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable(quote.id) { mutableStateOf(false) }
    val text = remember(quote.text) { quoteForDisplay(quote.text) }
    // The gaps of verse are rows of the text too.
    val folded = remember(quote.text) { FoldedQuoteLines + BlankLines.findAll(quote.text).take(FoldedQuoteLines - 1).count() }
    val style = LocalTextStyle.current.merge(TextStyle(textAlign = TextAlign.Start, fontFamily = LiterataFamily, fontSize = 17.sp,
        lineHeight = 26.sp, letterSpacing = 0.sp))
    val measurer = rememberTextMeasurer(1)
    val ink = colors.quoteInk(quote.color)
    val spoken = "$place. ${quoteColorLabel(quote.color)}"
    Surface(modifier, shape = shape, color = color, contentColor = colors.onSurface) { BoxWithConstraints {
        // A quote folds only when that hides more than a couple of lines.
        val width = constraints.maxWidth - with(LocalDensity.current) { (CardStart + CardEnd).roundToPx() }
        val canToggle = remember(text, width, style, measurer) {
            measurer.measure(text, style, maxLines = folded + FoldedQuoteSlack, constraints = Constraints(maxWidth = width.coerceAtLeast(0))).hasVisualOverflow
        }
        val tap = when {
            onOpen != null -> Modifier.clickable(onClickLabel = stringResource(R.string.quotes_bookmarks_open_in_book), onClick = onOpen)
            canToggle -> Modifier.clickable { expanded = !expanded }
            else -> Modifier
        }
        Column(
            tap.fillMaxWidth().drawBehind {
                val width = 4.dp.toPx()
                val inset = 14.dp.toPx()
                val left = if (layoutDirection == LayoutDirection.Ltr) 12.dp.toPx() else size.width - 12.dp.toPx() - width
                drawRoundRect(ink, Offset(left, inset), Size(width, (size.height - inset * 2).coerceAtLeast(0f)), CornerRadius(width / 2))
            }.padding(start = CardStart, end = CardEnd, top = 12.dp),
        ) {
            Row(Modifier.heightIn(min = 26.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(place, Modifier.weight(1f).padding(end = 14.dp).semantics { contentDescription = spoken },
                    fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold,
                    color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                PassageMore(onMore, dotsAtEnd = true)
            }
            Text(
                text, style = style, maxLines = if (canToggle && !expanded) folded else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 10.dp).animateContentSize(FrogMotion.resize),
            )
            if (canToggle) QuietAction(
                stringResource(if (expanded) R.string.quotes_bookmarks_show_less else R.string.quotes_bookmarks_read_more),
            ) { expanded = !expanded }
            problem?.let {
                Text(it, Modifier.padding(bottom = 10.dp), fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.sp, color = colors.onSurfaceVariant)
            }
            val note = quote.note?.takeIf { it.isNotBlank() }
            Unfolding(note) { QuoteNote(it, lerp(color, colors.onSurface, .07f), enabled = !busy, onNote) }
            Row(Modifier.fillMaxWidth().heightIn(min = if (note == null) 48.dp else 42.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(savedDate(quote.createdAtMillis), Modifier.weight(1f), fontSize = 12.5.sp, lineHeight = 17.sp,
                    letterSpacing = 0.sp, fontWeight = FontWeight.Medium, color = colors.onSurfaceVariant)
                Popping(note == null) { AddNote(enabled = !busy, onNote) }
            }
        }
    } }
}

/** Ends on the edge of the text above it; the whole height of the row answers a finger. */
@Composable
private fun AddNote(enabled: Boolean, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val ink = MaterialTheme.colorScheme.primary
    Row(
        Modifier.pressScale(press).clickable(press, null, enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(frogIcon(R.drawable.ic_fr_notebook_pen), null, Modifier.size(16.dp), tint = ink)
        Text(stringResource(R.string.quote_note_add), fontSize = 13.5.sp, lineHeight = 18.sp, letterSpacing = 0.sp,
            fontWeight = FontWeight.SemiBold, color = ink)
    }
}

@Composable
private fun QuoteNote(note: String, color: Color, enabled: Boolean, onEdit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    PressSurface(onEdit, Modifier.fillMaxWidth(), enabled = enabled, shape = RoundedCornerShape(14.dp),
        color = color, contentColor = colors.onSurface) {
        Column(Modifier.padding(start = 13.dp, end = 13.dp, top = 10.dp, bottom = 11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.quote_note_mine), Modifier.weight(1f), fontSize = 12.5.sp,
                    lineHeight = 17.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, color = colors.primary)
                Icon(frogIcon(R.drawable.ic_fr_pencil), stringResource(R.string.quote_note_edit),
                    Modifier.size(14.dp), tint = colors.onSurfaceVariant)
            }
            Text(note, textAlign = TextAlign.Start, fontSize = 14.5.sp, lineHeight = 21.sp, letterSpacing = 0.sp)
        }
    }
}

@Composable
internal fun BookmarkRow(entry: SavedBookmark, shape: Shape, onOpen: () -> Unit, onBookInfo: () -> Unit,
    onMore: () -> Unit, modifier: Modifier = Modifier) {
    val (book, bookmark) = entry
    val colors = MaterialTheme.colorScheme
    val location = remember(book, bookmark) { bookmarkDocumentLocation(book, bookmark) }
    val place = savedPassageLocationLabel(book, location, bookmark.chapterIndex)
    val excerpt = remember(bookmark.preview) { bookmarkExcerpt(bookmark.preview) }
    val date = savedDate(bookmark.createdAtMillis)
    val canOpen = book.fileName != null && location != null
    PressSurface({ if (canOpen) onOpen() else onBookInfo() }, modifier, shape = shape, color = colors.dockSurface) {
        Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 14.dp, end = 16.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            Box(Modifier.size(36.dp).background(colors.highlightSurface, RoundedCornerShape(11.dp)), Alignment.Center) {
                Icon(frogIcon(R.drawable.ic_fr_bookmark), null, Modifier.size(17.dp), tint = colors.onHighlightSurface)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(excerpt.ifBlank { place }, fontSize = 15.5.sp, lineHeight = 20.sp, letterSpacing = (-.15).sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(if (excerpt.isBlank()) date else "$place · $date", fontSize = 12.5.sp, lineHeight = 17.sp,
                    letterSpacing = 0.sp, fontWeight = FontWeight.Medium, color = colors.onSurfaceVariant)
                // A missing file is explained once above the list.
                if (book.fileName != null && !canOpen) Text(stringResource(R.string.quotes_bookmarks_unlinked_bookmark),
                    fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.sp, color = colors.onSurfaceVariant)
            }
            PassageMore(onMore)
        }
    }
}

@Composable
private fun PassageMore(onClick: () -> Unit, dotsAtEnd: Boolean = false) = OversizedIconButton(R.drawable.ic_fr_ellipsis_vertical,
    stringResource(R.string.quotes_bookmarks_actions), 19.dp, MaterialTheme.colorScheme.onSurfaceVariant,
    // The dots stand in the middle of their icon: moved, they end where the text below them ends.
    shift = if (dotsAtEnd) 7.dp else 0.dp, onClick = onClick)

/** A 48dp target that takes only its icon's room in the layout, aligned with the text edge. */
@Composable
private fun OversizedIconButton(icon: Int, label: String, size: Dp, tint: Color,
    shift: Dp = 0.dp, onClick: () -> Unit) {
    Box(Modifier.size(size), Alignment.Center) {
        IconButton(onClick, Modifier.requiredSize(48.dp)) {
            Icon(frogIcon(icon), label, Modifier.offset(shift).size(size), tint = tint)
        }
    }
}

@Composable
private fun QuietAction(label: String, onClick: () -> Unit) {
    Swapping(label, Modifier.clickable(onClick = onClick).padding(top = 2.dp, bottom = 12.dp)) {
        Text(it, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary)
    }
}

/** "Nov 2", with the year once it is not this one. */
@Composable
internal fun savedDate(millis: Long): String {
    val locale = readingLogUiLocale(LocalConfiguration.current.locales[0])
    return remember(millis, locale) {
        val date = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
        val skeleton = if (date.year == LocalDate.now().year) "MMMd" else "MMMdyyyy"
        readingLogDateFormatter(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(date)
    }
}

@Composable
internal fun savedPassageLocationLabel(book: Book, location: DocumentLocation?, legacyChapterIndex: Int): String =
    when (location) {
        is DocumentLocation.Pdf -> stringResource(R.string.saved_passage_pdf_page, location.pageIndex + 1)
        is DocumentLocation.Reflowable -> stringResource(R.string.reader_chapter_n, location.chapterIndex + 1)
        null -> if (book.format != BookFormat.PDF && legacyChapterIndex >= 0) {
            stringResource(R.string.reader_chapter_n, legacyChapterIndex + 1)
        } else stringResource(R.string.saved_passage_location_unavailable)
    }

@Composable
internal fun MissingBookHint(modifier: Modifier, onBookInfo: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.dockSurface, shape = RoundedCornerShape(24.dp), modifier = modifier.padding(bottom = 7.dp)) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)) {
            Text(stringResource(R.string.quotes_bookmarks_missing_book), fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp)
            TextButton(onBookInfo, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.quotes_bookmarks_book_details)) }
        }
    }
}

@Composable
internal fun EmptyQuotesAndBookmarks(modifier: Modifier, query: String, icon: Int, title: Int, hint: Int, onClearSearch: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val searching = query.isNotBlank()
    Column(modifier.fillMaxWidth().padding(vertical = 44.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(46.dp).background(colors.highlightSurface, RoundedCornerShape(15.dp)), Alignment.Center) {
            Icon(frogIcon(if (searching) R.drawable.ic_fr_search else icon), null, Modifier.size(21.dp), tint = colors.onHighlightSurface)
        }
        Spacer(Modifier.height(3.dp))
        Text(stringResource(if (searching) R.string.quotes_bookmarks_no_results else title), fontSize = 16.sp, lineHeight = 21.sp,
            letterSpacing = (-.2).sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(stringResource(if (searching) R.string.quotes_bookmarks_no_results_hint else hint), fontSize = 13.5.sp, lineHeight = 19.sp,
            letterSpacing = 0.sp, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        if (searching) Surface(onClearSearch, Modifier.padding(top = 8.dp), shape = CircleShape, color = colors.sheetControl) {
            Text(stringResource(R.string.quotes_bookmarks_clear_search), Modifier.padding(horizontal = 18.dp, vertical = 13.dp),
                fontSize = 14.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
