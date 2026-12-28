package com.example.frogreader.ui.stats.insights

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import com.example.frogreader.ui.stats.cloud
import com.example.frogreader.ui.stats.fade
import com.example.frogreader.ui.stats.glow
import com.example.frogreader.ui.stats.pine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/* More large scenes, each around one thing that happened. In dp, the same in every theme. */

/** How far above the lower edge the book of a sitting stands. */
internal const val SittingFloor = 22f

/** The sky from the first minute of a sitting to the last, and the way the sun or the moon went meanwhile. */
internal fun DrawScope.skyOfSitting(w: Float, h: Float, from: Int, minutes: Int) {
    fun hour(part: Float) = ((from + minutes * part) / 60f).mod(24f)
    val ground = h - 46
    val tones = List(13) { skyTone(hour(it / 12f)) }
    val all = Rect(0f, 0f, w, h)
    drawRect(Brush.horizontalGradient(tones.map { it.top }, 0f, w), size = all.size)
    drawIntoCanvas { canvas ->
        canvas.saveLayer(all, Paint())
        drawRect(Brush.horizontalGradient(tones.map { it.low }, 0f, w), size = all.size)
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, ground + 8), size = all.size, blendMode = BlendMode.DstIn)
        canvas.restore()
    }
    fun sunny(part: Float) = hour(part) in 5.5f..20f
    val random = Random(from)
    repeat(80) {
        val part = random.nextFloat()
        val at = Offset(w * part, random.nextFloat() * (ground - 10))
        val radius = .5f + random.nextFloat() * .9f
        if (!sunny(part)) drawCircle(Color.White, radius, at, .35f + random.nextFloat() * .55f)
    }
    fun way(part: Float): Offset {
        val side = 2 * part - 1
        return Offset(w * (.11f + .78f * part), 30 + 62 * side * side)
    }
    if (sunny(0f) && sunny(1f)) {
        cloud(Offset(w * .27f, 96f), 40f, Color.White, .75f)
        cloud(Offset(w * .74f, 104f), 32f, Color.White, .6f)
    }
    val arc = Path().apply { for (step in 0..40) way(step / 40f).let { if (step == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
    drawPath(arc, Brush.horizontalGradient(listOf(Color(0x40FFF6D8), Color(0xE6FFF6D8)), w * .11f, w * .89f), style = Stroke(2.4f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 7f))))
    // Where it was every half an hour, brighter and brighter up to the end.
    val steps = (minutes / 30).coerceIn(2, 8)
    for (step in 0..steps) {
        val part = step / steps.toFloat()
        val at = way(part)
        val last = step == steps
        val seen = if (last) 1f else .3f + .35f * part
        if (last) glow(if (sunny(part)) Color(0xFFFFEDB0) else Color(0xFFFFF2CF), .9f, at, 70f)
        if (sunny(part)) drawCircle(if (last) Brush.verticalGradient(listOf(Color(0xFFFFF3BE), Color(0xFFFFC95C)), at.y - 19, at.y + 19) else Brush.verticalGradient(listOf(Color(0xFFFFFBEA), Color(0xFFFFF0B8)), at.y - 13, at.y + 13), if (last) 19f else 13f, at, seen)
        else crescent(at, if (last) 19f else 13f, Color(0xFFFFF0C9).copy(alpha = seen))
    }
    val before = skyTone(hour(0f))
    val after = skyTone(hour(1f))
    fun ground(depth: Float) = Triple(lerp(before.low, before.land, depth), lerp(skyTone(hour(.5f)).low, skyTone(hour(.5f)).land, depth), lerp(after.low, after.land, depth))
    ground(.55f).let { (day, dusk, night) -> ridge(w, h, ground - 6, 15f, .15f, day, dusk, night) }
    ground(.8f).let { (day, dusk, night) -> ridge(w, h, ground + 2, 8f, .6f, day, dusk, night) }
    for ((x, height) in listOf(.19f to 20f, .225f to 29f, .262f to 17f)) pine(w * x, ground + 12, height, lerp(before.land, Color.Black, .22f))
    for ((x, height) in listOf(.76f to 18f, .797f to 26f)) pine(w * x, ground + 12, height, lerp(after.land, Color.Black, .22f))
    fun near(land: Color) = lerp(land, Color.Black, .18f)
    ridge(w, h, ground + 10, 4f, .35f, near(before.land), near(skyTone(hour(.5f)).land), near(after.land))
}

