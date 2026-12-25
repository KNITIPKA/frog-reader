package com.example.frogreader.ui.library

import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.rememberLast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.FolderColor
import com.example.frogreader.data.model.ShelfSortMode
import com.example.frogreader.ui.components.FrogSheet
import com.example.frogreader.ui.components.SheetClose
import com.example.frogreader.ui.components.SheetConfirm
import com.example.frogreader.ui.components.SheetHeading
import com.example.frogreader.ui.components.SheetPrimary
import com.example.frogreader.ui.components.SheetQuickButton
import com.example.frogreader.ui.components.SheetRow
import com.example.frogreader.ui.components.SheetTone
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.folderAccent
import com.example.frogreader.ui.theme.folderTile
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.sheetControl
import java.io.File

internal data class FolderSheetActions(
    val open: () -> Unit = {},
    val addBooks: () -> Unit = {},
    val rename: () -> Unit = {},
    val search: () -> Unit = {},
    val select: () -> Unit = {},
    val sort: (ShelfSortMode) -> Unit = {},
    val color: (FolderColor) -> Unit = {},
    val queue: (List<String>) -> Unit = {},
    val unqueue: (List<String>) -> Unit = {},
    val removeFolder: () -> Unit = {},
    val deleteWithBooks: () -> Unit = {},
)

private enum class FolderPage { MAIN, SORT, COLOR, DELETE }

/** Long press on a folder in the library. */
@Composable
internal fun FolderActionSheet(
    entry: LibraryEntry.ShelfEntry,
    queuedBookIds: Set<String>,
    coverOf: (Book) -> File?,
    actions: FolderSheetActions,
    onDismiss: () -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(FolderPage.MAIN) }
    // Only what this panel added can be taken back here: older queue entries may carry notes.
    var added by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val books = entry.books
    val name = shelfName(entry)
    val toMain = { page = FolderPage.MAIN }
    val haptics = LocalFrogHaptics.current
    FrogSheet(onDismiss, onBack = toMain.takeIf { page != FolderPage.MAIN }) { close ->
        val dismiss = { close(onDismiss) }
        val step = FrogMotion.rememberStep()
        val move: AnimatedContentTransitionScope<FolderPage>.() -> ContentTransform = {
            step(initialState == FolderPage.MAIN)
        }
        Spacer(Modifier.height(12.dp))
        // The first page and the question about deleting share one heading, and it stays put between them.
        AnimatedContent(page, contentKey = { if (it == FolderPage.DELETE) FolderPage.MAIN else it },
            transitionSpec = move, label = "folder menu heading") { shown ->
            if (shown == FolderPage.MAIN || shown == FolderPage.DELETE) SheetHeading(
                title = name,
                subtitle = if (books.isEmpty()) stringResource(R.string.folder_menu_empty)
                    else pluralStringResource(R.plurals.shelf_books_count, books.size, books.size),
                status = folderStatus(books),
                onClose = dismiss,
            ) { FolderThumb(entry, coverOf) }
            else SubHeading(
                stringResource(if (shown == FolderPage.SORT) R.string.shelf_sort_books else R.string.folder_color),
                name, toMain, dismiss)
        }
        Spacer(Modifier.height(12.dp))
        AnimatedContent(page, transitionSpec = move, label = "folder menu page") { shown ->
            Column(Modifier.fillMaxWidth()) {
                when (shown) {
                    FolderPage.MAIN -> MainPage(
                        entry, queuedBookIds, added, actions, { action -> close { onDismiss(); action() } },
                        onQueue = { ids -> added = ids; actions.queue(ids) },
                        onUnqueue = { actions.unqueue(added); added = emptyList() },
                    ) { page = it }
                    FolderPage.SORT -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        val modes = ShelfSortMode.entries
                        modes.forEachIndexed { index, mode ->
                            val current = mode == entry.shelf.sortMode
                            SheetRow(mode.iconResource(), stringResource(mode.labelResource()),
                                onClick = { if (!current) haptics.tick(); actions.sort(mode); toMain() }, first = index == 0, last = index == modes.lastIndex,
                                active = current, trailing = R.drawable.ic_fr_check.takeIf { current })
                        }
                    }
                    FolderPage.COLOR -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        val palette = FolderColor.entries
                        palette.forEachIndexed { index, color ->
                            val current = color == entry.shelf.color
                            SheetRow(R.drawable.ic_fr_folder, stringResource(color.labelResource()),
                                onClick = { if (!current) haptics.tick(); actions.color(color); toMain() }, first = index == 0, last = index == palette.lastIndex,
                                active = current, chipColor = MaterialTheme.colorScheme.folderAccent(color),
                                trailing = R.drawable.ic_fr_check.takeIf { current })
                        }
                    }
                    FolderPage.DELETE -> DeletePage(name, books.size, toMain) { close { onDismiss(); actions.deleteWithBooks() } }
                }
            }
        }
    }
}

