package com.example.frogreader.ui.library

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.ContentHash
import com.example.frogreader.data.DuplicateMatch
import com.example.frogreader.data.FolderScanEvent
import com.example.frogreader.data.FolderScanner
import com.example.frogreader.data.ImportShelfDestination
import com.example.frogreader.data.InspectedFile
import com.example.frogreader.data.RootMarkdownFolderSummary
import com.example.frogreader.data.ScanCandidate
import com.example.frogreader.data.ScanVaultCandidate
import com.example.frogreader.data.importing.ImportItem
import com.example.frogreader.data.importing.ImportSource
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.MarkdownBundleOrigin
import com.example.frogreader.data.parser.BookParsers
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Whether the picked folder is imported as individual books/notes or packed as a Markdown collection. */
enum class ScanImportMode {
    SEPARATE_FILES,
    COLLECTION,
}

/**
 * Keeps the open scan through a rotation. The activity owns it, so the page has to [close] it when it really
 * goes away: otherwise the scan would go on reading files for a page nobody sees.
 */
class ScanFolderHolder : ViewModel() {
    private var open: Pair<Uri, ScanFolderState>? = null

    fun stateFor(treeUri: Uri, context: Context, repository: BookRepository): ScanFolderState {
        open?.takeIf { it.first == treeUri }?.let { return it.second }
        close()
        return ScanFolderState(repository, viewModelScope, context.cacheDir).also {
            open = treeUri to it
            it.start(context.applicationContext, treeUri)
        }
    }

    fun close() {
        open?.second?.dispose()
        open = null
    }

    override fun onCleared() = close()
}

/**
 * What was found in a picked folder, and what of it is ticked. Adding is not done here: the ticked rows go to
 * the import queue and the page closes.
 *
 * Everything runs on the main thread except the reading itself. Rows are only ever appended, so a row keeps its
 * place in [rows]; what the page shows is sorted into [newRows] and [knownRows].
 */
