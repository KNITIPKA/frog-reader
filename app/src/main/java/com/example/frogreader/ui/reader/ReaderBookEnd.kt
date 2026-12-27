package com.example.frogreader.ui.reader

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.Book
import com.example.frogreader.ui.theme.fontFamilyFor

/** Where the last page of the book is while it comes in and leaves again. */
@Stable
internal class ReaderBookEnd {
    /** Some of it is on the screen, however it came there. */
    var seen by mutableStateOf(false)
        private set
    /** The reader has turned or scrolled to it. */
    var reached by mutableStateOf(false)
        private set
    var writing by mutableStateOf(false)
    /** The keyboard stands under the review, or is still on its way down. */
    var typing by mutableStateOf(false)
        internal set

    /**
     * [share] is the part of the screen it takes. A jump that happens to land beside it leaves the menus alone: the way
     * back is in them. Returns true when they should step aside.
     */
    fun moved(share: Float, byReader: Boolean, enough: Float = Enough): Boolean {
        seen = share > 0f
        if (share <= enough) reached = false
        else if (byReader) reached = true
        return byReader && share > enough
    }

    companion object {
        /** Less than the bottom bar covers, so the bar leaves before the cover comes up behind it. */
        const val Enough = .12f
        /** A page can be peeked at and let go back: the menus stay until it is really being turned. */
        const val EnoughOfTurn = .35f
    }
}

/** The part of the screen under the item [index], from 0 to 1. */
internal fun LazyListState.shareOf(index: Int): Float {
    val info = layoutInfo
    val item = info.visibleItemsInfo.lastOrNull()?.takeIf { it.index == index } ?: return 0f
    return bookEndShare(item.offset, info.viewportEndOffset, info.viewportSize.height)
}

/** How many pixels of the item [index] are below the edge of the screen. */
internal fun LazyListState.belowOf(index: Int): Int {
    val info = layoutInfo
    val item = info.visibleItemsInfo.lastOrNull()?.takeIf { it.index == index } ?: return 0
    return (item.offset + item.size - info.viewportEndOffset).coerceAtLeast(0)
}

internal fun bookEndShare(top: Int, viewportEnd: Int, viewportHeight: Int): Float =
    if (viewportHeight <= 0) 0f else ((viewportEnd - top).toFloat() / viewportHeight).coerceIn(0f, 1f)

/** Follows the last page in a scrolled book. [index] is null while the book has none. */
@Composable
internal fun FollowBookEnd(end: ReaderBookEnd, list: LazyListState, index: Int?, seeking: Boolean, onReached: () -> Unit) {
    val reached by rememberUpdatedState(onReached)
    LaunchedEffect(end, list, index, seeking) {
        snapshotFlow { (if (index == null) 0f else list.shareOf(index)) to (list.isScrollInProgress && !seeking) }
            .collect { (share, moving) -> if (end.moved(share, moving)) reached() }
    }
}

/**
 * Room for the keyboard under the last page only: a search or a note opened over the text must not move the text. The
 * list or page gets shorter, and the line being written stays in view by itself.
 */
@Composable
internal fun bookEndKeyboard(end: ReaderBookEnd): Modifier {
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    LaunchedEffect(end, ime, density) {
        snapshotFlow { end.writing to (ime.getBottom(density) > 0) }.collect { (writing, open) ->
            if (writing) end.typing = true else if (!open) end.typing = false
        }
    }
    return Modifier.windowInsetsPadding(if (end.typing) ime else NoInsets)
}

private val NoInsets = WindowInsets(0, 0, 0, 0)

/** Where [value] stands between [from] and [to], starting and arriving softly. */
internal fun smoothPart(value: Float, from: Float, to: Float): Float {
    val part = ((value - from) / (to - from)).coerceIn(0f, 1f)
    return part * part * (3f - 2f * part)
}

@Composable
internal fun rememberCompletionInfo(viewModel: ReaderViewModel, opened: Book, settings: ReaderSettings): CompletionInfo {
    val book by viewModel.book.collectAsStateWithLifecycle()
    val entry by viewModel.readingLogEntry.collectAsStateWithLifecycle()
    val review by viewModel.completionReview.collectAsStateWithLifecycle()
    val family = remember(settings.font, settings.customFontPath, settings.customFontAxes, settings.customFontAuto, settings.customFontFamilyPaths) {
        fontFamilyFor(
            settings.font, settings.customFontPath, settings.customFontAxes, settings.customFontAuto, settings.customFontFamilyPaths,
        )
    }
    val shown = book ?: opened
    return CompletionInfo(shown, remember(shown.id, shown.coverFileName) { viewModel.coverFileFor(shown) }, entry, review, family, rememberReadingIntervals(shown))
}
