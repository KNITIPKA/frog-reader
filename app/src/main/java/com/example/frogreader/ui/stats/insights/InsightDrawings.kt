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
import androidx.compose.ui.graphics.lerp
import com.example.frogreader.ui.stats.cloud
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
    SkyTone(0f, Color(0xFF0B0F2B), Color(0xFF2A2F66), Color(0xFF0C1029)),
    SkyTone(4.5f, Color(0xFF16204A), Color(0xFF5A4A86), Color(0xFF141836)),
    SkyTone(6.5f, Color(0xFF4A6AA5), Color(0xFFFFB98A), Color(0xFF2C3A5C)),
    SkyTone(9f, Color(0xFF4C9BD1), Color(0xFFCDEBF2), Color(0xFF22604F)),
    SkyTone(15f, Color(0xFF3E92CF), Color(0xFFBFE4EE), Color(0xFF256350)),
    SkyTone(18f, Color(0xFF5170B5), Color(0xFFFFC27F), Color(0xFF3A4562)),
    SkyTone(20f, Color(0xFF3A2F6E), Color(0xFFF0826E), Color(0xFF2A2148)),
    SkyTone(22f, Color(0xFF14183F), Color(0xFF4B3F7D), Color(0xFF12142F)),
    SkyTone(24f, Color(0xFF0B0F2B), Color(0xFF2A2F66), Color(0xFF0C1029)),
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
    val ground = h - 68
    drawRect(Brush.verticalGradient(listOf(tone.top, low), 0f, ground + 10), size = Size(w, h))
    val day = hour in 5.5f..20f
    if (day) {
        val along = (hour - 5.5f) / 14.5f
        val at = Offset(w * (.22f + .6f * along), ground + 4 - sin(along * PI.toFloat()) * (ground - 26))
        halo(Color(0xFFFFF2C2), .75f, at, 62f)
        drawCircle(Color(0xFFFFF4CF), 15f, at)
        // Never over the sun.
        val aside = if (at.x < w / 2) 1 else -1
        cloud(at + Offset(aside * minOf(w * .36f, 84f), -at.y * .35f), 44f, Color.White, .85f)
    } else {
        val random = Random(minute)
        // Up at dusk, highest at one, down before dawn.
        val along = ((hour - 20f).mod(24f)) / 9.5f
        val at = Offset(w * (.3f + .5f * along), ground - 14 - sin(along * PI.toFloat()) * (ground - 38))
        repeat((w / 7).toInt()) {
            val star = Offset(random.nextFloat() * w, random.nextFloat() * (ground - 8))
            val radius = .5f + random.nextFloat() * .8f
            val alpha = .35f + random.nextFloat() * .6f
            if ((star - at).getDistance() > 24) drawCircle(Color.White, radius, star, alpha)
        }
        halo(Color(0xFFFFEFC4), .4f, at, 56f)
        crescent(at, 15f, Color(0xFFFFF0C9))
    }
    drawPath(hill(w, h, ground + 4, 13f, .2f), lerp(low, land, .7f))
    drawPath(hill(w, h, ground + 13, 6f, .75f), land)
    if (!day) {
        // Somebody's window.
        val x = w - 40
        drawRect(lerp(land, Color.Black, .35f), Offset(x, ground + 5), Size(19f, 14f))
        drawPath(polygon(x - 3, ground + 6, x + 9.5f, ground - 4, x + 22, ground + 6), lerp(land, Color.Black, .5f))
        halo(Color(0xFFFFCB6B), .5f, Offset(x + 9, ground + 12), 20f)
        drawRect(Color(0xFFFFDC8F), Offset(x + 6, ground + 9), Size(7f, 6f))
    } else for ((x, height) in listOf(w - 46 to 17f, w - 34 to 24f, w - 23 to 15f)) {
        drawPath(polygon(x - height * .3f, ground + 20, x, ground + 20 - height, x + height * .3f, ground + 20), lerp(land, Color.Black, .25f))
    }
}

