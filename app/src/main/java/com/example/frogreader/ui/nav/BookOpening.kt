package com.example.frogreader.ui.nav

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp as lerpRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.reader.ReaderWarmup
import kotlin.math.abs

/** A cover or card a book can grow out of and go back into. While its book is in the air the place itself is empty. */
@Stable
internal class BookOrigin(val bookId: String) {
    /** No picture to go back into: the sheet dissolves on its way down. */
    var nowhere by mutableStateOf(false)
        internal set
    internal var place: LayoutCoordinates? = null
    internal var layer: GraphicsLayer? = null
    internal var corner = 0f
    /** The surface of a card, which the whole sheet turns into. A cover has none: it is stretched over the sheet itself. */
    internal var surface = Color.Unspecified
    var lent by mutableStateOf(false)
        private set
    /** Where the book is lifted from: fixed for the way up, looked up anew all the way back. */
    var from = Rect.Zero
        private set
    /** The book is coming back here. */
    var landing by mutableStateOf(false)
        private set
    private var seenAt = Float.NaN
    private var bentAt = Float.NaN
    private var aimed = Rect.Zero
    /** How far the way of a closing book has bent from where it was aimed to this place. */
    internal val bent = Animatable(1f)

    /** The finger still holds the book: it follows, and may be let go back. */
    var held by mutableStateOf(false)
        internal set
    internal var lifted = 0f
    internal var speed = 0f

    internal fun inView(): Boolean {
        val screen = place?.takeIf { it.isAttached }?.findRootCoordinates()?.size ?: return false
        return bounds()?.center?.let { it.x > 0f && it.x < screen.width && it.y > 0f && it.y < screen.height } == true
    }

    fun bounds(): Rect? {
        val at = place?.takeIf { it.isAttached } ?: return null
        val rect = Rect(at.localToRoot(Offset.Zero), at.localToRoot(Offset(at.size.width.toFloat(), at.size.height.toFloat())))
        return rect.takeIf { it.width > 0f && it.height > 0f && it.bottom > 0f }
    }

    internal fun lend(): Boolean {
        from = bounds() ?: return false
        lent = true
        return true
    }

    /** Makes room for the book on its way back, before there is anything to measure. */
    internal fun expect() {
        lent = true
        landing = true
        seenAt = Float.NaN
    }

    /** The bar comes in while the book is on its way to it, so the place is taken from each new step. */
    internal fun follow(progress: Float) {
        val part = bent.value
        if (!landing || progress == seenAt && part == bentAt) return
        from = lerpRect(aimed, bounds() ?: return, part)
        seenAt = progress
        bentAt = part
    }

    /** Sets a book off to [place] before there is anything to measure. */
    internal fun aim(place: Rect) {
        from = place
    }

    /** Takes a book over that was on its way to [aim]. */
    internal suspend fun takeOver(aim: Rect) {
        aimed = aim
        from = aim
        bent.snapTo(0f)
    }

    internal suspend fun bend() {
        bent.animateTo(1f, FrogMotion.quick())
    }

    internal fun giveBack() {
        layer?.takeUnless { it.isReleased }?.alpha = 1f
        lent = false
        landing = false
        held = false
        lifted = 0f
        speed = 0f
    }
}

/**
 * Opens books. It remembers which cover or card was touched last, has that book prepared while the finger is still
 * down, and gives the page a place to grow from.
 */
@Stable
internal class BookOpening(private val warmup: ReaderWarmup?) {
    internal var open: (String) -> Unit = {}
    internal var putBack: () -> Unit = {}
    internal var stage: PageStage<*>? = null
    /** The card in the bar: the place books go back to in the library. */
    var bar by mutableStateOf<BookOrigin?>(null)
    /** Whether the bar shows a card as soon as there is no book on the screen. */
    internal var barInView: () -> Boolean = { true }
    /** An open folder or a search takes the place of the card, and stays behind the book. */
    internal var noCard = false
    private val places = mutableListOf<Place>()
    private var barAt: Rect? = null
    private val homes = HashMap<String, Rect>()
    /** Changes with every cover that comes or goes. */
    var changes by mutableIntStateOf(0)
        private set
    private var group = 0
    private var last: BookOrigin? = null
    private var lifting by mutableStateOf<BookOrigin?>(null)

    /** The book is off its place but not opened yet: the library is still the screen in front. */
    val lifted: Boolean get() = lifting?.held == true

    fun touched(origin: BookOrigin) {
        last = origin
        warmup?.touch(origin.bookId)
    }

    fun untouched() {
        warmup?.untouch()
    }

    /** The place the page of [bookId] grows from, or null when it was opened from somewhere without a cover. */
    internal fun originFor(bookId: String): BookOrigin? {
        bar?.bounds()?.let { barAt = it }
        return last?.takeIf {
            if (it.landing) it.giveBack()
            it.bookId == bookId && (it.lent || it.lend())
        }?.also { homes[bookId] = it.from }
    }

    internal fun add(place: BookOrigin) {
        places += Place(place, group)
        changes++
    }

    internal fun remove(place: BookOrigin) {
        places.removeAll { it.origin === place }
        changes++
    }

