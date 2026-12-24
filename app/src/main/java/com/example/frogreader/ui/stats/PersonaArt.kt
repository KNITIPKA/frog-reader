package com.example.frogreader.ui.stats

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.vector.PathParser
import com.example.frogreader.R
import kotlin.random.Random

/**
 * Illustrations behind "Your reading style": a cabin with one lit window for the
 * late reader, a boat at sunset for the weekend one, a morning express for the
 * reader of short sessions.
 *
 * Their colors are the same in every theme, so text on them uses [ink] and
 * [eyebrow] instead of theme roles. The subject stays in the right third;
 * [shade] keeps the copy on the left readable.
 */
internal class PersonaArt(
    val eyebrow: Color,
    val ink: Color,
    private val sky: List<Pair<Float, Color>>,
    private val shade: Color,
    private val scene: DrawScope.() -> Unit,
) {
    /**
     * The artboard sits in the bottom right corner. Horizons continue past its left
     * edge, so a wide card shows more landscape instead of an enlarged crop.
     */
    fun background(): Modifier = Modifier.drawWithCache {
        val fit = size.height / Artboard.height
        val scale = maxOf(fit, minOf(size.width / Artboard.width, fit * MaxZoom))
        val picture = obtainGraphicsLayer().apply {
            record {
                drawRect(Brush.verticalGradient(*sky.toTypedArray()))
                clipRect {
                    withTransform({
                        translate(size.width - Artboard.width * scale, size.height - Artboard.height * scale)
                        scale(scale, scale, Offset.Zero)
                    }) { scene() }
                }
                drawRect(
                    Brush.horizontalGradient(
                        0f to shade.copy(alpha = .78f), .38f to shade.copy(alpha = .5f), .72f to shade.copy(alpha = 0f),
                    ),
                )
            }
        }
        onDrawBehind { drawLayer(picture) }
    }

    companion object {
        internal val Artboard = Size(360f, 160f)
        private const val MaxZoom = 1.25f

        fun of(style: Int): PersonaArt = when (style) {
            R.string.profile_style_weekend -> WeekendVoyager
            R.string.profile_style_sprint -> SprintReader
            else -> OneMoreChapter
        }
    }
}

/** How far the land and sea continue to the left of the artboard. */
private const val Horizon = -900f

private val OneMoreChapter by lazy {
    val moon = Offset(290f, 42f)
    val crescent = Path.combine(
        PathOperation.Difference,
        Path().apply { addOval(Rect(moon, 19f)) },
        Path().apply { addOval(Rect(moon + Offset(9f, -5f), 17.5f)) },
    )
    val peaks = land("92 L18 84 L40 93 L66 76 L88 88 L112 71 L130 82 L156 66 L176 80 L198 70 L222 86 L246 72 L262 81 L290 64 L312 80 L334 70 L360 84")
    val ridge = land("112 Q40 96 92 106 T190 98 T276 100 T360 90")
    val hill = land("134 Q70 120 140 128 T246 124 Q290 106 360 116")
    val ground = land("148 Q90 138 180 144 T300 140 T360 134")
    val smoke = shape("M312 98 C308 92 317 88 312 81 C308 75 316 71 313 63")
    PersonaArt(
        eyebrow = Color(0xFFB8F0D8),
        ink = Color(0xFFF5FBF8),
        sky = listOf(0f to Color(0xFF06121F), .42f to Color(0xFF0F2C3E), .72f to Color(0xFF2B5F69), 1f to Color(0xFF2B5F69)),
        shade = Color(0xFF06141D),
    ) {
        starField(seed = 11, count = 70, bottom = 78f, color = Color(0xFFE6F7F0), avoid = Rect(moon, 28f))
        sparkle(Offset(236f, 26f), 4.2f, Color(0xFFF3FFF9))
        sparkle(Offset(338f, 20f), 3.2f, Color(0xFFF3FFF9))
        sparkle(Offset(206f, 52f), 2.6f, Color(0xFFD9F5EA))

        glow(Color(0xFFFFE9B8), .2f, moon, 110f)
        glow(Color(0xFFFFF1CF), .34f, moon, 42f)
        drawCircle(Color(0xFF1B3A48), 18.6f, moon, .92f)
        drawPath(
            crescent,
            Brush.linearGradient(
                listOf(Color(0xFFFFFBEA), Color(0xFFFFDF9E)),
                moon + Offset(-16f, -10f), moon + Offset(10f, 18f),
            ),
        )
        cloud(Offset(318f, 60f), 74f, Color(0xFFBFE0DD), .16f)
        cloud(Offset(252f, 68f), 58f, Color(0xFFBFE0DD), .1f)

        drawPath(peaks, fade(64f, 112f, Color(0xFF234F5D), Color(0xFF3B737B)))
        drawPath(ridge, fade(90f, 134f, Color(0xFF17404B), Color(0xFF2C606A)))
        listOf(150f to 9f, 159f to 12f, 169f to 8f, 214f to 10f, 222f to 13f, 231f to 9f, 346f to 12f, 354f to 9f)
            .forEach { (x, height) -> pine(x, 103f, height, Color(0xFF143943)) }

        drawPath(hill, fade(108f, 150f, Color(0xFF0D2B35), Color(0xFF0A222B)))
        drawPath(smoke, Brush.verticalGradient(listOf(Color(0x00DCEDEA), Color(0x4DDCEDEA)), 63f, 98f), style = Stroke(2.4f, cap = StrokeCap.Round))
        cabin(Offset(288f, 117f))
        listOf(252f to 20f, 263f to 27f, 274f to 18f, 330f to 24f, 341f to 32f, 353f to 26f)
            .forEach { (x, height) -> pine(x, 121f, height, Color(0xFF081D25)) }

        drawPath(ground, fade(134f, 160f, Color(0xFF07191F), Color(0xFF051217)))
        listOf(226f to 15f, 236f to 21f, 349f to 34f, 362f to 44f).forEach { (x, height) -> pine(x, 146f, height, Color(0xFF041117)) }
    }
}

