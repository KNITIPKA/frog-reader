package com.example.frogreader.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BookCoverOptimizerTest {

    @Test
    fun `targetDimensions preserves aspect ratio within bounding box`() {
        assertEquals(600 to 900, BookCoverOptimizer.targetDimensions(600, 900))
        assertEquals(900 to 1350, BookCoverOptimizer.targetDimensions(1800, 2700))
        assertEquals(900 to 600, BookCoverOptimizer.targetDimensions(3000, 2000))
        assertEquals(450 to 1350, BookCoverOptimizer.targetDimensions(1000, 3000))
    }

    @Test
    fun `animated GIF and SVG covers bypass transcoding untouched`() {
        val gif = "GIF89a\u0001\u0000\u0001\u0000".toByteArray(Charsets.ISO_8859_1)
        val svg = "  <svg xmlns='http://www.w3.org/2000/svg'></svg>".toByteArray()
        val xmlSvg = "<?xml version=\"1.0\"?><svg viewBox='0 0 10 10'/>".toByteArray()

        assertTrue(BookCoverOptimizer.isAnimatedGif(gif))
        assertTrue(BookCoverOptimizer.looksLikeSvg(svg))
        assertTrue(BookCoverOptimizer.looksLikeSvg(xmlSvg))
        assertFalse(BookCoverOptimizer.looksLikeSvg(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())))

        var called = 0
        val failIfCalled: (ByteArray) -> BookCoverOptimizer.EncodedImage? = {
            called++
            BookCoverOptimizer.EncodedImage(byteArrayOf(9), resized = true)
        }
        assertSame(gif, BookCoverOptimizer.optimizeWith(gif, failIfCalled))
        assertSame(svg, BookCoverOptimizer.optimizeWith(svg, failIfCalled))
        assertSame(xmlSvg, BookCoverOptimizer.optimizeWith(xmlSvg, failIfCalled))
        assertEquals(0, called)
    }

    @Test
    fun `keeps original bytes when non-resized output is not smaller or transcoding fails`() {
        val original = ByteArray(128) { it.toByte() }
        val larger = ByteArray(256) { 1 }
        val smaller = ByteArray(40) { 2 }

        assertSame(
            original,
            BookCoverOptimizer.optimizeWith(original) {
                BookCoverOptimizer.EncodedImage(larger, resized = false)
            },
        )
        assertArrayEquals(
            smaller,
            BookCoverOptimizer.optimizeWith(original) {
                BookCoverOptimizer.EncodedImage(smaller, resized = false)
            },
        )
        assertArrayEquals(
            larger,
            BookCoverOptimizer.optimizeWith(original) {
                BookCoverOptimizer.EncodedImage(larger, resized = true)
            },
        )
        assertSame(
            original,
            BookCoverOptimizer.optimizeWith(original) { throw IllegalStateException("decode failed") },
        )
    }

    @Test
    fun `detects already bounded WebP covers and rejects oversized or non-WebP headers`() {
        fun vp8Webp(width: Int, height: Int): ByteArray = ByteArray(30).apply {
            "RIFF".toByteArray(Charsets.ISO_8859_1).copyInto(this, 0)
            "WEBPVP8 ".toByteArray(Charsets.ISO_8859_1).copyInto(this, 8)
            this[23] = 0x9d.toByte()
            this[24] = 0x01.toByte()
            this[25] = 0x2a.toByte()
            this[26] = (width and 0xFF).toByte()
            this[27] = ((width ushr 8) and 0x3F).toByte()
            this[28] = (height and 0xFF).toByte()
            this[29] = ((height ushr 8) and 0x3F).toByte()
        }

        assertTrue(BookCoverOptimizer.isAlreadyBoundedWebp(vp8Webp(900, 1350)))
        assertTrue(BookCoverOptimizer.isAlreadyBoundedWebp(vp8Webp(600, 900)))
        assertFalse(BookCoverOptimizer.isAlreadyBoundedWebp(vp8Webp(1200, 1800)))
        assertFalse(BookCoverOptimizer.isAlreadyBoundedWebp(ByteArray(30) { 0xFF.toByte() }))
    }
}
