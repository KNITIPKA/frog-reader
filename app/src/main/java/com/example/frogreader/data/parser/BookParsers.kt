package com.example.frogreader.data.parser

import com.example.frogreader.data.model.BookContent
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.BookMetadata
import com.example.frogreader.data.parser.mobi.MobiParser
import com.example.frogreader.data.parser.mobi.PdbFile
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Entry point: format detection, storage normalization and parser dispatch. */
object BookParsers {

    /**
     * What to let through the system file picker.
     *
     * Wider than the book formats themselves, and it has to be. Android
     * registers no MIME type for FB2 or MOBI, so nearly every provider reports
     * those — and a good number of EPUBs — as `application/octet-stream`; a
     * list of only the "correct" ebook types hides most of a real library and
     * leaves EPUB as the only selectable format. The picker can only hide
     * non-matching files, never grey them out, so the choice is between showing
     * some files that are not books and hiding books that are.
     *
     * Showing too much is recoverable: [detectAndStore] reads the actual bytes
     * and rejects anything that is not a book, with a message saying so.
     */
    val SUPPORTED_MIME_TYPES = arrayOf(
        "application/pdf",
        "application/epub+zip",
        "application/x-fictionbook+xml",
        "application/x-fictionbook",
        "application/x-mobipocket-ebook",
        "application/x-mobi",
        "application/vnd.amazon.ebook",
        "application/vnd.amazon.mobi8-ebook",
        "application/xml",
        "text/xml",
        "text/plain",
        "text/markdown",
        "text/x-markdown",
        // The two catch-alls that actually carry most books.
        "application/zip",
        "application/octet-stream",
    )

    /**
     * Detects the format of a freshly copied file and moves it into [targetDir]
     * under a normalized name. Both zipped (`.fb2.zip`) and plain (`.fb2`) FB2
     * documents are stored compressed as `.fb2.zip` so FB2 libraries stay 3–6×
     * smaller on disk.
     */
    fun detectAndStore(
        source: File,
        targetDir: File,
        id: String,
        originalName: String? = source.name,
        mimeType: String? = null,
    ): Pair<BookFormat, File> =
        detectAndStore(source, targetDir, id, ReaderResourceLimits.DEFAULT, originalName, mimeType)

    internal fun detectAndStore(
        source: File,
        targetDir: File,
        id: String,
        limits: ReaderResourceLimits,
        originalName: String? = source.name,
        mimeType: String? = null,
    ): Pair<BookFormat, File> {
        targetDir.mkdirs()
        val header = source.inputStream().use { readPrefix(it, 68) }
        if (originalName?.endsWith(".${MarkdownBundleArchive.EXTENSION}", ignoreCase = true) == true) {
            return storeMarkdownBundle(source, targetDir, id)
        }
        // PDF contents are opened only by isolated PDF workers. A bounded
        // signature check is enough to route the file without touching its object
        // graph, embedded streams or images in the app process. The loader will
        // report damaged, encrypted and unsupported documents when opened.
        if (isPdfHeader(header)) {
            val target = File(targetDir, "$id.pdf")
            moveFile(source, target)
            return BookFormat.PDF to target
        }
        // Text can legitimately start with "PK" or contain an XML example.
        // An explicit text extension takes precedence over container heuristics.
        TextBookParser.inferFormat(originalName, null)?.let { format ->
            return storeText(source, targetDir, id, format, limits)
        }
        // Mobipocket/Kindle PDB container (.mobi/.azw/.azw3/.prc).
        if (PdbFile.isPdbBook(header)) {
            val target = File(targetDir, "$id.mobi")
            moveFile(source, target)
            return BookFormat.MOBI to target
        }

        if (header.size >= 2 && header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()) {
            MarkdownBundleArchive.checkImportDirectory(source)
            openZip(source).use { zip ->
                val budget = ArchiveResourceBudget(zip, limits)
                if (zip.getEntry("META-INF/container.xml") != null) {
                    val target = File(targetDir, "$id.epub")
                    moveFile(source, target)
                    return BookFormat.EPUB to target
                }
                val fb2Entry = zip.entries().asSequence()
                    .firstOrNull { isFb2Entry(it.name, it.isDirectory) }
                if (fb2Entry != null) {
                    budget.verifyRequired(
                        fb2Entry,
                        limits.maxFb2Bytes,
                        "zipped FB2 document",
                    )
                    val target = File(targetDir, "$id.fb2.zip")
                    moveFile(source, target)
                    return BookFormat.FB2 to target
                }
                if (zip.entries().asSequence().any { !it.isDirectory && MarkdownBundleArchive.isNote(it.name) }) {
                    return storeMarkdownBundle(source, targetDir, id)
                }
            }
            throw IOException("Unsupported zip archive: neither EPUB nor FB2")
        }

        if (looksLikePlainFb2(source)) {
            if (source.length() > limits.maxFb2Bytes) {
                throw ResourceLimitException(
                    ResourceLimitKind.ENTRY_SIZE,
                    "FB2 document is larger than ${limits.maxFb2Bytes} bytes",
                )
            }
            val target = File(targetDir, "$id.fb2.zip")
            compressPlainFb2ToZip(source, target, entryName = "book.fb2")
            source.delete()
            return BookFormat.FB2 to target
        }

        val textFormat = TextBookParser.inferFormat(originalName, mimeType)
        if (textFormat != null) {
            return storeText(source, targetDir, id, textFormat, limits)
        }

        throw IOException("Unsupported file format")
    }

