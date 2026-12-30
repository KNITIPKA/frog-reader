package com.example.frogreader.data

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.StringAnnotation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.example.frogreader.data.model.BookContent
import com.example.frogreader.data.model.Chapter
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.MARKDOWN_ABBR_TAG
import com.example.frogreader.data.model.MARKDOWN_HIGHLIGHT_TAG
import com.example.frogreader.data.model.MARKDOWN_KBD_TAG
import com.example.frogreader.data.model.MARKDOWN_METER_TAG
import com.example.frogreader.data.model.MARKDOWN_SYNTAX_TAG
import com.example.frogreader.data.model.MARKDOWN_TAG_PILL_TAG
import com.example.frogreader.data.model.MARKDOWN_TASK_TAG
import com.example.frogreader.data.model.MARKDOWN_UNRESOLVED_LINK_TAG
import com.example.frogreader.data.model.MarkdownAnnotationTags
import com.example.frogreader.data.model.MarkdownBoxKind
import com.example.frogreader.data.model.MarkdownBoxMeta
import com.example.frogreader.data.model.MarkdownPropertyEntry
import com.example.frogreader.data.model.ParagraphStyle
import com.example.frogreader.data.model.PublisherBoxSpan
import com.example.frogreader.data.model.PublisherClear
import com.example.frogreader.data.model.TableCell
import com.example.frogreader.data.model.TableRow
import com.example.frogreader.data.model.slicePublisherBoxSpans
import com.example.frogreader.engine.RustBridge
import com.example.frogreader.engine.RustChunkedCacheNative
import com.example.frogreader.engine.RustSearchNative
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.CRC32
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies FRB schema revision 9 (`ChunkedContentCache.MODEL_VERSION == 13`) cross-boundary
 * wire parity between Rust `frb_model` and Kotlin `FrbModelCodec`, default-omission behavior,
 * native Rust search decoding over JNI, and stale `MODEL_VERSION = 9` cache invalidation.
 */
class MarkdownFrbSchemaRoundTripTest {

    @Test fun `version constants and semantic Markdown annotation tags match contract`() {
        assertEquals(15, ChunkedContentCache.MODEL_VERSION)
        assertEquals(9, FrbModelCodec.SCHEMA_REVISION)
        assertEquals("frogreader:hl", MARKDOWN_HIGHLIGHT_TAG)
        assertEquals("frogreader:syntax", MARKDOWN_SYNTAX_TAG)
        assertEquals("frogreader:tag", MARKDOWN_TAG_PILL_TAG)
        assertEquals("frogreader:task", MARKDOWN_TASK_TAG)
        assertEquals("frogreader:kbd", MARKDOWN_KBD_TAG)
        assertEquals("frogreader:abbr", MARKDOWN_ABBR_TAG)
        assertEquals("frogreader:meter", MARKDOWN_METER_TAG)
        assertEquals("frogreader:unresolvedLink", MARKDOWN_UNRESOLVED_LINK_TAG)
        assertEquals(MarkdownAnnotationTags.HIGHLIGHT, MARKDOWN_HIGHLIGHT_TAG)
        assertEquals(MarkdownAnnotationTags.SYNTAX, MARKDOWN_SYNTAX_TAG)
        assertEquals(MarkdownAnnotationTags.TAG_PILL, MARKDOWN_TAG_PILL_TAG)
        assertEquals(MarkdownAnnotationTags.TASK, MARKDOWN_TASK_TAG)
        assertEquals(MarkdownAnnotationTags.KBD, MARKDOWN_KBD_TAG)
        assertEquals(MarkdownAnnotationTags.ABBR, MARKDOWN_ABBR_TAG)
        assertEquals(MarkdownAnnotationTags.METER, MARKDOWN_METER_TAG)
        assertEquals(MarkdownAnnotationTags.UNRESOLVED_LINK, MARKDOWN_UNRESOLVED_LINK_TAG)
    }

