package com.example.frogreader.data.importing

import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.frogreader.data.ContentHash
import com.example.frogreader.data.DuplicateMatch
import com.example.frogreader.data.DuplicateOf
import com.example.frogreader.data.InspectedFile
import com.example.frogreader.data.StagedImport
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.BookMetadata
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_INCLUDE_PDFS_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_METADATA_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_ORIGIN_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_SOURCE_DOC_ID_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_SOURCE_TREE_URI_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_SYNCED_AT_KEY
import com.example.frogreader.data.model.MarkdownBundleOrigin
import com.example.frogreader.data.normalizeForMatch
import com.example.frogreader.data.parser.BookParsers
import com.example.frogreader.data.parser.BookTooLargeException
import com.example.frogreader.data.parser.MarkdownBundleArchive
import com.example.frogreader.data.parser.MarkdownFolderPackResult
import com.example.frogreader.data.parser.MarkdownFolderPacker
import com.example.frogreader.data.parser.ReaderResourceLimits
import com.example.frogreader.data.parser.TextBookParser
import com.example.frogreader.data.parser.copyMarkdownBundleBytes
import com.example.frogreader.data.parser.limitedTo
import com.example.frogreader.data.parser.ProtectedBookException
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val UNTITLED = "Untitled"
private val NoMetadata = BookMetadata(title = null, author = null, coverBytes = null)

internal data class StagedMarkdownFolder(
    val staged: StagedImport,
    val packResult: MarkdownFolderPackResult,
)

/**
 * The first half of adding a book: a file is copied in, or read where it lies, and the app learns what it is
 * and whether the library has it. Nothing here changes what the user sees. [BookImporter] is the second half.
 */
internal class BookStaging(private val store: ImportStore) {
    private val stagingDir by lazy { File(store.filesRoot, "staging") }

    /** [inside] is a book of an archive, one of [booksInside]. */
    suspend fun stage(uri: Uri, inside: String? = null): StagedImport {
        // A cancelled caller never gets the result, so the copy would stay behind with no owner.
        var made: StagedImport? = null
        try {
            return withContext(Dispatchers.IO) { copyAndParse(uri, inside).also { made = it } }
        } catch (cancelled: CancellationException) {
            made?.file?.delete()
            throw cancelled
        }
    }

    /** The books of an archive that holds several, by their names in it. Empty for every other file. */
    suspend fun booksInside(uri: Uri): List<String> = withContext(Dispatchers.IO) {
        try {
            withPicked(uri) { it.booksInside() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Adding the file says what is wrong with it.
            emptyList()
        }
    }

    /** Reads the file where it lies, or a copy of it when it can only be read from start to end. */
    private suspend fun <T> withPicked(uri: Uri, read: (PickedFile) -> T): T {
        PickedFile.open(uri, store::openDescriptor)?.use { return read(it) }
        val copy = createTempFile("archive-")
        try {
            copyIn(uri, copy, ReaderResourceLimits.DEFAULT.maxArchiveDeclaredBytes)
            val file = PickedFile.open(uri) { ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY) }
                ?: throw IOException("The file cannot be read")
            return file.use(read)
        } finally {
            copy.delete()
        }
    }

    private suspend fun copyIn(uri: Uri, target: File, maxBytes: Long, plainText: Boolean = false) =
        store.openStream(uri).use { input ->
            // One byte over the limit is enough to refuse a text file, however many gigabytes follow.
            val source = if (plainText) input.limitedTo(TextBookParser.MAX_TXT_BYTES + 1) else input
            val job = currentCoroutineContext()
            target.outputStream().use { copyMarkdownBundleBytes(source, it, maxBytes) { job.ensureActive() } }
        }

