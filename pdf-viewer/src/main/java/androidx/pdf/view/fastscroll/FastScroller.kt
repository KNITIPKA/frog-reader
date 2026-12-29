/*
 * Copyright 2025 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package androidx.pdf.view.fastscroll

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Range
import android.util.StateSet
import android.view.animation.PathInterpolator
import androidx.annotation.RestrictTo
import androidx.annotation.VisibleForTesting
import androidx.core.animation.doOnEnd
import androidx.core.graphics.toRect
import androidx.pdf.R
import androidx.pdf.util.buildPageIndicatorLabel
import kotlin.math.roundToInt

/**
 * Manages and draws the fast scroller UI element.
 *
 * This class is responsible for controlling the behavior and rendering of the fast scroller, which
 * provides a visual indicator of the current scroll position and allows for quick navigation within
 * a scrollable view. It collaborates with a [FastScrollDrawer] to handle the drawing and a
 * [FastScrollCalculator] to perform scroll calculations.
 *
 * @param fastScrollDrawer The [FastScrollDrawer] that handles the actual drawing of the fast
 *   scroller UI.
 * @param scrollCalculator The [FastScrollCalculator] that performs scroll-related calculations.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public class FastScroller(
    @get:VisibleForTesting public val fastScrollDrawer: FastScrollDrawer,
    private val scrollCalculator: FastScrollCalculator,
) {
    internal var fastScrollY: Int = 0
        private set
    private var thumbTrack = IntRange.EMPTY
    private var grabbedTrack = IntRange.EMPTY
    private var hasThumb = false
    internal val hasVisibleThumb: Boolean
        get() = hasThumb && fastScrollDrawer.alpha != FastScrollDrawer.GONE_ALPHA
    internal var isDragging = false
        set(value) {
            if (value && !field) {
                grabbedTrack = thumbTrack
                returnAnimator?.cancel()
                returning = 0f
            } else if (!value && field) returnToPage()
            field = value
            // A stateful thumb can show that it is held.
            fastScrollDrawer.thumbDrawable?.state = if (value) HELD_STATE else StateSet.NOTHING
        }

    private var hideValueAnimator: ValueAnimator? = null

    private val handler = Handler(Looper.getMainLooper())
    private var hideRunnable: Runnable? = null

    internal var shouldAutoHide: Boolean = true
        set(value) {
            if (field != value) {
                field = value
            }
        }

    internal var isFastScrollerVisible: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                visibilityChangeListener?.invoke(value)
            }
        }

    internal var visibilityChangeListener: ((Boolean) -> Unit)? = null

    /**
     * Draws the fast scroller on the canvas.
     *
     * This method handles the drawing of the fast scroller, which provides a visual indication of
     * the current scroll position and allows for quick navigation within a scrollable view. It
     * calculates the vertical position of the scroller and then delegates the actual drawing to the
     * `renderer`.
     *
     * @param canvas The canvas on which to draw the scroller.
     * @param scrollY The raw vertical scroll position in pixels.
     * @param viewWidth The width of the view in pixels.
     * @param viewHeight The height of the view in pixels.
     * @param visiblePages The range of pages that are currently visible.
     * @param maxScrollY The maximum document scroll offset in pixels.
     */
    internal fun drawScroller(
        canvas: Canvas,
        scrollY: Int,
        viewWidth: Int,
        viewHeight: Int,
        visiblePages: Range<Int>,
        maxScrollY: Int,
        topInset: Int,
        bottomInset: Int,
    ) {
        val available = scrollCalculator.thumbTrack(viewHeight, fastScrollDrawer.thumbHeightPx, topInset, bottomInset)
        // Keep the grabbed track if panels recede, but respect panels entering it mid-gesture.
        thumbTrack = if (isDragging && !available.isEmpty()) {
            maxOf(available.first, grabbedTrack.first)..minOf(available.last, grabbedTrack.last)
        } else available
        hasThumb = maxScrollY > 0 && thumbTrack.first < thumbTrack.last
        if (!hasThumb) return

        if (isDragging) {
            fastScrollY = fastScrollY.coerceIn(thumbTrack)
        } else {
            val fraction = scrollY.coerceIn(0, maxScrollY).toDouble() / maxScrollY
            val place = scrollCalculator.computeThumbPosition(fraction, thumbTrack)
            fastScrollY = (place + (releasedY - place) * returning).roundToInt().coerceIn(thumbTrack)
        }

        (fastScrollDrawer.thumbDrawable as? FastScrollThumb)
            ?.setRoom(above = fastScrollY - thumbTrack.first, below = thumbTrack.last - fastScrollY)
        fastScrollDrawer.draw(canvas, xOffset = viewWidth, yOffset = fastScrollY, visiblePages)
    }

    private val scrubber = FastScrollScrubber(fastScrollDrawer.context.resources.displayMetrics.density)

    internal fun startScrubbing(scrollY: Int, maxScrollY: Int, pageCount: Int, eventTime: Long) {
        // From the page itself, not from the thumb: a pixel of the thumb can be more than a page.
        val fraction = if (maxScrollY > 0) scrollY.toDouble() / maxScrollY else 0.0
        scrubber.start(fraction, pageCount, fastScrollY.toFloat(), eventTime)
    }

    /**
     * Keeps the thumb under the finger and returns the place in the document. The two part when the
     * finger is slow, see [FastScrollScrubber]; let go, the thumb returns to the place of the page.
     */
    internal fun moveThumb(thumbY: Float, eventTime: Long): Double? {
        if (!hasThumb) return null
        fastScrollY = thumbY.roundToInt().coerceIn(thumbTrack)
        return scrubber.move(thumbY, eventTime, thumbTrack)
    }

    private var returnAnimator: ValueAnimator? = null

    /** 1 where the thumb was let go, 0 at the place of the page. */
    private var returning = 0f
    private var releasedY = 0

    private fun returnToPage() {
        releasedY = fastScrollY
        returning = 1f
        returnAnimator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = RETURN_DURATION_MILLIS
            interpolator = PathInterpolator(.2f, 0f, 0f, 1f)
            addUpdateListener {
                returning = it.animatedValue as Float
                fastScrollDrawer.thumbDrawable?.invalidateSelf()
            }
            start()
        }
    }

    public fun show(onAnimationEnd: () -> Unit) {
        cancelHide()
        isFastScrollerVisible = true
        fastScrollDrawer.alpha = FastScrollDrawer.VISIBLE_ALPHA
        if (shouldAutoHide && !isDragging) {
            animate(onAnimationEnd)
        } else {
            onAnimationEnd()
        }
    }

    public fun hide() {
        cancelHide()
        fastScrollDrawer.alpha = FastScrollDrawer.GONE_ALPHA
        isFastScrollerVisible = false
    }

    private fun cancelHide() {
        hideValueAnimator?.cancel()
        hideValueAnimator = null
        hideRunnable?.let { handler.removeCallbacks(it) }
        hideRunnable = null
    }

    private fun animate(onAnimationUpdate: () -> Unit) {
        if (areAnimationsEnabled()) {
            hideValueAnimator =
                ValueAnimator.ofInt(FastScrollDrawer.VISIBLE_ALPHA, FastScrollDrawer.GONE_ALPHA)
                    .apply {
                        startDelay = HIDE_DELAY_MS
                        duration = HIDE_ANIMATION_DURATION_MILLIS
                        addUpdateListener { animation ->
                            fastScrollDrawer.alpha = animation.animatedValue as Int
                            onAnimationUpdate()
                        }
                        doOnEnd { isFastScrollerVisible = false }
                        start()
                    }
        } else {
            // Handle when animations are disabled
            fastScrollDrawer.alpha = FastScrollDrawer.VISIBLE_ALPHA
            val runnable = Runnable {
                fastScrollDrawer.alpha = FastScrollDrawer.GONE_ALPHA
                isFastScrollerVisible = false
                onAnimationUpdate()
                hideRunnable = null
            }
            hideRunnable = runnable
            handler.postDelayed(
                runnable,
                HIDE_DELAY_MS + HIDE_ANIMATION_DURATION_MILLIS,
            ) // Simulate total time
        }
    }

    // In case of integration tests, animations are disabled by default. In that case, we will need
    // to explicit check the settings and handle the visibility of the scrubber.
    private fun areAnimationsEnabled(): Boolean {
        return Settings.Global.getFloat(
            fastScrollDrawer.context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) != 0f
    }

    /**
     * Checks if a touch event is within the visible bounds of the fast scroll scrubber.
     *
     * @param x x-coordinate of the touch event
     * @param y y-coordinate of the touch event
     * @param viewWidth Width of the view in pixels
     * @return True if the touch event is within the bounds of the scrubber, false otherwise.
     */
    internal fun isPointOnThumb(x: Float, y: Float, viewWidth: Int): Boolean {
        return getTouchArea(viewWidth, touchArea) && x > touchArea.left &&
            y >= touchArea.top && y <= touchArea.bottom
    }

    private val touchArea = Rect()

    /** Where the thumb can be taken: a little more than its bounds. False when there is no thumb to take. */
    internal fun getTouchArea(viewWidth: Int, out: Rect): Boolean {
        if (!hasVisibleThumb) return false
        val reach = (TOUCH_REACH_DP * fastScrollDrawer.context.resources.displayMetrics.density).roundToInt()
        out.set(
            viewWidth - (fastScrollDrawer.thumbWidthPx + fastScrollDrawer.thumbMarginEnd),
            fastScrollY - reach,
            viewWidth,
            fastScrollY + fastScrollDrawer.thumbHeightPx + reach,
        )
        return true
    }

    /**
     * Checks if a touch event is within the visible bounds of the page indicator.
     *
     * @param visiblePages The range of pages that are currently visible.
     * @param x x-coordinate of the touch event
     * @param y y-coordinate of the touch event
     * @param pageCount Total number of pages
     * @param viewWidth Width of the view in pixels
     * @param scrollX The raw horizontal scroll position in pixels.
     * @return True if the touch event is within the bounds of the page indicator, false otherwise.
     */
    internal fun isPointOnIndicator(
        context: Context,
        visiblePages: Range<Int>,
        x: Float,
        y: Float,
        pageCount: Int,
        viewWidth: Int,
        scrollX: Int,
    ): Boolean {
        if (!hasVisibleThumb) return false
        val textLabel =
            buildPageIndicatorLabel(
                context,
                visiblePages,
                pageCount,
                R.string.label_page_single,
                R.string.label_page_range,
            )
        val indicatorRect =
            fastScrollDrawer.calculatePageIndicatorBounds(
                textLabel,
                xOffset = scrollX + viewWidth,
                thumbTopPx = fastScrollY,
            )
        return indicatorRect.contains(x.toInt(), y.toInt())
    }

    internal fun getThumbScreenBounds(): Rect {
        return fastScrollDrawer.thumbBounds.toRect()
    }

    internal fun getIndicatorScreenBounds(): Rect {
        return fastScrollDrawer.pageIndicatorBounds.toRect()
    }

    public companion object {
        private const val TOUCH_REACH_DP = 12
        private const val RETURN_DURATION_MILLIS = 320L
        private val HELD_STATE = intArrayOf(android.R.attr.state_pressed)
        public const val HIDE_ANIMATION_DURATION_MILLIS: Long = 200L
        public const val HIDE_DELAY_MS: Long = 1800L
    }
}
