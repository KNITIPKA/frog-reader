package com.example.frogreader.parser

import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.parser.HtmlMapper
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Test

/** Empty paragraphs between scenes and stanzas. The Rust mapper has the same test. */
class BlankLinesTest {
    private fun map(html: String) = HtmlMapper(resolveImage = { null }).map(Jsoup.parse(html).body())

    @Test
    fun `empty paragraphs become the space before the next element`() {
        val found = map(
            "<body><p><br/></p><p>One</p><p><br/></p><p>Two</p><p>&#160;</p><p> &#160;<br/><br/></p>" +
                "<h2>Three</h2><p></p><p> </p><p>Four</p><div><br/></div><p>Five</p><p><br/></p></body>",
        ).map {
            when (it) {
                is ContentElement.Paragraph -> it.text.text to (it.block?.blankLinesBefore ?: 0f)
                is ContentElement.Heading -> it.text to (it.block?.blankLinesBefore ?: 0f)
                else -> error("Unexpected $it")
            }
        }
        // Not one element more than there is text: saved places count elements.
        assertEquals(listOf("One" to 1f, "Two" to 1f, "Three" to 3f, "Four" to 0f, "Five" to 1f), found)
    }

    @Test
    fun `a long run of empty paragraphs does not fill the screen`() {
        val last = map("<body><p>One</p>" + "<p>&#160;</p>".repeat(40) + "<p>Two</p></body>").last()
        assertEquals(6f, (last as ContentElement.Paragraph).block?.blankLinesBefore)
    }
}
