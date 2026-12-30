package com.example.frogreader.data.importing

import android.net.Uri
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import com.example.frogreader.data.ContentHash
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.BookMetadata
import com.example.frogreader.data.parser.BookParsers
import com.example.frogreader.data.parser.BookTooLargeException
import com.example.frogreader.data.parser.EpubParser
import com.example.frogreader.data.parser.Fb2Parser
import com.example.frogreader.data.parser.MarkdownBundleArchive
import com.example.frogreader.data.parser.ReaderResourceLimits
import com.example.frogreader.data.parser.RustEpubArchive
import com.example.frogreader.data.parser.TextBookParser
import com.example.frogreader.data.parser.mobi.ChannelPdbSource
import com.example.frogreader.data.parser.mobi.MobiParser
import com.example.frogreader.data.parser.mobi.PdbFile
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** What a picked file says about itself. */
internal class InPlaceBook(
    val format: BookFormat,
    val metadata: BookMetadata,
    /** An FB2 that the library would keep zipped, so its size and bytes tell nothing about a stored copy. */
    val plainFb2: Boolean = false,
)

/**
 * Reads the title, the author and the cover of a picked file without copying it.
 *
 * Listing a folder used to copy every book into the app, parse it and throw the copy away. Of a book of
 * a hundred megabytes this reads the table of contents of the archive, one description and one picture.
 * It is a preview, not a check: adding the book still copies the file and looks at all of it.
 */
internal class PickedFile private constructor(private val descriptor: ParcelFileDescriptor) : Closeable {
    private val channel: FileChannel = FileInputStream(descriptor.fileDescriptor).channel

    val size: Long get() = channel.size()

    fun hash(): String = ContentHash.of(stream())

    /**
     * Follows the order of [BookParsers.detectAndStore], which has the last word when the book is added.
     * Null when the file is not one this can read in place. [readPdf] runs in the sandboxed worker.
     */
    suspend fun read(name: String?, mimeType: String?, readPdf: suspend () -> BookMetadata): InPlaceBook? {
        val limits = ReaderResourceLimits.DEFAULT
        val header = BookParsers.readPrefix(stream(), HEADER_BYTES)
        if (name?.endsWith(".${MarkdownBundleArchive.EXTENSION}", ignoreCase = true) == true) {
            RustEpubArchive.open(descriptor.fd, limits).use { archive ->
                if (archive.entries.none { MarkdownBundleArchive.isNote(it.name) }) return null
            }
            return InPlaceBook(BookFormat.MD, Unnamed)
        }
        if (BookParsers.isPdfHeader(header)) return InPlaceBook(BookFormat.PDF, readPdf())
        TextBookParser.inferFormat(name, null)?.let { return text(it, limits) }
        if (PdbFile.isPdbBook(header)) {
            return InPlaceBook(BookFormat.MOBI, MobiParser.parseMetadata(ChannelPdbSource(channel), limits))
        }
        if (header.size >= 2 && header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()) {
            return RustEpubArchive.open(descriptor.fd, limits).use { archive(it, limits) }
        }
        if (BookParsers.looksLikePlainFb2(BookParsers.readPrefix(stream(), BookParsers.FB2_PROBE_BYTES))) {
            if (size > limits.maxFb2Bytes) return null
            return InPlaceBook(BookFormat.FB2, Fb2Parser.parseMetadata { stream() }, plainFb2 = true)
        }
        return TextBookParser.inferFormat(name, mimeType)?.let { text(it, limits) }
    }

    /** The FB2 books in an archive that holds several. Empty for everything else, an EPUB included. */
    fun booksInside(): List<String> {
        val header = BookParsers.readPrefix(stream(), 2)
        if (header.size < 2 || header[0] != 'P'.code.toByte() || header[1] != 'K'.code.toByte()) return emptyList()
        return RustEpubArchive.open(descriptor.fd, ReaderResourceLimits.DEFAULT).use { zip ->
            if (zip.getEntry("META-INF/container.xml") != null) return emptyList()
            zip.entries.filter { BookParsers.isFb2Entry(it.name, it.isDirectory) }.map { it.name }.distinct()
                .takeIf { it.size > 1 }.orEmpty()
        }
    }

    /** Copies the book that [booksInside] calls [name] into [target]. */
    fun unpack(name: String, target: File) {
        val limits = ReaderResourceLimits.DEFAULT
        RustEpubArchive.open(descriptor.fd, limits).use { zip ->
            val entry = zip.getEntry(name) ?: throw IOException("The archive has changed")
            zip.copyRequired(entry, target, limits.maxFb2Bytes, "zipped FB2 document")
        }
    }

    private fun archive(zip: RustEpubArchive, limits: ReaderResourceLimits): InPlaceBook? {
        if (zip.getEntry("META-INF/container.xml") != null) {
            return InPlaceBook(BookFormat.EPUB, EpubParser.parseMetadata(zip, limits))
        }
        val fb2 = zip.entries.firstOrNull { BookParsers.isFb2Entry(it.name, it.isDirectory) } ?: return null
        val document = zip.readRequired(fb2, limits.maxFb2Bytes, "zipped FB2 document")
        return InPlaceBook(BookFormat.FB2, Fb2Parser.parseMetadata { document.inputStream() })
    }

    private fun text(format: BookFormat, limits: ReaderResourceLimits): InPlaceBook {
        if (format == BookFormat.TXT) {
            if (size > TextBookParser.MAX_TXT_BYTES) throw BookTooLargeException("The text file is too large.")
            return InPlaceBook(format, Unnamed)
        }
        if (size > limits.maxTextBytes) throw IOException("The text document is too large")
        return InPlaceBook(format, stream().use(TextBookParser::parseMarkdownMetadata))
    }

    /** From the first byte, whoever has read before. */
    private fun stream(): InputStream = ChannelStream(channel).buffered(64 * 1024)

    override fun close() {
        channel.close()
        runCatching { descriptor.close() }
    }

    companion object {
        private const val HEADER_BYTES = 68
        private val Unnamed = BookMetadata(title = null, author = null, coverBytes = null)

        /** Null when the provider hands out a pipe: such a file can only be read from start to end. */
        fun open(uri: Uri, openDescriptor: (Uri) -> ParcelFileDescriptor?): PickedFile? {
            val descriptor = openDescriptor(uri) ?: return null
            val seekable = runCatching { Os.lseek(descriptor.fileDescriptor, 0L, OsConstants.SEEK_SET) }.isSuccess
            if (!seekable) {
                runCatching { descriptor.close() }
                return null
            }
            return PickedFile(descriptor)
        }
    }
}

/** Reads by position, so several of these can share one [channel]. */
private class ChannelStream(private val channel: FileChannel) : InputStream() {
    private var position = 0L

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(target: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val count = channel.read(ByteBuffer.wrap(target, offset, length), position)
        if (count > 0) position += count
        return count
    }
}
