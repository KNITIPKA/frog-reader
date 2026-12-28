package com.example.frogreader.ui.stats

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.random.Random

/** A paper plane that has just left the hand. */
internal val FirstPages by lazy {
    val far = land("116 Q60 98 128 108 T236 102 T360 96")
    val middle = land("130 Q80 112 150 122 T270 116 T360 112")
    val near = land("147 Q100 134 190 143 T360 134")
    val trail = shape("M206 136 C236 146 262 132 258 112 C254 96 234 100 240 114 C247 130 282 112 300 74")
    PersonaArt(
        eyebrow = Color(0xFFFFE1D2),
        ink = Color(0xFFFFFAF7),
        sky = listOf(0f to Color(0xFF3C4F86), .4f to Color(0xFF7E83B8), .66f to Color(0xFFE7AFAE), .8f to Color(0xFFFFDCB8), 1f to Color(0xFFFFDCB8)),
        shade = Color(0xFF263259),
    ) {
        glow(Color(0xFFFFE9C4), .6f, Offset(330f, 96f), 120f)
        cloud(Offset(232f, 32f), 42f, Color(0xFFFFFFFF), .55f)
        cloud(Offset(344f, 84f), 30f, Color(0xFFFFF1E4), .6f)
        drawPath(far, fade(94f, 124f, Color(0xFF9A8FBC), Color(0xFFC79FB4)))
        drawPath(middle, fade(110f, 146f, Color(0xFF6A6BA0), Color(0xFF8576A2)))
        drawPath(near, fade(132f, 160f, Color(0xFF3B4778), Color(0xFF2D3763)))
        drawPath(
            trail, Color(0xFFFFFFFF), .75f,
            Stroke(1.5f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.5f, 5f))),
        )
        rotate(-8f, Offset(304f, 60f)) {
            drawPath(shape("M334 36 L276 58 L293 66 Z"), Color(0xFFFFFFFF))
            drawPath(shape("M334 36 L293 66 L296 84 L304 71 Z"), Color(0xFFC9CFE8))
            drawPath(shape("M334 36 L304 71 L320 80 Z"), Color(0xFFF1F2FB))
            drawPath(shape("M293 66 L296 84 L304 71 Z"), Color(0xFF99A2CB))
        }
    }
}

