package com.example.frogreader.data.parser

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CodingErrorAction
import java.text.Normalizer
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Every path is an entry in this archive's directory, never a filesystem path. */
internal class MarkdownBundleArchive(private val file: File) : Closeable {
    private val zip: ZipFile
    private val entries: Map<String, ZipEntry>
    val notes: List<String>

    init {
        val expectedEntries = checkDirectory(file)
        val opened = ZipFile(file)
        try {
            val byPath = LinkedHashMap<String, ZipEntry>()
            val folded = HashSet<String>()
            var declaredBytes = 0L
            var noteBytes = 0L
            for (entry in opened.entries()) {
                val path = archivePath(entry.name.removeSuffix("/")) ?: invalidBundle()
                if (!folded.add(path.lowercase(Locale.ROOT)) || entry.size < 0L || entry.compressedSize < 0L) invalidBundle()
                if (entry.isDirectory) {
                    if (entry.size != 0L) invalidBundle()
                    continue
                }
                if (entry.method !in setOf(ZipEntry.STORED, ZipEntry.DEFLATED) ||
                    entry.size > MAX_ENTRY_BYTES || entry.size > 4L * 1024 * 1024 &&
                    entry.size > entry.compressedSize.coerceAtLeast(1) * MAX_EXPANSION_RATIO
                ) invalidBundle()
                declaredBytes += entry.size
                if (declaredBytes > MAX_UNPACKED_BYTES) invalidBundle()
                if (ignored(path)) continue
                if (isNote(path)) {
                    noteBytes += entry.size
                    if (entry.size > MAX_NOTE_BYTES || noteBytes > MAX_NOTE_TOTAL_BYTES) {
                        throw IOException("The Markdown collection contains too much note text.")
                    }
                }
                byPath[path] = entry
            }
            if (opened.size() != expectedEntries) invalidBundle()
            if (byPath.keys.any { path -> path.ancestors().any { it in byPath } }) invalidBundle()
            notes = byPath.keys.filter(::isNote).sorted()
            if (notes.isEmpty() || notes.size > MAX_NOTES) throw IOException("The archive must contain 1–$MAX_NOTES Markdown notes.")
            entries = byPath
            zip = opened
        } catch (failure: Throwable) {
            opened.close()
            throw failure
        }
    }

    fun contains(path: String): Boolean = path in entries

    /** Every file of the collection. */
    val paths: Set<String> get() = entries.keys

    fun inventory(includeAllImageRefs: Boolean = false): MarkdownBundleInventory {
        var resolvedImages = 0
        var firstImageRef: String? = null
        val files = entries.entries
            .sortedBy { it.key }
            .map { (path, entry) ->
                val kind = fileKind(path)
                val ref = if (kind == MarkdownBundleFileKind.IMAGE && (
                        (includeAllImageRefs && resolvedImages < MAX_INVENTORY_IMAGE_REFS) ||
                            firstImageRef == null
                        )
                ) {
                    imageReference(path)?.also {
                        resolvedImages++
                        if (firstImageRef == null) firstImageRef = it
                    }
                } else {
                    null
                }
                MarkdownBundleFileEntry(
                    path = path,
                    sizeBytes = entry.size,
                    kind = kind,
                    imageRef = ref,
                )
            }
        return MarkdownBundleInventory(
            notes = notes,
            files = files,
            firstImageRef = firstImageRef,
        )
    }

    fun verifyContents() {
        val discard = object : OutputStream() {
            override fun write(b: Int) = Unit
            override fun write(b: ByteArray, off: Int, len: Int) = Unit
        }
        for (entry in zip.entries()) if (!entry.isDirectory) copyEntry(entry, discard, MAX_ENTRY_BYTES)
    }

    fun readNote(path: String): ByteArray {
        val entry = entries[path]?.takeIf { isNote(path) } ?: throw IOException("The Markdown note is missing.")
        return ByteArrayOutputStream(entry.size.toInt()).use { output ->
            copyEntry(entry, output, MAX_NOTE_BYTES)
            output.toByteArray()
        }
    }

    fun readNotePrefix(path: String, maxBytes: Int): ByteArray {
        val entry = entries[path]?.takeIf { isNote(path) } ?: throw IOException("The Markdown note is missing.")
        return zip.getInputStream(entry).use { it.readNBytesCompat(maxBytes) }
    }

