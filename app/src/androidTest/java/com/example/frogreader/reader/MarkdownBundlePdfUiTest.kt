package com.example.frogreader.reader

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.debug.ReaderOpeningTestActivity
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarkdownBundlePdfUiTest {
    @Test(timeout = 60_000)
    fun pdfAttachmentOpensOnRequestedPageAndReturnsToNote() = runBlocking<Unit> {
        val context = instrumentation.targetContext
        assumeTrue("Requires the debug application ID", context.packageName.endsWith(".debug"))
        val repository = (context.applicationContext as FrogReaderApp).bookRepository
        val id = "markdown-pdf-ui-${UUID.randomUUID()}"
        val source = File(context.filesDir, "books/$id.mdzip")
        try {
            source.parentFile!!.mkdirs()
            writeBundle(source)
            repository.addBookForRestore(
                Book(
                    id = id,
                    title = ORIGIN,
                    format = BookFormat.MD,
                    fileName = source.name,
                    addedAtMillis = System.currentTimeMillis(),
                    readerSettings = ReaderSettings.defaultFor(BookFormat.MD).copy(readingMode = ReadingMode.SCROLL),
                    suppressReadingLog = true,
                ),
            )
            val intent = Intent(context, ReaderOpeningTestActivity::class.java)
                .putExtra(ReaderOpeningTestActivity.EXTRA_BOOK_ID, id)
            ActivityScenario.launch<ReaderOpeningTestActivity>(intent).use {
                val origin = Rect().also(awaitNode(ORIGIN) { it.text?.toString() == ORIGIN }::getBoundsInScreen)
                val card = awaitNode("PDF embed card") { it.text?.contains("Report.pdf") == true }
                click(card)
                val pageTwo = context.getString(R.string.pdf_panel_page_of, 2, 2)
                awaitNode(pageTwo) { it.text?.toString() == pageTwo }
                val initial = awaitRaster(Color.rgb(214, 231, 246))
                try {
                    File(context.cacheDir, "markdown-pdf-attachment.png").outputStream().use {
                        check(initial.compress(Bitmap.CompressFormat.PNG, 100, it))
                    }
                } finally {
                    initial.recycle()
                }
                click(awaitNode(pageTwo) { it.text?.toString() == pageTwo })
                val field = awaitNode("page number field") { it.isEditable }
                val value = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "1")
                }
                assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, value))
                val go = context.getString(R.string.pdf_panel_go)
                click(awaitNode(go) { it.text?.toString() == go })
                val pageOne = context.getString(R.string.pdf_panel_page_of, 1, 2)
                awaitNode(pageOne) { it.text?.toString() == pageOne }
                awaitRaster(Color.rgb(224, 239, 217)).recycle()

                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                awaitNode("original Markdown position") { node ->
                    node.text?.toString() == ORIGIN && Rect().also(node::getBoundsInScreen) == origin
                }
            }
        } finally {
            withContext(NonCancellable) {
                try {
                    repository.awaitContentCacheWrites(id)
                    repository.deleteBook(id)
                } finally {
                    source.delete()
                }
            }
        }
    }

    private fun awaitRaster(color: Int): Bitmap {
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < deadline) {
            val image = instrumentation.uiAutomation.takeScreenshot()
            if (image != null) {
                // A native fitted page must reach both screen edges, not remain in an inset card.
                val y = image.height * 3 / 5
                val nearEdges = listOf(image.width / 30, image.width * 29 / 30)
                if (nearEdges.all { closeColor(image.getPixel(it, y), color) }) return image
                image.recycle()
            }
            SystemClock.sleep(100)
        }
        throw AssertionError("Timed out waiting for the full-width PDF page raster")
    }

    private fun closeColor(actual: Int, expected: Int): Boolean =
        kotlin.math.abs(Color.red(actual) - Color.red(expected)) < 8 &&
            kotlin.math.abs(Color.green(actual) - Color.green(expected)) < 8 &&
            kotlin.math.abs(Color.blue(actual) - Color.blue(expected)) < 8

    private fun awaitNode(label: String, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + 12_000
        var visible = ""
        while (SystemClock.uptimeMillis() < deadline) {
            val root = instrumentation.uiAutomation.rootInActiveWindow
            if (root != null) {
                val queue = ArrayDeque<AccessibilityNodeInfo>()
                val labels = mutableListOf<CharSequence>()
                queue.add(root)
                while (queue.isNotEmpty()) {
                    val node = queue.removeFirst()
                    if (node.isVisibleToUser) {
                        if (predicate(node)) return node
                        (node.text ?: node.contentDescription)?.let(labels::add)
                    }
                    repeat(node.childCount) { node.getChild(it)?.let(queue::addLast) }
                }
                visible = labels.take(24).joinToString(" | ")
            }
            SystemClock.sleep(50)
        }
        throw AssertionError("Timed out waiting for $label. Visible: $visible")
    }

    private fun click(node: AccessibilityNodeInfo) {
        var candidate: AccessibilityNodeInfo? = node
        while (candidate != null) {
            if (candidate.isClickable && candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
            candidate = candidate.parent
        }
        throw AssertionError("No clickable element for ${node.text ?: node.contentDescription}")
    }

    private fun writeBundle(file: File) {
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("Report note.md"))
            zip.write("# $ORIGIN\n\n![[files/Report.pdf#page=2]]".encodeToByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("files/Report.pdf"))
            zip.write(writePdf())
            zip.closeEntry()
        }
    }

    private fun writePdf(): ByteArray {
        val pdf = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        try {
            listOf(Color.rgb(224, 239, 217), Color.rgb(214, 231, 246)).forEachIndexed { index, paper ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(480, 660, index + 1).create())
                val canvas = page.canvas
                canvas.drawColor(paper)
                paint.color = Color.rgb(37, 55, 70)
                paint.textSize = 13f
                paint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                canvas.drawText("Field notes    /    Volume 1", 40f, 54f, paint)
                paint.typeface = Typeface.create("serif", Typeface.BOLD)
                paint.textSize = 32f
                canvas.drawText(if (index == 0) "Observations" else "Site report", 40f, 116f, paint)
                paint.typeface = Typeface.create("serif", Typeface.NORMAL)
                paint.textSize = 16f
                listOf(
                    "Early light reached the eastern ridge first.",
                    "The open slopes stayed dry well into the afternoon.",
                    "The next survey follows the original route.",
                ).forEachIndexed { row, text -> canvas.drawText(text, 40f, 178f + row * 26f, paint) }
                canvas.drawText((index + 1).toString(), 40f, 620f, paint)
                pdf.finishPage(page)
            }
            return ByteArrayOutputStream().also(pdf::writeTo).toByteArray()
        } finally {
            pdf.close()
        }
    }

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    private companion object {
        const val ORIGIN = "Report note"
    }
}
