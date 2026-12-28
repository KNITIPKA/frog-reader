package androidx.pdf.view

import android.graphics.Canvas
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.pdf.PdfPoint
import androidx.pdf.selection.SelectionController
import androidx.pdf.selection.SelectionEdge
import androidx.pdf.selection.SelectionRenderer
import androidx.pdf.selection.text.SteadyFinger
import androidx.pdf.selection.text.TextBox
import androidx.pdf.selection.text.TextRange
import androidx.pdf.selection.text.outside
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Turns fingers and the mouse on a [PdfView] into changes of its selection: a long press that may
 * go on into a drag, the two handles, the magnifier, and scrolling at the edges of the screen.
 */
internal class SelectionTouch(private val view: PdfView, private val renderer: SelectionRenderer) {
    private enum class Hold { NONE, WORD, HANDLE, MOUSE }

    private val density = view.resources.displayMetrics.density
    private val slop = ViewConfiguration.get(view.context).scaledTouchSlop

    private var hold = Hold.NONE

    /** Set after a handle was let go by a second finger: the rest of the gesture means nothing. */
    private var ignoring = false
    private var isDown = false
    private var gesture = 0

    private var x = 0f
    private var y = 0f
    private var downX = 0f
    private var downY = 0f
    private var hasMoved = false
    /** Since the finger began to move the selection. */
    private var loupeWanted = false
    private var steady = SteadyFinger<TextRange?>(TREMBLE_DP * density)

    /** From the finger to the middle of the edge it holds, which stays the same all the way. */
    private var offsetX = 0f
    private var offsetY = 0f

    private val controller: SelectionController? get() = view.selectionController

    /** They appear when the finger is lifted: under it they would only hide text. */
    val showsHandles: Boolean get() = hold != Hold.WORD

