package com.example.frogreader.reader

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.BlockStyle
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.FirstLetterStyle
import com.example.frogreader.data.model.INLINE_IMAGE_CHAR
import com.example.frogreader.data.model.INLINE_IMAGE_TAG
import com.example.frogreader.data.model.INLINE_IMAGE_WIDTH_TAG
import com.example.frogreader.ui.reader.InlineImageRoom
import com.example.frogreader.ui.reader.inlineImageSizePx
import com.example.frogreader.ui.reader.planSideBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The size of a picture inside text, and a letter drawn as a picture. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class)
class InlineImagesTest {
    @get:Rule val folder = TemporaryFolder()

    private val density = Density(2f)

    private fun picture(width: Int, height: Int): String = folder.newFile().apply {
        outputStream().use { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }.path

    private fun text(before: String, path: String, after: String, widthEm: Float? = null) = AnnotatedString.Builder(before).apply {
        val start = length
        append(INLINE_IMAGE_CHAR)
        addStringAnnotation(INLINE_IMAGE_TAG, path, start, length)
        widthEm?.let { addStringAnnotation(INLINE_IMAGE_WIDTH_TAG, "$it", start, length) }
        append(after)
    }.toAnnotatedString()

    private fun size(text: AnnotatedString, publisherStyles: Boolean = true): Pair<Int, Int> {
        val mark = text.getStringAnnotations(INLINE_IMAGE_TAG, 0, text.length).single()
        return inlineImageSizePx(text, mark, 40f, InlineImageRoom.of(700, 1000, density), publisherStyles)
    }

    @Test
    fun `a picture inside a line is as high as a letter`() {
        assertEquals(72 to 36, size(text("Turn ", picture(80, 40), " left")))
    }

    @Test
    fun `a picture with a line to itself has its own size`() {
        // 16 pixels of a picture are one em, here 40 pixels of the screen.
        assertEquals(200 to 100, size(text("", picture(80, 40), "\nCHAPTER I")))
        assertEquals("not wider than the text", 700 to 350, size(text("", picture(1600, 800), "\nCHAPTER I")))
        val (width, height) = size(text("", picture(800, 1600), "\nCHAPTER I"))
        assertTrue("$height leaves room on the page", height in 1..800)
        assertEquals(height / 2f, width.toFloat(), 1f)
    }

    @Test
    fun `the book decides the width of a picture only in its own formatting`() {
        val text = text("Turn ", picture(80, 40), " left", widthEm = 3f)
        assertEquals(120 to 60, size(text))
        assertEquals(72 to 36, size(text, publisherStyles = false))
    }

    @Test
    fun `a letter drawn as a picture stands beside the first lines`() {
        val measurer = TextMeasurer(
            createFontFamilyResolver(RuntimeEnvironment.getApplication() as Context), density, LayoutDirection.Ltr, 0,
        )
        val path = picture(64, 64)
        fun plan(settings: ReaderSettings) = planSideBox(
            ContentElement.Paragraph(
                text("", path, "he old house stood at the end of the lane. ".repeat(12)),
                block = BlockStyle(firstLetter = FirstLetterStyle(scale = 1f, isDropCap = true, sourceTextLength = 1)),
            ),
            measurer, density, settings, 18f, emptyMap(), "en", 700,
        )
        val box = plan(ReaderSettings(bookStyles = true))
        assertNotNull(box)
        assertEquals(path, box!!.imagePath)
        assertEquals("the picture keeps its shape", box.boxWidthPx, box.boxHeightPx)
        assertTrue(box.besideEndChar > 1 && box.besideWidthPx < 700)
        assertNull(plan(ReaderSettings(bookStyles = false, dropCaps = false)))
    }
}
