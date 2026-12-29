package com.example.frogreader.ui.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.MultiParagraph
import androidx.compose.ui.text.TextLayoutInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.Chapter
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.BlockStyle
import com.example.frogreader.data.model.MarkdownBoxKind
import com.example.frogreader.data.model.MarkdownBoxMeta
import com.example.frogreader.data.model.MarkdownPropertyEntry
import com.example.frogreader.data.model.PublisherBoxSpan
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.stubbing.Answer
import kotlin.math.ceil
import kotlin.math.max

class CollapsiblePaginationTest {

    private val density = Density(density = 2f, fontScale = 1f)

    @Test
    fun `callout body shares the title column and preserves authored indentation`() {
        val chapter = Chapter(
            title = null,
            elements = List(3) { ContentElement.Paragraph(AnnotatedString("Callout text")) },
            publisherBoxes = listOf(
                PublisherBoxSpan("outer", startElement = 0, endElementExclusive = 3,
                    boxMeta = MarkdownBoxMeta(kind = MarkdownBoxKind.CALLOUT)),
                PublisherBoxSpan("inner", parentId = "outer", startElement = 1, endElementExclusive = 3,
                    boxMeta = MarkdownBoxMeta(kind = MarkdownBoxKind.CALLOUT)),
            ),
        )
        val frames = ReaderChapterItems(listOf(chapter))[2].publisherBoxes.markdownSemanticFrameBoxes()
        with(Density(2.63f, 1.3f)) {
            val titleStart = 10.dp.roundToPx() + 14.dp.roundToPx() + 18.dp.roundToPx() + 8.dp.roundToPx()
            val insets = markdownFrameContentInsets(frames)
            assertEquals(titleStart, insets.first)
            assertEquals("a right-to-left note is the same one mirrored", insets.second to insets.first,
                markdownFrameContentInsets(frames, "ar"))
            val geometry = PublisherBoxGeometry.empty(360).withMarkdownFrameInsets(insets, 360)
            assertEquals(titleStart, geometry.contentLeftPx)
            assertEquals(360 - titleStart - insets.second, geometry.contentWidthPx)
        }
        val paragraph = chapter.elements[2] as ContentElement.Paragraph
        val style = TextStyle(textIndent = TextIndent(firstLine = 24.sp))
        assertEquals(TextIndent.None, style.withMarkdownCalloutBodyIndent(paragraph, frames).textIndent)
        assertEquals(style, style.withMarkdownCalloutBodyIndent(paragraph, emptyList()))
        val authored = paragraph.copy(block = BlockStyle(firstLineIndent = true))
        assertEquals(style, style.withMarkdownCalloutBodyIndent(authored, frames))
    }

    @Test
    fun `code scrollbar fits in the body padding available on every page fragment`() {
        with(Density(2.63f)) {
            val trackTop = MARKDOWN_CODE_SCROLLBAR_GAP_DP.toPx()
            val trackBottom = trackTop + MARKDOWN_CODE_SCROLLBAR_HEIGHT_DP.toPx()
            assertTrue(trackTop > 0f)
            assertTrue(trackBottom < MARKDOWN_CODE_BODY_PADDING_DP.roundToPx())
        }
    }

