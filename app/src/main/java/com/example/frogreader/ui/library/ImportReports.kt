package com.example.frogreader.ui.library

import androidx.compose.ui.platform.LocalResources
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.importing.ImportFailure
import com.example.frogreader.data.importing.ImportFailure.Reason
import com.example.frogreader.data.importing.ImportReport
import com.example.frogreader.data.importing.ImportQueue
import com.example.frogreader.ui.components.MessageTone
import com.example.frogreader.ui.components.NoteSheet
import com.example.frogreader.ui.components.showMessage
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.pluralText
import kotlinx.coroutines.launch

/** Says once, at the end, what became of the files: one message and one touch of the motor for all of them. */
@Composable
internal fun ImportReports(imports: ImportQueue?, host: SnackbarHostState) {
    if (imports == null) return
    val context = LocalContext.current
    val resources = LocalResources.current
    val haptics = LocalFrogHaptics.current
    val scope = rememberCoroutineScope()
    var failures by remember { mutableStateOf<List<ImportFailure>>(emptyList()) }
    LaunchedEffect(imports, host) {
        imports.reports.collect { report ->
            val problems = (report as? ImportReport.Many)?.failures.orEmpty()
            val tone = report.tone()
            if (tone == MessageTone.PROBLEM) haptics.reject() else haptics.confirm()
            // Not waited for: a long message must not hold back the touch of the next one.
            scope.launch {
                val details = resources.getString(R.string.details_menu).takeIf { problems.isNotEmpty() }
                if (host.showMessage(report.text(context), tone, details)) failures = problems
            }
        }
    }
    if (failures.isNotEmpty()) FailuresSheet(failures) { failures = emptyList() }
}

/** A file opened from another app that turned out not to be a book is reported over whatever page is open. */
@Composable
internal fun ImportProblems(imports: ImportQueue, host: SnackbarHostState) {
    val resources = LocalResources.current
    val haptics = LocalFrogHaptics.current
    LaunchedEffect(imports, host) {
        imports.problems.collect { failure ->
            haptics.reject()
            host.showMessage(resources.getString(failure.reason.sentence), MessageTone.PROBLEM)
        }
    }
}

private fun ImportReport.tone(): MessageTone = when {
    this is ImportReport.Many && added == 0 -> if (failures.isEmpty()) MessageTone.NOTE else MessageTone.PROBLEM
    this is ImportReport.Failed -> MessageTone.PROBLEM
    this is ImportReport.Many && failures.isNotEmpty() -> MessageTone.NOTE
    else -> MessageTone.DONE
}

internal fun ImportReport.text(context: Context): String = when (this) {
    is ImportReport.Added -> context.getString(R.string.library_imported, title)
    is ImportReport.Replaced -> context.getString(R.string.library_replaced, title)
    is ImportReport.Returned -> context.getString(R.string.library_returned, title)
    is ImportReport.Failed -> context.getString(failure.reason.sentence)
    is ImportReport.Many -> listOfNotNull(
        added.takeIf { it > 0 }?.let { context.pluralText(R.plurals.library_imported_many, it, it) },
        failures.size.takeIf { it > 0 }?.let { context.pluralText(R.plurals.library_import_unread, it, it) },
        known.takeIf { it > 0 }?.let { context.pluralText(R.plurals.library_import_known, it, it) },
    ).joinToString(" · ")
}

private val Reason.sentence: Int
    get() = when (this) {
        Reason.PROTECTED -> R.string.library_import_failed_drm
        Reason.TOO_LARGE -> R.string.library_import_failed_too_large
        Reason.UNAVAILABLE -> R.string.library_import_failed_gone
        Reason.NO_SPACE -> R.string.library_import_failed_space
        Reason.UNREADABLE -> R.string.library_import_failed
    }

private val Reason.label: Int
    get() = when (this) {
        Reason.PROTECTED -> R.string.import_reason_drm
        Reason.TOO_LARGE -> R.string.import_reason_too_large
        Reason.UNAVAILABLE -> R.string.import_reason_gone
        Reason.NO_SPACE -> R.string.import_reason_space
        Reason.UNREADABLE -> R.string.import_reason_unreadable
    }

@Composable
internal fun FailuresSheet(failures: List<ImportFailure>, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    NoteSheet(pluralText(R.plurals.import_failures_title, failures.size, failures.size), onDismiss) {
        LazyColumn(Modifier.heightIn(max = 380.dp), contentPadding = PaddingValues(vertical = 2.dp)) {
            items(failures) { failure ->
                Column {
                    Text(failure.fileName.ifBlank { stringResource(R.string.import_file_unnamed) }, fontSize = 15.sp, lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold, color = scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(failure.reason.label), fontSize = 13.sp, lineHeight = 17.sp, color = scheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}
