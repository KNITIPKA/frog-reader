package com.example.frogreader.ui.reader

import androidx.compose.ui.text.AnnotatedString
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.parser.MarkdownBundleFileEntry
import com.example.frogreader.data.parser.MarkdownBundleFileKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownBundleVaultTabTest {
    @Test fun `note headings extract only the active note and normalize heading depths`() {
        val items = listOf(
            ReaderItem(0, ContentElement.Heading("Companion Note", level = 1)),
            ReaderItem(0, ContentElement.Paragraph(AnnotatedString("Intro"))),
            ReaderItem(0, ContentElement.Heading("Target heading", level = 2)),
            ReaderItem(1, ContentElement.Heading("Section A", level = 2)),
            ReaderItem(1, ContentElement.Heading("Sub A1", level = 3)),
            ReaderItem(1, ContentElement.Heading("Sub A2", level = 4)),
            ReaderItem(1, ContentElement.Paragraph(AnnotatedString("Body"))),
        )
        val chapterStarts = listOf(0, 3)

        val note0 = markdownBundleNoteHeadings(items, chapterStarts, chapterIndex = 0)
        assertEquals(listOf("Companion Note" to 0, "Target heading" to 1), note0.map { it.title to it.depth })
        assertEquals(
            listOf(0, 2),
            note0.map { (it.target as ReaderNavigationTarget.ReadingOrder).flatItemIndex },
        )

        val note1 = markdownBundleNoteHeadings(items, chapterStarts, chapterIndex = 1)
        assertEquals(
            listOf("Section A" to 0, "Sub A1" to 1, "Sub A2" to 2),
            note1.map { it.title to it.depth },
        )
        assertEquals(
            listOf(3, 4, 5),
            note1.map { (it.target as ReaderNavigationTarget.ReadingOrder).flatItemIndex },
        )
    }

    @Test fun `vault tree collapses unrelated folders by default and expands active ancestors`() {
        val files = listOf(
            MarkdownBundleFileEntry("Vault/Companion Note.md", 500, MarkdownBundleFileKind.NOTE),
            MarkdownBundleFileEntry("Vault/Chapters/Part1/Deep.md", 1200, MarkdownBundleFileKind.NOTE),
            MarkdownBundleFileEntry("Vault/assets/diagram.png", 40_000, MarkdownBundleFileKind.IMAGE),
            MarkdownBundleFileEntry("Vault/assets/guide.pdf", 120_000, MarkdownBundleFileKind.PDF),
        )
        val collapsed = initialCollapsedVaultFolders(files, "Vault", activeNotePath = "Vault/Chapters/Part1/Deep.md")
        assertTrue("Vault/assets" in collapsed)
        assertFalse("Vault/Chapters" in collapsed)
        assertFalse("Vault/Chapters/Part1" in collapsed)

        val defaultRows = buildVaultTreeRows(files, "Vault", collapsed)
        assertEquals(
            listOf(
                "Vault/assets" to 0,
                "Vault/Chapters" to 0,
                "Vault/Chapters/Part1" to 1,
                "Vault/Chapters/Part1/Deep.md" to 2,
                "Vault/Companion Note.md" to 0,
            ),
            defaultRows.map { it.path to it.depth },
        )

        val expandedAssets = buildVaultTreeRows(files, "Vault", collapsed - "Vault/assets")
        assertTrue(expandedAssets.any { it.path == "Vault/assets/diagram.png" && it.depth == 1 })
        assertTrue(expandedAssets.any { it.path == "Vault/assets/guide.pdf" && it.depth == 1 })
    }
}
