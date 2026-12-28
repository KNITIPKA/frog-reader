package com.example.frogreader.ui.library

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.frogreader.R
import com.example.frogreader.data.DuplicateMatch
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.importing.ConflictChoice
import com.example.frogreader.data.importing.ImportConflict
import com.example.frogreader.data.normalizeForMatch
import com.example.frogreader.ui.components.FrogSheet
import com.example.frogreader.ui.components.SheetHeading
import com.example.frogreader.ui.components.SheetPrimary
import com.example.frogreader.ui.components.SheetRow
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.components.sheetRowShape
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.profile.AnnotationBookCover
import com.example.frogreader.ui.stats.readingTime
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.sheetControl
import kotlin.math.roundToInt

/**
 * The picked file belongs to a book the app already knows: one in the library, or a removed one.
 *
 * Says in advance what will happen. The very same file brings everything back as it was; another
 * file may have another text, so the panel warns and shows how much of the saved was really found in it.
 * With [mayAdd] the file can also become a separate book.
 */
@Composable
internal fun BookFileSheet(
    conflict: ImportConflict,
    onChoice: (ConflictChoice, applyToRest: Boolean) -> Unit,
    mayAdd: Boolean = true,
) = key(conflict) {
    val haptics = LocalFrogHaptics.current
    val book = conflict.existing
    val same = conflict.match == DuplicateMatch.SAME_FILE
    // Nothing is replaced in a record without a file: it gets its book back.
    val returning = book.archived || book.fileName == null
    val pointless = same && !returning
    val otherTitle = normalizeForMatch(book.title) != normalizeForMatch(conflict.incoming.title)
    var applyToRest by remember { mutableStateOf(false) }
    FrogSheet({ onChoice(ConflictChoice.CANCEL, false) }) { close ->
        fun answer(choice: ConflictChoice) = close { onChoice(choice, applyToRest) }
        SheetHeading(book.title, book.author,
            if (returning) null else fileLine(book.format.name, conflict.existingSizeBytes),
            { close { onChoice(ConflictChoice.CANCEL, false) } }, Modifier.padding(top = 12.dp, bottom = 14.dp)) {
            AnnotationBookCover(book, { conflict.existingCover }, width = 56.dp, height = 84.dp)
        }
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Verdict(
                icon = if (same) R.drawable.ic_fr_circle_check else R.drawable.ic_fr_info,
                title = stringResource(when {
                    pointless -> R.string.file_same_here_title
                    same -> R.string.file_same_title
                    otherTitle -> R.string.file_other_book_title
                    else -> R.string.file_other_title
                }),
                detail = when {
                    pointless -> stringResource(R.string.file_same_here)
                    same -> stringResource(R.string.file_same)
                    otherTitle -> stringResource(R.string.file_other_book, conflict.incoming.title, book.title)
                    else -> stringResource(R.string.file_other)
                },
                warning = !same && otherTitle,
            )
            if (!same) IncomingFile(conflict, otherTitle)
            if (!pointless) Kept(conflict, same)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (pointless) {
                    SheetRow(R.drawable.ic_fr_file_check_2, stringResource(R.string.file_replace), { answer(ConflictChoice.REPLACE) },
                        first = true, last = !mayAdd)
                } else {
                    SheetPrimary(stringResource(when {
                        book.archived && same -> R.string.removed_return
                        returning -> R.string.file_return_other
                        else -> R.string.file_replace
                    }), null, { answer(ConflictChoice.REPLACE) }, joined = mayAdd)
                }
                if (mayAdd) SheetRow(R.drawable.ic_fr_book_plus,
                    stringResource(if (returning) R.string.file_add_new else R.string.file_add_copy),
                    { answer(ConflictChoice.CLONE) }, last = true, detail = stringResource(R.string.file_add_hint))
            }
            if (conflict.remaining > 0) SheetRow(
                if (applyToRest) R.drawable.ic_fr_square_check else R.drawable.ic_fr_list,
                stringResource(R.string.dup_apply_to_rest, conflict.remaining),
                { haptics.tick(); applyToRest = !applyToRest }, first = true, last = true, active = applyToRest, trailing = null)
        }
    }
}

