package com.example.frogreader.ui.library

import com.example.frogreader.data.parser.MarkdownBundleArchive
import com.example.frogreader.data.parser.MarkdownBundleFileEntry
import com.example.frogreader.data.parser.MarkdownBundleFileKind
import com.example.frogreader.data.parser.MarkdownBundleInventory
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownBundlePresentationTest {
    @Test fun `a single same-name wrapper is presentation root with canonical child paths`() {
        val notes = listOf("Café/Readme.md", "Café/Project/Notes.md")
        val root = markdownBundlePresentationRoot(notes, "Cafe\u0301")

        assertEquals("Café", root)
        assertEquals(
            listOf(MarkdownBundleChild("Café/Project", true), MarkdownBundleChild("Café/Readme.md", false)),
            markdownBundleChildren(notes, root),
        )
        assertEquals("Café/Project", markdownBundleVisibleFolder(notes, root, "Café/Project/Removed"))
        assertEquals(root, markdownBundleVisibleFolder(notes, root, "Café/Removed"))
    }

    @Test fun `substantive top-level folders and sibling notes remain visible`() {
        assertEquals("", markdownBundlePresentationRoot(listOf("Project/Readme.md"), "Collection"))
        assertEquals("", markdownBundlePresentationRoot(listOf("Project/Readme.md", "Root.md"), "Project"))
        assertEquals("", markdownBundlePresentationRoot(listOf("Project/Readme.md", "Projects/Other.md"), "Project"))
    }

    @Test fun `all children exposes subfolders with note and file counts alongside notes and assets`() {
        val files = listOf(
            MarkdownBundleFileEntry("Vault/Obsidian-Parity-Test.md", 12_400, MarkdownBundleFileKind.NOTE),
            MarkdownBundleFileEntry("Vault/Companion Note.md", 1_800, MarkdownBundleFileKind.NOTE),
            MarkdownBundleFileEntry("Vault/assets/diagram.png", 84_000, MarkdownBundleFileKind.IMAGE),
            MarkdownBundleFileEntry("Vault/assets/manual.pdf", 420_000, MarkdownBundleFileKind.PDF),
            MarkdownBundleFileEntry("Vault/notes/sub/Deep.md", 900, MarkdownBundleFileKind.NOTE),
            MarkdownBundleFileEntry("Vault/board.canvas", 3_200, MarkdownBundleFileKind.CANVAS),
        )
        val root = markdownBundleAllPresentationRoot(files, "Vault")
        assertEquals("Vault", root)

        val rootItems = markdownBundleAllChildren(files, root)
        assertEquals(
            listOf("Vault/assets", "Vault/notes", "Vault/Companion Note.md", "Vault/Obsidian-Parity-Test.md", "Vault/board.canvas"),
            rootItems.map { it.path },
        )
        assertEquals(0, rootItems[0].nestedNoteCount)
        assertEquals(2, rootItems[0].nestedOtherFileCount)
        assertEquals(1, rootItems[1].nestedNoteCount)
        assertEquals(0, rootItems[1].nestedOtherFileCount)

        val assetItems = markdownBundleAllChildren(files, "Vault/assets")
        assertEquals(listOf("Vault/assets/diagram.png", "Vault/assets/manual.pdf"), assetItems.map { it.path })
    }

    @Test fun `search finds notes and nested assets with notes ranked first`() {
        val files = listOf(
            MarkdownBundleFileEntry("Vault/Obsidian-Parity-Test.md", 12_400, MarkdownBundleFileKind.NOTE),
            MarkdownBundleFileEntry("Vault/assets/parity-diagram.png", 44_000, MarkdownBundleFileKind.IMAGE),
            MarkdownBundleFileEntry("Vault/assets/audio.mp3", 920_000, MarkdownBundleFileKind.AUDIO),
        )
        val hits = markdownBundleSearchItems(files, "Vault", "parity")
        assertEquals(
            listOf("Vault/Obsidian-Parity-Test.md", "Vault/assets/parity-diagram.png"),
            hits.map { it.path },
        )
    }

    @Test fun `file kinds are told by the ending`() {
        assertEquals(MarkdownBundleFileKind.NOTE, MarkdownBundleArchive.fileKind("Note.md"))
        assertEquals(MarkdownBundleFileKind.IMAGE, MarkdownBundleArchive.fileKind("assets/photo.webp"))
        assertEquals(MarkdownBundleFileKind.PDF, MarkdownBundleArchive.fileKind("docs/ref.PDF"))
        assertEquals(MarkdownBundleFileKind.AUDIO, MarkdownBundleArchive.fileKind("audio/clip.m4a"))
        assertEquals(MarkdownBundleFileKind.VIDEO, MarkdownBundleArchive.fileKind("video/demo.mp4"))
        assertEquals(MarkdownBundleFileKind.CANVAS, MarkdownBundleArchive.fileKind("map.canvas"))
        assertEquals(MarkdownBundleFileKind.BASE, MarkdownBundleArchive.fileKind("books.base"))
        assertEquals(MarkdownBundleFileKind.OTHER, MarkdownBundleArchive.fileKind("data.json"))
    }

    @Test fun `bundle folder count ignores the wrapper folder and counts nested directories`() {
        val inventory = MarkdownBundleInventory(
            notes = listOf("Vault/Note.md", "Vault/Chapters/Part1/Ch1.md"),
            files = listOf(
                MarkdownBundleFileEntry("Vault/Note.md", 100, MarkdownBundleFileKind.NOTE),
                MarkdownBundleFileEntry("Vault/Chapters/Part1/Ch1.md", 200, MarkdownBundleFileKind.NOTE),
                MarkdownBundleFileEntry("Vault/assets/pic.png", 300, MarkdownBundleFileKind.IMAGE),
            ),
        )
        assertEquals(3, countBundleFolders(inventory, "Vault"))
    }
}