/** An owl on a branch in front of a moon that fills half the sky. */
internal val NightOwl by lazy {
    val moon = Offset(288f, 66f)
    val hills = land("138 Q70 122 140 132 T260 128 T360 120")
    val branch = shape("M372 98 C346 104 318 108 288 107 C268 106 250 110 236 116 C250 113 268 111 288 112 C320 114 348 112 372 108 Z")
    val body = shape("M288 62 C277 62 270 70 270 82 C270 96 278 108 288 108 C298 108 306 96 306 82 C306 70 299 62 288 62 Z")
    val head = shape("M272 52 C274 57 277 55 281 54 C285 53 291 53 295 54 C299 55 302 57 304 52 C307 60 306 74 288 75 C270 74 269 60 272 52 Z")
    PersonaArt(
        eyebrow = Color(0xFFD9D3FF),
        ink = Color(0xFFF8F6FF),
        sky = listOf(0f to Color(0xFF0B0B24), .5f to Color(0xFF1D1C4A), .85f to Color(0xFF39346F), 1f to Color(0xFF39346F)),
        shade = Color(0xFF0A0A20),
    ) {
        starField(seed = 21, count = 80, bottom = 118f, color = Color(0xFFE9E6FF), avoid = Rect(moon, 50f))
        sparkle(Offset(212f, 34f), 3.6f, Color(0xFFF4F1FF))
        sparkle(Offset(350f, 22f), 2.8f, Color(0xFFF4F1FF))
        glow(Color(0xFFFFEFC2), .34f, moon, 112f)
        drawCircle(Brush.linearGradient(listOf(Color(0xFFFFF8DF), Color(0xFFF1D79B)), moon - Offset(30f, 34f), moon + Offset(30f, 38f)), 45f, moon)
        for ((x, y, r) in listOf(Triple(258f, 52f, 6f), Triple(316f, 44f, 4.5f), Triple(322f, 82f, 7f), Triple(262f, 86f, 3.6f)))
            drawCircle(Color(0xFFDDBE80), r, Offset(x, y), .38f)
        drawPath(hills, fade(118f, 160f, Color(0xFF17163A), Color(0xFF0B0B22)))

        val dark = Color(0xFF12112C)
        drawPath(branch, dark)
        drawLine(dark, Offset(330f, 109f), Offset(346f, 92f), 2.2f, StrokeCap.Round)
        for ((x, y, turn) in listOf(Triple(346f, 90f, -35f), Triple(240f, 114f, 20f), Triple(256f, 110f, -20f), Triple(338f, 100f, 30f)))
            rotate(turn, Offset(x, y)) { drawOval(dark, Offset(x - 2.6f, y - 9f), Size(5.2f, 10f)) }
        // The tail hangs below the branch.
        drawPath(shape("M281 100 L284 124 L288 119 L292 124 L295 100 Z"), dark)
        drawPath(body, Color(0xFF211F47))
        drawPath(shape("M271 78 C266 90 272 104 281 107 C276 98 275 88 277 78 Z"), dark)
        drawPath(shape("M305 78 C310 90 304 104 295 107 C300 98 301 88 299 78 Z"), dark)
        for (row in 0..2) for (feather in -1..1) drawArc(
            Color(0xFF6E68A8), 20f, 140f, false, Offset(284f + feather * 6f + (row % 2) * 1.5f - .8f, 80f + row * 6f), Size(5.4f, 5f), .7f, Stroke(.9f, cap = StrokeCap.Round),
        )
        drawPath(head, Color(0xFF2A2856))
        for (x in listOf(280.6f, 295.4f)) {
            glow(Color(0xFFFFC95E), .5f, Offset(x, 64f), 13f)
            drawCircle(Color(0xFFFFD677), 5.2f, Offset(x, 64f))
            drawCircle(Color(0xFF15132F), 2.7f, Offset(x, 64f))
            drawCircle(Color(0xFFFFFFFF), .8f, Offset(x + 1f, 62.8f))
        }
        drawPath(shape("M286 67 L290 67 L288 72 Z"), Color(0xFFE5A24B))
        for (x in listOf(281f, 293f)) drawLine(Color(0xFFE5A24B), Offset(x, 107f), Offset(x + 3f, 107f), 2.4f, StrokeCap.Round)
    }
}

