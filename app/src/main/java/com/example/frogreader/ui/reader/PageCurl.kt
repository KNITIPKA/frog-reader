package com.example.frogreader.ui.reader

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.semantics.pageLeft
import androidx.compose.ui.semantics.pageRight
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.scrollToIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

internal fun paperPageTurnSpec(durationMillis: Int = PageCurlMotion.TURN_DURATION_MILLIS) =
    PageCurlMotion.turnSpec(durationMillis)

@Stable
internal class PageCurlTouch {
    val session = PageCurlSession()
    var anchorY by mutableFloatStateOf(0.5f)
        private set
    var pressed by mutableStateOf(false)
        private set
    var drag by mutableStateOf<PageCurlDrag?>(null)
        private set
    var followsPointer by mutableStateOf(false)
        private set
    var gesture by mutableStateOf<PageCurlGesture?>(null)
        private set
    var gestureProgress by mutableFloatStateOf(0f)
        private set
    var releasePage by mutableStateOf<Int?>(null)
        private set
    var settleJob: Job? = null

    val visualPosition: Float? get() = gesture?.let { it.sheetIndex + gestureProgress }
    // Physical p=0 is reached by forward cancellation or backwards commit.
    // Both must unfold the whole crease before clearing the renderer session.
    val unfoldFraction: Float get() {
        val owned = gesture ?: return 0f
        val reference = drag?.progress ?: return 0f
        if (pressed || releasePage != owned.sheetIndex || reference <= 0f) return 0f
        return (1f - gestureProgress / reference).coerceIn(0f, 1f)
    }

    fun begin(pageIndex: Int, offset: Float, x: Float, y: Float) {
        followsPointer = abs(offset) <= PageCurlSession.FLAT_EPSILON
        if (followsPointer) {
            session.begin(pageIndex)
            anchorY = y.coerceIn(0f, 1f)
            drag = PageCurlDrag(x, anchorY, x, anchorY, 0f)
        }
        pressed = true
    }

    fun move(x: Float, y: Float) {
        if (followsPointer) {
            drag = drag?.copy(x = x, y = y)
            gesture?.let {
                it.move(x, y)
                gestureProgress = it.progress
            }
        }
    }

    /** [startX] is where the movement was recognised, so the sheet does not jump by the touch slop. */
    fun startGesture(
        page: Int, pageCount: Int, backward: Boolean, rtl: Boolean, heightToWidth: Float,
        startX: Float? = null,
    ): Boolean {
        val target = page + if (backward) -1 else 1
        val start = drag?.let { if (startX == null) it else it.copy(startX = startX) } ?: return false
        if (!pressed || !followsPointer || target !in 0 until pageCount) return false
        val turn = PageCurlGesture(page, backward, rtl, start.startX, start.startY, heightToWidth)
        drag = start
        gesture = turn
        gestureProgress = turn.progress
        releasePage = null
        return true
    }

    fun prepareFrame(currentPage: Int, offset: Float, pageCount: Int): Boolean {
        val owned = gesture
        if (owned != null) {
            session.showGesture(owned, gestureProgress)
            return true
        }
        return session.update(currentPage, offset, pageCount)
    }

    fun settleFrame(owned: PageCurlGesture, progress: Float) {
        if (gesture === owned) gestureProgress = progress
    }

    fun settleTo(owned: PageCurlGesture, page: Int) {
        if (gesture === owned) releasePage = page
    }

    fun finishGesture(owned: PageCurlGesture, page: Int) {
        if (gesture !== owned) return
        gesture = null
        releasePage = null
        settleJob = null
        clearDrag()
        session.begin(page)
    }

    fun release(currentPage: Int, offset: Float, pageCount: Int) {
        if (!pressed) return
        prepareFrame(currentPage, offset, pageCount)
        if (followsPointer) drag = drag?.copy(progress = session.progress)
        pressed = false
    }

    fun cancelTouch(currentPage: Int, offset: Float, pageCount: Int) {
        release(currentPage, offset, pageCount)
        followsPointer = false
    }

