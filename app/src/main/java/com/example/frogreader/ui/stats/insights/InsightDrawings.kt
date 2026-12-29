package com.example.frogreader.ui.stats.insights

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import com.example.frogreader.ui.stats.cloud
import com.example.frogreader.ui.stats.fade
import com.example.frogreader.ui.stats.pine
import com.example.frogreader.ui.stats.reflection
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/* Drawings of the cards, in dp. The sky, photo paper and page tabs look the same in every theme, all else is made of [InsightInk]. */

internal val SkyText = Color(0xFFFFFFFF)
internal val PhotoPaper = Color(0xFFFDFBF5)
internal val PhotoInk = Color(0xFF4A443B)
internal val LeafRed = Color(0xFFC0453C)

internal class SkyTone(val hour: Float, val top: Color, val low: Color, val land: Color)

private val SkyTones = listOf(
    SkyTone(0f, Color(0xFF0B0F2B), Color(0xFF3D547D), Color(0xFF0C1029)),
    SkyTone(4.5f, Color(0xFF16204A), Color(0xFF5A4A86), Color(0xFF141836)),
    SkyTone(6.5f, Color(0xFF4A6AA5), Color(0xFFFFB98A), Color(0xFF2C3A5C)),
    SkyTone(9f, Color(0xFF638E9A), Color(0xFFFFDDA3), Color(0xFF21434A)),
    SkyTone(15f, Color(0xFF639AA8), Color(0xFFFAE8BE), Color(0xFF203F47)),
    SkyTone(18f, Color(0xFF506580), Color(0xFFFFC27F), Color(0xFF3A4562)),
    SkyTone(20f, Color(0xFF584063), Color(0xFFF0826E), Color(0xFF2A2148)),
    SkyTone(22f, Color(0xFF14183F), Color(0xFF565589), Color(0xFF12142F)),
    SkyTone(24f, Color(0xFF0B0F2B), Color(0xFF3D547D), Color(0xFF0C1029)),
)

internal fun skyTone(hour: Float): SkyTone {
    val after = SkyTones.first { it.hour >= hour }
    val before = SkyTones.last { it.hour <= hour }
    val part = if (after === before) 0f else (hour - before.hour) / (after.hour - before.hour)
    return SkyTone(hour, lerp(before.top, after.top, part), lerp(before.low, after.low, part), lerp(before.land, after.land, part))
}