/** Where the lanes of the race are. */
internal const val FarLane = 112f
internal const val NearLane = 172f
internal val TrackPlate = Color(0xFF3A211E)

/** A running track on a clear morning, with the finish on the right. */
internal fun DrawScope.runningTrack(w: Float, h: Float) {
    val edge = 86f
    drawRect(fade(0f, edge, Color(0xFF2F86C6), Color(0xFFCDEAF0)), size = Size(w, edge + 4))
    glow(Color(0xFFFFF3C4), .8f, Offset(w * .16f, 30f), 74f)
    drawCircle(Color(0xFFFFF0B8), 15f, Offset(w * .16f, 30f))
    cloud(Offset(w * .43f, 24f), 44f, Color.White, .9f)
    cloud(Offset(w * .3f, 46f), 26f, Color.White, .7f)
    ridge(w, h, 66f, 11f, .1f, Color(0xFF7FB6A4), Color(0xFF7FB6A4), Color(0xFF6FA79B))
    ridge(w, h, 77f, 5f, .5f, Color(0xFF3F8F63), Color(0xFF3F8F63), Color(0xFF368058))
    for ((x, height) in listOf(.05f to 24f, .09f to 17f, .52f to 16f, .56f to 23f, .6f to 15f)) pine(w * x, 84f, height, Color(0xFF23603F))
    drawRect(fade(edge, h, Color(0xFFA9452F), Color(0xFF8A3022)), Offset(0f, edge), Size(w, h - edge))
    for ((y, width) in listOf(edge + 2 to 2f, 122f to 2.6f, h - 5 to 3.4f)) drawRect(Color(0xFFFFEFE2), Offset(0f, y), Size(w, width), alpha = .9f)

    // The finish line gets wider towards us.
    val rows = 8
    fun x(column: Int, y: Float) = w - 46 + (y - edge) * .16f + column * (6.5f + (y - edge) * .035f)
    for (row in 0 until rows) for (column in 0..2) {
        val top = edge + (h - edge) * row / rows
        val low = edge + (h - edge) * (row + 1) / rows
        drawPath(polygon(x(column, top), top, x(column + 1, top), top, x(column + 1, low), low, x(column, low), low), if ((row + column) % 2 == 0) Color(0xFFFFFAF2) else Color(0xFF2A1A18))
    }
    val pole = Offset(w - 34, edge + 3)
    drawLine(Color(0xFF3B2A2A), pole, pole - Offset(0f, 66f), 2.6f, StrokeCap.Round)
    val side = 6f
    for (row in 0..2) for (column in 0..4) {
        // The cloth waves a little.
        val sway = sin((column + 1) * 1.2f) * 1.6f
        drawRect(if ((row + column) % 2 == 0) Color(0xFFFFFAF2) else Color(0xFF2A1A18), Offset(pole.x - 1 - (column + 1) * side, pole.y - 65 + row * side + sway), Size(side + .3f, side + .3f))
    }
}

/** The air behind somebody fast. */
internal fun DrawScope.rush(right: Float, foot: Float) {
    for ((up, length, alpha) in listOf(Triple(52f, 34f, .75f), Triple(40f, 52f, .9f), Triple(28f, 26f, .7f)))
        drawLine(Brush.horizontalGradient(listOf(Color(0x00FFFFFF), Color.White), right - length, right), Offset(right - length, foot - up), Offset(right, foot - up), 3f, StrokeCap.Round, alpha = alpha)
    for ((x, up, radius) in listOf(Triple(2f, 2f, 5f), Triple(-7f, 4f, 4f), Triple(-15f, 2f, 2.8f))) drawCircle(Color(0xFFF0C3A8), radius, Offset(right + x, foot - up), .75f)
}

/** Where a thing at the front of the shelf stands, up from the lower edge. */
internal const val ShelfFront = 24f

/** The middle of the book on the shelf, from the start of the scene. */
internal fun shelfBook(w: Float): Float = maxOf(w * .5f, 172f)

