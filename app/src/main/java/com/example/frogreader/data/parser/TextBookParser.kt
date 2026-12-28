package com.example.frogreader.data.parser

import com.example.frogreader.data.FrbModelCodec
import com.example.frogreader.data.model.BookContent
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.BookMetadata
import com.example.frogreader.data.model.BookNavigationEntry
import com.example.frogreader.data.model.BookNavigationTarget
import com.example.frogreader.data.model.Chapter
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.TXT_LAYOUT
import com.example.frogreader.data.model.TXT_LAYOUT_KEY
import com.example.frogreader.engine.RustBridge
import com.example.frogreader.engine.RustFb2TxtNative
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/** Standalone text files use the same native element stream as packaged books. */
internal object TextBookParser {
    private const val TEXT_MAGIC = 0x31545854 // TXT1
    private const val SLUG_MAGIC = 0x31474C53 // SLG1
    private const val STATUS_OK = 0
    private const val STATUS_ERR = 1
    private const val STATUS_FALLBACK = 2

    internal const val MD_FRB_STATUS_OK = 0
    internal const val MD_FRB_STATUS_ERR = 1
    internal const val MD_FRB_STATUS_FALLBACK = 2

    /** Matches `MAX_TEXT_BYTES` in Rust: about twenty million letters. */
    internal const val MAX_TXT_BYTES = 64L * 1024 * 1024

