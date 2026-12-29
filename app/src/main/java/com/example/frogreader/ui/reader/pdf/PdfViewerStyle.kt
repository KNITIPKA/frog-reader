@file:Suppress("RestrictedApi", "DEPRECATION")
@file:OptIn(androidx.pdf.ExperimentalPdfApi::class)

package com.example.frogreader.ui.reader.pdf

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.pdf.view.PdfInitialViewport
import androidx.pdf.view.PdfPageColorStyle
import androidx.pdf.view.PdfView
import androidx.pdf.view.PdfViewHostConfig
import com.example.frogreader.R
import com.example.frogreader.ui.reader.ReaderColors
import com.example.frogreader.ui.reader.contrastRatio

/**
 * Builds the native [PdfPageColorStyle] for a PDF viewport.
 *
 * When [invert] is false, pages preserve their original authored colors. When [invert] is true,
 * pages map white/black onto the active dark theme's paper and ink while preserving chromatic hues,
 * and selection overlays use a theme-matched tint calibrated for >= 4.6:1 contrast under SCREEN.
 */
internal fun pdfPageColorStyle(
    colors: ReaderColors,
    invert: Boolean,
): PdfPageColorStyle {
    if (!invert) return PdfPageColorStyle.Default
    val paper = colors.background
    val ink = colors.text
    val selection = readableDarkPdfSelection(colors.accent, paper, ink)
    return PdfPageColorStyle(
        invert = true,
        paperColor = paper.toArgb(),
        inkColor = ink.toArgb(),
        selectionColor = selection.toArgb(),
        selectionHandleColor = colors.accent.toArgb(),
    )
}

private fun readableDarkPdfSelection(accent: Color, paper: Color, ink: Color): Color {
    fun screenBlend(dst: Color, src: Color): Color = Color(
        red = (dst.red + src.red - dst.red * src.red).coerceIn(0f, 1f),
        green = (dst.green + src.green - dst.green * src.green).coerceIn(0f, 1f),
        blue = (dst.blue + src.blue - dst.blue * src.blue).coerceIn(0f, 1f),
        alpha = 1f,
    )
    fun selectionFor(alpha: Float): Color = accent.copy(alpha = alpha).compositeOver(Color.Black)
    fun readable(alpha: Float): Boolean {
        val tint = selectionFor(alpha)
        return contrastRatio(screenBlend(ink, tint), screenBlend(paper, tint)) >= 4.6f
    }
    val preferred = 0.42f
    if (readable(preferred)) return selectionFor(preferred)
    var lower = 0f
    var upper = preferred
    repeat(12) {
        val middle = (lower + upper) / 2f
        if (readable(middle)) lower = middle else upper = middle
    }
    return selectionFor(lower)
}

/**
 * Bridge the Compose reader palette to the embedded View without changing the activity theme
 * or recreating [PdfView] when the reader theme changes.
 */