private val WeekendVoyager by lazy {
    val sea = 106f
    val sun = Offset(292f, sea - 6f)
    val farCoast = land("106 L0 101 Q50 92 96 99 T176 106 L360 106", bottom = sea)
    val headland = shape("M360 $sea L322 $sea Q332 100 340 98 T360 88 Z")
    val mainsail = shape("M246 66 Q266 84 271 107 L246 107 Z")
    val jib = shape("M242 73 Q230 92 224 107 L242 107 Z")
    val hull = shape("M220 110 L276 110 Q272 119 264 120 L231 120 Q224 118 220 110 Z")
    val gulls = shape("M196 44 q4 -4.5 7 0 q3 -4.5 7 0 M214 55 q3 -3.4 5.4 0 q2.4 -3.4 5.4 0 M330 42 q2.8 -3.2 5 0 q2.2 -3.2 5 0")
    PersonaArt(
        eyebrow = Color(0xFFFFDCCB),
        ink = Color(0xFFFFF8F4),
        sky = listOf(0f to Color(0xFF251F4B), .34f to Color(0xFF64427B), .56f to Color(0xFFC96C75), .67f to Color(0xFFFFB183), 1f to Color(0xFF241B40)),
        shade = Color(0xFF211A3D),
    ) {
        starField(seed = 5, count = 22, bottom = 34f, color = Color(0xFFFFEBDD), avoid = Rect.Zero)
        glow(Color(0xFFFFD9A3), .62f, sun, 120f)
        clipRect(left = Horizon, bottom = sea) {
            glow(Color(0xFFFFF0C4), .7f, sun, 46f)
            drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFF6D6), Color(0xFFFFC48A)), sun.y - 24f, sea), 24f, sun)
        }
        cloud(Offset(318f, 54f), 92f, Color(0xFFFFC7A6), .5f)
        cloud(Offset(228f, 40f), 78f, Color(0xFFF0A3A0), .34f)
        cloud(Offset(266f, 74f), 70f, Color(0xFFFFDDB4), .42f)
        cloud(Offset(344f, 28f), 60f, Color(0xFFC98BA8), .36f)
        drawPath(farCoast, Color(0xFF8A4F78), .8f)
        drawPath(headland, Color(0xFF5B3764))

        drawRect(
            Brush.verticalGradient(0f to Color(0xFFD98380), .16f to Color(0xFF9A5A80), .5f to Color(0xFF4D3565), 1f to Color(0xFF231B40), startY = sea, endY = 160f),
            Offset(Horizon, sea), Size(360f - Horizon, 54f),
        )
        // The sun's path widens and breaks up towards the viewer.
        val random = Random(3)
        repeat(26) { index ->
            val depth = index / 25f
            val y = sea + 1.5f + depth * depth * 47f
            val reach = 9f + depth * 26f
            val width = 8f + random.nextFloat() * (12f + depth * 16f)
            val x = sun.x + (random.nextFloat() * 2f - 1f) * reach
            drawLine(Color(0xFFFFE2AE), Offset(x - width / 2f, y), Offset(x + width / 2f, y), .8f + depth * 1.1f, StrokeCap.Round, alpha = .85f - depth * .6f)
        }
        repeat(20) {
            val y = sea + 6f + random.nextFloat() * 44f
            val x = 120f + random.nextFloat() * 240f
            drawLine(Color(0xFFF2B0A4), Offset(x, y), Offset(x + 8f + random.nextFloat() * 14f, y), .7f, StrokeCap.Round, alpha = .22f)
        }

        withTransform({ scale(1f, -.42f, Offset(248f, 119f)) }) {
            drawPath(mainsail, Color(0xFFFFC9A2), .16f)
            drawPath(jib, Color(0xFFFFC9A2), .12f)
        }
        drawLine(Color(0xFF2A1B3C), Offset(244f, 62f), Offset(244f, 111f), 1.5f, StrokeCap.Round)
        drawPath(mainsail, Brush.horizontalGradient(listOf(Color(0xFFFFF3E2), Color(0xFFFFC9A2)), 246f, 271f))
        drawPath(jib, Brush.horizontalGradient(listOf(Color(0xFFE9A79F), Color(0xFFFFE0CB)), 224f, 242f))
        drawPath(hull, fade(110f, 120f, Color(0xFF3A2350), Color(0xFF22163A)))
        drawLine(Color(0xFFFFC79C), Offset(222f, 111f), Offset(275f, 111f), 1f, StrokeCap.Round, alpha = .8f)
        drawLine(Color(0xFFFFE4CC), Offset(212f, 121f), Offset(284f, 121f), .9f, StrokeCap.Round, alpha = .5f)
        drawPath(gulls, Color(0xFF3A2450), .85f, Stroke(1.2f, cap = StrokeCap.Round))
    }
}

