package com.example.frogreader.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import com.example.frogreader.R
import com.example.frogreader.ui.motion.Swap

/** What the frog of the app icon has in its glasses. */
internal enum class FrogLook { PLAIN, STARS, CHECKS, CROSSES, DOTS }

// The drawing is ic_frog_reader, so these are its measures and its own dark green, the same in every theme.
private const val ArtWidth = 1440f
private const val ArtHeight = 1512f
private val Lenses = listOf(Offset(380f, 409f), Offset(1060f, 409f))
private val LensInk = Color(0xFF1A4F38)
private val LensStar = Color(0xFFF2A93B)
private val LensCross = Color(0xFFDE6549)

@Composable
internal fun UpdateFrog(look: FrogLook, spark: Color, modifier: Modifier = Modifier) = Box(modifier.aspectRatio(ArtWidth / ArtHeight)) {
    Image(painterResource(R.drawable.ic_frog_reader), null, Modifier.fillMaxSize())
    Swap(look, Modifier.fillMaxSize()) { shown ->
        Box(Modifier.fillMaxSize().drawBehind {
            val unit = size.width / ArtWidth
            for (lens in Lenses) inLens(shown, lens * unit, unit)
            if (shown == FrogLook.STARS) {
                star(Offset(720f, 60f) * unit, 92 * unit, spark)
                star(Offset(1385f, 90f) * unit, 70 * unit, spark)
                star(Offset(40f, 830f) * unit, 62 * unit, spark)
            }
        })
    }
}

private fun DrawScope.inLens(look: FrogLook, at: Offset, unit: Float) {
    val line = Stroke(44 * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun path(points: List<Offset>) = Path().apply {
        points.forEachIndexed { index, point ->
            val place = at + point * unit
            if (index == 0) moveTo(place.x, place.y) else lineTo(place.x, place.y)
        }
    }
    when (look) {
        FrogLook.PLAIN -> Unit
        FrogLook.STARS -> star(at, 138 * unit, LensStar)
        FrogLook.CHECKS -> drawPath(path(listOf(Offset(-84f, 6f), Offset(-22f, 66f), Offset(88f, -62f))), LensInk, style = line)
        FrogLook.CROSSES -> {
            drawPath(path(listOf(Offset(-64f, -64f), Offset(64f, 64f))), LensCross, style = line)
            drawPath(path(listOf(Offset(64f, -64f), Offset(-64f, 64f))), LensCross, style = line)
        }
        FrogLook.DOTS -> for (x in listOf(-84f, 0f, 84f)) drawCircle(LensInk, 26 * unit, at + Offset(x, 0f) * unit)
    }
}

/** A sparkle with four rays. */
private fun DrawScope.star(at: Offset, ray: Float, color: Color) {
    val waist = ray * .16f
    drawPath(Path().apply {
        moveTo(at.x, at.y - ray)
        quadraticTo(at.x + waist, at.y - waist, at.x + ray, at.y)
        quadraticTo(at.x + waist, at.y + waist, at.x, at.y + ray)
        quadraticTo(at.x - waist, at.y + waist, at.x - ray, at.y)
        quadraticTo(at.x - waist, at.y - waist, at.x, at.y - ray)
        close()
    }, color)
}