private fun hill(w: Float, h: Float, y: Float, rise: Float, phase: Float) = Path().apply {
    moveTo(0f, h)
    lineTo(0f, y + rise * sin(phase * 6.28f))
    val steps = 24
    for (step in 1..steps) lineTo(w * step / steps, y + rise * sin((phase + step / steps.toFloat() * .8f) * 6.28f))
    lineTo(w, h)
    close()
}

internal fun polygon(vararg xy: Float) = Path().apply {
    moveTo(xy[0], xy[1])
    for (i in 2 until xy.size step 2) lineTo(xy[i], xy[i + 1])
    close()
}

private fun DrawScope.halo(color: Color, alpha: Float, at: Offset, radius: Float) =
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha), color.copy(alpha = alpha * .3f), color.copy(alpha = 0f)), at, radius), radius, at)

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
    val shown = count.coerceAtMost(16)
    repeat(shown) { index ->
        val turn = -PI / 2 + index * 2 * PI / shown
        star(middle + Offset((cos(turn) * radius * .74f).toFloat(), (sin(turn) * radius * .74f).toFloat()), if (shown > 10) 4f else 5.5f, Color(0xFFFFD979))
    }
}

/** A watch face with [minutes] of its hour filled. */
internal fun DrawScope.watch(ink: InsightInk, side: Float, minutes: Int) {
    val middle = Offset(side / 2, side / 2)
    val radius = side / 2
    drawCircle(ink.faint, radius, middle)
    val inner = radius * .8f
    drawArc(ink.accent, -90f, minutes * 6f, true, middle - Offset(inner, inner), Size(inner * 2, inner * 2))
    for (mark in 0 until 12) rotate(mark * 30f, middle) {
        drawLine(ink.soft, Offset(middle.x, radius * .04f), Offset(middle.x, radius * .14f), 1.6f, StrokeCap.Round)
    }
    drawCircle(ink.card, radius * .09f, middle)
}

