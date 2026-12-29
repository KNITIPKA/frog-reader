package com.example.frogreader.ui.stats.insights

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.example.frogreader.ui.stats.cloud
import com.example.frogreader.ui.stats.fade
import com.example.frogreader.ui.stats.pine
import com.example.frogreader.ui.stats.reflection
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/* The large scenes of the cards, in dp. Like the pictures of the reading styles, they look the same in every theme. */

/** How far above the lower edge the two books stand. */
internal const val PanoramaFloor = 66f

/** The books sit on a windowsill, in front of the same lake at opposite ends of the day. */
internal fun DrawScope.dayIntoNight(w: Float, h: Float) {
    val sill = h - PanoramaFloor
    val lake = sill - 38
    fun across(day: Long, dusk: Long, night: Long) = Brush.horizontalGradient(
        0f to Color(day), .28f to Color(day), .5f to Color(dusk), .72f to Color(night), 1f to Color(night), startX = 0f, endX = w,
    )
    drawRect(across(0xFF78B4B9, 0xFF7E8DA4, 0xFF19274C), size = Size(w, h))
    drawRect(fade(0f, lake, Color(0x00FFC187), Color(0xFFFFD18F)), size = Size(w, lake + 1), alpha = .85f)
    drawRect(Brush.horizontalGradient(listOf(Color(0x00212750), Color(0xEE212750)), w * .4f, w * .82f), size = Size(w, lake + 1))
    val sun = Offset(w * .088f, 27f)
    val moon = Offset(w - sun.x, 25f)
    drawCircle(Color(0xFFFFF0BE), minOf(w * .057f, 18f), sun)
    cloud(Offset(w * .39f, 16f), 44f, Color(0xFFFFF2D9), .86f)
    val random = Random(11)
    repeat(32) {
        val at = Offset(w * (.54f + random.nextFloat() * .46f), 5 + random.nextFloat() * (lake - 8))
        if ((at - moon).getDistance() > 20) drawCircle(PhotoPaper, .4f + random.nextFloat() * .6f, at, .72f)
    }
    crescent(moon, minOf(w * .053f, 16f), Color(0xFFFFEDC1))
    ridge(w, h, lake - 18, 13f, .47f, Color(0xFF83A49C), Color(0xFFAB7983), Color(0xFF4A5079))
    ridge(w, h, lake - 6, 7f, .22f, Color(0xFF4D827D), Color(0xFF705C75), Color(0xFF28365C))
    drawRect(across(0xFF94B7A9, 0xFFCF9082, 0xFF455577), Offset(0f, lake), Size(w, h - lake))
    reflection(sun.x, lake, 31f, Color(0xFFFFE9B0))
    reflection(moon.x, lake, 31f, Color(0xFFEBE0CF))
    for (edge in listOf(0f, w)) {
        val tone = if (edge == 0f) Color(0xFF235154) else Color(0xFF14223E)
        val direction = if (edge == 0f) 1 else -1
        for ((x, tall) in listOf(2f to 52f, 9f to 37f, 16f to 24f)) pine(edge + x * direction, sill - 8, tall, tone)
    }
    ridge(w, h, sill - 9, 5f, .23f, Color(0xFF235154), Color(0xFF453C52), Color(0xFF14223E))
    drawRect(across(0xFFAD8060, 0xFF956457, 0xFF574254), Offset(0f, sill - 7), Size(w, 13f))
    drawRect(across(0xFF243D40, 0xFF292A39, 0xFF131B31), Offset(0f, sill + 6), Size(w, PanoramaFloor))
    drawLine(Color(0xFFFFDD98), Offset(0f, sill + 6), Offset(w, sill + 6), 1f, alpha = .48f)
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
