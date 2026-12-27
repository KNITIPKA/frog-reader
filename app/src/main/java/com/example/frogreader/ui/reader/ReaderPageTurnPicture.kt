package com.example.frogreader.ui.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.frogreader.data.PageTurnAnimation
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * A little book of endless pages, drawn 60 by 44. At [place] 3 its third page is at rest, at 3.4 that page is on its
 * way out. A finished turn looks just like the drawing before it, so nothing jumps back.
 */
@Composable
internal fun PageTurnPicture(way: PageTurnAnimation, colors: ReaderColors, place: () -> Float) {
    Canvas(Modifier.size(53.dp, 39.dp)) {
        val page = floor(place()).toInt()
        val turned = place() - page
        scale(size.width / 60f, Offset.Zero) {
            when (way) {
                PageTurnAnimation.SLIDE -> slide(page, turned, colors)
                PageTurnAnimation.CASCADE -> stack(page, turned, colors)
                PageTurnAnimation.PAGE_CURL -> curl(page, turned, colors)
                PageTurnAnimation.NONE -> page(page, Rect(13f, 0f, 47f, 44f), colors)
            }
        }
    }
}

private const val Corner = 5f

private fun sheet(at: Rect) = Path().apply { addRoundRect(RoundRect(at, CornerRadius(Corner))) }

private fun DrawScope.page(number: Int, at: Rect, colors: ReaderColors, rows: Int = 4, paper: Color = colors.picturePaper, ink: Float = 1f, alpha: Float = 1f) {
    drawRoundRect(paper, at.topLeft, at.size, CornerRadius(Corner), alpha = alpha)
    // Neighbours differ in their lines, or a turned page would look like the same one.
    val lines = if (number % 2 == 0) floatArrayOf(1f, 1f, 1f, .6f) else floatArrayOf(.62f, 1f, 1f, .85f)
    repeat(rows) { row ->
        val length = (at.width - 14f) * if (row == rows - 1) minOf(lines[3], .6f + .12f * (number % 2)) else lines[row]
        val from = Offset(at.left + 7f, at.top + 11f + 7f * row)
        drawLine(colors.pictureLine, from, from.copy(x = from.x + length), 3f, StrokeCap.Round, alpha = alpha * ink)
    }
}

/** Pages side by side go past a window. */
private fun DrawScope.slide(page: Int, turned: Float, colors: ReaderColors) {
    clipRect(0f, 0f, 60f, 44f) {
        for (next in -1..1) {
            val left = 27f + 38f * (next - turned)
            page(page + next, Rect(left, 0f, left + 33f, 44f), colors, rows = 3)
        }
    }
    // It steps aside while the gap between the pages goes under it.
    val midway = sin(turned * PI.toFloat())
    val nudge = -4f * midway
    val arrow = Path().apply { moveTo(51f + nudge, 36f); lineTo(36f + nudge, 36f); moveTo(41f + nudge, 31f); lineTo(36f + nudge, 36f); lineTo(41f + nudge, 41f) }
    drawPath(arrow, colors.accent, alpha = (1f - 1.6f * midway).coerceAtLeast(0f), style = Stroke(2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** The upper page leaves over the edge, as it does over the edge of the screen, and the one under it comes up into its place. */
private fun DrawScope.stack(page: Int, turned: Float, colors: ReaderColors) {
    // The third page looks out only when the second has made room.
    val third = ((turned - .35f) / .65f).coerceIn(0f, 1f)
    if (third > 0f) drawRoundRect(colors.pictureLine, Offset(14f + 8f * third, 3f), Size(31f, 38f), CornerRadius(Corner), alpha = third)
    val under = lerp(Rect(22f, 3f, 53f, 41f), Rect(8f, 0f, 41f, 44f), turned)
    page(page + 1, under, colors, paper = lerp(colors.pictureLine, colors.picturePaper, turned), ink = turned)
    if (turned == 0f) return page(page, Rect(8f, 0f, 41f, 44f), colors)
    clipPath(sheet(Rect(8f, 0f, 70f, 44f))) {
        val left = 8f - 38f * turned
        drawRoundRect(colors.shadow, Offset(left + 2f, 0f), Size(33f, 44f), CornerRadius(Corner), alpha = .22f)
        page(page, Rect(left, 0f, left + 33f, 44f), colors)
    }
}

/** The corner is pulled across, and the back of the page follows the fold. In the second half the next corner lifts. */
private fun DrawScope.curl(page: Int, turned: Float, colors: ReaderColors) {
    val pulled = (turned * 2f).coerceAtMost(1f)
    val over = pulled * pulled * (3f - 2f * pulled)
    val lifted = turned * 2f - 1f
    if (lifted > 0f) return folded(page + 1, RestAngle, lerp(FlatFold, RestFold, lifted), colors)
    folded(page, RestAngle * (1f - over), lerp(RestFold, GoneFold, over), colors, revealed = (over * 6f).coerceAtMost(1f))
}

private val CurlPage = Rect(13f, 0f, 47f, 44f)
private const val RestAngle = .6947f
private const val RestFold = 52.7f
private const val FlatFold = 64.4f
private const val GoneFold = 12f

/** [angle] is the way the fold looks, [distance] how far from the corner of the drawing it runs. */
private fun DrawScope.folded(page: Int, angle: Float, distance: Float, colors: ReaderColors, revealed: Float = 0f) {
    val x = cos(angle)
    val y = sin(angle)
    fun side(sign: Float) = Path().apply {
        val fold = Offset(x, y) * distance
        val along = Offset(-y, x) * 200f
        val away = Offset(x, y) * (200f * sign)
        val corners = listOf(fold - along, fold + along, fold + along + away, fold - along + away)
        moveTo(corners[0].x, corners[0].y)
        corners.drop(1).forEach { lineTo(it.x, it.y) }
        close()
    }
    val sheet = sheet(CurlPage)
    if (revealed > 0f) page(page + 1, CurlPage, colors, rows = 3, alpha = revealed)
    clipPath(side(-1f)) { page(page, CurlPage, colors, rows = 3) }
    // The folded part is the same page seen in the mirror of the fold.
    val mirror = Matrix().apply {
        this[0, 0] = 1f - 2f * x * x
        this[1, 0] = -2f * x * y
        this[0, 1] = -2f * x * y
        this[1, 1] = 1f - 2f * y * y
        this[3, 0] = 2f * distance * x
        this[3, 1] = 2f * distance * y
    }
    clipPath(sheet) {
        withTransform({ transform(mirror) }) { clipPath(side(1f)) { drawPath(sheet, colors.pictureLine) } }
    }
}