@Composable
private fun MainPage(
    entry: LibraryEntry.ShelfEntry,
    queuedBookIds: Set<String>,
    added: List<String>,
    actions: FolderSheetActions,
    leave: (() -> Unit) -> Unit,
    onQueue: (List<String>) -> Unit,
    onUnqueue: () -> Unit,
    goTo: (FolderPage) -> Unit,
) {
    val books = entry.books
    val reading = books.firstOrNull { !it.hasFinishedReading && it.libraryReadPercent in 1..99 }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (books.isEmpty()) SheetPrimary(stringResource(R.string.shelf_add_books),
            stringResource(R.string.folder_menu_pick), { leave(actions.addBooks) })
        else SheetPrimary(
            title = stringResource(R.string.folder_menu_open),
            detail = when {
                reading != null -> stringResource(R.string.folder_menu_reading, reading.title, reading.libraryReadPercent)
                books.all { it.isRead } -> stringResource(R.string.folder_menu_all_finished)
                else -> pluralStringResource(R.plurals.folder_menu_browse, books.size, books.size)
            },
            onClick = { leave(actions.open) },
        )
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            val cell = Modifier.weight(1f).fillMaxHeight()
            if (books.isEmpty()) SheetQuickButton(R.drawable.ic_fr_folder_open, stringResource(R.string.folder_menu_open),
                { leave(actions.open) }, cell, first = true)
            else SheetQuickButton(R.drawable.ic_fr_book_plus, stringResource(R.string.shelf_add_books),
                { leave(actions.addBooks) }, cell, first = true)
            SheetQuickButton(R.drawable.ic_fr_pencil, stringResource(R.string.shelf_menu_rename),
                { leave(actions.rename) }, cell, last = books.isEmpty())
            if (books.isNotEmpty()) SheetQuickButton(R.drawable.ic_fr_search, stringResource(R.string.folder_menu_search),
                { leave(actions.search) }, cell, last = true)
        }
    }
    Spacer(Modifier.height(12.dp))
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        val unread = books.filter { !it.isRead && it.fileName != null }
        val missing = unread.filter { it.id !in queuedBookIds }
        if (books.isNotEmpty()) {
            SheetRow(R.drawable.ic_fr_arrow_up_down, stringResource(R.string.shelf_sort_books), { goTo(FolderPage.SORT) },
                first = true, value = stringResource(entry.shelf.sortMode.shortLabelResource()))
            SheetRow(R.drawable.ic_fr_square_check, stringResource(R.string.shelf_select_books), { leave(actions.select) })
        }
        SheetRow(R.drawable.ic_fr_folder, stringResource(R.string.folder_color), { goTo(FolderPage.COLOR) },
            first = books.isEmpty(), last = unread.isEmpty(), value = stringResource(entry.shelf.color.labelResource()),
            chipColor = MaterialTheme.colorScheme.folderAccent(entry.shelf.color))
        if (unread.isNotEmpty()) {
            val waiting = rememberLast(missing.size.takeIf { it > 0 }) ?: 0
            Swap(missing.isEmpty()) { done ->
                val count = if (done) unread.size else waiting
                SheetRow(if (done) R.drawable.ic_fr_check else R.drawable.ic_fr_list_start,
                    stringResource(if (done) R.string.folder_menu_queued else R.string.folder_menu_queue),
                    onClick = { if (done) onUnqueue() else onQueue(missing.map(Book::id)) },
                    last = true, active = done, enabled = !done || added.isNotEmpty(), trailing = null,
                    value = pluralStringResource(R.plurals.shelf_books_count, count, count))
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (books.isEmpty()) SheetRow(R.drawable.ic_fr_trash_2, stringResource(R.string.folder_menu_delete_empty),
            { leave(actions.removeFolder) }, first = true, last = true, tone = SheetTone.DANGER, trailing = null)
        else {
            SheetRow(R.drawable.ic_fr_folder_minus, stringResource(R.string.folder_menu_remove), { leave(actions.removeFolder) },
                first = true, detail = stringResource(R.string.folder_menu_remove_hint), tone = SheetTone.MUTED, trailing = null)
            SheetRow(R.drawable.ic_fr_trash_2, stringResource(R.string.folder_menu_delete), { goTo(FolderPage.DELETE) },
                last = true, detail = pluralStringResource(R.plurals.folder_menu_delete_hint, books.size, books.size),
                tone = SheetTone.DANGER, trailing = null)
        }
    }
}

