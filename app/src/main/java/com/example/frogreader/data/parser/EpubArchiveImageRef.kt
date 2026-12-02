package com.example.frogreader.data.parser

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale

/**
 * Canonical, path-traversal-safe URI referencing an image entry stored inside
 * an `.epub` ZIP archive without extracting it to `cacheDir/images/`.
 *
 * Format: `epub-entry://<percent-encoded-epub-path>#<percent-encoded-entry-path>`
 *
 * Unreserved ASCII bytes (`A-Z`, `a-z`, `0-9`, `-`, `_`, `.`, `~`, `/`) are kept
 * literal so filenames and extensions (e.g. `.svg`, `.png`) stay readable and
 * match Rust's `format_epub_archive_image_ref` byte-for-byte.
 */
internal object EpubArchiveImageRef {
    const val SCHEME: String = "epub-entry"
    const val PREFIX: String = "epub-entry://"

    data class Parsed(
        val epubPath: String,
        val entryPath: String,
    ) {
        val canonicalRef: String by lazy(LazyThreadSafetyMode.NONE) {
            format(epubPath, entryPath)
        }

        val epubFile: File
            get() = File(epubPath)

        val isSvg: Boolean
            get() = entryPath.endsWith(".svg", ignoreCase = true)

        val mimeType: String?
            get() = mimeTypeForEntry(entryPath)
    }

    fun isArchiveRef(path: String): Boolean = path.startsWith(PREFIX)

    fun format(epubPath: String, entryPath: String): String {
        require(epubPath.isNotEmpty() && '\u0000' !in epubPath) { "Invalid EPUB file path" }
        require(isSafeArchivePath(entryPath) && !entryPath.endsWith('/')) {
            "Unsafe EPUB archive entry path: $entryPath"
        }
        return buildString(PREFIX.length + epubPath.length + 1 + entryPath.length) {
            append(PREFIX)
            appendPercentEncoded(this, epubPath)
            append('#')
            appendPercentEncoded(this, entryPath)
        }
    }

    fun parse(ref: String): Parsed? {
        if (!ref.startsWith(PREFIX)) return null
        val remainder = ref.substring(PREFIX.length)
        val sep = remainder.indexOf('#')
        if (sep <= 0 || sep >= remainder.lastIndex) return null
        // `#` is always percent-encoded in both components, so a second `#` is malformed.
        if (remainder.indexOf('#', sep + 1) >= 0) return null
        val epubPath = percentDecodeStrict(remainder.substring(0, sep)) ?: return null
        val entryPath = percentDecodeStrict(remainder.substring(sep + 1)) ?: return null
        if (epubPath.isEmpty() || '\u0000' in epubPath) return null
        if (!isSafeArchivePath(entryPath) || entryPath.endsWith('/')) return null
        return Parsed(epubPath = epubPath, entryPath = entryPath)
    }

    fun exists(ref: String): Boolean {
        val parsed = parse(ref) ?: return false
        return parsed.epubFile.isFile
    }

    fun readBytes(
        ref: String,
        limits: ReaderResourceLimits = ReaderResourceLimits.DEFAULT,
    ): ByteArray? = parse(ref)?.let { readBytes(it, limits) }

    fun readBytes(
        parsed: Parsed,
        limits: ReaderResourceLimits = ReaderResourceLimits.DEFAULT,
    ): ByteArray? = RustEpubPackage.readEpubEntryBytes(
        epubPath = parsed.epubPath,
        entryPath = parsed.entryPath,
        limits = limits,
    )

    fun readPrefix(
        parsed: Parsed,
        maxPrefixBytes: Int,
        limits: ReaderResourceLimits = ReaderResourceLimits.DEFAULT,
    ): ByteArray? = RustEpubPackage.readEpubEntryPrefix(
        epubPath = parsed.epubPath,
        entryPath = parsed.entryPath,
        maxPrefixBytes = maxPrefixBytes,
        limits = limits,
    )

    fun probeRasterDimensions(
        parsed: Parsed,
        limits: ReaderResourceLimits = ReaderResourceLimits.DEFAULT,
    ): Pair<Int, Int>? = RustEpubPackage.probeEpubImageDimensions(
        epubPath = parsed.epubPath,
        entryPath = parsed.entryPath,
        limits = limits,
    )

    private fun mimeTypeForEntry(entryPath: String): String? {
        val ext = entryPath.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg", "jpe" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "bmp" -> "image/bmp"
            "avif" -> "image/avif"
            "heic", "heif" -> "image/heif"
            else -> null
        }
    }

    private fun isUnreservedByte(b: Int): Boolean =
        (b in 'A'.code..'Z'.code) ||
            (b in 'a'.code..'z'.code) ||
            (b in '0'.code..'9'.code) ||
            b == '-'.code ||
            b == '_'.code ||
            b == '.'.code ||
            b == '~'.code ||
            b == '/'.code

    private fun appendPercentEncoded(out: StringBuilder, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        for (raw in bytes) {
            val b = raw.toInt() and 0xFF
            if (isUnreservedByte(b)) {
                out.append(b.toChar())
            } else {
                out.append('%')
                out.append(HEX_DIGITS[b ushr 4])
                out.append(HEX_DIGITS[b and 0x0F])
            }
        }
    }

    private fun percentDecodeStrict(value: String): String? {
        if ('%' !in value) return value
        val out = ByteArrayOutputStream(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '%') {
                if (i + 2 >= value.length) return null
                val hi = hexNibble(value[i + 1])
                val lo = hexNibble(value[i + 2])
                if (hi < 0 || lo < 0) return null
                out.write((hi shl 4) or lo)
                i += 3
            } else if (ch.code < 0x80) {
                out.write(ch.code)
                i++
            } else {
                val utf8 = ch.toString().toByteArray(Charsets.UTF_8)
                out.write(utf8)
                i++
            }
        }
        return runCatching {
            out.toByteArray().decodeToString(throwOnInvalidSequence = true)
        }.getOrNull()
    }

    private fun hexNibble(c: Char): Int = when (c) {
        in '0'..'9' -> c.code - '0'.code
        in 'a'..'f' -> c.code - 'a'.code + 10
        in 'A'..'F' -> c.code - 'A'.code + 10
        else -> -1
    }

    private val HEX_DIGITS = "0123456789ABCDEF".toCharArray()
}
