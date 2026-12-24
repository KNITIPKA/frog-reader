package com.example.frogreader.ui.reader

import com.example.frogreader.data.parser.MarkdownBundleArchive
import com.example.frogreader.data.parser.parseMarkdownBundleBaseNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MarkdownBundleAttachmentTest {
    @Test
    fun canvasPreservesAllSpecNodeTypesColorsAndSkipsUnsafeNodes() {
        val canvas = parseMarkdownCanvas(
            """
            {
              "nodes": [
                {"id":"group","type":"group","x":-40.4,"y":-30.6,"width":600.2,"height":320,"label":"English tenses","color":"4","background":"assets/bg.png","backgroundStyle":"repeat"},
                {"id":"text","type":"text","x":-20,"y":0,"width":220,"height":130,"text":"**Heading**","color":"#3366FF"},
                {"id":"file","type":"file","x":300,"y":0,"width":120,"height":80,"file":"Notes/Local.md","subpath":"#Heading","color":"2"},
                {"id":"link","type":"link","x":500,"y":0,"width":180,"height":100,"url":"https://example.org/docs","color":"5"},
                {"id":"unsafeLink","type":"link","x":0,"y":0,"width":80,"height":80,"url":"javascript:alert(1)"},
                {"id":"unsafeFile","type":"file","x":0,"y":0,"width":80,"height":80,"file":"../private.md"}
              ],
              "edges": [
                {"id":"one","fromNode":"text","fromSide":"right","toNode":"file","toSide":"left","color":"6","label":"explains"},
                {"id":"two","fromNode":"file","toNode":"link","fromEnd":"arrow","toEnd":"none"},
                {"id":"three","fromNode":"file","toNode":"unsafeFile"}
              ]
            }
            """.trimIndent(),
        )

        assertEquals(listOf("group", "text", "file", "link"), canvas.nodes.map { it.id })
        val group = canvas.nodes[0]
        assertEquals(MarkdownCanvasNodeType.GROUP, group.type)
        assertEquals(-40, group.x)
        assertEquals(-31, group.y)
        assertEquals("English tenses", group.label)
        assertEquals(MarkdownCanvasColor.Preset(4), group.color)
        assertEquals("assets/bg.png", group.background)
        assertEquals(MarkdownCanvasBackgroundStyle.REPEAT, group.backgroundStyle)

        val text = canvas.nodes[1]
        assertEquals(MarkdownCanvasColor.Hex(0xFF3366FF), text.color)

        val file = canvas.nodes[2]
        assertEquals("Notes/Local.md#Heading", file.label)
        assertEquals("Notes/Local.md", file.file)
        assertEquals("#Heading", file.subpath)
        assertEquals(MarkdownCanvasColor.Preset(2), file.color)

        val link = canvas.nodes[3]
        assertEquals(MarkdownCanvasNodeType.LINK, link.type)
        assertEquals("https://example.org/docs", link.url)

        assertEquals(2, canvas.edges.size)
        val firstEdge = canvas.edges[0]
        assertEquals("right", firstEdge.fromSide)
        assertEquals("explains", firstEdge.label)
        assertEquals(MarkdownCanvasColor.Preset(6), firstEdge.color)
        assertTrue(firstEdge.toArrow)

        val secondEdge = canvas.edges[1]
        assertTrue(secondEdge.fromArrow)
        assertEquals(false, secondEdge.toArrow)
        assertEquals(MarkdownCanvasSide.RIGHT, secondEdge.resolvedFromSide)
        assertEquals(MarkdownCanvasSide.LEFT, secondEdge.resolvedToSide)

        val curve = computeCanvasEdgeCurve(secondEdge)
        assertTrue(curve.control1.x > curve.start.x)
        assertTrue(curve.control2.x < curve.end.x)
        assertTrue(curve.midpoint.x in curve.start.x..curve.end.x)
    }

    @Test
    fun canvasColorParserHandlesPresetsAndHexSafely() {
        assertEquals(MarkdownCanvasColor.Preset(1), parseCanvasColor("1"))
        assertEquals(MarkdownCanvasColor.Preset(6), parseCanvasColor("6"))
        assertNull(parseCanvasColor("0"))
        assertNull(parseCanvasColor("7"))
        assertEquals(MarkdownCanvasColor.Hex(0xFFFF0088), parseCanvasColor("#f08"))
        assertEquals(MarkdownCanvasColor.Hex(0xFF123456), parseCanvasColor("#123456"))
        assertEquals(MarkdownCanvasColor.Hex(0x80123456), parseCanvasColor("#12345680"))
        assertNull(parseCanvasColor("rgb(1,2,3)"))
    }

    @Test
    fun canvasMarkdownExtractsSubpathsAndResolvesVaultNotes() {
        val sampleNote = """
            ---
            title: Schedule
            tags: [travel]
            ---
            # Numbers

            #### Garda
            - **Birr Garda Station:** +353 57 9169710

            > [!Примітка] Важливо
            > Телефонувати зранку ^garda-block

            ## Buses
            - [x] Route 72
        """.trimIndent()

        val headingSlice = extractMarkdownSubpath(sampleNote, "#Garda")
        assertTrue(headingSlice.contains("Birr Garda Station"))
        assertTrue(!headingSlice.contains("Route 72"))

        val blockSlice = extractMarkdownSubpath(sampleNote, "#^garda-block")
        assertTrue(blockSlice.contains("Телефонувати зранку"))
        assertTrue(!blockSlice.contains("^garda-block"))

        val blocks = parseCanvasMarkdownBlocks(sampleNote)
        assertTrue(blocks.any { it is CanvasMarkdownBlock.Heading && it.level == 1 && it.text == "Numbers" })
        assertTrue(blocks.any { it is CanvasMarkdownBlock.Callout && it.calloutType == "Примітка" })
        assertTrue(blocks.any { it is CanvasMarkdownBlock.ListItem && it.checked == true && it.text == "Route 72" })

        val zipFile = File.createTempFile("canvas-test-", ".mdzip")
        try {
            ZipOutputStream(zipFile.outputStream()).use { zip ->
                fun put(name: String, content: String) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(content.encodeToByteArray())
                    zip.closeEntry()
                }
                put("Vault/Ірландія.canvas", """{"nodes":[{"id":"n1","type":"file","x":0,"y":0,"width":300,"height":200,"file":"Архів/Розклад в Birr.md","subpath":"#Garda"}]}""")
                put("Vault/Архів/Розклад в Birr.md", sampleNote)
            }
            val board = parseMarkdownCanvas(
                """{"nodes":[{"id":"n1","type":"file","x":0,"y":0,"width":300,"height":200,"file":"Архів/Розклад в Birr.md","subpath":"#Garda"}]}""",
            )
            val resolved = MarkdownBundleArchive(zipFile).use { archive ->
                resolveCanvasResources(archive, "Vault/Ірландія.canvas", board)
            }
            val note = resolved.filesByNodeId["n1"] as? CanvasResolvedFile.Note
            assertNotNull(note)
            assertEquals("Vault/Архів/Розклад в Birr.md", note!!.archivePath)
            assertEquals("Розклад в Birr", note.displayTitle)
            assertEquals("Архів", note.folderHint)
            assertTrue(note.markdown.contains("Birr Garda Station"))
        } finally {
            zipFile.delete()
        }
    }

    @Test
    fun invalidCanvasGeometryAndDeepJsonFailBeforeOpening() {
        assertThrows(IllegalArgumentException::class.java) {
            parseMarkdownCanvas(
                """{"nodes":[{"id":"a","type":"text","x":0,"y":0,"width":0,"height":80,"text":"x"}]}""",
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseMarkdownCanvas("""{"unknown":${"[".repeat(40)}0${"]".repeat(40)}}""")
        }
    }

    @Test
    fun baseUsesOnlyLocalNoteFieldsAndAppliesGlobalAndViewFilters() {
        val base = """
            filters:
              and:
                - file.inFolder("Projects")
                - 'status != "done"'
            properties:
              priority:
                displayName: Priority
            views:
              - type: table
                name: Current
                filters: 'priority >= 2'
                order:
                  - file.name
                  - priority
                  - note.status
                sort:
                  - property: priority
                    direction: DESC
                limit: 2
        """.trimIndent()

        val table = parseMarkdownBase(
            base,
            listOf(
                note("Projects/A.md", "open", 2),
                note("Projects/B.md", "open", 10),
                note("Projects/C.md", "open", 4),
                note("Projects/D.md", "done", 20),
                note("Archive/X.md", "open", 100),
            ),
        ).single()

        assertEquals("Current", table.name)
        assertEquals(listOf("name", "Priority", "status"), table.headers)
        assertEquals(listOf(listOf("B", "10", "open"), listOf("C", "4", "open")), table.rows)
    }

    @Test
    fun unsupportedBaseFeaturesFailClosed() {
        assertThrows(IllegalArgumentException::class.java) {
            parseMarkdownBase(
                """
                formulas:
                  total: "price * count"
                views:
                  - type: table
                """.trimIndent(),
                listOf(note("A.md", "open", 1)),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseMarkdownBase(
                """
                filters: file.hasLink("Somewhere")
                views:
                  - type: table
                """.trimIndent(),
                listOf(note("A.md", "open", 1)),
            )
        }
    }

    @Test
    fun taggedPdfPageIsOneBased() {
        assertEquals(0, bundlePdfPageIndex(""))
        assertEquals(0, bundlePdfPageIndex("page=1"))
        assertEquals(11, bundlePdfPageIndex("page=12"))
    }

    private fun note(path: String, status: String, priority: Int) =
        parseMarkdownBundleBaseNote(path, "---\nstatus: \"$status\"\npriority: $priority\n---".encodeToByteArray())
}
