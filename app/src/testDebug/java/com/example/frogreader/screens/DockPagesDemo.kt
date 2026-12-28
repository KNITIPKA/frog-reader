package com.example.frogreader.screens

import android.content.ContentProvider
import android.content.ContentValues
import android.database.MatrixCursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.DuplicateMatch
import com.example.frogreader.data.PassagesFound
import com.example.frogreader.data.StagedImport
import com.example.frogreader.data.StorageBreakdown
import com.example.frogreader.data.StorageOptimizationOpportunity
import com.example.frogreader.data.StorageSnapshot
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.BookMetadata
import com.example.frogreader.data.model.GitHubUpdate
import com.example.frogreader.data.update.UpdateState
import com.example.frogreader.ui.components.FrogSnackbarHost
import com.example.frogreader.ui.components.MessageTone
import com.example.frogreader.ui.components.showMessage
import com.example.frogreader.ui.library.BookFileSheet
import com.example.frogreader.data.importing.ImportConflict
import com.example.frogreader.ui.library.ImportPreviewScreen
import com.example.frogreader.ui.library.ScanFolderScreen
import com.example.frogreader.ui.settings.StorageSettingsContent
import com.example.frogreader.ui.settings.StorageUiState
import com.example.frogreader.ui.settings.UpdateSettingsPage
import com.example.frogreader.ui.theme.FrogReaderTheme
import java.io.File
import org.robolectric.shadows.ShadowContentResolver

/** Pages the sample library cannot open by itself: import, folder scan and app update. */
@Composable
internal fun DockPagesDemo(theme: AppTheme, coverBytes: ByteArray?, page: Int) = FrogReaderTheme(theme) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        when (page) {
            0 -> ImportPreviewScreen(
                staged = remember {
                    StagedImport(File("dune.epub"), BookMetadata("Dune", "Frank Herbert", coverBytes), BookFormat.EPUB,
                        "Dune", "Frank Herbert", "demo", 2_400_000, coverBytes, duplicateOf = null)
                },
                onCancel = {}, onAdd = {},
            )
            4 -> ImportPreviewScreen(
                staged = remember {
                    val metadata = BookMetadata("Field Guide to Ponds", null, coverBytes, additionalMetadata = mapOf(
                        "Producer" to "Typesetter 8.0", "CreationDate" to "D:20260309210436Z")).apply { pdfPages = 248 }
                    StagedImport(File("ponds.pdf"), metadata, BookFormat.PDF, "Field Guide to Ponds", null, "ponds", 394_000, coverBytes, duplicateOf = null)
                },
                onCancel = {}, onAdd = {},
            )
            1 -> ScanFolderScreen(remember { SampleFolder.register() }, {}, {}, {})
            3 -> ScanFolderScreen(remember { SampleFolder.register("Reading Notes") }, {}, {}, {})
            else -> UpdateSettingsPage(
                state = UpdateState(installedVersion = "1.0", installedVersionCode = 1, initialized = true,
                    offer = GitHubUpdate(2, 2, 28, "v1.1", "- Faster start", 42_500_000, "", "", versionName = "v1.1")),
                onBack = {}, onCheck = {}, onAutoCheck = {}, onDownload = {}, onCancel = {}, onInstall = {},
                hasInstallPermissionOverride = true,
            )
        }
    }
}

/** The question about a picked file, which the sample library cannot reach through the system picker. */
@Composable
internal fun BookFileDemo(theme: AppTheme, book: Book, cover: File?, page: Int) = FrogReaderTheme(theme) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        val same = page == 0 || page == 3
        val title = if (page == 2) "Emma" else book.title
        val file = StagedImport(File("picked.epub"), BookMetadata(title, book.author, null), BookFormat.EPUB, title, book.author,
            "picked", 2_400_000, cover?.readBytes(), duplicateOf = null)
        BookFileSheet(ImportConflict(
            existing = book.copy(archived = page < 3), existingCover = cover, existingSizeBytes = 1_300_000, incoming = file,
            match = if (same) DuplicateMatch.SAME_FILE else DuplicateMatch.SAME_BOOK,
            found = when (page) {
                1 -> PassagesFound(book.quotes.size - 1, book.bookmarks.size)
                2 -> PassagesFound(0, 0)
                4 -> PassagesFound(book.quotes.size, book.bookmarks.size)
                else -> null
            },
            remaining = if (page == 4) 6 else 0,
        ), { _, _ -> }, mayAdd = page != 2)
    }
}

/** The Storage page with each kind of bottom message over it. */
@Composable
internal fun MessageDemo(theme: AppTheme, page: Int) = FrogReaderTheme(theme) {
    val host = remember(page) { SnackbarHostState() }
    val storage = StorageSnapshot(
        StorageBreakdown(booksBytes = 90_000_000, booksCount = 14, coversBytes = 4_000_000, coversCount = 14, databaseBytes = 2_000_000),
        if (page == 0) StorageOptimizationOpportunity() else StorageOptimizationOpportunity(oversizedCoverCount = 3, oversizedCoverBytes = 2_400_000),
    )
    LaunchedEffect(host) {
        when (page) {
            0 -> host.showMessage("Library optimized · Freed 2.1 MB", MessageTone.DONE, duration = SnackbarDuration.Indefinite)
            1 -> host.showMessage("“The Murder of Roger Ackroyd” removed from your reading log", MessageTone.REMOVED, "Undo", SnackbarDuration.Indefinite)
            else -> host.showMessage("Couldn't finish optimizing your library. Please try again.", MessageTone.PROBLEM, duration = SnackbarDuration.Indefinite)
        }
    }
    Box(Modifier.fillMaxSize()) {
        StorageSettingsContent(StorageUiState(storage), {}, {}, {}, {})
        FrogSnackbarHost(host, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp))
    }
}

/** Device folders for the folder scan: one with a few books, and an Obsidian vault. */
private class SampleFolder : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?) =
        MatrixCursor(projection ?: Columns).apply {
            val parent = uri.pathSegments.let { it.getOrNull(it.lastIndex - 1) }
            val names = when {
                uri.lastPathSegment != "children" -> listOf(uri.lastPathSegment.orEmpty())
                parent == "Books" -> Books
                parent == "Reading Notes" -> VaultFiles
                else -> emptyList()
            }
            names.forEachIndexed { index, name ->
                addRow(columnNames.map { column ->
                    when (column) {
                        Document.COLUMN_DOCUMENT_ID -> name
                        Document.COLUMN_DISPLAY_NAME -> name
                        Document.COLUMN_MIME_TYPE -> when {
                            name.startsWith(".") || '.' !in name -> Document.MIME_TYPE_DIR
                            name.endsWith(".md") -> "text/markdown"
                            name.endsWith(".pdf") -> "application/pdf"
                            else -> "application/epub+zip"
                        }
                        Document.COLUMN_SIZE -> 1_200_000L + index
                        else -> 1_700_000_000_000L
                    }
                })
            }
        }

    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0

    companion object {
        private const val Authority = "com.example.frogreader.samplefolder"
        private val Books = listOf("Solaris.epub", "Roadside Picnic.epub", "The Dispossessed.epub")
        private val VaultFiles = listOf(".obsidian", "Index.md", "On Reading Slowly.md", "Reading Plan.md", "Handout.pdf", "Solaris.epub", "Roadside Picnic.epub")
        private val Columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)

        fun register(name: String = "Books"): Uri {
            ShadowContentResolver.registerProviderInternal(Authority, SampleFolder())
            return DocumentsContract.buildTreeDocumentUri(Authority, name)
        }
    }
}
