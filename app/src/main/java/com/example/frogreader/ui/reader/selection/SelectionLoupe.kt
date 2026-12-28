package com.example.frogreader.ui.reader.selection

import androidx.compose.animation.core.Animatable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.pdf.selection.text.LoupePlace
import kotlin.math.roundToInt

/** What the loupe looks at: a place along a line of text. */
internal data class LoupeTarget(val x: Float, val line: Rect)

/**
 * The loupe over the text a finger is choosing: a fingertip covers about three words.
 *
 * It follows the finger and not the edge of the selection, which moves by whole words after a long
 * press. From one line to the next it glides. The page is drawn a second time, larger, and not
 * enlarged as a picture, so the letters stay sharp.
 */
@Composable
internal fun Modifier.selectionLoupe(controller: SelectionController, paper: Color, rim: Color): Modifier {
    val screen = LocalDensity.current
    val page = rememberGraphicsLayer()
    val glass = rememberGraphicsLayer()
    val shown = remember { Animatable(0f) }
    val lineY = remember { Animatable(0f) }
    var last by remember { mutableStateOf<LoupeTarget?>(null) }
    val target = controller.loupeTarget
    if (target != null) last = target
    val appear = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val glide = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val y = target?.line?.center?.y
    LaunchedEffect(y) {
        if (y == null) return@LaunchedEffect
        if (shown.value == 0f) lineY.snapTo(y) else lineY.animateTo(y, glide)
    }
    LaunchedEffect(target != null) { shown.animateTo(if (target != null) 1f else 0f, if (target != null) appear else glide) }

    return drawWithContent {
        val part = shown.value.coerceAtLeast(0f)
        val at = last
        if (at == null || part <= 0.01f || at.line.height > LoupePlace.MAX_LINE_DP.dp.toPx()) {
            drawContent()
            return@drawWithContent
        }
        page.record { this@drawWithContent.drawContent() }
        drawLayer(page)

        val middle = lineY.value
        val place = LoupePlace.over(at.x, middle - at.line.height / 2f, at.line.height, size.width, density)
        val size = IntSize(place.width.roundToInt(), place.height.roundToInt())
        val radius = size.height / 2f
        // Not the short form: a second one inside this block would take the block for its own density.
        glass.record(screen, layoutDirection, size) {
            drawRect(paper)
            withTransform({
                translate(size.width / 2f - at.x * LoupePlace.ZOOM, size.height / 2f - middle * LoupePlace.ZOOM)
                scale(LoupePlace.ZOOM, LoupePlace.ZOOM, pivot = Offset.Zero)
            }) { drawLayer(page) }
            val line = LoupePlace.RIM_DP.dp.toPx()
            drawRoundRect(
                rim, Offset(line / 2f, line / 2f), Size(size.width - line, size.height - line),
                CornerRadius(radius), Stroke(line),
            )
        }
        glass.topLeft = IntOffset(place.left.roundToInt(), place.top.roundToInt())
        glass.setRoundRectOutline(cornerRadius = radius)
        glass.clip = true
        glass.shadowElevation = LoupePlace.SHADOW_DP.dp.toPx()
        glass.alpha = part.coerceAtMost(1f)
        // It grows out of the line it shows.
        glass.pivotOffset = Offset((at.x - place.left).coerceIn(0f, place.width), place.height)
        glass.scaleX = .6f + .4f * part
        glass.scaleY = .6f + .4f * part
        drawLayer(glass)
    }
}
