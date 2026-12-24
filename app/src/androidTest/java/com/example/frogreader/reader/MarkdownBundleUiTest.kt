package com.example.frogreader.reader

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.db.DatabaseManager
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_NOTE_COUNT_KEY
import com.example.frogreader.data.model.ReadingProgress
import com.example.frogreader.debug.ReaderOpeningTestActivity
import com.example.frogreader.ui.library.LibraryScreen
import com.example.frogreader.ui.library.LibraryViewModel
import com.example.frogreader.ui.nav.LibraryRoute
import com.example.frogreader.ui.nav.ReaderRoute
import com.example.frogreader.ui.reader.ReaderScreen
import com.example.frogreader.ui.theme.FrogReaderTheme
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarkdownBundleUiTest {
    @Test(timeout = 60_000)
    fun folderNoteLinkAndBack() = runBlocking<Unit> {
        val context = instrumentation.targetContext
        assumeTrue("Requires the debug application ID", context.packageName.endsWith(".debug"))
        val repository = (context.applicationContext as FrogReaderApp).bookRepository
        val id = "markdown-bundle-ui-${UUID.randomUUID()}"
        val source = File(context.filesDir, "books/$id.mdzip")
        val libraryRoot = File(context.cacheDir, id)
        val libraryContext = object : ContextWrapper(context) {
            override fun getFilesDir(): File = File(libraryRoot, "files").apply { mkdirs() }
            override fun getCacheDir(): File = File(libraryRoot, "cache").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
            override fun getSystemService(name: String): Any? =
                if (name == Context.APPWIDGET_SERVICE) null else super.getSystemService(name)
        }
        val library = BookRepository(libraryContext)
        val book = Book(
            id = id,
            title = COLLECTION,
            format = BookFormat.MD,
            fileName = source.name,
            addedAtMillis = System.currentTimeMillis(),
            lastOpenedAtMillis = System.currentTimeMillis(),
            additionalMetadata = mapOf(MARKDOWN_BUNDLE_NOTE_COUNT_KEY to "3"),
            progress = ReadingProgress(chapterIndex = 1, elementIndex = 12),
            readerSettings = ReaderSettings.defaultFor(BookFormat.MD).copy(
                readingMode = ReadingMode.PAGES,
                startChaptersOnNewPage = true,
            ),
            suppressReadingLog = true,
        )

        try {
            source.parentFile!!.mkdirs()
            writeBundle(source)
            repository.addBookForRestore(book)
            library.addBookForRestore(book)
            repository.openIndexedContent(book)?.let(repository::closeIndexedContent)
            // Replace the debug host's content before the test. The host itself receives an
            // unregistered ID so its default reader cannot open any real library item.
            val intent = Intent(context, ReaderOpeningTestActivity::class.java)
                .putExtra(ReaderOpeningTestActivity.EXTRA_BOOK_ID, "$id-host")
            ActivityScenario.launch<ReaderOpeningTestActivity>(intent).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setShowWhenLocked(true)
                    activity.setTurnScreenOn(true)
                    activity.setContent {
                        FrogReaderTheme(AppTheme.WHITE) {
                            val nav = rememberNavController()
                            NavHost(nav, startDestination = LibraryRoute) {
                                composable<LibraryRoute> {
                                    val model: LibraryViewModel = viewModel(factory = viewModelFactory {
                                        initializer { LibraryViewModel(library) }
                                    })
                                    LibraryScreen(
                                        viewModel = model,
                                        onOpenBook = { nav.navigate(ReaderRoute(it.id)) },
                                        onOpenMarkdownNote = { bundle, path, _ ->
                                            nav.navigate(ReaderRoute(bundle.id, notePath = path))
                                        },
                                    )
                                }
                                composable<ReaderRoute> { entry ->
                                    val route = entry.toRoute<ReaderRoute>()
                                    ReaderScreen(
                                        bookId = route.bookId,
                                        initialNotePath = route.notePath,
                                        onBack = { nav.popBackStack() },
                                    )
                                }
                            }
                        }
                    }
                }

                awaitText("CONTINUE READING")
                awaitText("Source note")
                awaitText(COLLECTION) { clickableAncestor(it) != null }
                screenshot("markdown-bundle-library")
                click(awaitText(COLLECTION) { clickableAncestor(it) != null })
                awaitText("Notebook")
                screenshot("markdown-bundle-browser")
                click(awaitText("Notebook"))
                click(awaitText("Topics"))
                click(awaitText("01 Source"))
                awaitText(ORIGIN)
                instrumentation.waitForIdleSync()
                val origin = Rect().also(awaitText(ORIGIN)::getBoundsInScreen)

                tapLink("Open excerpt")
                awaitText(DESTINATION)
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                awaitRestoredPosition(ORIGIN, origin)
            }
        } finally {
            withContext(NonCancellable) {
                try {
                    repository.bookById(id)?.activeReadingLogId?.let { repository.deleteReadingLogEntry(it) }
                    repository.awaitContentCacheWrites(id)
                    repository.deleteBook(id)
                } finally {
                    source.delete()
                    DatabaseManager.closeForFilesRoot(libraryContext.filesDir)
                    libraryRoot.deleteRecursively()
                }
            }
        }
    }

    private fun writeBundle(file: File) {
        ZipOutputStream(file.outputStream()).use { zip ->
            fun note(path: String, text: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(text.encodeToByteArray())
                zip.closeEntry()
            }
            note("$COLLECTION/00 Index.md", "# Index\n\nOpening note at the top of the archive.")
            note(
                "$COLLECTION/Notebook/Topics/01 Source.md",
                "# Source note\n\n$ORIGIN\n\n[Open excerpt](02%20Destination.md#Linked%20passage)\n\n" +
                    "Text after the cross-note link.\n\n".repeat(40),
            )
            note(
                "$COLLECTION/Notebook/Topics/02 Destination.md",
                "# Destination\n\n" + "A paragraph before the linked heading.\n\n".repeat(36) +
                    "## $DESTINATION\n\n" + "Text after the linked heading.\n\n".repeat(12),
            )
        }
    }

    private fun awaitText(text: String, matches: (AccessibilityNodeInfo) -> Boolean = { true }): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < deadline) {
            visibleNodes().firstOrNull { it.text?.contains(text) == true && matches(it) }?.let { return it }
            SystemClock.sleep(50)
        }
        val labels = visibleNodes().mapNotNull { it.text ?: it.contentDescription }.take(20).joinToString(" | ")
        throw AssertionError("Timed out waiting for $text. Visible: $labels")
    }

    private fun screenshot(name: String) {
        SystemClock.sleep(300)
        instrumentation.waitForIdleSync()
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(instrumentation.targetContext.cacheDir, "$name.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun awaitRestoredPosition(text: String, expected: Rect) {
        val deadline = SystemClock.uptimeMillis() + 5_000
        var observed: Rect? = null
        while (SystemClock.uptimeMillis() < deadline) {
            val node = visibleNodes().firstOrNull { it.text?.contains(text) == true }
            observed = node?.let { Rect().also(it::getBoundsInScreen) }
            if (observed == expected) return
            SystemClock.sleep(50)
        }
        assertEquals(expected, observed)
    }

    private fun visibleNodes(): Sequence<AccessibilityNodeInfo> = sequence {
        val root = instrumentation.uiAutomation.rootInActiveWindow ?: return@sequence
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node.isVisibleToUser) yield(node)
            repeat(node.childCount) { node.getChild(it)?.let(queue::addLast) }
        }
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var parent: AccessibilityNodeInfo? = node
        while (parent != null) {
            if (parent.isClickable) return parent
            parent = parent.parent
        }
        return null
    }

    private fun click(node: AccessibilityNodeInfo) {
        if (clickableAncestor(node)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return
        val bounds = Rect().also(node::getBoundsInScreen)
        tap(bounds.exactCenterX(), bounds.exactCenterY())
    }

    private fun tapLink(text: String) {
        val node = awaitText(text)
        val key = AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY
        val arguments = Bundle().apply {
            putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX,
                node.text.toString().indexOf(text) + 2)
            putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH, 1)
        }
        if (node.refreshWithExtraData(key, arguments)) {
            @Suppress("DEPRECATION")
            val glyph = node.extras.getParcelableArray(key)?.firstOrNull() as? RectF
            if (glyph != null && !glyph.isEmpty) {
                tap(glyph.centerX(), glyph.centerY())
                return
            }
        }

        // The paragraph node can cover the reading column. This fixture's link starts at its left edge.
        val bounds = Rect().also(node::getBoundsInScreen)
        val density = instrumentation.targetContext.resources.displayMetrics.density
        tap(bounds.left + minOf(16 * density, bounds.width() / 4f), bounds.exactCenterY())
    }

    private fun tap(x: Float, y: Float) {
        val time = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, x, y, 0)
                .also { event ->
                    try { instrumentation.sendPointerSync(event) } finally { event.recycle() }
                }
        }
    }

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    private companion object {
        const val COLLECTION = "Archive navigation fixture"
        const val ORIGIN = "Source passage"
        const val DESTINATION = "Linked passage"
    }
}