/** The calendar on the shelf, by its left and top edge, and its size. */
internal val ShelfCalendar = Rect(20f, 62f, 116f, 166f)
internal val CalendarInk = Color(0xFF3A2430)

/** A bookcase nobody touched for long: spines under dust, a web in the corner. The book itself stands in front of them. */
internal fun DrawScope.longOnShelf(w: Float, h: Float) {
    val board = h - 42
    val side = w - 12
    drawRect(fade(0f, board, Color(0xFF2B1F2E), Color(0xFF513746)), size = Size(w, board + 5))
    val book = shelfBook(w)
    glow(Color(0xFFFFCB8A), .6f, Offset(book, board - 48), 130f)

    // The neighbours, from the side of the bookcase inwards.
    val tones = listOf(0xFF5E6F8C, 0xFF8A5560, 0xFF5B7A6C, 0xFF9A7A4E, 0xFF6C5A86, 0xFF7F4B4B, 0xFF4F7283, 0xFF8C6A78).map { Color(it) }
    val widths = listOf(21f, 15f, 25f, 18f, 14f, 23f, 17f, 20f)
    val heights = listOf(94f, 82f, 101f, 88f, 97f, 78f, 92f, 85f)
    var right = side - 3
    var index = 0
    while (right - widths[index % widths.size] > ShelfCalendar.right + 14) {
        val width = widths[index % widths.size]
        val top = board + 5 - heights[index % heights.size]
        val tone = tones[index % tones.size]
        val left = right - width
        drawRoundRect(Brush.horizontalGradient(listOf(lerp(tone, Color.Black, .35f), tone, lerp(tone, Color.Black, .45f)), left, right), Offset(left, top), Size(width - 1, board + 5 - top), CornerRadius(2f))
        for (band in listOf(10f, 15f, heights[index % heights.size] - 14)) drawRect(Color(0xFFEBCF9B), Offset(left, top + band), Size(width - 1, 1.6f), alpha = .55f)
        drawRoundRect(Color(0xFFD9CFCB), Offset(left - .5f, top - 2f), Size(width, 3.4f), CornerRadius(1.7f), alpha = .75f)
        right = left
        index++
    }

    // The boards.
    drawRect(fade(board, h - 16, Color(0xFF7A4C3A), Color(0xFFA56C4C)), Offset(0f, board + 4), Size(w, h - 20 - board))
    drawRect(fade(h - 16, h, Color(0xFF7C4A37), Color(0xFF4E2D27)), Offset(0f, h - 16), Size(w, 16f))
    drawRect(Color(0xFFD9A074), Offset(0f, h - 16), Size(w, 1.4f), alpha = .8f)
    drawRect(fade(0f, 10f, Color(0xFF5B382D), Color(0xFF7C4A37)), size = Size(w, 10f))
    drawRect(Color.Black, Offset(0f, 10f), Size(w, 5f), alpha = .22f)
    drawRect(Brush.horizontalGradient(listOf(Color(0xFF7C4A37), Color(0xFF553329)), side, w), Offset(side, 0f), Size(12f, h - 16))

    // The web in the corner: threads from it, and sagging ones between them.
    val corner = Offset(side, 10f)
    val thread = Color(0xFFF1E6E6)
    val angles = listOf(0f, 17f, 36f, 55f, 73f, 90f)
    val reach = listOf(76f, 68f, 62f, 58f, 54f, 58f)
    fun onWeb(ray: Int, part: Float) = (angles[ray] * PI.toFloat() / 180).let { corner + Offset(-cos(it), sin(it)) * (reach[ray] * part) }
    for (ray in angles.indices) drawLine(thread, corner, onWeb(ray, 1f), .9f, alpha = .7f)
    for (part in listOf(.26f, .46f, .68f, .9f)) for (ray in 0 until angles.lastIndex) {
        val from = onWeb(ray, part)
        val to = onWeb(ray + 1, part)
        val sag = ((from + to) / 2f).let { it + (corner - it) * .14f }
        drawPath(Path().apply { moveTo(from.x, from.y); quadraticTo(sag.x, sag.y, to.x, to.y) }, thread, .65f, Stroke(.9f))
    }
    // Its owner.
    val spider = Offset(side - 88, 34f)
    drawLine(thread, Offset(spider.x, 10f), spider, .8f, alpha = .7f)
    for (leg in listOf(-1.5f, -.5f, .5f, 1.5f)) for (way in listOf(-1f, 1f)) {
        val knee = spider + Offset(way * 6f, leg * 3f - 2.5f)
        drawLine(Color(0xFF170F1A), spider + Offset(0f, leg), knee, 1.1f, StrokeCap.Round)
        drawLine(Color(0xFF170F1A), knee, knee + Offset(way * 2.4f, 4f), 1.1f, StrokeCap.Round)
    }
    drawCircle(Color(0xFF170F1A), 3.8f, spider + Offset(0f, 1.6f))
    drawCircle(Color(0xFF170F1A), 2.4f, spider - Offset(0f, 2.6f))

    // Dust in the air.
    val random = Random(8)
    repeat(22) { drawCircle(Color(0xFFFFE6C2), .6f + random.nextFloat() * .8f, Offset(book + (random.nextFloat() - .5f) * 190, 20 + random.nextFloat() * (board - 30)), .25f + random.nextFloat() * .4f) }

    // A calendar with pages to tear off.
    val page = ShelfCalendar
    drawOval(Color.Black, Offset(page.left - 5, page.bottom - 5), Size(page.width + 12, 10f), alpha = .32f)
    drawRoundRect(Color(0xFFC9B79C), page.topLeft + Offset(3f, 3f), Size(page.width, page.height - 3), CornerRadius(5f))
    drawRoundRect(Color(0xFFFFF7E8), page.topLeft, Size(page.width, page.height - 2), CornerRadius(5f))
    val head = Path().apply { addRoundRect(RoundRect(Rect(page.left, page.top, page.right, page.top + 24), CornerRadius(5f), CornerRadius(5f), CornerRadius.Zero, CornerRadius.Zero)) }
    drawPath(head, fade(page.top, page.top + 24, Color(0xFFE8605C), Color(0xFFC93F4B)))
    for (x in listOf(page.left + 24, page.right - 24)) {
        drawCircle(Color(0xFF7E2632), 3.6f, Offset(x, page.top + 13))
        drawLine(Color(0xFFE9DFD8), Offset(x, page.top - 5), Offset(x, page.top + 12), 3.4f, StrokeCap.Round)
    }
}

