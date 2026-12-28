package androidx.pdf.view

import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.view.animation.AnimationUtils
import androidx.pdf.selection.text.LoupePlace
import kotlin.math.abs
import kotlin.math.exp

/**
 * The loupe over the text a finger is choosing. The view draws its pages a second time inside it,
 * larger. It looks like the one of the book reader, with which it shares [LoupePlace].
 *
 * It glides from line to line, and grows out of the line and back.
 */
internal class SelectionLoupe(private val view: View) {
    private val density = view.resources.displayMetrics.density
    private val paper = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = LoupePlace.RIM_DP * density
    }
    private val outline = Path()

    private var wanted = false
    private var shown = 0f
    private var x = 0f
    private var y = 0f
    private var toX = 0f
    private var toY = 0f
    private var lineSize = 0f
    private var glidesDown = true
    private var lastFrame = 0L

    /** [x] and [y] are the middle of the line at the finger, in the view. */
    fun show(x: Float, y: Float, lineSize: Float, glideAcross: Boolean) {
        if (lineSize > LoupePlace.MAX_LINE_DP * density) return hide()
        toX = x
        toY = y
        glidesDown = glideAcross
        this.lineSize = lineSize
        // Only as it appears: this is called with every frame, and the time since the last one counts.
        if (!wanted && shown == 0f) {
            this.x = x
            this.y = y
            lastFrame = AnimationUtils.currentAnimationTimeMillis()
        }
        wanted = true
        view.invalidate()
    }

    fun hide() {
        if (!wanted) return
        wanted = false
        view.invalidate()
    }

    /** [canvas] is the one of the view, moved by its scroll position. */
    fun draw(canvas: Canvas, drawPages: (Canvas) -> Unit) {
        if (!step()) return
        val place = LoupePlace.over(x, y - lineSize / 2f, lineSize, view.width.toFloat(), density)
        val radius = place.height / 2f
        val night = view.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        paper.color = if (night) Color.rgb(32, 32, 36) else Color.WHITE
        paper.setShadowLayer(LoupePlace.SHADOW_DP * density, 0f, LoupePlace.SHADOW_DP * density / 3f, Color.argb(96, 0, 0, 0))
        rim.color = if (night) Color.argb(110, 255, 255, 255) else Color.argb(60, 0, 0, 0)
        outline.rewind()
        outline.addRoundRect(place.left, place.top, place.right, place.bottom, radius, radius, Path.Direction.CW)

        val saved = canvas.save()
        canvas.translate(view.scrollX.toFloat(), view.scrollY.toFloat())
        val grown = SMALLEST + (1f - SMALLEST) * shown
        canvas.scale(grown, grown, x.coerceIn(place.left, place.right), place.bottom)
        if (shown < 1f) {
            val room = LoupePlace.SHADOW_DP * density * 3f
            canvas.saveLayerAlpha(place.left - room, place.top - room, place.right + room, place.bottom + room, (shown * 255).toInt())
        }
        canvas.drawPath(outline, paper)
        val inside = canvas.save()
        canvas.clipPath(outline)
        canvas.translate(place.centerX - x * LoupePlace.ZOOM, place.centerY - y * LoupePlace.ZOOM)
        canvas.scale(LoupePlace.ZOOM, LoupePlace.ZOOM)
        canvas.translate(-view.scrollX.toFloat(), -view.scrollY.toFloat())
        drawPages(canvas)
        canvas.restoreToCount(inside)
        canvas.drawPath(outline, rim)
        canvas.restoreToCount(saved)
    }

    /** Moves on by the time since the last frame. False when there is nothing to draw. */
    private fun step(): Boolean {
        if (!wanted && shown == 0f) return false
        val now = AnimationUtils.currentAnimationTimeMillis()
        val part = 1f - exp(-(now - lastFrame).coerceIn(0L, 64L) / SETTLE_MS)
        lastFrame = now
        shown = settle(shown, if (wanted) 1f else 0f, part, near = .01f)
        x = if (glidesDown) toX else settle(x, toX, part, near = .5f)
        y = if (glidesDown) settle(y, toY, part, near = .5f) else toY
        if (shown != (if (wanted) 1f else 0f) || x != toX || y != toY) view.postInvalidateOnAnimation()
        return shown > 0f
    }

    private fun settle(from: Float, to: Float, part: Float, near: Float): Float =
        if (abs(to - from) <= near) to else from + (to - from) * part

    private companion object {
        const val SMALLEST = .6f
        const val SETTLE_MS = 45f
    }
}