@Composable
internal fun PdfViewerStyle(
    colors: ReaderColors,
    document: androidx.pdf.PdfDocument? = null,
    initialViewport: PdfInitialViewport? = null,
    pageColorStyle: PdfPageColorStyle = PdfPageColorStyle.Default,
    sidewaysLock: Boolean = false,
    content: @Composable (attachDocument: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val composeView = LocalView.current
    val density = LocalDensity.current
    val controlsInsets = WindowInsets.pdfControlsSafeInsets
    val topInset = controlsInsets.getTop(density)
    val bottomInset = controlsInsets.getBottom(density)
    val currentColors by rememberUpdatedState(colors)
    val currentTopInset by rememberUpdatedState(topInset)
    val currentBottomInset by rememberUpdatedState(bottomInset)
    val currentInitialViewport by rememberUpdatedState(initialViewport)
    val currentPageColorStyle by rememberUpdatedState(pageColorStyle)
    val currentSidewaysLock by rememberUpdatedState(sidewaysLock)
    val styled = remember(context) {
        PdfViewerContext(
            base = context,
            colors = { currentColors },
            topInset = { currentTopInset },
            bottomInset = { currentBottomInset },
            initialViewportProvider = { currentInitialViewport },
            pageColorStyleProvider = { currentPageColorStyle },
            sidewaysLock = { currentSidewaysLock },
        )
    }
    var lastAppliedColors by remember { mutableStateOf(colors) }
    var lastAppliedPageColorStyle by remember { mutableStateOf(pageColorStyle) }
    CompositionLocalProvider(LocalContext provides styled) { content(true) }
    SideEffect {
        if (lastAppliedColors != colors || lastAppliedPageColorStyle != pageColorStyle) {
            lastAppliedColors = colors
            lastAppliedPageColorStyle = pageColorStyle
            composeView.findPdfView(document)?.refreshThemeColors()
        }
    }
}

private class PdfViewerContext(
    base: Context,
    colors: () -> ReaderColors,
    topInset: () -> Int,
    bottomInset: () -> Int,
    private val initialViewportProvider: () -> PdfInitialViewport?,
    private val pageColorStyleProvider: () -> PdfPageColorStyle,
    private val sidewaysLock: () -> Boolean,
) : ContextThemeWrapper(base, R.style.ThemeOverlay_FrogReader_PdfViewer), PdfViewHostConfig {
    private val readerResources = PdfViewerResources(base.resources, colors, topInset, bottomInset)
    override fun getResources(): Resources = readerResources
    override fun initialViewport(): PdfInitialViewport? = initialViewportProvider()
    override fun pageColorStyle(): PdfPageColorStyle = pageColorStyleProvider()
    override fun isSidewaysPanLocked(): Boolean = sidewaysLock()
}

/**
 * AndroidX beta01 loads its drawables via Resources and its label ink via MaterialColors.
 * Override those public resource entry points to read the live Compose palette on API 28+ so
 * theme switches update in place without recreating [PdfView] or discarding rendered bitmaps.
 * No activity/global resources are modified, including when Material You is enabled.
 */
private class PdfViewerResources(
    base: Resources,
    private val colors: () -> ReaderColors,
    private val topInset: () -> Int,
    private val bottomInset: () -> Int,
) : Resources(base.assets, base.displayMetrics, base.configuration) {
    private fun readerColor(id: Int): Int? {
        val current = colors()
        return when (id) {
            R.color.pdf_viewer_on_chrome -> current.onChrome.toArgb()
            R.color.pdf_viewer_chrome -> current.chrome.toArgb()
            R.color.pdf_viewer_accent -> current.accent.toArgb()
            else -> null
        }
    }

    override fun getColor(id: Int, theme: Theme?): Int = readerColor(id) ?: super.getColor(id, theme)
    override fun getColorStateList(id: Int, theme: Theme?): ColorStateList =
        readerColor(id)?.let(ColorStateList::valueOf) ?: super.getColorStateList(id, theme)

    // Keep the thumb's entire travel outside status/navigation bars without padding the PDF.
    override fun getDimension(id: Int): Float = when (id) {
        androidx.pdf.R.dimen.scroller_top_margin -> maxOf(super.getDimension(id), topInset() + 8 * displayMetrics.density)
        androidx.pdf.R.dimen.scroller_bottom_margin -> maxOf(super.getDimension(id), bottomInset() + 8 * displayMetrics.density)
        else -> super.getDimension(id)
    }

    /**
     * One handle for the whole life of the viewer. The Compose wrapper asks for the drawable again each time it is
     * recomposed, which happens as soon as the handle is taken: a new one would not know that it is in the hand.
     */
    private val thumb by lazy(LazyThreadSafetyMode.NONE) { PdfScrollThumb(colors, displayMetrics.density) }

    override fun getDrawable(id: Int, theme: Theme?): Drawable = when (id) {
        androidx.pdf.R.drawable.fast_scroll_thumb_drawable -> thumb
        else -> super.getDrawable(id, theme)
    }
}

internal fun View.findPdfView(document: androidx.pdf.PdfDocument? = null): PdfView? =
    if (document != null) findPdfViewMatching { it.pdfDocument === document }
    else findPdfViewMatching { view ->
        val visible = android.graphics.Rect()
        view.isShown && view.getGlobalVisibleRect(visible) && visible.width() >= view.width / 2
    }

private fun View.findPdfViewMatching(predicate: (PdfView) -> Boolean): PdfView? {
    if (this is PdfView && predicate(this)) return this
    if (this is ViewGroup) for (index in 0 until childCount) {
        getChildAt(index).findPdfViewMatching(predicate)?.let { return it }
    }
    return null
}