/** What the sky looks like at [minute] of an ordinary day. */
internal fun DrawScope.sky(w: Float, h: Float, minute: Int) {
    val hour = minute.mod(DayMinutes) / 60f
    val tone = skyTone(hour)
    val low = tone.low
    val land = tone.land
    val horizon = h - 56
    drawRect(fade(0f, horizon, tone.top, low), size = Size(w, h))
    val day = hour in 5.5f..20f
    val along = if (day) (hour - 5.5f) / 14.5f else (hour - 20f).mod(24f) / 9.5f
    val center = if (w > 210) .63f else .47f
    val at = Offset(w * (center + (along - .5f) * .36f), horizon - 25 - sin(along * PI.toFloat()) * (horizon - 50))
    val light = Color(0xFFFFEAC0)
    if (day) {
        drawCircle(light, 15f, at)
        cloud(Offset(if (at.x < w * .48f) w * .76f else w * .21f, 19f), minOf(51f, w * .32f), PhotoPaper, .81f)
    } else {
        val random = Random(minute)
        repeat((w / 8).toInt()) {
            val star = Offset(random.nextFloat() * w, 4 + random.nextFloat() * (horizon - 18))
            if ((star - at).getDistance() > 20) drawCircle(PhotoPaper, .42f + random.nextFloat() * .6f, star, .68f)
        }
        crescent(at, 13f, light)
    }
    ridge(w, h, horizon - 17, 10f, .34f, lerp(low, land, .4f), lerp(low, land, .31f), lerp(low, land, .55f))
    val far = lerp(low, land, .7f)
    ridge(w, h, horizon - 5, 6f, .61f, far, far, far)
    drawRect(fade(horizon, h, lerp(low, land, .54f), land), Offset(0f, horizon), Size(w, h - horizon))
    reflection(at.x, horizon, 35f, light)
    val hill = Path().apply {
        moveTo(0f, horizon - 13)
        cubicTo(w * .47f, horizon - 6, w * .51f, h, w, h - 11)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(hill, land)
    val near = lerp(land, Color.Black, .23f)
    drawPath(polygon(w, horizon - 11, w * .8f, horizon + 6, w * .68f, horizon + 9, w, horizon + 11), near)
    for ((x, height) in listOf(1f to 50f, 10f to 36f, 17f to 28f, 24f to 19f, 33f to 13f)) pine(w - x, horizon + 3, height, near)
    // Keep the lettering on a quiet, dark foreground, even in the narrow half-pictures.
    drawRect(Brush.horizontalGradient(listOf(land, land.copy(alpha = 0f)), w * .30f, w * .83f), Offset(0f, horizon + 1), Size(w, h - horizon))
}

internal fun polygon(vararg xy: Float) = Path().apply {
    moveTo(xy[0], xy[1])
    for (i in 2 until xy.size step 2) lineTo(xy[i], xy[i + 1])
    close()
}

internal fun DrawScope.crescent(at: Offset, radius: Float, color: Color) = drawPath(
    Path.combine(
        PathOperation.Difference, Path().apply { addOval(Rect(at, radius)) },
        Path().apply { addOval(Rect(at + Offset(radius * .5f, -radius * .28f), radius * .88f)) },
    ), color,
)

private fun DrawScope.star(at: Offset, radius: Float, color: Color) = drawPath(
    Path().apply {
        for (point in 0 until 10) {
            val reach = if (point % 2 == 0) radius else radius * .45f
            val turn = -PI / 2 + point * PI / 5
            val x = at.x + (reach * cos(turn)).toFloat()
            val y = at.y + (reach * sin(turn)).toFloat()
            if (point == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }, color,
)

/** A round window into the night with a star for each one read through. */
internal fun DrawScope.nights(w: Float, h: Float, count: Int) {
    val middle = Offset(w / 2, h / 2)
    val radius = minOf(w, h) / 2
    drawCircle(Brush.verticalGradient(listOf(Color(0xFF0E1236), Color(0xFF3E3A7C)), 0f, h), radius, middle)
    crescent(middle, radius * .36f, Color(0xFFFFEDBE))
    val shown = if (count <= 12) count else 0
    repeat(shown) { index ->
        val turn = -PI / 2 + index * 2 * PI / shown
        star(middle + Offset((cos(turn) * radius * .74f).toFloat(), (sin(turn) * radius * .74f).toFloat()), minOf(radius * .17f, radius * 1.86f / shown), Color(0xFFFFD979))
    }
}

/** An elapsed-minute hand, with a second, shorter hand for sessions over an hour. */
internal fun DrawScope.watch(ink: InsightInk, side: Float, seconds: Long) {
    val middle = Offset(side / 2, side * .54f)
    val radius = side * .425f
    val minutes = (seconds / 60f).coerceAtLeast(1f)
    val angle = minutes.mod(60f) * 6
    drawRoundRect(ink.accent, Offset(middle.x - side * .1f, 0f), Size(side * .2f, side * .12f), CornerRadius(2f))
    drawCircle(ink.faint, radius, middle)
    drawCircle(ink.label, radius, middle, style = Stroke(side * .045f))
    if (minutes <= 60) {
        drawArc(ink.soft, -90f, minutes * 6, true, middle - Offset(radius, radius), Size(radius * 2, radius * 2))
    }
    for (mark in 0 until 12) rotate(mark * 30f, middle) {
        val length = if (mark % 3 == 0) .64f else .76f
        drawLine(ink.label, middle - Offset(0f, radius * .88f), middle - Offset(0f, radius * length), 1.4f, StrokeCap.Round)
    }
    if (minutes > 60) rotate(minutes / 2, middle) {
        drawLine(ink.text, middle, middle - Offset(0f, radius * .45f), side * .06f, StrokeCap.Round)
    }
    rotate(angle, middle) {
        drawLine(ink.text, middle + Offset(0f, radius * .16f), middle - Offset(0f, radius * .7f), side * .04f, StrokeCap.Round)
    }
    drawCircle(ink.text, radius * .11f, middle)
}

/** A fan of so many chapters. */
internal fun DrawScope.chapters(ink: InsightInk, w: Float, h: Float, count: Int) {
    if (count > 10) {
        openBook(ink, Offset(w / 2, h * .59f), w * .42f)
        val corner = Offset(w / 2, h * .31f)
        drawPath(polygon(corner.x, corner.y, corner.x + 21, corner.y - 21, corner.x + 21, corner.y - 4), ink.accent)
        return
    }
    val shown = count
    val spread = 50f
    val foot = Offset(w * .45f, h * 1.06f)
    repeat(shown) { index ->
        rotate(-spread / 2 + spread * index / (shown - 1).coerceAtLeast(1), foot) {
            val last = index == shown - 1
            val left = Offset(foot.x - 21, 20f)
            drawRoundRect(if (last) ink.accent else lerp(ink.faint, ink.soft, index / shown.toFloat()), left, Size(42f, 62f), CornerRadius(6f))
            drawRoundRect(ink.card, left, Size(42f, 62f), CornerRadius(6f), Stroke(1.6f))
            val line = if (last) ink.card else ink.accent
            drawLine(line, left + Offset(8f, 11f), left + Offset(26f, 11f), 3f, StrokeCap.Round)
            for (row in 0..3) drawLine(line, left + Offset(8f, 22f + row * 8), left + Offset(if (row == 3) 22f else 34f, 22f + row * 8), 1.6f, StrokeCap.Round, alpha = .55f)
        }
    }
}

/** The same words-per-minute scale in the pace and warm-up cards. */
internal fun DrawScope.dial(ink: InsightInk, w: Float, h: Float, pace: Int) {
    val middle = Offset(w / 2, h * .61f)
    val radius = minOf(w, h) * .44f
    val at = middle - Offset(radius, radius)
    val face = Size(radius * 2, radius * 2)
    val part = (pace / 500f).coerceIn(0f, 1f)
    val pen = Stroke(radius * .19f, cap = StrokeCap.Round)
    drawArc(ink.faint, 150f, 240f, false, at, face, style = pen)
    drawArc(ink.accent, 150f, 240f * part, false, at, face, style = pen)
    repeat(11) { index ->
        rotate(150f + index * 24, middle) {
            drawLine(ink.label, middle + Offset(radius * .69f, 0f), middle + Offset(radius * .8f, 0f), 1.3f, StrokeCap.Round)
        }
    }
    rotate(150f + 240f * part, middle) {
        drawPath(polygon(middle.x, middle.y - 3, middle.x + radius * .78f, middle.y, middle.x, middle.y + 3), ink.text)
    }
    drawCircle(ink.text, 4f, middle)
    drawCircle(ink.card, 1.7f, middle)
}

private fun bubble(left: Float, top: Float, right: Float, bottom: Float, tail: Float) = Path().apply {
    addRoundRect(RoundRect(Rect(left, top, right, bottom - tail), CornerRadius(minOf(18f, (bottom - tail - top) / 2))))
    moveTo(left + 16, bottom - tail - 2)
    lineTo(left + 13, bottom)
    lineTo(left + 32, bottom - tail - 2)
    close()
}

/** Two bubbles of a conversation. */
internal fun DrawScope.speech(ink: InsightInk, w: Float, h: Float, part: Float) {
    drawRoundRect(ink.soft, Offset(w * .34f, 0f), Size(w * .66f, h * .56f), CornerRadius(h * .24f))
    val width = w * (.56f + .24f * part)
    drawPath(bubble(0f, h * .3f, width, h, 8f), ink.accent)
    for (dot in 0..2) drawCircle(ink.card, 2.8f, Offset(width / 2 + (dot - 1) * 10, h * .3f + (h * .7f - 8) / 2))
}

/** A block of plain text. */
internal fun DrawScope.paragraph(ink: InsightInk, w: Float, h: Float, part: Float) {
    val rows = 5
    for (row in 0 until rows) {
        val from = if (row == 0) 9f else 0f
        val to = if (row == rows - 1) w * .55f else w * (.94f - (row % 3) * .04f)
        val y = 5 + row * (h - 10) / (rows - 1)
        drawLine(if (row / rows.toFloat() < part) ink.soft else ink.faint, Offset(from + 3, y), Offset(to - 3, y), 5.5f, StrokeCap.Round)
    }
}

internal fun DrawScope.chapterPage(ink: InsightInk, w: Float, h: Float) {
    val left = w / 2 - 41
    drawRoundRect(ink.soft, Offset(left + 6, 7f), Size(82f, h - 9), CornerRadius(8f))
    drawRoundRect(ink.card, Offset(left, 2f), Size(82f, h - 9), CornerRadius(8f))
    drawRoundRect(ink.soft, Offset(left, 2f), Size(82f, h - 9), CornerRadius(8f), Stroke(1.6f))
    drawRect(ink.accent, Offset(left + 35, 52f), Size(12f, 2f))
    for (row in 0..2) drawLine(ink.soft, Offset(left + 13, 63f + row * 9), Offset(left + if (row == 2) 40f else 69f, 64f + row * 9), 3f, StrokeCap.Round)
    // A snail on the page.
    val at = Offset(left + 66, h - 13)
    drawPath(
        Path().apply {
            moveTo(at.x - 17, at.y + 6)
            cubicTo(at.x - 8, at.y + 1, at.x + 6, at.y + 2, at.x + 12, at.y - 2)
            cubicTo(at.x + 14, at.y - 9, at.x + 21, at.y - 9, at.x + 21, at.y - 3)
            cubicTo(at.x + 21, at.y + 4, at.x + 16, at.y + 6, at.x + 10, at.y + 6)
            close()
        }, ink.text,
    )
    drawLine(ink.text, at + Offset(17f, -7f), at + Offset(16f, -14f), 1.5f, StrokeCap.Round)
    drawLine(ink.text, at + Offset(20f, -6f), at + Offset(23f, -13f), 1.5f, StrokeCap.Round)
    drawCircle(ink.accent, 11f, at + Offset(0f, -6f))
    drawArc(ink.card, 40f, 290f, false, at + Offset(-6f, -12f), Size(12f, 12f), style = Stroke(2f, cap = StrokeCap.Round))
}

/** The end of one chapter, a bookmark, and the beginning of the next. */
internal fun DrawScope.chapterBreak(ink: InsightInk, w: Float, h: Float) {
    val left = w / 2 - 36
    val sheet = Size(72f, h - 5)
    drawRoundRect(ink.soft, Offset(left + 4, 5f), sheet, CornerRadius(4f))
    drawRoundRect(ink.faint, Offset(left, 0f), sheet, CornerRadius(4f))
    drawRoundRect(ink.soft, Offset(left, 0f), sheet, CornerRadius(4f), Stroke(1f))
    fun line(y: Float, to: Float) = drawLine(ink.soft, Offset(left + 9, y), Offset(left + to, y), 2f, StrokeCap.Round)
    line(10f, 63f)
    line(16f, 63f)
    line(22f, 35f)
    // A cloth ribbon with a tucked end and two short folds.
    drawPath(polygon(left, 31f, left - 5, 35f, left, 42f), ink.soft)
    drawPath(polygon(left - 5, 35f, w - 5, 35f, w - 10, 40.5f, w - 5, 46f, left - 5, 46f), ink.accent)
    drawLine(ink.card, Offset(left - 3, 43.5f), Offset(w - 12, 43.5f), .6f, alpha = .7f)
    line(76f, 63f)
    line(82f, 63f)
}

/** The fore-edge of the page the forecast is printed on. */
internal fun DrawScope.pageEdge(ink: InsightInk, w: Float, h: Float) {
    drawRect(lerp(ink.card, ink.faint, .64f), size = Size(w, h))
    repeat(3) { i ->
        drawRect(ink.card, Offset(0f, i * 2.5f), Size(w, 1.8f))
    }
    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .14f), Color.Transparent), 7f, 14f),
        Offset(0f, 7f), Size(w, 7f))
}

