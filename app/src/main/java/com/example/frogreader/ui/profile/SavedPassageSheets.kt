package com.example.frogreader.ui.profile

import androidx.compose.ui.graphics.lerp
import com.example.frogreader.ui.reader.SwatchGroupWidth
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import com.example.frogreader.ui.components.FrogField
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.Bookmark
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.components.FrogSheet
import com.example.frogreader.ui.components.SheetClose
import com.example.frogreader.ui.components.SheetConfirm
import com.example.frogreader.ui.components.SheetRow
import com.example.frogreader.ui.components.SheetTone
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.components.sheetRowShape
import com.example.frogreader.ui.dock.DockButton
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.reader.QuoteSwatches
import com.example.frogreader.ui.reader.bookmarkDocumentLocation
import com.example.frogreader.ui.reader.quoteDocumentLocation
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.quoteInk
import com.example.frogreader.ui.theme.sheetControl
import kotlinx.coroutines.launch

/** Everything that can be done with one saved quote or bookmark. Exactly one of the two is set. */
@Composable
internal fun SavedPassageSheet(
    book: Book, quote: Quote?, bookmark: Bookmark?, busy: Boolean,
    onOpen: (() -> Unit)?, onEditThoughts: () -> Unit, onRecolor: (QuoteColor) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit,
    /** Where the reader knows the chapter by name, or copies the words without the title of the book. */
    placeName: String? = null, onCopy: (() -> Unit)? = null,
) {
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalFrogHaptics.current
    var removing by rememberSaveable { mutableStateOf(false) }
    var shareFailed by remember { mutableStateOf(false) }
    val location = if (quote != null) quoteDocumentLocation(book, quote) else bookmark?.let { bookmarkDocumentLocation(book, it) }
    val place = placeName ?: savedPassageLocationLabel(book, location, quote?.chapterIndex ?: bookmark?.chapterIndex ?: -1)
    val date = savedDate(quote?.createdAtMillis ?: bookmark?.createdAtMillis ?: 0L)
    val text = quote?.text ?: bookmark?.let { bookmarkExcerpt(it.preview) }.orEmpty()
    val shared = remember(text, book.title, book.author) { formatQuoteForCopy(text, book.title, book.author) }
    FrogSheet(onDismiss, onBack = if (removing) ({ removing = false }) else null) { close ->
        val step = FrogMotion.rememberStep()
        AnimatedContent(removing, label = "saved passage page",
            transitionSpec = { step(targetState) }) { asking ->
            Column(Modifier.fillMaxWidth()) {
                PassageSheetHeading(
                    if (!asking) place else stringResource(if (quote != null) R.string.quotes_bookmarks_remove_quote_title
                        else R.string.quotes_bookmarks_remove_bookmark_title),
                    if (!asking) date else listOf(place, text.replace('\n', ' ')).filter { it.isNotBlank() }.joinToString(" · "),
                ) { close(onDismiss) }
                if (asking) SheetConfirm(stringResource(R.string.library_delete_cancel), stringResource(R.string.quotes_bookmarks_remove),
                    onCancel = { removing = false }, onConfirm = { close { onDismiss(); onRemove() } },
                    cancelColor = MaterialTheme.colorScheme.sheetControl)
                else Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    val canOpen = onOpen != null && book.fileName != null && location != null && !busy
                    if (quote != null) {
                        SheetRow(R.drawable.ic_fr_copy, stringResource(R.string.quotes_bookmarks_copy), {
                            if (onCopy != null) onCopy()
                            else scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(book.title, shared))) }
                            close(onDismiss)
                        }, first = true, trailing = null)
                        SheetRow(R.drawable.ic_fr_share_2, stringResource(R.string.book_info_share), {
                            try {
                                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, shared)
                                }, null))
                                close(onDismiss)
                            } catch (_: ActivityNotFoundException) { haptics.reject(); shareFailed = true }
                        }, trailing = null, detail = if (shareFailed) stringResource(R.string.quotes_bookmarks_share_error) else null)
                    }
                    if (canOpen) SheetRow(R.drawable.ic_fr_book_open, stringResource(R.string.quotes_bookmarks_open_in_book),
                        { close { onDismiss(); onOpen?.invoke() } }, first = quote == null, last = quote == null)
                    if (quote != null) {
                        val hasNote = !quote.note.isNullOrBlank()
                        SheetRow(if (hasNote) R.drawable.ic_fr_pencil else R.drawable.ic_fr_notebook_pen,
                            stringResource(if (hasNote) R.string.quote_note_edit else R.string.quote_note_add),
                            { close { onDismiss(); onEditThoughts() } }, enabled = !busy)
                        QuoteColorRow(quote.color) { if (!busy) onRecolor(it) }
                    }
                    if (quote != null || canOpen) Spacer(Modifier.height(9.dp))
                    SheetRow(R.drawable.ic_fr_trash_2,
                        stringResource(if (quote != null) R.string.quotes_bookmarks_remove_quote else R.string.quotes_bookmarks_remove_bookmark),
                        { removing = true }, first = true, last = true, tone = SheetTone.DANGER, enabled = !busy, trailing = null)
                }
            }
        }
    }
}

