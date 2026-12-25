package com.example.frogreader.ui.reader

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.PdfTextBounds
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.components.FrogSheet
import com.example.frogreader.ui.components.QuestionSheet
import com.example.frogreader.ui.components.SheetButton
import com.example.frogreader.ui.profile.NoteForm
import com.example.frogreader.ui.profile.PassageSheetHeading
import com.example.frogreader.ui.reader.selection.BookAnchor
import com.example.frogreader.ui.reader.selection.BookSelection
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.quoteInk
import java.util.UUID
import kotlinx.coroutines.launch

/**
 * The note being written, for any format: it survives clearing the selection, rotation and process restore.
 * A PDF passage is placed by [bounds], text of a book by [range] and [chapterIndex].
 */
internal data class QuoteNoteDraft(
    val text: String,
    val bounds: List<PdfTextBounds> = emptyList(),
    val quoteId: String? = null,
    val note: String = "",
    val saveId: String = UUID.randomUUID().toString(),
    val color: QuoteColor = QuoteColor.AMBER,
    val range: BookSelection? = null,
    val chapterIndex: Int = -1,
    /** The quote already carries a note, so an empty text removes it. */
    val hadNote: Boolean = false,
) {
    companion object {
        fun of(quote: Quote) = QuoteNoteDraft(quote.text, quote.pdfSelection, quote.id, quote.note.orEmpty(), color = quote.color,
            hadNote = !quote.note.isNullOrBlank())

        val Saver = listSaver<QuoteNoteDraft?, Any>(
            save = { draft ->
                if (draft == null) emptyList() else listOf(
                    draft.text, draft.quoteId.orEmpty(), draft.note, draft.saveId, draft.color.name, if (draft.hadNote) 1 else 0, draft.chapterIndex,
                    draft.range?.start?.itemIndex ?: -1, draft.range?.start?.charOffset ?: -1,
                    draft.range?.end?.itemIndex ?: -1, draft.range?.end?.charOffset ?: -1,
                ) + draft.bounds.flatMap { listOf(it.pageIndex, it.left, it.top, it.right, it.bottom) }
            },
            restore = { saved ->
                if (saved.isEmpty()) null else QuoteNoteDraft(
                    text = saved[0] as String, quoteId = (saved[1] as String).ifEmpty { null }, note = saved[2] as String,
                    saveId = saved[3] as String, color = QuoteColor.valueOf(saved[4] as String), hadNote = saved[5] == 1,
                    chapterIndex = saved[6] as Int,
                    range = if ((saved[7] as Int) < 0) null else BookSelection.of(
                        BookAnchor(saved[7] as Int, saved[8] as Int), BookAnchor(saved[9] as Int, saved[10] as Int)),
                    bounds = saved.drop(11).chunked(5).map {
                        PdfTextBounds(it[0] as Int, it[1] as Float, it[2] as Float, it[3] as Float, it[4] as Float)
                    },
                )
            },
        )
    }
}

/** Null slides the panel away. Unsaved text is never dropped without a question. */
@Composable
internal fun QuoteNoteEditor(
    draft: QuoteNoteDraft?,
    saving: Boolean,
    onDraftChange: (QuoteNoteDraft) -> Unit,
    onSave: (QuoteNoteDraft) -> Unit,
    onDismiss: () -> Unit,
    failed: Boolean = false,
) {
    var mounted by remember { mutableStateOf(draft) }
    if (draft != null && mounted != draft) mounted = draft
    val shown = mounted ?: return
    val before = rememberSaveable(shown.saveId) { shown.note }
    var asking by rememberSaveable(shown.saveId) { mutableStateOf(false) }
    val dirty = shown.note.trim() != before.trim()
    FrogSheet(
        onDismiss = {
            mounted = null
            if (draft != null) onDismiss()
        },
        open = draft != null,
        mayClose = {
            when {
                draft == null -> true
                saving -> false
                dirty -> { asking = true; false }
                else -> true
            }
        },
        typing = true,
    ) { close ->
        QuoteNoteEditorContent(shown, saving, onDraftChange, onSave, failed) {
            if (saving) Unit else if (dirty) asking = true else close { mounted = null; onDismiss() }
        }
    }
    if (asking) QuestionSheet(
        title = stringResource(R.string.quotes_bookmarks_discard_title),
        detail = stringResource(R.string.quotes_bookmarks_discard_message),
        confirm = stringResource(R.string.quotes_bookmarks_discard),
        cancel = stringResource(R.string.quotes_bookmarks_keep_editing),
        onConfirm = onDismiss, onDismiss = { asking = false },
    )
}

/**
 * Neither the quote nor its color is repeated: both stand behind the panel, and the color has its own place.
 * Only new words, which have no color yet, are asked for one.
 */
@Composable
internal fun ColumnScope.QuoteNoteEditorContent(
    draft: QuoteNoteDraft, saving: Boolean, onDraftChange: (QuoteNoteDraft) -> Unit, onSave: (QuoteNoteDraft) -> Unit,
    failed: Boolean = false, onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    NoteForm(draft.note, { onDraftChange(draft.copy(note = it.take(20_000))) }, busy = saving, failed = failed,
        canSave = draft.note.isNotBlank() || draft.hadNote, onSave = { onSave(draft.copy(note = draft.note.trim())) },
        focusKey = draft.saveId, onClose = onClose,
        swatches = if (draft.quoteId != null) null else ({
            QuoteSwatchGroup(colors::quoteInk, colors.floatingSurface, draft.color, { if (!saving) onDraftChange(draft.copy(color = it)) })
        }))
}

/** The note of the passage that was tapped on the page. */
@Composable
internal fun QuoteNoteViewer(quote: Quote, onEdit: () -> Unit, onDismiss: () -> Unit) {
    FrogSheet(onDismiss) { close ->
        QuoteNoteViewerContent(quote, onEdit = { close(onEdit) }, onClose = { close(onDismiss) })
    }
}

@Composable
internal fun ColumnScope.QuoteNoteViewerContent(quote: Quote, onEdit: () -> Unit, onClose: () -> Unit) {
    PassageSheetHeading(stringResource(R.string.quote_note_mine), null, onClose)
    SelectionContainer {
        Text(quote.note.orEmpty(), Modifier.fillMaxWidth(), textAlign = TextAlign.Start, fontSize = 15.5.sp, lineHeight = 23.sp, letterSpacing = 0.sp)
    }
    Spacer(Modifier.height(16.dp))
    SheetButton(stringResource(R.string.quote_note_edit), onEdit, Modifier.fillMaxWidth(), icon = R.drawable.ic_fr_pencil)
}

/** The note of a book's quote: read by a tap on the page, written from there, the menu or the list. */
@Composable
internal fun BookNoteSheets(
    draft: QuoteNoteDraft?, onDraft: (QuoteNoteDraft?) -> Unit,
    viewed: Quote?, onCloseViewed: () -> Unit, save: suspend (QuoteNoteDraft) -> Boolean,
) {
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var failed by remember(draft?.saveId) { mutableStateOf(false) }
    QuoteNoteEditor(draft, saving, onDraftChange = { onDraft(it) }, onSave = { ready ->
        saving = true
        failed = false
        scope.launch {
            try {
                if (save(ready)) onDraft(null) else failed = true
            } finally {
                saving = false
            }
        }
    }, onDismiss = { onDraft(null) }, failed = failed)
    if (draft == null && viewed != null && !viewed.note.isNullOrBlank()) QuoteNoteViewer(viewed, onEdit = {
        onCloseViewed()
        onDraft(QuoteNoteDraft.of(viewed))
    }, onDismiss = onCloseViewed)
}