    fun copyAttachment(path: String, output: OutputStream) {
        val entry = entries[path]?.takeIf { attachmentKind(path) != null } ?: throw IOException("The attachment is missing.")
        val maxBytes = if (attachmentKind(path) == "bundle-pdf") MAX_ENTRY_BYTES else MAX_NOTE_BYTES
        copyEntry(entry, output, maxBytes)
    }

    fun copyAnyFile(path: String, output: OutputStream) {
        val entry = entries[path] ?: throw IOException("The file is missing.")
        copyEntry(entry, output, MAX_ENTRY_BYTES)
    }

    fun imageReference(path: String): String? {
        val entry = entries[path]?.takeIf { it.size in 1..MAX_IMAGE_BYTES } ?: return null
        val type = path.substringAfterLast('.').lowercase(Locale.ROOT)
        if (type == "svg") {
            if (entry.size > MAX_BUNDLE_SVG_BYTES) return null
            val bytes = ByteArrayOutputStream(entry.size.toInt()).use {
                copyEntry(entry, it, MAX_BUNDLE_SVG_BYTES)
                it.toByteArray()
            }
            return if (isStaticBundleSvg(bytes)) EpubArchiveImageRef.format(file.absolutePath, entry.name) else null
        }
        val prefix = zip.getInputStream(entry).use { it.readNBytesCompat(16) }
        val allowed = when (type) {
            "png" -> prefix.hasBytes(0, 137, 80, 78, 71, 13, 10, 26, 10)
            "jpg", "jpeg", "jpe" -> prefix.hasBytes(0, 255, 216, 255)
            "gif" -> prefix.hasAscii(0, "GIF87a") || prefix.hasAscii(0, "GIF89a")
            "webp" -> prefix.hasAscii(0, "RIFF") && prefix.hasAscii(8, "WEBP")
            "bmp" -> prefix.hasAscii(0, "BM")
            "avif" -> prefix.hasAscii(4, "ftyp") && (prefix.hasAscii(8, "avif") || prefix.hasAscii(8, "avis"))
            "heic", "heif" -> prefix.hasAscii(4, "ftyp") && listOf("heic", "heix", "mif1", "msf1").any { prefix.hasAscii(8, it) }
            else -> false
        }
        if (!allowed) return null
        val ref = EpubArchiveImageRef.format(file.absolutePath, entry.name)
        val parsed = EpubArchiveImageRef.parse(ref) ?: return null
        val dims = EpubArchiveImageRef.probeRasterDimensions(parsed) ?: run {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            zip.getInputStream(entry).use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
            bounds.outWidth to bounds.outHeight
        }
        if (dims.first.toLong() * dims.second > MAX_IMAGE_PIXELS || dims.first <= 0 || dims.second <= 0) return null
        return ref
    }

    /** Adds a user-selected note to a new archive. The active file is never edited in place. */
    fun writeWithNote(path: String, bytes: ByteArray, destination: File) {
        if (!isAttachableNotePath(path) || path in entries || bytes.size.toLong() > MAX_NOTE_BYTES ||
            entries.keys.any { it.equals(path, ignoreCase = true) || it.startsWith("$path/") } ||
            path.ancestors().any { it in entries }
        ) throw IOException("The note cannot be added at this location.")
        destination.outputStream().buffered().use { output ->
            ZipOutputStream(output).use { writer ->
                for (entry in zip.entries()) {
                    writer.putNextEntry(ZipEntry(entry.name))
                    if (!entry.isDirectory) copyEntry(entry, writer, MAX_ENTRY_BYTES)
                    writer.closeEntry()
                }
                writer.putNextEntry(ZipEntry(path))
                writer.write(bytes)
                writer.closeEntry()
            }
        }
        MarkdownBundleArchive(destination).use { require(it.contains(path)) }
    }

