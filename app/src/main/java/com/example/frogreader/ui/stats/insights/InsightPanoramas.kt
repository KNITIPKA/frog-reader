package com.example.frogreader.ui.stats.insights

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import com.example.frogreader.ui.stats.cloud
import com.example.frogreader.ui.stats.glow
import com.example.frogreader.ui.stats.pine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/* The large scenes of the cards, in dp. Like the pictures of the reading styles, they look the same in every theme. */

/** How far above the lower edge the two books stand. */
internal const val PanoramaFloor = 54f

/** One sky from noon to night. The first book stands before the sun, the second before the moon. */
internal fun DrawScope.dayIntoNight(w: Float, h: Float) {
    val ridge = h - PanoramaFloor - 14
    drawRect(
        Brush.horizontalGradient(
            0f to Color(0xFF3F97D3), .3f to Color(0xFF5BA0D6), .5f to Color(0xFF5A6DB0), .7f to Color(0xFF292B68), 1f to Color(0xFF0E1236), startX = 0f, endX = w,
        ), size = Size(w, h),
    )
    // The day goes down between the two.
    glow(Color(0xFFFF9E7A), .95f, Offset(w * .5f, ridge + 4), w * .36f)
    drawRect(Brush.verticalGradient(listOf(Color(0x33102050), Color(0x00FFFFFF), Color(0x40FFE3C4)), 0f, ridge), size = Size(w, ridge + 12))

    val sun = Offset(w * .25f, ridge - 48)
    glow(Color(0xFFFFE9A0), .95f, sun, 108f)
    drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFE68A), Color(0xFFFFB648)), sun.y - 56, sun.y + 56), 56f, sun)

    val moon = Offset(w * .75f, ridge - 48)
    val random = Random(11)
    repeat(70) {
        val at = Offset(w * (.52f + random.nextFloat() * .48f), random.nextFloat() * (ridge - 6))
        val clear = ((at.x / w - .52f) / .16f).coerceIn(0f, 1f)
        if ((at - moon).getDistance() > 62) drawCircle(Color.White, .5f + random.nextFloat() * .9f, at, (.35f + random.nextFloat() * .6f) * clear)
    }
    glow(Color(0xFFE9E4FF), .55f, moon, 104f)
    drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFFBEA), Color(0xFFD9D3EC)), moon.y - 56, moon.y + 56), 56f, moon)
    for ((x, y, radius) in listOf(Triple(-46f, -8f, 6f), Triple(-38f, 22f, 8f), Triple(-24f, -46f, 5f), Triple(45f, -20f, 7f), Triple(44f, 14f, 5f), Triple(14f, -51f, 3.4f)))
        drawCircle(Color(0xFFB9B2D6), radius, moon + Offset(x, y), .4f)

    cloud(Offset(w * .07f, 30f), 36f, Color.White, .85f)
    cloud(Offset(w * .46f, 30f), 38f, Color(0xFFFFEDE4), .7f)

    ridge(w, h, ridge - 14, 15f, .1f, Color(0xFF6FA79B), Color(0xFF8A6787), Color(0xFF27265A))
    ridge(w, h, ridge - 3, 8f, .55f, Color(0xFF3F7F70), Color(0xFF54456E), Color(0xFF191B47))
    val dusk = Color(0xFF2C2A4E)
    for ((x, height) in listOf(.465f to 20f, .497f to 30f, .53f to 23f)) pine(w * x, ridge + 9, height, dusk)
    ridge(w, h, ridge + 6, 4f, .3f, Color(0xFF1F5449), Color(0xFF262346), Color(0xFF0D1030))
}

/** A range of hills under the light of its part of the day. */
internal fun DrawScope.ridge(w: Float, h: Float, y: Float, rise: Float, phase: Float, day: Color, dusk: Color, night: Color) {
    val line = Path().apply {
        moveTo(0f, h)
        for (step in 0..48) {
            val part = step / 48f
            lineTo(w * part, y - rise * (sin((part * 1.6f + phase) * 2 * PI.toFloat()) * .7f + cos((part * 2.7f + phase) * 2 * PI.toFloat()) * .3f))
        }
        lineTo(w, h)
        close()
    }
    drawPath(line, Brush.horizontalGradient(0f to day, .3f to day, .5f to dusk, .72f to night, 1f to night, startX = 0f, endX = w))
}