    fun inferFormat(name: String?, mimeType: String?): BookFormat? {
        val extension = name?.substringAfterLast('.', "")?.lowercase(Locale.ROOT)
        return when (extension) {
            "md", "markdown" -> BookFormat.MD
            "txt" -> BookFormat.TXT
            else -> when (mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)) {
                "text/markdown", "text/x-markdown" -> BookFormat.MD
                "text/plain" -> BookFormat.TXT
                else -> null
            }
        }
    }

    /** The text in whatever encoding it was saved; throws when it is not text at all. */
    fun readText(file: File, maxBytes: Long = ReaderResourceLimits.DEFAULT.maxTextBytes): String {
        val bytes = file.inputStream().use { it.readBytesBounded(maxBytes, "text document") }
        if (!RustBridge.shared.isLibraryReady) {
            throw IOException("Native text decoder is unavailable")
        }
        val wire = RustFb2TxtNative.decodeText(bytes)
            ?: throw IOException("Native text decoder rejected document")
        return decodeTextWire(wire)
    }

    /** Rejects a TXT file that is too large, blank or not text, without bringing it into the JVM heap. */
    fun checkTxt(file: File) {
        if (file.length() > MAX_TXT_BYTES) throw BookTooLargeException("The text file is larger than ${MAX_TXT_BYTES shr 20} MB.")
        decodeBytesWire(native("TXT") { RustFb2TxtNative.checkTxt(file.path) })
    }

    fun parseMetadata(file: File, format: BookFormat): BookMetadata {
        // Filename titles are assigned by the repository before the original name is lost.
        if (format == BookFormat.TXT) return BookMetadata(
            title = null, author = null, coverBytes = null, additionalMetadata = mapOf(TXT_LAYOUT_KEY to TXT_LAYOUT),
        )
        return file.inputStream().use(::parseMarkdownMetadata)
    }

    internal fun parseMarkdownMetadata(input: InputStream): BookMetadata {
        val bytes = input.readBytesBounded(ReaderResourceLimits.DEFAULT.maxTextBytes, "text document")
        val title = decodeTextWire(native("Markdown") { RustFb2TxtNative.parseMarkdownTitle(bytes) })
        return BookMetadata(title = title.takeIf { it.isNotBlank() }, author = null, coverBytes = null)
    }

    fun parseContent(file: File, format: BookFormat): BookContent {
        if (format == BookFormat.TXT) {
            val encoded = decodeBytesWire(native("TXT") { RustFb2TxtNative.parseTxtContent(file.path) })
            return FrbModelCodec.decode(encoded, BookContent.serializer())
        }
        val bytes = file.inputStream().use {
            it.readBytesBounded(ReaderResourceLimits.DEFAULT.maxTextBytes, "text document")
        }
        val encoded = decodeBytesOrFallbackWire(native("Markdown") { RustFb2TxtNative.parseMarkdownContent(bytes) })
        return if (encoded != null) FrbModelCodec.decode(encoded, BookContent.serializer()) else parseMarkdownMarkupFallback(bytes)
    }

    private inline fun native(kind: String, call: () -> ByteArray?): ByteArray {
        if (!RustBridge.shared.isLibraryReady) throw IOException("Native $kind parser is unavailable")
        return call() ?: throw IOException("Native $kind parser rejected document")
    }

    fun parseBundleNote(bytes: ByteArray): BookContent {
        if (!RustBridge.shared.isLibraryReady) {
            throw IOException("Native Markdown parser is unavailable")
        }
        val wire = RustFb2TxtNative.parseMarkdownBundleNote(bytes)
            ?: throw IOException("Native Markdown parser rejected bundle note")
        val encoded = decodeBytesOrFallbackWire(wire)
            ?: throw IOException("Unsupported markup in Markdown bundle note")
        return FrbModelCodec.decode(encoded, BookContent.serializer())
    }

    internal fun parseMarkdownMarkupFallback(bytes: ByteArray): BookContent {
        val wire = RustFb2TxtNative.parseMarkdownMarkup(bytes)
            ?: throw IOException("Native Markdown parser rejected document")
        val mrk2Bytes = decodeBytesWire(wire)
        val body = if (mrk2Bytes.isEmpty()) {
            org.jsoup.nodes.Element("body")
        } else {
            RustChapterMarkup.decodeSnapshot(mrk2Bytes)?.body()
                ?: throw IOException("Invalid native Markdown markup snapshot")
        }
        val mapper = HtmlMapper(
            resolveImage = { null },
            resolveLink = { href ->
                if (href.startsWith('#')) {
                    runCatching { "#" + java.net.URI(href).fragment }.getOrDefault(href)
                } else null
            },
            markdownMermaid = true,
        )
        val elements = mapper.map(body)
        if (elements.isEmpty()) throw IOException("The Markdown document has no readable content.")
        val title = elements.filterIsInstance<ContentElement.Heading>().firstOrNull()?.text
        val chapters = listOf(Chapter(title, elements, publisherBoxes = mapper.publisherBoxes.toList()))
        val navigation = elements.mapIndexedNotNull { index, element ->
            (element as? ContentElement.Heading)?.let {
                BookNavigationEntry(it.text, it.level - 1, BookNavigationTarget.ReadingOrder(0, index))
            }
        }
        return BookContent(
            chapters = chapters,
            navigation = navigation,
            linkTargets = mapper.anchors.filterValues { it < elements.size }.mapKeys { "#${it.key}" }
                .mapValues { 0 to it.value },
            language = LanguageTag.detectFromChapters(chapters),
        )
    }

    internal fun renderMarkdownHtmlNative(markdown: String): String {
        if (!RustBridge.shared.isLibraryReady) {
            throw IOException("Native Markdown parser is unavailable")
        }
        val wire = RustFb2TxtNative.renderMarkdownHtml(markdown.toByteArray(Charsets.UTF_8))
            ?: throw IOException("Native Markdown parser rejected document")
        return decodeTextWire(wire)
    }

    internal fun headingSlugsNative(headings: List<String>): List<String>? {
        val encoded = encodeStringList(headings)
        val wire = RustFb2TxtNative.headingSlugs(encoded) ?: return null
        return decodeHeadingSlugsWire(wire, headings.size)
    }

    /** Parses a TXT file into a complete, CRC-checked `.frb` container without a JVM copy of the book. */
    fun writeTxtFrb(file: File, destFile: File, sourceMetadata: ByteArray, language: String? = null): Boolean {
        if (!RustBridge.shared.isLibraryReady) throw IOException("Native TXT FRB writer is unavailable")
        return RustFb2TxtNative.writeTxtFrb(file.path, destFile.path, sourceMetadata, language)
    }

    /**
     * Parses a standalone Markdown file and writes a complete, CRC-checked `.frb` v2
     * container directly in Rust without materializing `BookContent` on the JVM heap.
     * Returns `false` when the document requires Kotlin fallback (e.g. GFM tables) or fails.
     */
    fun writeMdFrb(
        file: File,
        destFile: File,
        sourceMetadata: ByteArray,
        maxBytes: Long = ReaderResourceLimits.DEFAULT.maxTextBytes,
    ): Boolean {
        val bytes = file.inputStream().use {
            it.readBytesBounded(maxBytes, "text document")
        }
        if (!RustBridge.shared.isLibraryReady) {
            throw IOException("Native Markdown FRB writer is unavailable")
        }
        return RustFb2TxtNative.writeMdFrb(bytes, destFile.path, sourceMetadata) == MD_FRB_STATUS_OK
    }

    private fun decodeTextWire(wire: ByteArray): String {
        val reader = WireReader(wire)
        if (reader.int() != TEXT_MAGIC) throw IOException("Invalid native text protocol")
        return when (reader.byte()) {
            STATUS_OK -> reader.string().also { reader.finish() }
            STATUS_ERR -> throw IOException(reader.string().also { reader.finish() })
            else -> throw IOException("Invalid native text status")
        }
    }

    private fun decodeBytesWire(wire: ByteArray): ByteArray {
        val reader = WireReader(wire)
        if (reader.int() != TEXT_MAGIC) throw IOException("Invalid native text protocol")
        return when (reader.byte()) {
            STATUS_OK -> reader.bytes().also { reader.finish() }
            STATUS_ERR -> throw IOException(reader.string().also { reader.finish() })
            else -> throw IOException("Invalid native text status")
        }
    }

    private fun decodeBytesOrFallbackWire(wire: ByteArray): ByteArray? {
        val reader = WireReader(wire)
        if (reader.int() != TEXT_MAGIC) throw IOException("Invalid native text protocol")
        return when (reader.byte()) {
            STATUS_OK -> reader.bytes().also { reader.finish() }
            STATUS_FALLBACK -> null.also { reader.finish() }
            STATUS_ERR -> throw IOException(reader.string().also { reader.finish() })
            else -> throw IOException("Invalid native text status")
        }
    }

    private fun encodeStringList(items: List<String>): ByteArray {
        val out = ByteArrayOutputStream(4 + items.size * 32)
        fun writeInt(v: Int) {
            out.write(v and 0xff)
            out.write((v ushr 8) and 0xff)
            out.write((v ushr 16) and 0xff)
            out.write((v ushr 24) and 0xff)
        }
        writeInt(items.size)
        for (item in items) {
            val bytes = item.toByteArray(Charsets.UTF_8)
            writeInt(bytes.size)
            out.write(bytes)
        }
        return out.toByteArray()
    }

    private fun decodeHeadingSlugsWire(wire: ByteArray, expectedCount: Int): List<String>? {
        val reader = WireReader(wire)
        if (reader.int() != SLUG_MAGIC) return null
        val count = reader.count(Int.SIZE_BYTES)
        if (count != expectedCount) return null
        val list = List(count) { reader.string() }
        reader.finish()
        return list
    }

    private class WireReader(private val bytes: ByteArray) {
        private val input = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        fun byte(): Int {
            if (input.remaining() < 1) throw IOException("Truncated native wire payload")
            return input.get().toInt() and 0xff
        }

        fun int(): Int {
            if (input.remaining() < Int.SIZE_BYTES) throw IOException("Truncated native wire payload")
            return input.int
        }

        fun count(minItemBytes: Int): Int {
            val value = int()
            if (value !in 0..(input.remaining() / minItemBytes)) {
                throw IOException("Invalid native wire count")
            }
            return value
        }

        fun string(): String {
            val size = int()
            if (size !in 0..input.remaining()) throw IOException("Invalid native wire string length")
            if (size == 0) return ""
            val start = input.position()
            val end = start + size
            input.position(end)
            return bytes.decodeToString(start, end, throwOnInvalidSequence = true)
        }

        fun bytes(): ByteArray {
            val size = int()
            if (size !in 0..input.remaining()) throw IOException("Invalid native wire byte length")
            if (size == 0) return ByteArray(0)
            val start = input.position()
            val end = start + size
            input.position(end)
            return bytes.copyOfRange(start, end)
        }

        fun finish() {
            if (input.hasRemaining()) throw IOException("Trailing native wire bytes")
        }
    }
}

/** The first [limit] bytes of this stream. */
internal fun InputStream.limitedTo(limit: Long): InputStream = object : FilterInputStream(this) {
    private var left = limit

    override fun read(): Int = if (left <= 0) -1 else super.read().also { if (it >= 0) left-- }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        if (left <= 0) -1 else super.read(buffer, offset, minOf(length.toLong(), left).toInt()).also { if (it > 0) left -= it }
}

/** A readable file that would not fit in memory. */
class BookTooLargeException(message: String) : IOException(message)