/** The first song of the day from a flowering branch. */
internal val EarlyBird by lazy {
    val sun = Offset(258f, 104f)
    val far = land("108 Q50 92 116 102 T226 98 T360 92")
    val near = land("140 Q90 122 180 134 T360 124")
    PersonaArt(
        eyebrow = Color(0xFFFFE6C9),
        ink = Color(0xFFFFFBF5),
        sky = listOf(0f to Color(0xFF2F5C7E), .32f to Color(0xFF6E9DAF), .54f to Color(0xFFF2C6A2), .68f to Color(0xFFFFE3A9), 1f to Color(0xFFFFE3A9)),
        shade = Color(0xFF1C3C54),
    ) {
        glow(Color(0xFFFFF3C9), .85f, sun, 128f)
        // Rays behind the hills.
        for (turn in -70..70 step 20) rotate(turn.toFloat(), sun) {
            drawPath(shape("M258 104 L250 0 L266 0 Z"), Brush.verticalGradient(listOf(Color(0x00FFF6D8), Color(0x59FFF6D8)), 10f, 104f))
        }
        drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFFBE6), Color(0xFFFFD98E)), 82f, 118f), 21f, sun)
        cloud(Offset(226f, 34f), 42f, Color(0xFFFFF0DF), .6f)
        cloud(Offset(338f, 40f), 36f, Color(0xFFFFF5E2), .6f)
        drawPath(far, fade(90f, 124f, Color(0xFF7FA79B), Color(0xFFA9BD98)))
        drawPath(near, fade(122f, 160f, Color(0xFF3F7467), Color(0xFF214B4C)))
        listOf(196f to 9f, 204f to 13f, 213f to 8f).forEach { (x, height) -> pine(x, 134f, height, Color(0xFF2C5D57)) }

        val bark = Color(0xFF2B3B46)
        drawPath(shape("M372 74 C348 84 326 92 300 93 C288 94 278 98 270 103 C280 99 290 97 301 98 C328 99 350 94 372 86 Z"), bark)
        drawLine(bark, Offset(338f, 90f), Offset(352f, 110f), 2f, StrokeCap.Round)
        for ((x, y) in listOf(272f to 100f, 283f to 104f, 344f to 96f, 353f to 112f, 334f to 101f, 356f to 74f)) {
            for (petal in 0 until 5) rotate(petal * 72f, Offset(x, y)) { drawOval(Color(0xFFFFE9E6), Offset(x - 1.7f, y - 5.6f), Size(3.4f, 5f)) }
            drawCircle(Color(0xFFF2A66B), 1.3f, Offset(x, y))
        }
        // A robin with its beak open.
        drawPath(shape("M330 88 L350 97 L344 101 L324 92 Z"), Color(0xFF3C4C5A))
        drawPath(shape("M298 62 C300 54 312 52 317 60 C330 64 337 76 332 88 C326 95 311 95 304 87 C299 81 297 70 298 62 Z"), Color(0xFF5B6B78))
        drawPath(shape("M299 64 C297 72 299 82 305 88 C311 93 318 92 320 86 C321 76 311 68 299 64 Z"), Color(0xFFF08A4B))
        drawPath(shape("M314 70 C324 70 333 78 334 90 C324 90 315 82 314 70 Z"), Color(0xFF3C4C5A))
        drawPath(shape("M299 60 L289 55 L298 63 Z M298 64 L290 66 L299 66 Z"), Color(0xFFF7C15C))
        drawCircle(Color(0xFF14202A), 1.7f, Offset(304.5f, 60.5f))
        drawCircle(Color(0xFFFFFFFF), .55f, Offset(305f, 60f))
        for (x in listOf(311f, 319f)) drawLine(bark, Offset(x, 91f), Offset(x + 1f, 96f), 1.1f, StrokeCap.Round)
        // Its song.
        for ((index, reach) in listOf(9f, 15f, 21f).withIndex()) drawArc(
            Color(0xFFFFFFFF), 160f, 50f, false, Offset(288f - reach, 59f - reach), Size(reach * 2, reach * 2), .85f - index * .22f, Stroke(1.3f, cap = StrokeCap.Round),
        )
    }
}