    /** The books that can be tapped right now. Those that came last are first: an open folder, a row just scrolled to. */
    internal fun booksInView(): List<String> {
        group++
        return places.filter { it.origin !== bar && it.origin.inView() }.sortedByDescending { it.group }.map { it.origin.bookId }.distinct()
    }

    private fun hasCard() = !noCard && barInView()

    /** Where the closing [bookId] is headed as far as anyone knows before the page below it is there. */
    internal fun aimFor(bookId: String, library: Boolean): BookOrigin = BookOrigin(bookId).apply {
        val screen = warmup?.viewport
        aim((if (library && hasCard()) barAt else homes[bookId]) ?: screen?.let {
            Rect(Offset(it.widthPx * .2f, it.heightPx * .6f), Size(it.widthPx * .6f, it.heightPx * .5f))
        } ?: Rect.Zero)
    }

    /**
     * The place the closing [bookId] goes back to: its card in the bar, or its cover when there is no card. The page
     * with it has only just been put under the book, so it gets a few frames to appear; [library] a few more.
     */
    internal suspend fun landingFor(bookId: String, library: Boolean): BookOrigin? {
        var taken: BookOrigin? = null
        var found = false
        try {
            val hasCard = library && hasCard()
            var began = 0L
            var frames = 0
            while (true) {
                val now = withFrameNanos { it }
                if (frames++ == 0) began = now
                val card = bar?.takeIf { hasCard && it.bookId == bookId }
                val place = card ?: taken ?: if (frames < CoverFrames) null else
                    places.lastOrNull { (it, _) -> it !== bar && it.bookId == bookId && !it.lent && it.inView() }?.origin
                if (place !== taken) {
                    taken?.giveBack()
                    taken = place
                    place?.expect()
                }
                if (taken?.bounds() != null) {
                    found = true
                    return taken
                }
                if (frames > (if (hasCard) CardFrames else CoverFrames) && (!hasCard || now - began > CardWaitNanos)) return null
            }
        } finally {
            if (!found) taken?.giveBack()
        }
    }

    fun lift(origin: BookOrigin): Boolean {
        if (origin.lent || !origin.lend()) return false
        barAt = origin.from
        last = origin
        origin.held = true
        lifting = origin
        open(origin.bookId)
        return true
    }

    /** [up] is how far the finger has gone; the top edge of the page stays under it. */
    fun drag(origin: BookOrigin, up: Float): Float {
        origin.lifted = (up / origin.from.top.coerceAtLeast(1f)).coerceIn(0f, .98f)
        stage?.lift(origin.lifted)
        return origin.lifted
    }

    fun letGo(origin: BookOrigin, opens: Boolean, upwardSpeed: Float) {
        origin.speed = upwardSpeed / origin.from.top.coerceAtLeast(1f)
        origin.held = false
        lifting = null
        if (opens) stage?.fly(origin.speed) else putBack()
    }
}

private data class Place(val origin: BookOrigin, val group: Int)

internal val LocalBookOpening = staticCompositionLocalOf<BookOpening?> { null }

/** [atHand]: the only book here, so it is prepared at once instead of at the first touch. */
@Composable
internal fun rememberBookOrigin(bookId: String, atHand: Boolean = false): BookOrigin {
    val opening = LocalBookOpening.current
    val origin = remember(bookId) { BookOrigin(bookId) }
    if (atHand && opening != null) LaunchedEffect(origin) { opening.touched(origin) }
    if (opening != null) DisposableEffect(origin, opening) {
        opening.add(origin)
        onDispose { opening.remove(origin) }
    }
    return origin
}

/** Marks the picture the book grows out of. */
@Composable
internal fun Modifier.bookOrigin(origin: BookOrigin, corner: Dp, surface: Color = Color.Unspecified): Modifier {
    if (LocalBookOpening.current == null) return this
    val layer = rememberGraphicsLayer()
    DisposableEffect(origin, layer) {
        origin.layer = layer
        onDispose { if (origin.layer === layer) origin.layer = null }
    }
    return onPlaced { origin.place = it }.drawWithContent {
        origin.corner = corner.toPx()
        origin.surface = surface
        layer.record { this@drawWithContent.drawContent() }
        if (!origin.lent) drawLayer(layer)
    }
}

/** Everything that opens the book of [origin] on a tap: the preparations start while the finger is down. */
@Composable
internal fun Modifier.preparesBook(origin: BookOrigin): Modifier {
    val opening = LocalBookOpening.current ?: return this
    return pointerInput(origin, opening) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            opening.touched(origin)
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                    opening.untouched()
                    break
                }
            }
        }
    }
}

