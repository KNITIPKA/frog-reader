package com.example.frogreader.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.FolderColor
import com.example.frogreader.data.model.ShelfSortMode
import com.example.frogreader.ui.components.FrogMenu
import com.example.frogreader.ui.components.FrogMenuItem
import com.example.frogreader.ui.components.FrogSheet
import com.example.frogreader.ui.components.SheetQuestion
import com.example.frogreader.ui.components.SheetRow
import com.example.frogreader.ui.components.SheetTone
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.theme.folderAccent

/**
 * Books on their way into a shelf.
 *
 * [fromShelfId] is the shelf they are leaving, if any — the picker hides it,
 * because "move these to the shelf they are already in" is not a choice.
 */
data class AddToShelfRequest(val bookIds: List<String>, val fromShelfId: String? = null)

/** What a long press was on, and therefore which actions apply. */
sealed interface MenuTarget {
    /** The `LibraryEntry.id` the menu belongs to, so "Select" can tick it. */
    val entryId: String

    /**
     * A book. [shelfId] is set when it was pressed inside an open folder.
     * [fromHero]: pressed on the card above the dock, which is not a place to select books in.
     */
    data class BookTarget(
        val bookId: String,
        override val entryId: String,
        val shelfId: String?,
        val fromHero: Boolean = false,
    ) : MenuTarget

    data class ShelfTarget(val shelfId: String, override val entryId: String) : MenuTarget
}

/** A menu waiting to be shown. The small one hangs off [anchor], in root coordinates; bottom panels need none. */
data class MenuRequest(val target: MenuTarget, val anchor: Rect = Rect.Zero)

/**
 * The dropdown behind the "more" button of an OPEN folder. Long presses use bottom panels:
 * [BookActionSheet] and [FolderActionSheet].
 *
 * The caller puts this inside a zero-content Box laid over the button's rect, so the
 * menu anchors to it and flips above near the bottom of the screen. It folds up by itself after
 * any choice, and calls [onDismiss] once it has gone.
 */
@Composable
internal fun OpenFolderMenu(
    folderColor: FolderColor,
    onSelect: (() -> Unit)?,
    onFolderColor: (FolderColor) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme

    // Opened on the frame AFTER the anchor appears, so the menu plays its
    // scale-in instead of being born already expanded.
    var expanded by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf(false) }
    val gone by rememberUpdatedState(onDismiss)
    LaunchedEffect(Unit) { expanded = true }
    val close = {
        chosen = true
        expanded = false
    }
    val choose = { action: () -> Unit ->
        if (!chosen) {
            close()
            action()
        }
    }

    FrogMenu(expanded, close) {
        // The menu's window outlives its last frame of movement, and its content goes with it.
        DisposableEffect(Unit) { onDispose { if (chosen) gone() } }
        if (onSelect != null) FrogMenuItem(R.drawable.ic_fr_square_check, stringResource(R.string.shelf_select_books), { choose(onSelect) })
        FrogMenuItem(R.drawable.ic_fr_pencil, stringResource(R.string.shelf_menu_rename), { choose(onRename) })
        FolderColors(folderColor) { choose { onFolderColor(it) } }
        FrogMenuItem(R.drawable.ic_fr_trash_2, stringResource(R.string.shelf_menu_delete), { choose(onDelete) }, danger = true)
    }
}

internal fun FolderColor.labelResource(): Int = when (this) {
    FolderColor.DEFAULT -> R.string.folder_color_default
    FolderColor.SAGE -> R.string.folder_color_sage
    FolderColor.BLUE -> R.string.folder_color_blue
    FolderColor.VIOLET -> R.string.folder_color_violet
    FolderColor.ROSE -> R.string.folder_color_rose
    FolderColor.AMBER -> R.string.folder_color_amber
}

/** All the colors at once, right in the menu: a second page of names would not fit under the button. */
@Composable
private fun FolderColors(current: FolderColor, onPick: (FolderColor) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 7.dp)) {
        Text(stringResource(R.string.folder_color), Modifier.padding(horizontal = 9.dp), fontSize = 12.5.sp, lineHeight = 16.sp,
            letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            for (color in FolderColor.entries) {
                val name = stringResource(color.labelResource())
                val chosen = color == current
                val accent = scheme.folderAccent(color)
                Box(
                    Modifier.weight(1f).widthIn(min = 38.dp).height(46.dp).clip(RoundedCornerShape(14.dp))
                        .selectable(chosen, role = Role.RadioButton) { onPick(color) }
                        .semantics { contentDescription = name },
                    Alignment.Center,
                ) {
                    Box(Modifier.size(28.dp).background(accent, CircleShape), Alignment.Center) {
                        if (chosen) Icon(frogIcon(R.drawable.ic_fr_check), null, Modifier.size(17.dp), tint = scheme.surface)
                    }
                }
            }
        }
    }
}

