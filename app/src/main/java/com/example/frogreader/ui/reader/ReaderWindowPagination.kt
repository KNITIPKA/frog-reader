package com.example.frogreader.ui.reader

import android.content.Context
import android.os.Build
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.ReadingMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** The screen a book opens on, known before the book is there. */
internal data class ReaderViewport(
    val widthPx: Int,
    val heightPx: Int,
    /** System bars, whether or not they are showing. */
    val topInset: Dp,
    val bottomInset: Dp,
    val density: Density,
    val layoutDirection: LayoutDirection,
    val localeTags: String,
    val layoutWorkers: Int,
) {
    val environment: String get() = readerLayoutEnvironment(layoutDirection, localeTags)

    fun contentSize(settings: ReaderSettings): IntSize = with(density) {
        readerContentSize(widthPx.toDp(), heightPx.toDp(), topInset, bottomInset, settings, this)
    }
}

internal fun readerLayoutEnvironment(layoutDirection: LayoutDirection, localeTags: String): String =
    "rtl=${layoutDirection == LayoutDirection.Rtl}|locale=$localeTags|${Build.FINGERPRINT}"

internal fun readerPageTop(topInset: Dp): Dp = topInset + 16.dp
internal fun readerPageBottom(bottomInset: Dp): Dp = bottomInset + 40.dp

/** The part of the screen the text of a page takes. */
internal fun readerContentSize(
    width: Dp, height: Dp, topInset: Dp, bottomInset: Dp, settings: ReaderSettings, density: Density,
): IntSize = with(density) {
    IntSize(
        (width - ReaderMetrics.horizontalPadding(settings) * 2).roundToPx(),
        (height - readerPageTop(topInset) - readerPageBottom(bottomInset)).roundToPx(),
    )
}

internal fun readerMeasurer(context: Context, density: Density, layoutDirection: LayoutDirection): TextMeasurer =
    createReaderTextMeasurer(createFontFamilyResolver(context), density, layoutDirection, cacheSize = 0)

internal fun windowPaginationKey(spec: PaginationSpec, range: IntRange, environment: String, sourceSuffix: String) =
    "${spec.key}|window=${range.first}:${range.last}|environment=$environment$sourceSuffix"

internal fun exactWindowKey(spec: PaginationSpec, environment: String, sourceSuffix: String) =
    "${spec.key}|continuous|environment=$environment$sourceSuffix"

/** Cuts the pages around [anchor] first, from last time's if they fit, and the rest of what is loaded behind them. */
internal fun ReaderViewModel.paginateAround(
    key: String,
    ready: ReaderState.Ready,
    settings: ReaderSettings,
    spec: PaginationSpec,
    environment: String,
    anchor: ReaderReturnLocation.Main,
    pageIndex: ReaderPageIndex?,
    measurer: TextMeasurer,
) {
    val window = ready.windowRange
    val before = ReaderReturnLocation.Main(currentFlatIndex, currentCharOffset)
    // A chapter start is an exact restart boundary. Continuous and
    // single-chapter books instead start at zero; the preview stops
    // after a few closed pages past the actual saved text.
    val nearby = openingPaginationRange(
        ready.chapterStarts, ready.items.size, anchor.flatItemIndex, settings.startChaptersOnNewPage,
    )
    val around = window?.let { range ->
        if (anchor.flatItemIndex in range && nearby != null) {
            ReaderPaginationRange(maxOf(range.first, nearby.fromIndex), minOf(range.last + 1, nearby.toIndex))
        } else ReaderPaginationRange(range.first, range.last + 1)
    } ?: nearby ?: ReaderPaginationRange(0, ready.items.size)
    val quickRange = if (settings.startChaptersOnNewPage && window != null) {
        ReaderPaginationRange(resolveExactQuickPaginationStart(pageIndex, ready.items, around, anchor), around.toIndex)
    } else around
    ensurePagination(
        key, settings, ready.items,
        quick = {
            paginateBook(ready.items, measurer, spec, quickRange.fromIndex, quickRange.toIndex, stopAfterLocation = anchor)
        },
        quickRange = quickRange.fromIndex until quickRange.toIndex,
        resume = { loadResumePages(ready, spec, environment, anchor) },
        awaitPreviewPresentation = true,
        previewFits = { pages ->
            val now = ReaderReturnLocation.Main(currentFlatIndex, currentCharOffset)
            now == before || paginationContainsLocation(pages, now)
        },
        contentComplete = ready.contentComplete,
        preparedRange = window ?: ready.items.indices.takeIf { ready.epubOpening != null },
        onWholeBookLayout = { cacheExactPageIndex(ready, spec, environment, it) },
    ) {
        if (window == null) paginateBook(ready.items, measurer, spec)
        else paginateBook(ready.items, measurer, spec, window.first, window.last + 1)
    }
}

/**
 * Lays out the page the book will open at before the reader exists. It asks for exactly what the reader will ask
 * for, so the reader finds the answer waiting. Anything unusual is left for the reader to work out itself.
 */
internal suspend fun ReaderViewModel.layOutOpening(context: Context, viewport: ReaderViewport) {
    val ready = state.first { it is ReaderState.Ready || it == ReaderState.Error } as? ReaderState.Ready ?: return
    val settings = settings.value
    val window = ready.windowRange ?: return
    if (settings.readingMode != ReadingMode.PAGES || ready.book.isMarkdownBundle || ready.sourceGeneration != 0) return
    val size = viewport.contentSize(settings)
    if (size.width <= 0 || size.height <= 0) return
    val environment = viewport.environment
    val spec = PaginationSpec(
        size.width, size.height, viewport.density, settings, settings.fontSizeSp,
        bookFonts = ready.fontsFor(settings),
        embeddedFontSignature = ready.embeddedFontSignature,
        language = ready.language,
        toggledCollapsibleIds = toggledCollapsibleIds.value,
        showMarkdownProperties = settings.showMarkdownProperties,
    )
    val anchor = ReaderReturnLocation.Main(currentFlatIndex, currentCharOffset)
    val workers = if (settings.startChaptersOnNewPage) viewport.layoutWorkers.coerceIn(1, MAX_CHAPTER_LAYOUT_WORKERS) else 1
    val measurers = List(workers) { readerMeasurer(context, viewport.density, viewport.layoutDirection) }
    if (!ready.contentComplete) {
        ensureExactPageIndex(spec, environment, ready.items.firstOrNull().takeIf { ready.chapterStarts.firstOrNull() == 1 }, measurers)
        if (!settings.startChaptersOnNewPage && hasCachedPageLayout(spec.key, environment)) {
            val exact = exactPageIndex.first { it != null } ?: return
            requestExactPageWindow(exact, exactWindowKey(spec, environment, ""), settings,
                exact.index.pageAt(anchor.flatItemIndex, anchor.charOffset ?: 0))
            return
        }
    }
    // The page number belongs to the first frame. When the book has never been counted there is nothing to wait for.
    val index = withTimeoutOrNull(PageIndexWaitMillis) { exactPageIndex.first { it != null } }
    paginateAround(windowPaginationKey(spec, window, environment, ""), ready, settings, spec, environment, anchor,
        index?.index, readerMeasurer(context, viewport.density, viewport.layoutDirection))
}

private const val PageIndexWaitMillis = 60L