private val SprintReader by lazy {
    val sun = Offset(318f, 72f)
    val deck = 98f
    val peaks = land("86 L24 76 L50 88 L78 70 L100 82 L128 66 L152 80 L178 68 L204 82 L230 62 L252 76 L276 60 L300 74 L326 58 L360 76")
    val ridge = land("108 Q50 92 104 102 T214 96 T300 100 T360 92")
    val valley = land("140 Q60 124 128 132 T230 128 T360 136")
    val ground = land("150 Q80 140 170 147 T290 144 T360 148")
    val bank = shape("M96 162 Q150 146 176 122 Q194 103 214 $deck L225 $deck Q230 130 250 162 Z")
    val viaduct = Path().apply {
        addRect(Rect(206f, deck, 372f, 160f))
        var pier = 224f
        while (pier < 372f) {
            val arch = Path().apply {
                addOval(Rect(pier, deck + 6f, pier + 19f, deck + 25f))
                addRect(Rect(pier, deck + 15.5f, pier + 19f, 161f))
            }
            op(this, arch, PathOperation.Difference)
            pier += 25f
        }
    }
    val train = shape("M232 ${deck - 2f} L232 ${deck - 13f} Q232 ${deck - 15f} 234 ${deck - 15f} L322 ${deck - 15f} Q338 ${deck - 14f} 347 ${deck - 5f} Q348 ${deck - 2f} 344 ${deck - 2f} Z")
    val windscreen = shape("M326 ${deck - 12.6f} Q334 ${deck - 11.6f} 339 ${deck - 7.6f} L328 ${deck - 7.6f} Z")
    PersonaArt(
        eyebrow = Color(0xFFC3F7E2),
        ink = Color(0xFFF3FCF8),
        sky = listOf(0f to Color(0xFF0C2E30), .3f to Color(0xFF1F5F58), .56f to Color(0xFF7FBF9B), .7f to Color(0xFFE9E3A8), 1f to Color(0xFF7FBF9B)),
        shade = Color(0xFF08221F),
    ) {
        glow(Color(0xFFFFF1B5), .6f, sun, 130f)
        glow(Color(0xFFFFF9DC), .8f, sun, 34f)
        drawCircle(Color(0xFFFFFBE4), 11f, sun)
        cloud(Offset(256f, 34f), 84f, Color(0xFFDDF5DD), .32f)
        cloud(Offset(332f, 46f), 66f, Color(0xFFFFF4CC), .42f)
        cloud(Offset(200f, 54f), 52f, Color(0xFFDDF5DD), .2f)

        drawPath(peaks, fade(56f, 108f, Color(0xFF5A9C8A), Color(0xFFA8CFA4)))
        drawPath(ridge, fade(92f, 136f, Color(0xFF2F7265), Color(0xFF6FA98C)))
        listOf(176f to 9f, 184f to 12f, 193f to 8f).forEach { (x, height) -> pine(x, 100f, height, Color(0xFF28655A)) }

        drawPath(viaduct, fade(deck, 146f, Color(0xFF1B5148), Color(0xFF3F8070)))
        drawLine(Color(0xFFBFE8C9), Offset(206f, deck), Offset(372f, deck), 1.1f, alpha = .75f)
        drawPath(bank, fade(deck, 150f, Color(0xFF17483F), Color(0xFF0E332D)))

        // Slipstream: short enough to stay clear of the title.
        listOf(
            floatArrayOf(204f, 232f, deck - 12.5f, 1.9f, .85f), floatArrayOf(214f, 232f, deck - 8.5f, 1.3f, .6f),
            floatArrayOf(209f, 231f, deck - 4.5f, 1.5f, .7f), floatArrayOf(196f, 286f, deck - 19f, 1f, .55f),
            floatArrayOf(250f, 330f, deck - 22.5f, .8f, .4f),
        ).forEach { (from, to, y, width, alpha) ->
            drawLine(
                Brush.horizontalGradient(listOf(Color(0x00F0FFF6), Color(0xFFF0FFF6)), from, to),
                Offset(from, y), Offset(to, y), width, StrokeCap.Round, alpha = alpha,
            )
        }
        drawPath(train, fade(deck - 15f, deck - 2f, Color(0xFFFBFFF8), Color(0xFFB9DDCB)))
        drawRect(Color(0xFF2E9C78), Offset(232f, deck - 5.4f), Size(112f, 1.7f))
        for (car in 0..2) {
            for (window in 0..4) {
                val x = 235.5f + car * 30f + window * 5.3f
                drawRect(Color(0xFF1D4B45), Offset(x, deck - 11.8f), Size(3.7f, 4.2f))
                if ((car * 5 + window) % 4 != 2) drawRect(Color(0xFFFFD98C), Offset(x, deck - 11.8f), Size(3.7f, 4.2f), .92f)
            }
            if (car > 0) drawLine(Color(0xFF5F9686), Offset(233.4f + car * 30f, deck - 14.6f), Offset(233.4f + car * 30f, deck - 2f), .9f)
        }
        drawPath(windscreen, Color(0xFF123A36))
        glow(Color(0xFFFFF3BE), .9f, Offset(346f, deck - 4.5f), 13f)

        drawPath(valley, fade(124f, 156f, Color(0xFF12403A), Color(0xFF0C2D29)))
        listOf(238f to 15f, 248f to 21f, 259f to 14f, 322f to 13f, 332f to 18f).forEach { (x, height) -> pine(x, 135f, height, Color(0xFF0E352F)) }
        drawPath(ground, fade(140f, 160f, Color(0xFF082520), Color(0xFF051A17)))
        listOf(216f to 14f, 226f to 20f, 349f to 24f, 360f to 32f).forEach { (x, height) -> pine(x, 150f, height, Color(0xFF061D1A)) }
    }
}