/** A fan of so many chapters. */
internal fun DrawScope.chapters(ink: InsightInk, w: Float, h: Float, count: Int) {
    val shown = count.coerceAtMost(10)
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

/** A speedometer from 100 to 450 words a minute. */
internal fun DrawScope.dial(ink: InsightInk, w: Float, h: Float, pace: Int) {
    val middle = Offset(w / 2, h * .56f)
    val radius = minOf(w, h) / 2 - 5
    val box = middle - Offset(radius, radius) to Size(radius * 2, radius * 2)
    val part = ((pace - 100) / 350f).coerceIn(.03f, 1f)
    val pen = Stroke(9f, cap = StrokeCap.Round)
    drawArc(ink.faint, 150f, 240f, false, box.first, box.second, style = pen)
    drawArc(ink.accent, 150f, 240f * part, false, box.first, box.second, style = pen)
    rotate(150f + 240f * part, middle) {
        drawPath(polygon(middle.x, middle.y - 4, middle.x + radius - 12, middle.y, middle.x, middle.y + 4), ink.text)
    }
    drawCircle(ink.text, 6f, middle)
    drawCircle(ink.card, 2.2f, middle)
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

internal fun DrawScope.flame(ink: InsightInk, w: Float, h: Float, part: Float, hot: Boolean) {
    val height = (h - 8) * part
    val middle = w / 2
    fun tongue(size: Float, color: Color) {
        val top = h - 6 - height * size
        val half = height * size * .4f
        drawPath(
            Path().apply {
                moveTo(middle + half * .1f, top)
                cubicTo(middle + half * .25f, top + half * .8f, middle + half, h - 6 - half * 1.5f, middle + half, h - 6 - half * .8f)
                cubicTo(middle + half, h - 6 - half * .1f, middle + half * .5f, h - 6, middle, h - 6)
                cubicTo(middle - half * .5f, h - 6, middle - half, h - 6 - half * .1f, middle - half, h - 6 - half * .8f)
                cubicTo(middle - half, h - 6 - half * 1.4f, middle - half * .5f, h - 6 - half * 1.5f, middle - half * .4f, top + half * 1.05f)
                cubicTo(middle - half * .1f, top + half * 1.0f, middle + half * .1f, top + half * .5f, middle + half * .1f, top)
                close()
            }, color,
        )
    }
    drawOval(ink.faint, Offset(middle - w * .46f, h - 11), Size(w * .92f, 10f))
    tongue(1f, if (hot) ink.accent else ink.soft)
    tongue(.62f, if (hot) lerp(ink.accent, ink.card, .45f) else lerp(ink.soft, ink.card, .45f))
    tongue(.3f, ink.light)
}

/** The way through a book, with its last fifth going down or up. */
internal fun DrawScope.slope(ink: InsightInk, w: Float, h: Float, down: Boolean) {
    val turn = w * .68f
    val level = if (down) 44f else h - 34
    val end = if (down) h - 16 else 30f
    drawPath(
        Path().apply {
            moveTo(0f, level + 5)
            cubicTo(w * .22f, level - 6, w * .45f, level + 5, turn, level)
            cubicTo(w * .8f, level, w * .84f, end, w, end)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }, ink.fill,
    )
    // A book on a sledge, or carried up the hill.
    val at = if (down) Offset(w * .835f, (level + end) / 2 - 7) else Offset(w * .82f, (level + end) / 2 - 2)
    rotate(if (down) 38f else -42f, at) {
        drawRoundRect(ink.text, at + Offset(-17f, -19f), Size(36f, 16f), CornerRadius(3f))
        drawRoundRect(ink.card, at + Offset(-12f, -15.5f), Size(31f, 9f), CornerRadius(1f))
        for (row in 0..1) drawLine(ink.soft, at + Offset(-10f, -12.5f + row * 3), at + Offset(18f, -12.5f + row * 3), 1f)
        if (down) {
            drawLine(ink.text, at + Offset(-20f, -1f), at + Offset(21f, -1f), 2.4f, StrokeCap.Round)
            for (row in 0..2) drawLine(ink.soft, at + Offset(-52f + row * 7, -21f + row * 8), at + Offset(-27f, -21f + row * 8), 2.4f, StrokeCap.Round)
        }
    }
    // Where the last fifth begins.
    drawLine(ink.text, Offset(turn, level), Offset(turn, level - 26), 2f, StrokeCap.Round)
    drawPath(polygon(turn, level - 27, turn - 17, level - 21, turn, level - 15), ink.text)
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
    val left = w / 2 - 42
    drawRoundRect(ink.faint, Offset(left, 0f), Size(84f, h), CornerRadius(8f))
    fun line(y: Float, to: Float) = drawLine(ink.soft, Offset(left + 11, y), Offset(left + to, y), 3f, StrokeCap.Round)
    line(11f, 73f)
    line(19f, 73f)
    line(27f, 40f)
    // The bookmark sticks out of the page, as it does out of a book.
    drawPath(polygon(left - 6, 37f, w, 37f, w - 6, 43.5f, w, 50f, left - 6, 50f), ink.accent)
    line(77f, 73f)
    line(85f, 73f)
}

/** How much of the whole, from the left. */
internal fun DrawScope.bar(ink: InsightInk, w: Float, h: Float, part: Float, strong: Boolean = true) {
    drawRoundRect(ink.faint, size = Size(w, h), cornerRadius = CornerRadius(h / 2))
    drawRoundRect(if (strong) ink.accent else ink.soft, size = Size((w * part).coerceAtLeast(h), h), cornerRadius = CornerRadius(h / 2))
}

internal fun DrawScope.ring(ink: InsightInk, w: Float, h: Float, part: Float) {
    val radius = minOf(w, h) / 2 - 7
    val middle = Offset(w / 2, h / 2)
    val box = middle - Offset(radius, radius) to Size(radius * 2, radius * 2)
    drawCircle(ink.faint, radius, middle, style = Stroke(12f))
    drawArc(ink.accent, -90f, 360f * part, false, box.first, box.second, style = Stroke(12f, cap = if (part >= .995f) StrokeCap.Butt else StrokeCap.Round))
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
    val middle = Offset(w / 2, h / 2)
    val at = middle + Offset(34f, 30f)
    drawCircle(ink.card, 21f, at)
    drawCircle(ink.accent, 18f, at)
    drawArc(ink.card, -150f, 270f, false, at - Offset(8f, 8f), Size(16f, 16f), style = Stroke(3f, cap = StrokeCap.Round))
    val tip = at + Offset(-7.4f, -3.6f)
    drawPath(polygon(tip.x - 5, tip.y - 6.5f, tip.x + 6.5f, tip.y + .5f, tip.x - 4.5f, tip.y + 5), ink.card)
}

internal fun DrawScope.lens(ink: InsightInk, w: Float, h: Float) {
    val radius = w * .35f
    val middle = Offset(w * .38f, h * .38f)
    drawLine(ink.text, middle + Offset(radius * .8f, radius * .8f), Offset(w - 7, h - 7), 10f, StrokeCap.Round)
    drawCircle(ink.faint, radius, middle)
    drawCircle(ink.accent, radius, middle, style = Stroke(6f))
}

/** Paper tabs between the pages, one for every highlight. */
internal fun DrawScope.tabs(w: Float, h: Float, count: Int, dark: Boolean) {
    val shown = count.coerceAtMost(12)
    val colors = if (dark) listOf(0xFFF5C34B, 0xFFF08A9A, 0xFF7FC4F2, 0xFF8FD6A4) else listOf(0xFFF2B32E, 0xFFE8697F, 0xFF4BA3DE, 0xFF5DB57A)
    val step = (h - 24) / shown
    repeat(shown) { index ->
        drawRoundRect(Color(colors[index % 4]), Offset(w / 2 + 20, 12 + index * step + step * .12f), Size(26f + (index * 5 % 7), step * .76f), CornerRadius(2f))
    }
}

/** Books by one author on a shelf. */
internal fun DrawScope.shelf(ink: InsightInk, w: Float, h: Float, books: Int) {
    val shown = books.coerceAtMost(7)
    val width = minOf(17f, (w - 8) / shown)
    val random = Random(12)
    val left = (w - width * shown) / 2
    val floor = h - 9
    repeat(shown) { index ->
        val height = (h - 14) * (.76f + random.nextFloat() * .24f)
        val color = listOf(ink.accent, ink.soft, lerp(ink.accent, ink.text, .45f))[index % 3]
        rotate(if (index == shown - 1 && shown < 5) 9f else 0f, Offset(left + index * width, floor)) {
            drawRoundRect(color, Offset(left + index * width + .8f, floor - height), Size(width - 1.6f, height), CornerRadius(2.5f))
            for (y in listOf(.14f, .2f, .82f)) drawRect(ink.card, Offset(left + index * width + .8f, floor - height * (1 - y)), Size(width - 1.6f, 2f), alpha = .75f)
        }
    }
    drawRoundRect(ink.text, Offset(0f, floor), Size(w, 5f), CornerRadius(2.5f))
}

/** One spine for every book, over the whole width. */
internal fun DrawScope.longShelf(ink: InsightInk, w: Float, h: Float, books: Int) {
    val shown = books.coerceIn(1, 40)
    val random = Random(5)
    // No two spines are alike, and together they fill the shelf.
    val thick = List(shown) { .75f + random.nextFloat() * .5f }
    val unit = w / thick.sum()
    val floor = h - 5
    val colors = listOf(ink.accent, ink.soft, lerp(ink.accent, ink.text, .45f), lerp(ink.accent, ink.card, .35f))
    var x = 0f
    thick.forEachIndexed { index, part ->
        val width = part * unit
        val height = floor * (.72f + random.nextFloat() * .28f)
        val color = colors[(index * 3 + index / 4) % 4]
        drawRoundRect(color, Offset(x + .8f, floor - height), Size(width - 1.6f, height), CornerRadius(2.5f))
        for (y in if (index % 3 == 0) listOf(.12f, .18f, .84f) else listOf(.14f, .8f))
            drawRect(ink.card, Offset(x + .8f, floor - height * (1 - y)), Size(width - 1.6f, 2f), alpha = .7f)
        x += width
    }
    drawRoundRect(ink.text, Offset(0f, floor), Size(w, 5f), CornerRadius(2.5f))
}

/** Every day a small square: those this book took, and those a book usually takes. */
internal fun DrawScope.days(ink: InsightInk, w: Float, h: Float, days: Int, usual: Int) {
    val most = maxOf(days, usual)
    // Weeks for a book of many months.
    val unit = if (most > 84) (most + 83) / 84 else 1
    val all = (most + unit - 1) / unit
    val own = ((days + unit - 1) / unit).coerceAtLeast(1)
    val normal = (usual + unit - 1) / unit
    var columns = 7
    // Weeks, as long as they fit.
    while ((all + columns - 1) / columns * minOf(w / columns, 32f) > h) columns++
    // A lone square in the last row looks like a mistake.
    columns = (columns..columns + 3).minBy { (it - all % it) % it }
    val step = minOf(w / columns, h / ((all + columns - 1) / columns), 32f)
    val rows = (all + columns - 1) / columns
    val top = (h - rows * step) / 2
    repeat(all) { index ->
        val at = Offset(index % columns * step + 1.5f, top + index / columns * step + 1.5f)
        val box = Size(step - 3, step - 3)
        drawRoundRect(if (index < own) ink.accent else ink.faint, at, box, CornerRadius(step * .24f))
        if (own > normal && index == normal - 1) drawRoundRect(ink.text, at, box, CornerRadius(step * .24f), Stroke(2f))
    }
}

/** One book, and the next one on the same shelf, with leaves of the calendar for the days between them. */
internal fun DrawScope.gap(ink: InsightInk, w: Float, h: Float, days: Int) {
    val floor = h - 6
    val book = w * if (days > 0) .2f else .3f
    val left = if (days > 0) 0f else w / 2 - book - 1
    for ((x, color, height) in listOf(Triple(left, ink.soft, h * .78f), Triple(if (days > 0) w - book else w / 2 + 1, ink.accent, h * .86f))) {
        drawRoundRect(color, Offset(x, floor - height), Size(book, height), CornerRadius(3f))
        for (y in listOf(.16f, .24f)) drawRect(ink.card, Offset(x, floor - height * (1 - y)), Size(book, 2f), alpha = .75f)
    }
    val leaves = days.coerceAtMost(3)
    val side = w * .42f
    repeat(leaves) { index ->
        val back = leaves - 1 - index
        val at = Offset(w / 2 - side / 2 + back * 2.5f - (leaves - 1) * 1.25f, floor - side - 2 - back * 4f)
        val leaf = Path().apply { addRoundRect(RoundRect(Rect(at, Size(side, side)), CornerRadius(4f))) }
        clipPath(leaf) {
            drawRect(PhotoPaper, at, Size(side, side))
            drawRect(LeafRed, at, Size(side, side * .3f))
            if (back == 0) for (row in 0..1) for (column in 0..2)
                drawCircle(PhotoInk, side * .065f, at + Offset(side * (.25f + column * .25f), side * (.52f + row * .24f)), alpha = .7f)
        }
        if (back > 0) drawPath(leaf, ink.card, style = Stroke(1f))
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