/** A swipe up takes the book out of its card and all the way to the page it was left at. */
@Composable
internal fun Modifier.liftsBook(origin: BookOrigin?, enabled: Boolean): Modifier {
    val opening = LocalBookOpening.current
    val haptics = LocalFrogHaptics.current
    if (opening == null || origin == null) return this
    // Once the book is in the air the gesture must live on, whatever the screen under it does.
    val active = enabled || origin.held
    return if (!active) this else pointerInput(origin, opening) {
        val tracker = VelocityTracker()
        var up = 0f
        var flying = false
        var far = false
        var movedAt = 0L
        fun finish(cancelled: Boolean) {
            if (!flying) return
            flying = false
            val speed = if (cancelled || SystemClock.uptimeMillis() - movedAt > RestMillis) 0f else -tracker.calculateVelocity().y
            val opens = !cancelled && speed > -FlingSpeed.toPx() && (far || speed > FlingSpeed.toPx() && up > FlingDistance.toPx())
            if (opens && !far) haptics.threshold(true)
            opening.letGo(origin, opens, speed)
        }
        detectVerticalDragGestures(
            onDragStart = {
                tracker.resetTracking()
                up = 0f
                far = false
                flying = false
            },
            onVerticalDrag = { change, amount ->
                tracker.addPointerInputChange(change)
                movedAt = change.uptimeMillis
                up -= amount
                if (!flying && up > 0f) flying = opening.lift(origin)
                if (flying) {
                    change.consume()
                    val now = passes(opening.drag(origin, up), far)
                    if (now != far) {
                        far = now
                        haptics.threshold(now)
                    }
                }
            },
            onDragCancel = { finish(cancelled = true) },
            onDragEnd = { finish(cancelled = false) },
        )
    }
}

/** A finger resting right at the threshold must not make it tremble, so the way back is a little longer. */
internal fun passes(done: Float, passed: Boolean) = done >= if (passed) LiftThreshold * .6f else LiftThreshold

private val SheetCorner = 30.dp
private const val CoverFrames = 4
private const val CardFrames = 8
private const val CardWaitNanos = 120_000_000L

/** When a finger that moved a book from its place, or towards it, has decided. Both ways feel the same. */
internal const val RestMillis = 60L
internal const val LiftThreshold = .2f
internal val FlingSpeed = 500.dp
internal val FlingDistance = 14.dp

/**
 * The page of a book between its cover and the whole screen: one rounded sheet that grows, with the page on it at
 * the width of the sheet and the cover fading out over it.
 */
internal fun Modifier.bookFlight(page: StagePage<*>, origin: BookOrigin): Modifier = this
    .graphicsLayer {
        val at = page.sheet(origin, size)
        clip = true
        if (origin.nowhere) alpha = (page.covers / .5f).coerceIn(0f, 1f)
        shape = SheetShape(at, round(origin, page.covers))
        // In its place the sheet lies as flat as the card, so that taking it up and putting it down cannot be seen.
        shadowElevation = lerp(2.dp.toPx(), 16.dp.toPx(), aloft(page.covers)) * (1f - page.covers)
    }
    .drawWithContent {
        drawContent()
        val at = page.sheet(origin, size)
        fun left(from: Float, to: Float) = (1f - ((page.covers - from) / (to - from)).coerceIn(0f, 1f)) * origin.bent.value
        val layer = origin.layer?.takeUnless { it.isReleased }
        if (layer != null && origin.surface.isSpecified) {
            // The text gives way to the bare card before there is anything on it: never two texts in one place.
            val bare = left(.2f, .36f)
            if (bare > 0f) drawRect(origin.surface, at.topLeft, at.size, bare)
            val written = left(.03f, .19f)
            if (written > 0f) drawOver(layer, at, at.width / origin.from.width, written)
        } else if (layer != null) {
            // Gone before it is big: a cover the size of the screen looks like a wrong page, not like a book opening.
            val left = left(.08f, .32f)
            if (left > 0f) drawOver(layer, at, maxOf(at.width / origin.from.width, at.height / origin.from.height), left)
        }
    }
    .graphicsLayer {
        val at = page.sheet(origin, size)
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = at.width / size.width.coerceAtLeast(1f)
        scaleY = scaleX
        translationX = at.left
        translationY = at.top
    }

private fun DrawScope.drawOver(layer: GraphicsLayer, at: Rect, scale: Float, alpha: Float) {
    layer.alpha = alpha
    // Too wide a cover loses its sides evenly.
    translate(at.center.x - layer.size.width * scale / 2f, at.top) { scale(scale, scale, Offset.Zero) { drawLayer(layer) } }
}

private fun aloft(progress: Float) = (progress / .1f).coerceIn(0f, 1f)

/** Off its place and off the edges of the screen a sheet has the round corners of a panel. */
private fun Density.round(origin: BookOrigin, progress: Float) =
    lerp(origin.corner, maxOf(origin.corner, SheetCorner.toPx()), aloft(progress)) * ((1f - progress) / .06f).coerceIn(0f, 1f)

private fun StagePage<*>.sheet(origin: BookOrigin, screen: Size): Rect = origin.sheet(covers, screen).translate(0f, drop)

private fun BookOrigin.sheet(progress: Float, screen: Size): Rect {
    follow(progress)
    return if (abs(progress - 1f) < .0001f) Rect(Offset.Zero, screen) else lerpRect(from, Rect(Offset.Zero, screen), progress)
}

private class SheetShape(private val at: Rect, private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(at, CornerRadius(radius)))
}
