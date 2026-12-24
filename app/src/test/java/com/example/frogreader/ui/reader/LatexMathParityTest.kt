package com.example.frogreader.ui.reader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.example.frogreader.data.model.InlineMath
import com.example.frogreader.data.model.InlineMathCodec
import com.example.frogreader.data.model.InlineMathNode
import com.example.frogreader.data.model.InlineMathStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LatexMathParityTest {
    private val density = Density(1f)
    private val style = TextStyle(fontSize = 20.sp)
    private val typesetter = NativeMathTypesetter(density, style, ::metrics)

    @Test
    fun `wire payload round trips display tags tables limits and notation`() {
        val sum = InlineMathNode("underover", children = listOf(token("∑"), token("k=1"), token("n")))
        val box = InlineMathNode("enclose", children = listOf(token("42")), notation = "box")
        val math = InlineMath(
            root = InlineMathNode("table", children = listOf(row(cell(sum, "right"), cell(box)), row(cell()))),
            fallback = "∑(k=1,n) 42",
            display = true,
            tag = "1",
        )
        val payload = requireNotNull(InlineMathCodec.encode(math))
        assertTrue("\"display\":true" in payload)
        assertTrue("\"tag\":\"1\"" in payload)
        assertTrue("\"align\":\"right\"" in payload)
        assertTrue("\"notation\":\"box\"" in payload)
        assertEquals(math, InlineMathCodec.decode(payload))
        assertEquals(InlineMath(root = token("x"), fallback = "x"),
            InlineMathCodec.decode("""{"root":{"kind":"token","text":"x"},"fallback":"x"}"""))
    }

    @Test
    fun `codec bounds tree structure row counts and tag text`() {
        val math = InlineMath(root = token("x"), fallback = "x")
        val leaves = List(InlineMathCodec.MAX_NODES - 1) { token("x") }
        assertNotNull(InlineMathCodec.encode(math.copy(root = InlineMathNode(children = leaves))))
        assertNull(InlineMathCodec.encode(math.copy(root = InlineMathNode(children = leaves + token("x")))))
        assertNull(InlineMathCodec.encode(math.copy(tag = "two\nlines")))
        assertNull(InlineMathCodec.encode(math.copy(root = cell(token("x")))))
        assertNull(InlineMathCodec.encode(math.copy(root = row(cell(token("x"))))))
        assertNull(InlineMathCodec.encode(math.copy(root = InlineMathNode("table", children = listOf(token("x"))))))
        assertNull(InlineMathCodec.encode(math.copy(root = InlineMathNode("under", children = listOf(token("x"))))))
        assertNull(InlineMathCodec.encode(math.copy(root = token("x").copy(align = "left"))))
    }

    @Test
    fun `matrix and cases fences stretch along aligned rows`() {
        val table = InlineMathNode("table", children = listOf(
            row(cell(token("1"), "right"), cell(token("long"), "left")),
            row(cell(token("100"), "right"), cell(token("y"), "left")),
        ))
        val matrix = requireNotNull(typesetter.layout(InlineMathNode(children = listOf(
            token("(").copy(stretchy = true), table, token(")").copy(stretchy = true),
        )), display = true))
        val cases = requireNotNull(typesetter.layout(InlineMathNode(children = listOf(
            token("{").copy(stretchy = true), table.copy(align = "left"),
        )), display = true))
        val (firstLeft, firstRight, secondLeft, secondRight) = matrix.glyphs.subList(1, 5)
        assertEquals(firstLeft.topLeft.x + 11.2f, secondLeft.topLeft.x + 33.6f, 0.001f)
        assertEquals(firstRight.topLeft.x, secondRight.topLeft.x, 0.001f)
        assertEquals(firstLeft.topLeft.y, firstRight.topLeft.y, 0.001f)
        assertTrue(secondLeft.topLeft.y > firstLeft.topLeft.y)
        assertTrue(matrix.glyphs.first().scaleY > 2f)
        assertEquals(matrix.glyphs.first().scaleY, matrix.glyphs.last().scaleY, 0.001f)
        assertTrue(cases.glyphs.first().scaleY > 2f)
        assertEquals(5, cases.glyphs.size)
    }

    @Test
    fun `display limits and fractions use display metrics`() {
        val sum = InlineMathNode("underover", children = listOf(token("∑"), token("k=1"), token("n")))
        val rendered = requireNotNull(typesetter.layout(sum, display = true))
        val (base, under, over) = rendered.glyphs
        assertTrue(over.topLeft.y < base.topLeft.y)
        assertTrue(under.topLeft.y > base.topLeft.y)
        val fraction = InlineMathNode("frac", children = listOf(token("20"), token("13")))
        val inline = requireNotNull(typesetter.layout(fraction))
        val display = requireNotNull(typesetter.layout(fraction, display = true))
        assertTrue(display.heightPx > inline.heightPx)
        assertTrue(display.widthPx > inline.widthPx)
    }

    @Test
    fun `underbrace spans the base and leaves room for its label`() {
        val base = token("a + a + a")
        val brace = InlineMathNode("under", children = listOf(base, token("⏟").copy(stretchy = true)))
        val labeled = InlineMathNode("under", children = listOf(brace, token("n terms")))
        val result = requireNotNull(typesetter.layout(labeled))
        val (expression, label) = result.glyphs
        assertEquals(4, result.rules.size)
        assertTrue(result.rules.all { it.controls != null })
        assertEquals(expression.topLeft.x, result.rules.first().start.x, 0.5f)
        assertEquals(expression.topLeft.x + 90f, result.rules.last().end.x, 0.5f)
        assertTrue(expression.topLeft.y + 20f < result.rules.first().start.y)
        assertTrue(result.rules.maxOf { maxOf(it.start.y, it.end.y) } < label.topLeft.y)
    }

    @Test
    fun `boxed rules inherit color and explicit roman style reaches the glyph`() {
        val color = Color.Blue
        val roman = token("d").copy(style = InlineMathStyle(italic = false))
        val box = InlineMathNode("enclose", children = listOf(roman), notation = "box", style =
            InlineMathStyle(colorArgb = 0xFF0000FF.toInt()))
        val renderer = NativeMathTypesetter(density, style.copy(fontStyle = FontStyle.Italic)) { text, actual ->
            assertEquals(FontStyle.Normal, actual.fontStyle)
            assertEquals(color, actual.color)
            metrics(text, actual)
        }
        val result = requireNotNull(renderer.layout(box))
        assertEquals(color, result.glyphs.single().color)
        assertEquals(4, result.rules.size)
        assertTrue(result.rules.all { it.color == color })
        val (top, right, bottom, left) = result.rules
        val glyph = result.glyphs.single().topLeft
        assertTrue(top.start.y < glyph.y && bottom.start.y > glyph.y + 20f)
        assertTrue(left.start.x < glyph.x && right.start.x > glyph.x + 10f)
    }

    @Test
    fun `a wide equation shares its line with a right aligned tag and a narrow one keeps both readable`() {
        val raw = requireNotNull(typesetter.layout(token("abcdefghijklmnopqr")))
        val tag = metrics("(1)", style)
        val wide = raw.inDisplayColumn(300, tag, 20f)
        val narrow = raw.inDisplayColumn(100, tag, 20f)
        assertEquals(300f, wide.widthPx, 0.001f)
        assertEquals((300f - raw.widthPx) / 2f, wide.formulaOffset.x, 0.001f)
        assertEquals(270f, requireNotNull(wide.equationTag).topLeft.x, 0.001f)
        assertEquals(raw.heightPx, wide.heightPx, 0.001f)
        assertEquals(100f, narrow.widthPx, 0.001f)
        assertEquals(100f / raw.widthPx, narrow.scale, 0.001f)
        val narrowTag = requireNotNull(narrow.equationTag)
        assertEquals(70f, narrowTag.topLeft.x, 0.001f)
        assertTrue(narrowTag.topLeft.y >= raw.heightPx * narrow.scale)
        assertTrue(narrow.heightPx >= narrowTag.topLeft.y + tag.ascent + tag.descent)
        assertEquals(narrowTag.scaleX, 1f, 0.001f)
    }

    @Test
    fun `display geometry takes the full reading column without inheriting paragraph indentation`() {
        val style = style.copy(textAlign = TextAlign.Justify, textIndent = TextIndent(firstLine = 20.sp),
            lineBreak = LineBreak.Paragraph)
        val display = readerInlineLayoutStyle(style, emptyList(), density, displayMath = true)
        assertEquals(TextIndent.None, display.textIndent)
        assertEquals(TextAlign.Center, display.textAlign)
        assertEquals(LineBreak.Simple, display.lineBreak)
        assertEquals(style, readerInlineLayoutStyle(style, emptyList(), density))
    }

    private fun token(text: String) = InlineMathNode("token", text)

    private fun row(vararg cells: InlineMathNode) = InlineMathNode("tr", children = cells.toList())

    private fun cell(content: InlineMathNode? = null, align: String? = null) =
        InlineMathNode("td", children = listOfNotNull(content), align = align)

    private fun metrics(text: String, style: TextStyle): MathGlyphMetrics {
        val size = style.fontSize.value
        return MathGlyphMetrics(text.length * size * 0.5f, size * 0.75f, size * 0.25f)
    }
}
