package com.example.frogreader.data.parser

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.text.Normalizer
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A single file discovered inside a folder to be packed into a Markdown bundle archive. */
internal data class PackableMarkdownEntry(
    val relativePath: String,
    val sizeBytes: Long,
    val openInput: () -> InputStream,
)

/** Summary of packing a folder into a deterministic `.mdzip` archive. */
internal data class MarkdownFolderPackResult(
    val noteCount: Int,
    val attachmentCount: Int,
    val skippedTooLarge: Int,
    val skippedLimit: Int,
    val skippedUnreadable: Int,
) {
    val totalSkipped: Int get() = skippedTooLarge + skippedLimit + skippedUnreadable
}

/**
 * Packs a folder of Markdown notes and companion assets (e.g. an Obsidian vault or plain
 * Markdown folder) into a deterministic, validated `.mdzip` archive.
 *
 * Determinism matters: sorting paths and fixing ZIP timestamps means re-scanning or
 * refreshing an unchanged folder produces the exact same `contentHash`, enabling instant
 * "Already up to date" detection and avoiding needless re-indexing.
 */
internal object MarkdownFolderPacker {
    const val MAX_WALK_DEPTH = 12
    /**
     * Zip stores local time, so the same wall clock in every zone keeps archives byte-identical.
     * `ZipEntry.setTimeLocal` would say this directly but needs API 35.
     */
    private val fixedEntryTime: Long
        get() = LocalDateTime.of(2020, 1, 1, 0, 0, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val EXCLUDED_BOOK_EXTENSIONS = setOf(
        "epub", "fb2", "mobi", "prc", "azw", "azw3", "docx", "mdzip",
    )

    private val EXCLUDED_DIR_NAMES = setOf(
        "__MACOSX", "node_modules",
    )

    fun isExcludedBookFile(fileName: String): Boolean {
        val lower = fileName.lowercase(Locale.ROOT)
        if (lower.endsWith(".fb2.zip")) return true
        val ext = lower.substringAfterLast('.', "")
        return ext in EXCLUDED_BOOK_EXTENSIONS
    }

    fun isPdfFile(fileName: String): Boolean =
        fileName.lowercase(Locale.ROOT).endsWith(".pdf")

    fun isIgnoredDirectoryName(name: String): Boolean =
        name.startsWith('.') || name in EXCLUDED_DIR_NAMES

    fun shouldPackFile(relativePath: String, includePdfs: Boolean): Boolean {
        val normalized = MarkdownBundleArchive.archivePath(relativePath) ?: return false
        if (MarkdownBundleArchive.ignored(normalized)) return false
        val fileName = normalized.substringAfterLast('/')
        if (isExcludedBookFile(fileName)) return false
        if (!includePdfs && isPdfFile(fileName)) return false
        return true
    }

    /**
     * Walks a SAF document tree rooted at ([treeUri], [folderDocId]) and packs eligible
     * notes and companion assets into [destination].
     */
    suspend fun packDocumentTreeFolder(
        context: Context,
        treeUri: Uri,
        folderDocId: String,
        includePdfs: Boolean,
        destination: File,
        present: Set<String> = emptySet(),
        onProgress: ((packed: Int, total: Int) -> Unit)? = null,
    ): MarkdownFolderPackResult {
        val collected = collectDocumentTreeEntries(
            context = context,
            treeUri = treeUri,
            folderDocId = folderDocId,
            includePdfs = includePdfs,
            present = present,
        )
        return packEntries(
            entries = collected,
            includePdfs = includePdfs,
            destination = destination,
            present = present,
            onProgress = onProgress,
        )
    }

    private suspend fun collectDocumentTreeEntries(
        context: Context,
        treeUri: Uri,
        folderDocId: String,
        includePdfs: Boolean,
        present: Set<String>,
    ): List<PackableMarkdownEntry> {
        val result = ArrayList<PackableMarkdownEntry>()
        val queue = ArrayDeque<Triple<String, String, Int>>()
        val seen = HashSet<String>()
        queue += Triple(folderDocId, "", 0)
        seen += folderDocId

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )

        while (queue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (docId, prefix, depth) = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val subdirs = ArrayList<Triple<String, String, Int>>()
            val cursor = context.contentResolver.query(childrenUri, projection, null, null, null)
                ?: if (depth == 0) throw SecurityException("Cannot read selected folder.")
                else if (present.any { it.startsWith(Normalizer.normalize("$prefix/", Normalizer.Form.NFC)) }) throw unavailable(prefix)
                else continue
            cursor.use { c ->
                // A cloud folder may answer with what it has so far.
                if (present.isNotEmpty() && c.extras?.getBoolean(DocumentsContract.EXTRA_LOADING) == true) throw unavailable(prefix)
                val idCol = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeCol = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                while (c.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    val childId = c.getString(idCol) ?: continue
                    val name = c.getString(nameCol) ?: continue
                    val mime = c.getString(mimeCol)
                    val rel = if (prefix.isEmpty()) name else "$prefix/$name"
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (isIgnoredDirectoryName(name)) continue
                        if (depth < MAX_WALK_DEPTH && seen.add(childId)) {
                            subdirs += Triple(childId, rel, depth + 1)
                        }
                        continue
                    }
                    if (!shouldPackFile(rel, includePdfs)) continue
                    val size = c.getLong(sizeCol).coerceAtLeast(0L)
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                    result += PackableMarkdownEntry(
                        relativePath = rel,
                        sizeBytes = size,
                        openInput = {
                            context.contentResolver.openInputStream(docUri)
                                ?: throw IOException("Cannot open $rel")
                        },
                    )
                }
            }
            subdirs.sortBy { it.second.lowercase(Locale.ROOT) }
            subdirs.forEach { queue += it }
        }
        return result
    }

    private fun unavailable(path: String) =
        IOException("Part of the folder can’t be read right now${if (path.isEmpty()) "" else ": $path"}. Nothing was changed.")

    /**
     * Pure packing routine (also directly unit-testable without Android SAF).
     *
     * [present] are the files the collection already has: an update that cannot read one of them must fail, not drop it.
     */
    suspend fun packEntries(
        entries: List<PackableMarkdownEntry>,
        includePdfs: Boolean,
        destination: File,
        present: Set<String> = emptySet(),
        onProgress: ((packed: Int, total: Int) -> Unit)? = null,
    ): MarkdownFolderPackResult {
        val eligible = entries
            .mapNotNull { entry ->
                val path = MarkdownBundleArchive.archivePath(entry.relativePath) ?: return@mapNotNull null
                if (!shouldPackFile(path, includePdfs)) return@mapNotNull null
                path to entry
            }
            .sortedWith(compareBy<Pair<String, PackableMarkdownEntry>> { !MarkdownBundleArchive.isNote(it.first) }
                .thenBy { it.first.lowercase(Locale.ROOT) }
                .thenBy { it.first })

        // Reserve space for notes first so a large assets folder can never crowd out actual notes,
        // then re-sort final accepted paths deterministically before writing the ZIP.
        val accepted = ArrayList<Pair<String, PackableMarkdownEntry>>()
        val seenFolded = HashSet<String>()
        val acceptedDirs = HashSet<String>()
        var noteCount = 0
        var attachmentCount = 0
        var noteBytes = 0L
        var totalBytes = 0L
        var skippedTooLarge = 0
        var skippedLimit = 0

        for ((path, entry) in eligible) {
            currentCoroutineContext().ensureActive()
            val folded = path.lowercase(Locale.ROOT)
            if (folded in seenFolded) continue
            // Avoid path/ancestor collisions with already accepted entries.
            if (folded in acceptedDirs || pathAncestors(folded).any { it in seenFolded }) continue

            val isNote = MarkdownBundleArchive.isNote(path)
            val maxSingle = if (isNote) MarkdownBundleArchive.MAX_NOTE_BYTES else MarkdownBundleArchive.MAX_ENTRY_BYTES
            if (entry.sizeBytes > maxSingle) {
                skippedTooLarge++
                continue
            }
            if (accepted.size >= MarkdownBundleArchive.MAX_ENTRIES) {
                skippedLimit++
                continue
            }
            if (isNote && (noteCount >= MarkdownBundleArchive.MAX_NOTES ||
                    noteBytes + entry.sizeBytes > MarkdownBundleArchive.MAX_NOTE_TOTAL_BYTES)
            ) {
                skippedLimit++
                continue
            }
            if (totalBytes + entry.sizeBytes > MarkdownBundleArchive.MAX_UNPACKED_BYTES) {
                skippedLimit++
                continue
            }

            seenFolded += folded
            pathAncestors(folded).forEach { acceptedDirs += it }
            accepted += path to entry
            totalBytes += entry.sizeBytes
            if (isNote) {
                noteCount++
                noteBytes += entry.sizeBytes
            } else {
                attachmentCount++
            }
        }

        if (noteCount == 0) {
            throw IOException("This folder does not contain any readable Markdown notes.")
        }

        // Write in deterministic path order.
        accepted.sortBy { it.first }

        var writtenNotes = 0
        var writtenAttachments = 0
        var skippedUnreadable = 0
        var writtenTotalBytes = 0L
        var writtenNoteBytes = 0L
        val totalToPack = accepted.size

        destination.parentFile?.mkdirs()
        try {
            destination.outputStream().buffered().use { out ->
                ZipOutputStream(out).use { zip ->
                    accepted.forEachIndexed { index, (path, entry) ->
                        currentCoroutineContext().ensureActive()
                        onProgress?.invoke(index, totalToPack)
                        val isNote = MarkdownBundleArchive.isNote(path)
                        val remainingGlobal = MarkdownBundleArchive.MAX_UNPACKED_BYTES - writtenTotalBytes
                        val singleLimit = minOf(
                            if (isNote) MarkdownBundleArchive.MAX_NOTE_BYTES else MarkdownBundleArchive.MAX_ENTRY_BYTES,
                            if (isNote) minOf(remainingGlobal, MarkdownBundleArchive.MAX_NOTE_TOTAL_BYTES - writtenNoteBytes) else remainingGlobal,
                        )
                        if (singleLimit < 0L) {
                            skippedLimit++
                            return@forEachIndexed
                        }

                        // Buffer small/medium entries or stream safely: reading from SAF can fail on
                        // individual files (e.g. broken symlink), so open stream BEFORE putNextEntry.
                        val stream = runCatching { entry.openInput() }.getOrNull()
                        if (stream == null) {
                            if (path in present) throw unavailable(path)
                            skippedUnreadable++
                            return@forEachIndexed
                        }
                        try {
                            stream.use { input ->
                                // Probe actual length up to singleLimit + 1 if reported size was 0/unreliable,
                                // or stream directly when size is known & trusted. To keep zip entries valid
                                // even if an individual read fails mid-way on a bad file, write via ZipEntry.
                                val zipEntry = ZipEntry(path).apply {
                                    time = fixedEntryTime
                                }
                                zip.putNextEntry(zipEntry)
                                val copied = copyMarkdownBundleBytes(input, zip, singleLimit)
                                zip.closeEntry()
                                writtenTotalBytes += copied
                                if (isNote) {
                                    writtenNotes++
                                    writtenNoteBytes += copied
                                } else {
                                    writtenAttachments++
                                }
                            }
                        } catch (_: IOException) {
                            // If a file exceeded singleLimit mid-stream, abort packing cleanly.
                            throw IOException("A file in the folder is too large or can’t be read to its end: $path")
                        }
                    }
                }
            }
            if (writtenNotes == 0) {
                throw IOException("This folder does not contain any readable Markdown notes.")
            }
            // Validate packed archive against the exact reader contract.
            MarkdownBundleArchive(destination).use { archive ->
                if (archive.notes.isEmpty()) {
                    throw IOException("This folder does not contain any readable Markdown notes.")
                }
            }
        } catch (failure: Throwable) {
            destination.delete()
            throw failure
        }

        onProgress?.invoke(totalToPack, totalToPack)
        return MarkdownFolderPackResult(
            noteCount = writtenNotes,
            attachmentCount = writtenAttachments,
            skippedTooLarge = skippedTooLarge,
            skippedLimit = skippedLimit,
            skippedUnreadable = skippedUnreadable,
        )
    }

    private fun pathAncestors(path: String): Sequence<String> = sequence {
        var idx = path.indexOf('/')
        while (idx >= 0) {
            yield(path.substring(0, idx))
            idx = path.indexOf('/', idx + 1)
        }
    }
}