    /** Returns true when the event belongs to the selection alone. */
    fun onTouch(event: MotionEvent): Boolean {
        val selection = controller ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                stop(selection)
                down(event)
                pointAt(event.x, event.y)?.let { selection.prepare(it.pageNum) }
                val edge = handleAt(event.x, event.y) ?: return false
                val middle = selection.edgeBox(edge)?.let { (page, box) -> middleInView(page, box) } ?: return false
                if (!selection.grab(edge)) return false
                offsetX = middle.first - event.x
                offsetY = middle.second - event.y
                hold = Hold.HANDLE
                view.postOnAnimation(frame)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (ignoring) return true
                x = event.x
                y = event.y
                hasMoved = hasMoved || hypot(x - downX, y - downY) > slop
                if (hold == Hold.NONE) return false
                // A long press trembles before it moves; a handle answers at once.
                if (hasMoved || hold == Hold.HANDLE) follow(selection)
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (hold == Hold.NONE) return ignoring
                ignoring = hold != Hold.WORD
                stop(selection)
                return ignoring
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                // A long press began as an ordinary touch, so its end is reported as one too.
                val own = ignoring || hold == Hold.HANDLE || hold == Hold.MOUSE
                isDown = false
                ignoring = false
                stop(selection, settled = steady.lifted(event.eventTime))
                return own
            }
            else -> return ignoring || hold == Hold.HANDLE || hold == Hold.MOUSE
        }
    }

    /**
     * A mouse selects letters from where its button went down. Until it moves it may still be a
     * click, so [takeOver] tells the other gestures that this one is no longer theirs.
     */
    fun onMouse(event: MotionEvent, takeOver: () -> Unit): Boolean {
        val selection = controller ?: return false
        if (event.actionMasked != MotionEvent.ACTION_MOVE || hold != Hold.NONE || !isDown) return false
        if (hypot(event.x - downX, event.y - downY) <= slop) return false
        val from = pointAt(downX, downY) ?: return false
        takeOver()
        offsetX = 0f
        offsetY = 0f
        hold = Hold.MOUSE
        val pressed = gesture
        selection.pressMouse(from) { hold == Hold.MOUSE && gesture == pressed }
        view.postOnAnimation(frame)
        return onTouch(event)
    }

    fun onLongPress(event: MotionEvent) {
        val selection = controller ?: return
        if (hold != Hold.NONE) return
        val point = pointAt(event.x, event.y) ?: return
        val pressed = gesture
        selection.press(point, reach = PRESS_REACH_DP * density / view.zoom) {
            val held = isDown && gesture == pressed && !ignoring
            if (held) {
                hold = Hold.WORD
                offsetX = 0f
                offsetY = 0f
                hasMoved = false
                downX = x
                downY = y
                view.postOnAnimation(frame)
            }
            held
        }
    }

    fun cancel() {
        hold = Hold.NONE
        ignoring = false
        isDown = false
        loupe.hide()
        loupeWanted = false
        view.removeCallbacks(frame)
    }

    private fun down(event: MotionEvent) {
        gesture++
        isDown = true
        ignoring = false
        hasMoved = false
        x = event.x
        y = event.y
        downX = x
        downY = y
        steady = SteadyFinger(TREMBLE_DP * density)
    }

    private fun stop(selection: SelectionController, settled: TextRange? = null) {
        loupe.hide()
        loupeWanted = false
        view.removeCallbacks(frame)
        if (hold == Hold.NONE) return
        hold = Hold.NONE
        selection.release(settled)
    }

    private fun follow(selection: SelectionController, scrolled: Boolean = false) {
        loupeWanted = true
        if (!scrolled && !steady.hasMoved(x, y)) return
        pointAt(x + offsetX, y + offsetY)?.let(selection::dragTo)
        steady.accepted(android.os.SystemClock.uptimeMillis(), x, y, selection.selected)
    }

    // ---------------------------------------------------------------- places

    /** The nearest page and the place on it, which lies outside when the finger does. */
    private fun pointAt(viewX: Float, viewY: Float): PdfPoint? {
        val layout = view.pageLayoutManager ?: return null
        if (layout.reach < 0) return null
        val contentX = view.toContentX(viewX)
        val contentY = view.toContentY(viewY)
        val viewport = view.getVisibleAreaInContentCoords()
        val visible = layout.visiblePages
        var best: PdfPoint? = null
        var bestDistance = Float.MAX_VALUE
        for (page in visible.lower..minOf(visible.upper, layout.reach)) {
            val location = layout.getPageLocation(page, viewport)
            val distance = hypot(outside(contentX, location.left, location.right), outside(contentY, location.top, location.bottom))
            if (distance < bestDistance) {
                bestDistance = distance
                best = PdfPoint(page, contentX - location.left, contentY - location.top)
            }
        }
        return best
    }

    private fun middleInView(page: Int, box: TextBox): Pair<Float, Float>? =
        view.pdfToViewPoint(PdfPoint(page, box.centerX, box.centerY))?.let { it.x to it.y }

    /** The handle whose knob is nearest: knobs of a short selection are close to each other. */
    private fun handleAt(viewX: Float, viewY: Float): SelectionEdge? {
        val model = controller?.selectionModel?.value ?: return null
        return SelectionEdge.entries.mapNotNull { edge ->
            val boundary = model.boundary(edge)
            val tip = view.pdfToViewPoint(boundary.location) ?: return@mapNotNull null
            val knob = renderer.handleCenter(boundary, edge, view.zoom)
            edge to hypot(tip.x + knob.x - viewX, tip.y + knob.y - viewY)
        }.minByOrNull { it.second }?.takeIf { it.second <= GRAB_REACH_DP * density }?.first
    }

    // ------------------------------------------------- scrolling at the edge

    private var lastFrame = 0L

    /** Runs with every frame while something is held. */
    private val frame = object : Runnable {
        override fun run() {
            val selection = controller ?: return
            if (hold == Hold.NONE) return
            val now = android.os.SystemClock.uptimeMillis()
            val seconds = ((now - lastFrame).coerceIn(0L, MAX_FRAME_MS)) / 1000f
            lastFrame = now
            if (hasMoved && scroll(seconds)) follow(selection, scrolled = true)
            updateLoupe(selection)
            view.postOnAnimation(this)
        }
    }

    private var restX = 0f
    private var restY = 0f

    private fun scroll(seconds: Float): Boolean {
        val zone = SCROLL_ZONE_DP * density
        // Scrolling starts only when the finger went towards that edge: a handle may lie there.
        val vertical = speed(y, downY, view.height.toFloat(), zone)
        val sideways = if (view.isSidewaysPanLocked) 0f else speed(x, downX, view.width.toFloat(), zone * SIDE_ZONE)
        restX = if (sideways == 0f) 0f else restX + sideways * seconds
        restY = if (vertical == 0f) 0f else restY + vertical * seconds
        val dx = restX.toInt()
        val dy = restY.toInt()
        if (dx == 0 && dy == 0) return false
        restX -= dx
        restY -= dy
        val fromX = view.scrollX
        val fromY = view.scrollY
        view.scrollBy(dx, dy)
        return view.scrollX != fromX || view.scrollY != fromY
    }

    private fun speed(at: Float, from: Float, size: Float, zone: Float): Float {
        val before = zone - at
        val after = at - (size - zone)
        val depth = when {
            before > 0f && at < from - slop -> before
            after > 0f && at > from + slop -> after
            else -> return 0f
        } / zone
        val pace = (MIN_SCROLL_DP + (MAX_SCROLL_DP - MIN_SCROLL_DP) * depth.coerceAtMost(1f).let { it * it }) * density
        return if (before > 0f && at < from - slop) -pace else pace
    }

    // ----------------------------------------------------------------- loupe

    private val loupe = SelectionLoupe(view)

    /** Drawn by the view above its pages. */
    fun drawLoupe(canvas: Canvas, drawPages: (Canvas) -> Unit) = loupe.draw(canvas, drawPages)

    private fun updateLoupe(selection: SelectionController) {
        val box = selection.fingerBox()?.takeIf { loupeWanted && hold != Hold.MOUSE }
        val middle = box?.let { (page, line) -> middleInView(page, line) }
        if (box == null || middle == null) return loupe.hide()
        val width = box.second.width * view.zoom
        val height = box.second.height * view.zoom
        // Along the line it goes smoothly with the finger, across it holds on to the line.
        if (height >= width) loupe.show(near(x + offsetX, middle.first), middle.second, height, glideAcross = true)
        else loupe.show(middle.first, near(y + offsetY, middle.second), width, glideAcross = false)
    }

    private fun near(finger: Float, edge: Float): Float {
        val room = LOUPE_LEAD_DP * density
        return if (abs(finger - edge) <= room) finger else edge + if (finger > edge) room else -room
    }

    private companion object {
        const val TREMBLE_DP = 1.2f

        const val PRESS_REACH_DP = 24f
        const val GRAB_REACH_DP = 28f

        const val SCROLL_ZONE_DP = 56f
        const val SIDE_ZONE = .45f
        const val MIN_SCROLL_DP = 50f
        const val MAX_SCROLL_DP = 800f
        const val MAX_FRAME_MS = 32L

        const val LOUPE_LEAD_DP = 24f
    }
}