    fun onPagerState(currentPage: Int, offset: Float, scrolling: Boolean) {
        if (gesture != null) return
        if (session.finishIfAtRest(currentPage, offset, scrolling, pressed)) clearDrag()
    }

    fun clearDrag() {
        drag = null
        pressed = false
        followsPointer = false
    }

    /** A new DOWN finishes the previous UP decision, then owns the next sheet. */
    fun completePendingTurn(pager: PagerState): Boolean {
        if (pressed || pager.pageCount <= 0) return false
        val target = releasePage ?: if (
            pager.isScrollInProgress || abs(pager.currentPageOffsetFraction) > FLAT_EPSILON
        ) pager.targetPage else return false
        val page = target.coerceIn(0, pager.pageCount - 1)
        reset(page)
        // Synchronous position update; it also cancels an outstanding Pager
        // tap/keyboard animation. DOWN remains available to taps and drags.
        pager.requestScrollToPage(page)
        return true
    }

    fun reset(pageIndex: Int) {
        val previousJob = settleJob
        settleJob = null
        gesture = null
        releasePage = null
        clearDrag()
        session.begin(pageIndex)
        anchorY = 0.5f
        // Invalidate ownership first: even an immediate cancellation's finally
        // block must not clear the new session or perform stale navigation.
        previousJob?.cancel()
    }
}

/** Own paper drags after slop; selection, brightness and pinch get first refusal. */
internal fun Modifier.pageCurlGestures(touch: PageCurlTouch, pager: PagerState, rtl: Boolean): Modifier =
    pointerInput(touch, pager, rtl) {
        coroutineScope {
            val gestureScope = this
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                touch.completePendingTurn(pager)
                val width = size.width.coerceAtLeast(1).toFloat()
                val height = size.height.coerceAtLeast(1).toFloat()
                val origin = pager.currentPage
                val velocity = VelocityTracker()
                velocity.addPointerInputChange(down)
                touch.begin(origin, pager.currentPageOffsetFraction, down.position.x / width, down.position.y / height)
                var owned: PageCurlGesture? = null
                var cancelled = false
                try {
                    while (true) {
                        // Advance past DOWN before switching to Main. The tap
                        // detector consumes DOWN in Main, so reading that same
                        // event here would reject every paper drag as a tap.
                        awaitPointerEvent(PointerEventPass.Initial)
                        // Main follows selection/brightness's Initial pass and
                        // the inner pinch handler. A claimed pointer is theirs.
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val pointer = event.changes.firstOrNull { it.id == down.id }
                        if (event.changes.count { it.pressed } > 1 && owned?.isUnderWay == true) {
                            // A second thumb that lands early during quick turning
                            // must not throw back a sheet already on its way.
                            break
                        }
                        if (event.changes.count { it.pressed } > 1 || pointer == null || pointer.isConsumed) {
                            cancelled = true
                            break
                        }
                        velocity.addPointerInputChange(pointer)
                        if (!pointer.pressed) {
                            if (owned != null) {
                                touch.move(pointer.position.x / width, pointer.position.y / height)
                                pointer.consume()
                            }
                            break
                        }
                        val delta = pointer.position - down.position
                        val slop = viewConfiguration.touchSlop
                        if (delta.getDistance() > slop && (owned == null || owned.startedWrongWay(slop / width))) {
                            val backward = PageCurlGesture.isBackward(down.position.x / width, delta.x, delta.y, rtl)
                            if (owned == null || backward != owned.backward) {
                                // There may be no page on this side of the book.
                                // The finger can still turn to the other side.
                                val from = down.position.x + delta.x / delta.getDistance() * slop
                                if (touch.startGesture(origin, pager.pageCount, backward, rtl, height / width, from / width)) {
                                    owned = touch.gesture
                                }
                            }
                        }
                        if (owned != null) {
                            touch.move(pointer.position.x / width, pointer.position.y / height)
                            pointer.consume()
                        }
                    }
                } finally {
                    touch.release(pager.currentPage, pager.currentPageOffsetFraction, pager.pageCount)
                    val turn = owned
                    if (turn != null && touch.gesture === turn) {
                        val pointerVelocity = velocity.calculateVelocity()
                        val target = turn.releaseTarget(turn.inwardVelocity(pointerVelocity.x / width), cancelled)
                        val progressVelocity = if (cancelled) 0f else turn.progressVelocity(
                            pointerVelocity.x / width, pointerVelocity.y / width, target,
                        )
                        touch.settleTo(turn, target)
                        touch.settleJob = gestureScope.launch {
                            try {
                                val from = touch.gestureProgress
                                val to = turn.endpoint(target)
                                animate(from, to, animationSpec = PageCurlMotion.settleSpec(from, to, progressVelocity)) { value, _ ->
                                    touch.settleFrame(turn, value)
                                }
                                // One navigation write, after the last curl
                                // frame. No Pager fling or second animation.
                                if (touch.gesture === turn) pager.scrollToPage(target)
                            } finally {
                                touch.finishGesture(turn, pager.currentPage)
                            }
                        }
                    } else {
                        touch.onPagerState(pager.currentPage, pager.currentPageOffsetFraction, pager.isScrollInProgress)
                    }
                }
            }
        }
    }

