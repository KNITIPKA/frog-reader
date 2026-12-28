package com.example.frogreader.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import org.robolectric.util.ReflectionHelpers
import org.robolectric.Shadows.shadowOf
import androidx.core.view.children
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.example.frogreader.MainActivity
import java.io.File
import java.time.Duration
import org.robolectric.Robolectric
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLooper

/**
 * Drives the real activity through its semantics tree on virtual time.
 * Frames only run while the clock advances, so endless animations cannot hang a test.
 */
internal class AppDriver(private val output: File) : AutoCloseable {
    private val scratch = Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
    private var controller: ActivityController<MainActivity>

    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FrameMillis))
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        settle(2_000)
    }

    /** Advances UI time in frames while giving background IO real time to answer. */
    fun settle(millis: Long = 900) {
        repeat((millis / FrameMillis).toInt()) { frame ->
            ShadowLooper.idleMainLooper(FrameMillis, java.util.concurrent.TimeUnit.MILLISECONDS)
            // Compose finishes pending layout while drawing, and Robolectric never draws by itself.
            if (frame % 4 == 0) {
                roots().forEach { it.draw(scratch) }
                Thread.sleep(5)
            }
        }
    }

    /** A panel opened for typing gives a keyboard a moment of real time, and there is none on this machine. */
    fun awaitTypingPanel() {
        Thread.sleep(300)
        settle()
    }

    /** Rebuilds the activity so changed settings apply to a clean first layout. */
    fun restart() {
        controller.pause().stop().destroy()
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        settle(2_000)
    }

    /** Gives the window a status bar [top] pixels tall with a round camera in it. This machine has neither. */
    fun cameraInScreen(top: Int) {
        val root = roots().first()
        val hole = android.graphics.Rect(root.width / 2 - 35, 30, root.width / 2 + 35, 100)
        val type = android.view.WindowInsets.Type.statusBars()
        root.dispatchApplyWindowInsets(
            android.view.WindowInsets.Builder()
                .setInsets(type, android.graphics.Insets.of(0, top, 0, 0))
                .setInsetsIgnoringVisibility(type, android.graphics.Insets.of(0, top, 0, 0))
                .setDisplayCutout(android.view.DisplayCutout(android.graphics.Insets.of(0, top, 0, 0), null, hole, null, null))
                .build(),
        )
        settle()
    }

    /** Gives the window a status bar and a navigation bar of these heights in dp, as a real phone has. */
    fun systemBars(top: Int = 24, bottom: Int = 24) {
        val root = roots().first()
        val density = root.resources.displayMetrics.density
        val status = android.view.WindowInsets.Type.statusBars()
        val navigation = android.view.WindowInsets.Type.navigationBars()
        val above = android.graphics.Insets.of(0, (top * density).toInt(), 0, 0)
        val below = android.graphics.Insets.of(0, 0, 0, (bottom * density).toInt())
        root.dispatchApplyWindowInsets(
            android.view.WindowInsets.Builder()
                .setInsets(status, above).setInsetsIgnoringVisibility(status, above)
                .setInsets(navigation, below).setInsetsIgnoringVisibility(navigation, below)
                .build(),
        )
        settle()
    }

    /** How many pixels the page on the screen can be scrolled down: 0 when all of it is seen at once. */
    fun hiddenBelow(): Float {
        val width = roots().first().width
        return nodes().filter { it.positionInRoot.x in 0f..<width.toFloat() && it.size.width > width / 2 }
            .mapNotNull { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.maxValue?.invoke() }.maxOrNull() ?: 0f
    }

    /** Gives the window a keyboard [height] pixels tall, or takes it away: this machine never shows one. */
    fun keyboard(height: Int) {
        val type = android.view.WindowInsets.Type.ime()
        roots().first().dispatchApplyWindowInsets(
            android.view.WindowInsets.Builder().setInsets(type, android.graphics.Insets.of(0, 0, 0, height)).setVisible(type, height > 0).build(),
        )
        settle(1_200)
    }

    /** Replaces the app with a component, for states the sample library does not reach. */
    fun show(content: @Composable () -> Unit) {
        controller.get().setContent(content = content)
        settle()
    }

    /** [settleMillis] of 0 leaves the animation it starts at its first frame. */
    fun click(label: String, index: Int = 0, settleMillis: Long = 900) =
        act(label, index, SemanticsActions.OnClick, settleMillis)

    /** Answers the system photo picker the app has just opened. */
    fun pickPhoto(file: File, settleMillis: Long = 900) = answerPicker(android.net.Uri.fromFile(file), settleMillis)

    /** Answers any system picker the app has just opened, with its permission to read. */
    fun answerPicker(uri: android.net.Uri, settleMillis: Long = 900) {
        val activity = controller.get()
        val shadow = shadowOf(activity)
        val asked = shadow.nextStartedActivityForResult
        shadow.receiveResult(asked.intent, android.app.Activity.RESULT_OK, android.content.Intent().setData(uri))
        settle(settleMillis)
    }

    fun longClick(label: String, index: Int = 0) = act(label, index, SemanticsActions.OnLongClick)

    fun back(settleMillis: Long = 900) {
        controller.get().onBackPressedDispatcher.onBackPressed()
        settle(settleMillis)
    }

    /** The system back gesture from the left edge, as far as [progress] of its way. */
    fun backStart() = controller.get().onBackPressedDispatcher.dispatchOnBackStarted(backEvent(0f))

    fun backMove(progress: Float) = controller.get().onBackPressedDispatcher.dispatchOnBackProgressed(backEvent(progress))

    /** Lets go of the back gesture: far enough to leave, or changing one's mind. */
    fun backEnd(leave: Boolean) = controller.get().onBackPressedDispatcher.run { if (leave) onBackPressed() else dispatchOnBackCancelled() }

    private fun backEvent(progress: Float) =
        androidx.activity.BackEventCompat(progress * 300f, 900f, progress, androidx.activity.BackEventCompat.EDGE_LEFT)

    /** How far from the left edge the text [label] is drawn now, or null when it is not on screen. */
    fun left(label: String): Float? = nodes().firstOrNull { node -> node.labels().any { it.startsWith(label) } }?.positionInRoot?.x

    /** Middles of everything labelled [label]…, from the top, as parts of the window's height. */
    fun heights(label: String): List<Float> = nodes().filter { node -> node.labels().any { it.startsWith(label) } }
        .filter { it.positionInRoot.x in 0f..roots().first().width.toFloat() }
        .map { (it.positionInRoot.y + it.size.height / 2f) / roots().first().height }.sorted()

    fun frames(count: Int) = repeat(count) { settle(FrameMillis) }

    /** Leaves nested screens until the bottom tabs are back, then selects Library. */
    fun home() {
        repeat(6) {
            if (has("Library") && has("Profile") && has("Quick add")) return click("Library")
            back()
        }
        error("Could not return to the library")
    }

    fun has(label: String): Boolean =
        nodes().any { it.config.getOrNull(SemanticsActions.OnClick) != null && label in it.allLabels() }

    fun scroll(pixels: Float, index: Int = 0) {
        val node = nodes().filter { it.config.getOrNull(SemanticsActions.ScrollBy) != null }[index]
        node.config[SemanticsActions.ScrollBy].action?.invoke(0f, pixels)
        settle()
    }

    /**
     * Drags a finger in window fractions (0..1), for what only a real gesture triggers.
     * With [lift] off the finger stays down, so a picture can catch the middle of a drag.
     */
    fun drag(x: Float, fromY: Float, toY: Float, holdMillis: Long = 0, steps: Int = 12, lift: Boolean = true) {
        touch(MotionEvent.ACTION_DOWN, x, fromY)
        settle(maxOf(holdMillis, FrameMillis))
        repeat(steps) { step -> moveFinger(x, fromY + (toY - fromY) * (step + 1) / steps) }
        if (lift) lift(x, toY)
    }

    /** A finger on [text], for links inside a paragraph: they have no node of their own to press. */
    fun tapLink(text: String) {
        val (node, layout) = nodes().firstNotNullOf { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            results.firstOrNull { text in it.layoutInput.text.text }?.let { node to it }
        }
        val at = layout.getBoundingBox(layout.layoutInput.text.text.indexOf(text) + text.length / 2).center + node.positionInRoot
        val x = at.x / roots().last().width
        val y = at.y / roots().last().height
        drag(x, y, y, holdMillis = 48, steps = 0, lift = false)
        lift(x, y, 0)
    }

    /** A sideways flick, let go while still moving. */
    fun swipe(fromX: Float, toX: Float, y: Float, steps: Int = 8) {
        touch(MotionEvent.ACTION_DOWN, fromX, y)
        settle(FrameMillis)
        repeat(steps) { step -> moveFinger(fromX + (toX - fromX) * (step + 1) / steps, y) }
        touch(MotionEvent.ACTION_UP, toX, y)
    }

    fun doubleTap(x: Float, y: Float) {
        repeat(2) { tap ->
            touch(MotionEvent.ACTION_DOWN, x, y)
            settle(FrameMillis)
            lift(x, y, settleMillis = if (tap == 0) 80 else 900)
        }
    }

    fun moveFinger(x: Float, y: Float) {
        touch(MotionEvent.ACTION_MOVE, x, y)
        settle(FrameMillis)
    }

    fun lift(x: Float, y: Float, settleMillis: Long = 900) {
        touch(MotionEvent.ACTION_UP, x, y)
        settle(settleMillis)
    }

    /** A finger on the field [label], then [text] key by key: what a tap selects is replaced. */
    fun type(label: String, text: String) {
        fun field() = nodes().first { it.config.getOrNull(SemanticsActions.InsertTextAtCursor) != null && label in it.labels() }
        field().run {
            val x = (positionInRoot.x + size.width / 2f) / roots().last().width
            val y = (positionInRoot.y + size.height / 2f) / roots().last().height
            touch(MotionEvent.ACTION_DOWN, x, y)
            settle(FrameMillis)
            lift(x, y)
        }
        text.forEach { key -> field().config[SemanticsActions.InsertTextAtCursor].action?.invoke(AnnotatedString(key.toString())); settle(100) }
        settle()
    }

    fun typed(label: String): String = nodes().first { it.config.getOrNull(SemanticsProperties.EditableText) != null && label in it.labels() }
        .config[SemanticsProperties.EditableText].text

    fun touchCancel() = touch(MotionEvent.ACTION_CANCEL, 0f, 0f)

    private var downTime = 0L

    private fun touch(action: Int, x: Float, y: Float) {
        val root = roots().last()
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) downTime = now
        val event = MotionEvent.obtain(downTime, now, action, root.width * x, root.height * y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        root.dispatchTouchEvent(event)
        event.recycle()
    }

    /** [settleMillis] of 0 catches an animation exactly where it is. */
    fun shot(name: String, settleMillis: Long = 300) {
        settle(settleMillis)
        val base = roots().first()
        val bitmap = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        roots().forEach { root ->
            val position = IntArray(2).also(root::getLocationOnScreen)
            canvas.save()
            canvas.translate(position[0].toFloat(), position[1].toFloat())
            // The system darkens what is behind such a window; drawing views alone would miss it.
            (root.layoutParams as? android.view.WindowManager.LayoutParams)
                ?.takeIf { it.flags and android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0 }
                ?.let { canvas.drawColor(android.graphics.Color.argb((it.dimAmount * 255).toInt(), 0, 0, 0)) }
            root.draw(canvas)
            canvas.restore()
        }
        output.mkdirs()
        File(output, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Pictures of an animation, about 48 ms apart unless it needs a closer look. */
    fun film(name: String, frames: Int = 8, stepMillis: Long = 48) =
        repeat(frames) { shot("${name}_$it", settleMillis = stepMillis) }

    private fun act(label: String, index: Int, key: androidx.compose.ui.semantics.SemanticsPropertyKey<androidx.compose.ui.semantics.AccessibilityAction<() -> Boolean>>,
        settleMillis: Long = 900) {
        // A card also carries the labels of the buttons inside it: the button itself wins.
        val matches = nodes().filter { it.config.getOrNull(key) != null && label in it.allLabels() }
            .sortedBy { node -> if (label in node.labels()) 0 else node.allLabels().size }
        val node = matches.getOrNull(index)
            ?: error("No '$label' [$index] on screen. Available: " + nodes().filter { it.config.getOrNull(key) != null }.map { it.allLabels() })
        node.config[key].action?.invoke()
        settle(settleMillis)
    }

    /** A row's own labels first, then those of its children, as a screen reader would merge them. */
    private fun SemanticsNode.allLabels(): List<String> = labels() + children.flatMap { it.allLabels() }

    private fun SemanticsNode.labels(): List<String> =
        config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
            config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

    private fun nodes(): List<SemanticsNode> = roots().asReversed().flatMap(::composeRoots).flatMap { root ->
        buildList {
            fun visit(node: SemanticsNode) {
                add(node)
                node.children.forEach(::visit)
            }
            visit(root.semanticsOwner.rootSemanticsNode)
        }
    }

    private fun composeRoots(view: View): List<RootForTest> = when {
        view is RootForTest -> listOf(view)
        view is ViewGroup -> (0 until view.childCount).flatMap { composeRoots(view.getChildAt(it)) }
        else -> emptyList()
    }

    /** The last vibration since [forgetVibration], or null if there was none. */
    fun vibrated(): Int? = everyView().map { shadowOf(it).lastHapticFeedbackPerformed() }.firstOrNull { it != -1 }

    fun forgetVibration() = everyView().forEach { ReflectionHelpers.setField(shadowOf(it), "hapticFeedbackPerformed", -1) }

    private fun everyView(): List<View> {
        fun below(view: View): List<View> = listOf(view) + ((view as? ViewGroup)?.children?.flatMap(::below)?.toList().orEmpty())
        return roots().flatMap(::below)
    }

    private fun roots(): List<View> = android.view.inspector.WindowInspector.getGlobalWindowViews()

    override fun close() {
        controller.pause().stop().destroy()
    }

    private companion object {
        const val FrameMillis = 16L
    }
}