@Composable
private fun DeletePage(name: String, count: Int, onCancel: () -> Unit, onDelete: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.sheetControl).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(pluralStringResource(R.plurals.folder_menu_delete_title, count, name, count),
            fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = (-.1).sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.folder_menu_delete_note), fontSize = 13.5.sp, lineHeight = 19.sp, letterSpacing = 0.sp,
            color = colors.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        SheetConfirm(stringResource(R.string.library_delete_cancel), stringResource(R.string.folder_menu_delete_all),
            onCancel, onDelete, cancelColor = colors.floatingSurface)
    }
}

@Composable
private fun SubHeading(title: String, folder: String, onBack: () -> Unit, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        IconButton(onBack, Modifier.size(44.dp), colors = IconButtonDefaults.iconButtonColors(containerColor = colors.sheetControl)) {
            Icon(frogIcon(R.drawable.ic_fr_arrow_left), stringResource(R.string.reader_back), Modifier.size(19.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 18.5.sp, lineHeight = 22.sp, letterSpacing = (-.35).sp, fontWeight = FontWeight.Bold)
            Text(folder, fontSize = 13.5.sp, lineHeight = 18.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium,
                color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        SheetClose(onClose)
    }
}

@Composable
private fun FolderThumb(entry: LibraryEntry.ShelfEntry, coverOf: (Book) -> File?) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(54.dp, 80.dp).clip(RoundedCornerShape(9.dp)).background(colors.folderTile(entry.shelf.color)).padding(3.dp),
        Alignment.Center) {
        if (entry.books.isEmpty()) Icon(frogIcon(R.drawable.ic_fr_library_big), null, Modifier.size(22.dp), tint = colors.onHighlightSurface)
        else Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            repeat(2) { row ->
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    repeat(2) { column ->
                        val book = entry.books.getOrNull(row * 2 + column)
                        Box(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(3.dp))
                            .background(colors.floatingSurface.copy(alpha = .42f))) {
                            if (book != null) BookCover(book, remember(book) { coverOf(book) }, titleSize = 0.sp, padding = 0.dp, mini = true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun folderStatus(books: List<Book>): String? {
    if (books.isEmpty()) return null
    val finished = books.count { it.isRead }
    if (finished == books.size) return stringResource(R.string.folder_menu_all_finished)
    val reading = books.count { !it.isRead && it.libraryReadPercent > 0 }
    return listOfNotNull(
        finished.takeIf { it > 0 }?.let { stringResource(R.string.folder_menu_finished, it) },
        reading.takeIf { it > 0 }?.let { stringResource(R.string.folder_menu_in_progress, it) },
    ).joinToString(" · ").ifEmpty { stringResource(R.string.folder_menu_not_started) }
}

private val Book.isRead: Boolean get() = hasFinishedReading || libraryReadPercent == 100

private fun ShelfSortMode.shortLabelResource(): Int =
    if (this == ShelfSortMode.TITLE) R.string.edit_field_title else labelResource()
