package com.example.frogreader.data.importing

import com.example.frogreader.data.BookCoverOptimizer
import com.example.frogreader.data.DuplicateMatch
import com.example.frogreader.data.ImportMode
import com.example.frogreader.data.ImportShelfDestination
import com.example.frogreader.data.PassageFinder
import com.example.frogreader.data.PassagesFound
import com.example.frogreader.data.StagedImport
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_METADATA_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_ORIGIN_KEY
import com.example.frogreader.data.model.MarkdownBundleOrigin
import com.example.frogreader.data.movedTo
import com.example.frogreader.data.parser.BookParsers
import com.example.frogreader.data.parser.MarkdownBundleArchive
import com.example.frogreader.data.passagesWithPlace
import com.example.frogreader.data.withCurrentTxtLayout
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class CommittedImport(val book: Book, val shelf: ImportShelfDestination.Existing?)

/** What became of each file of a group, in its order, and the folder they went to. */
internal class GroupCommit(val books: List<Result<Book>>, val shelf: ImportShelfDestination.Existing?)

/**
 * The second half of adding a book: a file prepared by [BookStaging] takes its place, and the library is told.
 * If the library cannot be written, the file and the cover are taken back.
 */
internal class BookImporter(private val store: ImportStore) {
    /** Ids of new books whose files are in place, but which the library does not list yet. */
    private val arriving: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Books keep coming in while a backup is restored. What the restore clears away must not include them. */
    fun isArriving(file: File): Boolean = arriving.any { file.name.startsWith(it) }

    suspend fun commit(
        staged: StagedImport,
        mode: ImportMode,
        destination: ImportShelfDestination?,
    ): CommittedImport =
        withContext(Dispatchers.IO) {
            val match = if (mode == ImportMode.New) store.allBooks().singleOrNull {
                it.archived && it.contentHash != null && it.contentHash == staged.contentHash
            } else null
            if (match != null) return@withContext commitOverBook(staged, match.id, destination)
            when (mode) {
                ImportMode.New, ImportMode.Clone -> commitAsNewBook(staged, destination)
                is ImportMode.Replace -> commitOverBook(staged, mode.bookId, destination)
            }
        }

    private suspend fun commitAsNewBook(
        staged: StagedImport,
        destination: ImportShelfDestination?,
    ): CommittedImport {
        val book = placeNewBook(staged, System.currentTimeMillis())
        try {
            val shelf = store.publishImportedBooks(listOf(book.id), destination) { listOf(book) + it }
            arriving -= book.id
            return CommittedImport(book, shelf)
        } catch (e: Exception) {
            removeUnpublished(book)
            throw e
        }
    }

