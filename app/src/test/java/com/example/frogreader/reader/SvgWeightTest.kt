package com.example.frogreader.reader

import coil3.toBitmap
import com.example.frogreader.ui.reader.EndlessDrawingException
import com.example.frogreader.ui.reader.PatientSvgParser
import com.example.frogreader.ui.reader.SvgWeight
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SvgWeightTest {
    private fun svg(body: String, attributes: String = "viewBox=\"0 0 100 100\"") =
        """<?xml version="1.0"?><!-- <use> --><svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" $attributes>$body</svg>"""

    private fun levels(count: Int, times: Int, use: (String) -> String) = buildString {
        append("<defs><g id=\"l0\"><path d=\"M0 0L1 1\"/></g>")
        for (level in 1..count) append("<g id=\"l$level\">${use("l${level - 1}").repeat(times)}</g>")
        append("</defs>${use("l$count")}")
    }

    private fun draw(svg: String, limitMillis: Long) = PatientSvgParser(limitMillis = limitMillis, clock = { System.nanoTime() / 1_000_000 })
        .parse(Buffer().writeUtf8(svg)).asImage(100, 100)

    private fun clips(count: Int, times: Int) = buildString {
        append("<clipPath id=\"c0\"><rect width=\"9\" height=\"9\"/></clipPath>")
        for (level in 1..count) append("<clipPath id=\"c$level\">${"<rect width='9' height='9' clip-path='url(#c${level - 1})'/>".repeat(times)}</clipPath>")
        append("<rect width=\"9\" height=\"9\" clip-path=\"url(#c$count)\"/>")
    }

    @Test fun `a drawing that repeats itself without end is stopped`() {
        val bombs = listOf(
            levels(12, 10) { "<use xlink:href=\"#$it\"/>" },
            "<pattern id=\"p\" patternUnits=\"userSpaceOnUse\" width=\"0.0001\" height=\"0.0001\"><rect width=\"1\" height=\"1\"/></pattern><rect width=\"90\" height=\"90\" fill=\"url(#p)\"/>",
            "<style>rect{fill:url(#p)}</style><pattern id=\"p\" patternUnits=\"userSpaceOnUse\" width=\"0.0001\" height=\"0.0001\"><circle r=\"1\"/></pattern><rect width=\"90\" height=\"90\"/>",
        )
        for (bomb in bombs) assertTrue(bomb.take(80), runCatching { draw(svg(bomb), 300) }.exceptionOrNull() is EndlessDrawingException)
    }

    @Test fun `a chart with many hatched bars is drawn`() {
        val chart = "<pattern id=\"h\" patternUnits=\"userSpaceOnUse\" width=\"4\" height=\"4\"><path d=\"M0 0L4 4\" stroke=\"red\"/></pattern>" +
            (0 until 30).joinToString("") { "<rect x=\"${it * 26}\" width=\"20\" height=\"600\" fill=\"url(#h)\"/>" }
        val whole = svg(chart, "viewBox=\"0 0 800 600\"")
        assertTrue(SvgWeight.isDrawable(whole))
        val bitmap = draw(whole, 60_000).toBitmap()
        assertEquals(100, bitmap.width)
        assertTrue((0 until 100).any { x -> (0 until 100).any { y -> bitmap.getPixel(x, y) != 0 } })
    }

    @Test fun `clips cut by clips without end are refused`() {
        assertFalse(SvgWeight.isDrawable(svg(clips(10, 10))))
        assertFalse(SvgWeight.isDrawable(svg("<clipPath id=\"a\" clip-path=\"url(#a)\"><rect/></clipPath>")))
        assertTrue(SvgWeight.isDrawable(svg(clips(3, 4))))
        // What drawing programs write: one clip, used by thousands of shapes.
        assertTrue(SvgWeight.isDrawable(svg("<clipPath id=\"c\"><rect/></clipPath>" + "<g id=\"g\" style=\"clip-path:url(#c)\"><path/></g>".repeat(50_000))))
    }

    @Test fun `names that grow are refused, however they are written`() {
        fun named(entities: String) = "<!DOCTYPE svg [$entities]>" + svg("<text>&b;</text>")
        assertFalse(SvgWeight.isDrawable(named("<!ENTITY a \"aaa\"><!ENTITY b \"&a;&a;\">")))
        assertFalse(SvgWeight.isDrawable(named("<!ENTITY a \"aaa\"><!ENTITY b \"<g/>&a;&a;\">")))
        assertTrue(SvgWeight.isDrawable(named("<!ENTITY b \"http://ns.adobe.com/\">")))
        val from = System.nanoTime()
        assertTrue(SvgWeight.isDrawable(named("<!ENTITY b \"\">".repeat(200_000)).replace("&b;", "")))
        assertTrue(System.nanoTime() - from < 5_000_000_000)
    }

    @Test fun `packed and wide text is looked into as well`() {
        val heavy = svg(clips(10, 10))
        val packed = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(heavy.toByteArray()) } }.toByteArray()
        assertFalse(SvgWeight.isDrawable(packed))
        assertFalse(SvgWeight.isDrawable(heavy.toByteArray(Charsets.UTF_16)))
        assertTrue(SvgWeight.isDrawable(svg("<path/>").toByteArray()))
    }
}