    @Test fun `default omission keeps minimal MarkdownBoxMeta and MarkdownPropertyEntry compact`() {
        val minimalMeta = MarkdownBoxMeta(kind = MarkdownBoxKind.PROPERTIES)
        val minimalMetaWire = FrbModelCodec.encodeToBytes(MarkdownBoxMeta.serializer(), minimalMeta)
        assertArrayEquals(bytes(1, 0, 0), minimalMetaWire)
        assertEquals(minimalMeta, FrbModelCodec.decode(minimalMetaWire, MarkdownBoxMeta.serializer()))

        val defaultProp = MarkdownPropertyEntry(key = "k", value = "v")
        val defaultPropWire = FrbModelCodec.encodeToBytes(MarkdownPropertyEntry.serializer(), defaultProp)
        assertArrayEquals(bytes(1, 2, 'k'.code, 2, 2, 'v'.code, 0), defaultPropWire)
        assertEquals(defaultProp, FrbModelCodec.decode(defaultPropWire, MarkdownPropertyEntry.serializer()))

        // Default-valued new fields on PublisherBoxSpan, Table, Image omit tags 10, 7, 15.
        val plainSpan = PublisherBoxSpan(id = "s", startElement = 0, endElementExclusive = 1)
        val plainSpanWire = FrbModelCodec.encodeToBytes(PublisherBoxSpan.serializer(), plainSpan)
        assertEquals(plainSpan, FrbModelCodec.decode(plainSpanWire, PublisherBoxSpan.serializer()))
        assertNull(FrbModelCodec.decode(plainSpanWire, PublisherBoxSpan.serializer()).boxMeta)

        val plainTable = ContentElement.Table(
            rows = listOf(TableRow(cells = listOf(TableCell(AnnotatedString("x"))), isHeader = false)),
        )
        val plainTableDecoded = FrbModelCodec.decode(
            FrbModelCodec.encodeToBytes(ContentElement.serializer(), plainTable),
            ContentElement.serializer(),
        ) as ContentElement.Table
        assertFalse(plainTableDecoded.allowHorizontalScroll)

        val plainImage = ContentElement.Image(path = "/tmp/img.png")
        val plainImageDecoded = FrbModelCodec.decode(
            FrbModelCodec.encodeToBytes(ContentElement.serializer(), plainImage),
            ContentElement.serializer(),
        ) as ContentElement.Image
        assertNull(plainImageDecoded.mermaidSource)
    }