    @Test
    fun `isMarkdownBoxCollapsed resolves default-folded, default-expanded, non-collapsible, and toggled states`() {
        val foldedDefault = MarkdownBoxMeta(
            kind = MarkdownBoxKind.CALLOUT,
            calloutType = "note",
            collapsible = true,
            defaultFolded = true,
        )
        val expandedDefault = MarkdownBoxMeta(
            kind = MarkdownBoxKind.CALLOUT,
            calloutType = "tip",
            collapsible = true,
            defaultFolded = false,
        )
        val nonCollapsible = MarkdownBoxMeta(
            kind = MarkdownBoxKind.CALLOUT,
            calloutType = "info",
            collapsible = false,
            defaultFolded = true,
        )
        val detailsFolded = MarkdownBoxMeta(
            kind = MarkdownBoxKind.DETAILS,
            collapsible = true,
            defaultFolded = true,
        )

        assertFalse(isMarkdownBoxCollapsed("missing", null, emptySet()))
        assertFalse(isMarkdownBoxCollapsed("missing", null, setOf("missing")))

        // Non-collapsible boxes never collapse regardless of defaultFolded or toggle set.
        assertFalse(isMarkdownBoxCollapsed("static", nonCollapsible, emptySet()))
        assertFalse(isMarkdownBoxCollapsed("static", nonCollapsible, setOf("static")))

        // Default-folded (`-`) collapses initially, expands when toggled.
        assertTrue(isMarkdownBoxCollapsed("c-fold", foldedDefault, emptySet()))
        assertFalse(isMarkdownBoxCollapsed("c-fold", foldedDefault, setOf("c-fold")))

        // Default-expanded (`+`) starts open, collapses when toggled.
        assertFalse(isMarkdownBoxCollapsed("c-open", expandedDefault, emptySet()))
        assertTrue(isMarkdownBoxCollapsed("c-open", expandedDefault, setOf("c-open")))

        // `<details>` behaves identically.
        assertTrue(isMarkdownBoxCollapsed("d-1", detailsFolded, emptySet()))
        assertFalse(isMarkdownBoxCollapsed("d-1", detailsFolded, setOf("d-1")))
    }

    @Test
    fun `collapsed callout omits body while preserving identical trailing itemIndex`() = runTest {
        val chapter = Chapter(
            title = "Callout Chapter",
            elements = listOf(
                paragraph("Intro paragraph before callout."),
                paragraph("Folded Callout Header"),
                paragraph("Callout body paragraph one with enough text to render."),
                paragraph("Callout body paragraph two with more details."),
                paragraph("Trailing paragraph after callout."),
            ),
            publisherBoxes = listOf(
                PublisherBoxSpan(
                    id = "callout-1",
                    startElement = 1,
                    endElementExclusive = 4,
                    boxMeta = MarkdownBoxMeta(
                        kind = MarkdownBoxKind.CALLOUT,
                        calloutType = "warning",
                        title = AnnotatedString("Folded Callout Header"),
                        collapsible = true,
                        defaultFolded = true,
                    ),
                ),
            ),
        )
        val items = ReaderChapterItems(listOf(chapter))
        val measurer = fakeTextMeasurer()

        // Default collapsed state: body indices {2, 3} hidden; header index 1 visible with collapsedBoxId.
        assertEquals(
            setOf(2, 3),
            computeHiddenMarkdownElementIndices(chapter, emptySet(), showMarkdownProperties = true),
        )
        for (i in items.indices) {
            assertEquals(
                i in setOf(2, 3),
                isItemHiddenByMarkdownFold(items[i], emptySet(), showMarkdownProperties = true),
            )
        }

        val collapsedPages = paginateBook(
            items = items,
            measurer = measurer,
            spec = spec(toggledCollapsibleIds = emptySet()),
        )
        val collapsedParts = collapsedPages.flatMap { it.parts }
        assertEquals(listOf(0, 1, 4), collapsedParts.map { it.itemIndex })
        assertNull(collapsedParts[0].collapsedBoxId)
        assertEquals("callout-1", collapsedParts[1].collapsedBoxId)
        assertNull(collapsedParts[2].collapsedBoxId)

        // Expanded via toggle: all elements visible, trailing item keeps exact itemIndex == 4.
        val toggled = setOf("callout-1")
        assertEquals(
            emptySet<Int>(),
            computeHiddenMarkdownElementIndices(chapter, toggled, showMarkdownProperties = true),
        )
        val expandedPages = paginateBook(
            items = items,
            measurer = measurer,
            spec = spec(toggledCollapsibleIds = toggled),
        )
        val expandedParts = expandedPages.flatMap { it.parts }
        assertEquals(listOf(0, 1, 2, 3, 4), expandedParts.map { it.itemIndex })
        assertTrue(expandedParts.all { it.collapsedBoxId == null })

        // Rehydrating cached parts restores collapsedBoxId deterministically.
        val stripped = collapsedPages.map { page ->
            BookPage(
                parts = page.parts.map { p ->
                    PagePart(
                        itemIndex = p.itemIndex,
                        element = p.element,
                        text = p.text,
                        charStart = p.charStart,
                        charEnd = p.charEnd,
                        publisherBoxes = p.publisherBoxes,
                        publisherStartsElement = p.publisherStartsElement,
                        publisherEndsElement = p.publisherEndsElement,
                    )
                },
                firstItemIndex = page.firstItemIndex,
                firstCharOffset = page.firstCharOffset,
            )
        }
        val rehydrated = rehydrateCollapsedBoxIds(stripped, emptySet())
        assertEquals("callout-1", rehydrated.flatMap { it.parts }[1].collapsedBoxId)
    }

