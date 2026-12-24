package com.example.frogreader.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.BackupManifest
import com.example.frogreader.data.model.BackupMode
import com.example.frogreader.data.parser.MarkdownBundleFileEntry
import com.example.frogreader.data.parser.MarkdownBundleFileKind
import com.example.frogreader.ui.components.NameSheet
import com.example.frogreader.ui.library.MarkdownBundleFileSheet
import com.example.frogreader.ui.library.ReviewSheet
import com.example.frogreader.ui.settings.AboutLicensePage
import com.example.frogreader.ui.settings.AboutLicensesDialog
import com.example.frogreader.ui.settings.BackupResult
import com.example.frogreader.ui.settings.BackupViewModel
import com.example.frogreader.ui.settings.RestoreQuestion
import com.example.frogreader.ui.stats.Session
import com.example.frogreader.ui.stats.SessionDetails
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.data.translation.ExternalTextAction
import com.example.frogreader.data.translation.ExternalTextApp
import com.example.frogreader.data.translation.TextIntentMechanism
import com.example.frogreader.ui.translation.ExternalTextAppPickerDialog

internal const val WindowCount = 9

/** Windows that need a backup, an archive or an error to appear in the app. */
@Composable
internal fun WindowDemo(theme: AppTheme, page: Int) = FrogReaderTheme(theme) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.padding(24.dp)) { Text("Frog Reader", style = MaterialTheme.typography.headlineMedium) }
        val manifest = BackupManifest(createdAtMillis = 1_766_000_000_000, mode = BackupMode.DATA, bookCount = 14, quoteCount = 23,
            readingQueueCount = 6, readingLogCount = 13)
        when (page) {
            0 -> NameSheet("New folder", "Folder name", "Add", {}, {})
            1 -> NameSheet("Rename Vault", "Collection name", "Save", {}, {}, initial = "Field notes")
            2 -> RestoreQuestion(manifest, {}, {})
            3 -> BackupResult(BackupViewModel.State.Failed(restoring = false, "No space left on device"), {})
            4 -> SessionDetails(Session("s", "dune", "r", "Dune", "2026-12-20", 1_766_250_000_000, 1_766_252_520_000, 2_520, .31f, .36f,
                listOf("“Fear is the mind-killer.”"), "s", "Frank Herbert"), {}, {})
            5 -> MarkdownBundleFileSheet(MarkdownBundleFileEntry("Vault/Files/budget.pdf", 482_000, MarkdownBundleFileKind.PDF), "Vault", {}, {})
            6 -> ReviewSheet("Add a review", "Slow start, then impossible to put down.", {}, open = true, dirty = true, saving = false,
                failed = false, {}, {}, {})
            7 -> AboutLicensesDialog(AboutLicensePage.APP, {})
            else -> ExternalTextAppPickerDialog(ExternalTextAction.TRANSLATE, "org.demo.a/.Main", {}, {},
                apps = listOf("DeepL" to "a", "Aard 2" to "b", "Wikipedia" to "c").map { (label, id) ->
                    ExternalTextApp("org.demo.$id/.Main", label, "Translate", TextIntentMechanism.PROCESS_TEXT, "org.demo.$id/.Main")
                }, onAskEveryTime = {})
        }
    }
}