/** Disabling Pager's pointer scroll must keep its navigation actions available. */
internal fun Modifier.paperPageSemantics(
    pager: PagerState,
    touch: PageCurlTouch,
    rtl: Boolean,
    scope: CoroutineScope,
): Modifier {
    fun navigate(delta: Int): Boolean {
        touch.completePendingTurn(pager)
        val target = pager.currentPage + delta
        if (target !in 0 until pager.pageCount) return false
        touch.reset(pager.currentPage)
        scope.launch { pager.animateScrollToPage(target, animationSpec = paperPageTurnSpec()) }
        return true
    }
    return semantics {
        pageLeft { navigate(-1) }
        pageRight { navigate(1) }
        scrollBy { x, _ ->
            val logical = if (rtl) -x else x
            if (logical == 0f) false else navigate(if (logical > 0f) 1 else -1)
        }
        scrollToIndex { index ->
            if (index !in 0 until pager.pageCount) false else {
                touch.reset(pager.currentPage)
                scope.launch { pager.scrollToPage(index) }
                true
            }
        }
    }
}

/**
 * Pager owns accessibility, navigation and settledPage. Paper gestures paint
 * one stationary pair and update Pager once their commit/cancel has finished.
 * Only its painting changes. The lower logical page is the physical sheet on
 * top. A backwards turn unrolls that same sheet from its fixed book spine.
 */
@Composable
internal fun PaperPage(
    pager: PagerState,
    pageIndex: Int,
    rtl: Boolean,
    touch: PageCurlTouch,
    colors: ReaderColors,
    content: @Composable () -> Unit,
) {
    val pageLayer = rememberGraphicsLayer()
    val reverseLayer = rememberGraphicsLayer()
    val renderer = remember(colors) { PageCurlRenderer(colors) }
    // Offscreen rasterization is cached by HWUI. No Bitmap readback/upload,
    // saveLayer, blur effect or per-frame text layout is needed for the bend.
    pageLayer.compositingStrategy = CompositingStrategy.Offscreen
    // The same page as faint ink showing through the paper. Only the turning sheet records it.
    reverseLayer.compositingStrategy = CompositingStrategy.Offscreen
    reverseLayer.alpha = 0.08f

    Box(
        Modifier.fillMaxSize()
            .zIndex(-pageIndex.toFloat())
            .graphicsLayer {
                val offset = pager.currentPageOffsetFraction
                if (touch.gesture != null || abs(offset) > FLAT_EPSILON) {
                    // Cancel Pager's physical slide. Both sheets stay in the
                    // viewport while their pixels, rather than layouts, bend.
                    val direction = if (rtl) -1f else 1f
                    translationX = (pager.currentPage - pageIndex + offset) * size.width * direction
                } else {
                    translationX = 0f
                }
            }
            .drawWithContent {
                // Update the isolated recorder if its content changed. It
                // paints no pixels itself; this node draws its cached layer.
                drawContent()
                val offset = pager.currentPageOffsetFraction
                val session = touch.session
                if (!touch.prepareFrame(pager.currentPage, offset, pager.pageCount)) {
                    drawLayer(pageLayer)
                } else {
                    when (pageIndex) {
                        session.sheetIndex -> {
                            reverseLayer.record { drawLayer(pageLayer) }
                            renderer.draw(this, pageLayer, reverseLayer, session.progress, touch, rtl)
                        }
                        session.sheetIndex + 1 -> drawLayer(pageLayer)
                    }
                }
            }
            // Draw invalidations from curl progress stop here. Re-recording
            // this inner node occurs only when the actual page changes (text,
            // highlights, image loading, theme or viewport), not every frame.
            .graphicsLayer()
            .drawWithContent {
                pageLayer.record {
                    drawRect(colors.background)
                    this@drawWithContent.drawContent()
                }
            },
    ) {
        content()
    }
}