/** Something stands here and keeps the light off the ground. */
internal fun DrawScope.groundShadow(middle: Float, y: Float, width: Float) {
    for (part in 3 downTo 1) {
        val reach = width * (.44f + part * .06f)
        drawOval(Color.Black, Offset(middle - reach, y - 2f - part), Size(reach * 2, 4f + part * 2), alpha = .16f)
    }
}

/** Where the steps to the end of a book are. */
internal class Stairs(private val w: Float, h: Float, private val count: Int) {
    val floor = h - 14
    private val from = 112f
    val width = (w - from) / count
    fun left(step: Int) = from + width * step
    fun top(step: Int) = floor - if (count == 1) 60f else 34 + 66f * step / (count - 1)
}

/** As many steps as sittings, up to the flag, at the end of the day. */
internal fun DrawScope.stairs(w: Float, h: Float, count: Int) {
    val plan = Stairs(w, h, count)
    drawRect(Brush.verticalGradient(0f to Color(0xFF43224F), .45f to Color(0xFFB2546E), .8f to Color(0xFFFFB27C), startY = 0f, endY = h), size = Size(w, h))
    val pole = Offset(plan.left(count - 1) + plan.width / 2, plan.top(count - 1))
    // Halfway up, so that the steps cover a part of it.
    val sun = Offset(plan.left(0) + (w - plan.left(0)) * .34f, plan.floor - 74)
    glow(Color(0xFFFFDFA0), .9f, sun, 110f)
    drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFF4CF), Color(0xFFFFCF8A)), sun.y - 38, sun.y + 38), 38f, sun)
    cloud(Offset(w * .7f, 26f), 40f, Color(0xFFFFC9AE), .5f)
    cloud(Offset(w * .13f, 24f), 30f, Color(0xFFFFC9AE), .4f)
    ridge(w, h, plan.floor - 30, 12f, .2f, Color(0xFFC9657A), Color(0xFFD9777B), Color(0xFFD9777B))
    ridge(w, h, plan.floor - 12, 7f, .7f, Color(0xFF8F4063), Color(0xFF9C4766), Color(0xFF9C4766))

    drawRect(Color(0xFF2B1433), Offset(0f, plan.floor), Size(w, h - plan.floor))
    repeat(count) { step ->
        val at = Offset(plan.left(step), plan.top(step))
        val near = if (count == 1) 1f else step / (count - 1f)
        val face = lerp(Color(0xFF6A2F57), Color(0xFF9A4163), near)
        drawRect(Brush.verticalGradient(listOf(face, Color(0xFF2B1433)), at.y, h + 26), at, Size(plan.width + .5f, h - at.y))
        // The side in the shade and the tread in the last light.
        drawRect(Brush.horizontalGradient(listOf(Color(0x59180A20), Color(0x00180A20)), at.x, at.x + 9), at, Size(9f, h - at.y))
        drawRoundRect(Color(0xFFFFD3A1), at - Offset(1.5f, 1.5f), Size(plan.width + 1.5f, 4f), CornerRadius(1.5f))
    }

    val tip = pole.y - 44
    drawLine(Color(0xFFFFE9C9), pole, Offset(pole.x, tip), 2.6f, StrokeCap.Round)
    drawCircle(Color(0xFFFFE9C9), 2.6f, Offset(pole.x, tip))
    // Over the steps: beside the last one there may be no room.
    val flag = Path().apply {
        moveTo(pole.x, tip + 3)
        cubicTo(pole.x - 9, tip - 3, pole.x - 17, tip + 8, pole.x - 28, tip + 3)
        lineTo(pole.x - 23, tip + 11)
        lineTo(pole.x - 28, tip + 19)
        cubicTo(pole.x - 17, tip + 24, pole.x - 9, tip + 13, pole.x, tip + 19)
        close()
    }
    drawPath(flag, Brush.horizontalGradient(listOf(Color(0xFFFFC777), Color(0xFFFFF0CF)), pole.x - 28, pole.x))
    for ((x, y) in listOf(.4f to 26f, .455f to 19f)) {
        val bird = Path().apply { moveTo(w * x - 5, y - 2); quadraticTo(w * x - 2, y - 4, w * x, y); quadraticTo(w * x + 2, y - 4, w * x + 5, y - 2) }
        drawPath(bird, Color(0xFF5B2750), style = Stroke(1.3f, cap = StrokeCap.Round))
    }
}