/** Woven bookmark with a fishtail cut. Leave the central strip solid for the type. */
internal fun DrawScope.bookmark(ink: InsightInk, w: Float, h: Float, last: Boolean) {
    val cloth = if (last) lerp(ink.fill, ink.text, .28f) else ink.fill
    val cut = minOf(9f, w * .23f)
    val outline = Path().apply {
        moveTo(0f, 0f)
        lineTo(w, 0f)
        lineTo(w, h)
        lineTo(w / 2, h - cut)
        lineTo(0f, h)
        close()
    }
    translate(1f, 2f) { drawPath(outline, Color.Black, alpha = .13f) }
    drawPath(outline, cloth)
    clipPath(outline) {
        drawRect(Brush.horizontalGradient(
            0f to Color.Black.copy(alpha = .15f), .08f to Color.White.copy(alpha = .12f),
            .16f to Color.Transparent, .84f to Color.Transparent, 1f to Color.Black.copy(alpha = .16f),
            endX = w,
        ), size = Size(w, h))
        if (w >= 15f) for (x in listOf(2.6f, w - 2.6f)) {
            drawLine(ink.card, Offset(x, 0f), Offset(x, h), .7f, alpha = .5f)
        }
        drawRect(Brush.verticalGradient(
            0f to Color.Black.copy(alpha = .24f), .65f to Color.White.copy(alpha = .12f),
            1f to Color.Transparent, endY = 8f,
        ), size = Size(w, 8f))
    }
}

