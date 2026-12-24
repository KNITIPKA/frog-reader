package com.example.frogreader.ui.reader

import androidx.compose.ui.geometry.Offset
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * In-memory model of a JSON Canvas 1.0 (`.canvas`) document (https://jsoncanvas.org/spec/1.0/).
 *
 * All geometry, node types (`text`, `file`, `link`, `group`), color presets (`"1"`..`"6"`) and hex
 * codes, group backgrounds (`cover`, `ratio`, `repeat`), file subpaths, and edge routing attributes
 * are preserved for faithful read-only rendering without ever loading remote URLs automatically.
 */
internal data class MarkdownCanvas(
    val nodes: List<MarkdownCanvasNode>,
    val edges: List<MarkdownCanvasEdge>,
)

internal sealed interface MarkdownCanvasColor {
    /** JSON Canvas 1.0 preset colors: 1=Red, 2=Orange, 3=Yellow, 4=Green, 5=Cyan, 6=Purple. */
    data class Preset(val index: Int) : MarkdownCanvasColor

    /** Explicit sRGB/ARGB color parsed from `#RGB`, `#RRGGBB`, or `#RRGGBBAA`. */
    data class Hex(val argb: Long) : MarkdownCanvasColor
}

internal enum class MarkdownCanvasNodeType { TEXT, FILE, LINK, GROUP }

internal enum class MarkdownCanvasBackgroundStyle { COVER, RATIO, REPEAT }

internal enum class MarkdownCanvasSide {
    TOP,
    RIGHT,
    BOTTOM,
    LEFT;

    companion object {
        fun parse(raw: String?): MarkdownCanvasSide? = when (raw?.trim()?.lowercase(Locale.ROOT)) {
            "top" -> TOP
            "right" -> RIGHT
            "bottom" -> BOTTOM
            "left" -> LEFT
            else -> null
        }
    }
}

internal data class MarkdownCanvasNode(
    val id: String,
    val type: MarkdownCanvasNodeType,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    /** Display text or path+subpath kept for concise summary and compatibility. */
    val label: String,
    val text: String = "",
    val file: String? = null,
    val subpath: String? = null,
    val url: String? = null,
    val color: MarkdownCanvasColor? = null,
    val background: String? = null,
    val backgroundStyle: MarkdownCanvasBackgroundStyle = MarkdownCanvasBackgroundStyle.COVER,
    val zIndex: Int = 0,
) {
    val centerX: Float get() = x + width / 2f
    val centerY: Float get() = y + height / 2f
    val right: Int get() = x + width
    val bottom: Int get() = y + height
}

internal data class MarkdownCanvasEdge(
    val id: String,
    val from: MarkdownCanvasNode,
    val to: MarkdownCanvasNode,
    val fromSide: String?,
    val toSide: String?,
    val fromArrow: Boolean,
    val toArrow: Boolean,
    val label: String?,
    val color: MarkdownCanvasColor? = null,
) {
    val resolvedFromSide: MarkdownCanvasSide
        get() = MarkdownCanvasSide.parse(fromSide) ?: inferEdgeSides(from, to, null, MarkdownCanvasSide.parse(toSide)).first

    val resolvedToSide: MarkdownCanvasSide
        get() = MarkdownCanvasSide.parse(toSide) ?: inferEdgeSides(from, to, MarkdownCanvasSide.parse(fromSide), null).second
}

internal data class CanvasEdgeCurve(
    val start: Offset,
    val control1: Offset,
    val control2: Offset,
    val end: Offset,
    val midpoint: Offset,
    val startSide: MarkdownCanvasSide,
    val endSide: MarkdownCanvasSide,
)

internal const val MAX_CANVAS_BYTES = 2 * 1024 * 1024
private const val MAX_CANVAS_NODES = 1_024
private const val MAX_CANVAS_EDGES = 2_048
private const val MAX_CANVAS_TEXT_CHARS = 32_768

internal fun parseMarkdownCanvas(source: String): MarkdownCanvas {
    require(source.length <= MAX_CANVAS_BYTES)
    requireBoundedJsonDepth(source)
    val root = Json.parseToJsonElement(source) as? JsonObject
        ?: error("Canvas root must be an object")
    val nodeEntries = root.canvasArray("nodes")
    val edgeEntries = root.canvasArray("edges")
    require(nodeEntries.size <= MAX_CANVAS_NODES && edgeEntries.size <= MAX_CANVAS_EDGES)
    val ids = mutableSetOf<String>()
    val nodes = nodeEntries.mapIndexedNotNull { index, entry ->
        val node = entry as? JsonObject ?: error("Invalid Canvas node")
        val id = node.canvasId("id")
        require(ids.add(id))
        val type = when (node.canvasString("type")) {
            "text" -> MarkdownCanvasNodeType.TEXT
            "file" -> MarkdownCanvasNodeType.FILE
            "link" -> MarkdownCanvasNodeType.LINK
            "group" -> MarkdownCanvasNodeType.GROUP
            else -> return@mapIndexedNotNull null
        }
        val x = node.canvasCoord("x", -1_000_000..1_000_000)
        val y = node.canvasCoord("y", -1_000_000..1_000_000)
        val width = node.canvasCoord("width", 1..50_000)
        val height = node.canvasCoord("height", 1..50_000)
        val color = parseCanvasColor(node.canvasString("color"))
        when (type) {
            MarkdownCanvasNodeType.TEXT -> {
                val text = requireNotNull(node.canvasString("text")).take(MAX_CANVAS_TEXT_CHARS)
                MarkdownCanvasNode(
                    id = id,
                    type = type,
                    x = x,
                    y = y,
                    width = width,
                    height = height,
                    label = text,
                    text = text,
                    color = color,
                    zIndex = index,
                )
            }

            MarkdownCanvasNodeType.GROUP -> {
                val label = node.canvasString("label").orEmpty().take(512)
                val background = node.canvasString("background")?.takeIf(::isCanvasLocalPath)
                val backgroundStyle = when (node.canvasString("backgroundStyle")?.trim()?.lowercase(Locale.ROOT)) {
                    "ratio" -> MarkdownCanvasBackgroundStyle.RATIO
                    "repeat" -> MarkdownCanvasBackgroundStyle.REPEAT
                    else -> MarkdownCanvasBackgroundStyle.COVER
                }
                MarkdownCanvasNode(
                    id = id,
                    type = type,
                    x = x,
                    y = y,
                    width = width,
                    height = height,
                    label = label,
                    color = color,
                    background = background,
                    backgroundStyle = backgroundStyle,
                    zIndex = index,
                )
            }

            MarkdownCanvasNodeType.FILE -> {
                val path = requireNotNull(node.canvasString("file"))
                if (!isCanvasLocalPath(path)) return@mapIndexedNotNull null
                val subpath = node.canvasString("subpath")
                    ?.takeIf { it.length <= 256 && it.startsWith("#") && it.none(Char::isISOControl) }
                MarkdownCanvasNode(
                    id = id,
                    type = type,
                    x = x,
                    y = y,
                    width = width,
                    height = height,
                    label = path + subpath.orEmpty(),
                    file = path,
                    subpath = subpath,
                    color = color,
                    zIndex = index,
                )
            }

            MarkdownCanvasNodeType.LINK -> {
                val url = node.canvasString("url")?.trim() ?: return@mapIndexedNotNull null
                if (!isSafeCanvasLinkUrl(url)) return@mapIndexedNotNull null
                MarkdownCanvasNode(
                    id = id,
                    type = type,
                    x = x,
                    y = y,
                    width = width,
                    height = height,
                    label = url,
                    url = url,
                    color = color,
                    zIndex = index,
                )
            }
        }
    }
    val nodesById = nodes.associateBy { it.id }
    val edgeIds = mutableSetOf<String>()
    val edges = edgeEntries.mapNotNull { entry ->
        val edge = entry as? JsonObject ?: error("Invalid Canvas edge")
        val id = edge.canvasId("id")
        require(edgeIds.add(id))
        val from = nodesById[edge.canvasId("fromNode")] ?: return@mapNotNull null
        val to = nodesById[edge.canvasId("toNode")] ?: return@mapNotNull null
        val fromSide = edge.canvasString("fromSide")?.takeIf { MarkdownCanvasSide.parse(it) != null }
        val toSide = edge.canvasString("toSide")?.takeIf { MarkdownCanvasSide.parse(it) != null }
        MarkdownCanvasEdge(
            id = id,
            from = from,
            to = to,
            fromSide = fromSide,
            toSide = toSide,
            fromArrow = edge.canvasString("fromEnd") == "arrow",
            toArrow = (edge.canvasString("toEnd") ?: "arrow") == "arrow",
            label = edge.canvasString("label")?.trim()?.takeIf { it.isNotEmpty() }?.take(256),
            color = parseCanvasColor(edge.canvasString("color")),
        )
    }
    return MarkdownCanvas(nodes, edges)
}

internal fun parseCanvasColor(raw: String?): MarkdownCanvasColor? {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (value.length == 1 && value[0] in '1'..'6') {
        return MarkdownCanvasColor.Preset(value[0] - '0')
    }
    if (!value.startsWith('#')) return null
    val hex = value.substring(1)
    if (!hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
    val argb = when (hex.length) {
        3 -> {
            val r = hex[0].digitToInt(16) * 17
            val g = hex[1].digitToInt(16) * 17
            val b = hex[2].digitToInt(16) * 17
            (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
        }
        6 -> (0xFFL shl 24) or hex.toLong(16)
        8 -> {
            val rgb = hex.substring(0, 6).toLong(16)
            val a = hex.substring(6, 8).toLong(16)
            (a shl 24) or rgb
        }
        else -> return null
    }
    return MarkdownCanvasColor.Hex(argb)
}

internal fun inferEdgeSides(
    from: MarkdownCanvasNode,
    to: MarkdownCanvasNode,
    explicitFrom: MarkdownCanvasSide?,
    explicitTo: MarkdownCanvasSide?,
): Pair<MarkdownCanvasSide, MarkdownCanvasSide> {
    if (explicitFrom != null && explicitTo != null) return explicitFrom to explicitTo
    val dx = to.centerX - from.centerX
    val dy = to.centerY - from.centerY
    val autoFrom = explicitFrom ?: if (abs(dx) >= abs(dy)) {
        if (dx >= 0f) MarkdownCanvasSide.RIGHT else MarkdownCanvasSide.LEFT
    } else {
        if (dy >= 0f) MarkdownCanvasSide.BOTTOM else MarkdownCanvasSide.TOP
    }
    val autoTo = explicitTo ?: if (abs(dx) >= abs(dy)) {
        if (dx >= 0f) MarkdownCanvasSide.LEFT else MarkdownCanvasSide.RIGHT
    } else {
        if (dy >= 0f) MarkdownCanvasSide.TOP else MarkdownCanvasSide.BOTTOM
    }
    return autoFrom to autoTo
}

internal fun MarkdownCanvasNode.anchorOffset(side: MarkdownCanvasSide): Offset = when (side) {
    MarkdownCanvasSide.TOP -> Offset(x + width / 2f, y.toFloat())
    MarkdownCanvasSide.RIGHT -> Offset((x + width).toFloat(), y + height / 2f)
    MarkdownCanvasSide.BOTTOM -> Offset(x + width / 2f, (y + height).toFloat())
    MarkdownCanvasSide.LEFT -> Offset(x.toFloat(), y + height / 2f)
}

internal fun MarkdownCanvasSide.outwardNormal(): Offset = when (this) {
    MarkdownCanvasSide.TOP -> Offset(0f, -1f)
    MarkdownCanvasSide.RIGHT -> Offset(1f, 0f)
    MarkdownCanvasSide.BOTTOM -> Offset(0f, 1f)
    MarkdownCanvasSide.LEFT -> Offset(-1f, 0f)
}

/** Computes Obsidian-style smooth cubic Bézier control points and midpoint in world space. */
internal fun computeCanvasEdgeCurve(edge: MarkdownCanvasEdge): CanvasEdgeCurve {
    val (fromSide, toSide) = inferEdgeSides(
        from = edge.from,
        to = edge.to,
        explicitFrom = MarkdownCanvasSide.parse(edge.fromSide),
        explicitTo = MarkdownCanvasSide.parse(edge.toSide),
    )
    val start = edge.from.anchorOffset(fromSide)
    val end = edge.to.anchorOffset(toSide)
    val startNormal = fromSide.outwardNormal()
    val endNormal = toSide.outwardNormal()

    val (c1, c2) = if (edge.from.id == edge.to.id && fromSide == toSide) {
        val loop = maxOf(64f, minOf(edge.from.width, edge.from.height) * 0.4f)
        val tangent = Offset(-startNormal.y, startNormal.x)
        (start + startNormal * loop + tangent * (loop * 0.65f)) to
            (end + endNormal * loop - tangent * (loop * 0.65f))
    } else {
        val dist = hypot((end.x - start.x).toDouble(), (end.y - start.y).toDouble()).toFloat()
        val handle = if (dist < 1f) {
            24f
        } else if (dist < 80f) {
            (dist * 0.45f).coerceAtLeast(8f)
        } else {
            (dist * 0.42f).coerceIn(36f, 220f)
        }
        (start + startNormal * handle) to (end + endNormal * handle)
    }

    val midpoint = Offset(
        x = 0.125f * start.x + 0.375f * c1.x + 0.375f * c2.x + 0.125f * end.x,
        y = 0.125f * start.y + 0.375f * c1.y + 0.375f * c2.y + 0.125f * end.y,
    )
    return CanvasEdgeCurve(
        start = start,
        control1 = c1,
        control2 = c2,
        end = end,
        midpoint = midpoint,
        startSide = fromSide,
        endSide = toSide,
    )
}

private fun JsonObject.canvasArray(key: String): List<JsonElement> =
    this[key]?.let { it as? JsonArray ?: error("Invalid Canvas array") } ?: emptyList()

private fun JsonObject.canvasString(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.canvasId(key: String): String =
    requireNotNull(canvasString(key)).also { require(it.isNotBlank() && it.length <= 128) }

private fun JsonObject.canvasCoord(key: String, range: IntRange): Int {
    val raw = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull
    require(raw != null && raw.isFinite())
    val rounded = raw.roundToInt()
    require(rounded in range)
    return rounded
}

private fun isCanvasLocalPath(path: String): Boolean =
    path.length in 1..1_024 &&
        path.none { it.isISOControl() || it == ':' || it == '\\' } &&
        path.split('/').all { it.isNotBlank() && it != "." && it != ".." }

private fun isSafeCanvasLinkUrl(url: String): Boolean {
    if (url.length !in 8..2_048 || url.any(Char::isISOControl) || url.any(Char::isWhitespace)) return false
    val lower = url.lowercase(Locale.ROOT)
    return lower.startsWith("https://") || lower.startsWith("http://")
}

private fun requireBoundedJsonDepth(source: String) {
    var quoted = false
    var escaped = false
    var depth = 0
    for (character in source) {
        if (quoted) {
            when {
                escaped -> escaped = false
                character == '\\' -> escaped = true
                character == '"' -> quoted = false
            }
        } else {
            when (character) {
                '"' -> quoted = true
                '[', '{' -> require(++depth <= 16)
                ']', '}' -> require(--depth >= 0)
            }
        }
    }
    require(depth == 0 && !quoted)
}
