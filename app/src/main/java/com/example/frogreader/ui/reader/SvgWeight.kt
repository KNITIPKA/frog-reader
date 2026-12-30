package com.example.frogreader.ui.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import coil3.Image
import coil3.asImage
import coil3.svg.Svg
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.Charset
import java.util.zip.GZIPInputStream

/**
 * An SVG may use a part of itself many times over, and that part another one. A kilobyte can so ask for billions of
 * shapes, and the renderer has no limit of its own. Here it draws for so long and no longer: every shape, group and
 * tile saves the canvas first, which is where a drawing that has used up its time is stopped.
 */
internal class PatientSvgParser(
    private val delegate: Svg.Parser = Svg.Parser.DEFAULT,
    private val limitMillis: Long = 15_000,
    private val clock: () -> Long = SystemClock::currentThreadTimeMillis,
) : Svg.Parser {
    override fun parse(source: okio.BufferedSource): Svg {
        val svg = delegate.parse(source)
        return object : Svg by svg {
            override fun asImage(width: Int, height: Int): Image {
                val bitmap = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                svg.asImage(width, height).draw(TimedCanvas(bitmap, clock() + limitMillis, clock))
                return bitmap.asImage()
            }
        }
    }
}

internal class EndlessDrawingException : RuntimeException("This drawing takes too long")

private class TimedCanvas(bitmap: Bitmap, private val end: Long, private val clock: () -> Long) : Canvas(bitmap) {
    private fun check() {
        if (clock() > end) throw EndlessDrawingException()
    }

    override fun save(): Int {
        check()
        return super.save()
    }

    override fun saveLayer(bounds: RectF?, paint: Paint?): Int {
        check()
        return super.saveLayer(bounds, paint)
    }

    override fun concat(matrix: Matrix?) {
        check()
        super.concat(matrix)
    }

    override fun drawPath(path: Path, paint: Paint) {
        check()
        super.drawPath(path, paint)
    }
}

/** What has to be seen before the renderer starts, because it happens outside the canvas: names that grow, and clips. */
internal object SvgWeight {
    private const val MAX_CLIP = 200_000L
    private const val MAX_TEXT_BYTES = 64 * 1024 * 1024
    private const val TOO_MUCH = Long.MAX_VALUE / 4