private const val FLAT_EPSILON = PageCurlSession.FLAT_EPSILON

/** Draw cached page texture through a bounded set of projective strip maps. */
private class PageCurlRenderer(colors: ReaderColors) {
    private val geometry = PageCurlGeometry()
    private val matrix = Matrix()
    private val clip = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paper = lerp(
        colors.background, colors.text,
        if (colors.background.luminance() < 0.1f) 0.085f else 0.025f,
    ).toArgb()
    private val face = colors.background.toArgb()
    private val shade = colors.shadow.toArgb()
    private val highlight = if (colors.background.luminance() < 0.1f) {
        colors.text.toArgb()
    } else {
        colors.background.toArgb()
    }
    private val shadow = LinearGradient(
        0f, 0f, 1f, 0f,
        intArrayOf(colors.shadow.copy(alpha = 0.28f).toArgb(), colors.shadow.copy(alpha = 0f).toArgb()),
        null, Shader.TileMode.CLAMP,
    )
    // Paper lying over its own page: densest right at the edge, then a long soft end.
    private val flapShadowColors = intArrayOf(
        colors.shadow.copy(alpha = 0.20f).toArgb(),
        colors.shadow.copy(alpha = 0.07f).toArgb(),
        colors.shadow.copy(alpha = 0f).toArgb(),
    )
    private val flapShadowStops = floatArrayOf(0f, 0.4f, 1f)
    private val flapSideShadow = LinearGradient(0f, 0f, 1f, 0f, flapShadowColors, flapShadowStops, Shader.TileMode.CLAMP)
    private val flapCornerShadow = RadialGradient(0f, 0f, 1f, flapShadowColors, flapShadowStops, Shader.TileMode.CLAMP)
    fun draw(
        scope: DrawScope,
        layer: GraphicsLayer,
        reverse: GraphicsLayer,
        progress: Float,
        touch: PageCurlTouch,
        mirrored: Boolean,
    ) {
        if (layer.isReleased || layer.size.width <= 0 || layer.size.height <= 0) return
        val width = scope.size.width
        val height = scope.size.height
        if (width <= 0f || height <= 0f) return
        val drag = touch.drag
        geometry.update(
            width, height, progress, touch.anchorY, mirrored, drag,
            dragProgress = if (touch.pressed && touch.followsPointer) progress else drag?.progress ?: 0f,
            backward = touch.session.backward,
            unfoldFraction = touch.unfoldFraction,
        )
        val canvas = scope.drawContext.canvas.nativeCanvas

        drawShadow(scope, width, height)
        var flapShadowDrawn = false
        for (i in 0 until geometry.stripCount) {
            val strip = geometry.strips[i]
            // Above the side that faces the reader, below the paper turned over it.
            if (strip.normalZ <= 0f && !flapShadowDrawn) {
                flapShadowDrawn = true
                drawFlapShadow(canvas, width, height)
            }
            if (!intersectsViewport(strip.destination, width, height)) continue
            if (!matrix.setPolyToPoly(strip.source, 0, strip.destination, 0, 4)) continue
            val save = canvas.save()
            try {
                buildClip(strip, last = i == geometry.stripCount - 1)
                canvas.clipPath(clip)
                canvas.concat(matrix)
                // Lighting follows the cylinder normal, not screen position. A strip is
                // a few pixels wide: one plain colour looks like a gradient there, and
                // gradients over every strip took most of the frame time on a phone.
                val normal = strip.normalZ
                val bare = ridgeCover(normal)
                if (normal > 0f) {
                    if (bare < 1f) {
                        scope.drawLayer(layer)
                        if (normal < 1f) fill(canvas, width, height, lightColor(normal), 1f)
                    }
                    if (bare > 0f) fill(canvas, width, height, lit(face, normal), bare)
                } else {
                    // Opaque paper, already in its shade, then its faint ink. A page or
                    // a shade laid separately shines through between strips as lines.
                    val lit = lit(paper, normal)
                    fill(canvas, width, height, lit, 1f)
                    if (bare < 1f) scope.drawLayer(reverse)
                    if (bare > 0f && bare < 1f) fill(canvas, width, height, lit, bare)
                }
            } finally {
                canvas.restoreToCount(save)
            }
        }
    }

