package com.example.frogreader.data

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.frogreader.data.backup.BackupArchive
import com.example.frogreader.data.db.DatabaseManager
import com.example.frogreader.data.model.BackupMode
import com.example.frogreader.data.model.BackupSettings
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.ui.reader.contrastRatio
import com.example.frogreader.ui.reader.pdf.pdfPageColorStyle
import com.example.frogreader.ui.reader.readerColors
import com.example.frogreader.ui.theme.isDark
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.file.Files

class PdfReaderSettingsTest {
    @Test
    fun `PDF reading stays continuous for new and older saved settings`() {
        assertFalse(ReaderSettings.defaultFor(BookFormat.PDF).pdfSinglePage)
        val restored = Json.decodeFromString<ReaderSettings>(
            """{"readingMode":"PAGES","pageTurnAnimation":"SLIDE","fontSizeSp":22}""",
        )
        assertFalse(restored.pdfSinglePage)
        assertNull(restored.pdfTheme)
        assertEquals(ReadingMode.PAGES, restored.readingMode)
        assertEquals(PageTurnAnimation.SLIDE, restored.pageTurnAnimation)
        assertEquals(22f, restored.fontSizeSp)
        assertFalse(Json.decodeFromString<BackupSettings>("{}").reader.pdfSinglePage)
        assertEquals(AppTheme.SEPIA,
            Json.decodeFromString<ReaderSettings>("""{"pdfBackground":"SEPIA"}""").pdfTheme)
    }

    @Test
    fun `per-book PDF mode and theme survive SQLite backup roundtrips`() = runTest {
        val srcRoot = Files.createTempDirectory("pdf_settings_src").toFile()
        val dstRoot = Files.createTempDirectory("pdf_settings_dst").toFile()
        try {
            for (singlePage in listOf(false, true)) for (background in AppTheme.entries) {
                val settings = ReaderSettings(
                    pdfSinglePage = singlePage,
                    pdfTheme = background,
                    readingMode = ReadingMode.SCROLL,
                    pageTurnAnimation = PageTurnAnimation.NONE,
                )
                StoreFixture.seed(
                    srcRoot,
                    books = listOf(
                        Book(
                            id = "pdf", title = "PDF", format = BookFormat.PDF, addedAtMillis = 1,
                            readerSettings = settings,
                        )
                    ),
                )
                val backup = BackupSettings(reader = settings)
                val out = ByteArrayOutputStream()
                BackupArchive.write(out, srcRoot, backup, BackupMode.DATA, "test", 1L)
                val restored = BackupArchive.restore(out.toByteArray().inputStream(), dstRoot)
                assertEquals(backup, restored.settings)
                val ctx = org.mockito.Mockito.mock(android.content.Context::class.java).also {
                    org.mockito.Mockito.`when`(it.filesDir).thenReturn(dstRoot)
                    org.mockito.Mockito.`when`(it.cacheDir).thenReturn(dstRoot)
                }
                assertEquals(settings, BookRepository(ctx).bookById("pdf")!!.readerSettings)
                assertEquals(backup, Json.decodeFromString<BackupSettings>(Json.encodeToString(backup)))
            }
        } finally {
            DatabaseManager.closeAndDeleteForFilesRoot(srcRoot)
            DatabaseManager.closeAndDeleteForFilesRoot(dstRoot)
            srcRoot.deleteRecursively()
            dstRoot.deleteRecursively()
        }
    }

    @Test
    fun `PDF mode and reflowable page settings are independent`() {
        val initial = ReaderSettings(readingMode = ReadingMode.SCROLL, pageTurnAnimation = PageTurnAnimation.NONE)
        val changed = initial.copy(pdfSinglePage = true)
        assertTrue(changed.pdfSinglePage)
        assertEquals(initial.readingMode, changed.readingMode)
        assertEquals(initial.pageTurnAnimation, changed.pageTurnAnimation)
        assertEquals(initial, changed.copy(pdfSinglePage = false))
    }

    @Test
    fun `PDF page color style activates only when inverted and keeps legible dark selection`() {
        fun screenBlend(dst: Color, src: Color): Color = Color(
            red = (dst.red + src.red - dst.red * src.red).coerceIn(0f, 1f),
            green = (dst.green + src.green - dst.green * src.green).coerceIn(0f, 1f),
            blue = (dst.blue + src.blue - dst.blue * src.blue).coerceIn(0f, 1f),
            alpha = 1f,
        )

        for (theme in AppTheme.entries) {
            val colors = readerColors(theme)
            val off = pdfPageColorStyle(colors, invert = false)
            assertFalse(off.invert)

            val auto = pdfPageColorStyle(colors, invert = theme.isDark())
            assertEquals(theme.isDark(), auto.invert)
            if (theme.isDark()) {
                assertEquals(colors.background.toArgb(), auto.paperColor)
                assertEquals(colors.text.toArgb(), auto.inkColor)
                val sel = Color(auto.selectionColor)
                val contrast = contrastRatio(screenBlend(colors.text, sel), screenBlend(colors.background, sel))
                assertTrue("Expected >= 4.6 selection contrast for $theme, got $contrast", contrast >= 4.6f)
            }
        }
    }
}
