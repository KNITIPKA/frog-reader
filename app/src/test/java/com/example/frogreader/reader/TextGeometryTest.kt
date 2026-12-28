package com.example.frogreader.reader

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextPainter
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.example.frogreader.ui.reader.selection.SelectionEdge
import com.example.frogreader.ui.reader.selection.TextGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The boxes of characters are compared with the ink on the page: Android draws justified lines wider than it says. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w411dp-h923dp-420dpi")
class TextGeometryTest {
    private val english = "Thankfully, whether or not somebody is considered honourable has nothing to do with anything important. " +
        "Instead, the disagreement concerns extraordinary characteristics of international communication, naturally."
    private val density = Density(2.625f)

    private fun layout(text: AnnotatedString, align: TextAlign = TextAlign.Justify, width: Int = 640, indent: Boolean = true,
        direction: TextDirection = TextDirection.ContentOrLtr): TextLayoutResult {
        val context: Context = RuntimeEnvironment.getApplication()
        return TextMeasurer(createFontFamilyResolver(context), density, LayoutDirection.Ltr, 0).measure(text,
            TextStyle(fontSize = 18.sp, color = Color.Black, textAlign = align, hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph,
                localeList = LocaleList("en-US"), textDirection = direction, textIndent = if (indent) TextIndent(firstLine = 24.sp) else null),
            constraints = Constraints.fixedWidth(width))
    }

    private fun draw(layout: TextLayoutResult): Bitmap {
        val bitmap = Bitmap.createBitmap(layout.size.width, layout.size.height, Bitmap.Config.ARGB_8888)
        TextPainter.paint(Canvas(bitmap.asImageBitmap()), layout)
        return bitmap
    }

    /** Every inner space must be blank, with letters close by on both sides of its box. */
    private fun checkInk(layout: TextLayoutResult): Int {
        val text = layout.layoutInput.text.text
        val geometry = TextGeometry(layout)
        val picture = draw(layout)
        var checked = 0
        for (index in text.indices) {
            if (text[index] != ' ') continue
            val line = layout.getLineForOffset(index)
            if (index >= layout.getLineEnd(line, visibleEnd = true)) continue
            val box = geometry.box(index)
            fun ink(x: Int) = x !in 0 until picture.width ||
                (box.top.toInt() until box.bottom.toInt()).any { y -> picture.getPixel(x, y) ushr 24 > 96 }
            // Slanted and curved letters lean a little into a space.
            val lean = minOf(box.width * .35f, 6f).toInt()
            val from = box.left.toInt() + lean
            val to = box.right.toInt() - lean
            val about = "the space at $index, $box in line $line of ${layout.size.width}"
            assertTrue("$about is blank", (from..to).none(::ink))
            assertTrue("$about has a letter right before", (from - lean - 8..from).any(::ink))
            assertTrue("$about has a letter right after", (to..to + lean + 8).any(::ink))
            checked++
        }
        return checked
    }

    @Test fun `spaces of justified lines are where they are drawn`() {
        val layout = layout(AnnotatedString(english))
        assertTrue(layout.lineCount > 5)
        assertTrue("a hyphenated line is among them", (0 until layout.lineCount - 1).any { line ->
            val end = layout.getLineEnd(line)
            english[end - 1].isLetter() && english[end].isLetter()
        })
        assertTrue(checkInk(layout) > 15)
    }

    @Test fun `every other alignment and width holds too`() {
        for (align in listOf(TextAlign.Start, TextAlign.Center, TextAlign.End)) checkInk(layout(AnnotatedString(english), align))
        for (width in 420..900 step 37) checkInk(layout(AnnotatedString(english), width = width, indent = width % 2 == 0))
    }