/** A book left on the table in the evening, with a ribbon at [part] of it. Book and mug are to one scale, about 8 dp to a centimeter. */
internal fun DrawScope.leftOnTable(w: Float, h: Float, part: Float) {
    val table = h - 46
    drawRect(fade(0f, table, Color(0xFF241F4A), Color(0xFF4B3B73)), size = Size(w, table))

    // The window on the far wall.
    val pane = Rect(30f, -8f, 142f, table - 50)
    drawRect(Color(0xFF17132F), pane.topLeft - Offset(5f, 5f), Size(pane.width + 10, pane.height + 10))
    drawRect(fade(0f, pane.bottom, Color(0xFF101A45), Color(0xFF4A57A0)), pane.topLeft, pane.size)
    val random = Random(4)
    repeat(20) { drawCircle(Color.White, .5f + random.nextFloat() * .7f, Offset(pane.left + 4 + random.nextFloat() * (pane.width - 8), 4 + random.nextFloat() * (pane.bottom - 24)), .8f) }
    crescent(Offset(pane.left + 28, 26f), 11f, Color(0xFFFFF0C9))
    drawRect(Color(0xFF17132F), Offset(pane.center.x - 2, 0f), Size(4f, pane.bottom))
    drawRoundRect(Color(0xFF66548F), Offset(pane.left - 12, pane.bottom + 4), Size(pane.width + 24, 6f), CornerRadius(2f))

    // The lamp over the table, and what it lights.
    val lamp = Offset(w - 100, 40f)
    glow(Color(0xFFFFC978), .8f, lamp, 170f)
    drawPath(polygon(lamp.x - 42, lamp.y, lamp.x + 42, lamp.y, lamp.x + 118, table + 4, lamp.x - 118, table + 4), fade(lamp.y, table, Color(0x33FFE3A6), Color(0x0AFFE3A6)))
    drawRect(fade(table, h, Color(0xFF96604B), Color(0xFF52312E)), Offset(0f, table), Size(w, h - table))
    drawRect(Color(0xFFE0A574), Offset(0f, table), Size(w, 1.8f), alpha = .8f)
    drawOval(Color(0xFFFFD08A), Offset(lamp.x - 122, table + 6), Size(244f, 32f), alpha = .22f)
    drawLine(Color(0xFF17132F), Offset(lamp.x, 0f), Offset(lamp.x, 14f), 2f)
    drawOval(Color(0xFFFFF3CF), Offset(lamp.x - 13, lamp.y - 9), Size(26f, 18f))
    val shade = Path().apply {
        moveTo(lamp.x - 9, 12f)
        lineTo(lamp.x + 9, 12f)
        cubicTo(lamp.x + 14, 24f, lamp.x + 40, 24f, lamp.x + 44, lamp.y)
        lineTo(lamp.x - 44, lamp.y)
        cubicTo(lamp.x - 40, 24f, lamp.x - 14, 24f, lamp.x - 9, 12f)
        close()
    }
    drawPath(shade, fade(12f, lamp.y, Color(0xFFB9743F), Color(0xFFE9A657)))

    // A mug of an ordinary size.
    val mug = Offset(w - 68, table + 20)
    drawOval(Color.Black, mug + Offset(-36f, -6f), Size(78f, 12f), alpha = .26f)
    drawOval(Color(0xFF4F7FA8), mug + Offset(18f, -58f), Size(30f, 36f), style = Stroke(7f))
    val body = Path().apply {
        moveTo(mug.x - 30, mug.y - 70)
        lineTo(mug.x - 28, mug.y - 9)
        cubicTo(mug.x - 27, mug.y + 3, mug.x + 27, mug.y + 3, mug.x + 28, mug.y - 9)
        lineTo(mug.x + 30, mug.y - 70)
        close()
    }
    drawPath(body, Brush.horizontalGradient(listOf(Color(0xFF8FC0DE), Color(0xFF6A9DC4), Color(0xFF41698F)), mug.x - 30, mug.x + 30))
    drawOval(Color(0xFFB9DCEE), mug + Offset(-30f, -77f), Size(60f, 14f))
    drawOval(Color(0xFF4A2C28), mug + Offset(-26f, -74.5f), Size(52f, 9.5f))

    val foot = table + 26
    val left = 24f
    val right = minOf(w - 122, left + 214)
    val tall = 50f
    drawOval(Color.Black, Offset(left - 5, foot - 5), Size(right - left + 12, 11f), alpha = .32f)
    drawPath(
        Path().apply { addRoundRect(RoundRect(Rect(left, foot - tall, right, foot), CornerRadius(9f), CornerRadius(2f), CornerRadius(2f), CornerRadius(9f))) },
        fade(foot - tall, foot, Color(0xFFC05C80), Color(0xFF7C3158)),
    )
    val pages = Rect(left + 8, foot - tall + 4.5f, right - 4, foot - 4.5f)
    val stop = pages.top + pages.height * part.coerceIn(.08f, .92f)
    drawRect(Color(0xFFFFF5DF), pages.topLeft, pages.size)
    // What was read is a little worn.
    drawRect(Color(0xFFDDB07A), pages.topLeft, Size(pages.width, stop - pages.top))
    var y = pages.top + 2.4f
    while (y < pages.bottom - 1) {
        drawLine(Color(0xFF9A7350), Offset(pages.left, y), Offset(pages.right, y), .5f, alpha = .38f)
        y += 2.4f
    }
    drawRect(Brush.horizontalGradient(listOf(Color(0x662B1433), Color(0x002B1433)), pages.left, pages.left + 22), pages.topLeft, pages.size)
    // The ribbon comes out where reading stopped and hangs over the pages below.
    val at = left + (right - left) * .74f
    drawRect(Color(0xFFD63B48), Offset(pages.left, stop - .8f), Size(pages.width, 1.6f))
    drawPath(polygon(at - 5, stop - .8f, at + 5, stop - .8f, at + 5, foot + 12, at, foot + 7.5f, at - 5, foot + 12), fade(stop, foot + 12, Color(0xFFF26A62), Color(0xFFC22F42)))
}

