package com.example.frogreader.parser

import android.content.Context
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import com.example.frogreader.data.ChunkedContentCache
import com.example.frogreader.data.contentResourceExists
import com.example.frogreader.data.contentResourcesExist
import com.example.frogreader.data.model.BookContent
import com.example.frogreader.data.model.Chapter
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.parser.EpubArchiveImageRef
import com.example.frogreader.data.parser.EpubParser
import com.example.frogreader.data.parser.ReaderResourceLimits
import com.example.frogreader.ui.reader.EpubImageFetcher
import com.example.frogreader.ui.reader.EpubImageKeyer
import com.example.frogreader.ui.reader.EpubImageSourceMetadata
import com.example.frogreader.ui.reader.EpubImageStringMapper
import com.example.frogreader.ui.reader.PaginationCache
import com.example.frogreader.ui.reader.ReaderItem
import com.example.frogreader.ui.reader.buildReaderImageRequest
import com.example.frogreader.ui.reader.imageAspectRatio
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.mock
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubLazyImageTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `EpubArchiveImageRef formats and parses paths safely and rejects traversal`() {
        val epubPath = "/data/user/0/app/books/my #1 book%20(final)+v2.epub"
        val entryPath = "OEBPS/images/fig 1+a%b#c (кирилица).svg"
        val encoded = EpubArchiveImageRef.format(epubPath, entryPath)

        assertTrue(EpubArchiveImageRef.isArchiveRef(encoded))
        assertTrue(encoded.endsWith(".svg"))
        assertEquals(1, encoded.count { it == '#' })

        val parsed = requireNotNull(EpubArchiveImageRef.parse(encoded))
        assertEquals(epubPath, parsed.epubPath)
        assertEquals(entryPath, parsed.entryPath)
        assertTrue(parsed.isSvg)
        assertEquals("image/svg+xml", parsed.mimeType)
        assertEquals(encoded, parsed.canonicalRef)

        // Path traversal, malformed escapes, multiple fragments, and directories must be rejected.
        val invalid = listOf(
            "",
            "/regular/file/path.png",
            "epub-entry://",
            "epub-entry://only-epub-no-fragment",
            "epub-entry://#OEBPS/img.png",
            "epub-entry:///book.epub#",
            "epub-entry:///book.epub#a#b.png",
            "epub-entry:///book.epub#../secret.png",
            "epub-entry:///book.epub#OEBPS/../secret.png",
            "epub-entry:///book.epub#/abs/path.png",
            "epub-entry:///book.epub#C:/drive.png",
            "epub-entry:///book.epub#dir/trailing/",
            "epub-entry:///book.epub#bad%2gscape.png",
            "epub-entry:///book.epub#truncated%2",
            "epub-entry:///book.epub#nul%00byte.png",
            "epub-entry:///bad%00epub.epub#OEBPS/a.png",
            "epub-entry:///book.epub#back%5Cslash.png",
        )
        for (bad in invalid) {
            assertNull("Expected null for invalid ref: $bad", EpubArchiveImageRef.parse(bad))
        }
    }

    @Test
    fun `EPUB keeps archive images lazy while extracting embedded fonts and inline svgs`() {
        val epub = tempFolder.newFile("lazy-mixed.epub")
        val pngBytes = minimalPng(width = 400, height = 200)
        val jpgBytes = minimalJpeg(width = 300, height = 600)
        val svgEntry = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 250"><rect width="100" height="250"/></svg>"""
        val fontBytes = "OTTO".toByteArray() + ByteArray(64) { it.toByte() }

        ZipOutputStream(epub.outputStream()).use { zip ->
            fun entry(name: String, data: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
            entry("mimetype", "application/epub+zip".toByteArray())
            entry(
                "META-INF/container.xml",
                """<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""".toByteArray(),
            )
            entry(
                "OEBPS/content.opf",
                """
                <package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="3.0">
                  <metadata><dc:title>Lazy Images</dc:title><dc:language>en</dc:language></metadata>
                  <manifest>
                    <item id="css" href="style.css" media-type="text/css"/>
                    <item id="font" href="fonts/book.otf" media-type="font/otf"/>
                    <item id="p1" href="images/hero.png" media-type="image/png"/>
                    <item id="p2" href="images/photo.jpg" media-type="image/jpeg"/>
                    <item id="s1" href="images/plate.svg" media-type="image/svg+xml"/>
                    <item id="ch" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                  </manifest>
                  <spine><itemref idref="ch"/><itemref idref="s1"/></spine>
                </package>
                """.trimIndent().toByteArray(),
            )
            entry(
                "OEBPS/style.css",
                """@font-face { font-family: "LazyFont"; src: url(fonts/book.otf); } p { font-family: "LazyFont"; }""".toByteArray(),
            )
            entry("OEBPS/fonts/book.otf", fontBytes)
            entry("OEBPS/images/hero.png", pngBytes)
            entry("OEBPS/images/photo.jpg", jpgBytes)
            entry("OEBPS/images/plate.svg", svgEntry.toByteArray())
            entry(
                "OEBPS/ch1.xhtml",
                """
                <html xmlns="http://www.w3.org/1999/xhtml"><head><link rel="stylesheet" href="style.css"/></head><body>
                  <p>Text with images.</p>
                  <p><img src="images/hero.png" alt="Hero"/></p>
                  <p><img src="images/photo.jpg" alt="Photo"/></p>
                  <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 50 50"><circle cx="25" cy="25" r="20"/></svg>
                </body></html>
                """.trimIndent().toByteArray(),
            )
        }

        val imagesDir = tempFolder.newFolder("images")
        val content = EpubParser.parseContent(epub, imagesDir)

        // Font and inline <svg> are extracted to imagesDir; archive PNG/JPG/SVG are NOT!
        assertEquals(1, content.fonts.size)
        val extractedFont = File(content.fonts.single().path)
        assertTrue(extractedFont.isFile)
        assertEquals(imagesDir.canonicalFile, extractedFont.parentFile?.canonicalFile)

        val images = content.chapters.flatMap { it.elements }.filterIsInstance<ContentElement.Image>()
        assertEquals(4, images.size)
        val archiveImages = images.filter { EpubArchiveImageRef.isArchiveRef(it.path) }
        val extractedInlineSvgs = images.filter { !EpubArchiveImageRef.isArchiveRef(it.path) }
        assertEquals(3, archiveImages.size)
        assertEquals(1, extractedInlineSvgs.size)
        assertTrue(File(extractedInlineSvgs.single().path).isFile)

        val dirFiles = imagesDir.listFiles().orEmpty().map { it.name }.sorted()
        assertEquals(2, dirFiles.size)
        assertTrue(dirFiles.any { it.startsWith("font_v1_") })
        assertTrue(dirFiles.any { it.startsWith("svg_inline_") })
        assertTrue(dirFiles.none { it.startsWith("epub_") })

        // Verify lazy bytes & aspect ratio probing without decoding bitmaps
        val heroRef = archiveImages.single { it.altText == "Hero" }.path
        val photoRef = archiveImages.single { it.altText == "Photo" }.path
        val plateRef = archiveImages.single { it.path.endsWith("plate.svg") }.path

        assertArrayEquals(pngBytes, EpubArchiveImageRef.readBytes(heroRef))
        assertArrayEquals(jpgBytes, EpubArchiveImageRef.readBytes(photoRef))
        assertEquals(svgEntry, EpubArchiveImageRef.readBytes(plateRef)!!.decodeToString())

        assertEquals(0.5f, requireNotNull(imageAspectRatio(heroRef)), 0.001f)
        assertEquals(2.0f, requireNotNull(imageAspectRatio(photoRef)), 0.001f)
        assertEquals(2.5f, requireNotNull(imageAspectRatio(plateRef)), 0.001f)

        // Verify ChunkedContentCache round-trip & contentResourcesExist
        assertTrue(contentResourcesExist(content))
        val cache = ChunkedContentCache(tempFolder.newFolder("cache"))
        val directImagesDir = tempFolder.newFolder("direct-images")
        assertTrue(cache.saveEpubDirectly("lazy-book", epub, directImagesDir))
        val loaded = requireNotNull(cache.load("lazy-book", epub))
        assertTrue(contentResourcesExist(loaded))
        assertTrue(directImagesDir.listFiles().orEmpty().none { it.name.startsWith("epub_") })
    }

    @Test
    fun `Coil fetcher, keyer, mapper, and request builder serve EPUB archive images`() = runTest {
        val epub = tempFolder.newFile("coil-fetch.epub")
        val pngBytes = minimalPng(width = 64, height = 32)
        ZipOutputStream(epub.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/pic.png"))
            zip.write(pngBytes)
            zip.closeEntry()
        }

        val refString = EpubArchiveImageRef.format(epub.absolutePath, "OEBPS/pic.png")
        val context = mock(Context::class.java)
        val options = Options(context)
        val imageLoader = mock(ImageLoader::class.java)

        val mapped = EpubImageStringMapper().map(refString, options)
        assertNotNull(mapped)
        assertNull(EpubImageStringMapper().map("/plain/file.png", options))

        val key1 = EpubImageKeyer().key(mapped!!, options)
        assertTrue(key1.startsWith(refString))

        val request = buildReaderImageRequest(context, refString, 320, 160)
        assertEquals(mapped, request.data)
        assertEquals("$refString@320x160", request.memoryCacheKey)

        val fetcher = EpubImageFetcher.Factory().create(mapped, options, imageLoader)
        val result = fetcher.fetch() as SourceFetchResult
        assertEquals("image/png", result.mimeType)
        assertEquals(DataSource.DISK, result.dataSource)
        val meta = result.source.metadata as EpubImageSourceMetadata
        assertEquals(refString, meta.canonicalRef)
        assertEquals(epub.length(), meta.epubLength)
        assertEquals(epub.lastModified(), meta.epubLastModified)
        assertArrayEquals(pngBytes, result.source.source().readByteArray())

        // Missing entry throws IOException cleanly
        val missing = EpubArchiveImageRef.Parsed(epub.absolutePath, "OEBPS/missing.png")
        val failed = runCatching {
            EpubImageFetcher.Factory().create(missing, options, imageLoader).fetch()
        }.exceptionOrNull()
        assertTrue("Expected IOException, got $failed", failed is IOException)

        // Entry exceeding maxImageBytes is rejected cleanly
        val tightLimits = ReaderResourceLimits.DEFAULT.copy(maxImageBytes = 8L)
        val oversized = runCatching {
            EpubImageFetcher.Factory(tightLimits).create(mapped, options, imageLoader).fetch()
        }.exceptionOrNull()
        assertTrue("Expected IOException on limit violation, got $oversized", oversized is IOException)
    }

    @Test
    fun `PaginationCache signature and contentResourceExists track archive file and entry`() {
        val epub = tempFolder.newFile("sig.epub")
        ZipOutputStream(epub.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/a.png"))
            zip.write(minimalPng(10, 10))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("OEBPS/b.png"))
            zip.write(minimalPng(20, 10))
            zip.closeEntry()
        }

        val refA = EpubArchiveImageRef.format(epub.absolutePath, "OEBPS/a.png")
        val refB = EpubArchiveImageRef.format(epub.absolutePath, "OEBPS/b.png")
        assertTrue(contentResourceExists(refA))

        val sigA1 = PaginationCache.contentSignature(listOf(ReaderItem(0, ContentElement.Image(refA))))
        val sigA2 = PaginationCache.contentSignature(listOf(ReaderItem(0, ContentElement.Image(refA))))
        val sigB = PaginationCache.contentSignature(listOf(ReaderItem(0, ContentElement.Image(refB))))
        assertEquals(sigA1, sigA2)
        assertNotEquals(sigA1, sigB)

        // Mutating the EPUB file invalidates the pagination content signature
        ZipOutputStream(epub.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/a.png"))
            zip.write(minimalPng(99, 10) + ByteArray(32))
            zip.closeEntry()
        }
        val sigAfterEdit = PaginationCache.contentSignature(listOf(ReaderItem(0, ContentElement.Image(refA))))
        assertNotEquals(sigA1, sigAfterEdit)

        // Deleting the source EPUB causes contentResourceExists to fail
        assertTrue(epub.delete())
        assertFalse(contentResourceExists(refA))
        assertFalse(
            contentResourcesExist(
                BookContent(listOf(Chapter(null, listOf(ContentElement.Image(refA))))),
            ),
        )
    }

    private fun minimalPng(width: Int, height: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A))
        fun u32Be(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
        out.write(u32Be(13))
        out.write("IHDR".toByteArray())
        out.write(u32Be(width))
        out.write(u32Be(height))
        out.write(byteArrayOf(8, 2, 0, 0, 0, 0, 0, 0, 0))
        return out.toByteArray()
    }

    private fun minimalJpeg(width: Int, height: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
        out.write(byteArrayOf(0xFF.toByte(), 0xC0.toByte(), 0x00, 0x0B, 0x08))
        out.write(byteArrayOf((height ushr 8).toByte(), height.toByte()))
        out.write(byteArrayOf((width ushr 8).toByte(), width.toByte()))
        out.write(byteArrayOf(1, 1, 0x11, 0))
        out.write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
        return out.toByteArray()
    }
}
