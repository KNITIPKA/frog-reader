/* Copyright 2026 FrogReader contributors. Licensed under the Apache License, Version 2.0. */
package androidx.pdf.view

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import androidx.core.graphics.ColorUtils

/** A light sweep across the viewport, clipped to the outlines of pages awaiting pixels. */
internal class PageLoadingPlaceholder {
    private val viewport = RectF()
    private val matrix = Matrix()
    private var sheetColor = SHEET_COLOR
    private var shimmerColor = SHIMMER_COLOR
    private var gradient = createGradient(sheetColor, shimmerColor)
    private val fill = Paint().apply { color = sheetColor }
    private val outline = Paint().apply {
        color = OUTLINE_COLOR
        style = Paint.Style.STROKE
    }
    private var prepared = false
    var animating = false
        private set

    fun setColorStyle(style: PdfPageColorStyle) {
        val nextSheet: Int
        val nextShimmer: Int
        val nextOutline: Int
        if (style.invert) {
            nextSheet = ColorUtils.blendARGB(style.paperColor, style.inkColor, 0.08f)
            nextShimmer = ColorUtils.blendARGB(style.paperColor, style.inkColor, 0.16f)
            nextOutline = ColorUtils.blendARGB(style.paperColor, style.inkColor, 0.18f)
        } else {
            nextSheet = SHEET_COLOR
            nextShimmer = SHIMMER_COLOR
            nextOutline = OUTLINE_COLOR
        }
        if (nextSheet == sheetColor && nextShimmer == shimmerColor && nextOutline == outline.color) return
        sheetColor = nextSheet
        shimmerColor = nextShimmer
        fill.color = sheetColor
        outline.color = nextOutline
        gradient = createGradient(sheetColor, shimmerColor)
        prepared = false
    }

    fun beginFrame(viewport: RectF) {
        this.viewport.set(viewport)
        prepared = false
        animating = false
    }

    fun draw(canvas: Canvas, page: RectF) {
        if (!RectF.intersects(page, viewport)) return
        if (!prepared) {
            prepared = true
            animating = ValueAnimator.areAnimatorsEnabled()
            if (animating) {
                val phase = (SystemClock.uptimeMillis() % PERIOD_MS).toFloat() / PERIOD_MS
                val bandHeight = viewport.height() * 0.55f
                val top = viewport.top - bandHeight * 1.5f +
                    phase * (viewport.height() + bandHeight * 2f)
                matrix.setScale(bandHeight, bandHeight)
                matrix.postTranslate(viewport.left, top)
                gradient.setLocalMatrix(matrix)
            }
            fill.shader = if (animating) gradient else null
        }
        canvas.drawRect(page, fill)
        canvas.drawRect(page, outline)
    }

    private companion object {
        const val SHEET_COLOR = 0xffe6e6e6.toInt()
        const val SHIMMER_COLOR = 0xfffafafa.toInt()
        const val OUTLINE_COLOR = 0xffc8c8c8.toInt()
        const val PERIOD_MS = 1050L

        fun createGradient(sheet: Int, shimmer: Int) = LinearGradient(
            0f, 0f, 0.25f, 1f,
            intArrayOf(sheet, shimmer, sheet),
            null,
            Shader.TileMode.CLAMP,
        )
    }
}