    @Test
    fun `three-level nested callouts hide descendants correctly at every fold depth`() = runTest {
        val chapter = Chapter(
            title = "Nested Callouts",
            elements = listOf(
                paragraph("Outer header"),       // 0
                paragraph("Outer body"),         // 1
                paragraph("Middle header"),      // 2
                paragraph("Middle body"),        // 3
                paragraph("Inner header"),       // 4
                paragraph("Inner body"),         // 5
                paragraph("Middle footer"),      // 6
                paragraph("Outer footer"),       // 7
                paragraph("After all callouts"), // 8
            ),
            publisherBoxes = listOf(
                PublisherBoxSpan(
                    id = "outer",
                    startElement = 0,
                    endElementExclusive = 8,
                    boxMeta = MarkdownBoxMeta(
                        kind = MarkdownBoxKind.CALLOUT,
                        calloutType = "note",
                        collapsible = true,
                        defaultFolded = true,
                    ),
                ),
                PublisherBoxSpan(
                    id = "middle",
                    parentId = "outer",
                    startElement = 2,
                    endElementExclusive = 7,
                    boxMeta = MarkdownBoxMeta(
                        kind = MarkdownBoxKind.CALLOUT,
                        calloutType = "info",
                        collapsible = true,
                        defaultFolded = true,
                    ),
                ),
                PublisherBoxSpan(
                    id = "inner",
                    parentId = "middle",
                    startElement = 4,
                    endElementExclusive = 6,
                    boxMeta = MarkdownBoxMeta(
                        kind = MarkdownBoxKind.DETAILS,
                        collapsible = true,
                        defaultFolded = true,
                    ),
                ),
            ),
        )
        val items = ReaderChapterItems(listOf(chapter))
        val measurer = fakeTextMeasurer()

        // 1) Outer folded: hides 1..7, leaves only outer header (0) and trailing paragraph (8).
        assertEquals(
            setOf(1, 2, 3, 4, 5, 6, 7),
            computeHiddenMarkdownElementIndices(chapter, emptySet(), showMarkdownProperties = true),
        )
        val outerFoldedParts = paginateBook(items, measurer, spec(toggledCollapsibleIds = emptySet()))
            .flatMap { it.parts }
        assertEquals(listOf(0, 8), outerFoldedParts.map { it.itemIndex })
        assertEquals("outer", outerFoldedParts[0].collapsedBoxId)

        // 2) Outer expanded, middle folded: hides 3..6, leaves 0, 1, 2 (middle collapsed), 7, 8.
        val outerOpen = setOf("outer")
        assertEquals(
            setOf(3, 4, 5, 6),
            computeHiddenMarkdownElementIndices(chapter, outerOpen, showMarkdownProperties = true),
        )
        val middleFoldedParts = paginateBook(items, measurer, spec(toggledCollapsibleIds = outerOpen))
            .flatMap { it.parts }
        assertEquals(listOf(0, 1, 2, 7, 8), middleFoldedParts.map { it.itemIndex })
        assertEquals("middle", middleFoldedParts.first { it.itemIndex == 2 }.collapsedBoxId)
        assertNull(middleFoldedParts.first { it.itemIndex == 0 }.collapsedBoxId)

        // 3) Outer + middle expanded, inner folded: hides only 5, leaves 0, 1, 2, 3, 4 (inner collapsed), 6, 7, 8.
        val outerAndMiddleOpen = setOf("outer", "middle")
        assertEquals(
            setOf(5),
            computeHiddenMarkdownElementIndices(chapter, outerAndMiddleOpen, showMarkdownProperties = true),
        )
        val innerFoldedParts = paginateBook(items, measurer, spec(toggledCollapsibleIds = outerAndMiddleOpen))
            .flatMap { it.parts }
        assertEquals(listOf(0, 1, 2, 3, 4, 6, 7, 8), innerFoldedParts.map { it.itemIndex })
        assertEquals("inner", innerFoldedParts.first { it.itemIndex == 4 }.collapsedBoxId)

        // 4) All expanded: every element 0..8 present, no collapsedBoxId.
        val allOpen = setOf("outer", "middle", "inner")
        assertEquals(
            emptySet<Int>(),
            computeHiddenMarkdownElementIndices(chapter, allOpen, showMarkdownProperties = true),
        )
        val allOpenParts = paginateBook(items, measurer, spec(toggledCollapsibleIds = allOpen))
            .flatMap { it.parts }
        assertEquals((0..8).toList(), allOpenParts.map { it.itemIndex })
        assertTrue(allOpenParts.all { it.collapsedBoxId == null })

        // Scroll-mode helper agrees with chapter hidden index helper for every fold state.
        for (state in listOf(emptySet(), outerOpen, outerAndMiddleOpen, allOpen)) {
            val expectedHidden = computeHiddenMarkdownElementIndices(chapter, state, showMarkdownProperties = true)
            for (i in items.indices) {
                assertEquals(
                    "Mismatch for item $i under state $state",
                    i in expectedHidden,
                    isItemHiddenByMarkdownFold(items[i], state, showMarkdownProperties = true),
                )
            }
        }
    }

