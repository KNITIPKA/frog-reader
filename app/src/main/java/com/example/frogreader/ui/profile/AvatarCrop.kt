package com.example.frogreader.ui.profile

import androidx.compose.animation.core.AnimationVector3D
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * What the avatar shows, relative to the photo and so independent of the screen and its rotation.
 * The center is counted on the photo as it lies after [turns] quarter turns to the right;
 * every width and height below is of the photo in that position too.
 */
internal data class AvatarCrop(
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val zoom: Float = 1f,
    val turns: Int = 0,
) {
    /** Zoom as it feels: every equal step makes the photo larger by the same ratio. 0 is the whole photo, 1 the closest. */
    val closeness: Float get() = ln(zoom.coerceIn(1f, MaxZoom)) / ln(MaxZoom)

    val untouched: Boolean get() = turns == 0 && abs(centerX - .5f) < .002f && abs(centerY - .5f) < .002f && abs(zoom - 1f) < .005f

    /** The same center on the photo as it was opened. */
    val source: Offset get() = when (turns) {
        1 -> Offset(centerY, 1f - centerX)
        2 -> Offset(1f - centerX, 1f - centerY)
        3 -> Offset(1f - centerY, centerX)
        else -> Offset(centerX, centerY)
    }

    fun constrained(width: Int, height: Int): AvatarCrop = limited(width, height) { value, limit -> value.coerceIn(limit) }

    /** How far out of bounds the photo really follows the finger: less and less, like a rubber band. */
    fun stretched(width: Int, height: Int): AvatarCrop = limited(width, height) { value, limit -> bend(value, limit, Give) }
        .copy(zoom = bendZoom(Give))

    /** Undoes [stretched], for a finger that catches a photo still on its way back. */
    fun released(width: Int, height: Int): AvatarCrop = limited(width, height) { value, limit -> bend(value, limit, 1 / Give) }
        .copy(zoom = bendZoom(1 / Give))

    private inline fun limited(width: Int, height: Int, fit: (Float, ClosedFloatingPointRange<Float>) -> Float): AvatarCrop {
        require(width > 0 && height > 0)
        val scale = zoom.coerceIn(1f, MaxZoom)
        val halfSide = minOf(width, height) / scale / 2f
        // Rounding must not turn a photo without any play into an empty range.
        val x = minOf(halfSide / width, .5f)
        val y = minOf(halfSide / height, .5f)
        return copy(centerX = fit(centerX, x..1f - x), centerY = fit(centerY, y..1f - y), zoom = scale)
    }

    private fun bend(value: Float, limit: ClosedFloatingPointRange<Float>, by: Float): Float {
        val edge = value.coerceIn(limit)
        return edge + (value - edge) * by
    }

    private fun bendZoom(by: Float): Float {
        val edge = zoom.coerceIn(1f, MaxZoom)
        return edge * (zoom / edge).pow(by)
    }

    /**
     * Moves by [dx], [dy] and zooms around a point, all in pixels of a circle [viewport] wide.
     * The point is counted from the middle of the circle: what is under the fingers stays under them.
     */
    fun moved(
        width: Int, height: Int, viewport: Float, dx: Float, dy: Float, zoomChange: Float,
        focusX: Float = 0f, focusY: Float = 0f,
    ): AvatarCrop {
        if (viewport <= 0f) return this
        val next = (zoom * zoomChange).coerceIn(.2f, MaxZoom * 4)
        val side = minOf(width, height) / viewport
        val before = side / zoom
        val after = side / next
        return copy(
            centerX = centerX + (focusX * (before - after) - dx * after) / width,
            centerY = centerY + (focusY * (before - after) - dy * after) / height,
            zoom = next,
        )
    }

    fun closer(closeness: Float, width: Int, height: Int): AvatarCrop =
        copy(zoom = MaxZoom.pow(closeness.coerceIn(0f, 1f))).constrained(width, height)

    /** A quarter turn to the left. What the circle shows stays in it. */
    fun turnedLeft() = copy(centerX = centerY, centerY = 1f - centerX, turns = (turns + 3) % 4)

    /** The square to cut out, in whole pixels. */
    fun pixels(width: Int, height: Int): AvatarCropPixels {
        val crop = constrained(width, height)
        val side = (minOf(width, height) / crop.zoom).roundToInt().coerceIn(1, minOf(width, height))
        return AvatarCropPixels(
            (crop.centerX * width - side / 2f).roundToInt().coerceIn(0, width - side),
            (crop.centerY * height - side / 2f).roundToInt().coerceIn(0, height - side),
            side,
        )
    }

    companion object {
        const val MaxZoom = 5f
        private const val Give = .35f

        /** Springs move the place and the zoom; turns are a separate movement. */
        fun converter(turns: Int) = TwoWayConverter<AvatarCrop, AnimationVector3D>(
            { AnimationVector3D(it.centerX, it.centerY, it.zoom) }, { AvatarCrop(it.v1, it.v2, it.v3, turns) },
        )
    }
}

internal data class AvatarCropPixels(val left: Int, val top: Int, val side: Int)