/** How much of the whole, from the left. */
internal fun DrawScope.bar(ink: InsightInk, w: Float, h: Float, part: Float, strong: Boolean = true) {
    drawRoundRect(ink.faint, size = Size(w, h), cornerRadius = CornerRadius(h / 2))
    val length = w * part.coerceIn(0f, 1f)
    if (length > 0f) drawRoundRect(if (strong) ink.accent else ink.soft, size = Size(length, h), cornerRadius = CornerRadius(minOf(h, length) / 2))
}

internal fun DrawScope.ring(ink: InsightInk, w: Float, h: Float, part: Float) {
    val radius = minOf(w, h) * .435f
    val middle = Offset(w / 2, h / 2)
    val box = middle - Offset(radius, radius) to Size(radius * 2, radius * 2)
    drawCircle(ink.faint, radius, middle, style = Stroke(radius * .255f))
    drawArc(ink.accent, -90f, 360f * part, false, box.first, box.second, style = Stroke(radius * .255f, cap = StrokeCap.Butt))
    openBook(ink, middle, radius * .62f)
}

private fun DrawScope.openBook(ink: InsightInk, at: Offset, half: Float) {
    for (side in listOf(-1f, 1f)) drawPath(
        Path().apply {
            moveTo(at.x + side, at.y - half * .5f)
            quadraticTo(at.x + side * half * .5f, at.y - half * .85f, at.x + side * half, at.y - half * .55f)
            lineTo(at.x + side * half, at.y + half * .5f)
            quadraticTo(at.x + side * half * .5f, at.y + half * .2f, at.x + side, at.y + half * .6f)
            close()
        }, ink.text,
    )
}

