package com.example.frogreader.ui.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp

/**
 * A thin icon kept in parts, so that it can show what its setting does: letters light up, a page turns over,
 * arrows go where they point. Outside of a tap it is an ordinary icon.
 */
@Immutable
internal class ReaderGlyph(vararg val parts: GlyphPart, val mirrored: Boolean = false)

/** [off] and [on] are the looks at rest, [push] is how far a tap throws the part before it springs back. */
@Immutable
internal class GlyphPart(
    data: String,
    val off: GlyphPose = GlyphPose(),
    val on: GlyphPose = GlyphPose(),
    val push: Offset = Offset.Zero,
    val pushTurn: Float = 0f,
    val pivot: Offset = Offset(12f, 12f),
) {
    val path: Path by lazy(LazyThreadSafetyMode.NONE) { PathParser().parsePathString(data).toPath() }
}

@Immutable
internal class GlyphPose(
    val alpha: Float = 1f, val scaleX: Float = 1f, val scaleY: Float = 1f, val turn: Float = 0f, val fill: Float = 0f,
)

/** Everything that moves is read while drawing: a tap never recomposes the panel. */
@Composable
internal fun ReaderGlyphIcon(
    glyph: ReaderGlyph,
    tint: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    on: () -> Float = { 1f },
    push: () -> Float = { 0f },
    /** Widens and heightens the whole icon while [push] lasts. */
    stretch: Offset = Offset.Zero,
    turn: () -> Float = { 0f },
) {
    val mirror = glyph.mirrored && LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.size(size)) {
        val unit = this.size.width / 24f
        val pushed = push()
        val state = on()
        val whole = turn()
        val line = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        withTransform({
            if (mirror) scale(-1f, 1f)
            scale(unit, unit, Offset.Zero)
        }) {
            for (part in glyph.parts) {
                val a = part.off
                val b = part.on
                val alpha = lerp(a.alpha, b.alpha, state).coerceIn(0f, 1f)
                withTransform({
                    if (whole != 0f) rotate(whole, Middle)
                    if (pushed != 0f) {
                        scale(1f + stretch.x * pushed, 1f + stretch.y * pushed, Middle)
                        translate(part.push.x * pushed, part.push.y * pushed)
                        rotate(part.pushTurn * pushed, Middle)
                    }
                    rotate(lerp(a.turn, b.turn, state), part.pivot)
                    scale(lerp(a.scaleX, b.scaleX, state), lerp(a.scaleY, b.scaleY, state), part.pivot)
                }) {
                    val fill = lerp(a.fill, b.fill, state)
                    if (fill > 0f) drawPath(part.path, tint, alpha = fill.coerceIn(0f, 1f))
                    drawPath(part.path, tint, alpha = alpha, style = line)
                }
            }
        }
    }
}

private val Middle = Offset(12f, 12f)
private val Faint = GlyphPose(alpha = .32f)

/** Shapes from Lucide 1.17.0 (ISC, see assets/licenses/lucide.txt); the three of spacing, justify and footnotes are drawn in its manner. */
internal object ReaderGlyphs {
    private const val Fold = "M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0"

    val Sun = ReaderGlyph(
        GlyphPart(Fold), GlyphPart("M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41"),
    )
    val Plus = ReaderGlyph(GlyphPart("M5 12h14", pushTurn = 40f), GlyphPart("M12 5v14", pushTurn = 40f))
    val Minus = ReaderGlyph(GlyphPart("M5 12h14"))
    val Wider = ReaderGlyph(GlyphPart("M9 7l-5 5 5 5", push = Offset(-2.6f, 0f)), GlyphPart("M15 7l5 5-5 5", push = Offset(2.6f, 0f)))
    val Narrower = ReaderGlyph(GlyphPart("M20 17l-5-5 5-5", push = Offset(-2.6f, 0f)), GlyphPart("M4 17l5-5-5-5", push = Offset(2.6f, 0f)))
    val Closer = ReaderGlyph(GlyphPart("M7 20l5-5 5 5", push = Offset(0f, -2.6f)), GlyphPart("M7 4l5 5 5-5", push = Offset(0f, 2.6f)))
    val Apart = ReaderGlyph(GlyphPart("M7 15l5 5 5-5", push = Offset(0f, 2.6f)), GlyphPart("M7 9l5-5 5 5", push = Offset(0f, -2.6f)))
    val More = ReaderGlyph(GlyphPart("M9 18l6-6-6-6", push = Offset(4f, 0f)), mirrored = true)

