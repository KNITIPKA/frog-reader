package com.example.frogreader.ui.profile

import android.text.format.DateFormat
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.example.frogreader.ui.reader.quoteDocumentLocation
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

@Composable
internal fun QuoteCard(
    book: Book, quote: Quote, shape: Shape, busy: Boolean,
    onEdit: () -> Unit, onMore: () -> Unit, modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable(quote.id) { mutableStateOf(false) }
    var hasOverflow by remember(quote.text) { mutableStateOf(false) }
    val canToggle = hasOverflow || expanded
    val location = remember(book, quote) { quoteDocumentLocation(book, quote) }
    Surface(modifier, shape = shape, color = colors.dockSurface) {
        Column(
            Modifier.then(if (!canToggle) Modifier else Modifier.clickable { expanded = !expanded }).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 11.dp),
        ) {
            Row(Modifier.heightIn(min = 26.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(frogIcon(R.drawable.ic_fr_quote), null, Modifier.size(15.dp), tint = colors.quoteInk(quote.color))
                Text(savedPassageLocationLabel(book, location, quote.chapterIndex), Modifier.weight(1f).padding(start = 7.dp),
                    fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium,
                    color = colors.onSurfaceVariant)
                PassageMore(onMore)
            }
            Text(
                quote.text, textAlign = TextAlign.Start, fontFamily = FontFamily.Serif, fontSize = 17.5.sp, lineHeight = 27.sp, letterSpacing = 0.sp,
                maxLines = if (expanded) Int.MAX_VALUE else 7, overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!expanded) hasOverflow = it.hasVisualOverflow },
                modifier = Modifier.fillMaxWidth().padding(top = 9.dp, bottom = 11.dp).animateContentSize(FrogMotion.resize),
            )
            if (canToggle) QuietAction(
                stringResource(if (expanded) R.string.quotes_bookmarks_show_less else R.string.quotes_bookmarks_read_more),
            ) { expanded = !expanded }
            if (location == null) Text(stringResource(R.string.quotes_bookmarks_unlinked_quote), Modifier.padding(bottom = 10.dp),
                fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.sp, color = colors.onSurfaceVariant)
            val note = quote.note?.takeIf { it.isNotBlank() }
            Unfolding(note) { ThoughtNote(it, enabled = !busy, onEdit) }
            Row(Modifier.fillMaxWidth().heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(savedDate(quote.createdAtMillis), Modifier.weight(1f), fontSize = 12.sp, lineHeight = 16.sp,
                    letterSpacing = 0.sp, fontWeight = FontWeight.Medium, color = colors.onSurfaceVariant)
                Popping(note == null) {
                    OversizedIconButton(R.drawable.ic_fr_message_square_plus,
                        stringResource(R.string.quotes_bookmarks_add_thoughts), 18.dp, colors.onSurfaceVariant, enabled = !busy, onClick = onEdit)
                }
            }
        }
    }
}

@Composable
private fun ThoughtNote(note: String, enabled: Boolean, onEdit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    PressSurface(onEdit, Modifier.fillMaxWidth().padding(bottom = 10.dp), enabled = enabled,
        shape = RoundedCornerShape(13.dp), color = lerp(colors.dockSurface, colors.sheetControl, .62f), contentColor = colors.onSurface) {
        Row(Modifier.height(IntrinsicSize.Min).padding(start = 9.dp, end = 13.dp, top = 10.dp, bottom = 11.dp)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(colors.primary, CircleShape))
            Column(Modifier.weight(1f).padding(start = 9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.quotes_bookmarks_my_thoughts), Modifier.weight(1f), fontSize = 12.5.sp,
                        lineHeight = 17.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, color = colors.primary)
                    Icon(frogIcon(R.drawable.ic_fr_pencil), stringResource(R.string.quotes_bookmarks_edit_thoughts),
                        Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                }
                Text(note, fontSize = 13.5.sp, lineHeight = 20.sp, letterSpacing = 0.sp,
                    color = lerp(colors.onSurface, colors.onSurfaceVariant, .12f))
            }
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
private fun PassageMore(onClick: () -> Unit) = OversizedIconButton(R.drawable.ic_fr_ellipsis_vertical,
    stringResource(R.string.quotes_bookmarks_actions), 19.dp, MaterialTheme.colorScheme.onSurfaceVariant, onClick = onClick)

/** A 48dp target that takes only its icon's room in the layout, aligned with the text edge. */
@Composable
private fun OversizedIconButton(icon: Int, label: String, size: Dp, tint: androidx.compose.ui.graphics.Color,
    enabled: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.size(size), Alignment.Center) {
        IconButton(onClick, Modifier.requiredSize(48.dp), enabled = enabled) {
            Icon(frogIcon(icon), label, Modifier.size(size), tint = tint)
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
