package com.example.frogreader.ui.reader

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.model.Book
import kotlinx.coroutines.flow.first

/** Isolates high-frequency live scroll/swipe progress reads to the footer progress bar. */
@Composable
internal fun ReaderFooterProgressHost(
    ready: ReaderState.Ready,
    book: Book?,
    settings: ReaderSettings,
    usePages: Boolean,
    displayedIndex: IntState,
    pagePosition: State<Pair<Int, Int>?>,
    livePagedProgress: State<ReaderPagedProgress?>,
    scrollProgressModel: ScrollProgressModel,
    liveScrollProgress: State<ScrollProgressSample?>,
    scrollUserActive: State<Boolean>,
    epubOpeningFraction: (Float) -> Float?,
    epubOpeningFractionForLocal: (Float) -> Float?,
    chapterLabel: String,
    chapterParents: List<String>,
    bookPageCount: Int?,
    chapters: ReaderBookChapters,
    /** Exact pages of the whole book, once they are known by its places. */
    countedPages: ReaderPageIndex?,
    /** [countedPages] are those of the last layout, while the new one is being counted. */
    recounting: Boolean,
    /** The chapter chosen in the contents or with the arrows, until its page is there. */
    pendingItem: Int?,
    chapterAtFraction: (Float) -> ReaderChapterPreview,
    progressValuesReady: Boolean,
    seekPending: Boolean,
    externalSeekActive: Boolean,
    colors: ReaderColors,
    contentsSelected: Boolean,
    settingsSelected: Boolean,
    onContents: () -> Unit,
    onSettings: () -> Unit,
    onSeekBook: (Float) -> Boolean,
    onOpenChapter: (item: Int) -> Unit,
    settingsTurn: () -> Float,
    showsBook: Boolean,
    onShowsBook: (Boolean) -> Unit,
    onNumberPlaced: (x: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pageInfo = pagePosition.value
    val paged = settings.readingMode == ReadingMode.PAGES
    val pagedProgress = if (paged) livePagedProgress.value else null
    // The pages are gone for a moment when a new layout takes over.
    val lastPlace = remember(ready.sourceGeneration, paged) { mutableStateOf<ReaderReturnLocation.Main?>(null) }
    if (pagedProgress != null) lastPlace.value = pagedProgress.place
    val scrollSample = if (!paged) liveScrollProgress.value else null
    val activeNoteSlice = if (paged) {
        resolveMarkdownNoteSlice(
            isMarkdownBundle = ready.book.isMarkdownBundle,
            chapterStarts = ready.chapterStarts,
            itemCount = ready.items.size,
            anchorGlobalIndex = displayedIndex.intValue,
        )
    } else null
    val bookFraction = if (!paged) {
        val localFraction = scrollSample?.fraction
            ?: scrollProgressModel.fractionForGlobalItem(displayedIndex.intValue)
        when {
            ready.epubOpening != null -> epubOpeningFractionForLocal(localFraction) ?: ready.book.progress.fraction
            !ready.globalCoordinatesReady -> book?.progress?.fraction ?: ready.book.progress.fraction
            else -> localFraction
        }
    } else {
        val itemPosition = pagedProgress?.itemPosition ?: displayedIndex.intValue.toFloat()
        when {
            ready.epubOpening != null -> epubOpeningFraction(itemPosition) ?: ready.book.progress.fraction
            !ready.globalCoordinatesReady -> book?.progress?.fraction ?: ready.book.progress.fraction
            countedPages != null -> {
                val page = pagedProgress?.ordinal?.takeUnless { recounting } ?: pagedProgress?.heldOrdinal
                    ?: (lastPlace.value ?: ReaderReturnLocation.Main(displayedIndex.intValue))
                        .let { countedPages.pageAt(it.flatItemIndex, it.charOffset ?: 0) }.toFloat()
                page / (countedPages.size - 1).coerceAtLeast(1)
            }
            usePages && pageInfo != null -> {
                (pagedProgress?.ordinal ?: pageInfo.first.toFloat()) / (pageInfo.second - 1).coerceAtLeast(1)
            }
            activeNoteSlice != null -> activeNoteSlice.fractionForPosition(itemPosition)
            else -> itemPosition / (ready.items.size - 1).coerceAtLeast(1)
        }
    }
    val pending = pendingItem?.let(chapters::indexOfItem)?.takeIf { chapters.size > 1 && chapters.item(it) == pendingItem }
    val chapterIndex = pending ?: when {
        ready.epubOpening != null || chapters.pageCount != null -> chapters.indexAt(bookFraction)
        else -> chapters.indexOfItem(pagedProgress?.itemIndex ?: displayedIndex.intValue)
    }
    val lastItem = (ready.items.size - 1).coerceAtLeast(1).toFloat()
    ReaderChapterFooter(
        chapterLabel = chapterLabel,
        chapterParents = chapterParents,
        bookFraction = pending?.let(chapters::start) ?: bookFraction.coerceIn(0f, 1f),
        chapters = chapters,
        chapterIndex = chapterIndex,
        pageCount = bookPageCount,
        separateNotes = ready.book.isMarkdownBundle,
        paged = paged,
        itemTurn = pagedProgress?.turn?.takeIf { pending == null && chapters.pageCount == null && ready.epubOpening == null && !ready.book.isMarkdownBundle }
            ?.let { it.copy(from = it.from / lastItem, to = it.to / lastItem) },
        recounting = recounting,
        pagesLeftInChapter = pagedProgress?.pagesLeftInChapter,
        itemCount = if (paged) (activeNoteSlice?.itemCount ?: ready.items.size).takeIf { ready.epubOpening == null } else null,
        chapterAtFraction = chapterAtFraction,
        progressValuesReady = progressValuesReady,
        approximateProgress = ready.epubOpening != null,
        seekPending = seekPending,
        externalSeekActive = externalSeekActive,
        userScrollActive = !paged && scrollUserActive.value,
        colors = colors,
        contentsSelected = contentsSelected,
        settingsSelected = settingsSelected,
        onContents = onContents,
        onSettings = onSettings,
        onSeekBook = onSeekBook,
        onOpenChapter = onOpenChapter.takeIf { ready.epubOpening == null },
        settingsTurn = settingsTurn,
        showsBook = showsBook,
        onShowsBook = onShowsBook,
        onNumberPlaced = onNumberPlaced,
        modifier = modifier,
    )
}