    private suspend fun copyAndParse(uri: Uri, inside: String?): StagedImport {
        val stagingId = UUID.randomUUID().toString()
        val temp = createTempFile("import-")
        try {
            val originalName = inside?.substringAfterLast('/') ?: store.displayNameFor(uri)
            val maxBytes = if (originalName?.endsWith(".mdzip", ignoreCase = true) == true) {
                MarkdownBundleArchive.MAX_ARCHIVE_BYTES
            } else ReaderResourceLimits.DEFAULT.maxArchiveDeclaredBytes
            val plainText = originalName?.endsWith(".txt", ignoreCase = true) == true
            if (inside != null) withPicked(uri) { it.unpack(inside, temp) }
            else copyIn(uri, temp, maxBytes, plainText)

            val mimeType = if (inside != null) null
                else runCatching { store.context?.contentResolver?.getType(uri) }.getOrNull()
            // If the library still contains legacy uncompressed .fb2 files, capture the raw file
            // fingerprint before auto-compression so re-imports still match SAME_FILE and backfill hashes.
            val hasLegacyPlainFb2 = store.allBooks().any {
                it.format == BookFormat.FB2 &&
                    it.fileName != null &&
                    !it.fileName.endsWith(".fb2.zip", ignoreCase = true)
            }
            val rawSize = temp.length()
            val rawHash = if (hasLegacyPlainFb2 &&
                rawSize in 1L..ReaderResourceLimits.DEFAULT.maxFb2Bytes &&
                !BookParsers.isZippedFb2(temp)
            ) {
                ContentHash.of(temp)
            } else {
                null
            }
            val (format, stored) = BookParsers.detectAndStore(temp, stagingDir, stagingId, originalName, mimeType)
            try {
                val metadata = store.parseImportMetadata(stored, format)
                val title = metadata.title?.takeIf { it.isNotBlank() }
                    ?: originalName?.let(BookParsers::titleFromFileName)?.takeIf { it.isNotBlank() }
                    ?: UNTITLED
                val author = metadata.authors.takeIf { it.isNotEmpty() }?.joinToString(", ")
                    ?: metadata.author
                val hash = ContentHash.of(stored)
                val size = stored.length()

                return StagedImport(
                    file = stored,
                    metadata = metadata,
                    format = format,
                    title = title,
                    author = author,
                    contentHash = hash,
                    sizeBytes = size,
                    coverBytes = metadata.coverBytes,
                    duplicateOf = findDuplicate(
                        hash = hash,
                        size = size,
                        title = title,
                        author = author,
                        rawFb2Hash = if (format == BookFormat.FB2) rawHash else null,
                        rawFb2Size = if (format == BookFormat.FB2 && rawHash != null) rawSize else null,
                    ),
                )
            } catch (e: Exception) {
                stored.delete()
                throw e
            }
        } finally {
            temp.delete()
        }
    }

    /** Says what a file is, for a list. Reads it where it lies when it can, and copies it in when it cannot. */
    suspend fun inspect(uri: Uri): InspectedFile = withContext(Dispatchers.IO) {
        inspectInPlace(uri)?.let { return@withContext it }
        val staged = store.stageImport(uri)
        try {
            InspectedFile(staged.format, staged.title, staged.author, staged.coverBytes, staged.sizeBytes, staged.duplicateOf)
        } finally {
            withContext(NonCancellable) { store.discardImport(staged) }
        }
    }

