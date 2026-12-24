package com.example.frogreader.reader

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.debug.ReaderOpeningTestActivity
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Physical-device screenshots and interaction checks against the isolated debug app. */
@RunWith(AndroidJUnit4::class)
class MarkdownVisualUiTest {
    @Test fun mathPage() = fixture(
        """
        # Math fixture

        Inline: ${'$'}E=mc^2${'$'}, ${'$'}\frac{a}{b}${'$'}, ${'$'}\sqrt{x^2+1}${'$'}.

        ${'$'}${'$'}
        a^2+b^2=c^2\tag{1}
        ${'$'}${'$'}

        ${'$'}${'$'}
        \begin{pmatrix}1 & 2 \\ 3 & 4\end{pmatrix}
        ${'$'}${'$'}

        ${'$'}${'$'}
        f(x)=\begin{cases}x^2 & x\ge0 \\ -x & x<0\end{cases}
        ${'$'}${'$'}
        """.trimIndent(),
    ) { _ ->
        await("math fixture") { findText("Math fixture") != null }
        SystemClock.sleep(1500)
        screenshot("markdown-math")
    }

    @Test fun diagramOpensZoom() = fixture(
        """
        # Diagram fixture

        ```mermaid
        flowchart TD
          A[Open Markdown] --> B{Supported?}
          B -->|Yes| C[Render]
          B -->|No| D[Fallback]
        ```
        """.trimIndent(),
    ) { context ->
        val description = context.getString(R.string.reader_mermaid_diagram)
        await("rendered diagram") { findDescription(description)?.let { it.isClickable && it.isEnabled } == true }
        screenshot("markdown-mermaid")
        assertTrue("Diagram button did not open", requireNotNull(findDescription(description))
            .performAction(AccessibilityNodeInfo.ACTION_CLICK))
        await("zoom dialog") { findDescription(context.getString(R.string.settings_close)) != null }
        SystemClock.sleep(1000)
        screenshot("markdown-mermaid-zoom")
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val before = requireNotNull(automation.takeScreenshot())
        pinchOut(before.width, before.height)
        SystemClock.sleep(700)
        val after = requireNotNull(automation.takeScreenshot())
        try {
            var changed = 0
            var samples = 0
            for (y in before.height / 4 until before.height * 9 / 10 step 5) {
                for (x in 0 until before.width step 5) {
                    if (before.getPixel(x, y) != after.getPixel(x, y)) changed++
                    samples++
                }
            }
            assertTrue("Pinching the diagram should visibly enlarge it ($changed/$samples pixels changed)",
                changed > samples / 50)
            File(context.cacheDir, "markdown-mermaid-pinch.png").outputStream().use {
                check(after.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            before.recycle()
            after.recycle()
        }
    }

    @Test fun malformedDiagramShowsSource() = fixture(
        """
        # Invalid fixture

        ```mermaid
        flowchart TD
          A[
        ```
        """.trimIndent(),
    ) { _ ->
        await("invalid Mermaid source") { findText("flowchart TD") != null }
        screenshot("markdown-mermaid-invalid")
    }

    @Test fun inlineLayoutAndPropertiesDrawer() = fixture(
        """
        # Reading notes

        > [!note] Field notes
        > A wrapped paragraph should begin at the same edge as its title on every line.

        ```sql
        SELECT title, author FROM books WHERE title LIKE '%reader%' ORDER BY author;
        ```

        Tags: #frog-parity #qa/markdown #qa/markdown/advanced #тест #українська #snake_case #kebab-case
        """.trimIndent(),
        theme = AppTheme.WHITE,
    ) { context ->
        await("inline tags") { findText("#snake_case") != null }
        screenshot("markdown-reader-layout")
        val settings = context.getString(R.string.reader_settings)
        if (findDescription(settings) == null) {
            val frame = Rect().also { InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow.getBoundsInScreen(it) }
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val down = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, frame.exactCenterX(), frame.exactCenterY(), 0).also {
                    try { instrumentation.sendPointerSync(it) } finally { it.recycle() }
                }
            }
        }
        await("settings button") { findDescription(settings) != null }
        click(requireNotNull(findDescription(settings)))
        val expand = context.getString(R.string.reader_panel_expand)
        await("settings drawer") { findDescription(expand) != null }
        click(requireNotNull(findDescription(expand)))
        val label = context.getString(R.string.reader_show_note_properties)
        val collapse = context.getString(R.string.reader_panel_collapse)
        await("expanded settings") { findDescription(collapse) != null }
        val track = context.getString(R.string.reader_track_book)
        val top = Rect().also(requireNotNull(findDescription(collapse))::getBoundsInScreen).bottom
        val rail = Rect().also(requireNotNull(findDescription(track))::getBoundsInScreen)
        val height = rail.top - top
        val x = rail.centerX()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        for (step in 1..10) {
            if (findText(label) != null) break
            val swipe = "input swipe $x ${top + height * 3 / 4} $x ${top + height / 3} 420"
            android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(swipe)).use { it.readBytes() }
            SystemClock.sleep(300)
        }
        val property = requireNotNull(findText(label)) { "Properties switch not reachable by scrolling settings" }
        var parent = property.parent
        while (parent != null && !parent.isScrollable) parent = parent.parent
        assertTrue("Note properties must belong to the scrolling settings", parent != null)
        screenshot("markdown-properties-settings")
    }

    @Test fun darkClassDiagram() = fixture(
        """
        # Class diagram

        ```mermaid
        classDiagram
          Reader --> Book
          Reader : +render()
          Book : +String title
          Book : +open()
        ```
        """.trimIndent(),
        theme = AppTheme.OLED,
    ) { context ->
        val description = context.getString(R.string.reader_mermaid_diagram)
        await("dark class diagram") { findDescription(description)?.let { it.isClickable && it.isEnabled } == true }
        screenshot("markdown-dark-class")
    }

    private fun click(node: AccessibilityNodeInfo) {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
            current = current.parent
        }
        throw AssertionError("No click action for $node")
    }

    private fun fixture(sourceText: String, theme: AppTheme? = null, check: (Context) -> Unit) = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue("Requires the isolated debug application ID", context.packageName == "knitipka.frogreader.debug")
        val app = context.applicationContext as FrogReaderApp
        val repository = app.bookRepository
        val original = app.settingsRepository.appSettings.first()
        val id = "markdown-visual-${UUID.randomUUID()}"
        val source = File(context.filesDir, "books/$id.md").apply {
            parentFile!!.mkdirs()
            writeText(sourceText)
        }
        try {
            if (theme != null) app.settingsRepository.updateApp { it.copy(theme = theme, followSystemTheme = false) }
            repository.addBookForRestore(Book(
                id, "Markdown visual fixture", format = BookFormat.MD,
                addedAtMillis = System.currentTimeMillis(), fileName = source.name, suppressReadingLog = true,
            ))
            repository.saveReaderSettings(id, ReaderSettings(readingMode = ReadingMode.SCROLL))
            ActivityScenario.launch<ReaderOpeningTestActivity>(
                Intent(context, ReaderOpeningTestActivity::class.java)
                    .putExtra(ReaderOpeningTestActivity.EXTRA_BOOK_ID, id),
            ).use { scenario ->
                scenario.onActivity {
                    it.setShowWhenLocked(true)
                    it.setTurnScreenOn(true)
                }
                check(context)
            }
        } finally {
            if (theme != null) app.settingsRepository.updateApp { it.copy(theme = original.theme, followSystemTheme = original.followSystemTheme) }
            repository.bookById(id)?.activeReadingLogId?.let { repository.deleteReadingLogEntry(it) }
            repository.deleteBook(id)
            source.delete()
        }
    }

    private fun screenshot(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(instrumentation.targetContext.cacheDir, "$name.png").outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        bitmap.recycle()
    }

    private fun pinchOut(width: Int, height: Int) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val down = SystemClock.uptimeMillis()
        val properties = Array(2) { index -> MotionEvent.PointerProperties().apply {
            id = index
            toolType = MotionEvent.TOOL_TYPE_FINGER
        } }
        fun send(action: Int, span: Float, count: Int = 2) {
            val points = Array(2) { index -> MotionEvent.PointerCoords().apply {
                x = width * 0.5f + (if (index == 0) -span else span)
                y = height * 0.55f
                pressure = 1f
                size = 1f
            } }
            MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, count, properties, points,
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0).also {
                try { instrumentation.sendPointerSync(it) } finally { it.recycle() }
            }
        }
        val halfSpan = width * 0.12f
        send(MotionEvent.ACTION_DOWN, halfSpan, 1)
        send(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), halfSpan)
        for (step in 1..24) {
            SystemClock.sleep(12)
            send(MotionEvent.ACTION_MOVE, halfSpan * (1f + step / 24f))
        }
        send(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), halfSpan * 2f)
        send(MotionEvent.ACTION_UP, halfSpan * 2f, 1)
    }

    private fun findText(text: String): AccessibilityNodeInfo? =
        visibleNodes().firstOrNull { it.text?.contains(text) == true }

    private fun findDescription(description: String): AccessibilityNodeInfo? =
        visibleNodes().firstOrNull { it.contentDescription?.toString() == description }

    private fun visibleNodes(): Sequence<AccessibilityNodeInfo> = sequence {
        val root = InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow ?: return@sequence
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node.isVisibleToUser) yield(node)
            repeat(node.childCount) { node.getChild(it)?.let(queue::addLast) }
        }
    }

    private fun await(label: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 20_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            SystemClock.sleep(50)
        }
        val labels = visibleNodes().mapNotNull { it.text?.toString() ?: it.contentDescription?.toString() }
            .take(32).joinToString(" | ")
        assertTrue("Timed out waiting for $label; visible: $labels", condition())
    }
}