    fun resolve(source: String, raw: String): Destination? {
        val wikilink = raw.startsWith("wiki:")
        val target = raw.removePrefix(if (wikilink) "wiki:" else "md:")
        if (target.length > MAX_PATH_CHARS * 2) return null
        val pathPart = target.substringBefore('#')
        val decoded = if (wikilink) pathPart else strictPercentDecode(pathPart) ?: return null
        val fragmentPart = target.substringAfter('#', "")
        val fragment = if (wikilink) fragmentPart else strictPercentDecode(fragmentPart) ?: return null
        if (fragment.any(Char::isISOControl)) return null
        if (decoded.isEmpty()) return Destination(source, fragment)
        val sourceFolder = source.substringBeforeLast('/', "")
        val explicitlyRelative = decoded.startsWith("./") || decoded.startsWith("../")
        val relative = normalizeTarget(sourceFolder, decoded)
        val rooted = if (wikilink && !explicitlyRelative) normalizeTarget("", decoded) else null
        val order = if (wikilink && '/' in decoded) listOfNotNull(rooted, relative) else listOfNotNull(relative, rooted)
        fun variants(path: String): List<String> = if (!isNote(path) && (wikilink || '.' !in path.substringAfterLast('/'))) {
            listOf(path, "$path.md", "$path.markdown")
        } else listOf(path)
        for (base in order.distinct()) {
            if (base in entries) return Destination(base, fragment)
            val matching = variants(base).filter { it in entries }
            if (matching.size > 1) return null
            if (matching.size == 1) return Destination(matching.single(), fragment)
        }
        if (wikilink && '/' !in decoded && !explicitlyRelative) {
            val names = variants(Normalizer.normalize(decoded, Normalizer.Form.NFC))
            val matches = entries.keys.filter { it.substringAfterLast('/') in names }
            if (matches.size > 1) return null
            if (matches.size == 1) return Destination(matches.single(), fragment)
        }
        val missing = order.firstOrNull() ?: return null
        val suffix = missing.substringAfterLast('/').substringAfterLast('.', "")
        val notePath = if (suffix.isEmpty() || wikilink && suffix.all { it in '0'..'9' }) "$missing.md" else missing
        return Destination(notePath, fragment)
    }

    data class Destination(val path: String, val fragment: String)

    override fun close() = zip.close()

    private fun copyEntry(entry: ZipEntry, output: OutputStream, limit: Long) {
        if (entry.size !in 0..limit) throw IOException("An attachment exceeds the size limit.")
        val crc = CRC32()
        zip.getInputStream(entry).use { input ->
            val total = copyMarkdownBundleBytes(input, output, entry.size, crc)
            if (total != entry.size || crc.value != entry.crc) invalidBundle()
        }
    }