    @Test
    fun `properties box hides completely when disabled and PaginationSpec key changes deterministically`() = runTest {
        val propsMeta = MarkdownBoxMeta(
            kind = MarkdownBoxKind.PROPERTIES,
            title = AnnotatedString("Properties"),
            collapsible = true,
            defaultFolded = false,
            properties = listOf(
                MarkdownPropertyEntry("tags", "obsidian, parity", "tags"),
                MarkdownPropertyEntry("status", "active", "text"),
            ),
        )
        val chapter = Chapter(
            title = "Frontmatter Note",
            elements = listOf(
                paragraph("Properties"),
                paragraph("Body paragraph one."),
                paragraph("Body paragraph two."),
            ),
            publisherBoxes = listOf(
                PublisherBoxSpan(
                    id = "props-0",
                    startElement = 0,
                    endElementExclusive = 1,
                    boxMeta = propsMeta,
                ),
            ),
        )
        val items = ReaderChapterItems(listOf(chapter))
        val measurer = fakeTextMeasurer()

        // Hidden completely when showMarkdownProperties = false.
        assertEquals(
            setOf(0),
            computeHiddenMarkdownElementIndices(chapter, emptySet(), showMarkdownProperties = false),
        )
        assertTrue(isItemHiddenByMarkdownFold(items[0], emptySet(), showMarkdownProperties = false))
        assertFalse(isItemHiddenByMarkdownFold(items[1], emptySet(), showMarkdownProperties = false))

        val hiddenPages = paginateBook(
            items = items,
            measurer = measurer,
            spec = spec(settings = ReaderSettings(showMarkdownProperties = false)),
        )
        assertEquals(listOf(1, 2), hiddenPages.flatMap { it.parts }.map { it.itemIndex })

        // Visible when showMarkdownProperties = true.
        val visiblePages = paginateBook(
            items = items,
            measurer = measurer,
            spec = spec(settings = ReaderSettings(showMarkdownProperties = true)),
        )
        assertEquals(listOf(0, 1, 2), visiblePages.flatMap { it.parts }.map { it.itemIndex })

        // PaginationSpec.key determinism, canonical ordering, and engine version bump.
        assertEquals(36, LAYOUT_ENGINE_VERSION)
        val baseSpec = spec(toggledCollapsibleIds = emptySet(), showMarkdownProperties = true)
        val hiddenPropsSpec = spec(toggledCollapsibleIds = emptySet(), showMarkdownProperties = false)
        val settingsHiddenPropsSpec = spec(settings = ReaderSettings(showMarkdownProperties = false))
        val toggleOrderA = spec(toggledCollapsibleIds = linkedSetOf("box-b", "box-a"))
        val toggleOrderB = spec(toggledCollapsibleIds = linkedSetOf("box-a", "box-b"))
        val toggleSingle = spec(toggledCollapsibleIds = setOf("box-a"))

        assertTrue(baseSpec.key.startsWith("e$LAYOUT_ENGINE_VERSION |"))
        assertNotEquals(baseSpec.key, hiddenPropsSpec.key)
        assertEquals(hiddenPropsSpec.key, settingsHiddenPropsSpec.key)
        assertNotEquals(baseSpec.key, toggleSingle.key)
        assertNotEquals(toggleSingle.key, toggleOrderA.key)
        assertEquals(toggleOrderA.key, toggleOrderB.key)
    }