/** An arrow that leaves the book and comes back into it. */
internal fun DrawScope.turnedBack(ink: InsightInk, w: Float, h: Float) {
    val at = Offset(w - 20, h - 20)
    drawCircle(ink.card, 20f, at)
    drawCircle(ink.fill, 17f, at)
    drawArc(ink.card, -90f, 180f, false, at - Offset(7f, 6f), Size(14f, 13f), style = Stroke(2.6f, cap = StrokeCap.Round))
    drawLine(ink.card, at + Offset(0f, 7f), at + Offset(-6f, 7f), 2.6f, StrokeCap.Round)
    drawLine(ink.card, at - Offset(0f, 6f), at - Offset(8f, 6f), 2.6f)
    for (dy in listOf(-2f, -10f)) drawLine(ink.card, at + Offset(-8f, -6f), at + Offset(-4f, dy), 2.6f, StrokeCap.Round)
}

internal fun DrawScope.lens(ink: InsightInk, w: Float, h: Float) {
    val radius = w * .337f
    val middle = Offset(w * .38f, h * .38f)
    drawLine(ink.text, middle + Offset(radius * .8f, radius * .8f), Offset(w - 5, h - 5), w * .126f, StrokeCap.Round)
    drawCircle(ink.faint, radius, middle)
    drawCircle(ink.accent, radius, middle, style = Stroke(w * .063f))
    drawArc(ink.text, 208f, 45f, false, middle - Offset(radius, radius), Size(radius * 2, radius * 2), style = Stroke(1.4f))
}

