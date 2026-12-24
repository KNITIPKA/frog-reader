/* Copyright 2026 FrogReader contributors. Licensed under the Apache License, Version 2.0. */
package androidx.pdf.view

import android.graphics.Color
import androidx.core.graphics.ColorUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PdfPageColorStyleTest {
    private val duskPaper = 0xFF16161D.toInt()
    private val duskInk = 0xFFC8C8C8.toInt()
    private val midnightPaper = 0xFF000000.toInt()
    private val midnightInk = 0xFFE8EDE7.toInt()

    @Test
    fun defaultStyleHasNoColorFilterAndInvertedStyleProducesFilter() {
        assertNull(PdfPageColorStyle.Default.toColorFilter())
        assertNotNull(
            PdfPageColorStyle(
                invert = true,
                paperColor = duskPaper,
                inkColor = duskInk,
            ).toColorFilter(),
        )
    }

    @Test
    fun pureWhiteAndBlackMapExactlyToThemePaperAndInk() {
        assertEquals(duskPaper, applyDarkPdfColorTransform(Color.WHITE, duskPaper, duskInk))
        assertEquals(duskInk, applyDarkPdfColorTransform(Color.BLACK, duskPaper, duskInk))

        assertEquals(midnightPaper, applyDarkPdfColorTransform(Color.WHITE, midnightPaper, midnightInk))
        assertEquals(midnightInk, applyDarkPdfColorTransform(Color.BLACK, midnightPaper, midnightInk))
    }

    @Test
    fun neutralGraysInvertMonotonicallyWithoutGlare() {
        val lightGray = applyDarkPdfColorTransform(Color.rgb(220, 220, 220), duskPaper, duskInk)
        val midGray = applyDarkPdfColorTransform(Color.rgb(128, 128, 128), duskPaper, duskInk)
        val darkGray = applyDarkPdfColorTransform(Color.rgb(36, 36, 36), duskPaper, duskInk)

        val lPaper = ColorUtils.calculateLuminance(duskPaper)
        val lLight = ColorUtils.calculateLuminance(lightGray)
        val lMid = ColorUtils.calculateLuminance(midGray)
        val lDark = ColorUtils.calculateLuminance(darkGray)
        val lInk = ColorUtils.calculateLuminance(duskInk)

        assertTrue(lPaper < lLight && lLight < lMid && lMid < lDark && lDark < lInk)
    }

    @Test
    fun huePreservingInvertKeepsChromaticHuesInsteadOfFlippingComplements() {
        val linkBlue = applyDarkPdfColorTransform(Color.rgb(0, 84, 204), duskPaper, duskInk)
        assertTrue("Blue link must stay blue, got #${Integer.toHexString(linkBlue)}",
            Color.blue(linkBlue) > Color.green(linkBlue) && Color.green(linkBlue) > Color.red(linkBlue))

        val headingRed = applyDarkPdfColorTransform(Color.rgb(180, 25, 25), duskPaper, duskInk)
        assertTrue("Red heading must stay red, got #${Integer.toHexString(headingRed)}",
            Color.red(headingRed) > Color.green(headingRed) + 60 && Color.red(headingRed) > Color.blue(headingRed) + 60)

        val codeGreen = applyDarkPdfColorTransform(Color.rgb(26, 127, 55), duskPaper, duskInk)
        assertTrue("Green accent must stay green, got #${Integer.toHexString(codeGreen)}",
            Color.green(codeGreen) > Color.red(codeGreen) + 40 && Color.green(codeGreen) > Color.blue(codeGreen) + 20)

        val warmScanPaper = applyDarkPdfColorTransform(Color.rgb(237, 227, 206), midnightPaper, midnightInk)
        assertTrue("Warm aged paper scan must stay dark and warm, not cold cyan, got #${Integer.toHexString(warmScanPaper)}",
            ColorUtils.calculateLuminance(warmScanPaper) < 0.05 && Color.red(warmScanPaper) > Color.blue(warmScanPaper))

        val semiTransparent = applyDarkPdfColorTransform(Color.argb(128, 0, 0, 0), midnightPaper, midnightInk)
        assertEquals(128, Color.alpha(semiTransparent))
    }

    @Test
    fun darkHighlightColorMaintainsLegibleContrastUnderScreenBlending() {
        fun screenBlend(dst: Int, src: Int): Int {
            fun ch(d: Int, s: Int): Int = (d + s - (d * s) / 255).coerceIn(0, 255)
            return Color.rgb(
                ch(Color.red(dst), Color.red(src)),
                ch(Color.green(dst), Color.green(src)),
                ch(Color.blue(dst), Color.blue(src)),
            )
        }

        val candidates = listOf(
            0x5AFFFF00, // PDF yellow highlight
            0x5959A8FF, // PDF blue highlight
            0xFFFFFF00.toInt(), // Unexpected bright opaque yellow
        )
        for (raw in candidates) {
            val darkSrc = darkPdfHighlightColor(raw)
            val bg = screenBlend(midnightPaper, darkSrc)
            val fg = screenBlend(midnightInk, darkSrc)
            val contrast = ColorUtils.calculateContrast(fg, bg)
            assertTrue("Expected >= 4.5 contrast for #${Integer.toHexString(raw)}, got $contrast", contrast >= 4.5)
        }
    }
}