private fun shape(data: String): Path = PathParser().parsePathString(data).toPath()

/** A horizon line that starts at x = 0 and is closed down to [bottom]. */
private fun land(line: String, bottom: Float = 162f): Path {
    val start = line.substringBefore(' ')
    return shape("M$Horizon $start L0 $line L372 $bottom L$Horizon $bottom Z")
}

private fun fade(top: Float, bottom: Float, from: Color, to: Color) = Brush.verticalGradient(listOf(from, to), top, bottom)

private fun DrawScope.glow(color: Color, alpha: Float, center: Offset, radius: Float) = drawCircle(
    Brush.radialGradient(
        0f to color.copy(alpha = alpha), .35f to color.copy(alpha = alpha * .42f),
        .7f to color.copy(alpha = alpha * .1f), 1f to color.copy(alpha = 0f), center = center, radius = radius,
    ),
    radius, center,
)

private fun DrawScope.starField(seed: Int, count: Int, bottom: Float, color: Color, avoid: Rect) {
    val random = Random(seed)
    repeat(count) {
        val at = Offset(random.nextFloat() * 360f, 3f + random.nextFloat() * (bottom - 3f))
        val radius = .35f + random.nextFloat() * random.nextFloat() * .8f
        val alpha = (.25f + random.nextFloat() * .6f) * (1f - at.y / bottom * .6f)
        if (!avoid.contains(at)) drawCircle(color, radius, at, alpha)
    }
}