/** A tab per passage. Above twelve, use the highlighter itself instead of a false count. */
internal fun DrawScope.tabs(ink: InsightInk, w: Float, h: Float, count: Int) {
    if (count > 12) {
        val at = Offset(w - 18f, h / 2)
        rotate(18f, at) {
            drawRoundRect(ink.fill, at - Offset(7f, 38f), Size(14f, 66f), CornerRadius(3f))
            drawRoundRect(ink.soft, at - Offset(7f, 36f), Size(14f, 12f), CornerRadius(2f))
            drawRect(ink.card, at + Offset(-7f, 23f), Size(14f, 2f))
            drawPath(polygon(at.x - 6, at.y + 28, at.x + 6, at.y + 28, at.x + 3, at.y + 36, at.x - 3, at.y + 36), ink.text)
            drawRect(ink.accent, at + Offset(-3f, 36f), Size(6f, 4f))
        }
    } else {
        val colors = if (ink.isDark) listOf(0xFFF5C34B, 0xFFF08A9A, 0xFF7FC4F2, 0xFF8FD6A4) else listOf(0xFFF2B32E, 0xFFE8697F, 0xFF4BA3DE, 0xFF5DB57A)
        val step = (h - 24) / count
        repeat(count) { index ->
            drawRoundRect(Color(colors[index % 4]), Offset(w / 2 + 29, 12 + index * step + step * .12f), Size(15f + index * 3 % 5, step * .76f), CornerRadius(1.3f))
        }
    }
}

/** The narrow and full shelves share the same cloth, gilt bands and inset spine labels. */
internal fun DrawScope.shelf(ink: InsightInk, w: Float, h: Float, books: Int) {
    val random = Random(5 + books)
    val thickness = List(books) { .8f + random.nextFloat() * .4f }
    val unit = minOf(w / thickness.sum(), h * .34f)
    val floor = h - 5
    val colors = listOf(ink.accent, lerp(ink.accent, ink.card, .36f), ink.fill, ink.soft)
    var x = (w - thickness.sum() * unit) / 2
    thickness.forEachIndexed { index, part ->
        val width = part * unit
        val height = floor * (.70f + random.nextFloat() * .28f)
        val color = colors[(index * 3 + index / 5) % 4]
        val top = floor - height
        val spine = width - 1.2f
        drawRoundRect(color, Offset(x + .6f, top), Size(spine, height), CornerRadius(1.75f))
        drawRect(ink.card, Offset(x + .6f, top + 1), Size(spine * .2f, height - 1), alpha = .2f)
        val bands = when (index % 3) {
            0 -> listOf(.1f, .16f, .84f, .9f)
            1 -> listOf(.1f, .85f)
            else -> listOf(.2f, .72f, .8f)
        }
        for (y in bands) drawRect(ink.card, Offset(x + .6f, top + height * y), Size(spine, 1.1f), alpha = .68f)
        if (width >= 10f && index % 3 != 2) {
            drawRect(ink.card, Offset(x + .2f * width, top + height * .28f), Size(.6f * width, height * .24f), alpha = .67f)
            for (i in 0..2) drawRect(color, Offset(x + .32f * width, top + height * (.335f + i * .055f)), Size(.36f * width, .8f))
        }
        x += width
    }
    drawRoundRect(ink.label, Offset(0f, floor), Size(w, 3.5f), CornerRadius(1.75f))
}

