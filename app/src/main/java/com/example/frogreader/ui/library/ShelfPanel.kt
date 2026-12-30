package com.example.frogreader.ui.library

import com.example.frogreader.ui.components.FrogMenu
import com.example.frogreader.ui.components.FrogMenuItem
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.rememberLast
import com.example.frogreader.ui.motion.turnedWhen
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.ShelfSortMode
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.rememberResort
import com.example.frogreader.ui.pluralText
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ShelfPanel(
    entry: LibraryEntry.ShelfEntry,
    expanded: Boolean,
    startExpanded: Boolean = false,
    coverOf: (Book) -> java.io.File?,
    selection: LibrarySelection,
    renameOnOpen: Boolean,
    onRename: (String) -> Unit,
    onRenameHandled: () -> Unit,
    searchOnOpen: Boolean = false,
    onSearchHandled: () -> Unit = {},
    onOpenBook: (Book) -> Unit,
    onLongPressBook: (Book) -> Unit,
    onShelfMenu: (Rect) -> Unit,
    onAddBooks: () -> Unit,
    onRemoveSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    onDismiss: () -> Unit,
    onClosed: () -> Unit,
    listMode: Boolean = false,
    compact: Boolean = false,
    columns: Int = 3,
    onSort: (ShelfSortMode) -> Unit = {},
    onMoveSelected: () -> Unit = {},
) {
    val panel = rememberFolderPanelState(entry.shelf.id, expanded, startExpanded, onDismiss, onClosed)
    val haptics = LocalFrogHaptics.current
    val shelfScope = remember(entry.shelf.id) { SelectionScope.Shelf(entry.shelf.id) }
    val selecting = selection.scope == shelfScope

    var name by remember(entry.shelf.id) { mutableStateOf(entry.shelf.name) }
    var renaming by remember(entry.shelf.id) { mutableStateOf(false) }
    var searchQuery by remember(entry.shelf.id) { mutableStateOf<String?>(null) }
    val currentName by rememberUpdatedState(name)
    val savedName by rememberUpdatedState(entry.shelf.name)
    val commitRename by rememberUpdatedState(onRename)

    // A folder that has just been made, or one the menu's Rename opened, starts
    // with the cursor in the name field: it was opened to be named.
    val nameFocus = remember { FocusRequester() }
    LaunchedEffect(renameOnOpen, expanded) {
        if (renameOnOpen && expanded) {
            renaming = true
            searchQuery = null
            onRenameHandled()
        }
    }
    LaunchedEffect(searchOnOpen, expanded) {
        if (searchOnOpen && expanded) {
            searchQuery = ""
            onSearchHandled()
        }
    }
    LaunchedEffect(renaming) {
        if (renaming) runCatching { nameFocus.requestFocus() }
    }

    // The folder may stay open for long: what was typed is saved at once.
    val finishRename = {
        renaming = false
        if (name.trim() != entry.shelf.name) onRename(name)
    }

    // Save on the way out, so a rename survives tapping the scrim.
    DisposableEffect(entry.shelf.id) {
        onDispose { if (currentName.trim() != savedName) commitRename(currentName) }
    }

    // Back peels the panel's own layers before the screen gets a turn.
    BackHandler(enabled = expanded && searchQuery != null) { searchQuery = null }
    BackHandler(enabled = expanded && searchQuery == null && renaming) { finishRename() }

    val shown = remember(entry.books, searchQuery) {
        searchBooks(entry.books, searchQuery.orEmpty())
    }

    BackHandler(enabled = expanded && selecting) { selection.clear() }
    val pop = remember { ShelfPopState() }
    val scroll = rememberLazyGridState()
    val arranged = remember { arrayOf<Any?>(searchQuery, entry.shelf.sortMode) }
    if (arranged[0] != searchQuery || arranged[1] != entry.shelf.sortMode) {
        arranged[0] = searchQuery
        arranged[1] = entry.shelf.sortMode
        // On the next measure, before a frame can show the books anchored to where they were.
        SideEffect { scroll.requestScrollToItem(0) }
    }
    FolderPanel(panel, entry.shelf.color, expanded, resting = !selecting && searchQuery == null, onDismiss, header = {
        AnimatedContent(selecting, Modifier, { swapInPlace() }, label = "folder heading") { picking ->
            if (picking) SelectionHeading(
                count = rememberLast(selection.count.takeIf { selecting }) ?: 0,
                all = selection.count == shown.size,
                onAll = {
                    haptics.tick()
                    if (selection.count == shown.size) selection.beginShelf(shelfScope)
                    else selection.selectAll(shown.map(::bookKey))
                },
                onClose = selection::clear,
            ) else FolderHeader(
                title = FolderTitle(name, shelfSubtitle(entry)),
                onNameChange = { name = it },
                renaming = renaming,
                onStartRename = { renaming = true },
                onRenamed = finishRename,
                nameFocus = nameFocus,
                nameHint = stringResource(R.string.shelf_name_hint),
                unnamed = stringResource(R.string.shelf_unnamed),
                searching = searchQuery != null,
                onMenu = onShelfMenu,
                onDismiss = onDismiss,
            )
        }
    }) {
        val tools = when {
            selecting -> FolderBar.SELECT
            searchQuery != null -> FolderBar.SEARCH
            entry.books.isNotEmpty() -> FolderBar.TOOLS
            else -> FolderBar.NONE
        }
        val resort = rememberResort(shown)
        AnimatedContent(tools, Modifier.fillMaxWidth(), { swapInPlace() }, label = "folder bar") { bar ->
            when (bar) {
                FolderBar.SELECT -> SelectionActions(selection.count > 0, onMoveSelected, onRemoveSelected, onDeleteSelected)
                FolderBar.SEARCH -> FolderSearch(searchQuery, stringResource(R.string.shelf_search_hint)) { searchQuery = it }
                FolderBar.TOOLS -> FolderTools(
                    sort = entry.shelf.sortMode,
                    onSort = {
                        if (it != entry.shelf.sortMode) {
                            haptics.tick()
                            resort { onSort(it) }
                        }
                    },
                    onSearch = {
                        renaming = false
                        searchQuery = ""
                    },
                    onAdd = onAddBooks,
                )
                FolderBar.NONE -> {}
            }
        }
        Spacer(Modifier.height(6.dp))
        val tap by rememberUpdatedState { book: Book ->
            if (selecting) {
                haptics.tick()
                selection.toggle(bookKey(book))
            } else onOpenBook(book)
        }
        val hold by rememberUpdatedState { book: Book ->
            if (selecting) {
                haptics.tick()
                selection.toggle(bookKey(book))
            } else onLongPressBook(book)
        }
        val tileKey = rememberTileKeys(remember(shown) { shown.map { it.id } }, if (listMode) 1 else columns)
        LazyVerticalGrid(GridCells.Fixed(if (listMode) 1 else columns), resort.modifier, state = scroll,
            verticalArrangement = Arrangement.spacedBy(if (listMode) 3.dp else libraryRowGap(columns)),
            horizontalArrangement = Arrangement.spacedBy(libraryColumnGap(columns))) {
            // In the same list as the books, so they fade past each other when the last one leaves.
            if (shown.isEmpty()) item("nothing", { GridItemSpan(maxLineSpan) }, "nothing") {
                Box(Modifier.animateItem(FrogMotion.fadeAlpha, FrogMotion.itemPlacement, FrogMotion.fadeAlpha)) {
                    if (entry.books.isEmpty()) ShelfEmpty(onAddBooks) else ShelfNoMatches()
                }
            }
            itemsIndexed(shown, key = { _, book -> tileKey(book.id) }, contentType = { _, _ -> "book" }) { index, book ->
                val modifier = Modifier.animateItem(FrogMotion.fadeAlpha, FrogMotion.itemPlacement.takeUnless { resort.running }, FrogMotion.fadeAlpha)
                val checked = selection.contains(bookKey(book))
                val current by rememberUpdatedState(book)
                val click = remember(book.id) { { tap(current) } }
                val longClick = remember(book.id) { { hold(current) } }
                val seriesLabel = if (entry.shelf.sortMode == ShelfSortMode.SERIES) book.folderSeriesLabel() else null
                if (listMode) BookListRow(compact, index == 0, index == shown.lastIndex, book, coverOf(book),
                    pop, selecting, checked, click, longClick, modifier, folderControlColor(), seriesLabel = seriesLabel)
                else BookGridTile(book, columns, coverOf(book), pop, selecting, checked, click, longClick, modifier, seriesLabel)
            }
        }
    }
}

