/* Copyright 2026 FrogReader contributors. Licensed under the Apache License, Version 2.0. */
package androidx.pdf.view

import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import androidx.annotation.ColorInt
import androidx.annotation.RestrictTo
import androidx.core.graphics.ColorUtils
import kotlin.math.roundToInt

/**
 * Appearance applied while drawing PDF pages, loading placeholders, highlights, and text selection.
 *
 * When [invert] is false (the default), pages keep their authored colors and overlays use
 * [android.graphics.PorterDuff.Mode.MULTIPLY] over light paper. When [invert] is true, pages are
 * drawn through a hue-preserving lightness inversion mapped from white/black onto
 * [paperColor]/[inkColor], loading placeholders adapt to the dark sheet, and overlays switch to
 * [android.graphics.PorterDuff.Mode.SCREEN] so highlights and selections remain legible.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public data class PdfPageColorStyle(
    val invert: Boolean = false,
    @ColorInt val paperColor: Int = Color.WHITE,
    @ColorInt val inkColor: Int = Color.BLACK,
    @ColorInt val selectionColor: Int = DEFAULT_DARK_SELECTION_COLOR,
    @ColorInt val selectionHandleColor: Int = DEFAULT_DARK_HANDLE_COLOR,
) {
    internal fun toColorFilter(): ColorFilter? =
        if (!invert) null else ColorMatrixColorFilter(createDarkPdfColorMatrix(paperColor, inkColor))

    public companion object {
        public val Default: PdfPageColorStyle = PdfPageColorStyle()
        internal const val DEFAULT_DARK_SELECTION_COLOR: Int = 0xFF2E5C8A.toInt()
        internal const val DEFAULT_DARK_HANDLE_COLOR: Int = 0xFF7BD69B.toInt()
    }
}

/**
 * Builds the 4x5 [ColorMatrix] for hue-preserving lightness inversion (RGB inversion composed with
 * a 180-degree rotation around the neutral gray axis `(1, 1, 1)`) followed by channel-wise
 * remapping of `[0, 255]` onto `[paperColor, inkColor]`.
 *
 * Works identically for vector PDFs (text, embedded fonts, SVG paths) and scanned/image PDFs:
 * - Pure white maps to [paperColor], pure black maps to [inkColor], and neutral grays interpolate
 *   linearly between them without harsh `#000000`/`#FFFFFF` glare.
 * - Chromatic hues (links, syntax highlights, diagrams, yellowed scans, illustrations) keep their
 *   hue instead of flipping to complementary colors.
 * - Alpha stays untouched.
 */
internal fun createDarkPdfColorMatrix(
    @ColorInt paperColor: Int,
    @ColorInt inkColor: Int,
): ColorMatrix = ColorMatrix(darkPdfColorMatrixValues(paperColor, inkColor))

internal fun darkPdfColorMatrixValues(
    @ColorInt paperColor: Int,
    @ColorInt inkColor: Int,
): FloatArray {
    val pR = Color.red(paperColor).toFloat()
    val pG = Color.green(paperColor).toFloat()
    val pB = Color.blue(paperColor).toFloat()
    val iR = Color.red(inkColor).toFloat()
    val iG = Color.green(inkColor).toFloat()
    val iB = Color.blue(inkColor).toFloat()

    val sR = (iR - pR) / 255f
    val sG = (iG - pG) / 255f
    val sB = (iB - pB) / 255f

    val pos = 1f / 3f
    val neg = -2f / 3f

    return floatArrayOf(
        sR * pos, sR * neg, sR * neg, 0f, iR,
        sG * neg, sG * pos, sG * neg, 0f, iG,
        sB * neg, sB * neg, sB * pos, 0f, iB,
        0f,       0f,       0f,       1f, 0f,
    )
}

/**
 * Pure reference evaluation of [darkPdfColorMatrixValues] for a single ARGB pixel, matching
 * Android's [ColorMatrixColorFilter] clamping semantics.
 */
@ColorInt
internal fun applyDarkPdfColorTransform(
    @ColorInt sourceColor: Int,
    @ColorInt paperColor: Int,
    @ColorInt inkColor: Int,
): Int {
    val m = darkPdfColorMatrixValues(paperColor, inkColor)
    val r = Color.red(sourceColor).toFloat()
    val g = Color.green(sourceColor).toFloat()
    val b = Color.blue(sourceColor).toFloat()
    val a = Color.alpha(sourceColor)
    val outR = (m[0] * r + m[1] * g + m[2] * b + m[4]).roundToInt().coerceIn(0, 255)
    val outG = (m[5] * r + m[6] * g + m[7] * b + m[9]).roundToInt().coerceIn(0, 255)
    val outB = (m[10] * r + m[11] * g + m[12] * b + m[14]).roundToInt().coerceIn(0, 255)
    return Color.argb(a, outR, outG, outB)
}

/**
 * Converts a highlight ARGB tint into a source color suitable for [android.graphics.PorterDuff.Mode.SCREEN]
 * over dark inverted PDF pages so light text stays legible inside the highlight.
 */
@ColorInt
internal fun darkPdfHighlightColor(@ColorInt color: Int): Int {
    val overBlack = ColorUtils.compositeColors(color, Color.BLACK)
    if (Color.alpha(color) == 255 && ColorUtils.calculateLuminance(overBlack) > 0.35) {
        val damped = ColorUtils.setAlphaComponent(color, 110)
        return ColorUtils.compositeColors(damped, Color.BLACK)
    }
    return overBlack
}
