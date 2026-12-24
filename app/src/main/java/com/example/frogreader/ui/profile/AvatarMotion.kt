package com.example.frogreader.ui.profile

import android.graphics.Bitmap
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.example.frogreader.ui.motion.FrogMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The photo under the fingers: it follows them, resists past its edges, glides when thrown and comes back. */
@Stable
internal class AvatarMotion(
    private val photo: Bitmap?, private val scope: CoroutineScope, start: AvatarCrop = AvatarCrop(), private val frozen: () -> Boolean,
) {
    var crop by mutableStateOf(start)
        private set

    /** Degrees still left of a turn that is being shown. */
    var tilt by mutableFloatStateOf(0f)
        private set

    var held by mutableStateOf(false)
        private set

    /** Where the fingers are, without the resistance [crop] shows. */
    private var reach = start
    private var flight: Job? = null
    private var turning: Job? = null

    private val width get() = photo?.let { if (crop.turns % 2 == 0) it.width else it.height } ?: 1
    private val height get() = photo?.let { if (crop.turns % 2 == 0) it.height else it.width } ?: 1

    fun grab() {
        if (frozen()) return
        flight?.cancel()
        reach = crop.released(width, height)
    }

    fun drag(pan: Offset, zoom: Float, focus: Offset, across: Float) {
        if (frozen()) return
        held = true
        reach = reach.moved(width, height, across, pan.x, pan.y, zoom, focus.x, focus.y)
        crop = reach.stretched(width, height)
    }

    fun letGo(velocity: Offset, across: Float) {
        held = false
        if (frozen()) return
        // Still inside, and only a tap: a double tap may already be zooming.
        if (velocity == Offset.Zero && crop == crop.constrained(width, height)) return
        val glides = velocity.getDistance() > across * .3f
        // Where this speed would carry the photo, and the same speed for the spring to start with.
        val thrown = if (glides) crop.moved(width, height, across, velocity.x * GlideSeconds, velocity.y * GlideSeconds, 1f) else crop
        val pull = if (glides) crop.moved(width, height, across, velocity.x, velocity.y, 1f) else crop
        fly(thrown.constrained(width, height), AvatarCrop(pull.centerX - crop.centerX, pull.centerY - crop.centerY, 0f), glides)
    }

    /** Close to the point that was tapped, or back to the whole photo. */
    fun zoomAt(point: Offset, across: Float) {
        if (frozen()) return
        val target = if (crop.zoom > 1.05f) 1f else DoubleTapZoom
        fly(crop.moved(width, height, across, 0f, 0f, target / crop.zoom, point.x, point.y).constrained(width, height))
    }

    fun closer(closeness: Float) {
        if (!frozen()) fly(crop.closer(closeness, width, height))
    }

    fun rotate(): Boolean {
        if (frozen()) return false
        stop()
        crop = crop.turnedLeft()
        turnFrom(tilt + 90f)
        return true
    }

    fun reset() {
        if (frozen()) return
        flight?.cancel()
        // The same picture, only counted from the photo as it was opened.
        val source = crop.source
        val turned = if (crop.turns == 3) -90f else crop.turns * 90f
        crop = AvatarCrop(source.x, source.y, crop.zoom)
        if (turned != 0f) turnFrom(tilt + turned)
        fly(AvatarCrop())
    }

    /** Settles at once on what is really there to keep. */
    fun stop() {
        flight?.cancel()
        held = false
        crop = crop.constrained(width, height)
    }

    private fun fly(target: AvatarCrop, velocity: AvatarCrop = AvatarCrop(0f, 0f, 0f), glide: Boolean = false) {
        flight?.cancel()
        flight = scope.launch {
            val close = AvatarCrop(.0005f, .0005f, .001f)
            animate(AvatarCrop.converter(crop.turns), crop, target, velocity, if (glide) FrogMotion.fill(close) else FrogMotion.move(close)) { value, _ ->
                crop = value
            }
        }
    }

    private fun turnFrom(degrees: Float) {
        turning?.cancel()
        tilt = degrees
        turning = scope.launch { animate(degrees, 0f, animationSpec = FrogMotion.move(.05f)) { value, _ -> tilt = value } }
    }

    companion object {
        private const val DoubleTapZoom = 2.5f
        private const val GlideSeconds = .12f

        fun saver(photo: Bitmap?, scope: CoroutineScope, frozen: () -> Boolean): Saver<AvatarMotion, Any> = listSaver(
            save = { motion -> motion.crop.constrained(motion.width, motion.height).let { listOf(it.centerX, it.centerY, it.zoom, it.turns.toFloat()) } },
            restore = { AvatarMotion(photo, scope, AvatarCrop(it[0], it[1], it[2], it[3].toInt()), frozen) },
        )
    }
}
