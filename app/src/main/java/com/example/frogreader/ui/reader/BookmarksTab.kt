package com.example.frogreader.ui.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Bookmark
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.pluralText
import com.example.frogreader.ui.profile.EmptyQuotesAndBookmarks
import com.example.frogreader.ui.profile.PassageOrder
import com.example.frogreader.ui.profile.Swapping
import com.example.frogreader.ui.profile.bookmarkExcerpt
import com.example.frogreader.ui.profile.itemMotion
import com.example.frogreader.ui.profile.rememberMoving
import com.example.frogreader.ui.profile.rowShape
import com.example.frogreader.ui.profile.sortedBookmarks
import com.example.frogreader.ui.theme.LiterataFamily

/** What the Bookmarks tab knows about the open book, and what it can do with it. */
internal class ReaderBookmarks(
    /** The bookmark of the page being read, if it has one. */
    val here: Bookmark? = null,
    /** The chapter of a place, by the name the contents give it. */
    val chapterOf: (Bookmark) -> String? = { null },
    /** Its number as in the contents, or its part of the book in Scroll. Null until it is known. */
    val numberOf: (Bookmark) -> String? = { null },
    val onToggleHere: (Bookmark?) -> Unit = {},
    val onOpen: (Bookmark) -> Unit = {},
    val onRemove: (Bookmark) -> Unit = {},
    val newestFirst: Boolean = false,
    val onNewestFirst: (Boolean) -> Unit = {},
)

/** The items of the text that can be seen on a page of this layout, for telling whose page a bookmark is. */
internal fun ReaderPageIndex.itemsOn(page: Int): IntRange {
    val first = itemAt(page)
    if (page + 1 >= size) return first..Int.MAX_VALUE
    val next = itemAt(page + 1)
    // A paragraph that goes on overleaf is on both pages.
    return first..maxOf(first, if (charAt(page + 1) > 0) next else next - 1)
}

/** The bookmark of what is seen now. One that lost its place in a replaced file is on no page. */
internal fun bookmarkOn(bookmarks: List<Bookmark>, seen: IntRange): Bookmark? =
    bookmarks.filter { !it.orphaned && it.flatIndex in seen }.minByOrNull { it.flatIndex }

/** How many items below the first one count as seen while the pages are not counted, and in Scroll. */
internal const val ItemsNearby = 4

/** The page being read on top, always at hand, and the saved places under it. */
@Composable
internal fun BookmarksTab(saved: List<Bookmark>, colors: ReaderColors, bookmarks: ReaderBookmarks) {
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(8.dp))
        BookmarkHere(bookmarks.here != null, colors) { bookmarks.onToggleHere(bookmarks.here) }
        val shown = remember(saved, bookmarks.newestFirst) { sortedBookmarks(saved, bookmarks.newestFirst) }
        val moving = rememberMoving(shown.map { it.id })
        LazyColumn(
            Modifier.fillMaxSize().padding(top = 3.dp), contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (shown.isEmpty()) item("empty", contentType = "empty") {
                EmptyQuotesAndBookmarks(
                    itemMotion(moving), "", R.drawable.ic_fr_bookmark, R.string.quotes_bookmarks_empty_book_bookmarks, R.string.reader_bookmarks_empty,
                ) {}
            }
            // The tools scroll away with the list: the half-open panel has little room.
            if (shown.isNotEmpty()) item("tools", contentType = "tools") {
                Row(
                    itemMotion(moving).padding(start = 10.dp, end = 2.dp, top = 5.dp, bottom = 4.dp).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        pluralText(R.plurals.quotes_bookmarks_bookmarks_count, shown.size, shown.size), Modifier.weight(1f),
                        style = PanelHint.copy(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium), color = colors.onChromeVariant,
                    )
                    if (shown.size > 1) PassageOrder(
                        bookmarks.newestFirst, bookmarks.onNewestFirst, Modifier.padding(start = 8.dp),
                        labelled = LocalDensity.current.fontScale < 1.3f, color = colors.control,
                    )
                }
            }
            itemsIndexed(shown, key = { _, bookmark -> "bookmark:${bookmark.id}" }, contentType = { _, _ -> "bookmark" }) { index, bookmark ->
                val chapter = if (bookmark.orphaned) stringResource(R.string.reader_bookmark_orphaned)
                else bookmarks.chapterOf(bookmark)?.takeIf { it.isNotBlank() } ?: stringResource(R.string.reader_chapter_n, bookmark.chapterIndex + 1)
                BookmarkCard(
                    place = chapter, number = if (bookmark.orphaned) null else bookmarks.numberOf(bookmark), preview = bookmark.preview,
                    current = bookmark.id == bookmarks.here?.id, shape = rowShape(index == 0, index == shown.lastIndex, PanelCorner), colors = colors,
                    // A passage that is not in this file cannot be opened. Better to say so than to go to whatever is there now.
                    onOpen = if (bookmark.orphaned) null else ({ bookmarks.onOpen(bookmark) }),
                    onRemove = { bookmarks.onRemove(bookmark) }, modifier = itemMotion(moving),
                )
            }
        }
    }
}

