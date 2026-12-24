package com.example.frogreader.reader

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.util.Size
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.db.DatabaseManager
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.LINK_TAG
import com.example.frogreader.data.model.MARKDOWN_UNRESOLVED_LINK_TAG
import com.example.frogreader.data.parser.MARKDOWN_BUNDLE_ATTACHMENT_LINK_PREFIX
import com.example.frogreader.data.parser.markdownBundleLinkSource
import com.example.frogreader.ui.reader.bundlePdfPageIndex
import com.example.frogreader.ui.reader.parseMarkdownBase
import com.example.frogreader.ui.reader.parseMarkdownCanvas
import com.example.frogreader.ui.reader.pdf.openSandboxedPdfDocument
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 28)
class MarkdownBundleIntegrationTest {
    @Test(timeout = 60_000)
    fun importedBundleResolvesLinksAndRendersAnAttachedPdfPage() = runBlocking(Dispatchers.IO) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue("Requires the debug application ID", app.packageName.endsWith(".debug"))
        // The real provider sees only this temporary fixture under its existing cache root.
        val root = File(app.cacheDir, "shared-books/bundle-qa-${UUID.randomUUID()}").apply { check(mkdirs()) }
        val context = object : ContextWrapper(app) {
            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
            override fun getSystemService(name: String): Any? =
                if (name == Context.APPWIDGET_SERVICE) null else super.getSystemService(name)
        }
        val repository = BookRepository(context)
        try {
            val source = File(root, "Колекція.zip")
            val pdf = twoPagePdf()
            writeCollection(source, pdf)
            val originalZip = source.readBytes()
            val bundle = repository.importBook(Uri.fromFile(source))
            assertEquals(BookFormat.MD, bundle.format)
            assertTrue(bundle.isMarkdownBundle)
            assertEquals(listOf("Проєкт/Notes/Details.md", ENTRY_NOTE), repository.markdownBundleNotes(bundle))

            val content = repository.loadContent(bundle)
            val chapter = content.chapters.single { it.title == "Start" }
            val paragraphs = chapter.elements.filterIsInstance<ContentElement.Paragraph>()
            val detailsLink = paragraphs.single { it.text.text == "Details" }.text.let {
                it.getStringAnnotations(LINK_TAG, 0, it.length).single().item
            }
            val (detailsChapter, detailsAnchor) = requireNotNull(content.linkTargets[detailsLink])
            assertEquals("Details", content.chapters[detailsChapter].title)
            assertEquals("Excerpt", (content.chapters[detailsChapter].elements[detailsAnchor] as ContentElement.Heading).text)

            val attachments = chapter.publisherBoxes.mapNotNull { it.boxMeta }
                .filter { it.embedKind?.startsWith("bundle-") == true }.associate { it.embedKind to it.embedTarget }
            val embeddedPdf = requireNotNull(attachments["bundle-pdf"])
            val ordinaryPdf = paragraphs.single { it.text.text == "Open PDF" }.text.let {
                it.getStringAnnotations(MARKDOWN_UNRESOLVED_LINK_TAG, 0, it.length).single().item
            }
            assertEquals("${MARKDOWN_BUNDLE_ATTACHMENT_LINK_PREFIX}bundle-pdf:$embeddedPdf", ordinaryPdf)
            assertEquals("Проєкт/Assets/Guide.pdf" to "page=2", markdownBundleLinkSource(embeddedPdf, ""))

            val canvas = repository.withMarkdownBundleAttachment(bundle, requireNotNull(attachments["bundle-canvas"])) {
                parseMarkdownCanvas(it.readText())
            }
            assertEquals("Canvas text", canvas.nodes.single().label)
            val baseSource = repository.withMarkdownBundleAttachment(bundle, requireNotNull(attachments["bundle-base"])) {
                it.readText()
            }
            val table = parseMarkdownBase(baseSource, repository.markdownBundleBaseNotes(bundle)).single()
            assertEquals(listOf(listOf("Details", "open")), table.rows)

            val existing = File(root, "Standalone.md").apply { writeText("# Standalone\n\n## Section\n\nAlready imported.") }
            val standalone = repository.importBook(Uri.fromFile(existing))
            val reference = "wiki:Standalone#Section"
            assertEquals(null, repository.resolveMarkdownBundleLinkedNote(bundle, ENTRY_NOTE, reference))
            repository.linkMarkdownBundleNote(bundle, ENTRY_NOTE, reference, standalone)
            assertEquals(standalone.id, repository.resolveMarkdownBundleLinkedNote(bundle, ENTRY_NOTE, reference)?.id)
            assertEquals(standalone.fileName, repository.bookById(standalone.id)?.fileName)
            assertEquals(listOf("Проєкт/Notes/Details.md", ENTRY_NOTE), repository.markdownBundleNotes(bundle))

            val newNote = File(root, "New note.md").apply { writeText("# New note\n\nAdded locally.") }
            val added = repository.attachMarkdownBundleNote(bundle, ENTRY_NOTE, "wiki:New note", Uri.fromFile(newNote))
            val updated = requireNotNull(repository.bookById(bundle.id))
            assertNotEquals(bundle.fileName, updated.fileName)
            assertTrue(added in repository.markdownBundleNotes(updated))
            val navigationKey = requireNotNull(repository.markdownBundleNavigationKey(updated, ENTRY_NOTE, "wiki:New note"))
            assertEquals(added, markdownBundleLinkSource(navigationKey, "").first)
            assertArrayEquals(originalZip, source.readBytes())

            val scratch = repository.withMarkdownBundleAttachment(updated, embeddedPdf) { file ->
                assertArrayEquals(pdf, file.readBytes())
                val uri = FileProvider.getUriForFile(app, "${app.packageName}.bookfiles", file)
                val pageIndex = bundlePdfPageIndex(markdownBundleLinkSource(embeddedPdf, "").second)
                withTimeout(20_000) {
                    openSandboxedPdfDocument(app, uri, null).use { document ->
                        assertEquals(2, document.pageCount)
                        document.getPageBitmapSource(pageIndex).use { bitmapSource ->
                            val bitmap = bitmapSource.getBitmap(Size(40, 50))
                            try {
                                assertEquals(Color.BLUE, bitmap.getPixel(20, 25))
                            } finally {
                                bitmap.recycle()
                            }
                        }
                    }
                }
                file
            }
            assertFalse("Attachment scratch file must be removed after its callback", scratch.exists())
        } finally {
            withContext(NonCancellable) {
                repository.awaitContentCacheWrites()
                repository.releaseContentCache()
                DatabaseManager.closeForFilesRoot(context.filesDir)
                root.deleteRecursively()
            }
        }
    }

    private fun writeCollection(file: File, pdf: ByteArray) {
        ZipOutputStream(file.outputStream()).use { zip ->
            fun entry(path: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
            fun text(path: String, value: String) = entry(path, value.trimIndent().encodeToByteArray())

            text(
                ENTRY_NOTE,
                """
                # Start

                [Details](Notes/Details.md#Excerpt)

                [[New note]]

                [[Standalone#Section]]

                [Open PDF](Assets/Guide.pdf#page=2)

                ![[Assets/Guide.pdf#page=2]]

                ![[Assets/Board.canvas]]

                ![[Assets/List.base]]
                """,
            )
            text(
                "Проєкт/Notes/Details.md",
                """
                ---
                status: open
                ---
                # Details

                ## Excerpt
                Text.
                """,
            )
            entry("Проєкт/Assets/Guide.pdf", pdf)
            text(
                "Проєкт/Assets/Board.canvas",
                """{"nodes":[{"id":"one","type":"text","x":0,"y":0,"width":180,"height":90,"text":"Canvas text"}]}""",
            )
            text(
                "Проєкт/Assets/List.base",
                """
                filters: 'status == "open"'
                views:
                  - type: table
                    order:
                      - file.name
                      - status
                """,
            )
        }
    }

    private fun twoPagePdf(): ByteArray {
        val document = PdfDocument()
        try {
            listOf(Color.RED, Color.BLUE).forEachIndexed { index, color ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(80, 100, index + 1).create())
                page.canvas.drawColor(color)
                document.finishPage(page)
            }
            return ByteArrayOutputStream().also(document::writeTo).toByteArray()
        } finally {
            document.close()
        }
    }

    private companion object {
        const val ENTRY_NOTE = "Проєкт/Start.md"
    }
}
