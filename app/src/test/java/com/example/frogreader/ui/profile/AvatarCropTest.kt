package com.example.frogreader.ui.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarCropTest {
    @Test
    fun `initial portrait and landscape crops fill the circle`() {
        assertEquals(AvatarCropPixels(500, 0, 1000), AvatarCrop().pixels(2000, 1000))
        assertEquals(AvatarCropPixels(0, 500, 1000), AvatarCrop().pixels(1000, 2000))
    }

    @Test
    fun `drag follows finger and is independent of preview size`() {
        val crop = AvatarCrop(zoom = 2f)
        val small = crop.moved(2000, 1000, 200f, 20f, -10f, 1f)
        val large = crop.moved(2000, 1000, 400f, 40f, -20f, 1f)
        assertEquals(small, large)
        assertEquals(AvatarCropPixels(700, 275, 500), small.pixels(2000, 1000))
    }

    @Test
    fun `extreme pan and zoom never reveal empty edges`() {
        for ((width, height) in listOf(1000 to 2000, 2000 to 1000, 513 to 513, 1 to 2048)) {
            for (zoom in listOf(0.1f, 1f, 2.3f, 5f, 100f)) {
                for (position in listOf(-10f, 0f, 0.5f, 1f, 10f)) {
                    val rect = AvatarCrop(position, position, zoom).pixels(width, height)
                    assertTrue(rect.side > 0)
                    assertTrue(rect.left >= 0 && rect.top >= 0)
                    assertTrue(rect.left + rect.side <= width)
                    assertTrue(rect.top + rect.side <= height)
                }
            }
        }
    }

    @Test
    fun `zoom out recenters crop when image edges are reached`() {
        val crop = AvatarCrop(0f, 1f, 5f).constrained(1000, 1000)
        assertEquals(AvatarCropPixels(0, 800, 200), crop.pixels(1000, 1000))
        assertEquals(AvatarCropPixels(0, 0, 1000), crop.copy(zoom = 1f).pixels(1000, 1000))
    }

    @Test
    fun `zooming keeps the point under the fingers in place`() {
        val viewport = 400f
        val focusX = 120f
        val focusY = -60f
        fun under(crop: AvatarCrop): Pair<Float, Float> {
            val side = 1000f / crop.zoom / viewport
            return crop.centerX * 2000 + focusX * side to crop.centerY * 1000 + focusY * side
        }
        val before = AvatarCrop(zoom = 1.5f)
        val after = before.moved(2000, 1000, viewport, 0f, 0f, 1.6f, focusX, focusY)
        assertEquals(2.4f, after.zoom, .001f)
        assertEquals(under(before).first, under(after).first, .5f)
        assertEquals(under(before).second, under(after).second, .5f)
        // The other way round it comes back to the same place.
        val back = after.moved(2000, 1000, viewport, 0f, 0f, 1 / 1.6f, focusX, focusY)
        assertEquals(before.centerX, back.centerX, .001f)
        assertEquals(before.centerY, back.centerY, .001f)
    }

    @Test
    fun `zoom control covers the whole range evenly and returns what it set`() {
        for (step in 0..10) {
            val crop = AvatarCrop().closer(step / 10f, 1000, 1500)
            assertEquals(step / 10f, crop.closeness, .001f)
        }
        assertEquals(1f, AvatarCrop().closer(0f, 1000, 1500).zoom, .001f)
        assertEquals(5f, AvatarCrop().closer(1f, 1000, 1500).zoom, .001f)
        assertTrue(AvatarCrop().untouched)
        assertTrue(!AvatarCrop(zoom = 1.2f).untouched && !AvatarCrop(centerY = .4f).untouched)
    }

    @Test
    fun `a photo pulled past its edge resists and is caught where it is`() {
        val far = AvatarCrop(1.2f, .5f, 9f)
        val shown = far.stretched(1000, 1000)
        val edge = far.constrained(1000, 1000)
        assertTrue(shown.centerX > edge.centerX && shown.centerX < far.centerX)
        assertTrue(shown.zoom > edge.zoom && shown.zoom < far.zoom)
        val caught = shown.released(1000, 1000)
        assertEquals(far.centerX, caught.centerX, .001f)
        assertEquals(far.zoom, caught.zoom, .01f)
        // Inside its bounds it follows the finger exactly.
        val inside = AvatarCrop(.45f, .55f, 2f)
        assertEquals(inside, inside.stretched(1000, 1000))
    }

    @Test
    fun `turning keeps the same part of the photo in the circle`() {
        val start = AvatarCrop(.3f, .6f, 2f)
        var crop = start
        repeat(4) {
            assertEquals(.3f, crop.source.x, .0001f)
            assertEquals(.6f, crop.source.y, .0001f)
            crop = crop.turnedLeft()
        }
        assertEquals(start.turns, crop.turns)
        assertEquals(start.centerX, crop.centerX, .0001f)
        assertTrue(!AvatarCrop().turnedLeft().untouched)
    }
}
