package com.example.frogreader.ui.profile

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.Bookmark
import com.example.frogreader.data.model.Quote
import com.example.frogreader.ui.components.FrogSheet
import com.example.frogreader.ui.components.SheetClose
import com.example.frogreader.ui.components.SheetConfirm
import com.example.frogreader.ui.components.SheetRow
import com.example.frogreader.ui.components.SheetTone
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.dock.DockButton
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.awaitArrival
import com.example.frogreader.ui.reader.bookmarkDocumentLocation
import com.example.frogreader.ui.reader.quoteDocumentLocation
import com.example.frogreader.ui.theme.sheetControl
import com.example.frogreader.ui.theme.sided
import kotlinx.coroutines.launch

/** Everything that can be done with one saved quote or bookmark. Exactly one of the two is set. */
@Composable
internal fun SavedPassageSheet(
    book: Book, quote: Quote?, bookmark: Bookmark?, busy: Boolean,
    onOpen: () -> Unit, onEditThoughts: () -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalFrogHaptics.current
    var removing by rememberSaveable { mutableStateOf(false) }
    var shareFailed by remember { mutableStateOf(false) }
    val location = if (quote != null) quoteDocumentLocation(book, quote) else bookmark?.let { bookmarkDocumentLocation(book, it) }
    val place = savedPassageLocationLabel(book, location, quote?.chapterIndex ?: bookmark?.chapterIndex ?: -1)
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
                    if (!asking) date else listOf(place, text).filter { it.isNotBlank() }.joinToString(" · "),
                ) { close(onDismiss) }
                if (asking) SheetConfirm(stringResource(R.string.library_delete_cancel), stringResource(R.string.quotes_bookmarks_remove),
                    onCancel = { removing = false }, onConfirm = { close { onDismiss(); onRemove() } },
                    cancelColor = MaterialTheme.colorScheme.sheetControl)
                else Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    val canOpen = book.fileName != null && location != null && !busy
                    if (quote != null) {
                        SheetRow(R.drawable.ic_fr_copy, stringResource(R.string.quotes_bookmarks_copy), {
                            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(book.title, shared))) }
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
                        { close { onDismiss(); onOpen() } }, first = quote == null, last = quote == null)
                    if (quote != null) {
                        val hasNote = !quote.note.isNullOrBlank()
                        SheetRow(if (hasNote) R.drawable.ic_fr_pencil else R.drawable.ic_fr_message_square_plus,
                            stringResource(if (hasNote) R.string.quotes_bookmarks_edit_thoughts else R.string.quotes_bookmarks_add_thoughts),
                            { close { onDismiss(); onEditThoughts() } }, last = true, enabled = !busy)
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

/** [editor] is null while the panel slides away after saving. */
@Composable
internal fun ThoughtSheet(
    editor: QuoteThoughtEditor?, passage: (QuoteThoughtEditor) -> String?,
    onChange: (String) -> Unit, onSave: () -> Unit, onDiscard: () -> Unit, onAskToDiscard: () -> Unit,
) {
    var mounted by remember { mutableStateOf(editor) }
    if (editor != null && mounted != editor) mounted = editor
    val shown = mounted ?: return
    val colors = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    // The keyboard waits for the panel to arrive, otherwise both fight over its height.
    val arrival = remember { floatArrayOf(Float.NaN) }
    LaunchedEffect(shown.quoteId) {
        awaitArrival { arrival[0] }
        runCatching { focus.requestFocus() }
    }
    val haptics = LocalFrogHaptics.current
    val saving = editor?.saving == true
    var wasSaving by remember { mutableStateOf(false) }
    LaunchedEffect(saving) {
        if (wasSaving && !saving) if (editor == null) haptics.confirm() else if (editor.failed) haptics.reject()
        wasSaving = saving
    }
    val slow = rememberSlow(shown.saving)
    val edge by animateColorAsState(when {
        shown.failed -> colors.error
        focused -> colors.primary
        else -> colors.primary.copy(alpha = 0f)
    }, FrogMotion.fade(), label = "thought edge")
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
    ) { close ->
        PassageSheetHeading(stringResource(R.string.quotes_bookmarks_my_thoughts), null) {
            if (shown.saving) Unit else if (shown.dirty) onAskToDiscard() else close { mounted = null; onDiscard() }
        }
        passage(shown)?.let { text ->
            Row(Modifier.fillMaxWidth().background(colors.sheetControl, RoundedCornerShape(14.dp))
                .height(IntrinsicSize.Min).padding(start = 10.dp, end = 14.dp, top = 11.dp, bottom = 11.dp)) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(colors.primary, CircleShape))
                Text("“${text.trim().trim('“', '”', '"')}”", Modifier.padding(start = 11.dp), fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic,
                    fontSize = 14.5.sp, lineHeight = 21.sp, letterSpacing = 0.sp, color = colors.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(10.dp))
        }
        val label = stringResource(R.string.quotes_bookmarks_my_thoughts)
        BasicTextField(
            value = shown.text, onValueChange = onChange, enabled = !slow, minLines = 4, maxLines = 9,
            textStyle = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, color = colors.onSurface).sided(),
            cursorBrush = SolidColor(colors.primary),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label }
                .onGloballyPositioned { arrival[0] = it.boundsInWindow().run { if (height > 0f) top else Float.NaN } }
                .focusRequester(focus).onFocusChanged { focused = it.isFocused }
                .background(colors.sheetControl, RoundedCornerShape(16.dp))
                .border(1.5.dp, edge, RoundedCornerShape(16.dp)).padding(14.dp),
            decorationBox = { field ->
                Box {
                    if (shown.text.isEmpty()) Text(stringResource(R.string.quotes_bookmarks_thought_hint), fontSize = 15.sp,
                        lineHeight = 22.sp, letterSpacing = 0.sp, color = colors.onSurfaceVariant)
                    field()
                }
            },
        )
        Unfolding(Unit.takeIf { shown.failed }) {
            Text(stringResource(R.string.quotes_bookmarks_thought_error), Modifier.padding(top = 8.dp),
                fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp, color = colors.error)
        }
        Spacer(Modifier.height(12.dp))
        DockButton(stringResource(R.string.quotes_bookmarks_save_thoughts), frogIcon(R.drawable.ic_fr_check), onSave, busy = slow)
    }
}

@Composable
private fun PassageSheetHeading(title: String, detail: String?, onClose: () -> Unit) {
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
