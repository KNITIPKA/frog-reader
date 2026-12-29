package com.example.frogreader.data

import com.example.frogreader.data.pdf.PdfPageSizeCache
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PdfPageSizeCacheTest {
    @get:Rule val temporary = TemporaryFolder()
    private val root get() = File(temporary.root, "sizes")
    private fun source(text: String = "%PDF-test") = File(temporary.root, "book.pdf").apply {
        writeText(text)
        setLastModified(1_000_000L)
    }

    @Test fun `sizes outlive the cache that wrote them`() {
        val key = PdfPageSizeCache(root).keyOf(source())!!
        assertNull(PdfPageSizeCache(root).read(key))
        PdfPageSizeCache(root).write(key, intArrayOf(595, 842, 842, 595))
        assertArrayEquals(intArrayOf(595, 842, 842, 595), PdfPageSizeCache(root).read(key))
    }

    @Test fun `a changed document has another name`() {
        val cache = PdfPageSizeCache(root)
        val key = cache.keyOf(source())
        assertNotEquals(key, cache.keyOf(source("%PDF-test with notes")))
        val file = source()
        assertEquals(key, cache.keyOf(file))
        file.setLastModified(2_000_000L)
        assertNotEquals(key, cache.keyOf(file))
        assertNull(cache.keyOf(File(temporary.root, "missing.pdf")))
    }

    @Test fun `a damaged record is not used`() {
        val cache = PdfPageSizeCache(root)
        val key = cache.keyOf(source())!!
        cache.write(key, intArrayOf(595, 842))
        File(root, key).writeBytes(byteArrayOf(0, 0, 0, 9, 1))
        assertNull(cache.read(key))
        File(root, key).writeBytes(byteArrayOf(1))
        assertNull(cache.read(key))
    }

    @Test fun `only the latest documents are kept`() {
        val cache = PdfPageSizeCache(root, maxEntries = 2)
        for (index in 1..3) {
            cache.write("key$index", intArrayOf(index, index))
            File(root, "key$index").setLastModified(index * 1_000_000L)
        }
        cache.write("key4", intArrayOf(4, 4))
        assertEquals(setOf("key3", "key4"), root.list()!!.toSet())
    }
}
