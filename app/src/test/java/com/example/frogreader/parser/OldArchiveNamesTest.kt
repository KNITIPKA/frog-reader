package com.example.frogreader.parser

import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.parser.BookParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OldArchiveNamesTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun `an FB2 zipped under a Cyrillic DOS name opens`() {
        val source = temporary.newFile("book.zip")
        ZipOutputStream(source.outputStream(), Charset.forName("IBM866")).use { zip ->
            zip.putNextEntry(ZipEntry("\u041a\u043d\u0438\u0433\u0430.fb2"))
            zip.write("<?xml version=\"1.0\"?><FictionBook><body><section><p>Text</p></section></body></FictionBook>".toByteArray())
        }
        val (format, stored) = BookParsers.detectAndStore(source, temporary.newFolder(), "id", "book.zip")
        assertEquals(BookFormat.FB2, format)
        assertEquals("\u041a\u043d\u0438\u0433\u0430.fb2", BookParsers.findZippedFb2EntryName(stored))
        assertTrue(BookParsers.openFb2InputStream(stored).use { it.readBytes() }.decodeToString().contains("Text"))
    }
}