    /**
     * How much bare paper hides the ink next to the ridge. Letters are squeezed there
     * into less than a pixel, which the screen shows as a dotted line along the fold.
     */
    private fun ridgeCover(normal: Float): Float {
        val part = ((0.4f - abs(normal)) / 0.25f).coerceIn(0f, 1f)
        return part * part * (3f - 2f * part)
    }

    private fun fill(canvas: Canvas, width: Float, height: Float, color: Int, opacity: Float) {
        fillPaint.color = color
        if (opacity < 1f) fillPaint.alpha = (255f * opacity).roundToInt()
        canvas.drawRect(0f, 0f, width, height, fillPaint)
    }

    /** How much of its shade and of the light on its ridge a part of the roll gets. */
    private fun darkness(normal: Float) = (1f - abs(normal)) * 0.24f + max(-normal, 0f) * 0.045f
    private fun shine(normal: Float) = sqrt(1f - normal * normal) * max(normal, 0f) * 0.08f

    /** Shade and light as one translucent colour, for a page with its text. */
    private fun lightColor(normal: Float): Int {
        val light = shine(normal)
        val shaded = darkness(normal) * (1f - light)
        val alpha = light + shaded
        if (alpha <= 0f) return 0
        return mix((alpha * 255f).roundToInt()) { shift ->
            (channel(highlight, shift) * light + channel(shade, shift) * shaded) / alpha
        }
    }

    /** Bare paper under the same shade and light. */
    private fun lit(base: Int, normal: Float): Int {
        val light = shine(normal)
        val dark = darkness(normal)
        return mix(255) { shift ->
            channel(highlight, shift) * light +
                (channel(shade, shift) * dark + channel(base, shift) * (1f - dark)) * (1f - light)
        }
    }

    private fun channel(color: Int, shift: Int) = color shr shift and 0xFF

    private inline fun mix(alpha: Int, value: (Int) -> Float): Int {
        var color = alpha shl 24
        for (shift in 0..16 step 8) color = color or (value(shift).roundToInt().coerceIn(0, 255) shl shift)
        return color
    }

    private fun drawShadow(scope: DrawScope, width: Float, height: Float) {
        val span = geometry.shadowSpan
        if (span <= 0.01f) return
        val canvas = scope.drawContext.canvas.nativeCanvas
        val save = canvas.save()
        try {
            // Project the cylinder's broad shadow onto the flat sheet below.
            // A reusable unit gradient avoids allocating shaders or requesting
            // unsupported pre-28 shadow/blur operations on each frame.
            if (geometry.mirrored) {
                canvas.translate(width, 0f)
                canvas.scale(-1f, 1f)
            }
            canvas.translate(width * 0.5f, height * 0.5f)
            canvas.rotate(Math.toDegrees(kotlin.math.atan2(geometry.normalY, geometry.normalX).toDouble()).toFloat())
            canvas.translate(-width * 0.5f, -height * 0.5f)
            canvas.translate(geometry.shadowStart, geometry.axisMin)
            canvas.scale(span, geometry.axisMax - geometry.axisMin)
            shadowPaint.shader = shadow
            shadowPaint.alpha = (255f * geometry.shadowOpacity).toInt()
            canvas.drawRect(0f, 0f, 1f, 1f, shadowPaint)
        } finally {
            canvas.restoreToCount(save)
        }
    }

