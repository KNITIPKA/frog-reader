@file:Suppress("RestrictedApi")
@file:OptIn(androidx.pdf.ExperimentalPdfApi::class)

package com.example.frogreader.reader.pdf

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.frogreader.debug.PdfSinglePageTestActivity
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** With the camera hidden a PDF begins below the black band, in both ways of reading. */
@RunWith(AndroidJUnit4::class)
class PdfCameraBandUiTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test(timeout = 60_000) fun continuousPdfBeginsBelowTheBand() = exercise(singlePage = false)

    @Test(timeout = 60_000) fun singlePagePdfBeginsBelowTheBand() = exercise(singlePage = true)

    private fun exercise(singlePage: Boolean) {
        val context = instrumentation.targetContext
        val file = File(context.cacheDir, "camera-band-fixture.pdf")
        writeFixture(file)
        val name = if (singlePage) "single" else "continuous"
        val intent = Intent(context, PdfSinglePageTestActivity::class.java).setData(Uri.fromFile(file))
            .putExtra(PdfSinglePageTestActivity.EXTRA_SINGLE_PAGE, singlePage)
            .putExtra(PdfSinglePageTestActivity.EXTRA_HIDE_CAMERA, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ActivityScenario.launch<PdfSinglePageTestActivity>(intent).use { host ->
                var top = 0
                var statusBar = 0
                val deadline = SystemClock.uptimeMillis() + 20_000
                var ready = false
                while (!ready && SystemClock.uptimeMillis() < deadline) {
                    host.onActivity { activity ->
                        activity.loadFailure?.let { throw AssertionError(it) }
                        val viewer = activity.nativeViewer()
                        ready = viewer?.arePagesFullyRendered() == true
                        if (ready) top = IntArray(2).also(viewer!!::getLocationOnScreen)[1]
                        statusBar = activity.window.decorView.rootWindowInsets
                            .getInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars()).top
                    }
                    SystemClock.sleep(100)
                }
                assertTrue("The PDF did not open", ready)
                SystemClock.sleep(800)
                val page = picture("$name-page")
                assertTrue("This phone has no status bar", statusBar > 0)
                assertEquals("The PDF begins right below the band", statusBar, top)
                assertEquals(Color.BLACK, page.getPixel(page.width / 4, statusBar / 2))
                assertTrue("The page itself is not covered", page.getPixel(page.width / 4, statusBar + 4) != Color.BLACK)
                host.onActivity { it.setChromeVisible(true) }
                SystemClock.sleep(1_000)
                assertEquals(Color.BLACK, picture("$name-menus").getPixel(page.width / 2, 4))
            }
        } finally {
            file.delete()
        }
    }

    private fun picture(name: String): Bitmap {
        val shot = instrumentation.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
        File(instrumentation.targetContext.getExternalFilesDir(null), "camera-band-$name.png")
            .outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return shot
    }

    private fun writeFixture(file: File) {
        val pdf = PdfDocument()
        try {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; textSize = 14f }
            repeat(4) { index ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(400, 640, index).create())
                page.canvas.drawColor(Color.rgb(225, 238, 246))
                for (row in 0 until 30) page.canvas.drawText("Page ${index + 1}, line ${row + 1}", 24f, 24f + row * 20, paint)
                pdf.finishPage(page)
            }
            file.outputStream().use(pdf::writeTo)
        } finally {
            pdf.close()
        }
    }
}