    @Test fun `golden Markdown rev 9 fixture matches Rust frb_model byte for byte and decodes in JNI search`() {
        val boldSpan = SpanStyle(fontWeight = FontWeight(700))
        val monoSpan = SpanStyle(fontFamily = FontFamily.Monospace)

        val calloutTitle = AnnotatedString(
            text = "Warning with code",
            annotations = listOf(
                AnnotatedString.Range(boldSpan, 0, 7, ""),
                AnnotatedString.Range(monoSpan, 13, 17, ""),
                AnnotatedString.Range(StringAnnotation("yellow"), 0, 7, MARKDOWN_HIGHLIGHT_TAG),
            ),
        )

        val allTagsText = AnnotatedString(
            text = "hl kw #tag [x] Cmd HTML 75% Missing",
            annotations = listOf(
                AnnotatedString.Range(StringAnnotation("green"), 0, 2, MARKDOWN_HIGHLIGHT_TAG),
                AnnotatedString.Range(StringAnnotation("kw"), 3, 5, MARKDOWN_SYNTAX_TAG),
                AnnotatedString.Range(StringAnnotation("tag"), 6, 10, MARKDOWN_TAG_PILL_TAG),
                AnnotatedString.Range(StringAnnotation("x"), 11, 14, MARKDOWN_TASK_TAG),
                AnnotatedString.Range(StringAnnotation("Cmd"), 15, 18, MARKDOWN_KBD_TAG),
                AnnotatedString.Range(StringAnnotation("HyperText Markup Language"), 19, 23, MARKDOWN_ABBR_TAG),
                AnnotatedString.Range(StringAnnotation("75/100"), 24, 27, MARKDOWN_METER_TAG),
                AnnotatedString.Range(StringAnnotation("Missing Note"), 28, 35, MARKDOWN_UNRESOLVED_LINK_TAG),
                AnnotatedString.Range(boldSpan, 0, 2, ""),
            ),
        )

        val wideTable = ContentElement.Table(
            rows = listOf(
                TableRow(
                    cells = listOf(
                        TableCell(AnnotatedString("Col A"), header = true),
                        TableCell(AnnotatedString("Col B"), header = true),
                    ),
                    isHeader = true,
                ),
                TableRow(
                    cells = listOf(
                        TableCell(AnnotatedString("WideTableNeedle")),
                        TableCell(AnnotatedString("Value")),
                    ),
                    isHeader = false,
                ),
            ),
            allowHorizontalScroll = true,
        )

        val mermaidImage = ContentElement.Image(
            path = "mermaid://deadbeef",
            altText = "Mermaid flowchart",
            mermaidSource = "flowchart TD\n  A[Start] --> B[End]",
        )

        val chapter = Chapter(
            title = "Obsidian Parity",
            elements = listOf(
                ContentElement.Paragraph(AnnotatedString("Properties")),
                ContentElement.Paragraph(
                    text = AnnotatedString(
                        text = "Callout body",
                        annotations = listOf(AnnotatedString.Range(boldSpan, 0, 7, "")),
                    ),
                    style = ParagraphStyle.QUOTE,
                ),
                ContentElement.Paragraph(allTagsText),
                ContentElement.Paragraph(
                    text = AnnotatedString(
                        text = "fn main() { println!(\"hi\"); }",
                        annotations = listOf(AnnotatedString.Range(monoSpan, 0, 2, "")),
                    ),
                ),
                ContentElement.Paragraph(AnnotatedString("Quarterly Report")),
                wideTable,
                mermaidImage,
                ContentElement.Paragraph(AnnotatedString("Searchable tail after boxes")),
            ),
            depth = 0,
            publisherBoxes = listOf(
                PublisherBoxSpan(
                    id = "md-props",
                    startElement = 0,
                    endElementExclusive = 1,
                    boxMeta = MarkdownBoxMeta(
                        kind = MarkdownBoxKind.PROPERTIES,
                        title = AnnotatedString("Properties"),
                        collapsible = true,
                        defaultFolded = false,
                        properties = listOf(
                            MarkdownPropertyEntry(key = "title", value = "Obsidian Parity"),
                            MarkdownPropertyEntry(key = "tags", value = "kotlin, rust", valueType = "tags"),
                            MarkdownPropertyEntry(key = "published", value = "2026-12-04", valueType = "date"),
                            MarkdownPropertyEntry(key = "draft", value = "false", valueType = "boolean"),
                        ),
                    ),
                ),
                PublisherBoxSpan(
                    id = "md-callout-outer",
                    startElement = 1,
                    endElementExclusive = 3,
                    boxMeta = MarkdownBoxMeta(
                        kind = MarkdownBoxKind.CALLOUT,
                        calloutType = "warning",
                        title = calloutTitle,
                        collapsible = true,
                        defaultFolded = true,
                    ),
                ),
                PublisherBoxSpan(
                    id = "md-details-inner",
                    parentId = "md-callout-outer",
                    startElement = 2,
                    endElementExclusive = 3,
                    boxMeta = MarkdownBoxMeta(
                        kind = MarkdownBoxKind.DETAILS,
                        title = AnnotatedString("More details"),
                        collapsible = true,
                        defaultFolded = false,
                    ),
                ),
                PublisherBoxSpan(
                    id = "md-code",
                    startElement = 3,
                    endElementExclusive = 4,
                    boxMeta = MarkdownBoxMeta(
                        kind = MarkdownBoxKind.CODE_BLOCK,
                        codeLanguage = "rust",
                        rawCopyText = "fn main() {\n    println!(\"hi\");\n}",
                    ),
                ),
                PublisherBoxSpan(
                    id = "md-embed",
                    startElement = 4,
                    endElementExclusive = 5,
                    boxMeta = MarkdownBoxMeta(
                        kind = MarkdownBoxKind.EMBED_CARD,
                        title = AnnotatedString("Quarterly Report"),
                        embedTarget = "reports/q4.pdf#page=2",
                        embedKind = "pdf",
                    ),
                ),
                PublisherBoxSpan(
                    id = "md-minimal",
                    startElement = 7,
                    endElementExclusive = 8,
                    boxMeta = MarkdownBoxMeta(kind = MarkdownBoxKind.CALLOUT),
                ),
            ),
        )

        val chBytes = FrbModelCodec.encodeToBytes(Chapter.serializer(), chapter)
        // Exact byte length and CRC-32 checksum produced by Rust `frb_model`!
        assertEquals(1279, chBytes.size)
        assertEquals(0x32487999L, crc32(chBytes))

        val decoded = FrbModelCodec.decode(chBytes, Chapter.serializer())
        assertEquals(chapter.title, decoded.title)
        assertEquals(chapter.depth, decoded.depth)
        assertEquals(chapter.elements.size, decoded.elements.size)
        assertEquals(chapter.publisherBoxes, decoded.publisherBoxes)

        // Verify formatted callout title spans + annotations round-trip and share interned SpanStyle.
        val decodedCalloutTitle = requireNotNull(decoded.publisherBoxes[1].boxMeta?.title)
        assertEquals(calloutTitle, decodedCalloutTitle)
        val decodedCalloutBody = decoded.elements[1] as ContentElement.Paragraph
        assertSame(
            decodedCalloutBody.text.spanStyles.single().item,
            decodedCalloutTitle.spanStyles.first().item,
        )

        // Verify Table.allowHorizontalScroll and Image.mermaidSource round-trip.
        val decodedTable = decoded.elements[5] as ContentElement.Table
        assertTrue(decodedTable.allowHorizontalScroll)
        assertEquals(wideTable.flatText(), decodedTable.flatText())

        val decodedImage = decoded.elements[6] as ContentElement.Image
        assertEquals(mermaidImage, decodedImage)
        assertEquals("flowchart TD\n  A[Start] --> B[End]", decodedImage.mermaidSource)

        // Verify all 8 semantic Markdown annotations survive round-trip verbatim.
        val decodedTagsPara = decoded.elements[2] as ContentElement.Paragraph
        assertEquals(allTagsText, decodedTagsPara.text)

        // Verify real Rust JNI FRB chapter search decodes the Kotlin-encoded rev 9 bytes cleanly.
        assertTrue("Tests require the actual Rust library", RustBridge.shared.isAvailable)
        val tableSearchBytes = requireNotNull(
            RustSearchNative.searchFrbChapter(chBytes, 0, 0, "WideTableNeedle", false, 10),
        )
        val tableSearch = RustSearchNative.decodeSearchResponse(tableSearchBytes, "WideTableNeedle")
        assertEquals(1, tableSearch.totalCount)
        assertEquals(5, tableSearch.matches.single().itemIndex)

        val tailSearchBytes = requireNotNull(
            RustSearchNative.searchFrbChapter(chBytes, 0, 0, "Searchable tail after boxes", false, 10),
        )
        val tailSearch = RustSearchNative.decodeSearchResponse(tailSearchBytes, "Searchable tail after boxes")
        assertEquals(1, tailSearch.totalCount)
        assertEquals(7, tailSearch.matches.single().itemIndex)
    }