/** Far below the surface, where a whale passes and nothing else happens. */
internal val DeepDiver by lazy {
    val whale = shape("M216 92 C222 70 252 58 284 62 C306 65 322 76 334 78 C338 70 340 62 350 58 C350 66 348 72 346 77 C352 78 358 80 362 86 C352 87 344 88 337 86 C324 98 300 112 266 112 C240 112 220 106 216 92 Z")
    val belly = shape("M217 95 C236 100 270 101 300 90 C286 105 262 112 250 112 C234 110 221 104 217 95 Z")
    val floor = land("150 Q60 140 130 146 T250 143 T360 138")
    PersonaArt(
        eyebrow = Color(0xFFB9F3F5),
        ink = Color(0xFFF3FEFF),
        sky = listOf(0f to Color(0xFF3FA9B8), .22f to Color(0xFF1F7C97), .6f to Color(0xFF0F4569), 1f to Color(0xFF08243F)),
        shade = Color(0xFF062034),
    ) {
        for ((x, wide, alpha) in listOf(Triple(196f, 16f, .16f), Triple(232f, 26f, .24f), Triple(276f, 18f, .2f), Triple(314f, 30f, .22f), Triple(350f, 14f, .14f)))
            drawPath(
                shape("M$x -4 L${x + wide} -4 L${x + wide * 1.9f - 34f} 150 L${x - 46f} 150 Z"),
                Brush.verticalGradient(listOf(Color(0xFFE2FFFA).copy(alpha = alpha), Color(0x00E2FFFA)), 0f, 146f),
            )
        val random = Random(9)
        repeat(46) { drawCircle(Color(0xFFD8FBFF), .4f + random.nextFloat() * .7f, Offset(120f + random.nextFloat() * 240f, random.nextFloat() * 150f), .2f + random.nextFloat() * .3f) }
        // A shoal turning away from it.
        listOf(205f to 44f, 215f to 38f, 222f to 47f, 231f to 41f, 239f to 34f, 246f to 45f, 212f to 53f, 229f to 53f).forEach { (x, y) ->
            drawPath(shape("M$x $y q5 -3 9 0 l3 -2 l0 4 l-3 -2 q-4 3 -9 0 Z"), Color(0xFFCFF7F4), .62f)
        }
        drawPath(whale, fade(58f, 114f, Color(0xFF4C8FB0), Color(0xFF1B4C73)))
        drawPath(belly, Brush.verticalGradient(listOf(Color(0xFFCDEBF0), Color(0xFF7FB6CB)), 92f, 112f), .9f)
        clipPath(belly) {
            for (line in 0..5) drawPath(shape("M214 ${98 + line * 3} Q250 ${106 + line * 3} 300 ${92 + line * 3.4f}"), Color(0xFF4F8CA8), .6f, Stroke(.7f))
        }
        drawPath(shape("M262 96 C262 110 254 122 242 126 C244 114 246 104 250 97 Z"), Color(0xFF1A466B))
        drawPath(shape("M218 89 Q230 94 240 90"), Color(0xFF123A5A), style = Stroke(1.1f, cap = StrokeCap.Round))
        drawCircle(Color(0xFF0A2136), 1.7f, Offset(244f, 85f))
        drawCircle(Color(0xFFFFFFFF), .6f, Offset(244.5f, 84.5f))
        listOf(Triple(208f, 78f, 2.2f), Triple(203f, 68f, 1.5f), Triple(210f, 62f, 1.1f), Triple(334f, 122f, 1.8f), Triple(338f, 112f, 1.2f)).forEach { (x, y, r) ->
            drawCircle(Color(0xFFE9FFFF), r, Offset(x, y), .75f, Stroke(.7f))
        }
        drawPath(floor, fade(138f, 160f, Color(0xFF0A2F4C), Color(0xFF051A2E)))
        listOf(Triple(308f, 26f, 4f), Triple(316f, 34f, -5f), Triple(324f, 22f, 4f), Triple(346f, 30f, 5f), Triple(353f, 20f, -4f), Triple(208f, 15f, 3f)).forEach { (x, height, lean) ->
            drawPath(shape("M$x 156 q$lean ${-height / 4} 0 ${-height / 2} q${-lean} ${-height / 4} 0 ${-height / 2}"), Color(0xFF0E4A5C), style = Stroke(2.4f, cap = StrokeCap.Round))
        }
    }
}