    /** The free edges of the folded-over part, drawn in its own plane around the page it is a part of. */
    private fun drawFlapShadow(canvas: Canvas, width: Float, height: Float) {
        val flap = geometry.strips[geometry.stripCount - 1]
        if (geometry.flapShadowOpacity <= 0.01f || flap.normalZ != -1f) return
        if (!matrix.setPolyToPoly(flap.source, 0, flap.destination, 0, 4)) return
        val span = width * 0.075f
        val save = canvas.save()
        try {
            canvas.concat(matrix)
            // From the ridge on: the rest of the page's outline is not near this plane.
            val outX = geometry.normalX * width * if (geometry.mirrored) -1f else 1f
            val outY = geometry.normalY * width
            val source = flap.source
            clip.rewind()
            val backX = outX * geometry.radius / width
            val backY = outY * geometry.radius / width
            clip.moveTo(source[0] - backX, source[1] - backY)
            clip.lineTo(source[2] + outX, source[3] + outY)
            clip.lineTo(source[4] + outX, source[5] + outY)
            clip.lineTo(source[6] - backX, source[7] - backY)
            clip.close()
            canvas.clipPath(clip)
            shadowPaint.alpha = (255f * geometry.flapShadowOpacity).toInt()
            val free = if (geometry.mirrored) 0f else width
            val away = if (geometry.mirrored) -span else span
            shadowPaint.shader = flapSideShadow
            drawUnit(canvas, free, 0f, away, height, 0f)
            // The unit gradient runs along x: turned, it covers the top and bottom edges.
            drawUnit(canvas, 0f, 0f, span, width, -90f)
            drawUnit(canvas, 0f, height, span, -width, 90f)
            shadowPaint.shader = flapCornerShadow
            drawUnit(canvas, free, 0f, away, -span, 0f)
            drawUnit(canvas, free, height, away, span, 0f)
        } finally {
            canvas.restoreToCount(save)
        }
    }

    private fun drawUnit(canvas: Canvas, x: Float, y: Float, scaleX: Float, scaleY: Float, turn: Float) {
        val save = canvas.save()
        canvas.translate(x, y)
        canvas.rotate(turn)
        canvas.scale(scaleX, scaleY)
        canvas.drawRect(0f, 0f, 1f, 1f, shadowPaint)
        canvas.restoreToCount(save)
    }

    /**
     * Strips are clipped one by one and their smoothed borders would let the page
     * below shine through. Each strip therefore reaches a pixel under the next one.
     * On the screen, not in the page: a clip seen in perspective is much slower.
     */
    private fun buildClip(strip: PageCurlGeometry.Strip, last: Boolean) {
        val seen = strip.destination
        // Past the ridge the paper runs back over itself.
        val overlap = if (last) 0f else if (strip.normalZ < 0f) -1f else 1f
        val dx = geometry.normalX * if (geometry.mirrored) -overlap else overlap
        val dy = geometry.normalY * overlap
        clip.rewind()
        clip.moveTo(seen[0], seen[1])
        clip.lineTo(seen[2] + dx, seen[3] + dy)
        clip.lineTo(seen[4] + dx, seen[5] + dy)
        clip.lineTo(seen[6], seen[7])
        clip.close()
    }

    private fun intersectsViewport(points: FloatArray, width: Float, height: Float): Boolean {
        var left = Float.POSITIVE_INFINITY
        var right = Float.NEGATIVE_INFINITY
        var top = Float.POSITIVE_INFINITY
        var bottom = Float.NEGATIVE_INFINITY
        for (i in 0 until 8 step 2) {
            left = min(left, points[i])
            right = max(right, points[i])
            top = min(top, points[i + 1])
            bottom = max(bottom, points[i + 1])
        }
        return right >= 0f && left <= width && bottom >= 0f && top <= height
    }
}
