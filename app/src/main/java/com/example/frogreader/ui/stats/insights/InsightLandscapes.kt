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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import com.example.frogreader.ui.stats.fade
import com.example.frogreader.ui.stats.glow
import com.example.frogreader.ui.stats.pine
import com.example.frogreader.ui.stats.reflection
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/* More large scenes, each around one thing that happened. In dp, the same in every theme. */

/** How far above the lower edge the book of a sitting stands. */
internal const val SittingFloor = 18f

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
    repeat(55) {
        val part = random.nextFloat()
        val at = Offset(w * part, random.nextFloat() * (ground - 10))
        if (!sunny(part)) drawCircle(PhotoPaper, .5f + random.nextFloat() * .55f, at, .55f)
    }
    val before = skyTone(hour(0f))
    val after = skyTone(hour(1f))
    fun ground(depth: Float) = Triple(lerp(before.low, before.land, depth), lerp(skyTone(hour(.5f)).low, skyTone(hour(.5f)).land, depth), lerp(after.low, after.land, depth))
    ground(.45f).let { (day, dusk, night) -> ridge(w, h, ground - 34, 13f, .15f, day, dusk, night) }
    ground(.68f).let { (day, dusk, night) -> ridge(w, h, ground - 22, 6f, .64f, day, dusk, night) }
    val water = ground - 15
    val (left, middle, right) = ground(.5f)
    drawRect(Brush.horizontalGradient(listOf(left, middle, right), 0f, w), Offset(0f, water), Size(w, h - water))
    reflection(w * .86f, water, 18f, PhotoPaper)
    fun near(land: Color) = lerp(land, Color.Black, .28f)
    ridge(w, h, ground + 2, 5f, .35f, near(before.land), near(skyTone(hour(.5f)).land), near(after.land))
    for (edge in listOf(0f, w)) {
        val tone = near(if (edge == 0f) before.land else after.land)
        for ((x, tall) in listOf(2f to 51f, 11f to 35f, 18f to 21f)) pine(if (edge == 0f) x else w - x, ground + 8, tall, tone)
    }

    // An unbroken arc between two times. Only the endpoints represent actual readings.
    fun way(t: Float) = Offset(w * (.14f + .72f * t), 19 + 40 * (2 * t - 1) * (2 * t - 1))
    val arc = Path().apply {
        val a = way(0f)
        val b = way(1f)
        moveTo(a.x, a.y)
        quadraticTo(w / 2, -21f, b.x, b.y)
    }
    drawPath(arc, Color(0xFFFFF3D4), style = Stroke(1.4f))
    val mid = way(.5f)
    drawPath(polygon(mid.x - 3, mid.y - 4, mid.x + 5, mid.y, mid.x - 3, mid.y + 4), PhotoPaper)
    for (part in listOf(0f, 1f)) {
        val at = way(part)
        val light = Color(0xFFFFEDB1)
        if (sunny(part)) drawCircle(light, 12f, at) else crescent(at, 13f, PhotoPaper)
    }
}

/** Two straight lanes viewed from above. The books share a starting line and scale. */
internal fun DrawScope.runningTrack(w: Float, h: Float) {
    val stripe = Color(0xFFFFE7BA)
    drawRect(Color(0xFF874135), size = Size(w, h))
    drawRect(Color(0xFF733737), Offset(0f, h / 2), Size(w, h / 2))
    val finish = w - 22
    for (y in listOf(5f, h / 2, h - 5f))
        drawLine(stripe, Offset(0f, y), Offset(w, y), 1.2f, alpha = .74f)
    val cell = h / 30
    for (row in 0..29) for (column in 0..1) {
        drawRect(if ((row + column) % 2 == 0) stripe else Color(0xFF39202C),
            Offset(finish + column * cell, row * cell), Size(cell + .1f, cell + .1f))
    }
}

/** Where a thing at the front of the shelf stands, up from the lower edge. */
internal const val ShelfFront = 24f

/** The middle of the book on the shelf, from the start of the scene. */
internal fun shelfBook(w: Float): Float = maxOf(w * .49f, 134f)

