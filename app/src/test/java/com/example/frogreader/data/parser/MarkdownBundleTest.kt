package com.example.frogreader.data.parser

import androidx.compose.ui.text.AnnotatedString
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.LINK_TAG
import com.example.frogreader.data.model.MARKDOWN_UNRESOLVED_LINK_TAG
import com.example.frogreader.engine.RustBridge
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MarkdownBundleTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun `ZIP import opens nested Unicode notes and resolves links per source folder`() {
        assertTrue(RustBridge.shared.isLibraryReady)
        val picked = zip(
            "Проект/План.md" to "# План\n\n[Next](Підпапка/Строки.md#деталі)\n\n[[Missing]]",
            "Проект/Підпапка/Строки.md" to "# Строки\n\n## Деталі\n\n[Back](../План.md)",
        )
        val (format, stored) = BookParsers.detectAndStore(picked, temp.newFolder(), "collection")
        assertEquals(BookFormat.MD, format)
        assertEquals("collection.mdzip", stored.name)
        val book = BookParsers.parseContent(stored, format, temp.newFolder())
        assertEquals(listOf("План", "Строки"), book.chapters.map { it.title })
        val plan = book.chapters[0].elements.filterIsInstance<ContentElement.Paragraph>().map { it.text }
        val next = plan.flatMap { it.annotations(LINK_TAG) }.single()
        val target = requireNotNull(book.linkTargets[next])
        assertEquals("Деталі", (book.chapters[target.first].elements[target.second] as ContentElement.Heading).text)
        val missing = plan.flatMap { it.annotations(MARKDOWN_UNRESOLVED_LINK_TAG) }.single()
        assertEquals("Проект/План.md" to "wiki:Missing", markdownBundleLinkSource(missing, ""))
        val back = book.chapters[1].elements.filterIsInstance<ContentElement.Paragraph>()
            .flatMap { it.text.annotations(LINK_TAG) }.single()
        assertEquals(0 to 0, book.linkTargets[back])
    }

    @Test fun `links in a transclusion resolve relative to the included note and cycles stop`() {
        assertTrue(RustBridge.shared.isLibraryReady)
        val file = zip(
            "A.md" to "# A\n\n![[parts/B#Excerpt]]",
            "parts/B.md" to "# B\n\n## Excerpt\n\n[Next](C.md)\n\n![[A]]\n\n## Outside\n\nHidden outside excerpt.",
            "parts/C.md" to "# C\n\nTarget note.",
        )
        val book = MarkdownBundleParser.parse(file)
        val first = book.chapters[0].elements
        assertTrue(first.size < 12)
        val embedded = first.filterIsInstance<ContentElement.Paragraph>().map { it.text }
        assertFalse(embedded.any { "Hidden outside excerpt" in it.text })
        val next = embedded.single { it.text == "Next" }.annotations(LINK_TAG).single()
        assertEquals(2 to 0, book.linkTargets[next])
        val cycleLink = embedded.single { it.text == "A" }.annotations(LINK_TAG).single()
        assertEquals(0 to 0, book.linkTargets[cycleLink])
    }

    @Test fun `a cross-note block embed includes every paragraph of the block`() {
        val book = MarkdownBundleParser.parse(zip(
            "A.md" to "# A\n\n![[B#^quote]]",
            "B.md" to "# B\n\n> First.\n>\n> Second.\n\n^quote\n\nOutside.",
        ))
        val embedded = book.chapters.first().elements.filterIsInstance<ContentElement.Paragraph>().map { it.text.text }
        assertEquals(listOf("First.", "Second."), embedded)
        assertFalse(book.linkTargets.keys.any { "frog-bundle-block-end:" in it })
    }

    @Test fun `catalog rejects traversal collisions and invalid escaping`() {
        assertThrows(IOException::class.java) { MarkdownBundleArchive(zip("../entry.md" to "unsafe")).close() }
        assertThrows(IOException::class.java) { MarkdownBundleArchive(zip("Å.md" to "one", "A\u030A.md" to "two")).close() }
        assertThrows(IOException::class.java) { MarkdownBundleArchive(zip("One.md" to "one", "one.md" to "two")).close() }
        MarkdownBundleArchive(zip("folder/entry.md" to "one", "x/Same.md" to "two", "y/Same.md" to "three")).use { archive ->
            assertNull(archive.resolve("folder/entry.md", "wiki:Same"))
            assertNull(archive.resolve("folder/entry.md", "md:%2e%2e/%2e%2e/private.md"))
            assertNull(archive.resolve("folder/entry.md", "md:%FF.md"))
            assertNull(archive.resolve("folder/entry.md", "md:%６１.md"))
            assertEquals("x/Same.md", archive.resolve("folder/entry.md", "wiki:x/Same")?.path)
        }
    }

    @Test fun `local section embeds and dotted wikilinks resolve while absent headings stay inert`() {
        val file = zip(
            "A.md" to "# A\n\n![[#Details]]\n\n[[Paper v1.2|Paper]]\n\n[[Paper v1.2#Missing|Missing]]\n\n## Details\n\nHere are the details.",
            "Paper v1.2.md" to "# Paper\n\nThe paper.",
        )
        val book = MarkdownBundleParser.parse(file)
        val paragraphs = book.chapters[0].elements.filterIsInstance<ContentElement.Paragraph>().map { it.text }
        assertEquals(2, paragraphs.count { it.text == "Here are the details." })
        val paper = paragraphs.single { it.text == "Paper" }.annotations(LINK_TAG).single()
        assertEquals(1 to 0, book.linkTargets[paper])
        val missing = paragraphs.single { it.text == "Missing" }
        assertTrue(missing.annotations(LINK_TAG).isEmpty())
        assertTrue(missing.annotations(MARKDOWN_UNRESOLVED_LINK_TAG).isEmpty())
    }

    @Test fun `adding a missing file writes a separate archive with original entries intact`() {
        val file = zip("folder/entry.md" to "[[New note]]")
        MarkdownBundleArchive(file).use { archive ->
            val target = requireNotNull(archive.resolve("folder/entry.md", "wiki:New note"))
            val result = temp.newFile("added.mdzip")
            archive.writeWithNote(target.path, "# New note".encodeToByteArray(), result)
            assertFalse(archive.contains(target.path))
            MarkdownBundleArchive(result).use { updated ->
                assertNotNull(updated.resolve("folder/entry.md", "wiki:New note"))
                assertEquals("[[New note]]", updated.readNote("folder/entry.md").decodeToString())
                assertEquals("# New note", updated.readNote(target.path).decodeToString())
                updated.verifyContents()
            }
        }
    }

    @Test fun `static SVG images and direct PDF links stay scoped to the archive`() {
        val file = zip(
            "Главная.md" to "# Start\n\n![[Рисунки/Icon.svg|80]]\n\n[[Документы/Test.pdf#page=2|PDF]]",
            "Рисунки/Icon.svg" to """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 10 10"><rect width="10" height="10" fill="red"/></svg>""",
            "Документы/Test.pdf" to "%PDF-1.5\n",
        )
        val book = MarkdownBundleParser.parse(file)
        val image = book.chapters.single().elements.filterIsInstance<ContentElement.Image>().single()
        assertEquals("Рисунки/Icon.svg", EpubArchiveImageRef.parse(image.path)?.entryPath)
        val link = book.chapters.single().elements.filterIsInstance<ContentElement.Paragraph>()
            .flatMap { it.text.annotations(MARKDOWN_UNRESOLVED_LINK_TAG) }.single()
        val prefix = "${MARKDOWN_BUNDLE_ATTACHMENT_LINK_PREFIX}bundle-pdf:"
        assertTrue(link.startsWith(prefix))
        assertEquals("Документы/Test.pdf" to "page=2", markdownBundleLinkSource(link.removePrefix(prefix), ""))

        val externalResource = """<svg xmlns="http://www.w3.org/2000/svg"><image href="https://example.org/image.png"/></svg>"""
        assertFalse(isStaticBundleSvg(externalResource.encodeToByteArray()))
    }

    @Test fun `inventory reports notes, non-markdown attachments, and first valid image ref`() {
        val file = zip(
            "Vault/Alpha.md" to "# Alpha",
            "Vault/Beta.md" to "# Beta",
            "Vault/assets/icon.svg" to """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 10 10"><rect width="10" height="10"/></svg>""",
            "Vault/assets/guide.pdf" to "%PDF-1.5\n",
            "Vault/board.canvas" to """{"nodes":[]}""",
        )
        MarkdownBundleArchive(file).use { archive ->
            val inv = archive.inventory(includeAllImageRefs = true)
            assertEquals(2, inv.noteCount)
            assertEquals(3, inv.otherFileCount)
            assertEquals(5, inv.files.size)
            assertEquals("Vault/assets/icon.svg", EpubArchiveImageRef.parse(requireNotNull(inv.firstImageRef))?.entryPath)
            val kindsByPath = inv.files.associate { it.path to it.kind }
            assertEquals(MarkdownBundleFileKind.NOTE, kindsByPath["Vault/Alpha.md"])
            assertEquals(MarkdownBundleFileKind.IMAGE, kindsByPath["Vault/assets/icon.svg"])
            assertEquals(MarkdownBundleFileKind.PDF, kindsByPath["Vault/assets/guide.pdf"])
            assertEquals(MarkdownBundleFileKind.CANVAS, kindsByPath["Vault/board.canvas"])
            val svgEntry = inv.files.first { it.path == "Vault/assets/icon.svg" }
            assertNotNull(svgEntry.imageRef)
        }
    }

    private fun AnnotatedString.annotations(tag: String): List<String> = getStringAnnotations(tag, 0, length).map { it.item }

    private fun zip(vararg entries: Pair<String, String>): File = temp.newFile().apply {
        ZipOutputStream(outputStream()).use { output ->
            for ((name, text) in entries) {
                output.putNextEntry(ZipEntry(name))
                output.write(text.encodeToByteArray())
                output.closeEntry()
            }
        }
    }
}