    fun isDrawable(bytes: ByteArray): Boolean {
        val plain = if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) unpacked(bytes) ?: return false else bytes
        return isDrawable(String(plain, charsetOf(plain)))
    }

    private fun unpacked(bytes: ByteArray): ByteArray? = try {
        GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (out.size() + read > MAX_TEXT_BYTES) return null
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    } catch (_: IOException) {
        null
    }

    private fun charsetOf(bytes: ByteArray): Charset = when {
        bytes.size < 2 -> Charsets.UTF_8
        bytes[0] == 0xFE.toByte() || bytes[0] == 0.toByte() -> Charsets.UTF_16BE
        bytes[0] == 0xFF.toByte() || bytes[1] == 0.toByte() -> Charsets.UTF_16LE
        else -> Charsets.UTF_8
    }

    /** What stands under one id: how many elements of its own, and which other ids it takes in, how often. */
    private class Part(val isClip: Boolean) {
        var elements = 1L
        val takes = HashMap<String, Long>()
    }

    /** A clip cut by other clips, each of them cut by others, is worked out in full before the first shape is drawn. */
    fun isDrawable(svg: String): Boolean {
        if (hasGrowingEntities(svg)) return false
        // Most drawings have no such thing, and some of them are many megabytes long.
        if (!svg.contains("clip-path", ignoreCase = true)) return true

        val parts = HashMap<String, Part>()
        // Every open element, with the part it begins or null.
        val open = ArrayDeque<Part?>()
        val named = ArrayDeque<Part>()
        var at = 0
        while (true) {
            at = svg.indexOf('<', at)
            if (at < 0 || at + 1 >= svg.length) break
            val next = svg[at + 1]
            if (next == '!' || next == '?') {
                val end = when {
                    svg.startsWith("<!--", at) -> "-->"
                    svg.startsWith("<![CDATA[", at) -> "]]>"
                    next == '?' -> "?>"
                    else -> ">"
                }
                at = svg.indexOf(end, at + 2).also { if (it < 0) return clipsEnd(parts) } + end.length
                continue
            }
            if (next == '/') {
                if (open.removeLastOrNull() != null) named.removeLast()
                at = svg.indexOf('>', at).also { if (it < 0) return clipsEnd(parts) } + 1
                continue
            }
            var end = at + 1
            while (end < svg.length && !svg[end].isWhitespace() && svg[end] != '>' && svg[end] != '/') end++
            val name = svg.substring(at + 1, end).substringAfterLast(':').lowercase()
            var id: String? = null
            val taken = ArrayList<String>(1)
            // Attributes, with quotes minded: a ">" inside a value does not end the tag.
            while (end < svg.length && svg[end] != '>') {
                val char = svg[end]
                if (char.isWhitespace() || char == '/') { end++; continue }
                val from = end
                while (end < svg.length && svg[end] != '=' && svg[end] != '>' && !svg[end].isWhitespace()) end++
                val key = svg.substring(from, end).substringAfterLast(':').lowercase()
                while (end < svg.length && svg[end].isWhitespace()) end++
                if (end >= svg.length || svg[end] != '=') { if (end == from) end++; continue }
                end++
                while (end < svg.length && svg[end].isWhitespace()) end++
                val quote = svg.getOrNull(end)
                if (quote != '"' && quote != '\'') continue
                val close = svg.indexOf(quote, end + 1)
                if (close < 0) return clipsEnd(parts)
                fun value() = svg.substring(end + 1, close)
                when (key) {
                    "id" -> id = value().trim()
                    "href" -> if (name == "use") value().trim().takeIf { it.startsWith("#") }?.let { taken += it.drop(1) }
                    "clip-path" -> URL.findAll(value()).forEach { taken += it.groupValues[1] }
                    "style" -> CLIP_STYLE.findAll(value()).forEach { taken += it.groupValues[1] }
                }
                end = close + 1
            }
            val alone = end < svg.length && svg[end - 1] == '/'
            for (part in named) {
                part.elements++
                for (target in taken) part.takes.merge(target, 1L, Long::plus)
            }
            // Parts inside parts are counted for each of them: deep nesting of names is no drawing.
            if (named.size > 256) return false
            val begun = id?.takeIf { it.isNotEmpty() }?.let { key ->
                Part(isClip = name == "clippath").also { part ->
                    for (target in taken) part.takes.merge(target, 1L, Long::plus)
                    parts[key] = part
                }
            }
            if (!alone) {
                open.addLast(begun)
                if (begun != null) named.addLast(begun)
            }
            at = end + 1
        }
        return clipsEnd(parts)
    }

    private fun clipsEnd(parts: Map<String, Part>): Boolean {
        val weights = HashMap<String, Long>()
        val path = HashSet<String>()

        /** Total of a part, or [TOO_MUCH] when it takes itself in. */
        fun weigh(id: String): Long {
            weights[id]?.let { return it }
            val part = parts[id] ?: return 0L
            if (path.size > 500 || !path.add(id)) return TOO_MUCH
            var total = part.elements
            for ((target, times) in part.takes) {
                val weight = weigh(target)
                total = minOf(TOO_MUCH, total + if (weight != 0L && times > TOO_MUCH / weight) TOO_MUCH else weight * times)
            }
            path -= id
            return total.also { weights[id] = it }
        }
        return parts.none { (id, part) -> part.isClip && weigh(id) > MAX_CLIP }
    }

    /** Names for addresses are common in drawings. One made of other names, or a long one, is there to grow. */
    private fun hasGrowingEntities(svg: String): Boolean {
        var at = svg.indexOf("<!ENTITY")
        while (at >= 0) {
            var quote: Char? = null
            var end = at
            while (true) {
                if (end >= svg.length || end - at > 1_000) return true
                val char = svg[end]
                when {
                    char == '&' -> return true
                    quote != null -> if (char == quote) quote = null
                    char == '"' || char == '\'' -> quote = char
                    char == '>' -> break
                }
                end++
            }
            at = svg.indexOf("<!ENTITY", end)
        }
        return false
    }

    private val URL = Regex("""url\(\s*['"]?#([^'")\s]+)""", RegexOption.IGNORE_CASE)
    private val CLIP_STYLE = Regex("""clip-path\s*:\s*url\(\s*['"]?#([^'")\s]+)""", RegexOption.IGNORE_CASE)
}