/** A bright star with four soft rays. */
private fun DrawScope.sparkle(at: Offset, reach: Float, color: Color) {
    glow(color, .35f, at, reach * 1.3f)
    drawLine(color, at - Offset(reach, 0f), at + Offset(reach, 0f), .45f, StrokeCap.Round, alpha = .55f)
    drawLine(color, at - Offset(0f, reach), at + Offset(0f, reach), .45f, StrokeCap.Round, alpha = .55f)
    drawCircle(color, reach * .26f, at)
}

/** A long flat evening cloud made of soft overlapping lenses. */
private fun DrawScope.cloud(center: Offset, width: Float, color: Color, alpha: Float) {
    listOf(
        floatArrayOf(0f, 0f, 1f, 5f), floatArrayOf(-.2f, -2.6f, .55f, 4.6f), floatArrayOf(.2f, 2.4f, .7f, 3.6f),
    ).forEach { (dx, dy, part, height) ->
        val w = width * part
        val left = center.x + dx * width - w / 2f
        drawOval(
            Brush.horizontalGradient(0f to color.copy(alpha = 0f), .5f to color, 1f to color.copy(alpha = 0f), startX = left, endX = left + w),
            Offset(left, center.y + dy - height / 2f), Size(w, height), alpha,
        )
    }
}

private fun DrawScope.pine(x: Float, base: Float, height: Float, color: Color) {
    val half = height * .24f
    val tree = Path().apply {
        moveTo(x, base - height)
        for (tier in 1..4) {
            val y = base - height + height * tier * .235f
            lineTo(x + half * tier / 4f, y)
            lineTo(x + half * tier / 4f * .5f, y - height * .035f)
        }
        lineTo(x + height * .03f, base + 2f)
        lineTo(x - height * .03f, base + 2f)
        for (tier in 4 downTo 1) {
            val y = base - height + height * tier * .235f
            lineTo(x - half * tier / 4f * .5f, y - height * .035f)
            lineTo(x - half * tier / 4f, y)
        }
        close()
    }
    drawPath(tree, color)
}

/** The only light on the hill: somebody is still reading. */
private fun DrawScope.cabin(at: Offset) {
    val (x, y) = at
    val warm = Color(0xFFFFC76B)
    drawRect(Color(0xFF123039), Offset(x + 21f, y - 19f), Size(4f, 9f))
    drawRect(fade(y - 11f, y + 4f, Color(0xFF1B3D45), Color(0xFF112C34)), Offset(x, y - 10f), Size(29f, 14f))
    drawPath(shape("M${x - 4f} ${y - 9f} L${x + 5f} ${y - 19f} L${x + 24f} ${y - 19f} L${x + 33f} ${y - 9f} Z"), Color(0xFF0A2028))
    drawLine(Color(0xFFBFE0DD), Offset(x + 5f, y - 19f), Offset(x + 24f, y - 19f), .7f, alpha = .5f)
    glow(warm, .55f, Offset(x + 10f, y - 3f), 30f)
    drawRect(Color(0xFFFFE3A0), Offset(x + 6f, y - 6.6f), Size(8f, 6.6f))
    drawLine(Color(0xFF8A5B24), Offset(x + 10f, y - 6.6f), Offset(x + 10f, y), .7f)
    drawLine(Color(0xFF8A5B24), Offset(x + 6f, y - 3.3f), Offset(x + 14f, y - 3.3f), .7f)
    drawRect(Color(0xFF0C232B), Offset(x + 19f, y - 6f), Size(5f, 10f))
}