/** A campfire that has not gone out. */
internal val SteadyFlame by lazy {
    val fire = Offset(284f, 128f)
    val trees = land("112 L14 96 L26 110 L42 88 L58 108 L78 92 L94 110 L114 84 L130 106 L150 90 L166 108 L186 86 L204 106 L222 90 L240 108 L262 82 L280 104 L300 86 L318 106 L338 80 L360 102")
    val ground = land("134 Q90 126 180 131 T360 126")
    PersonaArt(
        eyebrow = Color(0xFFFFDCA8),
        ink = Color(0xFFFFF9F0),
        sky = listOf(0f to Color(0xFF1A1424), .45f to Color(0xFF46263A), .75f to Color(0xFF8A4238), 1f to Color(0xFF8A4238)),
        shade = Color(0xFF190F18),
    ) {
        starField(seed = 8, count = 46, bottom = 66f, color = Color(0xFFFFEFDC), avoid = Rect.Zero)
        drawPath(trees, fade(80f, 132f, Color(0xFF4A2632), Color(0xFF331B27)))
        glow(Color(0xFFFFB45A), .75f, fire - Offset(0f, 22f), 92f)
        listOf(208f to 46f, 222f to 58f, 238f to 40f, 334f to 52f, 350f to 72f).forEach { (x, height) -> pine(x, 132f, height, Color(0xFF1F121B)) }
        drawPath(ground, fade(126f, 160f, Color(0xFF3A1F20), Color(0xFF160D14)))
        drawOval(
            Brush.radialGradient(listOf(Color(0xB3FFB055), Color(0x00FFB055)), fire + Offset(0f, 5f), 62f), fire + Offset(-62f, -9f), Size(124f, 28f),
        )
        drawPath(shape("M284 72 C290 86 304 94 304 111 C304 124 295 131 284 131 C273 131 264 124 264 111 C264 101 271 98 273 88 C279 92 282 84 284 72 Z"), fade(72f, 131f, Color(0xFFFF9A3D), Color(0xFFE4572E)))
        drawPath(shape("M285 90 C288 100 297 104 297 115 C297 125 291 130 284 130 C277 130 271 125 271 116 C271 108 277 106 278 99 C282 101 284 97 285 90 Z"), fade(90f, 130f, Color(0xFFFFD25E), Color(0xFFFF9F3F)))
        drawPath(shape("M285 106 C287 111 291 114 291 120 C291 126 288 129 284 129 C280 129 277 126 277 121 C277 116 283 113 285 106 Z"), Color(0xFFFFF6D0))
        for ((turn, tone) in listOf(14f to Color(0xFF5A3224), -14f to Color(0xFF6E3E2A))) rotate(turn, fire + Offset(0f, 4f)) {
            drawRoundRect(tone, fire + Offset(-27f, 1f), Size(54f, 6.4f), androidx.compose.ui.geometry.CornerRadius(3.2f))
            drawCircle(Color(0xFFC98A5B), 2.5f, fire + Offset(if (turn > 0) 24f else -24f, 4.2f))
        }
        val random = Random(4)
        repeat(18) {
            val rise = random.nextFloat()
            drawCircle(Color(0xFFFFCF7A), .6f + random.nextFloat() * .7f, Offset(284f + (random.nextFloat() - .5f) * (18f + rise * 54f), 82f - rise * 66f), .95f - rise * .6f)
        }
    }
}