/** The colors stand open: one tap changes the quote, and the panel stays to show it. */
@Composable
private fun QuoteColorRow(current: QuoteColor, onColor: (QuoteColor) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = sheetRowShape(first = false, last = true), color = colors.sheetControl, contentColor = colors.onSurface) {
        Column(Modifier.fillMaxWidth().padding(start = 11.dp, end = 11.dp, top = 8.dp, bottom = 4.dp)) {
            Row(Modifier.heightIn(min = 36.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).background(colors.highlightSurface, RoundedCornerShape(11.dp)), Alignment.Center) {
                    Icon(frogIcon(R.drawable.ic_fr_palette), null, Modifier.size(17.dp), tint = colors.onHighlightSurface)
                }
                Text(stringResource(R.string.quote_change_color), fontSize = 15.sp, lineHeight = 19.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
            }
            QuoteSwatches(colors::quoteInk, colors.floatingSurface, current, onColor)
        }
    }
}

/** [editor] is null while the panel slides away after saving. The quote itself stands in the list behind. */
@Composable
internal fun ThoughtSheet(
    editor: QuoteThoughtEditor?,
    onChange: (String) -> Unit, onSave: () -> Unit, onDiscard: () -> Unit, onAskToDiscard: () -> Unit,
) {
    var mounted by remember { mutableStateOf(editor) }
    if (editor != null && mounted != editor) mounted = editor
    val shown = mounted ?: return
    val haptics = LocalFrogHaptics.current
    val saving = editor?.saving == true
    var wasSaving by remember { mutableStateOf(false) }
    LaunchedEffect(saving) {
        if (wasSaving && !saving) if (editor == null) haptics.confirm() else if (editor.failed) haptics.reject()
        wasSaving = saving
    }
    FrogSheet(
        onDismiss = {
            mounted = null
            if (editor != null) onDiscard()
        },
        open = editor != null,
        mayClose = {
            when {
                editor == null -> true
                editor.saving -> false
                editor.dirty -> { onAskToDiscard(); false }
                else -> true
            }
        },
        typing = true,
    ) { close ->
        NoteForm(shown.text, onChange, rememberSlow(shown.saving), shown.failed, canSave = true, onSave, shown.quoteId, onClose = {
            if (shown.saving) Unit else if (shown.dirty) onAskToDiscard() else close { mounted = null; onDiscard() }
        })
    }
}

/** Writing a note, the same everywhere: a title, the field and Save. New words also choose a color: [swatches] share the row with Save. */
@Composable
internal fun ColumnScope.NoteForm(
    text: String, onChange: (String) -> Unit, busy: Boolean, failed: Boolean, canSave: Boolean,
    onSave: () -> Unit, focusKey: Any, onClose: () -> Unit,
    swatches: (@Composable () -> Unit)? = null,
) {
    val title = stringResource(R.string.quote_note_mine)
    PassageSheetHeading(title, null, onClose)
    key(focusKey) {
        FrogField(text, onChange, label = null, stringResource(R.string.quotes_bookmarks_thought_hint), enabled = !busy,
            fill = MaterialTheme.colorScheme.sheetControl, singleLine = false, minLines = 4, maxLines = 9, description = title,
            error = if (failed) stringResource(R.string.quotes_bookmarks_thought_error) else null, arrive = true)
    }
    Spacer(Modifier.height(12.dp))
    val label = stringResource(R.string.quote_note_save)
    val colors = MaterialTheme.colorScheme
    // Still a button while there is nothing to save: a shade away from the field, which has the panel's own control color.
    val idle = lerp(colors.sheetControl, colors.onSurface, .07f)
    val save = @Composable { modifier: Modifier ->
        DockButton(label, frogIcon(R.drawable.ic_fr_check), onSave, modifier, enabled = canSave, busy = busy,
            idle = idle)
    }
    if (swatches == null) save(Modifier) else BoxWithConstraints(Modifier.fillMaxWidth()) {
        val words = rememberTextMeasurer().measure(label, MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold))
        val needed = maxOf(120.dp, with(LocalDensity.current) { words.size.width.toDp() } + 60.dp)
        if (maxWidth >= SwatchGroupWidth + 16.dp + needed) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            swatches()
            save(Modifier.weight(1f))
        } else Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            swatches()
            save(Modifier)
        }
    }
}

@Composable
internal fun PassageSheetHeading(title: String, detail: String?, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 18.5.sp, lineHeight = 23.sp, letterSpacing = (-.35).sp, fontWeight = FontWeight.Bold)
            detail?.let {
                Text(it, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        SheetClose(onClose)
    }
}
