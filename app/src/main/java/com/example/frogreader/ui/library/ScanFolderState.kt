package com.example.frogreader.ui.library

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.DuplicateMatch
import com.example.frogreader.data.FolderScanEvent
import com.example.frogreader.data.FolderScanner
import com.example.frogreader.data.ImportMode
import com.example.frogreader.data.ImportShelfDestination
import com.example.frogreader.data.RootMarkdownFolderSummary
import com.example.frogreader.data.StagedImport
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.MarkdownBundleOrigin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/** How far a batch has got, for the bar above the button. */
data class ScanImportProgress(
    val done: Int,
    val total: Int,
    val packingCollection: Boolean = false,
)

/** Whether the picked folder is imported as individual books/notes or packed as a Markdown collection. */
enum class ScanImportMode {
    SEPARATE_FILES,
    COLLECTION,
}

/**
 * Everything the scan screen knows, and everything it does.
 *
 * Held in a `remember` rather than a ViewModel, deliberately. The screen is a
 * full-screen dialog, and inside a dialog `LocalViewModelStoreOwner` resolves
 * to the activity — a ViewModel created there is never cleared, so its scan
 * would go on parsing files long after the screen was gone. Tied to the
 * composition instead, closing the screen cancels the scan, which is what
 * closing it means.
 *
 * State is Compose snapshot state, not flows: a resolved row is a single
 * element swap in [rows], and the runtime already coalesces those into one
 * recomposition per frame. A flow of whole lists would rebuild the list on
 * every one of two hundred files.
 */
