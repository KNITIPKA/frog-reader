package com.example.frogreader.data.parser

import com.example.frogreader.data.ContentHash
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.util.TimeZone

class MarkdownFolderPackerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun entry(path: String, text: String): PackableMarkdownEntry {
        val bytes = text.encodeToByteArray()
        return PackableMarkdownEntry(
            relativePath = path,
            sizeBytes = bytes.size.toLong(),
            openInput = { ByteArrayInputStream(bytes) },
        )
    }

    @Test
    fun packingIsDeterministicRegardlessOfInputOrder() = runTest {
        val a = listOf(
            entry("notes/Beta.md", "# Beta\nHello"),
            entry("README.md", "# Root\n[[Beta]]"),
            entry("assets/diagram.svg", "<svg xmlns='http://www.w3.org/2000/svg'/>"),
        )
        val b = a.reversed()

        val outA = File(temp.root, "a.mdzip")
        val outB = File(temp.root, "b.mdzip")

        val resA = MarkdownFolderPacker.packEntries(a, includePdfs = true, destination = outA)
        val resB = MarkdownFolderPacker.packEntries(b, includePdfs = true, destination = outB)

        assertEquals(2, resA.noteCount)
        assertEquals(1, resA.attachmentCount)
        assertEquals(resA, resB)
        assertEquals(ContentHash.of(outA), ContentHash.of(outB))
    }

    @Test
    fun archiveIsTheSameInEveryTimeZone() = runTest {
        val entries = listOf(entry("README.md", "# Root"))
        val original = TimeZone.getDefault()
        try {
            val hashes = listOf("UTC", "Asia/Tokyo", "America/Los_Angeles").map { zone ->
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                val out = File(temp.root, "${zone.replace('/', '-')}.mdzip")
                MarkdownFolderPacker.packEntries(entries, includePdfs = true, destination = out)
                ContentHash.of(out)
            }
            assertEquals(1, hashes.toSet().size)
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun ignoresObsidianSystemDirsAndExcludesBookFormats() = runTest {
        val entries = listOf(
            entry(".obsidian/app.json", """{"attachmentFolderPath":"assets"}"""),
            entry(".obsidian/workspace.json", "{}"),
            entry(".trash/Deleted.md", "# Deleted"),
            entry(".git/HEAD", "ref: refs/heads/main"),
            entry("node_modules/pkg/README.md", "# Ignored"),
            entry("Books/Dune.epub", "fake-epub"),
            entry("Books/Tolstoy.fb2", "fake-fb2"),
            entry("Books/Tolstoy.fb2.zip", "fake-fb2-zip"),
            entry("Books/Kindle.azw3", "fake-azw3"),
            entry("Books/Nested.mdzip", "fake-mdzip"),
            entry("Notes/Welcome.md", "# Welcome\nReal note."),
            entry("assets/notes.txt", "companion text"),
            entry("assets/board.canvas", """{"nodes":[]}"""),
        )

        val out = File(temp.root, "vault.mdzip")
        val result = MarkdownFolderPacker.packEntries(entries, includePdfs = true, destination = out)

        assertEquals(1, result.noteCount)
        assertEquals(2, result.attachmentCount)
        assertEquals(0, result.totalSkipped)

        MarkdownBundleArchive(out).use { archive ->
            assertEquals(listOf("Notes/Welcome.md"), archive.notes)
            assertTrue(archive.contains("assets/notes.txt"))
            assertTrue(archive.contains("assets/board.canvas"))
            assertFalse(archive.contains(".obsidian/app.json"))
            assertFalse(archive.contains("Books/Dune.epub"))
            assertFalse(archive.contains("Books/Tolstoy.fb2"))
        }
    }

    @Test
    fun includePdfsFlagControlsPdfPacking() = runTest {
        val entries = listOf(
            entry("Index.md", "# Index\n![[Paper.pdf]]"),
            entry("attachments/Paper.pdf", "%PDF-1.7\nhello"),
        )

        val withPdf = File(temp.root, "with-pdf.mdzip")
        val withoutPdf = File(temp.root, "without-pdf.mdzip")

        val resWith = MarkdownFolderPacker.packEntries(entries, includePdfs = true, destination = withPdf)
        val resWithout = MarkdownFolderPacker.packEntries(entries, includePdfs = false, destination = withoutPdf)

        assertEquals(1, resWith.attachmentCount)
        assertEquals(0, resWithout.attachmentCount)

        MarkdownBundleArchive(withPdf).use { assertTrue(it.contains("attachments/Paper.pdf")) }
        MarkdownBundleArchive(withoutPdf).use { assertFalse(it.contains("attachments/Paper.pdf")) }
    }

    @Test
    fun skipsOversizedAttachmentsGracefully() = runTest {
        val hugeAttachment = PackableMarkdownEntry(
            relativePath = "media/recording.mp4",
            sizeBytes = MarkdownBundleArchive.MAX_ENTRY_BYTES + 1L,
            openInput = { ByteArrayInputStream(ByteArray(0)) },
        )
        val entries = listOf(
            entry("Note.md", "# Keep me"),
            hugeAttachment,
        )

        val out = File(temp.root, "oversized.mdzip")
        val result = MarkdownFolderPacker.packEntries(entries, includePdfs = true, destination = out)

        assertEquals(1, result.noteCount)
        assertEquals(0, result.attachmentCount)
        assertEquals(1, result.skippedTooLarge)
        MarkdownBundleArchive(out).use { assertFalse(it.contains("media/recording.mp4")) }
    }

    @Test(expected = IOException::class)
    fun failsWhenFolderHasNoMarkdownNotes() = runTest {
        val out = File(temp.root, "empty.mdzip")
        MarkdownFolderPacker.packEntries(
            entries = listOf(entry("Book.epub", "epub"), entry(".obsidian/app.json", "{}")),
            includePdfs = true,
            destination = out,
        )
    }

    @Test
    fun updatingFailsInsteadOfDroppingANoteThatCannotBeRead() = runTest {
        val lost = PackableMarkdownEntry("b.md", 3L, openInput = { throw java.io.IOException("offline") })
        val notes = listOf(entry("a.md", "one"), lost)
        val file = File.createTempFile("vault", ".mdzip")
        try {
            val update = runCatching { MarkdownFolderPacker.packEntries(notes, false, file, present = setOf("a.md", "b.md")) }
            assertTrue(update.exceptionOrNull()?.message.orEmpty().contains("b.md"))
            // Nobody misses a note that was never there.
            MarkdownFolderPacker.packEntries(notes, false, file, present = setOf("a.md"))
            MarkdownFolderPacker.packEntries(notes, false, file)
        } finally {
            file.delete()
        }
    }
}