    @Test fun `styled words and several paragraphs`() {
        val text = buildAnnotatedString {
            withStyle(ParagraphStyle(textAlign = TextAlign.Justify)) {
                append("Thankfully, ")
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 26.sp)) { append("whether or not somebody") }
                append(" is considered honourable has nothing to do with it. ")
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append("Extraordinary characteristics of international communication") }
            }
            withStyle(ParagraphStyle(textAlign = TextAlign.Start)) { append(english) }
        }
        checkInk(layout(text))
    }

    @Test fun `many languages at many widths`() {
        val texts = listOf(
            "Необыкновенное путешествие продолжалось: пассажиры разговаривали вполголоса, а железнодорожник, прислонившись к окну, рассматривал заснеженные поля — и молчал. Впрочем, это никого не удивляло.",
            "Die Donaudampfschifffahrtsgesellschaft veröffentlichte „außerordentliche Geschäftsbedingungen“ und die Fahrgäste, völlig überrascht, beschwerten sich — vergeblich — beim Kapitän.",
            "The word שלום appears here, then the longer phrase הקורא פתח את הספר in the middle of an ordinary English sentence about languages.",
            "彼は言った。The station was closed 今日は休みです and nobody else was around それでも.",
            "كان القارئ يفتح الكتاب كل مساء ثم يدون ملاحظاته عن الشخصيات والأماكن والأحداث المهمة في الفصل الأخير من الرواية الطويلة",
        )
        for (text in texts) for (width in 380..1000 step 62) {
            checkInk(layout(AnnotatedString(text), width = width, indent = width % 4 == 0, direction = TextDirection.Content))
        }
    }

    @Test fun `every selected letter is painted, in stretched lines and in the last one`() {
        for (align in listOf(TextAlign.Justify, TextAlign.Start, TextAlign.Center)) {
            val layout = layout(AnnotatedString(english), align)
            val geometry = TextGeometry(layout)
            for ((start, end) in listOf(0 to english.length, 20 to english.length - 3, 40 to 90, english.length - 9 to english.length)) {
                val picture = Bitmap.createBitmap(layout.size.width, layout.size.height, Bitmap.Config.ARGB_8888)
                Canvas(picture.asImageBitmap()).drawPath(geometry.path(start, end), Paint().apply { color = Color.Red.copy(alpha = .5f) })
                for (index in english.indices) {
                    if (index >= layout.getLineEnd(layout.getLineForOffset(index), visibleEnd = true)) continue
                    val at = geometry.box(index).center
                    val alpha = picture.getPixel(at.x.toInt(), at.y.toInt()) ushr 24
                    assertEquals("$align $start-$end letter $index", if (index in start until end) 128 else 0, alpha)
                }
            }
        }
    }

    @Test fun `right to left lines are stretched the other way`() {
        val hebrew = "הקורא פתח את הספר בכל ערב והמשיך בסיפור בשקט ואחר כך כתב הערות על הדמויות והמקומות החשובים בפרק הזה"
        assertTrue(checkInk(layout(AnnotatedString(hebrew), direction = TextDirection.ContentOrRtl, indent = false)) > 8)
    }

    @Test fun `a word inside a stretched line is found by its ink and marked where it stands`() {
        val layout = layout(AnnotatedString(english))
        val geometry = TextGeometry(layout)
        for (index in english.indices) {
            val line = layout.getLineForOffset(index)
            if (index >= layout.getLineEnd(line, visibleEnd = true)) continue
            val box = geometry.box(index)
            if (box.width < 3f) continue
            val hit = geometry.characterNear(box.center)!!
            assertEquals("character $index of line $line", index, hit.index)
            assertEquals(index, geometry.characterNear(Offset(box.left + 1f, box.center.y))!!.index)
            assertEquals(index + 1, geometry.characterNear(Offset(box.right - 1f, box.center.y))!!.place)
            val marked = geometry.path(index, index + 1).getBounds()
            assertEquals(box.left, marked.left, 1.5f)
            assertEquals(box.right, marked.right, 1.5f)
            assertEquals(box.left, geometry.edgeCaret(index, SelectionEdge.START).rect.left, .1f)
            assertEquals(box.right, geometry.edgeCaret(index + 1, SelectionEdge.END).rect.left, .1f)
        }
        val whole = geometry.path(0, english.length).getBounds()
        assertEquals(layout.size.width.toFloat(), whole.right, 1f)
    }
}