    @Test
    fun `code block, embed card, and properties height accounting avoids zero-height and page overflow`() = runTest {
        val propertiesEntries = List(6) { idx ->
            MarkdownPropertyEntry("key_$idx", "value_$idx", "text")
        }
        val chapter = Chapter(
            title = "Semantic Cards",
            elements = listOf(
                // Blank underlying text should still produce a non-zero card part via markdownBoxChrome!
                paragraph(""),
                paragraph("val x = 42\nprintln(x)"),
                paragraph(""),
                paragraph("Final prose paragraph after cards."),
            ),
            publisherBoxes = listOf(
                PublisherBoxSpan(
                    id = "props-big",
                    startElement = 0,
                    endElementExclusive = 1,
                    boxMeta = MarkdownBoxMeta(
                        kind = MarkdownBoxKind.PROPERTIES,
                        collapsible = true,
                        defaultFolded = false,
                        properties = propertiesEntries,
                    ),
                ),
                PublisherBoxSpan(
                    id = "code-1",
                    startElement = 1,
                    endElementExclusive = 2,
                    boxMeta = MarkdownBoxMeta(
                        kind = MarkdownBoxKind.CODE_BLOCK,
                        codeLanguage = "kotlin",
                        rawCopyText = "val x = 42\nprintln(x)",
                    ),
                ),
                PublisherBoxSpan(
                    id = "embed-1",
                    startElement = 2,
                    endElementExclusive = 3,
                    boxMeta = MarkdownBoxMeta(
                        kind = MarkdownBoxKind.EMBED_CARD,
                        embedKind = "web",
                        embedTarget = "https://obsidian.md",
                    ),
                ),
            ),
        )
        val items = ReaderChapterItems(listOf(chapter))
        val measurer = fakeTextMeasurer()

        // Verify chrome measurements are strictly positive for all semantic card kinds.
        val propsChrome = with(density) { markdownBoxChrome(items[0].publisherBoxes, emptySet()) }
        val propsCollapsedChrome = with(density) { markdownBoxChrome(items[0].publisherBoxes, setOf("props-big")) }
        val codeChrome = with(density) { markdownBoxChrome(items[1].publisherBoxes, emptySet()) }
        val embedChrome = with(density) { markdownBoxChrome(items[2].publisherBoxes, emptySet()) }
        assertTrue(propsChrome.minHeightPx > propsCollapsedChrome.minHeightPx)
        assertTrue(propsCollapsedChrome.minHeightPx > 0)
        assertTrue(codeChrome.topExtraPx > 0 && codeChrome.bottomExtraPx > 0 && codeChrome.minHeightPx > 0)
        assertTrue(embedChrome.minHeightPx > 0)

        // Tight viewport: expanded PROPERTIES (~295dp = 590px) exceeds a 500px page,
        // so it must not overflow silently with subsequent items packed underneath it.
        val tightPages = paginateBook(
            items = items,
            measurer = measurer,
            spec = spec(contentHeightPx = 500),
        )
        assertTrue("Expected multiple pages when cards exceed tight viewport", tightPages.size >= 2)
        val allPartIndices = tightPages.flatMap { it.parts }.map { it.itemIndex }
        assertEquals(listOf(0, 1, 2, 3), allPartIndices)
        // Oversized expanded properties card should get its own page with vertical scroll enabled.
        val propsPart = tightPages.first().parts.single()
        assertEquals(0, propsPart.itemIndex)
        assertTrue(propsPart.allowsVerticalScroll)

        // When PROPERTIES is collapsed (~54dp = 108px), it fits comfortably alongside the code block!
        val collapsedPropsPages = paginateBook(
            items = items,
            measurer = measurer,
            spec = spec(contentHeightPx = 500, toggledCollapsibleIds = setOf("props-big")),
        )
        assertTrue(collapsedPropsPages.first().parts.size >= 2)
        assertEquals("props-big", collapsedPropsPages.first().parts.first().collapsedBoxId)
        assertFalse(collapsedPropsPages.first().parts.first().allowsVerticalScroll)
    }

