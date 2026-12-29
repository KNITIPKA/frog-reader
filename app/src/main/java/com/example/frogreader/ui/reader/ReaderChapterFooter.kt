package com.example.frogreader.ui.reader

import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.pluralText
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The same in both kinds of bars. The list, the chapter and the gear stand above the line, which fills
 * from the first page to the last, with the chapters before and after it at the ends. What is left, written under the
 * name, always speaks of the same thing as the line. The number is a place in the whole book. The line is that of the
 * book, for going far; pressing the number turns it into the line of the chapter and back, and the choice stays.
 */
@Composable
internal fun ReaderChapterFooter(
    chapterLabel: String,
    chapterParents: List<String>,
    bookFraction: Float,
    chapters: ReaderBookChapters,
    /** The chapter being read, one of [chapters]. */
    chapterIndex: Int,
    progressValuesReady: Boolean,
    colors: ReaderColors,
    contentsSelected: Boolean,
    settingsSelected: Boolean,
    onContents: () -> Unit,
    onSettings: () -> Unit,
    onSeekBook: (Float) -> Boolean,
    /** Goes to the first item of a chapter; null while the book cannot be walked by chapters yet. */
    onOpenChapter: ((item: Int) -> Unit)?,
    modifier: Modifier = Modifier,
    pageCount: Int? = chapters.pageCount,
    paged: Boolean = pageCount != null,
    /** The page turn in progress, in places of the book, for as long as pages are not counted. */
    itemTurn: ReaderPageTurn? = null,
    /** The numbers are of the last layout, the new one is being counted. */
    recounting: Boolean = false,
    pagesLeftInChapter: Int? = null,
    itemCount: Int? = null,
    chapterAtFraction: ((Float) -> ReaderChapterPreview)? = null,
    /** Notes of a vault are separate documents: the line is always that of the open note. */
    separateNotes: Boolean = false,
    approximateProgress: Boolean = false,
    seekPending: Boolean = false,
    externalSeekActive: Boolean = false,
    userScrollActive: Boolean = false,
    /** How far the gear has turned: it is geared to the panel it opens. */
    settingsTurn: () -> Float = { 0f },
    showsBook: Boolean = true,
    onShowsBook: (Boolean) -> Unit = {},
    /** The middle of the number in the window. */
    onNumberPlaced: (x: Float) -> Unit = {},
) {
    ReaderBarProgress(
        fraction = bookFraction,
        chapters = chapters,
        chapterIndex = chapterIndex.coerceIn(0, chapters.size - 1),
        pageCount = pageCount,
        paged = paged,
        itemTurn = itemTurn,
        pagesLeftInChapter = pagesLeftInChapter,
        itemCount = itemCount,
        chapterAtFraction = chapterAtFraction,
        defaultChapterLabel = chapterLabel,
        defaultChapterParents = chapterParents,
        separateNotes = separateNotes,
        enabled = progressValuesReady,
        approximateProgress = approximateProgress,
        seekPending = seekPending,
        externalSeekActive = externalSeekActive,
        userScrollActive = userScrollActive,
        colors = colors,
        onSeek = onSeekBook,
        onOpenChapter = onOpenChapter,
        showsBook = showsBook,
        onShowsBook = onShowsBook,
        modifier = modifier,
    ) { shown ->
        val heading = remember(shown.chapter, shown.parents) { resolveReaderBottomBarHeading(shown.chapter, shown.parents) }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp).keepsItsHeight().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ReaderContentsButton(colors, contentsSelected, onContents)
            Column(
                Modifier.weight(1f).padding(horizontal = 4.dp).clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.reader_contents), onClick = onContents)
                    .padding(horizontal = 4.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
            ) {
                ReaderBarChapter(heading.title, colors.onChrome, shown.atOnce, shown.asked)
                BoxWithConstraints {
                    val caption = fittingCaption(shown, heading.context, constraints.maxWidth)
                    ReaderProgressCaptionLayer(
                        caption, caption, colors, shown.blur, atOnce = shown.atOnce,
                        modifier = Modifier.graphicsLayer { alpha = shown.presence() }
                            .then(if (progressValuesReady) Modifier else Modifier.clearAndSetSemantics {}),
                    )
                }
            }
            ReaderBookNumber(shown, colors, progressValuesReady, recounting, onNumberPlaced)
            ReaderChromeButton(
                frogIcon(R.drawable.ic_fr_settings), stringResource(R.string.reader_settings), colors, onSettings, settingsSelected,
                width = BarEndWidth, turn = settingsTurn,
            )
        }
    }
}