    private suspend fun inspectInPlace(uri: Uri): InspectedFile? = try {
        PickedFile.open(uri, store::openDescriptor)?.use { file ->
            val name = store.displayNameFor(uri)
            val mimeType = runCatching { store.context?.contentResolver?.getType(uri) }.getOrNull()
            val found = file.read(name, mimeType) { pdfMetadata({ uri }, NoMetadata, outline = false) } ?: return null
            val metadata = found.metadata.bounded()
            val title = metadata.title?.takeIf { it.isNotBlank() }
                ?: name?.let(BookParsers::titleFromFileName)?.takeIf { it.isNotBlank() } ?: UNTITLED
            val author = metadata.authors.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: metadata.author
            val size = file.size
            // Only a book of the same size can be the same file. All others are never read to the end.
            val sameSize = store.allBooks().any { book ->
                (book.sizeBytes.takeIf { it != 0L } ?: store.bookFileFor(book)?.length()) == size
            }
            val known = if (sameSize) findDuplicate(file.hash(), size, title, author) else findDuplicate("", -1L, title, author)
            // The library keeps an FB2 zipped. Whether this is the same one shows only after it is packed as well.
            if (found.plainFb2 && known?.match == DuplicateMatch.SAME_BOOK && known.book.format == BookFormat.FB2) return null
            InspectedFile(found.format, title, author, found.metadata.coverBytes, size, known)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (refused: ProtectedBookException) {
        throw refused
    } catch (refused: BookTooLargeException) {
        throw refused
    } catch (_: Exception) {
        null
    }

    suspend fun parseMetadata(file: File, format: BookFormat): BookMetadata {
        val fallback = BookParsers.parseMetadata(file, format).bounded()
        if (format != BookFormat.PDF) return fallback
        return pdfMetadata({ Uri.fromFile(file) }, fallback, outline = true)
    }

    private suspend fun pdfMetadata(uri: () -> Uri, fallback: BookMetadata, outline: Boolean): BookMetadata {
        val owner = store.context ?: return fallback
        var extracted = fallback
        return try {
            withTimeoutOrNull(20_000) {
                com.example.frogreader.data.pdf.compat.PdfTextClient.connect(owner, uri(), null).use { client ->
                    extracted = client.importMetadata().also { it.pdfPages = client.pageCount }
                    if (outline) extracted.pdfOutline = try {
                        withTimeoutOrNull(3_000) { client.outline() }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                    extracted
                }
            } ?: extracted
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            extracted
        }
    }

    /**
     * Packs a SAF folder (Obsidian vault or plain Markdown folder) into a deterministic `.mdzip`
     * staged file ready for [BookImporter.commit].
     */
    suspend fun stageFolder(
        treeUri: Uri,
        folderDocId: String,
        folderName: String,
        origin: MarkdownBundleOrigin,
        includePdfs: Boolean,
        existingBookId: String? = null,
        onProgress: ((packed: Int, total: Int) -> Unit)? = null,
    ): StagedMarkdownFolder = withContext(Dispatchers.IO) {
        val ctx = store.context ?: throw IOException("Storage context is unavailable.")
        stagingDir.mkdirs()
        val stagingId = UUID.randomUUID().toString()
        val stored = File(stagingDir, "$stagingId.${MarkdownBundleArchive.EXTENSION}")
        try {
            val packResult = MarkdownFolderPacker.packDocumentTreeFolder(
                context = ctx,
                treeUri = treeUri,
                folderDocId = folderDocId,
                includePdfs = includePdfs,
                destination = stored,
                present = existingBookId?.let { store.bundleFiles(it) }.orEmpty(),
                onProgress = onProgress,
            )
            val parsedMetadata = store.parseImportMetadata(stored, BookFormat.MD)
            val now = System.currentTimeMillis()
            val mergedMetadata = BookMetadata(
                title = parsedMetadata.title,
                author = parsedMetadata.author,
                coverBytes = parsedMetadata.coverBytes,
                authors = parsedMetadata.authors,
                genres = parsedMetadata.genres,
                series = parsedMetadata.series,
                seriesNumber = parsedMetadata.seriesNumber,
                publisher = parsedMetadata.publisher,
                year = parsedMetadata.year,
                isbn = parsedMetadata.isbn,
                translators = parsedMetadata.translators,
                description = parsedMetadata.description,
                language = parsedMetadata.language,
                additionalMetadata = parsedMetadata.additionalMetadata + mapOf(
                    MARKDOWN_BUNDLE_METADATA_KEY to "1",
                    MARKDOWN_BUNDLE_ORIGIN_KEY to origin.wireValue,
                    MARKDOWN_BUNDLE_SOURCE_TREE_URI_KEY to treeUri.toString(),
                    MARKDOWN_BUNDLE_SOURCE_DOC_ID_KEY to folderDocId,
                    MARKDOWN_BUNDLE_INCLUDE_PDFS_KEY to if (includePdfs) "1" else "0",
                    MARKDOWN_BUNDLE_SYNCED_AT_KEY to now.toString(),
                ),
            )
            val title = folderName.trim().ifBlank {
                parsedMetadata.title?.takeIf { it.isNotBlank() } ?: UNTITLED
            }
            val author = parsedMetadata.authors.takeIf { it.isNotEmpty() }?.joinToString(", ")
                ?: parsedMetadata.author
            val hash = ContentHash.of(stored)
            val size = stored.length()
            val duplicate = if (existingBookId != null) {
                null
            } else {
                store.findMarkdownBundleBySource(treeUri, folderDocId)?.let { existing ->
                    DuplicateOf(
                        book = existing,
                        match = if (existing.contentHash == hash) DuplicateMatch.SAME_FILE else DuplicateMatch.SAME_BOOK,
                    )
                } ?: findDuplicate(hash = hash, size = size, title = title, author = author)
            }
            StagedMarkdownFolder(
                staged = StagedImport(
                    file = stored,
                    metadata = mergedMetadata,
                    format = BookFormat.MD,
                    title = title,
                    author = author,
                    contentHash = hash,
                    sizeBytes = size,
                    coverBytes = parsedMetadata.coverBytes,
                    duplicateOf = duplicate,
                ),
                packResult = packResult,
            )
        } catch (failure: Throwable) {
            stored.delete()
            throw failure
        }
    }

    /** Looks again whether the library has this book: others were added since the file was read. */
    suspend fun recheckDuplicate(staged: StagedImport) = withContext(Dispatchers.IO) {
        val known = staged.duplicateOf
        val current = known?.let { store.bookById(it.book.id) }
        staged.duplicateOf = if (known != null && current != null && current.contentHash == known.book.contentHash) {
            known.copy(book = current)
        } else {
            findDuplicate(staged.contentHash, staged.sizeBytes, staged.title, staged.author)
        }
    }

    private suspend fun findDuplicate(
        hash: String,
        size: Long,
        title: String,
        author: String?,
        rawFb2Hash: String? = null,
        rawFb2Size: Long? = null,
    ): DuplicateOf? {
        val (removed, books) = store.allBooks().partition { it.archived }
        fun Book.isThisFile() = contentHash == hash ||
            (rawFb2Hash != null && format == BookFormat.FB2 && contentHash == rawFb2Hash)
        books.firstOrNull { it.isThisFile() }?.let { return DuplicateOf(it, DuplicateMatch.SAME_FILE) }

        val backfilled = HashMap<String, String>()
        for (book in books) {
            if (book.contentHash != null) continue
            val file = store.bookFileFor(book) ?: continue
            val knownSize = book.sizeBytes.takeIf { it != 0L } ?: file.length()
            val sizeMatches = knownSize == size ||
                (rawFb2Size != null && book.format == BookFormat.FB2 && knownSize == rawFb2Size)
            if (!sizeMatches) continue
            val computed = runCatching { ContentHash.of(file) }.getOrNull() ?: continue
            backfilled[book.id] = computed
        }
        if (backfilled.isNotEmpty()) {
            store.updateBooks { current ->
                current.map { book ->
                    val computed = backfilled[book.id]
                    if (computed == null) book else book.copy(
                        contentHash = computed,
                        sizeBytes = book.sizeBytes.takeIf { it != 0L }
                            ?: store.bookFileFor(book)?.length() ?: 0L,
                    )
                }
            }
            store.shownBooks.firstOrNull {
                backfilled[it.id] == hash ||
                    (rawFb2Hash != null && it.format == BookFormat.FB2 && backfilled[it.id] == rawFb2Hash)
            }?.let {
                return DuplicateOf(it, DuplicateMatch.SAME_FILE)
            }
        }

        // Library books come first; then a removed one whose history could come back with this file.
        removed.firstOrNull { it.isThisFile() }?.let { return DuplicateOf(it, DuplicateMatch.SAME_FILE) }
        val wantedTitle = normalizeForMatch(title)
        if (wantedTitle.isEmpty()) return null
        val wantedAuthor = normalizeForMatch(author)
        fun Book.looksTheSame() = normalizeForMatch(this.title) == wantedTitle &&
            (wantedAuthor.isEmpty() ||
                normalizeForMatch(this.author).isEmpty() ||
                normalizeForMatch(this.author) == wantedAuthor)
        return (store.shownBooks.firstOrNull { it.looksTheSame() } ?: removed.firstOrNull { it.looksTheSame() })
            ?.let { DuplicateOf(it, DuplicateMatch.SAME_BOOK) }
    }

    private fun createTempFile(prefix: String): File {
        val dir = store.context?.cacheDir ?: File(store.filesRoot, "cache").apply { mkdirs() }
        return File.createTempFile(prefix, null, dir)
    }

    /** Throws away copies nobody has come back for since [deadline]. */
    fun sweep(deadline: Long) {
        stagingDir.listFiles()?.forEach { file ->
            if (file.isFile && !java.nio.file.Files.isSymbolicLink(file.toPath()) && file.lastModified() < deadline) {
                file.delete()
            }
        }
    }
}