    @Test
    fun `anchored page resolution lands back on tapped callout header after toggle`() = runTest {
        val longProse = List(45) { "word$it" }.joinToString(" ")
        val chapter = Chapter(
            title = "Anchor Stability",
            elements = listOf(
                paragraph(longProse),           // 0
                paragraph(longProse),           // 1
                paragraph("Callout Header"),    // 2 (tapped anchor)
                paragraph(longProse),           // 3 (body)
                paragraph(longProse),           // 4 (body)
                paragraph("After callout"),     // 5
            ),
            publisherBoxes = listOf(
                PublisherBoxSpan(
                    id = "c-anchor",
                    startElement = 2,
                    endElementExclusive = 5,
                    boxMeta = MarkdownBoxMeta(
                        kind = MarkdownBoxKind.CALLOUT,
                        collapsible = true,
                        defaultFolded = true,
                    ),
                ),
            ),
        )
        val items = ReaderChapterItems(listOf(chapter))
        val measurer = fakeTextMeasurer()

        val collapsedPages = paginateBook(items, measurer, spec(contentHeightPx = 320, toggledCollapsibleIds = emptySet()))
        val expandedPages = paginateBook(items, measurer, spec(contentHeightPx = 320, toggledCollapsibleIds = setOf("c-anchor")))
        assertTrue(expandedPages.size > collapsedPages.size)

        val anchorLocation = ReaderReturnLocation.Main(flatItemIndex = 2, charOffset = 0)
        val collapsedPageIndex = ReaderNavigationPolicy.pageIndexForLocation(collapsedPages, anchorLocation)!!
        val expandedPageIndex = ReaderNavigationPolicy.pageIndexForLocation(expandedPages, anchorLocation)!!

        assertTrue(collapsedPages[collapsedPageIndex].parts.any { it.itemIndex == 2 && it.collapsedBoxId == "c-anchor" })
        assertTrue(expandedPages[expandedPageIndex].parts.any { it.itemIndex == 2 && it.collapsedBoxId == null })
    }

    private fun spec(
        contentWidthPx: Int = 600,
        contentHeightPx: Int = 1_200,
        settings: ReaderSettings = ReaderSettings(),
        toggledCollapsibleIds: Set<String> = emptySet(),
        showMarkdownProperties: Boolean = settings.showMarkdownProperties,
    ): PaginationSpec = PaginationSpec(
        contentWidthPx = contentWidthPx,
        contentHeightPx = contentHeightPx,
        density = density,
        settings = settings,
        fontSize = 18f,
        toggledCollapsibleIds = toggledCollapsibleIds,
        showMarkdownProperties = showMarkdownProperties,
    )