/** Two mountains in the first light. The higher one is the record, with a flag on it. */
internal fun DrawScope.summits(w: Float, h: Float, before: Float) {
    drawRect(Brush.verticalGradient(0f to Color(0xFF2C4F96), .5f to Color(0xFF8C9BD0), .85f to Color(0xFFFFC79E), startY = 0f, endY = h), size = Size(w, h))
    val top = Offset(w * .71f, 40f)
    val sun = Offset(w * .47f, h * .47f)
    glow(Color(0xFFFFE9BE), .95f, sun, 110f)
    drawCircle(Color(0xFFFFF1CC), 24f, sun)
    ridge(w, h, h * .62f, 17f, .05f, Color(0xFFA9A4CE), Color(0xFFC9AEC4), Color(0xFF9C9CCB))

    fun mountain(peak: Offset, half: Float, lit: Color, shade: Color) {
        val tall = h - peak.y
        // Parts of the half width and of the height, from the peak.
        fun shape(vararg xy: Float) = polygon(*FloatArray(xy.size) { if (it % 2 == 0) peak.x + half * xy[it] else peak.y + tall * xy[it] })
        val whole = shape(-1f, 1f, -.62f, .6f, -.5f, .55f, -.22f, .2f, -.14f, .17f, 0f, 0f, .16f, .2f, .26f, .24f, .55f, .58f, .68f, .62f, 1f, 1f)
        clipPath(whole) {
            drawRect(fade(peak.y, h, lit, lerp(lit, Color(0xFF232A57), .75f)), Offset(peak.x - half, peak.y), Size(half * 2, tall))
            // The side away from the sun.
            drawPath(shape(0f, 0f, .07f, .18f, -.03f, .32f, .12f, .52f, -.02f, .74f, .1f, 1f, 1f, 1f, 1f, 0f), fade(peak.y, h, shade, Color(0xFF1B2149)))
            drawPath(shape(-.4f, 0f, .4f, 0f, .4f, .27f, .24f, .24f, .17f, .33f, .08f, .25f, 0f, .35f, -.09f, .25f, -.17f, .34f, -.24f, .25f, -.4f, .3f), Color(0xFFFFF6EC))
            drawPath(shape(0f, 0f, .07f, .18f, .02f, .27f, .08f, .25f, .17f, .33f, .24f, .24f, .4f, .27f, .4f, 0f), Color(0xFFB9C2E6))
        }
    }
    val low = h - (h - top.y) * before.coerceIn(.42f, .9f)
    mountain(Offset(w * .24f, low), w * .36f, Color(0xFF9A86B4), Color(0xFF59588F))
    mountain(top, w * .46f, Color(0xFFB97F97), Color(0xFF4A4A86))
    cloud(Offset(w * .47f, h * .6f), 54f, Color(0xFFFFEEE4), .75f)
    cloud(Offset(w * .93f, h * .5f), 44f, Color(0xFFFFEEE4), .7f)
    drawRect(fade(h - 74, h - 8, Color(0x00151A3D), Color(0xE6151A3D)), Offset(0f, h - 74), Size(w, 74f))
    for ((x, height) in listOf(.02f to 26f, .06f to 18f, .455f to 20f, .49f to 28f, .525f to 17f, .95f to 20f, .985f to 28f)) pine(w * x, h + 2, height, Color(0xFF0E1230))

    drawLine(Color(0xFFFFF6EC), top + Offset(0f, 2f), top - Offset(0f, 32f), 2.4f, StrokeCap.Round)
    val tip = top.y - 31
    val flag = Path().apply {
        moveTo(top.x, tip)
        cubicTo(top.x + 9, tip - 5, top.x + 17, tip + 5, top.x + 27, tip)
        lineTo(top.x + 22, tip + 8)
        lineTo(top.x + 27, tip + 16)
        cubicTo(top.x + 17, tip + 21, top.x + 9, tip + 11, top.x, tip + 16)
        close()
    }
    drawPath(flag, Brush.horizontalGradient(listOf(Color(0xFFF0525A), Color(0xFFC22F4A)), top.x, top.x + 27))
}
