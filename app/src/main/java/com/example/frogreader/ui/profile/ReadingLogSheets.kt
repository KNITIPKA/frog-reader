package com.example.frogreader.ui.profile

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.ui.library.BookCover
import com.example.frogreader.ui.components.FrogSheet
import com.example.frogreader.ui.components.QuestionSheet
import com.example.frogreader.ui.components.SheetConfirm
import com.example.frogreader.ui.components.SheetHeading
import com.example.frogreader.ui.components.SheetQuestion
import com.example.frogreader.ui.components.SheetRow
import com.example.frogreader.ui.components.SheetTone
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.theme.sheetControl
import java.io.File

/** What can be done with one reading. [asking] opens it at the question about removing. */
@Composable
internal fun ReadingLogEntrySheet(
    entry: ReadingLogEntry, cover: File?, asking: Boolean,
    onEdit: () -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit,
) {
    var removing by remember { mutableStateOf(asking) }
    FrogSheet(onDismiss, onBack = if (removing && !asking) ({ removing = false }) else null) { close ->
        val step = FrogMotion.rememberStep()
        AnimatedContent(removing, label = "reading menu page", transitionSpec = { step(targetState) }) { question ->
            if (question) RemoveQuestion(entry, onClose = { close(onDismiss) },
                onCancel = { if (asking) close(onDismiss) else removing = false },
                onRemove = { close { onDismiss(); onRemove() } })
            else Column(Modifier.fillMaxWidth()) {
                val book = remember(entry) { Book(entry.id, entry.title, entry.author, BookFormat.EPUB, addedAtMillis = entry.createdAtMillis) }
                val dates = readingLogDateSummary(entry).range(stringResource(R.string.reading_log_no_dates))
                SheetHeading(entry.title, entry.author, dates, { close(onDismiss) }, Modifier.padding(top = 12.dp, bottom = 14.dp)) {
                    Box(Modifier.size(56.dp, 84.dp).clip(RoundedCornerShape(9.dp))) { BookCover(book, cover, 9.sp, 5.dp) }
                }
                SheetRow(R.drawable.ic_fr_pencil, stringResource(R.string.reading_log_edit), { close { onDismiss(); onEdit() } },
                    first = true, last = true)
                Spacer(Modifier.height(9.dp))
                SheetRow(R.drawable.ic_fr_trash_2, stringResource(R.string.reading_log_remove), { removing = true },
                    first = true, last = true, tone = SheetTone.DANGER, trailing = null)
            }
        }
    }
}

@Composable
internal fun ReadingLogRemoveSheet(entry: ReadingLogEntry, onRemove: () -> Unit, onDismiss: () -> Unit) {
    FrogSheet(onDismiss) { close ->
        RemoveQuestion(entry, onClose = { close(onDismiss) }, onCancel = { close(onDismiss) }, onRemove = { close { onDismiss(); onRemove() } })
    }
}

@Composable
internal fun ReadingLogDiscardSheet(isNew: Boolean, onDiscard: () -> Unit, onDismiss: () -> Unit) {
    QuestionSheet(stringResource(R.string.reading_queue_discard_title),
        stringResource(if (isNew) R.string.reading_log_discard_new else R.string.reading_log_discard_edits),
        confirm = stringResource(R.string.reading_queue_discard), cancel = stringResource(R.string.reading_queue_keep_editing),
        onConfirm = onDiscard, onDismiss = onDismiss)
}

@Composable
private fun RemoveQuestion(entry: ReadingLogEntry, onClose: () -> Unit, onCancel: () -> Unit, onRemove: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        // A reading of a library book also carries its place and timer, so its consequences are spelled out.
        SheetQuestion(stringResource(R.string.reading_log_remove_title), if (entry.linkedBookId != null) stringResource(R.string.reading_log_delete_hint)
            else stringResource(R.string.reading_log_remove_hint, entry.title), onClose)
        SheetConfirm(stringResource(R.string.library_delete_cancel), stringResource(R.string.reading_queue_remove),
            onCancel = onCancel, onConfirm = onRemove, cancelColor = MaterialTheme.colorScheme.sheetControl)
    }
}
