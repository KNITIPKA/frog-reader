package com.example.frogreader.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.MARKDOWN_ABBR_TAG
import com.example.frogreader.data.model.MARKDOWN_HIGHLIGHT_TAG
import com.example.frogreader.data.model.MARKDOWN_KBD_TAG
import com.example.frogreader.data.model.MARKDOWN_METER_TAG
import com.example.frogreader.data.model.MARKDOWN_SYNTAX_TAG
import com.example.frogreader.data.model.MARKDOWN_TAG_PILL_TAG
import com.example.frogreader.data.model.MARKDOWN_TASK_TAG
import com.example.frogreader.data.model.MARKDOWN_UNRESOLVED_LINK_TAG
import com.example.frogreader.data.model.MarkdownBoxKind
import com.example.frogreader.data.model.MarkdownBoxMeta
import com.example.frogreader.data.model.MarkdownPropertyEntry
import com.example.frogreader.data.model.PublisherBoxSpan
import com.example.frogreader.ui.reader.FootnoteHandler
import com.example.frogreader.ui.reader.MarkdownTaskState
import com.example.frogreader.ui.reader.applyMarkdownInlineStyles
import com.example.frogreader.ui.reader.hasAnyReaderInlineTag
import com.example.frogreader.ui.reader.isWebEmbedUrl
import com.example.frogreader.ui.reader.markdownEmbedKindLabel
import com.example.frogreader.ui.reader.parseMarkdownMeterRatio
import com.example.frogreader.ui.reader.parseMarkdownTaskState
import com.example.frogreader.ui.reader.planPublisherChapter
import com.example.frogreader.ui.reader.readerAtomicRanges
import com.example.frogreader.ui.reader.readerColors
import com.example.frogreader.ui.reader.readableReaderForeground
import com.example.frogreader.ui.reader.withFootnoteLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownInlineUiTest {

    @Test
    fun `applyMarkdownInlineStyles returns source unchanged when no markdown annotations exist`() {
        val plain = AnnotatedString("Ordinary book paragraph without markdown marks.")
        val styled = applyMarkdownInlineStyles(plain, readerColors(AppTheme.WHITE))
        assertSame(plain, styled)
    }

    @Test
    fun `applyMarkdownInlineStyles resolves all six semantic span styles dynamically per theme`() {
        val source = AnnotatedString.Builder().apply {
            val hlStart = length
            append("important")
            addStringAnnotation(MARKDOWN_HIGHLIGHT_TAG, "red", hlStart, length)
            append(" ")
            val kwStart = length
            append("fun")
            addStringAnnotation(MARKDOWN_SYNTAX_TAG, "kw", kwStart, length)
            append(" ")
            val tagStart = length
            append("#frog-parity")
            addStringAnnotation(MARKDOWN_TAG_PILL_TAG, "frog-parity", tagStart, length)
            append(" ")
            val kbdStart = length
            append("Ctrl+K")
            addStringAnnotation(MARKDOWN_KBD_TAG, "", kbdStart, length)
            append(" ")
            val abbrStart = length
            append("OFM")
            addStringAnnotation(MARKDOWN_ABBR_TAG, "Obsidian Flavored Markdown", abbrStart, length)
            append(" ")
            val linkStart = length
            append("Companion Note")
            addStringAnnotation(MARKDOWN_UNRESOLVED_LINK_TAG, "Companion Note", linkStart, length)
        }.toAnnotatedString()

        val lightColors = readerColors(AppTheme.WHITE)
        val darkColors = readerColors(AppTheme.OLED)
        val lightStyled = applyMarkdownInlineStyles(source, lightColors)
        val darkStyled = applyMarkdownInlineStyles(source, darkColors)

        assertEquals(source.text, lightStyled.text)
        assertTrue(lightStyled.spanStyles.any {
            it.item.background == lightColors.markdownHighlight("red") &&
                lightStyled.text.substring(it.start, it.end) == "important"
        })
        assertTrue(lightStyled.spanStyles.any {
            it.item.color == lightColors.markdownSyntaxColor("kw") &&
                lightStyled.text.substring(it.start, it.end) == "fun"
        })
        assertTrue(lightStyled.spanStyles.any {
            it.item.color == readableReaderForeground(lightColors.accent, lightColors.background) &&
                it.item.fontWeight == FontWeight.Medium &&
                it.item.textDecoration == TextDecoration.Underline &&
                it.item.background == Color.Unspecified &&
                lightStyled.text.substring(it.start, it.end) == "#frog-parity"
        })
        assertTrue(lightStyled.spanStyles.any {
            it.item.color == lightColors.kbdText &&
                it.item.fontFamily == FontFamily.Monospace &&
                lightStyled.text.substring(it.start, it.end) == "Ctrl+K"
        })
        assertTrue(lightStyled.spanStyles.any {
            it.item.textDecoration == TextDecoration.Underline &&
                lightStyled.text.substring(it.start, it.end) == "OFM"
        })
        assertTrue(lightStyled.spanStyles.any {
            it.item.color == lightColors.unresolvedLinkText &&
                it.item.textDecoration == TextDecoration.Underline &&
                lightStyled.text.substring(it.start, it.end) == "Companion Note"
        })

        // Switching themes recolors dynamically without reparsing the source.
        val lightHl = lightStyled.spanStyles.first { lightStyled.text.substring(it.start, it.end) == "important" }.item.background
        val darkHl = darkStyled.spanStyles.first { darkStyled.text.substring(it.start, it.end) == "important" }.item.background
        assertNotEquals(lightHl, darkHl)
        assertEquals(darkColors.markdownHighlight("red"), darkHl)
    }

    @Test
    fun `parseMarkdownTaskState maps all Obsidian checkbox variants`() {
        assertEquals(MarkdownTaskState.UNCHECKED, parseMarkdownTaskState(" "))
        assertEquals(MarkdownTaskState.UNCHECKED, parseMarkdownTaskState(""))
        assertEquals(MarkdownTaskState.UNCHECKED, parseMarkdownTaskState(null))
        assertEquals(MarkdownTaskState.CHECKED, parseMarkdownTaskState("x"))
        assertEquals(MarkdownTaskState.CHECKED, parseMarkdownTaskState("X"))
        assertEquals(MarkdownTaskState.CANCELLED, parseMarkdownTaskState("-"))
        assertEquals(MarkdownTaskState.QUESTION, parseMarkdownTaskState("?"))
        assertEquals(MarkdownTaskState.IN_PROGRESS, parseMarkdownTaskState("/"))
        assertEquals(MarkdownTaskState.IMPORTANT, parseMarkdownTaskState("!"))
        assertEquals(MarkdownTaskState.OTHER, parseMarkdownTaskState(">"))
    }

    @Test
    fun `parseMarkdownMeterRatio parses decimals fractions percentages and clamps safely`() {
        assertEquals(0.65f, parseMarkdownMeterRatio("0.65"), 0.0001f)
        assertEquals(0.75f, parseMarkdownMeterRatio("3/4"), 0.0001f)
        assertEquals(0.4f, parseMarkdownMeterRatio("40%"), 0.0001f)
        assertEquals(1f, parseMarkdownMeterRatio("1.5"), 0.0001f)
        assertEquals(0f, parseMarkdownMeterRatio("-0.2"), 0.0001f)
        assertEquals(0f, parseMarkdownMeterRatio("5/0"), 0.0001f)
        assertEquals(0f, parseMarkdownMeterRatio("invalid"), 0.0001f)
    }

    @Test
    fun `task and meter annotations register as inline tags and atomic ranges`() {
        val text = AnnotatedString.Builder().apply {
            append("\uFFFC Buy milk \uFFFC")
            addStringAnnotation(MARKDOWN_TASK_TAG, "x", 0, 1)
            addStringAnnotation(MARKDOWN_METER_TAG, "0.5", 11, 12)
        }.toAnnotatedString()

        assertTrue(hasAnyReaderInlineTag(text, publisherStyles = false))
        assertEquals(listOf(0 to 1, 11 to 12), readerAtomicRanges(text))
    }

    @Test
    fun `withFootnoteLinks routes tag, abbr, and unresolved link taps without breaking equality`() {
        val source = AnnotatedString.Builder().apply {
            append("Read #qa/md OFM Companion")
            addStringAnnotation(MARKDOWN_TAG_PILL_TAG, "qa/md", 5, 11)
            addStringAnnotation(MARKDOWN_ABBR_TAG, "Obsidian Flavored Markdown", 12, 15)
            addStringAnnotation(MARKDOWN_UNRESOLVED_LINK_TAG, "Companion Note", 16, 25)
        }.toAnnotatedString()

        var tappedTag: String? = null
        var tappedAbbr: String? = null
        var tappedUnresolved: String? = null
        val handler = FootnoteHandler(
            notes = emptyMap(),
            onNote = { _, _ -> },
            onMarkdownTag = { tappedTag = it },
            onMarkdownAbbr = { tappedAbbr = it },
            onMarkdownUnresolvedLink = { tappedUnresolved = it },
        )

        val first = source.withFootnoteLinks(Color.Blue, handler)
        val second = source.withFootnoteLinks(Color.Blue, handler)
        assertEquals(first, second)

        val styled = applyMarkdownInlineStyles(first, readerColors(AppTheme.WHITE))
        assertEquals(source.text, styled.text)
        val links = styled.getLinkAnnotations(0, styled.length).map { it.item as LinkAnnotation.Clickable }
        assertEquals(3, links.size)
        links.forEach { it.linkInteractionListener!!.onClick(it) }

        assertEquals("qa/md", tappedTag)
        assertEquals("Obsidian Flavored Markdown", tappedAbbr)
        assertEquals("Companion Note", tappedUnresolved)
    }

    @Test
    fun `planPublisherChapter preserves MarkdownBoxMeta on ReaderPublisherBox`() {
        val propsMeta = MarkdownBoxMeta(
            kind = MarkdownBoxKind.PROPERTIES,
            collapsible = true,
            defaultFolded = false,
            properties = listOf(
                MarkdownPropertyEntry("title", "Parity Spec", "text"),
                MarkdownPropertyEntry("tags", "frog, qa/md", "tags"),
            ),
        )
        val embedMeta = MarkdownBoxMeta(
            kind = MarkdownBoxKind.EMBED_CARD,
            embedKind = "web",
            embedTarget = "https://obsidian.md",
        )
        val plan = planPublisherChapter(
            elements = listOf(
                ContentElement.Paragraph(AnnotatedString("title: Parity Spec")),
                ContentElement.Paragraph(AnnotatedString("https://obsidian.md")),
            ),
            spans = listOf(
                PublisherBoxSpan(id = "props", startElement = 0, endElementExclusive = 1, boxMeta = propsMeta),
                PublisherBoxSpan(id = "embed", startElement = 1, endElementExclusive = 2, boxMeta = embedMeta),
            ),
        )

        assertEquals(propsMeta, plan.boxesByElement[0].single().boxMeta)
        assertEquals(embedMeta, plan.boxesByElement[1].single().boxMeta)
        assertTrue(isWebEmbedUrl("https://obsidian.md"))
        assertTrue(isWebEmbedUrl("HTTP://example.com"))
        assertFalse(isWebEmbedUrl("assets/sample.pdf"))
        assertFalse(isWebEmbedUrl("javascript:alert(1)"))
        assertEquals("PDF", markdownEmbedKindLabel("pdf"))
        assertEquals("Web", markdownEmbedKindLabel("web"))
        assertEquals("Attachment", markdownEmbedKindLabel(null))
    }
}
