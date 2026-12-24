package com.example.frogreader.data.parser

import com.example.frogreader.data.ChunkedContentCache
import com.example.frogreader.data.model.BookContent
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.FOOTNOTE_TAG
import com.example.frogreader.data.model.INLINE_MATH_TAG
import com.example.frogreader.data.model.InlineMathCodec
import com.example.frogreader.data.model.InlineMathNode
import com.example.frogreader.data.model.MARKDOWN_ABBR_TAG
import com.example.frogreader.data.model.MARKDOWN_HIGHLIGHT_TAG
import com.example.frogreader.data.model.MARKDOWN_KBD_TAG
import com.example.frogreader.data.model.MARKDOWN_METER_TAG
import com.example.frogreader.data.model.MARKDOWN_SYNTAX_TAG
import com.example.frogreader.data.model.MARKDOWN_TAG_PILL_TAG
import com.example.frogreader.data.model.MARKDOWN_TASK_TAG
import com.example.frogreader.data.model.MARKDOWN_UNRESOLVED_LINK_TAG
import com.example.frogreader.data.model.MarkdownBoxKind
import com.example.frogreader.data.model.PublisherBoxSpan
import com.example.frogreader.ui.reader.parseMarkdownMeterRatio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest

class ObsidianMarkdownParityTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun copyFixture(): File {
        val stream = javaClass.classLoader!!.getResourceAsStream("markdown/Obsidian-Parity-Test.md")
            ?: error("Missing test resource: markdown/Obsidian-Parity-Test.md")
        return File(temp.root, "Obsidian-Parity-Test.md").apply {
            outputStream().use { out -> stream.use { it.copyTo(out) } }
        }
    }

    private fun collectAllText(content: BookContent): List<String> = buildList {
        for (chapter in content.chapters) {
            for (element in chapter.elements) {
                when (element) {
                    is ContentElement.Paragraph -> add(element.text.text)
                    is ContentElement.Heading -> add(element.text)
                    is ContentElement.Table -> {
                        for (row in element.rows) {
                            for (cell in row.cells) {
                                add(cell.text.text)
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun collectAnnotations(content: BookContent, tag: String): List<Pair<String, String>> = buildList {
        for (chapter in content.chapters) {
            for (element in chapter.elements) {
                when (element) {
                    is ContentElement.Paragraph -> {
                        for (ann in element.text.getStringAnnotations(tag, 0, element.text.length)) {
                            assertTrue(
                                "Annotation $tag has non-positive range [${ann.start}, ${ann.end}) in '${element.text.text}'",
                                ann.end > ann.start,
                            )
                            add(ann.item to element.text.text.substring(ann.start, ann.end))
                        }
                    }
                    is ContentElement.Table -> {
                        for (row in element.rows) {
                            for (cell in row.cells) {
                                for (ann in cell.text.getStringAnnotations(tag, 0, cell.text.length)) {
                                    assertTrue(
                                        "Annotation $tag has non-positive range [${ann.start}, ${ann.end}) in cell '${cell.text.text}'",
                                        ann.end > ann.start,
                                    )
                                    add(ann.item to cell.text.text.substring(ann.start, ann.end))
                                }
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    @Test
    fun `Markdown cache entries from before math and diagram rendering are rebuilt`() {
        val source = File(temp.root, "previously-opened.md").apply { writeText("# Cached Markdown\n\nThe body.") }
        val cache = ChunkedContentCache(temp.newFolder("stale-markdown"))
        val entry = cache.entryFile("old-book").apply { parentFile!!.mkdirs() }
        val oldMetadata = ByteArrayOutputStream().also { bytes ->
            DataOutputStream(bytes).use {
                it.writeInt(ChunkedContentCache.MODEL_VERSION)
                it.writeByte(1) // Complete entry.
                it.writeUTF(source.canonicalPath)
                it.writeLong(source.length())
                it.writeLong(source.lastModified())
                it.write(MessageDigest.getInstance("SHA-256").digest(source.readBytes()))
            }
        }.toByteArray()

        assertTrue(TextBookParser.writeMdFrb(source, entry, oldMetadata))
        assertFalse(cache.hasValidCompleteEntry("old-book", source))
        assertTrue(cache.saveMdDirectly("old-book", source))
        assertTrue(cache.hasValidCompleteEntry("old-book", source))
    }

    @Test
    fun `Obsidian-Parity-Test parses end-to-end through Rust JNI and FRB round-trip`() {
        val source = copyFixture()

        val metadata = TextBookParser.parseMetadata(source, BookFormat.MD)
        assertEquals("Frog Reader — Obsidian Markdown parity test", metadata.title)

        val parsed = TextBookParser.parseContent(source, BookFormat.MD)

        // Verify FRB rev 9 direct write + ChunkedContentCache load round-trip.
        val cache = ChunkedContentCache(temp.newFolder("frb-cache"))
        assertTrue(
            "saveMdDirectly should succeed via TextBookParser.writeMdFrb",
            cache.saveMdDirectly("parity-book", source),
        )
        val cached = cache.load("parity-book", source)
        assertNotNull("ChunkedContentCache.load should decode written FRB", cached)
        val content = cached!!

        assertEquals(parsed.chapters.size, content.chapters.size)
        assertEquals(parsed.chapters[0].title, content.chapters[0].title)
        assertEquals("Frog Reader — Obsidian Markdown parity test", content.chapters[0].title)

        val chapter = content.chapters[0]
        val boxes: List<PublisherBoxSpan> = chapter.publisherBoxes

        // 1. Frontmatter PROPERTIES box
        val propertiesBox = boxes.firstOrNull { it.boxMeta?.kind == MarkdownBoxKind.PROPERTIES }
        assertNotNull("Expected MarkdownBoxKind.PROPERTIES box", propertiesBox)
        val propKeys = propertiesBox!!.boxMeta!!.properties.map { it.key }.toSet()
        assertTrue("Missing expected frontmatter keys in $propKeys", propKeys.containsAll(listOf("aliases", "tags", "status", "rating", "completed")))

        // 2. Colored highlights (all 6 colors + default) without emoji or raw `==` leaks
        val highlights = collectAnnotations(content, MARKDOWN_HIGHLIGHT_TAG)
        val highlightColors = highlights.map { it.first }.toSet()
        assertTrue(
            "Expected all 6 colors + default in $highlightColors",
            highlightColors.containsAll(listOf("red", "orange", "yellow", "green", "blue", "purple", "default")),
        )
        val markerEmojis = listOf("🔴", "🟠", "🟡", "🟢", "🔵", "🟣")
        for ((color, spanText) in highlights) {
            for (emoji in markerEmojis) {
                assertFalse("Emoji $emoji leaked into highlight ($color): '$spanText'", spanText.contains(emoji))
            }
            assertFalse("Raw '==' leaked into highlight ($color): '$spanText'", spanText.contains("=="))
        }

        // 3. ZERO hidden comments anywhere in rendered text
        val allText = collectAllText(content).joinToString("\n")
        val forbiddenComments = listOf(
            "HIDDEN INLINE OBSIDIAN COMMENT",
            "HIDDEN MULTILINE OBSIDIAN COMMENT",
            "HIDDEN HEADING",
            "HIDDEN LIST",
            "HIDDEN HTML COMMENT",
        )
        for (forbidden in forbiddenComments) {
            assertFalse("Hidden comment leaked: $forbidden", allText.contains(forbidden))
        }

        // 4. Footnotes: [^1], [^frog-note], [^multi], [^rich], and inline ^[Эта сноска должна работать в Reading view.]
        val footnoteRefs = collectAnnotations(content, FOOTNOTE_TAG)
        assertTrue("Expected at least 5 footnote references, got $footnoteRefs", footnoteRefs.size >= 5)
        val noteIds = footnoteRefs.map { it.first }.toSet()
        assertTrue("Expected all footnote IDs to resolve in content.notes", noteIds.all { it in content.notes })
        val notesText = content.notes.values.joinToString("\n") { it.text }
        assertTrue(
            "Expected inline footnote text in content.notes",
            notesText.contains("Эта сноска должна работать в Reading view."),
        )

        // 5. Task checkboxes covering " ", "x", "X", "-", "?", "/", "!"
        val taskMarkers = collectAnnotations(content, MARKDOWN_TASK_TAG).map { it.first }.toSet()
        assertTrue(
            "Expected all 7 task checkbox states, got $taskMarkers",
            taskMarkers.containsAll(listOf(" ", "x", "X", "-", "?", "/", "!")),
        )

        // 6. Tag pills: frog-parity, qa/markdown/advanced, українська, 2026test, and NOT 1984
        val tagPills = collectAnnotations(content, MARKDOWN_TAG_PILL_TAG).map { it.first }.toSet()
        assertTrue(
            "Expected tag pills in $tagPills",
            tagPills.containsAll(listOf("frog-parity", "qa/markdown/advanced", "українська", "2026test")),
        )
        assertFalse("Numeric-only #1984 should not be a tag pill", "1984" in tagPills)

        // 7. Link targets for #^local-block, #target-anchor, and #Target anchor
        assertTrue("Expected #^local-block in linkTargets: ${content.linkTargets.keys}", "#^local-block" in content.linkTargets)
        assertTrue("Expected #target-anchor in linkTargets: ${content.linkTargets.keys}", "#target-anchor" in content.linkTargets)
        assertTrue(
            "Expected #Target anchor (or normalized) in linkTargets: ${content.linkTargets.keys}",
            "#Target anchor" in content.linkTargets || "#target-anchor" in content.linkTargets,
        )

        // 8. Inline HTML semantics: kbd, abbr, meter, unresolvedLink
        val kbds = collectAnnotations(content, MARKDOWN_KBD_TAG)
        assertTrue("Expected MARKDOWN_KBD_TAG annotations", kbds.isNotEmpty())
        val abbrs = collectAnnotations(content, MARKDOWN_ABBR_TAG)
        assertTrue("Expected MARKDOWN_ABBR_TAG annotations", abbrs.isNotEmpty())
        val meters = collectAnnotations(content, MARKDOWN_METER_TAG)
        assertTrue("Expected MARKDOWN_METER_TAG annotations", meters.isNotEmpty())
        for ((payload, _) in meters) {
            val ratio = parseMarkdownMeterRatio(payload)
            assertTrue("Meter ratio out of [0, 1] for payload '$payload': $ratio", ratio in 0f..1f)
        }
        val unresolvedLinks = collectAnnotations(content, MARKDOWN_UNRESOLVED_LINK_TAG)
        assertTrue("Expected MARKDOWN_UNRESOLVED_LINK_TAG annotations", unresolvedLinks.isNotEmpty())

        // 9. Clean EMBED_CARD entries for deferred cross-file embeds / media / iframe / YouTube / query / base
        val embedBoxes = boxes.filter { it.boxMeta?.kind == MarkdownBoxKind.EMBED_CARD }
        assertTrue("Expected multiple EMBED_CARD entries, got ${embedBoxes.size}", embedBoxes.size >= 5)
        val embedKinds = embedBoxes.mapNotNull { it.boxMeta?.embedKind }.toSet()
        assertTrue("Expected non-empty embedKinds in $embedKinds", embedKinds.isNotEmpty())

        // 10. §21 probes remain literal and §23 END OF TEST survives
        assertTrue("§21 H~2~O should remain literal", allText.contains("H~2~O"))
        assertTrue("§21 x^2^ should remain literal", allText.contains("x^2^"))
        assertTrue("§21 ++inserted++ should remain literal", allText.contains("++inserted++"))
        assertTrue("§21 :frog: should remain literal", allText.contains(":frog:"))
        assertTrue("§23 THIS MUST STILL RENDER missing", allText.contains("THIS MUST STILL RENDER"))
        assertTrue("§23 END OF TEST missing", allText.contains("END OF TEST"))

        // 11. Stage 2 Callouts: all 13 canonical types, folded/expanded, formatted title, 3-level nesting
        val calloutBoxes = boxes.filter { it.boxMeta?.kind == MarkdownBoxKind.CALLOUT }
        val calloutTypes = calloutBoxes.mapNotNull { it.boxMeta?.calloutType }.toSet()
        val canonicalCallouts = listOf(
            "note", "abstract", "info", "todo", "tip", "success",
            "question", "warning", "failure", "danger", "bug", "example", "quote",
        )
        assertTrue(
            "Expected all 13 canonical callout types in $calloutTypes",
            calloutTypes.containsAll(canonicalCallouts),
        )
        val foldedQuestion = calloutBoxes.firstOrNull {
            val meta = it.boxMeta ?: return@firstOrNull false
            meta.calloutType == "question" &&
                meta.collapsible &&
                meta.defaultFolded
        }
        assertNotNull("Expected [!question]- folded callout", foldedQuestion)
        val expandedSuccess = calloutBoxes.firstOrNull {
            val meta = it.boxMeta ?: return@firstOrNull false
            meta.calloutType == "success" &&
                meta.collapsible &&
                !meta.defaultFolded
        }
        assertNotNull("Expected [!success]+ expanded callout", expandedSuccess)
        val formattedTitleCallout = calloutBoxes.firstOrNull {
            val title = it.boxMeta?.title ?: return@firstOrNull false
            title.text.contains("Форматированный") && title.spanStyles.isNotEmpty()
        }
        assertNotNull("Expected callout with formatted AnnotatedString title", formattedTitleCallout)
        val boxesById = boxes.associateBy { it.id }
        val hasThreeLevelCalloutChain = calloutBoxes.any { leaf ->
            val parent = leaf.parentId?.let(boxesById::get) ?: return@any false
            val grandparent = parent.parentId?.let(boxesById::get) ?: return@any false
            parent.boxMeta?.kind == MarkdownBoxKind.CALLOUT &&
                grandparent.boxMeta?.kind == MarkdownBoxKind.CALLOUT
        }
        assertTrue("Expected 3-level nested callouts with parentId chain", hasThreeLevelCalloutChain)

        // 12. Stage 2 <details> and <details open>
        val detailsBoxes = boxes.filter { it.boxMeta?.kind == MarkdownBoxKind.DETAILS }
        assertTrue(
            "Expected folded <details> box",
            detailsBoxes.any { val meta = it.boxMeta; meta != null && meta.collapsible && meta.defaultFolded },
        )
        assertTrue(
            "Expected expanded <details open> box",
            detailsBoxes.any { val meta = it.boxMeta; meta != null && meta.collapsible && !meta.defaultFolded },
        )

        // 13. Stage 2 CODE_BLOCK boxes: 9 highlighted languages, rawCopyText, MARKDOWN_SYNTAX_TAG, unknown lossless
        val codeBoxes = boxes.filter { it.boxMeta?.kind == MarkdownBoxKind.CODE_BLOCK }
        val expectedLanguages = listOf("kotlin", "python", "javascript", "json", "yaml", "html", "diff", "bash", "sql")
        val foundLanguages = codeBoxes.mapNotNull { it.boxMeta?.codeLanguage }.toSet()
        assertTrue(
            "Expected code blocks for $expectedLanguages, got $foundLanguages",
            foundLanguages.containsAll(expectedLanguages),
        )
        for (lang in expectedLanguages) {
            val box = codeBoxes.first { it.boxMeta?.codeLanguage == lang }
            assertFalse("Expected non-blank rawCopyText for $lang", box.boxMeta?.rawCopyText.isNullOrBlank())
            val slice = chapter.elements.subList(box.startElement, box.endElementExclusive)
                .filterIsInstance<ContentElement.Paragraph>()
            val hasSyntaxTag = slice.any { p ->
                p.text.getStringAnnotations(MARKDOWN_SYNTAX_TAG, 0, p.text.length).isNotEmpty()
            }
            assertTrue("Expected MARKDOWN_SYNTAX_TAG annotations in $lang code block", hasSyntaxTag)
        }
        val unknownLangBox = codeBoxes.firstOrNull { it.boxMeta?.codeLanguage == "unknown-language-frog" }
        assertNotNull("Expected lossless unknown-language-frog CODE_BLOCK", unknownLangBox)
        assertFalse(
            "Expected non-blank rawCopyText for unknown-language-frog",
            unknownLangBox!!.boxMeta?.rawCopyText.isNullOrBlank(),
        )

        // 14. Stage 2 Wide tables with allowHorizontalScroll == true
        val tables = chapter.elements.filterIsInstance<ContentElement.Table>()
        assertTrue(
            "Expected at least one wide table with allowHorizontalScroll == true",
            tables.any { it.allowHorizontalScroll },
        )

        val math = collectAnnotations(content, INLINE_MATH_TAG).map { (payload, text) ->
            requireNotNull(InlineMathCodec.decode(payload)) { "Invalid math payload for '$text'" }.also {
                assertEquals(text, it.fallback)
            }
        }
        val inlineMath = math.filterNot { it.display }
        val displayMath = math.filter { it.display }
        assertTrue("Expected the six inline formulas", inlineMath.size >= 6)
        assertTrue("Expected the six display formulas", displayMath.size >= 6)
        assertTrue(inlineMath.any { it.fallback.contains("frog") })
        assertTrue(displayMath.any { it.tag == "1" })
        fun InlineMathNode.descendants(): Sequence<InlineMathNode> = sequence {
            yield(this@descendants)
            for (child in children) yieldAll(child.descendants())
        }
        val mathNodes = displayMath.flatMap { it.root.descendants().toList() }
        assertTrue("Expected matrix, aligned and cases tables", mathNodes.count { it.kind == "table" } >= 3)
        assertTrue(mathNodes.any { it.kind == "under" })
        assertTrue(mathNodes.any { it.kind == "enclose" && it.notation == "box" })
        assertTrue(mathNodes.any { it.style.colorArgb == 0xFF0000FF.toInt() })
        assertTrue(allText.contains("\$5.00 and \$10.00"))
        assertTrue(allText.contains("\$x^2\$"))
        assertFalse(math.any { it.fallback.contains("5.00") || it.fallback.contains("\$x^2\$") })

        val diagrams = chapter.elements.filterIsInstance<ContentElement.Image>().filter { it.mermaidSource != null }
        assertEquals(
            listOf(
                "flowchart", "graph", "sequenceDiagram", "classDiagram", "stateDiagram-v2", "erDiagram",
                "gantt", "pie", "timeline", "gitGraph", "journey", "mindmap", "quadrantChart", "xychart-beta",
                "sankey-beta", "requirementDiagram", "block-beta", "kanban", "architecture-beta",
            ),
            diagrams.map { it.mermaidSource!!.substringBefore('\n').substringBefore(' ') },
        )
        assertTrue(diagrams.all { it.path.matches(Regex("mermaid://[0-9a-f]{64}")) })
        assertEquals(diagrams.size, diagrams.map { it.path }.distinct().size)
        assertTrue(diagrams.first().mermaidSource!!.contains("B -->|Yes| C[Render]"))
        assertTrue(diagrams[7].mermaidSource!!.contains("\"Markdown\" : 60"))
        assertEquals(
            diagrams,
            parsed.chapters[0].elements.filterIsInstance<ContentElement.Image>().filter { it.mermaidSource != null },
        )
    }
}