    private fun paragraph(text: String) = ContentElement.Paragraph(AnnotatedString(text))

    private fun fakeTextMeasurer(): TextMeasurer = mock(
        TextMeasurer::class.java,
        Answer { invocation ->
            val args = invocation.arguments
            val text = when (val first = args.firstOrNull()) {
                is AnnotatedString -> first.text
                is String -> first
                else -> ""
            }
            val style = args.getOrNull(1) as? TextStyle ?: TextStyle.Default
            val maxWidthPx = extractMaxWidthPx(args)
            buildFakeTextLayoutResult(text, style, maxWidthPx)
        },
    )

    private fun extractMaxWidthPx(args: Array<Any?>): Int {
        for (arg in args) {
            if (arg is Constraints) {
                return if (arg.hasBoundedWidth) arg.maxWidth else 400
            }
        }
        return 300
    }

    private fun buildFakeTextLayoutResult(
        text: String,
        style: TextStyle,
        maxWidthPx: Int,
    ): TextLayoutResult {
        val fontSizePx = if (style.fontSize.value.isFinite() && style.fontSize.value > 0f) {
            style.fontSize.value
        } else 18f
        val lineHeightPx = if (style.lineHeight.value.isFinite() && style.lineHeight.value > 0f) {
            style.lineHeight.value
        } else fontSizePx * 1.4f
        val charWidth = max(6f, fontSizePx * 0.55f)
        val charsPerLine = max(4, (maxWidthPx / charWidth).toInt())

        val lineStarts = ArrayList<Int>()
        val lineEnds = ArrayList<Int>()
        if (text.isEmpty()) {
            lineStarts += 0
            lineEnds += 0
        } else {
            var pos = 0
            while (pos < text.length) {
                val tentativeEnd = minOf(text.length, pos + charsPerLine)
                val end = if (tentativeEnd < text.length) {
                    val space = text.lastIndexOf(' ', tentativeEnd - 1)
                    if (space > pos) space + 1 else tentativeEnd
                } else {
                    tentativeEnd
                }
                lineStarts += pos
                lineEnds += end
                pos = end
            }
        }
        val lineCount = lineStarts.size
        val totalHeight = ceil(lineCount * lineHeightPx).toInt().coerceAtLeast(1)

        val multiParagraph = mock(
            MultiParagraph::class.java,
            Answer { inv ->
                when (inv.method.name) {
                    "getLineCount" -> lineCount
                    "getHeight" -> totalHeight.toFloat()
                    "getWidth" -> maxWidthPx.toFloat()
                    "getLineTop" -> {
                        val line = (inv.arguments[0] as Int).coerceIn(0, lineCount - 1)
                        line * lineHeightPx
                    }
                    "getLineBottom" -> {
                        val line = (inv.arguments[0] as Int).coerceIn(0, lineCount - 1)
                        (line + 1) * lineHeightPx
                    }
                    "getLineEnd" -> {
                        val line = (inv.arguments[0] as Int).coerceIn(0, lineCount - 1)
                        lineEnds[line]
                    }
                    "getLineStart" -> {
                        val line = (inv.arguments[0] as Int).coerceIn(0, lineCount - 1)
                        lineStarts[line]
                    }
                    "getLineForOffset" -> {
                        val offset = inv.arguments[0] as Int
                        var found = lineCount - 1
                        for (i in 0 until lineCount) {
                            if (offset < lineEnds[i]) {
                                found = i
                                break
                            }
                        }
                        found
                    }
                    else -> null
                }
            },
        )
        return TextLayoutResult(
            layoutInput = mock(TextLayoutInput::class.java),
            multiParagraph = multiParagraph,
            size = IntSize(maxWidthPx, totalHeight),
        )
    }
}
