package com.example.frogreader.ui.library

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The control that opens the genres is one of the tags: the same height, the same line, the same gaps. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w411dp-h923dp-420dpi")
class GenreTagsTest {
    private var asked: Boolean? = null
    private lateinit var root: View
    private val density get() = root.resources.displayMetrics.density

    /** A window of its own for every state: a second test class in one process does not see Compose update an old one. */
    private fun show(genres: List<String>, expanded: Boolean) {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            Box(Modifier.fillMaxSize().padding(18.dp, 100.dp)) { GenreTags(genres, expanded) { asked = it } }
        }
        root = activity.window.decorView
        settle()
    }

    private fun settle() = repeat(60) {
        ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS)
        root.draw(Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)))
    }

    /** Every tag as it is drawn, padding included. */
    private fun tags(): List<Pair<String, Rect>> {
        fun find(view: View): RootForTest? = view as? RootForTest
            ?: (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { find(group.getChildAt(it)) } }
        val found = mutableListOf<Pair<String, Rect>>()
        fun visit(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.let { 
                // The coordinates are of the text alone; the padding around it is even.
                val center = node.layoutInfo.coordinates.boundsInWindow().center
                found += it.first().text to Rect(center - Offset(node.layoutInfo.width / 2f, node.layoutInfo.height / 2f),
                    Size(node.layoutInfo.width.toFloat(), node.layoutInfo.height.toFloat()))
            }
            node.children.forEach(::visit)
        }
        visit(checkNotNull(find(root)).semanticsOwner.unmergedRootSemanticsNode)
        return found
    }

    private fun assertInLine(control: String) {
        val tags = tags()
        val index = tags.indexOfFirst { it.first == control }
        assertTrue("$control in ${tags.map { it.first }}", index > 0)
        val (_, own) = tags[index]
        val rows = tags.groupBy { it.second.top }.toSortedMap()
        assertEquals("one height for all", 1, tags.map { it.second.height }.distinct().size)
        rows.keys.zipWithNext { a, b -> assertEquals("gap between rows", 6 * density, b - a - own.height, 1.5f) }
        rows.values.forEach { row -> row.zipWithNext { a, b -> assertEquals("gap before ${b.first}", 6 * density, b.second.left - a.second.right, 1.5f) } }
    }

    @Test fun `the control stands in line with the tags in one row and in several`() {
        val few = listOf("Epic", "War", "Myth", "Greek", "Poem", "Hero")
        val many = few + listOf("Science fiction", "Space opera", "Adventure", "Philosophy", "Desert planets", "Religion")
        for (genres in listOf(few, many)) {
            show(genres, expanded = false)
            assertInLine("+${genres.size - 4}")
            val before = tags().take(4)
            show(genres, expanded = true)
            assertInLine("Show less")
            assertEquals("the first tags stay where they were", before, tags().take(4))
        }
    }

    @Test fun `it is touched beyond its edge without taking room`() {
        val few = listOf("Epic", "War", "Myth", "Greek", "Poem", "Hero")
        val many = few + listOf("Science fiction", "Space opera", "Adventure", "Philosophy", "Desert planets", "Religion")
        for (genres in listOf(few, many)) {
            show(genres, expanded = false)
            val more = tags().first { it.first.startsWith("+") }.second
            assertTrue("lower than a touch target", more.height < 40 * density)
            tap(more.center.x, more.bottom + 6 * density)
            assertTrue("a tap under +N, ${genres.size} genres", asked == true)
            show(genres, expanded = true)
            val less = tags().first { it.first == "Show less" }.second
            tap(less.center.x, less.bottom + 6 * density)
            assertTrue("a tap under Show less, ${genres.size} genres", asked == false)
        }
    }

    /** Compose reaches past an edge only for what says it is a finger. */
    private val finger = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })

    private fun tap(x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { action ->
            val event = MotionEvent.obtain(now, SystemClock.uptimeMillis(), action, 1, finger,
                arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = 1f }),
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            root.dispatchTouchEvent(event)
            event.recycle()
            ShadowLooper.idleMainLooper(32, TimeUnit.MILLISECONDS)
        }
        settle()
    }
}
