package com.example.frogreader.ui.reader.pdf

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.frogreader.ui.reader.QuoteNoteDraft

@Stable
internal class PdfNotesState(
    val draft: MutableState<QuoteNoteDraft?>,
    val viewedId: MutableState<String?>,
    val pendingId: MutableState<String?>,
    val pendingText: MutableState<String?>,
)

/** Kept outside document identity keys so a reopened renderer cannot discard a user's draft. */
@Composable
internal fun rememberPdfNotesState(bookId: String, writeSessionId: String): PdfNotesState {
    val draft = rememberSaveable(bookId, stateSaver = QuoteNoteDraft.Saver) { mutableStateOf<QuoteNoteDraft?>(null) }
    val viewed = rememberSaveable(bookId) { mutableStateOf<String?>(null) }
    val pending = rememberSaveable(bookId) { mutableStateOf<String?>(null) }
    val pendingText = rememberSaveable(bookId) { mutableStateOf<String?>(null) }
    var owner by rememberSaveable(bookId) { mutableStateOf(writeSessionId) }
    LaunchedEffect(writeSessionId) {
        if (owner != writeSessionId) {
            // A process restart cannot restore the previous VM's in-memory write queue.
            pending.value = null
            pendingText.value = null
            owner = writeSessionId
        }
    }
    return remember(draft, viewed, pending, pendingText) { PdfNotesState(draft, viewed, pending, pendingText) }
}