/**
 * The name of the chapter. A short one stands in one line, a long one takes two lines of slightly smaller letters.
 */
@Composable
private fun ReaderBarChapter(title: String, color: Color, atOnce: Boolean, asked: Boolean) {
    val usual = BarTitle
    val sizes = remember(usual) {
        val two = usual.copy(fontSize = 14.sp, lineHeight = 18.sp, lineBreak = LineBreak.Heading)
        val small = two.copy(fontSize = 13.sp, lineHeight = 17.sp)
        // A name that has to be cut fills its lines to the end instead of evening them out.
        listOf(usual to 1, two to 2, small to 2, small.copy(lineBreak = LineBreak.Simple) to 2)
    }
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth().animateContentSize(FrogMotion.resize)) {
        val width = Constraints(maxWidth = constraints.maxWidth)
        val (style, lines) = remember(title, width, sizes, measurer) {
            sizes.firstOrNull { (style, lines) -> !measurer.measure(title, style, maxLines = lines, constraints = width).hasVisualOverflow }
                ?: sizes.last()
        }
        ReaderCalmText(title, color, style, atOnce, Modifier.fillMaxWidth(), asked = asked, maxLines = lines)
    }
}

/**
 * What is left in the chapter, then its number and the part it is in. All of them are whole words: where there is no
 * room, first "in chapter" goes, then the part, then the number.
 */
@Composable
private fun fittingCaption(shown: ReaderPlaceShown, context: String, width: Int): String {
    val measurer = rememberTextMeasurer()
    val style = BarCaption
    return remember(shown.remaining, shown.remainingShort, context, width, style, measurer) {
        val number = context.substringAfterLast(" · ")
        val captions = if (context.isEmpty()) listOf(shown.remaining, shown.remainingShort) else listOf(
            shown.remaining + " · " + context, shown.remainingShort + " · " + context,
            shown.remainingShort + " · " + number, shown.remaining, shown.remainingShort,
        )
        captions.firstOrNull { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width <= width } ?: captions.last()
    }
}

/**
 * The bar grows upwards for a long name, the line under it stays where it is. It does not shrink again for a short
 * one while it is open, or its edge would go up and down from chapter to chapter.
 */
@Composable
private fun Modifier.keepsItsHeight(): Modifier {
    val tallest = remember(LocalWindowInfo.current.containerSize.width, LocalDensity.current) { intArrayOf(0) }
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minHeight = constraints.constrainHeight(tallest[0])))
        tallest[0] = placeable.height
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}

private val BarStartWidth = 48.dp
private val BarEndWidth = 44.dp

/** The place in the whole book. On a plate it can be pressed, and filled it says that the line now speaks of the book too. */
@Composable
private fun ReaderBookNumber(
    shown: ReaderPlaceShown, colors: ReaderColors, enabled: Boolean, recounting: Boolean, onPlaced: (x: Float) -> Unit,
) {
    val number: @Composable (Color) -> Unit = { ink ->
        val style = BarTitle.copy(fontSize = if (barIsCramped()) 11.sp else 14.sp, fontFeatureSettings = "tnum")
        Box(Modifier.graphicsLayer { alpha = shown.presence() }, Alignment.Center) {
            // The widest number keeps its room, so that page 100 moves neither the plate nor the title.
            Text(shown.positionRoom, Modifier.alpha(0f).clearAndSetSemantics {}, style = style, maxLines = 1, softWrap = false)
            ReaderCalmText(shown.position, ink, style, shown.atOnce, digits = true, centred = true, asked = shown.asked)
        }
    }
    // A quiet sign that the pages are being counted: too slow to be seen when that takes no time.
    val calm by animateColorAsState(if (recounting) colors.onChromeVariant else colors.onChrome, FrogMotion.fill(), label = "bookNumberRecount")
    if (shown.onWholeBook == null) return number(calm)
    val source = remember { MutableInteractionSource() }
    val plate by animateColorAsState(if (shown.wholeBook) colors.accent else colors.tile, FrogMotion.fade(), label = "bookNumberPlate")
    val onPlate by animateFloatAsState(if (shown.wholeBook) 1f else 0f, FrogMotion.fade(), label = "bookNumberInk")
    val label = stringResource(R.string.reader_line_shows_book)
    Box(
        Modifier.onGloballyPositioned { onPlaced(it.positionInWindow().x + it.size.width / 2f) }
            .heightIn(min = 48.dp).pressScale(source)
            .toggleable(shown.wholeBook, source, null, enabled, Role.Switch) { shown.onWholeBook.invoke(it) }
            .semantics { contentDescription = label },
        Alignment.Center,
    ) {
        Box(
            Modifier.clip(RoundedCornerShape(10.dp)).drawBehind { drawRect(plate) }.padding(horizontal = 9.dp, vertical = 5.dp),
            Alignment.Center,
        ) { number(lerp(calm, colors.onAccent, onPlate)) }
    }
}

