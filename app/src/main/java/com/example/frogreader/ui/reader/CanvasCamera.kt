package com.example.frogreader.ui.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.example.frogreader.ui.motion.FrogMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Where the board is looked at from. */
@Stable
internal class CanvasCameraState {
    var zoom by mutableFloatStateOf(1f)
    var panX by mutableFloatStateOf(0f)
    var panY by mutableFloatStateOf(0f)
    var minZoom by mutableFloatStateOf(0.08f)
    var maxZoom by mutableFloatStateOf(2.5f)
    var initialized by mutableStateOf(false)
    private var animationJob: Job? = null

    fun cancelAnimation() {
        animationJob?.cancel()
        animationJob = null
    }

    fun snapTo(targetZoom: Float, targetPanX: Float, targetPanY: Float) {
        cancelAnimation()
        zoom = targetZoom.coerceIn(minZoom, maxZoom)
        panX = targetPanX
        panY = targetPanY
        initialized = true
    }

    fun animateTo(
        scope: CoroutineScope,
        targetZoom: Float,
        targetPanX: Float,
        targetPanY: Float,
    ) {
        cancelAnimation()
        val startZoom = zoom
        val startPanX = panX
        val startPanY = panY
        val clampedZoom = targetZoom.coerceIn(minZoom, maxZoom)
        animationJob = scope.launch {
            val anim = Animatable(0f)
            anim.animateTo(
                targetValue = 1f,
                animationSpec = FrogMotion.move(.0005f),
            ) {
                val t = value
                zoom = startZoom + (clampedZoom - startZoom) * t
                panX = startPanX + (targetPanX - startPanX) * t
                panY = startPanY + (targetPanY - startPanY) * t
            }
            initialized = true
        }
    }

    fun zoomAround(factor: Float, pivot: Offset) {
        cancelAnimation()
        val oldZoom = zoom
        val newZoom = (oldZoom * factor).coerceIn(minZoom, maxZoom)
        val ratio = newZoom / oldZoom
        panX = pivot.x - (pivot.x - panX) * ratio
        panY = pivot.y - (pivot.y - panY) * ratio
        zoom = newZoom
    }

    fun animateZoomAround(scope: CoroutineScope, factor: Float, pivot: Offset) {
        val oldZoom = zoom
        val newZoom = (oldZoom * factor).coerceIn(minZoom, maxZoom)
        val ratio = newZoom / oldZoom
        val targetPanX = pivot.x - (pivot.x - panX) * ratio
        val targetPanY = pivot.y - (pivot.y - panY) * ratio
        animateTo(scope, newZoom, targetPanX, targetPanY)
    }

    fun panBy(delta: Offset) {
        cancelAnimation()
        panX += delta.x
        panY += delta.y
    }
}

internal data class CanvasWorldBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(1f)
    val height: Float get() = (bottom - top).coerceAtLeast(1f)
}

internal fun computeCanvasWorldBounds(board: MarkdownCanvas): CanvasWorldBounds {
    val left = board.nodes.minOf { it.x.toFloat() }
    val top = board.nodes.minOf { node ->
        if (node.type == MarkdownCanvasNodeType.GROUP && node.label.isNotBlank()) node.y - 44f else node.y.toFloat()
    }
    val right = board.nodes.maxOf { (it.x + it.width).toFloat() }
    val bottom = board.nodes.maxOf { (it.y + it.height).toFloat() }
    return CanvasWorldBounds(left, top, right, bottom)
}

internal fun fitTargetForBounds(
    bounds: CanvasWorldBounds,
    viewport: IntSize,
    density: Float,
    paddingHorizontalPx: Float,
    paddingTopPx: Float,
    paddingBottomPx: Float,
    maxFitZoom: Float = 1.15f,
): Triple<Float, Float, Float> {
    val availW = (viewport.width - paddingHorizontalPx * 2f).coerceAtLeast(64f)
    val availH = (viewport.height - paddingTopPx - paddingBottomPx).coerceAtLeast(64f)
    val contentW = bounds.width * density
    val contentH = bounds.height * density
    val targetZoom = minOf(availW / contentW, availH / contentH).coerceIn(0.05f, maxFitZoom)
    val scaledW = contentW * targetZoom
    val scaledH = contentH * targetZoom
    val panX = paddingHorizontalPx + (availW - scaledW) / 2f - bounds.left * density * targetZoom
    val panY = paddingTopPx + (availH - scaledH) / 2f - bounds.top * density * targetZoom
    return Triple(targetZoom, panX, panY)
}
