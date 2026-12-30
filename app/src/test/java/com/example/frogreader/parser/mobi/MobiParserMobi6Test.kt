package com.example.frogreader.parser.mobi

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.example.frogreader.data.model.BlockAlign
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.FOOTNOTE_TAG
import com.example.frogreader.data.model.INLINE_FONT_FAMILY_TAG
import com.example.frogreader.data.model.LINK_TAG
import com.example.frogreader.data.parser.mobi.Exth
import com.example.frogreader.data.parser.mobi.MobiParser
import com.example.frogreader.ui.reader.readerTypographyPlan
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MobiParserMobi6Test {

    @get:Rule
    val tempFolder = TemporaryFolder()

    /**
     * Builds the standard fixture: two pagebreak-separated chapters, a
     * footnote reached via filepos, and a recindex image. The filepos
     * placeholder is patched with the real byte offset of the note tag.
     */
    private fun fixtureHtml(): String {
        val placeholder = "0000000000"
        var html = """
            <html><head><guide></guide></head><body>
            <h1>Глава первая</h1>
            <p>Первый абзац главы с примечанием<a filepos=$placeholder>[1]</a> в тексте.</p>
            <p><img recindex="00001"></p>
            <p>Ещё один абзац для объёма, чтобы главе было что показать.</p>
            <mbp:pagebreak/>
            <h1>Глава вторая</h1>
            <p>Текст второй главы, ничем не примечательный.</p>
            <mbp:pagebreak/>
            <p id="note1">Текст примечания, на который указывает ссылка из первой главы.</p>
            </body></html>
        """.trimIndent()
        val notePos = html.toByteArray(Charsets.UTF_8).size -
            html.substringAfter("<p id=\"note1\"").let {
                ("<p id=\"note1\"$it").toByteArray(Charsets.UTF_8).size
            }
        html = html.replace(placeholder, notePos.toString().padStart(placeholder.length, '0'))
        return html
    }

    @Test
    fun `mobi6 keeps css and legacy html publisher colors`() {
        val file = tempFolder.newFile("colors.mobi")
        MobiBuilder.buildMobi6(
            target = file,
            html = """
                <html><body text="#006400" bgcolor="lightskyblue">
                  <p style="background-color:aliceblue">Plain
                    <font color="rebeccapurple" bgcolor="#ff08">accent</font>.</p>
                  <table bgcolor="navy"><tr bgcolor="teal">
                    <td color="yellow">A</td><td color="yellow">B</td>
                  </tr></table>
                </body></html>
            """.trimIndent(),
            compress = true,
        )

        val content = MobiParser.parseContent(file, tempFolder.newFolder())
        val chapter = content.chapters.single()
        val paragraph = chapter.elements
            .filterIsInstance<ContentElement.Paragraph>().single()
        assertEquals(0xff006400.toInt(), paragraph.block?.foregroundColorArgb)
        assertEquals(0xfff0f8ff.toInt(), paragraph.block?.backgroundColorArgb)
        val accentOffset = paragraph.text.text.indexOf("accent")
        val accent = paragraph.text.spanStyles.last {
            it.start <= accentOffset && it.end >= accentOffset + 6 &&
                it.item.color != Color.Unspecified
        }.item
        assertEquals(0xff663399.toInt(), accent.color.toArgb())
        assertEquals(0x88ffff00.toInt(), accent.background.toArgb())
        val paragraphBox = chapter.publisherBoxes.single {
            it.style.backgroundColorArgb == 0xfff0f8ff.toInt()
        }
        assertEquals(0, paragraphBox.startElement)
        assertEquals(1, paragraphBox.endElementExclusive)
        val bodyBox = chapter.publisherBoxes.single {
            it.style.backgroundColorArgb == 0xff87cefa.toInt()
        }
        assertEquals(0, bodyBox.startElement)
        assertEquals(chapter.elements.size, bodyBox.endElementExclusive)
        assertEquals(bodyBox.id, paragraphBox.parentId)

        val table = chapter.elements
            .filterIsInstance<ContentElement.Table>().single()
        assertEquals(0xff006400.toInt(), table.block?.foregroundColorArgb)
        assertEquals(0xff000080.toInt(), table.block?.backgroundColorArgb)
        table.rows.single().cells.forEach { cell ->
            assertEquals(0xffffff00.toInt(), cell.block?.foregroundColorArgb)
            assertEquals(0xff008080.toInt(), cell.block?.backgroundColorArgb)
        }
    }

    private fun parse(compress: Boolean): Pair<com.example.frogreader.data.model.BookContent, File> {
        val file = tempFolder.newFile("book.mobi")
        MobiBuilder.buildMobi6(
            target = file,
            html = fixtureHtml(),
            compress = compress,
            exth = listOf(
                Exth.AUTHOR to "Тест Автор".toByteArray(),
                Exth.UPDATED_TITLE to "Книга-испытание".toByteArray(),
                Exth.LANGUAGE to "ru".toByteArray(),
                Exth.COVER_OFFSET to byteArrayOf(0, 0, 0, 0),
            ),
            images = listOf(MobiBuilder.fakePng(7)),
        )
        val imagesDir = tempFolder.newFolder()
        return MobiParser.parseContent(file, imagesDir) to file
    }

    @Test
    fun `chapters split on pagebreaks with heading titles`() {
        val (content, _) = parse(compress = true)
        assertEquals(3, content.chapters.size)
        assertEquals("Глава первая", content.chapters[0].title)
        assertEquals("Глава вторая", content.chapters[1].title)
        assertTrue(
            content.chapters[2].elements.filterIsInstance<ContentElement.Paragraph>()
                .any { it.text.text.startsWith("Текст примечания") },
        )
    }

    @Test
    fun `filepos link becomes a footnote with extracted text`() {
        val (content, _) = parse(compress = true)
        val note = content.notes.entries.single()
        assertTrue(note.key.startsWith("#filepos"))
        assertTrue(note.value.text.startsWith("Текст примечания"))

        val paragraph = content.chapters[0].elements
            .filterIsInstance<ContentElement.Paragraph>().first()
        val annotation = paragraph.text
            .getStringAnnotations(FOOTNOTE_TAG, 0, paragraph.text.length)
            .single()
        assertEquals(note.key, annotation.item)
        assertEquals("[1]", paragraph.text.text.substring(annotation.start, annotation.end))
    }

    @Test
    fun `MOBI6 note keeps all rich blocks and stops at next filepos note`() {
        val firstPlaceholder = "1111111111"
        val secondPlaceholder = "2222222222"
        val longText = "Long MOBI note text ".repeat(50)
        var html = """
            <html><body>
              <p>Main<a filepos="$firstPlaceholder">[1]</a> and
                <a filepos="$secondPlaceholder">[2]</a>.</p>
              <mbp:pagebreak/>
              <aside class="footnote" id="source1">
                <h4>Rich MOBI note</h4>
                <p style="text-align:center;font-size:120%">$longText</p><p>Second.</p><p id="internal-anchor">Third.</p><p>Fourth.</p><p>Fifth.</p>
                <blockquote><p>Quoted.</p></blockquote>
                <table><tr><th>Key</th><th>Value</th></tr><tr><td>A</td><td>B</td></tr></table>
                <img recindex="00001" alt="MOBI diagram"/>
              </aside>
              <aside class="footnote" id="source2"><p>Second note boundary.</p></aside>
            </body></html>
        """.trimIndent()
        fun byteOffset(needle: String): Int = html.substring(0, html.indexOf(needle))
            .toByteArray(Charsets.UTF_8).size
        val firstOffset = byteOffset("<aside class=\"footnote\" id=\"source1\">")
        val secondOffset = byteOffset("<aside class=\"footnote\" id=\"source2\">")
        html = html
            .replace(firstPlaceholder, firstOffset.toString().padStart(10, '0'))
            .replace(secondPlaceholder, secondOffset.toString().padStart(10, '0'))

        val file = tempFolder.newFile("rich.mobi")
        MobiBuilder.buildMobi6(
            target = file,
            html = html,
            compress = true,
            images = listOf(MobiBuilder.fakePng(19)),
        )
        val content = MobiParser.parseContent(file, tempFolder.newFolder())
        val note = content.notes.values.first { it.text.contains("Rich MOBI note") }

        assertTrue(note.text.length > 700)
        assertTrue(note.elements.first() is ContentElement.Heading)
        assertTrue(note.elements.count { it is ContentElement.Paragraph } >= 6)
        assertTrue(note.elements.any { it is ContentElement.Table })
        val styled = note.elements.filterIsInstance<ContentElement.Paragraph>()
            .first { it.text.text.startsWith("Long MOBI") }
        assertEquals(BlockAlign.CENTER, styled.block?.align)
        assertEquals(1.2f, styled.block?.fontScale ?: 0f, 0.001f)
        val image = note.elements.filterIsInstance<ContentElement.Image>().single()
        assertTrue(File(image.path).isFile)
        assertEquals("MOBI diagram", image.altText)
        assertTrue(!note.text.contains("Second note boundary."))
        assertTrue(content.notes.values.any { it.text == "Second note boundary." })
    }

    @Test
    fun `recindex image is extracted to disk`() {
        val (content, _) = parse(compress = true)
        val image = content.chapters[0].elements
            .filterIsInstance<ContentElement.Image>().single()
        val bytes = File(image.path).readBytes()
        assertArrayEquals(MobiBuilder.fakePng(7), bytes)
    }

    @Test
    fun `language comes from exth`() {
        val (content, _) = parse(compress = true)
        assertEquals("ru", content.language)
    }

    @Test
    fun `uncompressed and compressed variants agree`() {
        val (compressed, _) = parse(compress = true)
        val fileU = tempFolder.newFile("plain.mobi")
        MobiBuilder.buildMobi6(fileU, fixtureHtml(), compress = false)
        val uncompressed = MobiParser.parseContent(fileU, tempFolder.newFolder())

        fun texts(content: com.example.frogreader.data.model.BookContent) =
            content.chapters.flatMap { ch ->
                ch.elements.filterIsInstance<ContentElement.Paragraph>().map { it.text.text }
            }
        assertEquals(texts(uncompressed), texts(compressed))
    }

    @Test
    fun `trailing entries do not leak into the text`() {
        val file = tempFolder.newFile("trailed.mobi")
        MobiBuilder.buildMobi6(
            target = file,
            html = fixtureHtml(),
            compress = true,
            trailingPayloads = listOf(byteArrayOf(9, 9, 9), byteArrayOf(1)),
        )
        val content = MobiParser.parseContent(file, tempFolder.newFolder())
        assertEquals(3, content.chapters.size)
        assertTrue(
            content.chapters[1].elements.filterIsInstance<ContentElement.Paragraph>()
                .any { it.text.text.startsWith("Текст второй главы") },
        )
    }

    @Test
    fun `cp1252 encoded book decodes correctly`() {
        val file = tempFolder.newFile("cp1252.mobi")
        MobiBuilder.buildMobi6(
            target = file,
            html = "<html><body><h1>Café</h1><p>Déjà vu — naïve résumé.</p></body></html>",
            compress = true,
            encoding = 1252,
            fullName = "Cafe",
        )
        val content = MobiParser.parseContent(file, tempFolder.newFolder())
        val paragraph = content.chapters.single().elements
            .filterIsInstance<ContentElement.Paragraph>().single()
        assertEquals("Déjà vu — naïve résumé.", paragraph.text.text)
    }

    @Test
    fun `metadata title author cover from exth`() {
        val (_, file) = parse(compress = true)
        val metadata = MobiParser.parseMetadata(file)
        assertEquals("Книга-испытание", metadata.title)
        assertEquals("Тест Автор", metadata.author)
        assertNotNull(metadata.coverBytes)
        assertArrayEquals(MobiBuilder.fakePng(7), metadata.coverBytes)
    }

    @Test
    fun `extended exth metadata flows into book metadata`() {
        val file = tempFolder.newFile("richmeta.mobi")
        MobiBuilder.buildMobi6(
            target = file,
            html = "<html><body><p>Текст книги.</p></body></html>",
            exth = listOf(
                Exth.UPDATED_TITLE to "Богатая книга".toByteArray(),
                Exth.AUTHOR to "Первый Автор".toByteArray(),
                Exth.AUTHOR to "Второй Автор".toByteArray(),
                Exth.PUBLISHER to "Издатель АСТ".toByteArray(),
                Exth.DESCRIPTION to "<p>Аннотация <b>книги</b>.</p>".toByteArray(),
                Exth.ISBN to "9785170304111".toByteArray(),
                Exth.SUBJECT to "Фантастика; Приключения".toByteArray(),
                Exth.SUBJECT to "Классика".toByteArray(),
                Exth.PUBLISH_DATE to "2005-11-02".toByteArray(),
                Exth.LANGUAGE to "ru".toByteArray(),
            ),
        )
        val metadata = MobiParser.parseMetadata(file)

        assertEquals("Богатая книга", metadata.title)
        assertEquals(listOf("Первый Автор", "Второй Автор"), metadata.authors)
        assertEquals("Первый Автор", metadata.author)
        assertEquals("Издатель АСТ", metadata.publisher)
        assertEquals("Аннотация книги.", metadata.description)
        assertEquals("9785170304111", metadata.isbn)
        assertEquals(listOf("Фантастика", "Приключения", "Классика"), metadata.genres)
        assertEquals("2005", metadata.year)
        assertEquals("ru", metadata.language)
    }

    @Test
    fun `multi-record book with long text survives record boundaries`() {
        val paragraphs = (1..80).joinToString("") {
            "<p>Абзац номер $it, в котором достаточно текста, чтобы книга заняла несколько записей по четыре килобайта каждая.</p>"
        }
        val file = tempFolder.newFile("long.mobi")
        MobiBuilder.buildMobi6(
            target = file,
            html = "<html><body><h1>Одна глава</h1>$paragraphs</body></html>",
            compress = true,
        )
        val content = MobiParser.parseContent(file, tempFolder.newFolder())
        val texts = content.chapters.flatMap { ch ->
            ch.elements.filterIsInstance<ContentElement.Paragraph>().map { it.text.text }
        }
        assertEquals(80, texts.size)
        assertTrue(texts[40].startsWith("Абзац номер 41"))
        assertEquals("ru", content.language) // Cyrillic heuristic fallback
    }

    @Test
    fun `mobi stylesheet and mobi media apply after pagebreak splitting`() {
        val file = tempFolder.newFile("styled.mobi")
        MobiBuilder.buildMobi6(
            target = file,
            html = """
                <html><head><style>
                  .choice { text-align: left; }
                  @media amzn-kf8 { .choice { text-align: center; } }
                  @media amzn-mobi { .choice { text-align: right; } }
                  .hidden { display: none; }
                </style></head><body>
                <h1>Первая</h1><p class="choice">Первая версия.</p>
                <mbp:pagebreak/>
                <h1>Вторая</h1><p class="choice">Вторая версия.</p>
                <p style="text-align: center">Inline style.</p>
                <p class="hidden">Не показывать.</p>
                </body></html>
            """.trimIndent(),
        )
        val content = MobiParser.parseContent(file, tempFolder.newFolder())
        val paragraphs = content.chapters.flatMap { it.elements }
            .filterIsInstance<ContentElement.Paragraph>()

        assertEquals(
            BlockAlign.RIGHT,
            paragraphs.single { it.text.text == "Вторая версия." }.block?.align,
        )
        assertEquals(
            BlockAlign.CENTER,
            paragraphs.single { it.text.text == "Inline style." }.block?.align,
        )
        assertTrue(paragraphs.none { it.text.text == "Не показывать." })
    }

    @Test
    fun `legacy align attribute works without a stylesheet`() {
        val file = tempFolder.newFile("align.mobi")
        MobiBuilder.buildMobi6(
            file,
            """<html><body><center><p>Через center.</p></center><div align="right"><p>Вправо.</p></div></body></html>""",
        )
        val paragraphs = MobiParser.parseContent(file, tempFolder.newFolder())
            .chapters.single().elements.filterIsInstance<ContentElement.Paragraph>()
        assertEquals(BlockAlign.CENTER, paragraphs[0].block?.align)
        assertEquals(BlockAlign.RIGHT, paragraphs[1].block?.align)
    }

    @Test
    fun `ordinary filepos cross reference navigates instead of opening a note`() {
        val placeholder = "0000000000"
        var html = """
            <html><body><p>См. <a filepos=$placeholder>вторую главу</a>.</p>
            <mbp:pagebreak/><h1>Вторая глава</h1><p>Цель перехода.</p></body></html>
        """.trimIndent()
        val position = html.toByteArray().size -
            html.substringAfter("<h1>Вторая глава").let {
                ("<h1>Вторая глава$it").toByteArray().size
            }
        html = html.replace(placeholder, position.toString().padStart(placeholder.length, '0'))
        val file = tempFolder.newFile("crossref.mobi")
        MobiBuilder.buildMobi6(file, html)

        val content = MobiParser.parseContent(file, tempFolder.newFolder())
        val paragraph = content.chapters.first().elements
            .filterIsInstance<ContentElement.Paragraph>().single()
        val link = paragraph.text.getStringAnnotations(LINK_TAG, 0, paragraph.text.length).single()
        assertTrue(content.notes.isEmpty())
        assertEquals(1 to 0, content.linkTargets[link.item])
    }

    @Test
    fun `high resolution recindex wins over the normal resource`() {
        val low = MobiBuilder.fakePng(10)
        val high = MobiBuilder.fakePng(90)
        val file = tempFolder.newFile("hires.mobi")
        MobiBuilder.buildMobi6(
            file,
            """<html><body><img recindex="1" hirecindex="2" width="50%" height="32"/></body></html>""",
            images = listOf(low, high),
        )
        val image = MobiParser.parseContent(file, tempFolder.newFolder())
            .chapters.single().elements.filterIsInstance<ContentElement.Image>().single()
        assertArrayEquals(high, File(image.path).readBytes())
        assertEquals(0.5f, image.widthFrac ?: 0f, 0.001f)
        assertEquals(2f, image.heightEm ?: 0f, 0.001f)
    }

    @Test
    fun `legacy font size face big and small keep their inline typography`() {
        val file = tempFolder.newFile("font-tags.mobi")
        MobiBuilder.buildMobi6(
            file,
            """
                <html><body><p>Base <font size="5" face="Courier New">large code</font>
                <big>bigger</big> <small>small</small>.</p></body></html>
            """.trimIndent(),
        )
        val text = MobiParser.parseContent(file, tempFolder.newFolder())
            .chapters.single().elements.filterIsInstance<ContentElement.Paragraph>().single().text

        val largeCode = text.spanStyles.single {
            text.text.substring(it.start, it.end) == "large code"
        }.item
        assertEquals(1.5f, largeCode.fontSize.value, 0.001f)
        val family = text.getStringAnnotations(INLINE_FONT_FAMILY_TAG, 0, text.length).single {
            text.text.substring(it.start, it.end) == "large code"
        }
        assertEquals("monospace", family.item)
        val style = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 20.sp)
        val publisher = readerTypographyPlan(text, style, Density(2f), true)
        assertEquals(FontFamily.Monospace, publisher.text.spanStyles.last {
            family.start in it.start until it.end && it.item.fontFamily != null
        }.item.fontFamily)
        val reader = readerTypographyPlan(text, style, Density(2f), false)
        assertTrue(reader.text.spanStyles.none { it.item.fontFamily != null })
        assertEquals(FontFamily.SansSerif, reader.style.fontFamily)
        assertEquals(
            1.2f,
            text.spanStyles.single { text.text.substring(it.start, it.end) == "bigger" }
                .item.fontSize.value,
            0.001f,
        )
        assertEquals(
            0.85f,
            text.spanStyles.single { text.text.substring(it.start, it.end) == "small" }
                .item.fontSize.value,
            0.001f,
        )
    }

    @Test(timeout = 30_000)
    fun `styles that never end are read once`() {
        for (piece in listOf("<style>", "<style ", "@media ")) {
            val file = tempFolder.newFile("style-${piece.hashCode()}.mobi")
            val repeated = piece.repeat(300_000)
            val html = if (piece.startsWith("@")) "<style>$repeated</style><p>Text</p>" else "<p>Text</p>$repeated"
            MobiBuilder.buildMobi6(target = file, html = "<html><body>$html</body></html>", compress = false)
            MobiParser.parseContent(file, tempFolder.newFolder())
        }
    }

    @Test
    fun `style blocks are found like before`() {
        val text = "<STYLE type='a'>p{}</Style><styles>no</styles><style>b{}</style><style>open"
        assertEquals(listOf(" type='a'" to "p{}", "" to "b{}"), MobiParser.styleBlocks(text).map { it.first to text.substring(it.second) })
    }
}