/** Large text on a narrow screen: the words are shorter, so that they are not cut. */
@Composable
private fun barIsCramped(): Boolean =
    with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp().value / fontScale } < 300f

private val BarTitle: TextStyle
    @Composable get() = PanelText.copy(lineHeight = 20.sp)

internal val BarCaption: TextStyle
    @Composable get() = PanelHint.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal, fontFeatureSettings = "tnum")

/** The list rewrites its lines one after another when it is opened. */
@Composable
private fun ReaderContentsButton(colors: ReaderColors, selected: Boolean, onClick: () -> Unit) {
    val written = remember { Animatable(1f, .005f) }
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    ReaderChromeButton(stringResource(R.string.reader_contents), colors, {
        scope.launch {
            written.snapTo(0f)
            written.animateTo(1f, FrogMotion.move(.005f))
        }
        onClick()
    }, selected) { tint ->
        Canvas(Modifier.size(22.dp).graphicsLayer { scaleX = if (rtl) -1f else 1f }) {
            val unit = size.width / 24f
            repeat(3) { index ->
                val y = (5f + 7f * index) * unit
                val length = ((written.value - .2f * index) / .6f).coerceIn(0f, 1f)
                drawLine(tint, Offset(3f * unit, y), Offset(3.01f * unit, y), 2f * unit, StrokeCap.Round)
                if (length > 0f) drawLine(tint, Offset(8f * unit, y), Offset((8f + 13f * length) * unit, y), 2f * unit, StrokeCap.Round)
            }
        }
    }
}

/** What the bar says about the place that is shown: the one being read, or the one under the finger. */
private class ReaderPlaceShown(
    /** Under the finger words change at once. */
    val atOnce: Boolean,
    /** A chapter was chosen and its page is on the way. */
    val asked: Boolean,
    val chapter: String,
    val parents: List<String>,
    val remaining: String,
    /** The same without saying what it is left of. */
    val remainingShort: String,
    val position: String,
    /** The widest [position] of this book. */
    val positionRoom: String,
    val blur: () -> Float,
    /** Numbers appear when the book has been counted. */
    val presence: () -> Float,
    val wholeBook: Boolean,
    /** Null where the line has nothing else to show. */
    val onWholeBook: ((Boolean) -> Unit)?,
)

/** A place chosen on the line. The chapter does not change while its own line is dragged. */
private data class ReaderProgressDraft(val fraction: Float, val chapter: Int, val preview: ReaderChapterPreview?)

internal enum class ReaderProgressDraftAction { HOLD, CLEAR_IMMEDIATELY, CLEAR_AFTER_GRACE }

internal fun readerProgressDraftAction(
    adjusting: Boolean,
    hasDraft: Boolean,
    seekPending: Boolean,
    externalSeekActive: Boolean,
    seekReached: Boolean,
    userScrollActive: Boolean = false,
): ReaderProgressDraftAction = when {
    adjusting || !hasDraft -> ReaderProgressDraftAction.HOLD
    externalSeekActive || userScrollActive -> ReaderProgressDraftAction.CLEAR_IMMEDIATELY
    seekReached -> ReaderProgressDraftAction.CLEAR_IMMEDIATELY
    seekPending -> ReaderProgressDraftAction.HOLD
    else -> ReaderProgressDraftAction.CLEAR_AFTER_GRACE
}

