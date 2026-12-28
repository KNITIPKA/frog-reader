package com.example.frogreader.data.parser

import com.example.frogreader.data.model.BookChapterIndex
import com.example.frogreader.data.model.BookContent
import com.example.frogreader.data.model.BookIndex
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.FOOTNOTE_TAG
import com.example.frogreader.data.model.LINK_TAG
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Notes without any note markup, the way FB2 converters write them, on every parsing path. */
class EpubNoteIndexTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun `plain numbered links open the notes at the end of the book`() {
        val content = EpubParser.parseContent(book(), temporary.newFolder())

        assertEquals(EXPECTED_LINKS, links(content))
        assertEquals("3\n\nThe third note.\n\nIts second paragraph.", content.notes["$DIR/ch2.xhtml#id40"]?.text)
        assertEquals("4\n\nThe fourth note.", content.notes["$DIR/ch2.xhtml#id41"]?.text)
        assertEquals("[5] A note on a line.", content.notes["$DIR/ch2.xhtml#line5"]?.text)
        assertNull(content.notes["$DIR/ch1.xhtml#part2"])
        assertNull(content.notes["$DIR/ch1.xhtml#page_7"])
        assertNull(content.notes["$DIR/ch1.xhtml#back"])
        assertNotNull(content.linkTargets["$DIR/ch1.xhtml#back"])
    }

    @Test fun `every way to parse a book marks the same links as notes`() {
        val file = book()
        val limits = ReaderResourceLimits.DEFAULT
        val native = EpubParser.parseContent(file, temporary.newFolder(), limits)
        val sequential = EpubParser.parseContent(file, temporary.newFolder(), limits, maxParallelism = 1)
        assertEquals(links(native), links(sequential))
        assertEquals(native.notes, sequential.notes)

        val opening = requireNotNull(
            EpubParser.parseOpeningDocument(
                file, temporary.newFolder(), limits, EpubSourceDestination(0, "$DIR/ch1.xhtml"),
            ),
        )
        assertEquals(EXPECTED_LINKS, links(opening.content))

        var start = 0
        val index = BookIndex(
            chapters = native.chapters.map { chapter ->
                BookChapterIndex(chapter.title, chapter.depth, chapter.elements.size, start).also {
                    start += chapter.elements.size
                }
            },
            navigation = native.navigation,
            linkTargets = native.linkTargets,
            linkedDocumentTargets = native.linkedDocumentTargets,
            fonts = native.fonts,
            language = native.language,
            pageProgression = native.pageProgression,
            totalElements = native.totalElements,
            resourcePaths = emptyList(),
            epubSourceRanges = native.epubSourceRanges,
        )
        val window = requireNotNull(EpubParser.parseTargetWindow(file, temporary.newFolder(), limits, index, 0, 0))
        assertEquals(native.chapters.first().elements, window.chapters.single().elements)
    }

    private fun links(content: BookContent): List<Triple<String, String, String>> =
        content.chapters.first().elements.filterIsInstance<ContentElement.Paragraph>().flatMap { paragraph ->
            listOf(FOOTNOTE_TAG, LINK_TAG).flatMap { tag ->
                paragraph.text.getStringAnnotations(tag, 0, paragraph.text.length).map { range ->
                    Triple(tag, paragraph.text.text.substring(range.start, range.end), range.item.substringAfter('#'))
                }
            }
        }

    private fun book(): File = temporary.newFile().also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            fun entry(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
            entry(
                "META-INF/container.xml",
                """<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="$DIR/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""",
            )
            entry(
                "$DIR/content.opf",
                """<package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="2.0">
                  <metadata><dc:title>Converted</dc:title></metadata>
                  <manifest>
                    <item id="c1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="c2" href="ch2.xhtml" media-type="application/xhtml+xml"/>
                  </manifest>
                  <spine><itemref idref="c1"/><itemref idref="c2"/></spine>
                </package>""",
            )
            entry(
                "$DIR/ch1.xhtml",
                """<html xmlns="http://www.w3.org/1999/xhtml"><body>
                  <p id="back">A word<a href="ch2.xhtml#id40" class="a">[3]</a> and another<a href="ch2.xhtml#id41">[4]</a>.</p>
                  <p>One more<a href="ch2.xhtml#line5">[5]</a>, see <a href="#part2">the second part</a> or page <a href="#page_7">7</a>.</p>
                  <h2 id="part2">The second part</h2><p><a id="page_7"></a>It goes on for a while here.</p>
                </body></html>""",
            )
            entry(
                "$DIR/ch2.xhtml",
                """<html xmlns="http://www.w3.org/1999/xhtml"><body>
                  <div class="title1"><p>Notes</p></div>
                  <span id="id40"><div class="title4"><p class="p">3</p></div><p class="p1">The third note.</p><p class="p1">Its second paragraph.</p></span>
                  <span id="id41"><div class="title4"><p class="p">4</p></div><p class="p1">The fourth note.</p></span>
                  <p><a href="ch1.xhtml#back" id="line5">[5]</a> A note on a line.</p>
                </body></html>""",
            )
        }
    }

    private companion object {
        const val DIR = "OPS"
        val EXPECTED_LINKS = listOf(
            Triple(FOOTNOTE_TAG, "[3]", "id40"),
            Triple(FOOTNOTE_TAG, "[4]", "id41"),
            Triple(FOOTNOTE_TAG, "[5]", "line5"),
            Triple(LINK_TAG, "the second part", "part2"),
            Triple(LINK_TAG, "7", "page_7"),
        )
    }
}