/** Several worlds in one sky, none of them the largest. */
internal val ManyWorlds by lazy {
    val ringed = Offset(296f, 54f)
    val dunes = land("136 Q60 118 130 130 T246 124 Q300 112 360 126")
    val front = land("150 Q110 136 200 146 T360 140")
    fun DrawScope.world(at: Offset, radius: Float, light: Color, dark: Color) {
        glow(light, .28f, at, radius * 2.1f)
        drawCircle(Brush.radialGradient(0f to light, .55f to light, 1f to dark, center = at - Offset(radius * .4f, radius * .45f), radius = radius * 1.75f), radius, at)
    }
    PersonaArt(
        eyebrow = Color(0xFFF7D2F2),
        ink = Color(0xFFFFF8FE),
        sky = listOf(0f to Color(0xFF150F33), .45f to Color(0xFF3B1F5E), .8f to Color(0xFF8C3F7D), 1f to Color(0xFFD0718A)),
        shade = Color(0xFF150D2C),
    ) {
        starField(seed = 33, count = 90, bottom = 116f, color = Color(0xFFFCEBFF), avoid = Rect(ringed, 26f))
        sparkle(Offset(222f, 22f), 3.6f, Color(0xFFFFF4FF))
        sparkle(Offset(346f, 96f), 2.8f, Color(0xFFFFF4FF))

        val ring = Stroke(3.4f)
        val oval = Offset(ringed.x - 40f, ringed.y - 9f) to Size(80f, 18f)
        rotate(-18f, ringed) { drawArc(Color(0xFFFFDDB0), 180f, 180f, false, oval.first, oval.second, .8f, ring) }
        world(ringed, 23f, Color(0xFFFFC58A), Color(0xFFB4506A))
        clipPath(Path().apply { addOval(Rect(ringed, 23f)) }) {
            rotate(-18f, ringed) {
                for ((y, alpha) in listOf(-11f to .22f, -3f to .3f, 9f to .2f)) drawRect(Color(0xFFFFF0CF), Offset(ringed.x - 26f, ringed.y + y), Size(52f, 3.4f), alpha)
            }
        }
        rotate(-18f, ringed) {
            drawArc(Color(0xFFFFE7C4), 0f, 180f, false, oval.first, oval.second, .95f, ring)
            drawArc(Color(0xFFB0607A), 0f, 180f, false, oval.first + Offset(5f, 1.4f), Size(70f, 13f), .5f, Stroke(1f))
        }
        world(Offset(231f, 70f), 13f, Color(0xFF9FE3DC), Color(0xFF2E6E8E))
        world(Offset(345f, 28f), 8f, Color(0xFFD9C4FF), Color(0xFF6A4CA6))
        world(Offset(258f, 28f), 5f, Color(0xFFFFE7EF), Color(0xFFC77597))
        world(Offset(334f, 100f), 10f, Color(0xFFFF9FA8), Color(0xFF8E2F61))

        drawPath(dunes, fade(112f, 154f, Color(0xFF6A2D69), Color(0xFF3A1B4C)))
        drawPath(front, fade(136f, 160f, Color(0xFF2B1540), Color(0xFF170C28)))
        // A telescope left pointing at them.
        val stand = Offset(288f, 124f)
        for (foot in listOf(274f, 289f, 302f)) drawLine(Color(0xFF12091F), stand, Offset(foot, 148f), 2.2f, StrokeCap.Round)
        val metal = Brush.verticalGradient(listOf(Color(0xFFFFE9F4), Color(0xFFB98BB8), Color(0xFF6B4679)), stand.y - 6f, stand.y + 6f)
        rotate(-52f, stand) {
            fun tube(from: Float, to: Float, half: Float) =
                drawRoundRect(metal, stand + Offset(from, -half), Size(to - from, half * 2), androidx.compose.ui.geometry.CornerRadius(1.4f))
            tube(-22f, -15f, 2f)
            tube(-16f, 4f, 3.4f)
            tube(3f, 24f, 5f)
            tube(22f, 27f, 6.2f)
        }
        drawCircle(Color(0xFF12091F), 3f, stand)
    }
}

