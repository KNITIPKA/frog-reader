package com.example.frogreader.data

import androidx.core.content.edit
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.parser.MarkdownBundleArchive
import com.example.frogreader.data.parser.MarkdownFolderPacker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.util.Locale

/** A book file found in a picked folder, before anything has been parsed. */
data class ScanCandidate(
    val documentId: String,
    val uri: Uri,
    val name: String,
    val format: BookFormat,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val relativePath: String = name,
    val isMarkdownZip: Boolean = name.endsWith(".mdzip", ignoreCase = true),
)

/** An Obsidian vault subfolder (containing `.obsidian/`) discovered during a folder scan. */
data class ScanVaultCandidate(
    val documentId: String,
    val name: String,
    val relativePath: String,
    val noteCount: Int,
    val pdfCount: Int,
    val otherAttachmentCount: Int,
    val oversizedCount: Int,
    val totalBytes: Long,
) {
    val totalAttachmentCount: Int get() = pdfCount + otherAttachmentCount
}

/** Summary of Markdown content inside the root folder chosen by the user. */
data class RootMarkdownFolderSummary(
    val rootDocumentId: String,
    val folderName: String,
    val isObsidianVault: Boolean,
    val noteCount: Int,
    val pdfCount: Int,
    val otherAttachmentCount: Int,
    val oversizedCount: Int,
    val totalBytes: Long,
    val totalBytesWithoutPdfs: Long,
    val nestedVaultCount: Int,
) {
    val hasMarkdownNotes: Boolean get() = noteCount > 0
    val totalAttachmentCount: Int get() = pdfCount + otherAttachmentCount
}

/** Streaming events emitted by [FolderScanner.scanTree]. */
sealed interface FolderScanEvent {
    data class RootVaultDetected(val rootDocumentId: String, val folderName: String) : FolderScanEvent
    data class BookFound(val candidate: ScanCandidate, val insideNestedVault: Boolean = false) : FolderScanEvent
    data class NestedVaultFound(val vault: ScanVaultCandidate) : FolderScanEvent
    data class RootSummary(val summary: RootMarkdownFolderSummary) : FolderScanEvent
}

/**
 * Walks a folder the user picked, looking for books.
 *
 * Only a folder the user picked. The previous version also queried MediaStore
 * and walked the public Downloads and Documents directories, which needed
 * READ_EXTERNAL_STORAGE — a permission the app declared and never once
 * requested. On Android 8 to 12 those paths returned nothing and swallowed the
 * failure; on 13 and up scoped storage made them meaningless. It looked like a
 * feature and was dead code.
 *
 * The walk is deliberately split in two. Finding files is a directory listing
 * and takes milliseconds; working out a book's title, author and cover means
 * copying it out of the provider and parsing it, which takes about a second
 * each. Emitting the first as it goes lets the list appear at once and fill
 * itself in, instead of showing a spinner until every book on the device has
 * been parsed — which is what the old scan did, every time it was opened.
 */
object FolderScanner {

    /**
     * How deep to look. Book folders nest by author and series, rarely past
     * three or four; the cap is what stops a pathological tree (or a provider
     * that reports a cycle) from walking forever.
     */
    const val MAX_DEPTH = 8

    /** The folder's own name, or null when the provider will not say. */
    fun folderName(treeUri: Uri): String? = runCatching {
        DocumentsContract.getTreeDocumentId(treeUri)
            .substringAfterLast(':')
            .substringAfterLast('/')
            .trim()
            .takeIf { it.isNotBlank() }
    }.getOrNull()

