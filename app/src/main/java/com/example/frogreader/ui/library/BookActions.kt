package com.example.frogreader.ui.library

import com.example.frogreader.ui.components.NameSheet
import com.example.frogreader.ui.nav.bookOrigin
import com.example.frogreader.ui.nav.rememberBookOrigin
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.Unfolding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.ui.components.FrogSheet
import com.example.frogreader.ui.components.SheetHeading
import com.example.frogreader.ui.components.SheetPrimary
import com.example.frogreader.ui.components.SheetQuickButton
import com.example.frogreader.ui.components.SheetRow
import com.example.frogreader.ui.components.SheetTone
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.sheetControl
import androidx.annotation.DrawableRes
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.Shape
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import java.io.File
import kotlinx.coroutines.launch

@Composable
internal fun BookHeading(book: Book, cover: File?) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.width(80.dp).aspectRatio(2f/3f).bookOrigin(rememberBookOrigin(book.id, atHand = true), 11.dp).clip(RoundedCornerShape(11.dp))) {
            BookCover(book, cover, titleSize = 11.sp, padding = 5.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(book.title, fontSize = if (book.title.length > 25) 21.sp else 26.sp,
                lineHeight = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.6).sp)
            book.author?.takeIf { it.isNotBlank() }?.let {
                Text(it, fontSize = 16.sp, color = colors.onSurfaceVariant)
            }
            if (book.isMarkdownBundle) Text(vaultFacts(book), fontSize = 16.sp, color = colors.onSurfaceVariant)
            formatSeriesBadge(book.series, book.seriesNumber)?.let {
                Text(it, color = colors.primary, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun ReadAction(book: Book, note: String?, onAgain: () -> Unit, onClick: () -> Unit) {
    val percent = book.libraryReadPercent
    if (book.isMarkdownBundle) return SheetPrimary(
        stringResource(if (book.lastOpenedAtMillis == null) R.string.library_start_reading else R.string.fr_resume), note, onClick)
    // A finished book is opened to look something up as often as to be read once more: these are two different wishes.
    if (book.hasFinishedReading) return Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        ReadHalf(R.drawable.ic_fr_book_open, stringResource(R.string.library_open_book), RoundedCornerShape(22.dp, 6.dp, 6.dp, 6.dp), onClick)
        ReadHalf(R.drawable.ic_fr_rotate_ccw, stringResource(R.string.library_read_again), RoundedCornerShape(6.dp, 22.dp, 6.dp, 6.dp), onAgain)
    }
    val title = when {
        percent > 0 -> R.string.fr_resume
        else -> R.string.library_start_reading
    }
    SheetPrimary(stringResource(title), chapterLine(book).takeIf { percent in 1..99 }, onClick,
        value = "$percent%".takeIf { percent > 0 })
}

@Composable
private fun RowScope.ReadHalf(@DrawableRes icon: Int, label: String, shape: Shape, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val touch = remember { MutableInteractionSource() }
    Surface(onClick, Modifier.weight(1f).fillMaxHeight().pressScale(touch), interactionSource = touch, shape = shape,
        color = colors.highlightSurface, contentColor = colors.onHighlightSurface) {
        Row(Modifier.heightIn(min = 62.dp).padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            Icon(frogIcon(icon), null, Modifier.size(19.dp))
            Text(label, Modifier.weight(1f, fill = false), fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = (-.25).sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun BookActions(book: Book, read: (() -> Unit)?, onInfo: (() -> Unit)? = null,
    onQueue: (() -> Unit)? = null, onShelf: (() -> Unit)? = null,
    /** The note a vault is open at. */
    note: String? = null) {
    val app = LocalContext.current.applicationContext as? FrogReaderApp
    val repo = app?.bookRepository
    val scope = rememberCoroutineScope()
    val queue = repo?.readingQueue?.collectAsStateWithLifecycle()?.value.orEmpty()
    val shelves = repo?.shelves?.collectAsStateWithLifecycle()?.value.orEmpty()
    val shelf = shelves.firstOrNull { book.id in it.bookIds }
    val queued = queue.any { it.attachment?.id == book.id }
    var choosing by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf(false) }
    var create by remember { mutableStateOf(false) }
    val haptics = LocalFrogHaptics.current
    fun write(done: () -> Unit = haptics::confirm, block: suspend () -> Unit) {
        failure = false
        scope.launch {
            try { block(); done() } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (_: Exception) { failure = true }
        }
    }
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        // From the library a vault opens as a folder, from its own page at the note being read.
        if (read != null && book.isMarkdownBundle && onInfo != null) SheetPrimary(stringResource(R.string.markdown_bundle_open), null, read)
        else if (read != null) ReadAction(book, note,
            // Said once, it is not asked again: the book opens on page 1, and there it can be taken back.
            onAgain = { if (repo != null) write(done = { haptics.confirm(); read() }) { repo.beginReadingAgain(book.id) } }, onClick = read)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            val count = if (onInfo == null) 2 else 3
            for (i in 0 until count) {
                val start = if (i == 0) 22.dp else 6.dp
                val end = if (i == count - 1) 22.dp else 6.dp
                val action: () -> Unit = when (i) {
                    0 -> onQueue ?: { if (repo != null) write(done = if (queued) haptics::tick else haptics::confirm) {
                        if (queued) repo.removeLibraryBookFromReadingQueue(book.id) else repo.addLibraryBookToReadingQueue(book.id)
                    } }
                    1 -> onShelf ?: { choosing = true }
                    else -> checkNotNull(onInfo)
                }
                val label = stringResource(when (i) {
                    0 -> if (queued) R.string.fr_queued else R.string.fr_queue
                    1 -> if (shelf == null) R.string.library_menu_add_to_shelf else R.string.fr_shelf_move
                    else -> R.string.fr_book
                })
                val icon = when (i) {
                    0 -> if (queued) R.drawable.ic_fr_check else R.drawable.ic_fr_list_start
                    1 -> if (shelf != null) R.drawable.ic_fr_folder_input else R.drawable.ic_fr_folder_plus
                    else -> R.drawable.ic_fr_info
                }
                val cell = Modifier.weight(1f).fillMaxHeight()
                if (onInfo != null) SheetQuickButton(icon, label, action, cell, first = i == 0, last = i == count - 1,
                    topRounded = read == null, active = i == 0 && queued)
                else Surface(onClick = action, modifier = cell, color = colors.cardSurface,
                    shape = RoundedCornerShape(if (read == null) start else 6.dp, if (read == null) end else 6.dp, end, start)) {
                    Row(Modifier.heightIn(min = 48.dp).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically) {
                        Swap(icon) { Icon(frogIcon(it), null, Modifier.size(18.dp), tint = colors.primary) }
                        Swap(label, Modifier.weight(1f, fill = false)) {
                            Text(it, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        Unfolding(failure) { Text(stringResource(R.string.shelf_update_failed), color = colors.error) }
    }
    if (choosing && repo != null) {
        val books by repo.books.collectAsStateWithLifecycle()
        val entries = remember(books, shelves) { buildEntries(books,shelves).filterIsInstance<LibraryEntry.ShelfEntry>() }
        AddToShelfSheet(entries, shelf?.id, { choosing = false; create = true },
            { id -> choosing = false; write { repo.addToShelf(id, listOf(book.id)) } }, { choosing = false })
    }
    if (create && repo != null) NameSheet(stringResource(R.string.fr_new_shelf), stringResource(R.string.shelf_name_hint), stringResource(R.string.fr_add),
        onConfirm = { name -> write { repo.createShelf(listOf(book.id), name) } }, onDismiss = { create = false })
}

@Composable
internal fun BookActionSheet(book: Book, cover: File?, onDismiss: () -> Unit, onRead: (() -> Unit)?,
    onInfo: () -> Unit, onShelf: () -> Unit, onReading: () -> Unit, onPassages: () -> Unit,
    onEdit: () -> Unit, onRename: () -> Unit, onRefresh: () -> Unit, onSelect: (() -> Unit)?, onRemove: (() -> Unit)?, onDelete: () -> Unit) {
    FrogSheet(onDismiss) { close ->
        Spacer(Modifier.height(12.dp))
        SheetHeading(book.title, if (book.isMarkdownBundle) vaultFacts(book) else book.author, formatSeriesBadge(book.series, book.seriesNumber),
            onClose = { close(onDismiss) }) {
            Box(Modifier.width(54.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(9.dp))
                .background(MaterialTheme.colorScheme.sheetControl), Alignment.Center) {
                BookCover(book, cover, titleSize = 11.sp, padding = 5.dp)
            }
        }
        Spacer(Modifier.height(12.dp))
        BookActions(book, onRead?.takeIf { book.fileName != null }, onInfo = { close(onInfo) }, onShelf = { close(onShelf) })
        Spacer(Modifier.height(12.dp))
        val savedCount = book.quotes.size + book.bookmarks.size
        val options = buildList {
            if (savedCount > 0) add(Triple(R.string.fr_saved, R.drawable.ic_fr_quote, onPassages))
            add(Triple(R.string.fr_my_reading, R.drawable.ic_fr_chart_column, onReading))
            if (book.fileName != null && book.format.supportsLibraryMetadataEditing)
                add(Triple(R.string.fr_edit, R.drawable.ic_fr_pencil, onEdit))
            if (book.canRefreshMarkdownBundleFromFolder)
                add(Triple(R.string.markdown_bundle_refresh, R.drawable.ic_fr_rotate_ccw, onRefresh))
            if (book.isMarkdownBundle && book.fileName != null) add(Triple(R.string.shelf_menu_rename, R.drawable.ic_fr_pencil, onRename))
            if (onSelect != null) add(Triple(R.string.library_menu_select, R.drawable.ic_fr_square_check, onSelect))
            if (onRemove != null) add(Triple(R.string.shelf_menu_remove_from_shelf, R.drawable.ic_fr_folder_minus, onRemove))
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            options.forEachIndexed { index, (label, icon, action) ->
                val quiet = label == R.string.shelf_menu_remove_from_shelf
                SheetRow(icon, stringResource(label), { close(action) }, first = index == 0, last = index == options.lastIndex,
                    value = savedCount.toString().takeIf { label == R.string.fr_saved },
                    tone = if (quiet) SheetTone.MUTED else SheetTone.NORMAL,
                    trailing = R.drawable.ic_fr_chevron_right.takeUnless { quiet || label == R.string.library_menu_select })
            }
        }
        Spacer(Modifier.height(12.dp))
        SheetRow(R.drawable.ic_fr_trash_2, stringResource(R.string.fr_remove_book), { close(onDelete) },
            first = true, last = true, tone = SheetTone.DANGER, trailing = null)
    }
}