/** One light, one direction. */
internal val OneAtATime by lazy {
    val sea = 116f
    val lamp = Offset(302f, 47f)
    val rock = shape("M252 $sea C262 104 278 106 284 98 C294 92 314 92 322 98 C332 102 344 104 372 108 L372 130 L246 130 Z")
    PersonaArt(
        eyebrow = Color(0xFFCFE4FF),
        ink = Color(0xFFF7FBFF),
        sky = listOf(0f to Color(0xFF10213F), .4f to Color(0xFF2B4A74), .64f to Color(0xFF7391AE), .725f to Color(0xFFD9C3B4), 1f to Color(0xFFD9C3B4)),
        shade = Color(0xFF0E1C35),
    ) {
        starField(seed = 14, count = 40, bottom = 56f, color = Color(0xFFEAF3FF), avoid = Rect(lamp, 20f))
        cloud(Offset(246f, 88f), 36f, Color(0xFFE6D3CB), .45f)
        cloud(Offset(342f, 72f), 30f, Color(0xFFBFD0E2), .45f)
        drawRect(fade(sea, 160f, Color(0xFF6D8AA5), Color(0xFF14294A)), Offset(Horizon, sea), Size(372f - Horizon, 46f))
        drawPath(
            shape("M302 45 L150 8 L150 62 L302 49 Z"),
            Brush.horizontalGradient(0f to Color(0x00FFF1BF), .55f to Color(0x40FFF1BF), 1f to Color(0xD9FFF1BF), startX = 150f, endX = 302f),
        )
        val random = Random(6)
        repeat(26) {
            val y = sea + 3f + random.nextFloat() * 40f
            val x = 130f + random.nextFloat() * 230f
            drawLine(Color(0xFFD8E7F4), Offset(x, y), Offset(x + 8f + random.nextFloat() * 16f, y), .8f, StrokeCap.Round, alpha = .28f)
        }
        // The light on the water right under the beam.
        repeat(7) { index ->
            val y = sea + 3f + index * 3.4f
            drawLine(Color(0xFFFFEFC0), Offset(204f - index * 3f, y), Offset(230f + index * 2f, y), 1.1f, StrokeCap.Round, alpha = .55f - index * .06f)
        }
        drawPath(rock, fade(92f, 130f, Color(0xFF2A3B57), Color(0xFF14213A)))
        val tower = shape("M294.5 57 L309.5 57 L314 98 L290 98 Z")
        drawPath(tower, Brush.horizontalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFB9C7DA)), 290f, 314f))
        clipPath(tower) {
            drawRect(Brush.horizontalGradient(listOf(Color(0xFFE4574F), Color(0xFFA8323C)), 290f, 314f), Offset(286f, 65f), Size(32f, 9f))
            drawRect(Brush.horizontalGradient(listOf(Color(0xFFE4574F), Color(0xFFA8323C)), 290f, 314f), Offset(286f, 83f), Size(32f, 9f))
        }
        drawRect(Color(0xFF1B2A44), Offset(291.5f, 54.4f), Size(21f, 3f))
        glow(Color(0xFFFFE7A0), .95f, lamp, 34f)
        drawRect(Color(0xFFFFF6D2), Offset(296.5f, 42f), Size(11f, 12.4f))
        for (x in listOf(296.5f, 302f, 307.5f)) drawLine(Color(0xFF1B2A44), Offset(x, 41.6f), Offset(x, 54.4f), .9f)
        drawPath(shape("M294 42 L302 33 L310 42 Z"), Color(0xFFB53A42))
        drawLine(Color(0xFF1B2A44), Offset(302f, 33f), Offset(302f, 28.5f), 1f, StrokeCap.Round)
        drawRect(Color(0xFF33445F), Offset(299.6f, 91f), Size(4.8f, 7f))
        drawPath(shape("M240 130 q5 -5 10 0 q5 -5 10 0 q5 -5 10 0 q5 -5 10 0 q5 -5 10 0 q5 -5 10 0 q5 -5 10 0 q5 -5 10 0 q5 -5 10 0 q5 -5 10 0 q5 -5 10 0 q5 -5 10 0 q5 -5 10 0"), Color(0xFFF2F8FF), .7f, Stroke(1.6f, cap = StrokeCap.Round))
    }
}

