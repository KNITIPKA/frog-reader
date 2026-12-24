package com.example.frogreader.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RustGrainTest {
    @Test
    fun `grain keeps the color of the surface and is the same every time`() {
        assertTrue(RustBridge.shared.isAvailable)
        val tile = RustGrainNative.tile(384, .74f, 1.97f)!!
        assertEquals(384 * 384, tile.size)
        assertEquals(128.0, tile.map { it.toInt() and 0xFF }.average(), .2)
        assertArrayEquals(tile, RustGrainNative.tile(384, .74f, 1.97f))
    }

    @Test
    fun `senseless requests give nothing`() {
        assertNull(RustGrainNative.tile(-1, .7f, 2f))
        assertNull(RustGrainNative.tile(384, 2f, 1f))
    }
}
