package com.example.frogreader.data.importing

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.ImportShelfDestination
import com.example.frogreader.data.StagedImport
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.BookMetadata
import java.io.File
import java.io.InputStream

/**
 * What adding a book needs from the library, and nothing more. [BookRepository] gives it: the files of the
 * library and every write to the database stay there.
 */
internal interface ImportStore {
    val context: Context?
    val filesRoot: File
    val booksDir: File
    val coversDir: File
    val imagesDir: File

    fun displayNameFor(uri: Uri): String?
    fun openStream(uri: Uri): InputStream
    fun openDescriptor(uri: Uri): ParcelFileDescriptor?

    suspend fun stageImport(uri: Uri): StagedImport
    suspend fun discardImport(staged: StagedImport)
    suspend fun parseImportMetadata(file: File, format: BookFormat): BookMetadata

    /** Every book, removed ones included. Waits until the library is loaded. */
    suspend fun allBooks(): List<Book>

    /** The books on the shelves, as the screens see them. */
    val shownBooks: List<Book>
    fun bookById(bookId: String): Book?
    fun bookFileFor(book: Book): File?
    fun findMarkdownBundleBySource(treeUri: Uri, folderDocId: String): Book?

    suspend fun updateBooks(transform: (List<Book>) -> List<Book>)

    /** Writes the books and puts [bookIds] into the folder, in one step. */
    suspend fun publishImportedBooks(
        bookIds: List<String>,
        destination: ImportShelfDestination?,
        transform: (List<Book>) -> List<Book>,
    ): ImportShelfDestination.Existing?

    /** Shrinks a cover and keeps it. */
    fun writeCover(name: String, bytes: ByteArray?): String?

    /** Keeps a cover that is already small. */
    fun storeCover(name: String, bytes: ByteArray): String
    fun recordCoverRemoved(fileName: String)

    /** Deletes a file no book needs any more, after the backup that may still be copying it. */
    fun deleteAsset(file: File): Boolean

    /** What the notes collection of this book holds now, nothing when it has no file. */
    fun bundleFiles(bookId: String): Set<String>
    fun referencedQueueFiles(): Set<String>
    fun referencedCovers(): Set<String>

    /** Forgets everything worked out from the old file of a book. */
    fun purgeDerived(bookId: String)
}