    fun parseMetadata(file: File, format: BookFormat): BookMetadata = when (format) {
        BookFormat.EPUB -> EpubParser.parseMetadata(file)
        BookFormat.FB2 -> Fb2Parser.parseMetadata { openFb2InputStream(file) }
        BookFormat.MOBI -> MobiParser.parseMetadata(file)
        BookFormat.MD -> if (MarkdownBundleArchive.isBundle(file)) MarkdownBundleParser.metadata(file)
            else TextBookParser.parseMetadata(file, format)
        BookFormat.TXT -> TextBookParser.parseMetadata(file, format)
        // Synchronous callers get a validated fallback. BookRepository augments it
        // with metadata and first-page art from the isolated worker during staging.
        BookFormat.PDF -> {
            if (!file.inputStream().use { isPdfHeader(readPrefix(it, 9)) }) {
                throw IOException("This file does not have a PDF header")
            }
            BookMetadata(title = null, author = null, coverBytes = null)
        }
    }

    fun parseContent(file: File, format: BookFormat, imagesDir: File): BookContent = when (format) {
        BookFormat.EPUB -> EpubParser.parseContent(file, imagesDir)
        BookFormat.FB2 -> Fb2Parser.parseContent(file, imagesDir)
        BookFormat.MOBI -> MobiParser.parseContent(file, imagesDir)
        BookFormat.MD -> if (MarkdownBundleArchive.isBundle(file)) MarkdownBundleParser.parse(file)
            else TextBookParser.parseContent(file, format)
        BookFormat.TXT -> TextBookParser.parseContent(file, format)
        BookFormat.PDF -> throw IOException("PDF documents use the native PDF reader")
    }

    private fun storeMarkdownBundle(source: File, targetDir: File, id: String): Pair<BookFormat, File> {
        MarkdownBundleArchive(source).use { it.verifyContents() }
        val target = File(targetDir, "$id.${MarkdownBundleArchive.EXTENSION}")
        moveFile(source, target)
        return BookFormat.MD to target
    }

    /** Preserves compound `.fb2.zip` extensions when deriving library filenames. */
    internal fun bookFileExtension(file: File): String =
        if (file.name.endsWith(".fb2.zip", ignoreCase = true)) "fb2.zip" else file.extension

    /** Drops compound `.fb2.zip` or single extensions cleanly for derived cache folders. */
    internal fun bookFileStem(file: File): String =
        if (file.name.endsWith(".fb2.zip", ignoreCase = true)) {
            file.name.dropLast(".fb2.zip".length)
        } else {
            file.nameWithoutExtension
        }