internal fun ShelfSortMode.labelResource(): Int = when (this) {
    ShelfSortMode.SERIES -> R.string.fr_series
    ShelfSortMode.LAST_READ -> R.string.library_recent
    ShelfSortMode.TITLE -> R.string.shelf_sort_title
    ShelfSortMode.AUTHOR -> R.string.shelf_sort_author
    ShelfSortMode.DATE_ADDED -> R.string.shelf_sort_date_added
}

internal fun ShelfSortMode.iconResource(): Int = when (this) {
    ShelfSortMode.SERIES -> R.drawable.ic_fr_list_ordered
    ShelfSortMode.LAST_READ -> R.drawable.ic_fr_history
    ShelfSortMode.TITLE -> R.drawable.ic_fr_arrow_down_a_z
    ShelfSortMode.AUTHOR -> R.drawable.ic_fr_user
    ShelfSortMode.DATE_ADDED -> R.drawable.ic_fr_calendar_days
}

/**
 * Picks the shelf some books are going into, or makes a new one for them.
 *
 * "New shelf" comes first and not last: with no shelves yet it is the only
 * thing on the list, and burying the one available action under an empty list
 * would be perverse.
 */
@Composable
internal fun AddToShelfSheet(
    shelves: List<LibraryEntry.ShelfEntry>,
    exceptShelfId: String?,
    onNewShelf: () -> Unit,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val title = if (exceptShelfId == null) R.string.shelf_add_title else R.string.fr_shelf_move
    val choices = shelves.filterNot { it.shelf.id == exceptShelfId }
    FrogSheet(onDismiss) { close ->
        SheetQuestion(stringResource(title), null) { close(onDismiss) }
        SheetRow(R.drawable.ic_fr_folder_plus, stringResource(R.string.shelf_add_new), { close(onNewShelf) },
            first = true, last = true, detail = stringResource(R.string.shelf_add_new_hint))
        if (choices.isNotEmpty()) Spacer(Modifier.height(9.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            choices.forEachIndexed { index, entry ->
                // entry.books, not shelf.bookIds: the stored list can still name
                // a book that no longer resolves, and the count should not.
                val count = entry.books.size
                SheetRow(R.drawable.ic_fr_folder, shelfName(entry), { close { onPick(entry.shelf.id) } },
                    first = index == 0, last = index == choices.lastIndex,
                    detail = pluralStringResource(R.plurals.shelf_books_count, count, count), trailing = null)
            }
        }
    }
}

/**
 * The two ways to be rid of a folder. Kept apart on purpose: "remove shelf" and
 * "delete books" differ by everything the user cares about, and a single
 * "Delete?" with a Yes button would make that difference invisible.
 */
@Composable
internal fun DeleteShelfSheet(
    onRemoveShelf: () -> Unit,
    onDeleteBooks: () -> Unit,
    onDismiss: () -> Unit,
) {
    FrogSheet(onDismiss) { close ->
        SheetQuestion(stringResource(R.string.shelf_delete_title), null) { close(onDismiss) }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            SheetRow(R.drawable.ic_fr_folder_minus, stringResource(R.string.shelf_delete_remove_shelf), { close(onRemoveShelf) },
                first = true, detail = stringResource(R.string.shelf_delete_remove_shelf_hint), tone = SheetTone.MUTED, trailing = null)
            SheetRow(R.drawable.ic_fr_trash_2, stringResource(R.string.shelf_delete_books), { close(onDeleteBooks) },
                last = true, detail = stringResource(R.string.shelf_delete_books_hint), tone = SheetTone.DANGER, trailing = null)
        }
    }
}

/**
 * What a confirmed "delete" is about to take away.
 *
 * Folders in a multi-selection are DISSOLVED — their books stay in the library.
 * Taking a folder's books away with it is a separate, spelled-out choice in
 * [DeleteShelfSheet], and it should not be something a bulk tick can trigger.
 */
data class PendingRemoval(val bookIds: List<String>, val shelfIds: List<String> = emptyList()) {
    /** True for the everyday case: one book, named, nothing else caught up in it. */
    val isSingleBook: Boolean get() = bookIds.size == 1 && shelfIds.isEmpty()

    @Composable
    fun describe(): String = listOfNotNull(
        bookIds.size.takeIf { it > 0 }?.let {
            pluralStringResource(R.plurals.library_selection_delete_books, it, it)
        },
        shelfIds.size.takeIf { it > 0 }?.let {
            pluralStringResource(R.plurals.library_selection_delete_shelves, it, it)
        },
    ).joinToString(" ")
}