/** The ribbon of the page being read: goes in with a drop, comes out with a tug upwards. */
@Composable
internal fun ReaderBookmarkMark(bookmarked: Boolean, tint: Color, size: Dp) {
    val on = animateFloatAsState(if (bookmarked) 1f else 0f, FrogMotion.quick(.004f), label = "bookmarkMark")
    val drop = remember { Animatable(0f, .005f) }
    var known by remember { mutableStateOf(bookmarked) }
    LaunchedEffect(bookmarked) {
        if (known == bookmarked) return@LaunchedEffect
        known = bookmarked
        drop.animateTo(if (bookmarked) 1f else -.6f, FrogMotion.makeWay)
        drop.animateTo(0f, FrogMotion.pop())
    }
    ReaderGlyphIcon(ReaderBookmarkGlyph, tint, size, on = { on.value }, push = { drop.value })
}

/** Puts a ribbon into the page being read, or takes it out. The ribbon on the tile does the same. */
@Composable
internal fun BookmarkHere(bookmarked: Boolean, colors: ReaderColors, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val rest = contentsRowBackground(colors, current = bookmarked, group = false)
    val fill by animateColorAsState(if (pressed) lerp(rest, colors.accent, .14f) else rest, FrogMotion.fade(), label = "bookmarkHere")
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(PanelCorner)).drawBehind { drawRect(fill) }
            .toggleable(bookmarked, source, null, role = Role.Switch) { onToggle() }
            .heightIn(min = 54.dp).padding(start = 11.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(32.dp).background(if (bookmarked) colors.accent else colors.chip, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            ReaderBookmarkMark(bookmarked, if (bookmarked) colors.onAccent else colors.onChip, 18.dp)
        }
        Swapping(bookmarked, Modifier.weight(1f)) {
            Text(stringResource(if (it) R.string.reader_bookmark_remove_here else R.string.reader_bookmark_here), style = PanelText, color = colors.onChrome)
        }
    }
}

/** A saved place: where it is, the words it begins with, and the number of its page where the contents have theirs. */
@Composable
internal fun BookmarkCard(
    place: String, number: String?, preview: String, current: Boolean, shape: Shape, colors: ReaderColors,
    onOpen: (() -> Unit)?, onRemove: () -> Unit, modifier: Modifier = Modifier,
) {
    val fill by animateColorAsState(contentsRowBackground(colors, current, group = false), FrogMotion.fade(), label = "bookmarkCard")
    val excerpt = remember(preview) { bookmarkExcerpt(preview) }
    val quiet = PanelHint.copy(lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
    Column(
        modifier.fillMaxWidth().clip(shape).drawBehind { drawRect(fill) }.semantics { selected = current }
            .then(if (onOpen == null) Modifier else Modifier.clickable(onClickLabel = stringResource(R.string.quotes_bookmarks_open_in_book), onClick = onOpen))
            .heightIn(min = 60.dp).padding(start = 16.dp, end = 16.dp, top = 11.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        // A full-size target that takes only the room of its icon, so that it ends where the number does.
        val bin: @Composable () -> Unit = {
            Box(Modifier.size(18.dp), Alignment.Center) {
                IconButton(onRemove, Modifier.requiredSize(48.dp)) {
                    Icon(frogIcon(R.drawable.ic_fr_trash_2), stringResource(R.string.quotes_bookmarks_remove_bookmark), Modifier.size(18.dp), colors.onChromeVariant)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(place, Modifier.weight(1f), style = quiet, color = if (onOpen == null) colors.onChromeVariant else colors.accent,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (number != null) Text(number, style = quiet.copy(fontWeight = FontWeight.Medium), color = colors.onChromeVariant)
            if (excerpt.isEmpty()) bin()
        }
        if (excerpt.isNotEmpty()) Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            // The words of the book, so in the letters of a book.
            Text(
                excerpt, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = PanelText.copy(fontFamily = LiterataFamily, fontSize = 15.5.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
                color = if (onOpen == null) colors.onChromeVariant else colors.onChrome,
            )
            bin()
        }
    }
}
