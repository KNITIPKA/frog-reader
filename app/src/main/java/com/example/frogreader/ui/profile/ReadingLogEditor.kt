package com.example.frogreader.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.ui.components.FrogField
import com.example.frogreader.ui.components.FrogSnackbarHost
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.dock.DockSpec
import com.example.frogreader.ui.dock.ScreenDock
import com.example.frogreader.ui.dock.dockClearance
import com.example.frogreader.ui.dock.dockSave
import com.example.frogreader.ui.library.BookHeading
import com.example.frogreader.ui.theme.texturedBackground
import com.example.frogreader.ui.theme.cardInsetSurface
import java.io.File

/** Adding a reading and correcting one. [book] is the library book it belongs to, when it is still there. */
@Composable
internal fun ReadingLogEditorForm(
    editor: ReadingLogEditor,
    busy: Boolean,
    cover: Any?,
    actions: ReadingLogActions,
    close: () -> Unit,
    snackbar: SnackbarHostState? = null,
    /** Off while the page is closing, so the dock already belongs to the list. */
    current: Boolean = true,
    book: Book? = null,
    onRemove: () -> Unit = {},
) {
    val draft = editor.draft
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val leaveField = { focus.clearFocus(); keyboard?.hide(); Unit }
    var dateTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var titleTouched by rememberSaveable(draft.id) { mutableStateOf(false) }
    // Saving takes a moment: the form keeps its look, the model ignores what is typed meanwhile.
    val enabled = !rememberSlow(busy)
    val endLabel = stringResource(if (draft.status == ReadingLogStatus.ABANDONED) R.string.reading_log_abandoned else R.string.reading_log_completed)

    Surface(Modifier.fillMaxSize(), color = colors.surface, contentColor = colors.onSurface) {
        Box(Modifier.fillMaxSize().texturedBackground(colors.surface)) {
            Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(close) { Icon(frogIcon(R.drawable.ic_fr_arrow_left), stringResource(R.string.metadata_back), Modifier.size(22.dp)) }
                    Text(stringResource(if (editor.isNew) R.string.reading_queue_add else R.string.reading_log_edit),
                        Modifier.weight(1f).padding(horizontal = 4.dp), fontSize = 19.sp, lineHeight = 24.sp, letterSpacing = (-.4).sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp)) {
                        if (editor.canEditIdentity) ReadingLogBookFields(
                            title = draft.title, author = draft.author, cover = cover, enabled = enabled,
                            titleIsError = draft.title.isBlank() && (!editor.isNew || titleTouched),
                            onTitleChange = { titleTouched = true; actions.change(draft.copy(title = it.oneLine(200))) },
                            onAuthorChange = { actions.change(draft.copy(author = it.oneLine(160))) },
                            onGallery = { leaveField(); actions.gallery() },
                            onCamera = { leaveField(); actions.camera() },
                            onRemoveCover = if (cover != null) ({ leaveField(); actions.removeCover() }) else null,
                        ) else BookHeading(remember(book, draft.title, draft.author, draft.series) {
                            book ?: Book(draft.id, draft.title, draft.author, draft.bookFormat ?: BookFormat.EPUB,
                                addedAtMillis = draft.createdAtMillis, series = draft.series.ifBlank { null })
                        }, cover as? File)
                        Spacer(Modifier.height(16.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            EditorTile(first = true, last = false) {
                                StatusChoice(draft.status, enabled) { focus.clearFocus(); actions.change(draft.withEditedStatus(it, editor.original)) }
                                Unfolding(Unit.takeIf { draft.status != ReadingLogStatus.FINISHED }) {
                                    // Still there while it folds away, so it must not turn into a finished reading's 100%.
                                    val open = book?.activeReadingLogId == draft.id && draft.id.isNotEmpty()
                                    val percent = rememberLast(readingLogProgressPercent(draft, book?.progress?.fraction?.takeIf { open })
                                        ?.coerceAtMost(99)) ?: 0
                                    val stopped = rememberLast((draft.status == ReadingLogStatus.ABANDONED)
                                        .takeIf { draft.status != ReadingLogStatus.FINISHED }) ?: false
                                    Column {
                                        EditorDivider()
                                        if (open) ProgressFact(percent, book?.takeUnless { it.isMarkdownBundle }?.progress?.totalPages ?: 0, stopped)
                                        else ProgressChoice(draft.progressFraction, draft.pageCount, stopped, enabled) { fraction, pages ->
                                            actions.change(draft.copy(progressFraction = fraction, pageCount = pages))
                                        }
                                    }
                                }
                            }
                            EditorTile(first = false, last = !editor.canEditIdentity) {
                                DatesPart(draft, enabled, endLabel, onStart = { focus.clearFocus(); dateTarget = "start" },
                                    onEnd = { focus.clearFocus(); dateTarget = "end" })
                            }
                            if (editor.canEditIdentity) EditorTile(first = false, last = true) {
                                SourceChoice(draft.source, enabled) { focus.clearFocus(); actions.change(draft.copy(source = it)) }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            EditorTile(first = true, last = false) {
                                ReadingLogRatingEditor(draft.ratingHalfStars, { actions.change(draft.copy(ratingHalfStars = it)) },
                                    enabled = enabled, compact = true, detailed = true)
                            }
                            EditorTile(first = false, last = true) {
                                FrogField(draft.review, { actions.change(draft.copy(review = it.take(20000))) },
                                    stringResource(R.string.reading_log_review), stringResource(R.string.reading_log_review_prompt), enabled,
                                    fill = colors.cardInsetSurface, singleLine = false, minHeight = 98.dp,
                                    note = "${draft.review.length} / 20000".takeIf { draft.review.length > 500 },
                                    options = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                            }
                        }
                        if (!editor.isNew) {
                            Spacer(Modifier.height(12.dp))
                            RemoveFromLogButton(enabled) { leaveField(); onRemove() }
                        }
                        Unfolding(Unit.takeIf { editor.failed }) {
                            Text(stringResource(R.string.reading_log_save_failed), Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp),
                                fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp, color = colors.error)
                        }
                        Spacer(Modifier.height(dockClearance() + 16.dp))
                    }
                }
            }
            snackbar?.let { FrogSnackbarHost(it, Modifier.align(Alignment.BottomCenter).imePadding().padding(bottom = dockClearance())) }
            ScreenDock(DockSpec(listOf(dockSave(
                onClick = { leaveField(); actions.save() },
                enabled = editor.valid && (editor.isNew || editor.dirty),
                busy = busy,
                label = stringResource(if (editor.isNew) R.string.reading_log_add_action else R.string.book_details_save_changes),
            ))), active = current, fades = true)
        }
    }

    dateTarget?.let { target ->
        val start = target == "start"
        ReadingLogDateSheet(
            value = if (start) draft.startedOn else draft.finishedOn,
            title = if (start) stringResource(R.string.reading_log_started) else endLabel,
            otherDate = if (start) draft.finishedOn else draft.startedOn,
            isEndDate = !start,
            onDismiss = { dateTarget = null },
        ) { date -> actions.change(if (start) draft.copy(startedOn = date) else draft.withEditedEndDate(date)) }
    }
}

private fun String.oneLine(limit: Int) = replace('\n', ' ').replace('\r', ' ').take(limit)
