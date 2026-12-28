package com.example.frogreader.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.frogreader.data.BookCoverOptimizer
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.ui.reader.ReaderItem
import com.example.frogreader.ui.reader.repeatedCoverIndex
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RepeatedCoverTest {
    @Test fun theSmallerCopyOfTheLibraryIsRecognized() {
        val folder = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "covers-${UUID.randomUUID()}")
        folder.mkdirs()
        try {
            val original = picture(title = 300f)
            val stored = BookCoverOptimizer.optimize(original)
            assertFalse("The library compresses it again", original.contentEquals(stored))
            fun item(name: String, bytes: ByteArray) = ContentElement.Image(File(folder, name).apply { writeBytes(bytes) }.path)
            val cover = ReaderItem(0, item("cover.img", stored))
            assertEquals(0, repeatedCoverIndex(cover, listOf(item("own.jpg", original))))
            assertNull("Another page of the same design", repeatedCoverIndex(cover, listOf(item("other.jpg", picture(title = 1500f)))))
        } finally {
            folder.deleteRecursively()
        }
    }

    private fun picture(title: Float): ByteArray {
        val bitmap = Bitmap.createBitmap(1600, 2400, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(230, 220, 200))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(40, 60, 90) }
        canvas.drawRect(200f, title, 1400f, title + 400f, paint)
        for (i in 0 until 40) canvas.drawCircle(100f + i * 36f, 2100f + i % 5 * 30f, 14f, paint)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
    }
}