    companion object {
        const val EXTENSION = "mdzip"
        const val MAX_NOTE_BYTES = 2L * 1024 * 1024
        internal const val MAX_NOTE_TOTAL_BYTES = 48L * 1024 * 1024
        const val MAX_ARCHIVE_BYTES = 512L * 1024 * 1024
        internal const val MAX_UNPACKED_BYTES = 768L * 1024 * 1024
        internal const val MAX_ENTRY_BYTES = 64L * 1024 * 1024
        private const val MAX_IMAGE_BYTES = 16L * 1024 * 1024
        private const val MAX_IMAGE_PIXELS = 24_000_000L
        private const val MAX_EXPANSION_RATIO = 250L
        internal const val MAX_NOTES = 1_500
        private const val MAX_INVENTORY_IMAGE_REFS = 64
        internal const val MAX_ENTRIES = 8_192
        private const val MAX_DIRECTORY_BYTES = 8L * 1024 * 1024
        private const val MAX_PATH_CHARS = 512

        fun isBundle(file: File): Boolean = file.extension.equals(EXTENSION, ignoreCase = true)
        fun isNote(path: String): Boolean = path.endsWith(".md", true) || path.endsWith(".markdown", true)
        fun isAttachableNotePath(path: String): Boolean = archivePath(path) == path && isNote(path) && !ignored(path)

        fun attachmentKind(path: String): String? = when (path.substringAfterLast('.').lowercase(Locale.ROOT)) {
            "pdf" -> "bundle-pdf"
            "canvas" -> "bundle-canvas"
            "base" -> "bundle-base"
            else -> null
        }

        fun fileKind(path: String): MarkdownBundleFileKind {
            if (isNote(path)) return MarkdownBundleFileKind.NOTE
            return when (path.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
                "png", "jpg", "jpeg", "jpe", "gif", "webp", "bmp", "avif", "heic", "heif", "svg" ->
                    MarkdownBundleFileKind.IMAGE
                "pdf" -> MarkdownBundleFileKind.PDF
                "mp3", "wav", "ogg", "oga", "m4a", "flac", "aac", "opus", "wma" ->
                    MarkdownBundleFileKind.AUDIO
                "mp4", "m4v", "mov", "webm", "mkv", "avi", "ogv" ->
                    MarkdownBundleFileKind.VIDEO
                "canvas" -> MarkdownBundleFileKind.CANVAS
                "base" -> MarkdownBundleFileKind.BASE
                else -> MarkdownBundleFileKind.OTHER
            }
        }

        internal fun ignored(path: String): Boolean = path.split('/').any {
            it == "__MACOSX" || it == "node_modules" || it.startsWith('.')
        }

        internal fun archivePath(path: String): String? {
            if (path.isEmpty() || path.length > MAX_PATH_CHARS || ':' in path || '\\' in path ||
                path.any(::unsafePathCharacter) || path.split('/').any { it.isBlank() || it == "." || it == ".." }
            ) return null
            return Normalizer.normalize(path, Normalizer.Form.NFC)
        }

        private fun normalizeTarget(folder: String, path: String): String? {
            if (path.startsWith('/') || ':' in path || '\\' in path || path.any(::unsafePathCharacter)) return null
            val parts = folder.split('/').filter(String::isNotEmpty).toMutableList()
            for (component in path.split('/')) {
                when (component) {
                    "." -> Unit
                    ".." -> if (parts.isEmpty()) return null else parts.removeAt(parts.lastIndex)
                    "" -> return null
                    else -> parts.add(component)
                }
            }
            return archivePath(parts.joinToString("/"))?.takeUnless(::ignored)
        }

        /** Check central directory size/count before ZipFile allocates it. Bundles fit classic ZIP bounds. */
        private fun checkDirectory(file: File): Int {
            if (file.length() !in 22..MAX_ARCHIVE_BYTES) invalidBundle()
            RandomAccessFile(file, "r").use { input ->
                val directory = readZipDirectoryBounds(input)
                val length = directory.length
                val offset = directory.offset
                if (directory.count !in 1..MAX_ENTRIES.toLong() || length !in 46..MAX_DIRECTORY_BYTES ||
                    offset + length != directory.endRecordOffset
                ) invalidBundle()
                val count = directory.count.toInt()
                input.seek(offset)
                val header = ByteArray(46)
                val central = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                repeat(count) {
                    input.readFully(header)
                    val flags = central.ushort(8)
                    val mode = central.ushort(40) and 0xF000
                    val nameLength = central.ushort(28)
                    val next = input.filePointer + nameLength + central.ushort(30) + central.ushort(32)
                    if (central.getInt(0) != 0x02014b50 || flags and 0x41 != 0 ||
                        header[5].toInt() in setOf(3, 19) && mode !in setOf(0, 0x4000, 0x8000) ||
                        nameLength !in 1..(MAX_PATH_CHARS * 4 + 1) || next > offset + length ||
                        central.ushort(34) != 0 || central.uint(42) >= offset
                    ) invalidBundle()
                    input.seek(next)
                }
                if (input.filePointer != offset + length) invalidBundle()
                return count
            }
        }

        /** Gate generic ZIP detection before the platform indexes attacker-controlled metadata. */
        fun checkImportDirectory(file: File) {
            RandomAccessFile(file, "r").use { input ->
                val directory = readZipDirectoryBounds(input)
                if (directory.count > 20_000L || directory.length > 16L * 1024 * 1024) invalidBundle()
            }
        }
    }
}

private data class ZipDirectoryBounds(val count: Long, val length: Long, val offset: Long, val endRecordOffset: Long)

private fun readZipDirectoryBounds(input: RandomAccessFile): ZipDirectoryBounds {
    val tailSize = minOf(input.length(), 65_557L).toInt()
    val tail = ByteArray(tailSize)
    input.seek(input.length() - tailSize)
    input.readFully(tail)
    val record = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN)
    val end = (tailSize - 22 downTo 0).firstOrNull {
        record.getInt(it) == 0x06054b50 && it + 22 + record.ushort(it + 20) == tailSize
    } ?: invalidBundle()
    if (record.ushort(end + 4) != 0 || record.ushort(end + 6) != 0) invalidBundle()
    val endPosition = input.length() - tailSize + end
    val count = record.ushort(end + 10)
    val length = record.uint(end + 12)
    val offset = record.uint(end + 16)
    if (record.ushort(end + 8) != count) invalidBundle()
    if (count != 0xffff && length != 0xffffffffL && offset != 0xffffffffL) {
        if (offset > endPosition || length > endPosition - offset) invalidBundle()
        return ZipDirectoryBounds(count.toLong(), length, offset, endPosition)
    }
    if (endPosition < 20) invalidBundle()
    fun readAt(at: Long, size: Int): ByteBuffer {
        if (at < 0 || at > endPosition - size) invalidBundle()
        val bytes = ByteArray(size)
        input.seek(at)
        input.readFully(bytes)
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    }
    val locator = readAt(endPosition - 20, 20)
    if (locator.getInt(0) != 0x07064b50 || locator.getInt(4) != 0 || locator.getInt(16) != 1) invalidBundle()
    val zip64Position = locator.getLong(8)
    val zip64 = readAt(zip64Position, 56)
    val size64 = zip64.getLong(4)
    val count64 = zip64.getLong(32)
    val length64 = zip64.getLong(40)
    val offset64 = zip64.getLong(48)
    if (zip64.getInt(0) != 0x06064b50 || zip64.getInt(16) != 0 || zip64.getInt(20) != 0 ||
        size64 < 44 || size64 != endPosition - 20 - zip64Position - 12 ||
        zip64.getLong(24) != count64 || count64 < 0 || length64 < 0 || offset64 < 0 ||
        offset64 > zip64Position || length64 > zip64Position - offset64
    ) invalidBundle()
    return ZipDirectoryBounds(count64, length64, offset64, zip64Position)
}