@Composable
private fun ReaderBarProgress(
    fraction: Float,
    chapters: ReaderBookChapters,
    chapterIndex: Int,
    pageCount: Int?,
    paged: Boolean,
    itemTurn: ReaderPageTurn?,
    pagesLeftInChapter: Int?,
    itemCount: Int?,
    chapterAtFraction: ((Float) -> ReaderChapterPreview)?,
    defaultChapterLabel: String,
    defaultChapterParents: List<String>,
    separateNotes: Boolean,
    enabled: Boolean,
    approximateProgress: Boolean,
    seekPending: Boolean,
    externalSeekActive: Boolean,
    userScrollActive: Boolean,
    colors: ReaderColors,
    onSeek: (Float) -> Boolean,
    onOpenChapter: ((item: Int) -> Unit)?,
    showsBook: Boolean,
    onShowsBook: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    chapterHeader: @Composable (ReaderPlaceShown) -> Unit,
) {
    val hasChapters = chapters.size > 1
    // Changes under the finger, the setting follows.
    var bookWanted by remember(showsBook) { mutableStateOf(showsBook) }
    val wholeBook = bookWanted || !hasChapters
    val haptics = LocalHapticFeedback.current
    var draft by remember { mutableStateOf<ReaderProgressDraft?>(null) }
    var adjusting by remember { mutableStateOf(false) }
    var lastScrubbedChapterId by remember { mutableStateOf<Any?>(null) }
    val scope = rememberCoroutineScope()
    val captionMotion = remember(chapters, pageCount, itemCount) {
        ReaderProgressCaptionMotion(scope, SystemClock::uptimeMillis)
    }
    DisposableEffect(captionMotion) {
        onDispose { captionMotion.reset() }
    }
    val interaction = remember(captionMotion) {
        ReaderSeekInteractionSource(onCancel = {
            captionMotion.reset()
            adjusting = false
            draft = null
            lastScrubbedChapterId = null
        }, onStop = captionMotion::reset)
    }
    LaunchedEffect(enabled) {
        if (!enabled) {
            captionMotion.reset()
            adjusting = false
            draft = null
            lastScrubbedChapterId = null
        }
    }
    val shown = draft?.fraction ?: readerProgressVisualFraction(fraction)
    val seekPositionCount = if (paged) (pageCount ?: itemCount) else null
    val latestFraction = rememberUpdatedState(fraction)
    val latestSeekPositionCount = rememberUpdatedState(seekPositionCount)
    // Hold a committed position while navigation catches up, without restarting a grace
    // timer on every live scroll frame or letting a stale draft fight active user scrolling.
    LaunchedEffect(adjusting, draft, seekPending, externalSeekActive, userScrollActive) {
        val pending = draft ?: return@LaunchedEffect
        val action = readerProgressDraftAction(
            adjusting = adjusting,
            hasDraft = true,
            seekPending = seekPending,
            externalSeekActive = externalSeekActive,
            seekReached = readerProgressSeekReached(latestFraction.value, pending.fraction, latestSeekPositionCount.value),
            userScrollActive = userScrollActive,
        )
        when (action) {
            ReaderProgressDraftAction.HOLD -> {
                if (!adjusting && seekPending) {
                    snapshotFlow { latestFraction.value }.first { live ->
                        readerProgressSeekReached(live, pending.fraction, latestSeekPositionCount.value)
                    }
                    draft = null
                }
            }
            ReaderProgressDraftAction.CLEAR_IMMEDIATELY -> draft = null
            ReaderProgressDraftAction.CLEAR_AFTER_GRACE -> {
                withTimeoutOrNull(350L) {
                    snapshotFlow { latestFraction.value }.first { live ->
                        readerProgressSeekReached(live, pending.fraction, latestSeekPositionCount.value)
                    }
                }
                draft = null
            }
        }
    }

    LaunchedEffect(adjusting) {
        if (!adjusting) {
            lastScrubbedChapterId = null
        }
    }

    val pagePreview = remember(shown, draft != null, pageCount, chapterAtFraction) {
        if (pageCount != null && draft == null) chapterAtFraction?.invoke(shown) else null
    }
    val currentPreview = draft?.preview ?: pagePreview
    val activeLabel = currentPreview?.label ?: defaultChapterLabel
    val activeParents = currentPreview?.parents ?: defaultChapterParents

    val index = when (val chosen = draft) {
        null -> chapterIndex
        else -> chosen.chapter.coerceIn(0, chapters.size - 1)
    }
    val turn = if (paged && draft == null) chapters.turnAt(shown) ?: itemTurn else null
    val line = when {
        wholeBook -> ReaderChapterLine(shown)
        else -> turn?.let(chapters::alongTurn) ?: ReaderChapterLine(chapters.within(index, shown))
    }
    val linePlace = ReaderLinePlace(chapters, wholeBook, index, shown, line.shown, paged, held = draft != null, seeking = externalSeekActive)
    val lineJumps = remember { LineJumps(linePlace) }.at(linePlace)
    val ofBook = wholeBook && !separateNotes
    val page = pageCount?.takeIf { it > 0 }?.let { ReaderNavigationPolicy.progressTargetIndex(shown, 0, it - 1) + 1 }
    val pagesLeft = when {
        ofBook -> page?.let { pageCount - it }
        else -> chapters.takeIf { hasChapters }?.pagesLeft(index, shown) ?: pagesLeftInChapter.takeIf { draft == null }
    }
    val percentLeft = 100 - (line.shown * 100).roundToInt()
    @Composable
    fun remainingIn(cramped: Boolean): String = when {
        !enabled -> "…"
        pagesLeft == 0 -> stringResource(if (ofBook) R.string.reader_book_last_page else R.string.reader_chapter_last_page)
        pagesLeft != null -> pluralText(
            when {
                cramped -> R.plurals.library_pages_left
                ofBook -> R.plurals.reader_book_pages_left
                else -> R.plurals.library_pages_left_in_chapter
            },
            pagesLeft, pagesLeft,
        )
        // The pages of the chapter are about to be counted.
        paged && !ofBook && draft == null -> "…"
        else -> stringResource(
            when {
                cramped -> R.string.library_percent_left
                ofBook -> R.string.reader_book_percent_left
                else -> R.string.reader_chapter_percent_left
            },
            percentLeft,
        )
    }
    val remainingShort = remainingIn(cramped = true)
    val remaining = if (barIsCramped()) remainingShort else remainingIn(cramped = false)
    @Composable
    fun positionAt(page: Int?, percent: Int): String = when {
        page != null -> stringResource(R.string.reader_book_page_position, page, requireNotNull(pageCount))
        approximateProgress -> stringResource(R.string.reader_book_estimated_percent_position, percent)
        else -> stringResource(R.string.reader_book_percent_position, percent)
    }
    val position = if (enabled) positionAt(page, (shown * 100).roundToInt()) else "…"
    val positionRoom = positionAt(page?.let { pageCount }, 88)
    // Keep the last complete labels throughout the exit. A pending layout must
    // never replace them with chapter-only counts or an ellipsis mid-animation.
    var lastReadyCaptions by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    if (enabled) lastReadyCaptions = Triple(remaining, remainingShort, position)
    val label = stringResource(if (wholeBook) R.string.reader_track_book else R.string.reader_track_chapter)
    val presence = animateFloatAsState(if (enabled) 1f else 0f, FrogMotion.fade(.004f), label = "progressPresence")
    val captions = lastReadyCaptions ?: Triple("", "", "")
    val follows = adjusting || userScrollActive
    Column(modifier) {
        chapterHeader(
            ReaderPlaceShown(
                adjusting, externalSeekActive, activeLabel, activeParents, captions.first, captions.second, captions.third, positionRoom,
                blur = { if (adjusting && enabled) captionMotion.blurAmount else 0f }, presence = { presence.value },
                wholeBook = wholeBook,
                onWholeBook = if (hasChapters) { wanted ->
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    bookWanted = wanted
                    onShowsBook(wanted)
                } else null,
            ),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (hasChapters) ReaderChapterStep(chapters, index - 1, enabled, colors, onOpenChapter, forward = false)
            ReaderProgressSlider(
                line = line,
                chapters = chapters,
                showsChapters = wholeBook && hasChapters,
                follows = follows,
                jumps = lineJumps,
                onValueChange = { value ->
                    val chapter = if (wholeBook) chapters.indexAt(value) else index
                    val target = if (wholeBook) value else chapters.inBook(chapter, value)
                    if (!adjusting || draft?.fraction != target) {
                        adjusting = true
                        // Resolve once per new position and reuse it for both the
                        // title and haptics. Repeated moves within a page do no work.
                        val preview = if (wholeBook) chapterAtFraction?.invoke(target) else ReaderChapterPreview(chapter, activeLabel, activeParents)
                        draft = ReaderProgressDraft(target, chapter, preview)
                        val currentId = preview?.chapterId ?: chapter
                        if (lastScrubbedChapterId != null && lastScrubbedChapterId != currentId) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                        lastScrubbedChapterId = currentId
                    }
                },
                onValueChangeFinished = {
                    captionMotion.reset()
                    adjusting = false
                    lastScrubbedChapterId = null
                    if (draft?.fraction?.let(onSeek) == true) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    } else {
                        draft = null
                    }
                },
                onScrubMotion = if (wholeBook && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    { book, track -> if (interaction.isDragging) captionMotion.update(book, track, chapters.indexAt(book)) }
                } else null,
                enabled = enabled,
                interactionSource = interaction,
                colors = colors,
                label = label,
                progressDescription = if (wholeBook) position else remaining,
                modifier = Modifier.weight(1f).padding(horizontal = if (hasChapters) 8.dp else 14.dp).height(BarLineHeight),
            )
            if (hasChapters) ReaderChapterStep(chapters, index + 1, enabled, colors, onOpenChapter, forward = true)
        }
    }
}

