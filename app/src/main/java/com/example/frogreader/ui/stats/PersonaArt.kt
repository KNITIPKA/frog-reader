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
import androidx.compose.ui.unit.LayoutDirection
import kotlin.random.Random

/**
 * Illustrations behind "Your reading style", one for every [ReadingStyle]. The first three are here, the others in
 * PersonaScenes.kt.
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
    fun background(stacked: Boolean): Modifier = Modifier.drawWithCache {
        val mirrored = layoutDirection == LayoutDirection.Rtl
        val scale = minOf(size.height / Artboard.height, size.width / Artboard.width, 1.22f * density)
        val y = size.height - Artboard.height * scale
        val picture = obtainGraphicsLayer().apply {
            record {
                drawRect(Brush.verticalGradient(*sky.toTypedArray(), startY = y))
                withTransform({ if (mirrored) scale(-1f, 1f, center) }) {
                    clipRect {
                        withTransform({
                            translate(size.width - Artboard.width * scale, y)
                            scale(scale, scale, Offset.Zero)
                        }) { scene() }
                    }
                    drawRect(
                        Brush.horizontalGradient(
                            0f to shade.copy(alpha = .91f), .42f to shade.copy(alpha = .79f),
                            .59f to shade.copy(alpha = .55f), .76f to shade.copy(alpha = 0f),
                        ),
                    )
                    if (stacked) drawRect(fade(y, y + 55 * scale, shade, shade.copy(alpha = 0f)))
                }
                printGrain()
            }
        }
        onDrawBehind { drawLayer(picture) }
    }

    companion object {
        internal val Artboard = Size(360f, 160f)

        fun of(style: ReadingStyle): PersonaArt = when (style) {
            ReadingStyle.FIRST_PAGES -> FirstPages
            ReadingStyle.NIGHT_OWL -> NightOwl
            ReadingStyle.EARLY_BIRD -> EarlyBird
            ReadingStyle.WEEKEND_VOYAGER -> WeekendVoyager
            ReadingStyle.DEEP_DIVER -> DeepDiver
            ReadingStyle.STEADY_FLAME -> SteadyFlame
            ReadingStyle.MANY_WORLDS -> ManyWorlds
            ReadingStyle.SPRINT_READER -> SprintReader
            ReadingStyle.ONE_AT_A_TIME -> OneAtATime
            ReadingStyle.ONE_MORE_CHAPTER -> OneMoreChapter
            ReadingStyle.ANYTIME_READER -> AnytimeReader
        }
    }
}

/** How far the land and sea continue to the left of the artboard. */
internal const val Horizon = -900f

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
    val sun = Offset(302f, sea - 6f)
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
        cloud(Offset(336f, 22f), 38f, Color(0xFFFFC7A6), .6f)
        cloud(Offset(250f, 32f), 34f, Color(0xFFF0A3A0), .5f)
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
    val sun = Offset(303f, 54f)
    val shore = 98f
    val peaks = land("80 L24 72 L50 84 L80 73 L123 61 L152 75 L176 68 L202 72 L234 54 L252 65 L273 62 L295 74 L310 71 L337 56 L360 65")
    val ridge = land("98 Q50 84 104 92 T214 87 T300 92 T360 84")
    val near = land("152 Q70 144 150 153 T270 157 T360 152")
    // Each hop of the stone is shorter and lower than the one before.
    val hops = listOf(Offset(246f, 131f), Offset(281f, 121f), Offset(308f, 115f), Offset(326f, 111f))
    val heights = listOf(18f, 12f, 7f)
    val stone = Offset(339f, 102f)
    val flight = hops.zipWithNext().mapIndexed { index, (from, to) ->
        Path().apply {
            moveTo(from.x, from.y)
            quadraticTo((from.x + to.x) / 2, minOf(from.y, to.y) - heights[index] * 2, to.x, to.y)
        }
    } + Path().apply {
        moveTo(hops.last().x, hops.last().y)
        quadraticTo(332f, 102f, stone.x, stone.y)
    }
    PersonaArt(
        eyebrow = Color(0xFFC3F7E2),
        ink = Color(0xFFF3FCF8),
        sky = listOf(0f to Color(0xFF0C2E30), .3f to Color(0xFF1F5F58), .5f to Color(0xFF7FBF9B), .62f to Color(0xFFE9E3A8), 1f to Color(0xFF7FBF9B)),
        shade = Color(0xFF08221F),
    ) {
        glow(Color(0xFFFFF1B5), .6f, sun, 130f)
        glow(Color(0xFFFFF9DC), .8f, sun, 34f)
        drawCircle(Color(0xFFFFFBE4), 11f, sun)
        cloud(Offset(262f, 28f), 42f, Color(0xFFDDF5DD), .5f)
        cloud(Offset(340f, 34f), 32f, Color(0xFFFFF4CC), .6f)

        drawPath(peaks, fade(52f, 100f, Color(0xFF5A9C8A), Color(0xFFA8CFA4)))
        drawPath(ridge, fade(84f, 110f, Color(0xFF2F7265), Color(0xFF4C8E79)))
        listOf(176f to 8f, 184f to 11f, 193f to 7f, 262f to 8f, 270f to 11f, 352f to 12f).forEach { (x, height) -> pine(x, 92f, height, Color(0xFF28655A)) }

        drawRect(fade(shore, 160f, Color(0xFF6FB49A), Color(0xFF154A44)), Offset(Horizon, shore), Size(372f - Horizon, 62f))
        // The sun on the water, broken by small waves.
        listOf(101f to 15f, 105f to 10f, 109.5f to 17f, 115f to 9f, 121f to 13f, 128f to 8f, 136f to 11f).forEachIndexed { index, (y, half) ->
            drawLine(
                Color(0xFFFFF6CF), Offset(sun.x - half + index % 3 * 2f, y), Offset(sun.x + half - index % 2 * 3f, y), 1.3f, StrokeCap.Round,
                alpha = .62f - index * .06f,
            )
        }
        listOf(112f to 228f, 119f to 188f, 126f to 262f, 134f to 292f, 142f to 236f).forEach { (y, x) ->
            drawLine(Color(0xFFC9F0DC), Offset(x, y), Offset(x + 20f, y), .8f, StrokeCap.Round, alpha = .28f)
        }

        hops.forEachIndexed { index, hop ->
            val size = .85f - index * .15f
            for (ring in 0..2) {
                val wide = (7f + ring * 7f) * size
                drawOval(
                    Color(0xFFF0FFF6), Offset(hop.x - wide, hop.y - wide * .24f), Size(wide * 2, wide * .48f),
                    alpha = .8f - ring * .24f, style = Stroke(1.05f - ring * .2f),
                )
            }
        }
        flight.forEachIndexed { index, arc ->
            drawPath(arc, Color(0xFFFFFDE8), .5f + index * .09f, Stroke(1.15f, cap = StrokeCap.Round))
        }
        drawOval(Color(0xFF123A36), Offset(stone.x - 4.4f, stone.y - 2.4f), Size(8.8f, 4.8f))
        drawOval(Color(0xFF9ED2BD), Offset(stone.x - 3f, stone.y - 2f), Size(5.4f, 1.7f), alpha = .8f)

        drawPath(near, fade(144f, 160f, Color(0xFF082520), Color(0xFF051A17)))
        listOf(349f to 22f, 360f to 30f).forEach { (x, height) -> pine(x, 157f, height, Color(0xFF061D1A)) }
        // Reeds at the near shore.
        listOf(floatArrayOf(214f, 14f, 3f), floatArrayOf(219f, 19f, 1f), floatArrayOf(224f, 12f, 4f), floatArrayOf(331f, 13f, -3f), floatArrayOf(335f, 17f, -1f))
            .forEach { (x, height, lean) -> drawLine(Color(0xFF061D1A), Offset(x, 158f), Offset(x + lean, 156f - height), 1.1f, StrokeCap.Round) }
    }
}