/** What stands between the folder's name and its books. */
private enum class FolderBar { TOOLS, SEARCH, SELECT, NONE }

@Composable
private fun SelectionHeading(count: Int, all: Boolean, onAll: () -> Unit, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.fr_selected, count), Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        TextButton(onClick = onAll) {
            Swap(all) { Text(stringResource(if (it) R.string.library_clear_selection else R.string.library_select_all)) }
        }
        IconButton(onClick = onClose) { Icon(frogIcon(R.drawable.ic_fr_x), stringResource(R.string.settings_close), Modifier.size(20.dp)) }
    }
}

@Composable
private fun SelectionActions(enabled: Boolean, onMove: () -> Unit, onRemove: () -> Unit, onDelete: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        listOf(
            Triple(frogIcon(R.drawable.ic_fr_folder_input), R.string.fr_shelf_move, onMove),
            Triple(frogIcon(R.drawable.ic_fr_folder_minus), R.string.shelf_menu_remove_from_shelf, onRemove),
            Triple(frogIcon(R.drawable.ic_fr_trash_2), R.string.fr_remove_book, onDelete),
        ).forEachIndexed { i, (icon, label, action) ->
            val ink = animateColorAsState(when {
                !enabled -> scheme.onSurfaceVariant
                i == 2 -> scheme.error
                else -> scheme.onSurface
            }, FrogMotion.fade(), label = "folder action")
            Surface(onClick = action, enabled = enabled, modifier = Modifier.weight(1f).fillMaxHeight(),
                color = folderControlColor(), shape = RoundedCornerShape(12.dp), contentColor = ink.value) {
                Column(Modifier.heightIn(min = 58.dp).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Icon(icon, null, Modifier.size(18.dp))
                    Text(stringResource(label), style = MaterialTheme.typography.labelMedium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun FolderTools(
    sort: ShelfSortMode,
    onSort: (ShelfSortMode) -> Unit,
    onSearch: () -> Unit,
    onAdd: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var sorting by remember { mutableStateOf(false) }
    val sortLabel = when (sort) {
        ShelfSortMode.TITLE -> R.string.edit_field_title
        ShelfSortMode.DATE_ADDED -> R.string.details_added
        else -> sort.labelResource()
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        val width = maxWidth.value / LocalDensity.current.fontScale
        val small = width < 336
        val iconsOnly = width < 248
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (small) 8.dp else 12.dp)) {
            FolderTool(Modifier.weight(1f), R.drawable.ic_fr_search, R.string.reader_search,
                small, iconsOnly, onSearch)
            Box(Modifier.weight(1f)) {
                FolderTool(Modifier.fillMaxWidth(), sort.iconResource(), sortLabel,
                    small, iconsOnly, { sorting = true }, expanded = sorting, opens = true)
                FrogMenu(sorting, { sorting = false }) {
                    for (mode in ShelfSortMode.entries) FrogMenuItem(mode.iconResource(), stringResource(mode.labelResource()),
                        { sorting = false; onSort(mode) }, selected = mode == sort)
                }
            }
            FolderTool(Modifier.weight(1f), R.drawable.ic_fr_plus,
                if (small && !iconsOnly) R.string.fr_add else R.string.shelf_add_books,
                small, iconsOnly, onAdd, primary = true)
        }
    }
}

@Composable
private fun FolderTool(
    modifier: Modifier,
    icon: Int,
    label: Int,
    small: Boolean,
    iconsOnly: Boolean,
    onClick: () -> Unit,
    primary: Boolean = false,
    expanded: Boolean = false,
    opens: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val text = stringResource(label)
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = when {
            primary -> scheme.primary
            expanded -> scheme.highlightSurface
            else -> folderControlColor()
        },
        contentColor = when {
            primary -> scheme.onPrimary
            expanded -> scheme.onHighlightSurface
            else -> scheme.onSurface
        },
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (small) 3.dp else 5.dp, Alignment.CenterHorizontally),
        ) {
            val ink = androidx.compose.material3.LocalContentColor.current
            Swap(icon to text, Modifier.weight(1f, fill = false)) { (icon, text) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (small) 3.dp else 5.dp)) {
                    Icon(frogIcon(icon), if (iconsOnly) text else null, Modifier.size(if (iconsOnly) 21.dp else 18.dp),
                        tint = if (primary || expanded) ink else scheme.primary)
                    if (!iconsOnly) Text(text, Modifier.weight(1f, fill = false), fontSize = if (small) 13.sp else 14.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (opens) Icon(frogIcon(R.drawable.ic_fr_chevron_down), null,
                Modifier.size(15.dp).turnedWhen(expanded),
                tint = if (expanded) ink else scheme.onSurfaceVariant)
        }
    }
}

/**
 * A book inside a folder still keys off its own `LibraryEntry.id`, so the ticks
 * survive the folder closing and mean the same thing to the delete path as a
 * tick made out on the grid does.
 */
private fun bookKey(book: Book): String = "b:${book.id}"

// ------------------------------------------------------------------- header

@Composable
private fun shelfSubtitle(entry: LibraryEntry.ShelfEntry): String {
    val total = entry.books.size
    val finished = entry.books.count { it.libraryReadPercent == 100 }
    val count = pluralText(R.plurals.shelf_books_count, total, total)
    return if (finished == 0) count else stringResource(R.string.fr_shelf_count, count, finished)
}

/**
 * An empty folder is a folder waiting to be filled, so the whole of it is one
 * big "add books" target rather than a sentence explaining where to go instead.
 */
@Composable
private fun ShelfEmpty(onAddBooks: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 30.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(scheme.primary)
                .clickable(onClick = onAddBooks),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = frogIcon(R.drawable.ic_fr_plus),
                contentDescription = stringResource(R.string.shelf_add_books),
                tint = scheme.onPrimary,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.shelf_empty),
            fontSize = 14.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            color = scheme.onSurface,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.shelf_empty_hint),
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ShelfNoMatches() {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = frogIcon(R.drawable.ic_fr_library_big),
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(34.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.shelf_search_empty),
            fontSize = 13.sp,
            lineHeight = 17.sp,
            color = scheme.onSurfaceVariant,
        )
    }
}