private fun ByteBuffer.ushort(offset: Int) = getShort(offset).toInt() and 0xffff
private fun ByteBuffer.uint(offset: Int) = getInt(offset).toLong() and 0xffffffffL

private fun unsafePathCharacter(char: Char): Boolean =
    char.isISOControl() || char in '\u202a'..'\u202e' || char in '\u2066'..'\u2069'

internal fun copyMarkdownBundleBytes(input: InputStream, output: OutputStream, limit: Long, crc: CRC32? = null, onChunk: () -> Unit = {}): Long {
    val buffer = ByteArray(32 * 1024)
    var total = 0L
    while (true) {
        val count = input.read(buffer)
        if (count < 0) return total
        if (count == 0 || count > limit - total) throw IOException("The file exceeds the size limit or could not be read.")
        output.write(buffer, 0, count)
        crc?.update(buffer, 0, count)
        total += count
        onChunk()
    }
}

private fun strictPercentDecode(value: String): String? {
    if ('%' !in value) return value
    val bytes = ByteArrayOutputStream(value.length)
    var start = 0
    while (start < value.length) {
        val next = value.indexOf('%', start).takeIf { it >= 0 } ?: value.length
        bytes.write(value.substring(start, next).encodeToByteArray())
        if (next == value.length) break
        val decoded = asciiHexDigit(value.getOrNull(next + 1)) ?: return null
        val low = asciiHexDigit(value.getOrNull(next + 2)) ?: return null
        bytes.write((decoded shl 4) or low)
        start = next + 3
    }
    return runCatching {
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
    }.getOrNull()
}

private fun asciiHexDigit(digit: Char?): Int? {
    digit ?: return null
    return when (digit) {
        in '0'..'9' -> digit - '0'
        in 'A'..'F' -> digit - 'A' + 10
        in 'a'..'f' -> digit - 'a' + 10
        else -> null
    }
}

private fun String.ancestors(): Sequence<String> = sequence {
    var index = indexOf('/')
    while (index >= 0) {
        yield(substring(0, index))
        index = indexOf('/', index + 1)
    }
}

private fun InputStream.readNBytesCompat(size: Int): ByteArray {
    val bytes = ByteArray(size)
    var read = 0
    while (read < size) {
        val count = read(bytes, read, size - read)
        if (count <= 0) break
        read += count
    }
    return if (read == size) bytes else bytes.copyOf(read)
}

private fun ByteArray.hasBytes(offset: Int, vararg prefix: Int): Boolean =
    size >= offset + prefix.size && prefix.indices.all { (this[offset + it].toInt() and 0xff) == prefix[it] }

private fun ByteArray.hasAscii(offset: Int, prefix: String): Boolean =
    size >= offset + prefix.length && prefix.indices.all { this[offset + it].toInt() == prefix[it].code }

private fun invalidBundle(): Nothing = throw IOException("This Markdown archive is invalid or exceeds its safety limits.")

internal enum class MarkdownBundleFileKind {
    NOTE,
    IMAGE,
    PDF,
    AUDIO,
    VIDEO,
    CANVAS,
    BASE,
    OTHER,
}

internal data class MarkdownBundleFileEntry(
    val path: String,
    val sizeBytes: Long,
    val kind: MarkdownBundleFileKind,
    val imageRef: String? = null,
) {
    val fileName: String get() = path.substringAfterLast('/')
    val extension: String get() = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
}

internal data class MarkdownBundleInventory(
    val notes: List<String>,
    val files: List<MarkdownBundleFileEntry>,
    val firstImageRef: String? = null,
) {
    val noteCount: Int get() = notes.size
    val otherFileCount: Int get() = files.count { it.kind != MarkdownBundleFileKind.NOTE }
}
