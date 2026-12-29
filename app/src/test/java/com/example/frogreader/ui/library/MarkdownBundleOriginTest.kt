package com.example.frogreader.ui.library

import com.example.frogreader.R
import com.example.frogreader.data.FolderScanner
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_INCLUDE_PDFS_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_METADATA_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_ORIGIN_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_SOURCE_DOC_ID_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_SOURCE_TREE_URI_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_SYNCED_AT_KEY
import com.example.frogreader.data.model.MarkdownBundleOrigin
import com.example.frogreader.data.parser.MarkdownBundleFileEntry
import com.example.frogreader.data.parser.MarkdownBundleFileKind
import com.example.frogreader.ui.reader.MarkdownBundleAttachmentKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownBundleOriginTest {

    @Test
    fun legacyMdzipDefaultsToMdzipOriginAndCannotRefresh() {
        val book = Book(
            id = "b1",
            title = "Archive",
            format = BookFormat.MD,
            fileName = "b1.mdzip",
            addedAtMillis = 1L,
            additionalMetadata = mapOf(MARKDOWN_BUNDLE_METADATA_KEY to "1"),
        )
        assertTrue(book.isMarkdownBundle)
        assertEquals(MarkdownBundleOrigin.MDZIP, book.markdownBundleOrigin)
        assertFalse(book.canRefreshMarkdownBundleFromFolder)
        assertTrue(book.publishedMetadata.isEmpty())
    }

    @Test
    fun vaultAndFolderBundleExposeSourceMetadataAndHideInternalKeys() {
        val vault = Book(
            id = "v1",
            title = "Second Brain",
            format = BookFormat.MD,
            fileName = "v1.mdzip",
            addedAtMillis = 1L,
            additionalMetadata = mapOf(
                MARKDOWN_BUNDLE_METADATA_KEY to "1",
                MARKDOWN_BUNDLE_ORIGIN_KEY to MarkdownBundleOrigin.VAULT.wireValue,
                MARKDOWN_BUNDLE_SOURCE_TREE_URI_KEY to "content://com.android.externalstorage.documents/tree/primary%3AVault",
                MARKDOWN_BUNDLE_SOURCE_DOC_ID_KEY to "primary:Vault",
                MARKDOWN_BUNDLE_INCLUDE_PDFS_KEY to "0",
                MARKDOWN_BUNDLE_SYNCED_AT_KEY to "1700000000000",
                "custom_prop" to "visible",
            ),
        )
        assertEquals(MarkdownBundleOrigin.VAULT, vault.markdownBundleOrigin)
        assertTrue(vault.canRefreshMarkdownBundleFromFolder)
        assertFalse(vault.markdownBundleIncludePdfs)
        assertEquals(1700000000000L, vault.markdownBundleSyncedAtMillis)
        assertEquals(mapOf("custom_prop" to "visible"), vault.publishedMetadata)

        val bundle = vault.copy(
            additionalMetadata = vault.additionalMetadata +
                (MARKDOWN_BUNDLE_ORIGIN_KEY to MarkdownBundleOrigin.BUNDLE.wireValue),
        )
        assertEquals(MarkdownBundleOrigin.BUNDLE, bundle.markdownBundleOrigin)
    }

    @Test
    fun singleMarkdownFileHasNullBundleOrigin() {
        val note = Book(id = "n1", title = "Note", format = BookFormat.MD, fileName = "n1.md", addedAtMillis = 1L)
        assertFalse(note.isMarkdownBundle)
        assertNull(note.markdownBundleOrigin)
        assertFalse(note.canRefreshMarkdownBundleFromFolder)
    }

    @Test
    fun folderScannerRecognizesMdzipAlongsideSupportedFormats() {
        assertEquals(BookFormat.MD, FolderScanner.inferFormat("Notes.mdzip"))
        assertEquals(BookFormat.MD, FolderScanner.inferFormat("Notes.MDZIP"))
        assertEquals(BookFormat.MD, FolderScanner.inferFormat("readme.md"))
        assertEquals(BookFormat.EPUB, FolderScanner.inferFormat("book.epub"))
        assertEquals(BookFormat.FB2, FolderScanner.inferFormat("book.fb2.zip"))
        assertNull(FolderScanner.inferFormat("photo.png"))
    }

    @Test
    fun eachLibraryEntryKeepsItsOwnPattern() {
        val ids = listOf("vault", "notebook", "journal", "archive", "letters", "travel")
        val patterns = ids.associateWith(::vaultPattern)
        assertEquals(patterns, ids.reversed().associateWith(::vaultPattern))
        assertEquals(ids.size, patterns.values.distinct().size)
    }

    @Test
    fun coversIdentifyMarkdownAndZipArchives() {
        assertEquals(".md", vaultCoverExtension(MarkdownBundleOrigin.VAULT))
        assertEquals(".md", vaultCoverExtension(MarkdownBundleOrigin.BUNDLE))
        assertEquals(".md.zip", vaultCoverExtension(MarkdownBundleOrigin.MDZIP))
    }

    @Test
    fun originResourceMappingsStayDistinct() {
        assertEquals(MarkdownBundleOrigin.entries.size, MarkdownBundleOrigin.entries.map(::vaultCoverIcon).distinct().size)

        assertEquals(R.string.markdown_vault_badge, markdownOriginBadgeRes(MarkdownBundleOrigin.VAULT))
        assertEquals(R.string.markdown_bundle_badge, markdownOriginBadgeRes(MarkdownBundleOrigin.BUNDLE))
        assertEquals(R.string.markdown_mdzip_badge, markdownOriginBadgeRes(MarkdownBundleOrigin.MDZIP))

        assertEquals(R.string.markdown_vault_format_label, markdownOriginFormatLabelRes(MarkdownBundleOrigin.VAULT))
        assertEquals(R.string.markdown_bundle_format_label, markdownOriginFormatLabelRes(MarkdownBundleOrigin.BUNDLE))
        assertEquals(R.string.markdown_mdzip_format_label, markdownOriginFormatLabelRes(MarkdownBundleOrigin.MDZIP))
    }

    @Test
    fun routesPdfCanvasBaseNativelyAndResolvesMimeTypesForExternalApps() {
        val pdf = MarkdownBundleFileEntry("docs/paper.pdf", 1024L, MarkdownBundleFileKind.PDF)
        val canvas = MarkdownBundleFileEntry("boards/map.canvas", 512L, MarkdownBundleFileKind.CANVAS)
        val base = MarkdownBundleFileEntry("tables/books.base", 256L, MarkdownBundleFileKind.BASE)
        val audio = MarkdownBundleFileEntry("audio/voice.mp3", 4096L, MarkdownBundleFileKind.AUDIO)
        val video = MarkdownBundleFileEntry("video/clip.mp4", 8192L, MarkdownBundleFileKind.VIDEO)

        assertEquals(MarkdownBundleAttachmentKind.PDF, markdownBundleNativeAttachmentFor(pdf)?.kind)
        assertEquals(MarkdownBundleAttachmentKind.CANVAS, markdownBundleNativeAttachmentFor(canvas)?.kind)
        assertEquals(MarkdownBundleAttachmentKind.BASE, markdownBundleNativeAttachmentFor(base)?.kind)
        assertNull(markdownBundleNativeAttachmentFor(audio))
        assertNull(markdownBundleNativeAttachmentFor(video))

        assertEquals("audio/mpeg", resolveMarkdownBundleExternalMimeType("voice.mp3", MarkdownBundleFileKind.AUDIO))
        assertEquals("audio/flac", resolveMarkdownBundleExternalMimeType("song.flac", MarkdownBundleFileKind.AUDIO))
        assertEquals("video/mp4", resolveMarkdownBundleExternalMimeType("clip.mp4", MarkdownBundleFileKind.VIDEO))
        assertEquals("video/x-matroska", resolveMarkdownBundleExternalMimeType("movie.mkv", MarkdownBundleFileKind.VIDEO))
        assertEquals("application/pdf", resolveMarkdownBundleExternalMimeType("paper.pdf", MarkdownBundleFileKind.PDF))
        assertEquals("audio/*", resolveMarkdownBundleExternalMimeType("unknown.audiox", MarkdownBundleFileKind.AUDIO))
        assertEquals("video/*", resolveMarkdownBundleExternalMimeType("unknown.videox", MarkdownBundleFileKind.VIDEO))
    }
}