    val TextSize = ReaderGlyph(
        GlyphPart("m15 16 2.536-7.328a1.02 1.02 1 0 1 1.928 0L22 16M15.697 14h5.606M2 16l4.039-9.69a.5.5 0 0 1 .923 0L11 16M3.304 13h6.392"),
    )
    val Margins = ReaderGlyph(GlyphPart("M4 4h16M4 11h16M4 19h16M7 16l-3 3 3 3M17 16l3 3-3 3"))
    val Lines = ReaderGlyph(GlyphPart("M3 5h10M3 12h10M3 19h10M19 4v16M16 7l3-3 3 3M16 17l3 3 3-3"), mirrored = true)
    val Paragraphs = ReaderGlyph(GlyphPart("M3 3h10M3 7.5h6M3 16.5h10M3 21h6M19 6.5v11M16 9.5l3-3 3 3M16 14.5l3 3 3-3"), mirrored = true)

    val Publisher = ReaderGlyph(
        GlyphPart("M4 19.5v-15A2.5 2.5 0 0 1 6.5 2H19a1 1 0 0 1 1 1v18a1 1 0 0 1-1 1H6.5a1 1 0 0 1 0-5H20"),
        GlyphPart("M10 13h4M12 6v7M16 8V6H8v2", off = Faint),
    )
    val Justify = ReaderGlyph(
        GlyphPart("M4 4h16"),
        GlyphPart("M4 9.33h16", off = GlyphPose(scaleX = .72f), pivot = Offset(4f, 12f)),
        GlyphPart("M4 14.67h16", off = GlyphPose(scaleX = .88f), pivot = Offset(4f, 12f)),
        GlyphPart("M4 20h9"), mirrored = true,
    )
    val Hyphens = ReaderGlyph(GlyphPart("M3 19h6M3 5h18"), GlyphPart("m16 16-3 3 3 3M3 12h14.5a1 1 0 0 1 0 7H13", off = Faint), mirrored = true)
    val Initials = ReaderGlyph(
        GlyphPart("M15 5h6M15 12h6M3 19h18"),
        GlyphPart("m3 12 3.553-7.724a.5.5 0 0 1 .894 0L11 12M3.92 10h6.16", off = GlyphPose(.32f, .55f, .55f), pivot = Offset(3f, 12f)),
    )
    val Footnotes = ReaderGlyph(GlyphPart("M4 11h10M4 16h16M4 21h10"), GlyphPart("M17.5 4 20 2.5v6", on = GlyphPose(.22f)))
    val Properties = ReaderGlyph(GlyphPart("M3 5h.01M3 12h.01M3 19h.01"), GlyphPart("M8 5h13M8 12h13M8 19h13", off = Faint), mirrored = true)
    val Chapters = ReaderGlyph(
        GlyphPart("M12 7v14"),
        GlyphPart("M3 18a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1h5a4 4 0 0 1 4 4 4 4 0 0 1 4-4h5a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1h-6a3 3 0 0 0-3 3 3 3 0 0 0-3-3z"),
        GlyphPart("M12 21a3 3 0 0 1 3-3h6a1 1 0 0 0 1-1V4a1 1 0 0 0-1-1h-5a4 4 0 0 0-4 4", on = GlyphPose(scaleX = -1f)),
    )
    val Awake = ReaderGlyph(
        GlyphPart("M15 14c.2-1 .7-1.7 1.5-2.5 1-.9 1.5-2.2 1.5-3.5A6 6 0 0 0 6 8c0 1 .2 2.2 1.5 3.5.7.7 1.3 1.5 1.5 2.5", on = GlyphPose(fill = .38f)),
        GlyphPart("M9 18h6M10 22h4"),
    )
    val Invert = ReaderGlyph(
        GlyphPart("M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0"),
        GlyphPart("M12 18a6 6 0 0 0 0-12v12z", on = GlyphPose(turn = 180f)),
    )
    val Volume = ReaderGlyph(
        GlyphPart("M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z"),
        GlyphPart("M16 9a5 5 0 0 1 0 6M19.364 18.364a9 9 0 0 0 0-12.728", off = Faint),
    )
    val Bars = ReaderGlyph(GlyphPart("M7 3h10a4 4 0 0 1 4 4v10a4 4 0 0 1-4 4H7a4 4 0 0 1-4-4V7a4 4 0 0 1 4-4zM3 15h18"))
    val Grain = ReaderGlyph(
        GlyphPart(dots(5f to 5f, 19f to 5f, 12f to 12f, 5f to 19f, 19f to 19f)),
        GlyphPart(dots(12f to 5f, 5f to 12f, 19f to 12f, 12f to 19f), off = Faint),
    )

    private fun dots(vararg at: Pair<Float, Float>) = at.joinToString("") { (x, y) -> "M${x - 1} ${y}a1 1 0 1 0 2 0a1 1 0 1 0 -2 0" }
}

internal val ReaderGlyphSize = 21.dp