/** The calendar on the shelf, by its left and top edge, and its size. */
internal val ShelfCalendar = Rect(15f, 70f, 87f, 150f)
internal val CalendarInk = Color(0xFF3A2430)

/** A bookcase nobody touched for long: spines under dust, a web in the corner. The book itself stands in front of them. */
internal fun DrawScope.longOnShelf(w: Float, h: Float) {
    val board = h - 39
    val side = w - 8
    drawRect(fade(0f, board, Color(0xFF2B1F2E), Color(0xFF513746)), size = Size(w, board + 5))
    val book = shelfBook(w)
    glow(Color(0xFFFFCB8A), .32f, Offset(book, board - 48), 130f)

    // The neighbours, from the side of the bookcase inwards.
    val tones = listOf(0xFF4B6869, 0xFF904F44, 0xFFB58855, 0xFF455459, 0xFF705163, 0xFF995249, 0xFF496460, 0xFF9C754E).map { Color(it) }
    val widths = listOf(21f, 15f, 25f, 18f, 14f, 23f, 17f, 20f)
    val heights = listOf(94f, 82f, 101f, 88f, 97f, 78f, 92f, 85f)
    var right = side - 3
    var index = 0
    while (right - widths[index % widths.size] > ShelfCalendar.right + 14) {
        val width = widths[index % widths.size]
        val top = board + 5 - heights[index % heights.size]
        val tone = tones[index % tones.size]
        val left = right - width
        drawRoundRect(tone, Offset(left, top), Size(width - 1, board + 5 - top), CornerRadius(2f))
        drawRect(Color.Black, Offset(left, top), Size(width * .21f, board + 5 - top), alpha = .17f)
        val bands = if (index % 2 == 0) listOf(7f, 10f, 60f, 63f) else listOf(15f, 57f)
        for (band in bands) drawRect(Color(0xFFEBCF9B), Offset(left, top + band), Size(width - 1, 1.6f), alpha = .55f)
        drawRoundRect(Color(0xFFD9CFCB), Offset(left - .5f, top - 2f), Size(width, 2f), CornerRadius(1f), alpha = .55f)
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
    val reach = listOf(63f, 47f, 44f, 42f, 41f, 46f)
    fun onWeb(ray: Int, part: Float) = (angles[ray] * PI.toFloat() / 180).let { corner + Offset(-cos(it), sin(it)) * (reach[ray] * part) }
    for (ray in angles.indices) drawLine(thread, corner, onWeb(ray, 1f), .9f, alpha = .7f)
    for (part in listOf(.26f, .46f, .68f, .9f)) for (ray in 0 until angles.lastIndex) {
        val from = onWeb(ray, part)
        val to = onWeb(ray + 1, part)
        val sag = ((from + to) / 2f).let { it + (corner - it) * .14f }
        drawPath(Path().apply { moveTo(from.x, from.y); quadraticTo(sag.x, sag.y, to.x, to.y) }, thread, .65f, Stroke(.9f))
    }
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
    for (x in listOf(page.left + 16, page.right - 16)) {
        drawCircle(Color(0xFF7E2632), 3.6f, Offset(x, page.top + 13))
        drawLine(Color(0xFFE9DFD8), Offset(x, page.top - 5), Offset(x, page.top + 12), 3.4f, StrokeCap.Round)
    }
}

/** The read pages lie above the ribbon. Its edge and the adjacent percentage share a baseline. */
internal fun stopHeight(part: Float) = 44f + 54f * part

internal fun DrawScope.leftOnTable(w: Float, h: Float, part: Float) {
    val desk = Color(0xFF382D44)
    val cloth = Color(0xFF965069)
    val gold = Color(0xFFF4C581)
    val left = w * .065f
    val right = w * .60f
    val depth = (right - left) * .19f
    val stop = stopHeight(part)
    drawRect(fade(0f, h, Color(0xFF57435C), desk), size = Size(w, h))
    // The top of the cloth binding in perspective. The two hairlines follow its edges.
    drawPath(polygon(left, 100f, right, 100f, right + depth, 113f, left + depth, 113f), Color.Black, .27f)
    drawPath(polygon(left, 40f, left + depth, 14f, right + depth, 14f, right, 40f), cloth)
    for (d in listOf(0f, 2.5f)) {
        val start = left + 13 + d
        val end = right - 10 - d
        val back = depth * (.82f - d / 26)
        val front = depth * (.18f + d / 26)
        drawPath(polygon(start + front, 35 - d, start + back, 19 + d, end + back, 19 + d, end + front, 35 - d),
            gold, alpha = .77f, style = Stroke(.65f))
    }
    val center = (left + right + depth) / 2
    drawPath(polygon(center, 24f, center + 12, 27f, center, 30f, center - 12, 27f), gold)
    // Only the spine, on the left, joins the two boards. On the other sides the pages lie open between them.
    val board = Color(0xFF713249)
    val shade = Color(0xFF4F243E)
    val pages = Rect(left + 8, 44f, right - 4, 98f)
    drawPath(polygon(pages.right, 98f, pages.right + depth, 72f, right + depth, 72f, right, 98f), shade)
    drawPath(polygon(pages.right, 44f, pages.right + depth, 18f, pages.right + depth, 72f, pages.right, 98f), Color(0xFFC69473))
    drawPath(polygon(pages.right, 44f, pages.right + depth, 18f, pages.right + depth, stop - 26, pages.right, stop), Color(0xFFAE7751))
    drawRect(Color(0xFFFBE8BE), pages.topLeft, pages.size)
    drawRect(Color(0xFFDCAA71), pages.topLeft, Size(pages.width, stop - pages.top))
    repeat(20) { index ->
        val y = pages.top + 2.5f * (index + 1)
        drawLine(PhotoInk, Offset(pages.left, y), Offset(pages.right, y), .55f, alpha = .36f)
        drawLine(PhotoInk, Offset(pages.right, y), Offset(pages.right + depth, y - 26), .55f, alpha = .32f)
    }
    drawRect(Brush.horizontalGradient(listOf(Color(0x663C1E33), Color(0x003C1E33)), pages.left, pages.left + 21), pages.topLeft, pages.size)
    // The upper board stands out over the pages and leaves a shadow on them.
    drawPath(polygon(pages.left, 44f, pages.right, 44f, pages.right + depth, 18f, pages.right + depth, 21f, pages.right, 47f, pages.left, 47f), shade, .4f)
    drawPath(polygon(right, 40f, right + depth, 14f, right + depth, 18f, right, 44f), shade)
    drawPath(polygon(right, 98f, right + depth, 72f, right + depth, 78f, right, 104f), shade)
    drawPath(Path().apply { addRoundRect(RoundRect(Rect(left, 39f, pages.left, 104f), CornerRadius(8f), CornerRadius.Zero, CornerRadius.Zero, CornerRadius(8f))) }, board)
    drawRect(board, Offset(pages.left - 1, 39.5f), Size(right - pages.left + 1, 4.5f))
    drawRect(board, Offset(pages.left - 1, 98f), Size(right - pages.left + 1, 6f))
    val tab = left + pages.width * .7f
    drawRect(LeafRed, Offset(pages.left, stop - 1), Size(pages.width, 2f))
    drawPath(polygon(tab - 8, stop - 1, tab + 8, stop - 1, tab + 8, 119f, tab, 112f, tab - 8, 119f), Color(0xFFCA4345))
    drawLine(gold, Offset(tab - 5, stop), Offset(tab - 5, 111f), .8f, alpha = .74f)
    drawLine(PhotoPaper, Offset(pages.right, stop), Offset(w * .724f, stop), 1.25f)
    drawCircle(PhotoPaper, 3f, Offset(pages.right, stop))
}

/** Two mountains in the first light. The higher one is the record, with a flag on it. */
internal fun DrawScope.summits(w: Float, h: Float, before: Float) {
    drawRect(Brush.verticalGradient(0f to Color(0xFF42587C), .5f to Color(0xFFE49276), .85f to Color(0xFFFFC79E), startY = 0f, endY = h), size = Size(w, h))
    val top = Offset(w * .74f, 50f)
    val sun = Offset(w * .47f, h * .47f)
    glow(Color(0xFFFFE9BE), .3f, sun, 88f)
    drawCircle(Color(0xFFFFF1CC), 19f, sun)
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