/** One book, and the next one on the same shelf, with a calendar when there was a gap. */
internal fun DrawScope.gap(ink: InsightInk, w: Float, h: Float, days: Int) {
    val floor = h - 6
    val book = w * if (days > 0) .2f else .3f
    val left = if (days > 0) 0f else w / 2 - book - 1
    for ((x, color, height) in listOf(Triple(left, ink.soft, h * .78f), Triple(if (days > 0) w - book else w / 2 + 1, ink.accent, h * .86f))) {
        drawRoundRect(color, Offset(x, floor - height), Size(book, height), CornerRadius(3f))
        for (y in listOf(.16f, .24f)) drawRect(ink.card, Offset(x, floor - height * (1 - y)), Size(book, 2f), alpha = .75f)
    }
    if (days > 0) {
        val side = w * .45f
        val at = Offset(w / 2 - side / 2, floor - side - 3)
        val leaf = Path().apply { addRoundRect(RoundRect(Rect(at, Size(side, side)), CornerRadius(3f))) }
        clipPath(leaf) {
            drawRect(PhotoPaper, at, Size(side, side))
            drawRect(LeafRed, at, Size(side, side * .3f))
            for (row in 0..1) for (column in 0..2)
                drawCircle(PhotoInk, side * .06f, at + Offset(side * (.25f + column * .25f), side * (.52f + row * .24f)), alpha = .7f)
        }
    }
    drawRoundRect(ink.text, Offset(0f, floor), Size(w, 5f), CornerRadius(2.5f))
}

/** A bubble filled as far as the book talks. */
internal fun DrawScope.talk(ink: InsightInk, w: Float, h: Float, part: Float) {
    val shape = bubble(2f, 2f, w - 2, h - 1, 12f)
    drawPath(shape, ink.card)
    clipPath(shape) {
        // The tail is always full, the rest tells how much.
        val body = h - 13
        val level = body - (body - 2) * part.coerceIn(0f, 1f)
        val wave = Path().apply {
            moveTo(0f, level)
            quadraticTo(w * .25f, level - 6, w * .5f, level)
            quadraticTo(w * .75f, level + 6, w, level)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(wave, ink.accent)
    }
    drawPath(shape, ink.accent, style = Stroke(3f, join = StrokeJoin.Round))
}

/** A small page as it looks in one theme, under the sun or the moon. */
internal fun DrawScope.page(paper: Color, text: Color, edge: Color, w: Float, h: Float, night: Boolean) {
    drawRoundRect(paper, size = Size(w, h), cornerRadius = CornerRadius(7f))
    drawRoundRect(edge, size = Size(w, h), cornerRadius = CornerRadius(7f), style = Stroke(1.6f))
    val at = Offset(w * .3f, h * .25f)
    if (night) crescent(at, 7f, text) else {
        drawCircle(text, 4.4f, at)
        for (ray in 0 until 8) rotate(ray * 45f, at) { drawLine(text, at + Offset(0f, 6.6f), at + Offset(0f, 8.6f), 1.4f, StrokeCap.Round) }
    }
    for (row in 0..3) drawLine(text, Offset(w * .17f, h * (.5f + row * .12f)), Offset(w * if (row == 3) .55f else .83f, h * (.5f + row * .12f)), 2f, StrokeCap.Round, alpha = .6f)
}