/** Counts the jumps of the line from one composition to the next. */
private class LineJumps(private var place: ReaderLinePlace) {
    private var count = 0

    fun at(now: ReaderLinePlace): Int {
        if (now != place && readerLineJumps(place, now)) count++
        place = now
        return count
    }
}

private val BarLineHeight = 40.dp

/** The chapter before or after, at that end of the line. */
@Composable
private fun ReaderChapterStep(
    chapters: ReaderBookChapters, index: Int, ready: Boolean, colors: ReaderColors, onOpen: ((item: Int) -> Unit)?, forward: Boolean,
) {
    val enabled = ready && onOpen != null && index in 0 until chapters.size
    val nudge = remember { Animatable(0f, .005f) }
    // The arrow itself is mirrored where books are read from right to left.
    val way = if (forward == (LocalLayoutDirection.current == LayoutDirection.Ltr)) 1f else -1f
    val scope = rememberCoroutineScope()
    ReaderChromeButton(
        stringResource(if (forward) R.string.reader_next_chapter else R.string.reader_previous_chapter), colors,
        {
            if (enabled) {
                // The arrow gives a push the way the page goes.
                scope.launch {
                    nudge.animateTo(1f, FrogMotion.makeWay)
                    nudge.animateTo(0f, FrogMotion.quick())
                }
                onOpen(chapters.item(index))
            }
        },
        enabled = enabled, width = if (forward) BarEndWidth else BarStartWidth, height = BarLineHeight,
    ) {
        Icon(
            frogIcon(if (forward) R.drawable.ic_fr_chevron_right else R.drawable.ic_fr_chevron_left), null,
            Modifier.size(20.dp).graphicsLayer { translationX = nudge.value * way * 4.dp.toPx() },
            if (enabled) colors.onChrome else colors.track,
        )
    }
}

/**
 * Material Slider finishes even a cancelled drag. Clear its draft synchronously
 * before that callback; collecting interactions later can race with navigation.
 */
internal class ReaderSeekInteractionSource(
    private val onStop: () -> Unit = {},
    private val onCancel: () -> Unit,
) : MutableInteractionSource {
    private val delegate = MutableInteractionSource()
    override val interactions = delegate.interactions
    var isDragging = false
        private set

    override suspend fun emit(interaction: Interaction) {
        handleDrag(interaction)
        delegate.emit(interaction)
    }

    override fun tryEmit(interaction: Interaction): Boolean {
        handleDrag(interaction)
        return delegate.tryEmit(interaction)
    }

    private fun handleDrag(interaction: Interaction) {
        when (interaction) {
            is DragInteraction.Start -> isDragging = true
            is DragInteraction.Stop -> {
                isDragging = false
                onStop()
            }
            is DragInteraction.Cancel -> {
                isDragging = false
                onCancel()
            }
        }
    }
}