@Composable
private fun Verdict(@DrawableRes icon: Int, title: String, detail: String, warning: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(18.dp), contentColor = colors.onSurface, modifier = Modifier.fillMaxWidth(),
        color = if (warning) lerp(colors.floatingSurface, colors.error, .10f) else colors.sheetControl) {
        Row(Modifier.padding(start = 11.dp, end = 14.dp, top = 12.dp, bottom = 13.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp))
                .background(if (warning) colors.error.copy(alpha = .16f) else colors.highlightSurface), Alignment.Center) {
                Icon(frogIcon(icon), null, Modifier.size(18.dp), tint = if (warning) colors.error else colors.onHighlightSurface)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, fontSize = 15.5.sp, lineHeight = 20.sp, letterSpacing = (-.2).sp, fontWeight = FontWeight.Bold)
                Text(detail, fontSize = 13.5.sp, lineHeight = 19.sp, letterSpacing = 0.sp, color = colors.onSurfaceVariant)
            }
        }
    }
}

/** The picked file next to the book above it: its cover, and its title when that is not the same. */
@Composable
private fun IncomingFile(conflict: ImportConflict, showTitle: Boolean) {
    val colors = MaterialTheme.colorScheme
    val file = conflict.incoming
    Surface(shape = RoundedCornerShape(18.dp), color = colors.sheetControl, contentColor = colors.onSurface, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 11.dp, end = 14.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(34.dp, 50.dp).clip(RoundedCornerShape(6.dp)).background(colors.highlightSurface), Alignment.Center) {
                Icon(frogIcon(R.drawable.ic_fr_file_text), null, Modifier.size(17.dp), tint = colors.onHighlightSurface)
                if (file.coverBytes != null) AsyncImage(file.coverBytes, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (showTitle) file.title else stringResource(R.string.file_picked), fontSize = 15.sp, lineHeight = 19.sp,
                    letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(fileLine(file.format.name, file.sizeBytes), fontSize = 12.5.sp, lineHeight = 16.sp, letterSpacing = 0.sp,
                    color = colors.onSurfaceVariant)
            }
        }
    }
}

private class KeptItem(@DrawableRes val icon: Int, val label: String, val value: String)

/** What the book will have with this file. Numbers are counted in the file itself, not promised. */
@Composable
private fun Kept(conflict: ImportConflict, same: Boolean) {
    val book = conflict.existing
    val found = conflict.found
    @Composable
    fun count(all: Int, here: Int?): String = when {
        same -> all.toString()
        here == null -> stringResource(R.string.file_unchecked)
        else -> stringResource(R.string.file_found, here, all)
    }
    val items = buildList {
        val percent = book.readPercent
        add(KeptItem(R.drawable.ic_fr_book_open, stringResource(R.string.file_place), when {
            percent == 0 -> stringResource(R.string.removed_not_started)
            same -> stringResource(R.string.file_place_exact, percent)
            else -> stringResource(R.string.file_place_about, percent)
        }))
        if (book.quotes.isNotEmpty()) add(KeptItem(R.drawable.ic_fr_quote, stringResource(R.string.file_quotes), count(book.quotes.size, found?.quotes)))
        if (book.bookmarks.isNotEmpty()) add(KeptItem(R.drawable.ic_fr_bookmark, stringResource(R.string.file_bookmarks), count(book.bookmarks.size, found?.bookmarks)))
        if (book.readingSeconds >= 60) add(KeptItem(R.drawable.ic_fr_clock, stringResource(R.string.file_time), readingTime(book.readingSeconds)))
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        items.forEachIndexed { index, item -> KeptRow(item, first = index == 0, last = index == items.lastIndex) }
        val saved = book.quotes.size + book.bookmarks.size
        if (!same && saved > 0 && (found == null || found.quotes + found.bookmarks < saved)) {
            Text(stringResource(R.string.file_lost_note), Modifier.padding(start = 11.dp, end = 11.dp, top = 6.dp, bottom = 2.dp),
                fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun KeptRow(item: KeptItem, first: Boolean, last: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = sheetRowShape(first, last), color = colors.sheetControl, contentColor = colors.onSurface) {
        Row(Modifier.fillMaxWidth().heightIn(min = 42.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(frogIcon(item.icon), null, Modifier.size(17.dp), tint = colors.primary)
            Text(item.label, Modifier.weight(1f), fontSize = 14.5.sp, lineHeight = 19.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium)
            Text(item.value, fontSize = 13.5.sp, lineHeight = 18.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurfaceVariant)
        }
    }
}

private fun fileLine(format: String, bytes: Long): String = if (bytes > 0L) "$format · ${formatFileSize(bytes)}" else format

/** 0..100, and never NaN: an unread book divides by nothing. */
internal val Book.readPercent: Int
    get() = progress.fraction.let { if (it.isFinite()) (it * 100).roundToInt().coerceIn(0, 100) else 0 }