    @Test fun `PublisherBoxSpan rejects boxMeta on empty clear marker and preserves boxMeta on slice`() {
        assertThrows(IllegalArgumentException::class.java) {
            PublisherBoxSpan(
                id = "bad-clear",
                startElement = 2,
                endElementExclusive = 2,
                clear = PublisherClear.LEFT,
                boxMeta = MarkdownBoxMeta(kind = MarkdownBoxKind.CALLOUT, calloutType = "note"),
            )
        }

        val meta = MarkdownBoxMeta(
            kind = MarkdownBoxKind.CALLOUT,
            calloutType = "tip",
            title = AnnotatedString("Tip"),
            collapsible = true,
            defaultFolded = true,
        )
        val span = PublisherBoxSpan(
            id = "tip-box",
            startElement = 2,
            endElementExclusive = 6,
            boxMeta = meta,
        )
        val sliced = slicePublisherBoxSpans(listOf(span), startElement = 3, endElementExclusive = 5).single()
        assertEquals(0, sliced.startElement)
        assertEquals(2, sliced.endElementExclusive)
        assertFalse(sliced.drawStart)
        assertFalse(sliced.drawEnd)
        assertEquals(meta, sliced.boxMeta)
    }

    @Test fun `ChunkedContentCache round-trips rev 9 content and invalidates stale MODEL_VERSION 9 files`() {
        assertTrue("Tests require the actual Rust library", RustBridge.shared.isAvailable)
        val root = Files.createTempDirectory("frb-rev9-cache-test").toFile()
        try {
            val source = File(root, "note.md").apply { writeText("# Note\n\nBody") }
            val imgFile = File(root, "diagram.svg").apply { writeText("<svg/>") }
            val cache = ChunkedContentCache(File(root, "cache"))

            val chapter = Chapter(
                title = "Note",
                elements = listOf(
                    ContentElement.Paragraph(AnnotatedString("Callout text")),
                    ContentElement.Table(
                        rows = listOf(TableRow(listOf(TableCell(AnnotatedString("Cell"))), isHeader = false)),
                        allowHorizontalScroll = true,
                    ),
                    ContentElement.Image(
                        path = imgFile.absolutePath,
                        altText = "Diagram",
                        mermaidSource = "graph LR; A-->B;",
                    ),
                ),
                publisherBoxes = listOf(
                    PublisherBoxSpan(
                        id = "callout-0",
                        startElement = 0,
                        endElementExclusive = 1,
                        boxMeta = MarkdownBoxMeta(
                            kind = MarkdownBoxKind.CALLOUT,
                            calloutType = "info",
                            title = AnnotatedString("Info"),
                            collapsible = true,
                            defaultFolded = true,
                        ),
                    ),
                ),
            )

            assertTrue(cache.save("md-book", source, BookContent(chapters = listOf(chapter))))
            val loaded = requireNotNull(cache.load("md-book", source))
            val loadedCh = loaded.chapters.single()
            assertEquals(chapter.publisherBoxes, loadedCh.publisherBoxes)
            assertTrue((loadedCh.elements[1] as ContentElement.Table).allowHorizontalScroll)
            assertEquals("graph LR; A-->B;", (loadedCh.elements[2] as ContentElement.Image).mermaidSource)

            // Write an FRB file stamped with old MODEL_VERSION = 9 metadata and verify clean cache miss.
            val staleFile = cache.entryFile("stale-v9-book")
            staleFile.parentFile?.mkdirs()
            val digest = MessageDigest.getInstance("SHA-256").digest(source.readBytes())
            val staleMetadata = ByteArrayOutputStream().also { out ->
                DataOutputStream(out).use {
                    it.writeInt(9) // Previous MODEL_VERSION of an earlier app.
                    it.writeByte(1) // EntryKind.COMPLETE
                    it.writeUTF(source.canonicalPath)
                    it.writeLong(source.length())
                    it.writeLong(source.lastModified())
                    it.write(digest)
                }
            }.toByteArray()
            val handle = RustChunkedCacheNative.beginWrite(
                staleFile.path,
                staleMetadata,
                IntArray(0),
                ChunkedContentCache.MAX_ENTRY_BYTES,
            )
            assertTrue(handle != 0L)
            try {
                assertTrue(RustChunkedCacheNative.writeBlockBytes(handle, 0, ByteArray(1)))
                assertTrue(RustChunkedCacheNative.writeBlockBytes(handle, 1, ByteArray(1)))
                assertTrue(RustChunkedCacheNative.finishWrite(handle))
            } finally {
                RustChunkedCacheNative.close(handle)
            }
            assertTrue(staleFile.isFile)
            assertNull(
                "Stale MODEL_VERSION = 9 cache entry must invalidate cleanly",
                cache.load("stale-v9-book", source),
            )
        } finally {
            root.deleteRecursively()
        }
    }

    private fun crc32(data: ByteArray): Long = CRC32().apply { update(data) }.value

    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }
}