    /**
     * Every supported book under [treeUri], emitted as it is found.
     *
     * Breadth-first, so the books sitting directly in the folder the user
     * picked appear before anything buried in subfolders — which is the order
     * they are most likely to want.
     */
    fun enumerate(
        context: Context,
        treeUri: Uri,
        maxDepth: Int = MAX_DEPTH,
    ): Flow<ScanCandidate> = flow {
        val root = DocumentsContract.getTreeDocumentId(treeUri)
        val queue = ArrayDeque<Pair<String, Int>>()
        // A tree can contain a shortcut back to a folder already visited, and
        // some providers report one. Without this the walk never ends.
        val seen = HashSet<String>()
        queue += root to 0
        seen += root

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

        while (queue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (documentId, depth) = queue.removeFirst()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)

            // Each directory's cursor is drained and closed before descending,
            // so a deep tree never holds more than one open at a time.
            val found = ArrayList<ScanCandidate>()
            val subdirectories = ArrayList<String>()
            context.contentResolver.query(children, projection, null, null, null)?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                val dateColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    val childId = cursor.getString(idColumn) ?: continue
                    val name = cursor.getString(nameColumn) ?: continue
                    if (name.startsWith('.')) continue

                    if (cursor.getString(mimeColumn) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        // The missing piece in the old scan: without asking for
                        // the MIME type there was no way to tell a folder from a
                        // file, so it never descended at all.
                        if (depth < maxDepth && seen.add(childId)) subdirectories += childId
                        continue
                    }

                    val format = inferFormat(name) ?: continue
                    found += ScanCandidate(
                        documentId = childId,
                        uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId),
                        name = name,
                        format = format,
                        sizeBytes = cursor.getLong(sizeColumn),
                        lastModifiedMillis = cursor.getLong(dateColumn),
                    )
                }
            }

            found.forEach { emit(it) }
            subdirectories.forEach { queue += it to depth + 1 }
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Walks [treeUri] while detecting:
     * - Whether the picked root itself is an Obsidian vault (contains `.obsidian/`).
     * - Any nested Obsidian vault subfolders (emitted as single [FolderScanEvent.NestedVaultFound]
     *   items instead of scattering hundreds of individual `.md` rows).
     * - All book files (`.epub`, `.fb2`, `.mobi`, `.pdf`, `.txt`, `.md`, `.mdzip`).
     * - A [FolderScanEvent.RootSummary] enabling instant switching between Vault / MD Bundle /
     *   individual files without re-walking SAF.
     */
    fun scanTree(
        context: Context,
        treeUri: Uri,
        maxDepth: Int = MAX_DEPTH,
    ): Flow<FolderScanEvent> = flow {
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootName = folderName(treeUri).orEmpty()
        val queue = ArrayDeque<Triple<String, String, Int>>()
        val seen = HashSet<String>()
        queue += Triple(rootId, "", 0)
        seen += rootId

        var rootIsVault = false
        var rootNoteCount = 0
        var rootPdfCount = 0
        var rootOtherAttachmentCount = 0
        var rootOversizedCount = 0
        var rootTotalBytes = 0L
        var rootPdfBytes = 0L
        var nestedVaultCount = 0

        while (queue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (documentId, relPrefix, depth) = queue.removeFirst()
            val rawEntries = listDirectory(context, treeUri, documentId, requireReadable = depth == 0)
            val hasObsidianMarker = rawEntries.any { it.isDir && it.name == OBSIDIAN_DIR_NAME }

            if (depth == 0 && hasObsidianMarker) {
                rootIsVault = true
                emit(FolderScanEvent.RootVaultDetected(rootId, rootName))
            } else if (depth > 0 && !rootIsVault && hasObsidianMarker) {
                val folderTitle = relPrefix.substringAfterLast('/')
                val (vault, nestedBooks) = scanNestedVaultSubtree(
                    context = context,
                    treeUri = treeUri,
                    vaultDocId = documentId,
                    vaultName = folderTitle,
                    vaultRelPath = relPrefix,
                    initialEntries = rawEntries,
                    seen = seen,
                )
                if (vault.noteCount > 0) {
                    nestedVaultCount++
                    emit(FolderScanEvent.NestedVaultFound(vault))
                }
                nestedBooks.forEach { emit(FolderScanEvent.BookFound(it, insideNestedVault = true)) }
                continue
            }

            val foundBooks = ArrayList<ScanCandidate>()
            val subdirectories = ArrayList<Triple<String, String, Int>>()

            for (entry in rawEntries) {
                val relPath = if (relPrefix.isEmpty()) entry.name else "$relPrefix/${entry.name}"
                if (entry.isDir) {
                    if (MarkdownFolderPacker.isIgnoredDirectoryName(entry.name)) continue
                    if (depth < maxDepth && seen.add(entry.documentId)) {
                        subdirectories += Triple(entry.documentId, relPath, depth + 1)
                    }
                    continue
                }

                if (entry.name.startsWith('.')) continue

                val isNote = MarkdownBundleArchive.isNote(entry.name)
                val isPdf = MarkdownFolderPacker.isPdfFile(entry.name)
                val isExcludedBook = MarkdownFolderPacker.isExcludedBookFile(entry.name)

                if (isNote) {
                    if (entry.sizeBytes > MarkdownBundleArchive.MAX_NOTE_BYTES) {
                        rootOversizedCount++
                    } else {
                        rootNoteCount++
                        rootTotalBytes += entry.sizeBytes
                    }
                } else if (isPdf) {
                    if (entry.sizeBytes > MarkdownBundleArchive.MAX_ENTRY_BYTES) {
                        rootOversizedCount++
                    } else {
                        rootPdfCount++
                        rootTotalBytes += entry.sizeBytes
                        rootPdfBytes += entry.sizeBytes
                    }
                } else if (!isExcludedBook) {
                    if (entry.sizeBytes > MarkdownBundleArchive.MAX_ENTRY_BYTES) {
                        rootOversizedCount++
                    } else {
                        rootOtherAttachmentCount++
                        rootTotalBytes += entry.sizeBytes
                    }
                }

                val format = inferFormat(entry.name) ?: continue
                foundBooks += ScanCandidate(
                    documentId = entry.documentId,
                    uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId),
                    name = entry.name,
                    format = format,
                    sizeBytes = entry.sizeBytes,
                    lastModifiedMillis = entry.lastModifiedMillis,
                    relativePath = relPath,
                    isMarkdownZip = entry.name.endsWith(".mdzip", ignoreCase = true),
                )
            }

            foundBooks.forEach { emit(FolderScanEvent.BookFound(it, insideNestedVault = false)) }
            subdirectories.forEach { queue += it }
        }

        emit(
            FolderScanEvent.RootSummary(
                RootMarkdownFolderSummary(
                    rootDocumentId = rootId,
                    folderName = rootName,
                    isObsidianVault = rootIsVault,
                    noteCount = rootNoteCount,
                    pdfCount = rootPdfCount,
                    otherAttachmentCount = rootOtherAttachmentCount,
                    oversizedCount = rootOversizedCount,
                    totalBytes = rootTotalBytes,
                    totalBytesWithoutPdfs = (rootTotalBytes - rootPdfBytes).coerceAtLeast(0L),
                    nestedVaultCount = nestedVaultCount,
                ),
            ),
        )
    }.flowOn(Dispatchers.IO)

    private data class RawDirEntry(
        val documentId: String,
        val name: String,
        val isDir: Boolean,
        val sizeBytes: Long,
        val lastModifiedMillis: Long,
    )

    private suspend fun listDirectory(
        context: Context,
        treeUri: Uri,
        documentId: String,
        requireReadable: Boolean = false,
    ): List<RawDirEntry> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val result = ArrayList<RawDirEntry>()
        val cursor = context.contentResolver.query(children, projection, null, null, null)
            ?: if (requireReadable) throw SecurityException("Cannot read selected folder.") else return emptyList()
        cursor.use { c ->
            val idColumn = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameColumn = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeColumn = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeColumn = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
            val dateColumn = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            while (c.moveToNext()) {
                currentCoroutineContext().ensureActive()
                val childId = c.getString(idColumn) ?: continue
                val name = c.getString(nameColumn) ?: continue
                val isDir = c.getString(mimeColumn) == DocumentsContract.Document.MIME_TYPE_DIR
                result += RawDirEntry(
                    documentId = childId,
                    name = name,
                    isDir = isDir,
                    sizeBytes = c.getLong(sizeColumn).coerceAtLeast(0L),
                    lastModifiedMillis = c.getLong(dateColumn),
                )
            }
        }
        return result
    }

    private suspend fun scanNestedVaultSubtree(
        context: Context,
        treeUri: Uri,
        vaultDocId: String,
        vaultName: String,
        vaultRelPath: String,
        initialEntries: List<RawDirEntry>,
        seen: HashSet<String>,
    ): Pair<ScanVaultCandidate, List<ScanCandidate>> {
        var noteCount = 0
        var pdfCount = 0
        var otherCount = 0
        var oversizedCount = 0
        var totalBytes = 0L
        val nestedBooks = ArrayList<ScanCandidate>()

        val queue = ArrayDeque<Triple<String, String, Int>>()
        var currentEntries: List<RawDirEntry>? = initialEntries
        queue += Triple(vaultDocId, vaultRelPath, 0)

        while (queue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (docId, relPrefix, depth) = queue.removeFirst()
            val entries = currentEntries?.also { currentEntries = null }
                ?: listDirectory(context, treeUri, docId)
            for (entry in entries) {
                val rel = if (relPrefix.isEmpty()) entry.name else "$relPrefix/${entry.name}"
                if (entry.isDir) {
                    if (MarkdownFolderPacker.isIgnoredDirectoryName(entry.name)) continue
                    if (depth < MarkdownFolderPacker.MAX_WALK_DEPTH && seen.add(entry.documentId)) {
                        queue += Triple(entry.documentId, rel, depth + 1)
                    }
                    continue
                }
                if (entry.name.startsWith('.')) continue

                val isNote = MarkdownBundleArchive.isNote(entry.name)
                val isPdf = MarkdownFolderPacker.isPdfFile(entry.name)
                val isExcludedBook = MarkdownFolderPacker.isExcludedBookFile(entry.name)

                if (isNote) {
                    if (entry.sizeBytes > MarkdownBundleArchive.MAX_NOTE_BYTES) {
                        oversizedCount++
                    } else {
                        noteCount++
                        totalBytes += entry.sizeBytes
                    }
                } else if (isPdf) {
                    if (entry.sizeBytes > MarkdownBundleArchive.MAX_ENTRY_BYTES) {
                        oversizedCount++
                    } else {
                        pdfCount++
                        totalBytes += entry.sizeBytes
                    }
                } else if (isExcludedBook) {
                    val format = inferFormat(entry.name)
                    if (format != null) {
                        nestedBooks += ScanCandidate(
                            documentId = entry.documentId,
                            uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId),
                            name = entry.name,
                            format = format,
                            sizeBytes = entry.sizeBytes,
                            lastModifiedMillis = entry.lastModifiedMillis,
                            relativePath = rel,
                            isMarkdownZip = entry.name.endsWith(".mdzip", ignoreCase = true),
                        )
                    }
                } else {
                    if (entry.sizeBytes > MarkdownBundleArchive.MAX_ENTRY_BYTES) {
                        oversizedCount++
                    } else {
                        otherCount++
                        totalBytes += entry.sizeBytes
                    }
                }
            }
        }

        return ScanVaultCandidate(
            documentId = vaultDocId,
            name = vaultName,
            relativePath = vaultRelPath,
            noteCount = noteCount,
            pdfCount = pdfCount,
            otherAttachmentCount = otherCount,
            oversizedCount = oversizedCount,
            totalBytes = totalBytes,
        ) to nestedBooks
    }

    /** What a file name claims to be. Content is checked later, at import. */
    fun inferFormat(fileName: String): BookFormat? {
        val lower = fileName.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".pdf") -> BookFormat.PDF
            lower.endsWith(".txt") -> BookFormat.TXT
            lower.endsWith(".md") || lower.endsWith(".markdown") || lower.endsWith(".mdzip") -> BookFormat.MD
            lower.endsWith(".epub") -> BookFormat.EPUB
            lower.endsWith(".fb2") || lower.endsWith(".fb2.zip") -> BookFormat.FB2
            MOBI_EXTENSIONS.any { lower.endsWith(it) } -> BookFormat.MOBI
            else -> null
        }
    }

    /**
     * Hands back the folder permissions the previous version took and never
     * released.
     *
     * It called takePersistableUriPermission on every folder added and had no
     * matching release — removing a folder forgot the URI and kept the grant.
     * Those grants count against a per-app cap and appear in no interface the
     * user can reach, so anyone who used the old scan is holding some now.
     * Scanning no longer persists anything, so all of them can go.
     */
    fun releaseLegacyGrants(context: Context) {
        val prefs = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getStringSet(LEGACY_KEY, emptySet()).orEmpty()
        if (stored.isEmpty()) return
        stored.forEach { value ->
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(value),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        prefs.edit { remove(LEGACY_KEY) }
    }

    private const val OBSIDIAN_DIR_NAME = ".obsidian"
    private val MOBI_EXTENSIONS = listOf(".mobi", ".prc", ".azw", ".azw3")

    private const val LEGACY_PREFS = "frog_scanned_folders"
    private const val LEGACY_KEY = "folder_uris"
}