    internal fun isZippedFb2(file: File): Boolean = runCatching {
        val header = file.inputStream().use { readPrefix(it, 2) }
        header.size >= 2 && header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()
    }.getOrDefault(false)

    internal const val FB2_PROBE_BYTES = 2048

    internal fun looksLikePlainFb2(file: File): Boolean = runCatching {
        looksLikePlainFb2(file.inputStream().use { readPrefix(it, FB2_PROBE_BYTES) })
    }.getOrDefault(false)

    internal fun looksLikePlainFb2(head: ByteArray): Boolean {
        val headText = when {
            head.size >= 2 && head[0] == 0xFE.toByte() && head[1] == 0xFF.toByte() ->
                String(head, Charsets.UTF_16BE)
            head.size >= 2 && head[0] == 0xFF.toByte() && head[1] == 0xFE.toByte() ->
                String(head, Charsets.UTF_16LE)
            else -> String(head, Charsets.ISO_8859_1)
        }
        return headText.contains("<FictionBook", ignoreCase = true) ||
            (headText.contains("<?xml") && headText.contains("FictionBook", ignoreCase = true))
    }

    /** The name of a book without its extension, "Book" for "Book.fb2.zip" too. */
    internal fun titleFromFileName(name: String): String {
        val stem = if (name.endsWith(".fb2.zip", ignoreCase = true)) name.dropLast(".fb2.zip".length)
            else name.substringBeforeLast('.')
        return stem.ifBlank { name }
    }

    /** Old archivers wrote Cyrillic names in the DOS encoding without saying so. */
    private fun openZip(file: File): ZipFile = try {
        ZipFile(file)
    } catch (failure: Exception) {
        if (failure !is ZipException && failure !is IllegalArgumentException) throw failure
        val dos = runCatching { Charset.forName("IBM866") }.getOrDefault(Charsets.ISO_8859_1)
        // A damaged archive fails the same way again.
        runCatching { ZipFile(file, dos) }.getOrElse { throw failure }
    }

    internal fun findZippedFb2EntryName(file: File): String? = openZip(file).use { zip ->
        findZippedFb2Entry(zip)?.name
    }

    private fun findZippedFb2Entry(zip: ZipFile): ZipEntry? = zip.entries().asSequence()
        .firstOrNull { isFb2Entry(it.name, it.isDirectory) }

    /** Macs put a shadow file, "._Book.fb2", beside every real one. */
    internal fun isFb2Entry(name: String, isDirectory: Boolean): Boolean =
        !isDirectory && isSafeArchivePath(name) && name.endsWith(".fb2", ignoreCase = true) &&
            !name.substringAfterLast('/').startsWith("._")

    /**
     * Opens a bounded FB2 XML stream from either a plain `.fb2` file or a compressed `.fb2.zip`
     * archive without unpacking the document to disk.
     */
    internal fun openFb2InputStream(
        file: File,
        limits: ReaderResourceLimits = ReaderResourceLimits.DEFAULT,
    ): InputStream {
        if (!isZippedFb2(file)) return file.inputStream().buffered()
        val zip = openZip(file)
        return try {
            ArchiveResourceBudget(zip, limits)
            val entry = findZippedFb2Entry(zip)
                ?: throw IOException("ZIP archive does not contain an FB2 document")
            validateArchiveEntry(
                entry.name,
                entry.size,
                entry.compressedSize,
                limits.maxFb2Bytes,
                "zipped FB2 document",
                limits,
            )
            val entryStream = ThrowingBoundedInputStream(
                zip.getInputStream(entry).buffered(),
                limits.maxFb2Bytes,
                "zipped FB2 document",
            )
            object : FilterInputStream(entryStream) {
                override fun close() {
                    try {
                        super.close()
                    } finally {
                        zip.close()
                    }
                }
            }
        } catch (error: Throwable) {
            runCatching { zip.close() }
            throw error
        }
    }