    /**
     * Adds several new books with one write, so a folder of thirty does not rewrite the library thirty times.
     * When the write fails they go in one by one: a single bad book must not take its neighbours with it.
     */
    suspend fun commitTogether(
        group: List<StagedImport>,
        destination: ImportShelfDestination?,
        /** When the first of them counts as added. The others follow it, so the library keeps the order of the folder. */
        newestAt: Long = System.currentTimeMillis(),
    ): GroupCommit = withContext(Dispatchers.IO) {
        val placed = ArrayList<Result<Book>>(group.size)
        var shelf: ImportShelfDestination.Existing? = null
        var published = emptySet<String>()
        try {
            group.forEachIndexed { index, staged ->
                placed += try {
                    Result.success(placeNewBook(staged, newestAt - index))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            val books = placed.mapNotNull { it.getOrNull() }
            if (books.isEmpty()) return@withContext GroupCommit(placed, null)
            try {
                shelf = store.publishImportedBooks(books.map { it.id }, destination) { books + it }
                published = books.mapTo(HashSet()) { it.id }
                GroupCommit(placed, shelf)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (books.size == 1) throw e
                GroupCommit(
                    placed.map { result ->
                        val book = result.getOrNull() ?: return@map result
                        try {
                            shelf = store.publishImportedBooks(listOf(book.id), shelf ?: destination) { listOf(book) + it } ?: shelf
                            published = published + book.id
                            result
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (e: Exception) {
                            Result.failure(e)
                        }
                    },
                    shelf,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            GroupCommit(placed.map { if (it.isSuccess) Result.failure(e) else it }, null)
        } finally {
            placed.forEach { result -> result.getOrNull()?.takeIf { it.id !in published }?.let(::removeUnpublished) }
            arriving -= published
        }
    }

    /** Moves the file and the cover to where the library keeps them. Nobody knows about the book yet. */
    private suspend fun placeNewBook(staged: StagedImport, addedAtMillis: Long): Book {
        val id = UUID.randomUUID().toString()
        store.booksDir.mkdirs()
        val stored = File(store.booksDir, "$id.${BookParsers.bookFileExtension(staged.file)}")
        arriving += id
        var coverFileName: String? = null
        try {
            moveBookFile(staged.file, stored)
            coverFileName = writeCover(importCoverId(id, staged.format), staged)
            val book = Book(
                id = id,
                title = staged.title,
                author = staged.author,
                format = staged.format,
                fileName = stored.name,
                coverFileName = coverFileName,
                addedAtMillis = addedAtMillis,
                contentHash = staged.contentHash,
                sizeBytes = staged.sizeBytes,
                genres = staged.metadata.genres,
                series = staged.metadata.series,
                seriesNumber = staged.metadata.seriesNumber,
                publisher = staged.metadata.publisher,
                year = staged.metadata.year,
                isbn = staged.metadata.isbn,
                translators = staged.metadata.translators,
                description = staged.metadata.description,
                language = staged.metadata.language,
                additionalMetadata = staged.metadata.additionalMetadata.let {
                    if (MarkdownBundleArchive.isBundle(stored)) {
                        val withBundle = it + (MARKDOWN_BUNDLE_METADATA_KEY to "1")
                        if (MARKDOWN_BUNDLE_ORIGIN_KEY in withBundle) withBundle
                        else withBundle + (MARKDOWN_BUNDLE_ORIGIN_KEY to MarkdownBundleOrigin.MDZIP.wireValue)
                    } else it
                },
            )
            cachePdfOutline(store.context, stored, staged.contentHash, staged.metadata)
            return book
        } catch (e: Exception) {
            stored.delete()
            coverFileName?.let {
                File(store.coversDir, it).delete()
                store.recordCoverRemoved(it)
            }
            arriving -= id
            throw e
        }
    }

    private fun removeUnpublished(book: Book) {
        arriving -= book.id
        book.fileName?.let { store.deleteAsset(File(store.booksDir, it)) }
        book.coverFileName?.let {
            store.deleteAsset(File(store.coversDir, it))
            store.recordCoverRemoved(it)
        }
    }

    /** Shrinks the cover ahead of time, off the queue that writes books one after another. */
    suspend fun prepareCover(staged: StagedImport) = withContext(Dispatchers.IO) {
        staged.coverBytes?.let { staged.readyCover = BookCoverOptimizer.optimize(it) }
        Unit
    }

    private suspend fun commitOverBook(
        staged: StagedImport,
        bookId: String,
        destination: ImportShelfDestination?,
    ): CommittedImport {
        val existing = store.bookById(bookId) ?: throw IOException("No such book")
        store.booksDir.mkdirs()
        val stamp = System.currentTimeMillis()
        val stored = File(store.booksDir, "$bookId-$stamp.${BookParsers.bookFileExtension(staged.file)}")
        moveBookFile(staged.file, stored)

        val newCover = try {
            if (staged.format == BookFormat.PDF && (!existing.generatePdfCover ||
                    (staged.contentHash == existing.contentHash && existing.coverFileName != null))
            ) null
            else writeCover(importCoverId(bookId, staged.format) + "-$stamp", staged)
        } catch (e: Exception) {
            stored.delete()
            throw e
        }

        // An FB2 is stored zipped, so the same file may carry the hash of either form.
        val same = staged.duplicateOf?.let { it.match == DuplicateMatch.SAME_FILE && it.book.id == bookId } == true
        val moved = !same && staged.contentHash != existing.contentHash
        val inheritedCover = existing.coverFileName?.takeUnless {
            moved && it.startsWith("$bookId-pdf-")
        }
        val coverAfter = newCover ?: inheritedCover
        val pdfTransition = moved && (existing.format == BookFormat.PDF || staged.format == BookFormat.PDF)
        val finder = if (moved && staged.format != BookFormat.PDF) finderFor(staged, stored, bookId) else null
        val previousCovers = HashSet<String>()

        val shelf = try {
            cachePdfOutline(store.context, stored, staged.contentHash, staged.metadata)
            store.publishImportedBooks(listOf(bookId), destination) { books ->
                if (books.none { it.id == bookId }) throw IOException("No such book")
                books.map { book ->
                    if (book.id != bookId) {
                        book
                    } else {
                        book.coverFileName?.let(previousCovers::add)
                        book.copy(archived = false).withParsedMetadata(
                            metadata = staged.metadata,
                            format = staged.format,
                            fileName = stored.name,
                            coverFileName = newCover ?: book.coverFileName?.takeUnless {
                                moved && it.startsWith("$bookId-pdf-")
                            },
                            contentHash = staged.contentHash,
                            sizeBytes = staged.sizeBytes,
                        ).let {
                            if (moved) it.movedTo(finder, pdf = pdfTransition, coverItems = if (coverAfter == null) 0 else 1)
                                .withCurrentTxtLayout() else it
                        }
                    }
                }
            }
        } catch (e: Exception) {
            stored.delete()
            newCover?.let {
                File(store.coversDir, it).delete()
                store.recordCoverRemoved(it)
            }
            throw e
        }

        existing.fileName?.takeIf { it != stored.name && it !in store.referencedQueueFiles() }
            ?.let { store.deleteAsset(File(store.booksDir, it)) }
        val retainedCovers = store.referencedCovers()
        previousCovers.filterNot { it in retainedCovers }.forEach {
            store.deleteAsset(File(store.coversDir, it))
            store.recordCoverRemoved(it)
        }
        store.purgeDerived(bookId)
        return CommittedImport(store.bookById(bookId) ?: existing, shelf)
    }

    /** Looks in a picked file for what was saved from [book], before that file is used. Null when it cannot be read. */
    suspend fun passagesIn(staged: StagedImport, book: Book): PassagesFound? = withContext(Dispatchers.IO) {
        val saved = book.quotes.isNotEmpty() || book.bookmarks.isNotEmpty()
        if (!saved || staged.format == BookFormat.PDF) return@withContext PassagesFound(0, 0)
        val finder = finderFor(staged, staged.file, book.id) ?: return@withContext null
        book.movedTo(finder, pdf = book.format == BookFormat.PDF).passagesWithPlace
    }

    /** Null when the text cannot be read. */
    private fun finderFor(staged: StagedImport, file: File, bookId: String): PassageFinder? {
        staged.passages?.let { return it }
        val scratch = File(store.imagesDir, "$bookId-reanchor")
        return try {
            PassageFinder(BookParsers.parseContent(file, staged.format, scratch)).also { staged.passages = it }
        } catch (_: Exception) {
            null
        } finally {
            scratch.deleteRecursively()
        }
    }

    private fun writeCover(name: String, staged: StagedImport): String? =
        staged.readyCover?.let { store.storeCover(name, it) } ?: store.writeCover(name, staged.coverBytes)
}
