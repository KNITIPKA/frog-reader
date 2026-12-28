package com.example.frogreader.parser

import com.example.frogreader.data.model.BlockStyle
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.INLINE_FONT_FAMILY_TAG
import com.example.frogreader.data.parser.CssResolver
import com.example.frogreader.data.parser.HtmlMapper
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the book's own page ends and the reader's begins. The Rust mapper has the same tests. */
class PublisherPageTest {
    private fun mapper(css: String) = HtmlMapper(resolveImage = { null }, css = CssResolver(listOf(CssResolver.Sheet(css))))

    private fun HtmlMapper.block(html: String): BlockStyle? =
        (map(Jsoup.parse(html).body()).first() as ContentElement.Paragraph).block

    @Test
    fun `plain paper, ink and outer margins are left to the reader`() {
        val mapper = mapper("body { background: white; color: black; margin: 5% 10%; padding: 3% 2em }")
        val block = mapper.block("<body><p>Text</p></body>")
        assertEquals(null, block?.foregroundColorArgb)
        for (box in mapper.publisherBoxes) {
            assertEquals(null, box.style.backgroundColorArgb)
            assertEquals(0f, box.style.marginLeftFrac + box.style.marginRightFrac + box.style.paddingLeftEm + box.style.paddingRightEm)
        }
    }

    @Test
    fun `a dark page keeps both of its colors`() {
        val mapper = mapper("body { background: #101820; color: #eee }")
        assertEquals(0xFFEEEEEE.toInt(), mapper.block("<body><p>Text</p></body>")?.foregroundColorArgb)
        assertTrue(mapper.publisherBoxes.any { it.style.backgroundColorArgb == 0xFF101820.toInt() })
    }

    @Test
    fun `white boxes disappear on the page and stay on a colored ground`() {
        val mapper = mapper("p, a { background: #fff } div { background: #cde }")
        mapper.map(Jsoup.parse("<body><p>One</p><div><p>Two</p></div></body>").body())
        assertEquals(
            listOf(1 to 0xFFCCDDEE.toInt(), 1 to 0xFFFFFFFF.toInt()),
            mapper.publisherBoxes.mapNotNull { box -> box.style.backgroundColorArgb?.let { box.startElement to it } }.sortedBy { it.second },
        )
    }

    @Test
    fun `a missing font gives way to the next in the list`() {
        fun family(list: String, face: String = "") = mapper("$face p { font-family: $list }").block("<body><p>Text</p></body>")?.fontFamily
        assertEquals("cursive", family("Blackmoor LET, cursive"))
        assertEquals("book face", family("'Missing', 'Book Face', serif", "@font-face { font-family: 'Book Face'; src: url(face.otf) }"))
        assertEquals("times new roman", family("Georgia, 'Times New Roman'"))
        assertEquals("monospace", family("Consolas, monospace"))
        // None of the list is there: a well-known font keeps its kind.
        assertEquals("serif", family("Georgia, Garamond"))
        assertEquals("sans-serif", family("Verdana"))
        assertEquals("blackmoor let", family("Blackmoor LET"))
    }

    @Test
    fun `a font for code that the book has is used for code`() {
        val face = "@font-face { font-family: 'Ubuntu Mono'; src: url(mono.ttf) }"
        val html = Jsoup.parse("<body><p>Run <code>ls</code></p></body>").body()
        fun families(css: String) = (mapper(css).map(html).first() as ContentElement.Paragraph).text
            .let { text -> text.getStringAnnotations(INLINE_FONT_FAMILY_TAG, 0, text.length).map { it.item } }
        assertEquals(listOf("ubuntu mono"), families("$face code { font-family: 'Ubuntu Mono', monospace }"))
        assertEquals(listOf("monospace"), families("code { font-family: 'Ubuntu Mono', monospace }"))
    }

    @Test
    fun `the style of an element chooses among fonts like a stylesheet`() {
        fun family(style: String) = mapper("").block("<body><p style=\"font-family: $style\">Text</p></body>")?.fontFamily
        assertEquals("sans-serif", family("Calibri, sans-serif"))
        assertEquals("times new roman", family("Garamond Premier, 'Times New Roman', serif"))
    }

    @Test
    fun `a font whose file the book does not have counts as missing`() {
        val css = """
            @font-face { font-family: Gone; src: url(gone.otf) }
            @font-face { font-family: Kept; src: url(kept.eot); src: url(kept.eot?#iefix) format('embedded-opentype'), url(kept.woff), url(kept.ttf) }
            p { font-family: Gone, sans-serif } h1 { font-family: Kept, serif }
        """
        val resolver = CssResolver(listOf(CssResolver.Sheet(css, "OPS/css"))) { dir, src -> dir == "OPS/css" && src == "kept.ttf" }
        assertEquals(listOf("kept" to "kept.ttf"), resolver.fontFaces.map { it.family to it.src })
        val body = Jsoup.parse("<h1>Title</h1><p>Text</p>").body()
        assertEquals("sans-serif", resolver.computed(body.selectFirst("p")!!).fontFamilyName)
        assertEquals("kept", resolver.computed(body.selectFirst("h1")!!).fontFamilyName)
    }
}