    /** Recognizes a PDF header; document validity belongs to the sandboxed loader. */
    internal fun isPdfHeader(header: ByteArray): Boolean = header.size >= 9 &&
        header[0] == '%'.code.toByte() && header[1] == 'P'.code.toByte() &&
        header[2] == 'D'.code.toByte() && header[3] == 'F'.code.toByte() &&
        header[4] == '-'.code.toByte() && header[5] in '0'.code.toByte()..'9'.code.toByte() &&
        header[6] == '.'.code.toByte() && header[7] in '0'.code.toByte()..'9'.code.toByte() &&
        (header[8] == '\r'.code.toByte() || header[8] == '\n'.code.toByte())

    private fun storeText(
        source: File,
        targetDir: File,
        id: String,
        format: BookFormat,
        limits: ReaderResourceLimits,
    ): Pair<BookFormat, File> {
        // Extensions/MIME only nominate text: decode and reject binary content first.
        if (format == BookFormat.TXT) TextBookParser.checkTxt(source) else TextBookParser.readText(source, limits.maxTextBytes)
        val target = File(targetDir, "$id.${format.name.lowercase(java.util.Locale.ROOT)}")
        moveFile(source, target)
        return format to target
    }

    private fun streamOf(file: File): () -> InputStream = { file.inputStream().buffered() }

    /**
     * Reads at most [byteCount] bytes without `InputStream.readNBytes`, whose
     * Android implementation only exists from API 33. Format sniffing runs on
     * minSdk 26, and an input stream is allowed to return short (or even an
     * occasional zero-length) reads before EOF.
     */
    internal fun readPrefix(input: InputStream, byteCount: Int): ByteArray {
        require(byteCount >= 0)
        if (byteCount == 0) return ByteArray(0)
        val buffer = ByteArray(byteCount)
        var offset = 0
        while (offset < byteCount) {
            val count = input.read(buffer, offset, byteCount - offset)
            when {
                count > 0 -> offset += count
                count < 0 -> break
                else -> {
                    // Defensive progress for unusual filter/content streams.
                    val value = input.read()
                    if (value < 0) break
                    buffer[offset++] = value.toByte()
                }
            }
        }
        return if (offset == byteCount) buffer else buffer.copyOf(offset)
    }

    /**
     * Atomically compresses a plain XML FB2 file [source] into a Deflated `.fb2.zip` archive at
     * [target] using a temp file + fsync + atomic rename so failures leave [source] intact and
     * never leave partial target files behind.
     */
    internal fun compressPlainFb2ToZip(
        source: File,
        target: File,
        entryName: String = "book.fb2",
    ) {
        val safeEntryName = entryName.takeIf {
            isSafeArchivePath(it) && it.endsWith(".fb2", ignoreCase = true)
        } ?: "book.fb2"
        val parent = target.absoluteFile.parentFile
        parent?.mkdirs()
        val temp = File(parent, ".${target.name}.${UUID.randomUUID()}.tmp")
        try {
            FileOutputStream(temp).use { fos ->
                val buffered = BufferedOutputStream(fos)
                ZipOutputStream(buffered).use { zipOut ->
                    val entry = ZipEntry(safeEntryName).apply {
                        method = ZipEntry.DEFLATED
                        // Fixed DOS timestamp so compressing identical FB2 bytes yields identical hashes.
                        time = FIXED_ZIP_ENTRY_TIME_MILLIS
                    }
                    zipOut.putNextEntry(entry)
                    source.inputStream().buffered().use { input ->
                        input.copyTo(zipOut)
                    }
                    zipOut.closeEntry()
                    zipOut.finish()
                    buffered.flush()
                    fos.fd.sync()
                }
            }
            try {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (error: Throwable) {
            runCatching { temp.delete() }
            throw error
        }
    }

    private const val FIXED_ZIP_ENTRY_TIME_MILLIS = 315_532_800_000L

    private fun moveFile(source: File, target: File) {
        if (!source.renameTo(target)) {
            source.copyTo(target, overwrite = true)
            source.delete()
        }
    }
}