@Stable
class ScanFolderState(
    private val repository: BookRepository,
    scope: CoroutineScope,
    private val cacheDir: File,
) {
    private val scope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))

    val rows = mutableStateListOf<ScanRow>()

    /** Phase A is still walking the tree. */
    var scanning by mutableStateOf(true)
        private set

    /** The folder became unreadable — a one-shot grant lost to process death. */
    var accessLost by mutableStateOf(false)
        private set

    var query by mutableStateOf("")

    var importing by mutableStateOf<ScanImportProgress?>(null)
        private set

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

    var collectionError by mutableStateOf<String?>(null)
        private set

    internal var shelfDestination by mutableStateOf<ImportShelfDestination?>(null)
        private set

    internal val shelfNameValid: Boolean
        get() = (shelfDestination as? ImportShelfDestination.New)?.name?.isNotBlank() ?: true

    /** Questions raised by the batch. Its own, so it cannot collide with the library's. */
    val conflicts = ConflictPrompt()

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

    val visibleRows: List<ScanRow>
        get() {
            val base = if (isCollectionModeActive) {
                rows.filter(::isCompanionBookInCollectionMode)
            } else {
                rows
            }
            return filterScanRows(base, query)
        }

    val companionBookRowsCount: Int
        get() = rows.count(::isCompanionBookInCollectionMode)

    val selectedCount: Int
        get() = if (isCollectionModeActive) {
            rows.count { it.selected && isCompanionBookInCollectionMode(it) }
        } else {
            rows.count { it.selected }
        }

    val totalSelectedToImport: Int
        get() = selectedCount + if (collectionWillBeAdded) 1 else 0

    val alreadyInLibraryCount: Int
        get() = rows.count { it.state == ScanRowState.IN_LIBRARY }

    val hasAnyContent: Boolean
        get() = rows.isNotEmpty() || rootIsObsidianVault || (rootSummary?.hasMarkdownNotes == true)

    private val coverDir = File(cacheDir, "scan-covers")
    private val resolveSemaphore = Semaphore(RESOLVE_WORKERS)
    private val queuedForResolve = HashSet<String>()
    private var started = false
    private var userChoseMode = false
    private var activeTreeUri: Uri? = null

    fun start(context: Context, treeUri: Uri) {
        if (started) return
        started = true
        activeTreeUri = treeUri
        coverDir.deleteRecursively()
        coverDir.mkdirs()

        scope.launch {
            try {
                FolderScanner.scanTree(context, treeUri).collect { event ->
                    when (event) {
                        is FolderScanEvent.RootVaultDetected -> {
                            rootIsObsidianVault = true
                            collectionExistingBookId = repository.findMarkdownBundleBySource(
                                treeUri,
                                event.rootDocumentId,
                            )?.id
                            if (!userChoseMode) {
                                importMode = ScanImportMode.COLLECTION
                                collectionSelected = true
                            }
                        }

                        is FolderScanEvent.NestedVaultFound -> {
                            val vault = event.vault
                            val existing = repository.findMarkdownBundleBySource(treeUri, vault.documentId)
                            rows += ScanRow(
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

                        is FolderScanEvent.BookFound -> {
                            val candidate = event.candidate
                            val row = ScanRow(
                                id = candidate.documentId,
                                uri = candidate.uri,
                                name = candidate.name,
                                format = candidate.format,
                                sizeBytes = candidate.sizeBytes,
                                lastModifiedMillis = candidate.lastModifiedMillis,
                                title = candidate.name.substringBeforeLast('.'),
                                kind = if (candidate.isMarkdownZip) ScanRowKind.MARKDOWN_ZIP else ScanRowKind.BOOK,
                                relativePath = candidate.relativePath,
                            )
                            rows += row
                            if (!isCollectionModeActive || isCompanionBookInCollectionMode(row)) {
                                scheduleResolve(row.id)
                            }
                        }

                        is FolderScanEvent.RootSummary -> {
                            rootSummary = event.summary
                            if (collectionExistingBookId == null && event.summary.hasMarkdownNotes) {
                                collectionExistingBookId = repository.findMarkdownBundleBySource(
                                    treeUri,
                                    event.summary.rootDocumentId,
                                )?.id
                            }
                            if (!userChoseMode && !rootIsObsidianVault &&
                                event.summary.hasMarkdownNotes && event.summary.nestedVaultCount == 0
                            ) {
                                val hasNonMarkdownBooks = rows.any {
                                    it.kind == ScanRowKind.BOOK &&
                                        it.format != BookFormat.MD &&
                                        it.format != BookFormat.TXT &&
                                        it.format != BookFormat.PDF
                                }
                                if (event.summary.noteCount >= 2 && !hasNonMarkdownBooks) {
                                    importMode = ScanImportMode.COLLECTION
                                    collectionSelected = true
                                }
                            }
                            enqueueEligiblePendingRows()
                        }
                    }
                }
            } catch (_: SecurityException) {
                accessLost = true
            } finally {
                scanning = false
            }
        }
    }

    fun chooseImportMode(mode: ScanImportMode) {
        if (importing != null) return
        userChoseMode = true
        importMode = mode
        collectionError = null
        enqueueEligiblePendingRows()
    }

    fun toggleCollectionSelected() {
        if (importing != null) return
        collectionSelected = !collectionSelected
        collectionError = null
    }

    fun chooseIncludePdfs(include: Boolean) {
        if (importing != null) return
        includePdfsInCollection = include
        if (include) {
            // Unselect any PDF rows that were ticked while PDFs were excluded.
            val updates = rows.mapIndexedNotNull { index, row ->
                if (row.format == BookFormat.PDF && row.selected) index to row.copy(selected = false) else null
            }
            updates.forEach { (index, row) -> rows[index] = row }
        } else {
            enqueueEligiblePendingRows()
        }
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

    private fun enqueueEligiblePendingRows() {
        val eligible = if (isCollectionModeActive) {
            rows.filter { it.state == ScanRowState.PENDING && isCompanionBookInCollectionMode(it) }
        } else {
            rows.filter { it.state == ScanRowState.PENDING }
        }
        eligible.forEach { scheduleResolve(it.id) }
    }

    private fun scheduleResolve(id: String) {
        if (!queuedForResolve.add(id)) return
        scope.launch {
            resolveSemaphore.withPermit {
                resolve(id)
            }
        }
    }

    private suspend fun resolve(id: String) {
        val row = rows.firstOrNull { it.id == id } ?: return
        if (row.kind == ScanRowKind.OBSIDIAN_VAULT) return
        val inspected = withContext(Dispatchers.IO) {
            runCatching { repository.inspectFile(row.uri) }.getOrNull()
        }
        if (inspected == null) {
            update(id) { it.copy(state = ScanRowState.FAILED, selected = false) }
            return
        }

        val cover = inspected.coverBytes?.let { bytes ->
            withContext(Dispatchers.IO) {
                runCatching {
                    File(coverDir, "${inspected.contentHash}.img").apply { writeBytes(bytes) }
                }.getOrNull()
            }
        }

        // A removed book is not in the library: its file can be picked like any other.
        val known = inspected.duplicateOf?.takeUnless { it.book.archived }
        update(id) {
            it.copy(
                title = inspected.title,
                author = inspected.author,
                cover = cover,
                state = if (known == null) {
                    ScanRowState.READY
                } else {
                    ScanRowState.IN_LIBRARY
                },
                match = known?.match,
                selected = it.selected,
            )
        }
    }

    private fun update(id: String, transform: (ScanRow) -> ScanRow) {
        val index = rows.indexOfFirst { it.id == id }
        if (index >= 0) rows[index] = transform(rows[index])
    }

    fun toggleSelected(id: String) {
        update(id) { if (it.selectable) it.copy(selected = !it.selected) else it }
    }

    /**
     * Ticks or unticks everything on screen — not what the search is hiding.
     */
    fun setAllSelected(selected: Boolean) {
        val visible = visibleRows.mapTo(HashSet()) { it.id }
        val updates = rows.mapIndexedNotNull { index, row ->
            if (row.id !in visible || !row.selectable) return@mapIndexedNotNull null
            if (row.selected == selected) null else index to row.copy(selected = selected)
        }
        updates.forEach { (index, row) -> rows[index] = row }
    }

    fun retry(id: String) {
        update(id) { it.copy(state = ScanRowState.PENDING) }
        queuedForResolve.remove(id)
        scheduleResolve(id)
    }

    fun answerConflict(choice: ConflictChoice, applyToRest: Boolean) {
        conflicts.answer(choice, applyToRest)
    }

    internal fun chooseShelf(destination: ImportShelfDestination?) {
        if (importing == null) shelfDestination = destination
    }

    /**
     * Adds the selected collection (if in Collection mode) and every ticked row, one at a time.
     */
    fun addSelected(onFinished: (added: Int, failed: Int) -> Unit) {
        if (importing != null) return
        val addCollection = collectionWillBeAdded
        val targets = if (isCollectionModeActive) {
            rows.filter { it.selected && isCompanionBookInCollectionMode(it) }
        } else {
            rows.filter { it.selected }
        }
        if (!addCollection && targets.isEmpty()) return
        if (targets.isNotEmpty() && !shelfNameValid) return

        val total = targets.size + if (addCollection) 1 else 0
        importing = ScanImportProgress(done = 0, total = total, packingCollection = addCollection)
        collectionError = null
        scope.launch {
            var added = 0
            var failed = 0
            var done = 0
            try {
                if (addCollection) {
                    try {
                        if (addRootCollection(remaining = targets.size)) {
                            added++
                            collectionSelected = false
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (e: Exception) {
                        failed++
                        collectionError = e.message ?: "Failed to pack folder."
                    }
                    done++
                }

                targets.forEachIndexed { index, row ->
                    val isVaultRow = row.kind == ScanRowKind.OBSIDIAN_VAULT
                    importing = ScanImportProgress(
                        done = done + index,
                        total = total,
                        packingCollection = isVaultRow,
                    )
                    try {
                        val remaining = targets.size - index - 1
                        val ok = if (isVaultRow) {
                            addNestedVault(row, remaining = remaining)
                        } else {
                            addOne(row, remaining = remaining)
                        }
                        if (ok) {
                            added++
                            update(row.id) {
                                it.copy(
                                    state = ScanRowState.IN_LIBRARY,
                                    match = DuplicateMatch.SAME_FILE,
                                    selected = false,
                                )
                            }
                        } else {
                            update(row.id) { it.copy(selected = false) }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        failed++
                        update(row.id) { it.copy(state = ScanRowState.FAILED, selected = false) }
                    }
                }
            } finally {
                importing = null
                conflicts.reset()
            }
            currentCoroutineContext().ensureActive()
            onFinished(added, failed)
        }
    }

    private suspend fun addRootCollection(remaining: Int): Boolean {
        val treeUri = activeTreeUri ?: return false
        val summary = rootSummary ?: return false
        var stagedFile: StagedImport? = null
        try {
            val stagedFolder = repository.stageMarkdownFolder(
                treeUri = treeUri,
                folderDocId = summary.rootDocumentId,
                folderName = summary.folderName,
                origin = rootCollectionOrigin,
                includePdfs = includePdfsInCollection,
            )
            val staged = stagedFolder.staged.also { stagedFile = it }
            val duplicate = staged.duplicateOf
            val mode = when {
                duplicate == null -> ImportMode.New
                collectionExistingBookId != null && duplicate.book.id == collectionExistingBookId ->
                    ImportMode.Replace(duplicate.book.id)
                else -> when (conflicts.ask(repository.conflictFor(staged, duplicate, remaining))) {
                    ConflictChoice.CANCEL -> null
                    ConflictChoice.CLONE -> ImportMode.Clone
                    ConflictChoice.REPLACE -> ImportMode.Replace(duplicate.book.id)
                }
            } ?: return false

            val committed = repository.commitImport(staged, mode)
            stagedFile = null
            repository.rememberFolderGrantForBundle(treeUri)
            collectionExistingBookId = committed.id
            return true
        } finally {
            stagedFile?.let { withContext(NonCancellable) { repository.discardImport(it) } }
        }
    }

    private suspend fun addNestedVault(row: ScanRow, remaining: Int): Boolean {
        val treeUri = activeTreeUri ?: return false
        val vaultDocId = row.vaultDocumentId ?: return false
        var stagedFile: StagedImport? = null
        try {
            val stagedFolder = repository.stageMarkdownFolder(
                treeUri = treeUri,
                folderDocId = vaultDocId,
                folderName = row.title,
                origin = MarkdownBundleOrigin.VAULT,
                includePdfs = true,
            )
            val staged = stagedFolder.staged.also { stagedFile = it }
            val duplicate = staged.duplicateOf
            val destination = shelfDestination
            val mode = when {
                duplicate == null -> ImportMode.New
                row.existingBookId != null && duplicate.book.id == row.existingBookId ->
                    ImportMode.Replace(duplicate.book.id)
                else -> when (conflicts.ask(repository.conflictFor(staged, duplicate, remaining))) {
                    ConflictChoice.CANCEL -> null
                    ConflictChoice.CLONE -> ImportMode.Clone
                    ConflictChoice.REPLACE -> ImportMode.Replace(duplicate.book.id)
                }
            } ?: return false

            val committed = if (destination == null) {
                repository.commitImport(staged, mode)
            } else {
                shelfDestination = repository.commitImportToShelf(staged, mode, destination)
                null
            }
            stagedFile = null
            repository.rememberFolderGrantForBundle(treeUri)
            if (committed != null) {
                update(row.id) { it.copy(existingBookId = committed.id) }
            }
            return true
        } finally {
            stagedFile?.let { withContext(NonCancellable) { repository.discardImport(it) } }
        }
    }

    /** True when the book was imported or its existing record was placed on the shelf. */
    private suspend fun addOne(row: ScanRow, remaining: Int): Boolean {
        var stagedFile: StagedImport? = null
        try {
            val staged = withContext(Dispatchers.IO) {
                repository.stageImport(row.uri).also { stagedFile = it }
            }
            val duplicate = staged.duplicateOf
            val destination = shelfDestination
            val returns = duplicate?.book?.archived == true && duplicate.match == DuplicateMatch.SAME_FILE
            if (destination != null && !returns && duplicate?.match == DuplicateMatch.SAME_FILE) {
                repository.putIdenticalImportOnShelf(staged, destination)?.let {
                    shelfDestination = it
                    return true
                }
            }
            val mode = when {
                duplicate == null -> ImportMode.New
                returns -> ImportMode.Replace(duplicate.book.id)
                else -> when (conflicts.ask(repository.conflictFor(staged, duplicate, remaining))) {
                    ConflictChoice.CANCEL -> null
                    ConflictChoice.CLONE -> ImportMode.Clone
                    ConflictChoice.REPLACE -> ImportMode.Replace(duplicate.book.id)
                }
            } ?: return false

            if (destination == null) {
                repository.commitImport(staged, mode)
            } else {
                shelfDestination = repository.commitImportToShelf(staged, mode, destination)
            }
            stagedFile = null
            return true
        } finally {
            stagedFile?.let { withContext(NonCancellable) { repository.discardImport(it) } }
        }
    }

    /** Called when the screen goes away: the cached cover art has no other owner. */
    fun dispose() {
        scope.cancel()
        conflicts.reset()
        coverDir.deleteRecursively()
    }

    private companion object {
        const val RESOLVE_WORKERS = 3
    }
}
