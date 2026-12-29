package com.example.frogreader.ui.nav

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.FolderScanner
import com.example.frogreader.data.importing.ImportState
import com.example.frogreader.data.parser.BookParsers
import com.example.frogreader.ui.components.FrogSnackbarHost
import com.example.frogreader.ui.dock.DockPage
import com.example.frogreader.ui.library.BookFileSheet
import com.example.frogreader.ui.library.CoverFlight
import com.example.frogreader.ui.library.ImportPreviewScreen
import com.example.frogreader.ui.library.ImportProblems
import com.example.frogreader.ui.library.ScanFolderScreen
import kotlinx.coroutines.delay

/**
 * How books come in, above every screen: the system pickers, the page a single book is shown on, the scan of a
 * folder and the questions about familiar books. The adding itself is the business of the import queue, which
 * goes on whatever happens to these pages.
 */
@Stable
internal class ImportHost(private val app: FrogReaderApp, private val scanning: MutableState<Uri?>, val flight: CoverFlight) {
    lateinit var filePicker: ManagedActivityResultLauncher<Array<String>, List<Uri>>
    lateinit var folderPicker: ManagedActivityResultLauncher<Uri?, Uri?>
    var toLibrary: () -> Unit = {}
    val queue get() = app.importQueue

    val scannedFolder: Uri? get() = scanning.value

    fun pickFiles() = filePicker.launch(BookParsers.SUPPORTED_MIME_TYPES)

    fun pickFolder() = folderPicker.launch(storageRootUri())

    fun scan(folder: Uri) {
        scanning.value = folder
        app.scanFolder.remember(folder)
    }

    fun closeScan() { scanning.value = null }

    /** Files from another app. One is shown over the open page; a pile of them goes straight to the library. */
    fun receive(files: List<Uri>) {
        if (files.size > 1) toLibrary()
        queue.addFiles(files)
    }
}

/** [onLibrary]: the library is what the user is looking at, so a question about a book does not interrupt reading. */
@Composable
internal fun rememberImportHost(app: FrogReaderApp, onLibrary: Boolean, toLibrary: () -> Unit): ImportHost {
    // Turning the phone must not close the scan and lose what was ticked.
    val scanning = rememberSaveable { mutableStateOf<Uri?>(null) }
    val host = remember { ImportHost(app, scanning, CoverFlight()) }
    host.toLibrary = toLibrary
    host.filePicker = rememberLauncherForActivityResult(OpenSupportedBooksContract()) { files ->
        if (files.isNotEmpty()) {
            host.toLibrary()
            host.queue.addFiles(files)
        }
    }
    host.folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        if (folder != null) host.scan(folder)
    }
    val offered by host.queue.offered.collectAsStateWithLifecycle()
    val free = onLibrary && offered == null && scanning.value == null
    DisposableEffect(free) {
        host.queue.mayAsk.value = free
        onDispose { host.queue.mayAsk.value = false }
    }
    LaunchedEffect(host) { app.scanFolder.refresh() }
    return host
}

/** The pages. They lie over every screen, since a book opened from another app can arrive while one is being read. */
@Composable
internal fun BoxScope.ImportPages(host: ImportHost, onTopLevel: Boolean) {
    val offered by host.queue.offered.collectAsStateWithLifecycle()
    DockPage(stringResource(R.string.preview_add), offered, onBack = { host.queue.answerOffer(false) }) { staged ->
        ImportPreviewScreen(
            staged = staged,
            onCancel = { host.queue.answerOffer(false) },
            onAdd = {
                host.toLibrary()
                host.queue.answerOffer(true)
            },
        )
    }
    DockPage(stringResource(R.string.fab_scan_folder_short), host.scannedFolder, onBack = host::closeScan) { folder ->
        ScanFolderScreen(
            treeUri = folder,
            onDismiss = host::closeScan,
            onPickAnotherFolder = host::pickFolder,
            onAdded = {
                host.toLibrary()
                host.closeScan()
            },
        )
    }
    host.flight.Overlay()
    if (!onTopLevel) {
        val messages = remember { SnackbarHostState() }
        ImportProblems(host.queue, messages)
        FrogSnackbarHost(messages, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 84.dp))
    }
}

@Composable
internal fun ImportQuestions(host: ImportHost) {
    val conflict by host.queue.conflict.collectAsStateWithLifecycle()
    conflict?.let { BookFileSheet(it, onChoice = host.queue::answerConflict) }
}

/** What the Add menu says about the books on their way in, and about the folder scanned last. */
@Stable
internal class AddingBooks(
    val state: ImportState? = null,
    val lastFolder: String? = null,
    val onStop: () -> Unit = {},
    val onScanLast: () -> Unit = {},
)

@Composable
internal fun rememberAddingBooks(host: ImportHost, app: FrogReaderApp): AddingBooks {
    val state by host.queue.state.collectAsStateWithLifecycle()
    val offered by host.queue.offered.collectAsStateWithLifecycle()
    val folder by app.scanFolder.folder.collectAsStateWithLifecycle()
    // Most files are read in a blink: a sign of work that is gone at once would only flicker.
    // A book waiting for an answer is no work either: counting it would greet the accepted one with that sign.
    val working = state != null && offered == null
    val worthShowing by produceState(false, working) {
        value = false
        if (working) {
            delay(QuietMillis)
            value = true
        }
    }
    val shown = state.takeIf { worthShowing }
    val name = folder?.let { FolderScanner.folderName(it) }
    return remember(shown, name) {
        AddingBooks(shown, name, host.queue::stop) { folder?.let(host::scan) }
    }
}

private const val QuietMillis = 300L

/**
 * The root of the device's own storage, for the picker to open at.
 *
 * ACTION_OPEN_DOCUMENT otherwise starts in "Recent", which lists whatever the
 * user last touched in any app — rarely where their books are. Providers that
 * do not honour the hint simply ignore it.
 */
private fun storageRootUri(): Uri? = runCatching {
    DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_PROVIDER, "primary:")
}.getOrNull()

private const val EXTERNAL_STORAGE_PROVIDER = "com.android.externalstorage.documents"

/**
 * Picks one or more book files.
 *
 * The MIME list is deliberately wide. Android has no registered type for FB2 or
 * MOBI, so nearly every provider reports them — and plenty of EPUBs — as
 * application/octet-stream; a filter listing only the "correct" ebook types
 * hides most of the user's library from them and leaves only EPUB selectable.
 * The system picker can only hide non-matching files, never grey them out, so
 * the choice is between showing some files that are not books and hiding books
 * that are. A file that turns out not to be one is caught on content when it is
 * opened, and says so.
 */
private class OpenSupportedBooksContract : ActivityResultContract<Array<String>, List<Uri>>() {
    override fun createIntent(context: Context, input: Array<String>): Intent {
        return Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, input)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            storageRootUri()?.let { putExtra(DocumentsContract.EXTRA_INITIAL_URI, it) }
        }
    }

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> {
        if (resultCode != Activity.RESULT_OK || intent == null) return emptyList()
        // A multi-select result arrives as ClipData; a single tap still arrives
        // as `data`, even when EXTRA_ALLOW_MULTIPLE was asked for.
        intent.clipData?.let { clip ->
            return (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
        }
        return listOfNotNull(intent.data)
    }
}
