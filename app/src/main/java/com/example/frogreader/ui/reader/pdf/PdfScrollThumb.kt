package com.example.frogreader.ui.reader.pdf

import android.R as AndroidR
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.util.lerp
import androidx.pdf.view.fastscroll.FastScrollThumb
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.reader.ReaderColors

/**
 * The handle at the side of a PDF. At rest it is a capsule in the color of the bars with a light of the accent
 * inside. Taken, it opens and fills with the accent, and the light parts into two arrows. A fingertip hides about 45 dp
 * around the place it touches, so the open handle stands higher than that place: there it is seen. Theme colors are
 * read on each draw.
 */
internal class PdfScrollThumb(
    private val colors: () -> ReaderColors,
    private val density: Float,
) : Drawable(), FastScrollThumb {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val arrow = Path()
    private var opacity = 255
    private var filter: ColorFilter? = null

    /** 0 at rest, 1 in the hand; a little over 1 for a moment while it opens. */
    private var held = 0f
    private var speed = 0f
    private var opening: ValueAnimator? = null

    /** Where it was taken, from its middle, and how far it can still travel. */
    private var fingerY = 0f
    private var above = 0
    private var below = 0

    override fun getIntrinsicWidth(): Int = (TouchWidth * density).toInt()
    override fun getIntrinsicHeight(): Int = (RestHeight * density).toInt()
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    override fun getAlpha(): Int = opacity
    override fun setAlpha(alpha: Int) { opacity = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { filter = colorFilter; invalidateSelf() }
    override fun isStateful(): Boolean = true
    override fun setHotspot(x: Float, y: Float) { fingerY = y - bounds.exactCenterY() }
    override fun setRoom(above: Int, below: Int) { this.above = above; this.below = below }

    override fun onStateChange(state: IntArray): Boolean {
        val taken = AndroidR.attr.state_pressed in state
        opening?.cancel()
        // A spring from the current size and speed: taking it again on its way back does not start it over.
        val spring = TargetBasedAnimation(
            if (taken) FrogMotion.pop(.001f) else FrogMotion.move(.001f), Float.VectorConverter, held, if (taken) 1f else 0f, speed,
        )
        opening = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = spring.durationNanos / 1_000_000
            interpolator = LinearInterpolator()
            addUpdateListener {
                val time = (it.animatedFraction.toDouble() * spring.durationNanos).toLong()
                held = spring.getValueFromNanos(time)
                speed = spring.getVelocityVectorFromNanos(time).value
                invalidateSelf()
            }
            start()
        }
        return true
    }

    override fun jumpToCurrentState() {
        opening?.end()
    }

    override fun draw(canvas: Canvas) {
        val current = colors()
        val width = lerp(RestWidth, HeldWidth, held) * density
        val height = lerp(RestHeight, HeldHeight, held) * density
        val x = bounds.right - Margin * density - width / 2
        val y = bounds.exactCenterY() + held * heldShift(
            wanted = fingerY - FingerLift * density, extra = (HeldHeight - RestHeight) * density / 2, above = above.toFloat(), below = below.toFloat(),
        )
        val filled = held.coerceIn(0f, 1f)
        paint.colorFilter = filter
        paint.style = Paint.Style.FILL
        capsule(canvas, x, y, width, height, lerp(current.chrome, current.accent, filled).toArgb(), shadow = current.shadow.copy(alpha = .32f).toArgb())
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        capsule(canvas, x, y, width - density, height - density, lerp(current.onChrome.copy(alpha = .22f).compositeOver(current.chrome), current.accent, filled).toArgb())

        paint.color = lerp(current.accent, current.onAccent, filled).toArgb()
        paint.alpha = opacity
        paint.strokeWidth = lerp(4.5f, 3.5f, filled) * density
        for (side in intArrayOf(-1, 1)) {
            val tip = y + side * lerp(RestLight / 2, HeldHeight / 2 - ArrowInset, held) * density
            val tail = tip - side * lerp(RestLight / 2, ArrowRise, held) * density
            val spread = ArrowSpread * held.coerceAtLeast(0f) * density
            arrow.rewind()
            arrow.moveTo(x - spread, tail)
            arrow.lineTo(x, tip)
            arrow.lineTo(x + spread, tail)
            canvas.drawPath(arrow, paint)
        }
    }

    private fun capsule(canvas: Canvas, x: Float, y: Float, width: Float, height: Float, color: Int, shadow: Int? = null) {
        paint.color = color
        paint.alpha = opacity
        // The shadow fades with the handle by itself: its strength is multiplied by the alpha of the paint.
        if (shadow != null) paint.setShadowLayer(lerp(3f, 6f, held.coerceIn(0f, 1f)) * density, 0f, density, shadow) else paint.clearShadowLayer()
        canvas.drawRoundRect(x - width / 2, y - height / 2, x + width / 2, y + height / 2, width / 2, width / 2, paint)
    }

    private companion object {
        const val TouchWidth = 56f
        const val Margin = 4f
        const val RestWidth = 20f
        const val RestHeight = 64f
        const val HeldWidth = 36f
        const val HeldHeight = 84f
        const val FingerLift = 28f
        const val RestLight = 26f
        const val ArrowInset = 11f
        const val ArrowRise = 4.5f
        const val ArrowSpread = 5.5f
    }
}

/**
 * How far the open handle moves from its place to lie under the finger. It grows by [extra] at each end and stays
 * within its track, [above] and [below] it, so that it never slides under the bars.
 */
internal fun heldShift(wanted: Float, extra: Float, above: Float, below: Float): Float {
    val first = extra - above
    val last = below - extra
    return if (first <= last) wanted.coerceIn(first, last) else (first + last) / 2
}