@Stable
class ScanFolderState(
    private val repository: BookRepository,
    scope: CoroutineScope,
    cacheDir: File,
) {
    private val scope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))

    private val found = mutableStateListOf<ScanRow>()
    private val placeOf = HashMap<String, Int>()
    val rows: List<ScanRow> get() = found

    /** Still walking the tree. */
    var scanning by mutableStateOf(true)
        private set

    /** The folder became unreadable: deleted, on a card that was taken out, or no longer ours to read. */
    var accessLost by mutableStateOf(false)
        private set

    var query by mutableStateOf("")

    var rootSummary by mutableStateOf<RootMarkdownFolderSummary?>(null)
        private set

    var rootIsObsidianVault by mutableStateOf(false)
        private set

    var importMode by mutableStateOf(ScanImportMode.SEPARATE_FILES)
        private set

    var collectionSelected by mutableStateOf(true)
        private set

    var includePdfsInCollection by mutableStateOf(true)
        private set

    var collectionExistingBookId by mutableStateOf<String?>(null)
        private set

    internal var shelfDestination by mutableStateOf<ImportShelfDestination?>(null)
        private set

    /** Rows moved down to "Already in your library". Once something is ticked no row moves any more. */
    private var filedAsKnown by mutableStateOf(emptySet<String>())
    private var ticked by mutableStateOf(false)

    /** Ticked by "Select all" before anyone knew whether the library has them. */
    private val tickedUnread = HashSet<String>()

    internal val shelfNameValid: Boolean
        get() = (shelfDestination as? ImportShelfDestination.New)?.name?.isNotBlank() ?: true

    val canOfferCollectionMode: Boolean
        get() = rootIsObsidianVault ||
            (rootSummary?.let { it.hasMarkdownNotes && it.nestedVaultCount == 0 } == true)

    val isCollectionModeActive: Boolean
        get() = canOfferCollectionMode && importMode == ScanImportMode.COLLECTION

    val rootCollectionOrigin: MarkdownBundleOrigin
        get() = if (rootIsObsidianVault) MarkdownBundleOrigin.VAULT else MarkdownBundleOrigin.BUNDLE

    val collectionWillBeAdded: Boolean
        get() = isCollectionModeActive && collectionSelected &&
            (rootSummary?.hasMarkdownNotes == true)

    /** The rows of the chosen mode, before the search. */
    private val offered: List<ScanRow> by derivedStateOf {
        if (isCollectionModeActive) found.filter(::isCompanionBookInCollectionMode) else found.toList()
    }
    private val matching: List<ScanRow> by derivedStateOf { filterScanRows(offered, query) }
    val newRows: List<ScanRow> by derivedStateOf { matching.filter { it.id !in filedAsKnown } }
    val knownRows: List<ScanRow> by derivedStateOf { matching.filter { it.id in filedAsKnown } }

    val offeredCount: Int by derivedStateOf { offered.size }
    val selectedCount: Int by derivedStateOf { offered.count { it.selected } }
    val totalSelectedToImport: Int get() = selectedCount + if (collectionWillBeAdded) 1 else 0
    val alreadyInLibraryCount: Int by derivedStateOf { found.count { it.state == ScanRowState.IN_LIBRARY } }

    /** What "Select all" is about: the books on screen that the library does not have. */
    private val selectableNew: List<ScanRow> by derivedStateOf {
        newRows.filter { it.selectable && it.state != ScanRowState.IN_LIBRARY }
    }
    val canSelectAll: Boolean by derivedStateOf { selectableNew.isNotEmpty() }
    val allNewSelected: Boolean by derivedStateOf { selectableNew.isNotEmpty() && selectableNew.all { it.selected } }

    val hasAnyContent: Boolean by derivedStateOf {
        found.isNotEmpty() || rootIsObsidianVault || rootSummary?.hasMarkdownNotes == true
    }

    /** Its own, so throwing it away never touches the pictures of the next scan. */
    private val covers = File(File(cacheDir, COVERS), UUID.randomUUID().toString())
    private val unread = LinkedHashSet<String>()
    private val beingRead = HashSet<String>()
    private var onScreen: List<String> = emptyList()
    private var readers = 0
    private var started = false
    private var userChoseMode = false
    private var activeTreeUri: Uri? = null

    fun start(context: Context, treeUri: Uri) {
        if (started) return
        started = true
        activeTreeUri = treeUri
        scope.launch {
            withContext(Dispatchers.IO) {
                covers.parentFile?.listFiles()?.forEach { if (it != covers) it.deleteRecursively() }
                covers.mkdirs()
            }
            try {
                FolderScanner.scanTree(context, treeUri).collect { onFound(treeUri, it) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A provider may answer with any exception. The page says so and offers another folder.
                accessLost = true
            } finally {
                scanning = false
            }
        }
    }

    private fun onFound(treeUri: Uri, event: FolderScanEvent) {
        when (event) {
            is FolderScanEvent.RootVaultDetected -> {
                rootIsObsidianVault = true
                collectionExistingBookId = repository.findMarkdownBundleBySource(treeUri, event.rootDocumentId)?.id
                if (!userChoseMode) importMode = ScanImportMode.COLLECTION
            }

            is FolderScanEvent.NestedVaultFound -> append(listOf(rowFor(treeUri, event.vault)))
            is FolderScanEvent.BooksFound -> append(event.candidates.map(::rowFor))
            is FolderScanEvent.RootSummary -> {
                rootSummary = event.summary
                if (collectionExistingBookId == null && event.summary.hasMarkdownNotes) {
                    collectionExistingBookId =
                        repository.findMarkdownBundleBySource(treeUri, event.summary.rootDocumentId)?.id
                }
                if (!userChoseMode && !rootIsObsidianVault && event.summary.noteCount >= 2 &&
                    event.summary.nestedVaultCount == 0 && found.none(::isBookOfItsOwn)
                ) importMode = ScanImportMode.COLLECTION
                readRowsOfThisMode()
            }
        }
    }

    private fun isBookOfItsOwn(row: ScanRow) = row.kind == ScanRowKind.BOOK &&
        row.format != BookFormat.MD && row.format != BookFormat.TXT && row.format != BookFormat.PDF

    private fun rowFor(candidate: ScanCandidate) = ScanRow(
        id = candidate.documentId,
        uri = candidate.uri,
        name = candidate.name,
        format = candidate.format,
        sizeBytes = candidate.sizeBytes,
        lastModifiedMillis = candidate.lastModifiedMillis,
        title = BookParsers.titleFromFileName(candidate.name),
        kind = if (candidate.isMarkdownZip) ScanRowKind.MARKDOWN_ZIP else ScanRowKind.BOOK,
        relativePath = candidate.relativePath,
    )

    private fun rowFor(treeUri: Uri, vault: ScanVaultCandidate): ScanRow {
        val existing = repository.findMarkdownBundleBySource(treeUri, vault.documentId)
        return ScanRow(
            id = "vault:${vault.documentId}",
            uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, vault.documentId),
            name = vault.name,
            format = BookFormat.MD,
            sizeBytes = vault.totalBytes,
            lastModifiedMillis = 0L,
            title = vault.name,
            state = if (existing != null) ScanRowState.IN_LIBRARY else ScanRowState.READY,
            match = if (existing != null) DuplicateMatch.SAME_BOOK else null,
            kind = ScanRowKind.OBSIDIAN_VAULT,
            relativePath = vault.relativePath,
            vaultDocumentId = vault.documentId,
            noteCount = vault.noteCount,
            attachmentCount = vault.totalAttachmentCount,
            pdfCount = vault.pdfCount,
            oversizedCount = vault.oversizedCount,
            existingBookId = existing?.id,
        )
    }

    internal fun append(more: List<ScanRow>) {
        // A provider may list the same document twice.
        val fresh = more.distinctBy { it.id }.filter { it.id !in placeOf }
        fresh.forEachIndexed { index, row -> placeOf[row.id] = found.size + index }
        found += fresh
        fresh.forEach { if (it.state == ScanRowState.IN_LIBRARY) fileAsKnown(it.id) }
        readRowsOfThisMode()
    }

    fun chooseImportMode(mode: ScanImportMode) {
        userChoseMode = true
        importMode = mode
        readRowsOfThisMode()
    }

    fun toggleCollectionSelected() {
        collectionSelected = !collectionSelected
    }

    fun chooseIncludePdfs(include: Boolean) {
        includePdfsInCollection = include
        // PDFs that come with the notes cannot be ticked as books of their own.
        if (include) found.forEach { row ->
            if (row.format == BookFormat.PDF && row.selected) update(row.id) { it.copy(selected = false) }
        }
        readRowsOfThisMode()
    }

    private fun isCompanionBookInCollectionMode(row: ScanRow): Boolean = when (row.kind) {
        ScanRowKind.OBSIDIAN_VAULT -> false
        ScanRowKind.MARKDOWN_ZIP -> true
        ScanRowKind.BOOK -> when (row.format) {
            BookFormat.EPUB, BookFormat.FB2, BookFormat.MOBI -> true
            BookFormat.PDF -> !includePdfsInCollection
            BookFormat.MD, BookFormat.TXT -> false
        }
    }

    // --------------------------------------------------------- reading files

    /** What the user is looking at is read before the rest of the folder. */
    fun lookingAt(ids: List<String>) {
        onScreen = ids
    }

    private fun readRowsOfThisMode() {
        found.forEach { row ->
            if (row.state == ScanRowState.PENDING && row.id !in beingRead &&
                (!isCollectionModeActive || isCompanionBookInCollectionMode(row))
            ) unread += row.id
        }
        repeat(minOf(READERS - readers, unread.size)) {
            readers++
            scope.launch {
                try {
                    while (true) read(nextUnread() ?: break)
                } finally {
                    readers--
                }
            }
        }
    }

    private fun nextUnread(): String? =
        (onScreen.firstOrNull { it in unread } ?: unread.firstOrNull())?.also { unread -= it }

    private suspend fun read(id: String) {
        val row = found.getOrNull(placeOf[id] ?: return) ?: return
        beingRead += id
        try {
            val result = withContext(Dispatchers.IO) {
                try {
                    val file = repository.inspectFile(row.uri)
                    file to file.coverBytes?.let { bytes ->
                        runCatching {
                            File(covers, "${ContentHash.of(id.byteInputStream())}.img").apply { writeBytes(bytes) }
                        }.getOrNull()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                } catch (_: OutOfMemoryError) {
                    null
                } catch (_: StackOverflowError) {
                    null
                }
            }
            if (result == null) {
                tickedUnread -= id
                update(id) { it.copy(state = ScanRowState.FAILED, selected = false) }
            } else {
                show(id, result.first, result.second)
            }
        } finally {
            beingRead -= id
        }
    }

    private fun show(id: String, file: InspectedFile, cover: File?) {
        // A removed book is not in the library: its file can be picked like any other.
        val known = file.duplicateOf?.takeUnless { it.book.archived }
        val bulk = tickedUnread.remove(id)
        update(id) {
            it.copy(
                title = file.title,
                author = file.author,
                cover = cover,
                state = if (known == null) ScanRowState.READY else ScanRowState.IN_LIBRARY,
                match = known?.match,
                selected = it.selected && !(bulk && known != null),
            )
        }
        if (known != null) fileAsKnown(id)
    }

    private fun fileAsKnown(id: String) {
        if (!ticked) filedAsKnown = filedAsKnown + id
    }

    private fun update(id: String, transform: (ScanRow) -> ScanRow) {
        val index = placeOf[id] ?: return
        found[index] = transform(found[index])
    }

    // -------------------------------------------------------------- choosing

    fun toggleSelected(id: String) {
        ticked = true
        tickedUnread -= id
        update(id) { if (it.selectable) it.copy(selected = !it.selected) else it }
    }

    /** Ticks what is new and on screen: neither what the search is hiding, nor what the library has. */
    fun setAllSelected(selected: Boolean) {
        ticked = true
        val rows = if (selected) selectableNew else newRows.filter { it.selected }
        rows.forEach { row ->
            if (row.selected == selected) return@forEach
            if (selected && row.state == ScanRowState.PENDING) tickedUnread += row.id else tickedUnread -= row.id
            update(row.id) { it.copy(selected = selected) }
        }
    }

    fun retry(id: String) {
        update(id) { it.copy(state = ScanRowState.PENDING) }
        readRowsOfThisMode()
    }

    internal fun chooseShelf(destination: ImportShelfDestination?) {
        shelfDestination = destination
    }

    /** Everything ticked, in the order of the page, for the import queue. */
    internal fun chosen(): List<ImportItem> = buildList {
        val treeUri = activeTreeUri
        val summary = rootSummary
        if (collectionWillBeAdded && treeUri != null && summary != null) {
            add(ImportItem(
                ImportSource.Folder(
                    treeUri = treeUri,
                    documentId = summary.rootDocumentId,
                    title = summary.folderName,
                    origin = rootCollectionOrigin,
                    includePdfs = includePdfsInCollection,
                    updates = collectionExistingBookId,
                    shelved = false,
                ),
                name = summary.folderName,
            ))
        }
        offered.forEach { row ->
            if (!row.selected) return@forEach
            val vault = row.vaultDocumentId
            add(
                if (vault != null && treeUri != null) ImportItem(
                    ImportSource.Folder(treeUri, vault, row.title, MarkdownBundleOrigin.VAULT, includePdfs = true, updates = row.existingBookId),
                    name = row.title,
                ) else ImportItem(ImportSource.File(row.uri), name = row.title, onlyIfNew = row.id in tickedUnread),
            )
        }
    }

    /** The cached cover art has no other owner. */
    fun dispose() {
        scope.cancel()
        Dispatchers.IO.asExecutor().execute { covers.deleteRecursively() }
    }

    private companion object {
        const val READERS = 3
        const val COVERS = "scan-covers"
    }
}