/** A balloon goes wherever the day takes it. */
internal val AnytimeReader by lazy {
    val far = land("106 L30 90 L58 102 L92 80 L124 100 L158 84 L190 102 L226 82 L258 100 L292 86 L324 102 L360 84")
    val middle = land("126 Q70 106 142 118 T268 112 T360 106")
    val near = land("146 Q100 128 190 140 T360 130")
    fun DrawScope.balloon(at: Offset, size: Float, stripes: List<Color>) = withTransform({ translate(at.x, at.y); scale(size, size, Offset.Zero) }) {
        val skin = shape("M0 -30 C18 -30 29 -17 29 -2 C29 13 14 24 6 34 L-6 34 C-14 24 -29 13 -29 -2 C-29 -17 -18 -30 0 -30 Z")
        clipPath(skin) {
            drawRect(stripes[0], Offset(-30f, -31f), Size(60f, 66f))
            drawPath(shape("M0 -30 C-15 -20 -15 14 -4 34 L4 34 C15 14 15 -20 0 -30 Z"), stripes[1])
            drawPath(shape("M0 -30 C-34 -24 -30 14 -5 34 L-20 34 L-34 0 L-30 -30 Z"), stripes[1])
            drawPath(shape("M0 -30 C34 -24 30 14 5 34 L20 34 L34 0 L30 -30 Z"), stripes[1])
            drawPath(shape("M0 -30 C-6 -20 -6 14 -1.6 34 L1.6 34 C6 14 6 -20 0 -30 Z"), stripes[0])
            drawRect(Brush.horizontalGradient(0f to Color(0x4DFFFFFF), .4f to Color(0x00FFFFFF), 1f to Color(0x59102A3A), startX = -29f, endX = 29f), Offset(-30f, -31f), Size(60f, 66f))
        }
        for (x in listOf(-5f, 5f)) drawLine(Color(0xFF3B3A38), Offset(x, 34f), Offset(x * .8f, 43f), .8f)
        drawRoundRect(Color(0xFF8A5A35), Offset(-5f, 43f), Size(10f, 7.5f), androidx.compose.ui.geometry.CornerRadius(1.8f))
        drawRect(Color(0xFFB98352), Offset(-5.6f, 42.4f), Size(11.2f, 1.8f))
    }
    PersonaArt(
        eyebrow = Color(0xFFD6F6D9),
        ink = Color(0xFFF9FFFA),
        sky = listOf(0f to Color(0xFF2F7FA6), .45f to Color(0xFF7CC0CC), .68f to Color(0xFFD8EFD6), 1f to Color(0xFFD8EFD6)),
        shade = Color(0xFF123F4C),
    ) {
        glow(Color(0xFFFFFBE0), .5f, Offset(340f, 18f), 110f)
        cloud(Offset(226f, 28f), 40f, Color(0xFFFFFFFF), .8f)
        cloud(Offset(342f, 72f), 34f, Color(0xFFFFFFFF), .75f)
        drawPath(far, fade(78f, 118f, Color(0xFF7DB0B4), Color(0xFFA9CFBE)))
        drawPath(middle, fade(104f, 146f, Color(0xFF6BAA83), Color(0xFF3F8468)))
        // A river that takes its time.
        drawPath(shape("M330 109 C312 114 322 119 304 122 C280 126 296 134 262 140 L292 143 C312 135 302 129 318 125 C334 120 326 115 336 109 Z"), Color(0xFFD5F3F0), .85f)
        drawPath(near, fade(128f, 160f, Color(0xFF2F7058), Color(0xFF174438)))
        listOf(214f to 14f, 224f to 19f, 233f to 13f, 342f to 20f, 352f to 27f).forEach { (x, height) -> pine(x, 140f, height, Color(0xFF1C5243)) }
        balloon(Offset(292f, 48f), 1f, listOf(Color(0xFFF26B4E), Color(0xFFFFE3A8)))
        balloon(Offset(218f, 62f), .3f, listOf(Color(0xFF5B62B8), Color(0xFFF4E7FF)))
        balloon(Offset(346f, 34f), .22f, listOf(Color(0xFFF0B13F), Color(0xFFFFF6DC)))
        drawPath(shape("M238 40 q3 -3.4 5.4 0 q2.4 -3.4 5.4 0 M250 50 q2.4 -2.8 4.4 0 q2 -2.8 4.4 0"), Color(0xFF23505C), .7f, Stroke(1f, cap = StrokeCap.Round))
    }
}