internal fun shape(data: String): Path = PathParser().parsePathString(data).toPath()

/** A horizon line that starts at x = 0 and is closed down to [bottom]. */
internal fun land(line: String, bottom: Float = 162f): Path {
    val start = line.substringBefore(' ')
    return shape("M$Horizon $start L0 $line L372 $bottom L$Horizon $bottom Z")
}

internal fun fade(top: Float, bottom: Float, from: Color, to: Color) = Brush.verticalGradient(listOf(from, to), top, bottom)

internal fun DrawScope.glow(color: Color, alpha: Float, center: Offset, radius: Float) = drawCircle(
    Brush.radialGradient(
        0f to color.copy(alpha = alpha), .35f to color.copy(alpha = alpha * .42f),
        .7f to color.copy(alpha = alpha * .1f), 1f to color.copy(alpha = 0f), center = center, radius = radius,
    ),
    radius, center,
)

internal fun DrawScope.starField(seed: Int, count: Int, bottom: Float, color: Color, avoid: Rect) {
    val random = Random(seed)
    repeat(count) {
        val at = Offset(random.nextFloat() * 360f, 3f + random.nextFloat() * (bottom - 3f))
        val radius = .35f + random.nextFloat() * random.nextFloat() * .8f
        val alpha = (.25f + random.nextFloat() * .6f) * (1f - at.y / bottom * .6f)
        if (!avoid.contains(at)) drawCircle(color, radius, at, alpha)
    }
}

/** A bright star with four soft rays. */
internal fun DrawScope.sparkle(at: Offset, reach: Float, color: Color) {
    glow(color, .35f, at, reach * 1.3f)
    drawLine(color, at - Offset(reach, 0f), at + Offset(reach, 0f), .45f, StrokeCap.Round, alpha = .55f)
    drawLine(color, at - Offset(0f, reach), at + Offset(0f, reach), .45f, StrokeCap.Round, alpha = .55f)
    drawCircle(color, reach * .26f, at)
}

/** A bank of clouds with a low trailing edge. */
internal fun DrawScope.cloud(center: Offset, width: Float, color: Color, alpha: Float) {
    withTransform({
        translate(center.x - width * .5f, center.y)
        scale(width / 60f, width / 60f, Offset.Zero)
    }) {
        drawPath(shape("M0 6 Q3 2 13 2 C15 -2 19 -3 23 -2 C28 -11 40 -10 43 0 Q51 -1 53 4 L60 6 Z"), color, alpha)
        drawLine(color, Offset(7f, 8.6f), Offset(28f, 8.6f), .95f, StrokeCap.Round, alpha = alpha * .68f)
    }
}

internal fun DrawScope.pine(x: Float, base: Float, height: Float, color: Color) {
    val half = height * .21f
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
