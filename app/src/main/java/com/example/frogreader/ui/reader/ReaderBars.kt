package com.example.frogreader.ui.reader

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.ReaderChromeStyle
import com.example.frogreader.data.parser.EpubSourceDestination
import com.example.frogreader.ui.theme.appColorSchemeFor
import com.example.frogreader.ui.theme.isDark
import com.example.frogreader.ui.theme.texturedBackground
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/** Hides/shows system bars with the chrome and keeps icon contrast correct. */
@Composable
internal fun SystemBarsEffect(
    theme: AppTheme,
    chromeVisible: Boolean,
    restoreTheme: AppTheme = theme,
    /** The status bar lies on black, whatever the theme. */
    blackTop: Boolean = false,
) {
    val activity = LocalActivity.current
    val exitTheme by rememberUpdatedState(restoreTheme)

    LaunchedEffect(theme, chromeVisible, blackTop) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !theme.isDark() && !blackTop
        controller.isAppearanceLightNavigationBars = !theme.isDark()
        // Transient-by-swipe, not BEHAVIOR_DEFAULT: under DEFAULT anything that
        // reveals the bars leaves them up for good, and immersion measurably
        // lasted about three seconds before some system event ended it.
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (!chromeVisible) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val window = activity?.window ?: return@onDispose
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            // Reset the BEHAVIOUR first, and not just the visibility. Left in
            // BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE, the status bar comes back
            // as a TRANSIENT bar — which Android draws with its own translucent
            // dark scrim — and only loses it once the system settles the bar
            // into a normal one. That was the dark band flashing across the top
            // of the library for a tenth of a second after closing a book.
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.isAppearanceLightStatusBars = !exitTheme.isDark()
            controller.isAppearanceLightNavigationBars = !exitTheme.isDark()
        }
    }
}

// -------------------------------------------------------------------- chrome

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderTopBar(
    visible: Boolean,
    title: String,
    author: String?,
    colors: ReaderColors,
    chromeStyle: ReaderChromeStyle,
    searchVisible: Boolean,
    searchInput: TextFieldValue,
    onSearchInputChange: (TextFieldValue) -> Unit,
    onSearch: () -> Unit,
    onBack: () -> Unit,
    onCloseSearch: () -> Unit,
    modifier: Modifier = Modifier,
    panelFraction: () -> Float = { 0f },
    chromeMorph: State<Float> = rememberReaderChromeFloatingProgress(chromeStyle),
) {
    val layoutDirection = LocalLayoutDirection.current
    val safePadding = WindowInsets.systemBarsIgnoringVisibility.only(
        WindowInsetsSides.Horizontal + WindowInsetsSides.Top,
    ).asPaddingValues()
    val safeStart = safePadding.calculateStartPadding(layoutDirection)
    val safeEnd = safePadding.calculateEndPadding(layoutDirection)
    val safeTop = safePadding.calculateTopPadding()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val hasSearchQuery = searchInput.text.isNotEmpty()
    val headerAlpha by animateFloatAsState(
        targetValue = if (searchVisible) 0f else 1f,
        animationSpec = tween(120),
        label = "readerHeaderAlpha",
    )

    AnimatedVisibility(
        visible = visible || searchVisible,
        modifier = modifier,
        enter = slideInVertically { -it },
        exit = slideOutVertically { -it },
    ) {
        val floatingProgress = chromeMorph.value.coerceIn(0f, 1f)
        ReaderBarSurface(
            colors = colors,
            chromeStyle = chromeStyle,
            topBar = true,
            floatingProgress = floatingProgress,
            modifier = readerBarFade()
                .graphicsLayer {
                    // Ignore drawer pull when searching so the field stays put.
                    translationY = if (searchVisible) 0f else -panelFraction() * size.height * 1.25f
                }
                .padding(
                    start = lerp(0.dp, safeStart + 16.dp, floatingProgress),
                    end = lerp(0.dp, safeEnd + 16.dp, floatingProgress),
                    top = lerp(0.dp, safeTop + 8.dp, floatingProgress),
                    bottom = lerp(0.dp, 8.dp, floatingProgress),
                )
                .fillMaxWidth(),
        ) {
            // The book header always measures the bar. Search fills that exact
            // space, including wrapped metadata, without changing its height.
            Box(
                modifier = Modifier.padding(
                    start = lerp(safeStart, 0.dp, floatingProgress),
                    end = lerp(safeEnd, 0.dp, floatingProgress),
                    top = lerp(safeTop, 0.dp, floatingProgress),
                ),
            ) {
                ReaderBookHeader(
                    title, author, colors, onBack, onSearch, chromeStyle,
                    enabled = !searchVisible,
                    floatingProgress = floatingProgress,
                    largestTitleSp = 15,
                    modifier = Modifier
                        .graphicsLayer { alpha = headerAlpha }
                        .then(if (searchVisible) Modifier.clearAndSetSemantics {} else Modifier),
                )
                AnimatedVisibility(
                    visible = searchVisible,
                    modifier = Modifier.matchParentSize(),
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(100)),
                ) {
                    LaunchedEffect(searchVisible) {
                        if (searchVisible) {
                            focusRequester.requestFocus()
                            keyboard?.show()
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxSize()
                            .padding(horizontal = lerp(12.dp, 6.dp, floatingProgress), vertical = 6.dp),
                    ) {
                        ReaderChromeButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.reader_back),
                            colors = colors,
                            onClick = {
                                keyboard?.hide()
                                onCloseSearch()
                            },
                            chromeStyle = chromeStyle,
                            floatingProgress = floatingProgress,
                        )
                        Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            if (!hasSearchQuery) {
                                Text(
                                    text = stringResource(R.string.reader_search_placeholder),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.onChromeVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = searchInput,
                                onValueChange = onSearchInputChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onChrome),
                                cursorBrush = SolidColor(colors.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester),
                            )
                        }
                        ReaderChromeButton(
                            icon = if (hasSearchQuery) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = stringResource(
                                if (hasSearchQuery) R.string.reader_search_clear else R.string.reader_search,
                            ),
                            colors = colors,
                            onClick = {
                                if (hasSearchQuery) onSearchInputChange(TextFieldValue())
                                focusRequester.requestFocus()
                                keyboard?.show()
                            },
                            chromeStyle = chromeStyle,
                            floatingProgress = floatingProgress,
                        )
                    }
                }
            }
        }

    }
}

/** What the pull-up panel of the bottom bar is currently showing. */
private enum class BarPanel { SETTINGS, CONTENTS }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderBottomBar(
    visible: Boolean,
    chromeMorph: State<Float>,
    showReturnButton: Boolean,
    returnLabel: String,
    returnIcon: ImageVector,
    onReturn: () -> Unit,
    allowBackDismiss: Boolean,
    colors: ReaderColors,
    panelFraction: androidx.compose.runtime.MutableFloatState,
    pagination: ReaderViewModel.PaginationHolder?,
    fullPages: List<BookPage>?,
    displayedIndex: IntState,
    pagePosition: State<Pair<Int, Int>?>,
    livePagedProgress: State<ReaderPagedProgress?>,
    scrollProgressModel: ScrollProgressModel,
    liveScrollProgress: State<ScrollProgressSample?>,
    scrollUserActive: State<Boolean>,
    renderedPageIndex: State<ReaderPageIndex?>,
    pendingChapter: ReaderReturnLocation.Main?,
    bookmarkWindow: Int,
    epubOpeningFraction: (Float) -> Float?,
    epubOpeningFractionForLocal: (Float) -> Float?,
    /** False while paged-mode page counts are still being computed. */
    progressValuesReady: Boolean,
    ready: ReaderState.Ready,
    book: Book?,
    modifier: Modifier = Modifier,
    seekPending: Boolean = false,
    externalSeekActive: Boolean = false,
    /** Returns true only when the committed value changes the discrete destination. */
    onSeekBook: (Float) -> Boolean,
    viewportBelowNoticePx: Int?,
    settings: ReaderSettings,
    appSettings: AppSettings,
    brightness: Float?,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onUpdateApp: ((AppSettings) -> AppSettings) -> Unit,
    onBrightnessChange: (Float?) -> Unit,
    onChapterClick: (ReaderNavigationTarget) -> Unit,
    onBookmarkClick: (Int) -> Unit,
    onRemoveBookmark: (String) -> Unit,
    quoteActions: QuoteActions,
    onToggleBookmark: () -> Unit,
) {
    val chromeStyle = appSettings.readerChromeStyle
    val floatingProgress = chromeMorph.value.coerceIn(0f, 1f)
    val layoutDirection = LocalLayoutDirection.current
    val panelScheme = appColorSchemeFor(appSettings.theme, appSettings.dynamicColor)
    val safeInsets = WindowInsets.systemBarsIgnoringVisibility.only(
        WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
    ).asPaddingValues()
    val safeStart = safeInsets.calculateStartPadding(layoutDirection)
    val safeEnd = safeInsets.calculateEndPadding(layoutDirection)
    val safeBottom = safeInsets.calculateBottomPadding()
    val safeLeft = safeInsets.calculateLeftPadding(LayoutDirection.Ltr)
    val safeRight = safeInsets.calculateRightPadding(LayoutDirection.Ltr)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val outerStart = lerp(0.dp, safeStart + 16.dp, floatingProgress)
    val outerEnd = lerp(0.dp, safeEnd + 16.dp, floatingProgress)
    val outerTop = lerp(0.dp, 8.dp, floatingProgress)
    val outerBottom = lerp(0.dp, safeBottom + 8.dp, floatingProgress)
    val innerStart = lerp(safeStart, 0.dp, floatingProgress) + 12.dp
    val innerEnd = lerp(safeEnd, 0.dp, floatingProgress) + 12.dp
    val innerTop = lerp(6.dp, 8.dp, floatingProgress)
    val innerBottom = lerp(safeBottom, 0.dp, floatingProgress) + 8.dp
    // Keep settings laid out at their Floating width. Wrapping a label partway
    // through a morph would move every row below it, including the style picker.
    val settingsStartGutter = with(density) {
        ((safeStart + 16.dp).roundToPx() + 12.dp.roundToPx() -
            outerStart.roundToPx() - innerStart.roundToPx()).toDp()
    }
    val settingsEndGutter = with(density) {
        ((safeEnd + 16.dp).roundToPx() + 12.dp.roundToPx() -
            outerEnd.roundToPx() - innerEnd.roundToPx()).toDp()
    }

    // The panel pulls out of the bar itself (no modal sheet). Two stops:
    // half a screen by default (the page stays visible for live preview),
    // and fully open — the bar's top edge aligned with the top bar's pill.
    // The chrome around the panel is measured, not guessed, so the full
    // height is exact on any screen.
    val windowHeightPx = viewportBelowNoticePx?.toFloat() ?: LocalWindowInfo.current.containerSize.height.toFloat()
    val screenHeight = with(density) { windowHeightPx.toDp() }
    // Half-open height: starts as an estimate, then snaps to the measured
    // height of the settings content up to the margins/mode row, so exactly
    // that much is visible when the panel opens.
    var preferredPeekPx by remember {
        mutableFloatStateOf(with(density) { (screenHeight * 0.48f).toPx() })
    }
    val statusTopPx = if (viewportBelowNoticePx != null) 0f else with(density) {
        WindowInsets.systemBarsIgnoringVisibility.asPaddingValues().calculateTopPadding().toPx()
    }
    val classicPaddingPx = with(density) { 6.dp.roundToPx() + (safeBottom + 8.dp).roundToPx() }
    val currentPaddingPx = with(density) { innerTop.roundToPx() + innerBottom.roundToPx() }
    val floatingPaddingPx = with(density) { 8.dp.roundToPx() * 3 + (safeBottom + 8.dp).roundToPx() }
    val outerPaddingPx = with(density) { outerTop.roundToPx() + outerBottom.roundToPx() }
    var barChromePx by remember { mutableFloatStateOf(with(density) { 110.dp.toPx() }) }
    // Keep the drawer's anchors fixed during the morph. Only the revealed
    // height above peek changes as the Floating gutters use more of the viewport.
    val fullPx = (windowHeightPx - statusTopPx - classicPaddingPx - barChromePx).coerceAtLeast(0f)
    val maxMorphInsetPx = (floatingPaddingPx - classicPaddingPx).toFloat()
    val peekLimitPx = (fullPx - maxMorphInsetPx).coerceAtLeast(0f)
    val halfPx = preferredPeekPx.coerceAtMost(peekLimitPx)
    val morphInsetPx = (outerPaddingPx + currentPaddingPx - classicPaddingPx).toFloat()
    val expandedHeightScale = (1f - morphInsetPx / (fullPx - halfPx).coerceAtLeast(1f)).coerceIn(0f, 1f)
    val panelMotion = remember(scope) { ReaderPanelMotion(scope) }
    fun revealedPanelHeight(height: Float) =
        minOf(height, halfPx) + (height - halfPx).coerceAtLeast(0f) * expandedHeightScale
    val panelHeight = remember(panelMotion, halfPx, expandedHeightScale) {
        derivedStateOf { revealedPanelHeight(panelMotion.height.value) }
    }
    val panelOpen by remember(panelMotion) { derivedStateOf { panelMotion.isOpen } }
    val panelMounted by remember(panelHeight) { derivedStateOf { panelHeight.value > 0.5f } }
    val expanded by remember(panelMotion, fullPx) {
        derivedStateOf { panelMotion.isOpen && panelMotion.targetHeight >= fullPx - 1f }
    }
    val returnThresholdPx = with(density) { 12.dp.toPx() }
    val panelClearedReturn by remember(panelHeight, returnThresholdPx) {
        derivedStateOf { panelHeight.value <= returnThresholdPx }
    }
    val showCollapsedHandle = appSettings.showCollapsedReaderHandle
    val handleRevealPx = with(density) { 48.dp.toPx() }
    val handleFullPx = with(density) { ReaderPanelHandleHeight.roundToPx() }
    val handleMounted by remember(panelHeight, showCollapsedHandle) {
        derivedStateOf { showCollapsedHandle || panelHeight.value > 0.5f }
    }
    var panelContent by remember { mutableStateOf(BarPanel.SETTINGS) }
    var contentsOpenRequest by remember { mutableIntStateOf(0) }

    // Wrapped metadata and rotation can reduce the room available to the drawer.
    LaunchedEffect(fullPx) {
        if (panelMotion.targetHeight > fullPx) panelMotion.animateTo(fullPx)
    }

    fun settlePanel(targetPx: Float) = panelMotion.animateTo(targetPx)

    // This panel is visually above the book, so Android Back must dismiss it
    // before leaving the reader. Its handler follows the reader-level
    // handler, which gives the topmost surface the expected priority.
    PredictiveBackHandler(enabled = allowBackDismiss && visible && panelOpen) { progress ->
        panelMotion.beginBack()
        try {
            progress.collect { event -> panelMotion.seekBack(event.progress) }
            panelMotion.finishBack(committed = true)
        } catch (cancelled: CancellationException) {
            panelMotion.finishBack(committed = false)
            throw cancelled
        }
    }

    fun settleWithVelocity(velocity: Float) {
        val position = panelMotion.targetHeight
        val anchors = listOf(0f, halfPx, fullPx)
        val target = when {
            // A long/strong fling skips straight to the end position.
            velocity < -2500f -> fullPx
            velocity > 2500f -> 0f
            velocity < -400f -> anchors.filter { it > position + 1f }.minOrNull() ?: fullPx
            velocity > 400f -> anchors.filter { it < position - 1f }.maxOrNull() ?: 0f
            else -> anchors.minByOrNull { abs(it - position) } ?: 0f
        }
        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
        settlePanel(target)
    }

    // The bar remains draggable even when the collapsed handle is hidden.
    // Scrolling children consume their own gestures before this parent.
    val panelDrag = Modifier.draggable(
        orientation = Orientation.Vertical,
        onDragStarted = { panelMotion.startDrag() },
        state = rememberDraggableState { delta ->
            panelMotion.dragBy(delta, fullPx)
        },
        onDragStopped = { velocity -> settleWithVelocity(velocity) },
    )

    // Expand before scrolling; downward content drags shrink only at the top.
    val panelNestedScroll = remember(panelMotion, appSettings.expandReaderPanelsOnSwipe) {
        ReaderPanelNestedScrollConnection(panelMotion, fullPx, ::settleWithVelocity)
    }
    SideEffect { panelNestedScroll.update(fullPx, ::settleWithVelocity) }

    /** Opens [content], or closes the panel when its button is tapped again. */
    fun togglePanel(content: BarPanel) {
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        when {
            !panelMotion.isOpen -> {
                if (content == BarPanel.CONTENTS) contentsOpenRequest++
                panelContent = content
                settlePanel(halfPx)
            }

            panelContent != content -> {
                if (content == BarPanel.CONTENTS) contentsOpenRequest++
                panelContent = content
            }
            else -> settlePanel(0f)
        }
    }

    val visibilityState = remember { MutableTransitionState(visible) }
    visibilityState.targetState = visible

    // Hiding the chrome (center tap) puts the panel away only after the bar
    // has finished sliding off-screen so the open drawer exits intact.
    LaunchedEffect(visibilityState) {
        snapshotFlow {
            !visibilityState.currentState && !visibilityState.targetState && visibilityState.isIdle
        }.collect { hiddenAndIdle ->
            if (hiddenAndIdle) {
                panelMotion.snapTo(0f)
            }
        }
    }

    // Share the pull progress with the rest of the chrome (top bar).
    LaunchedEffect(halfPx) {
        snapshotFlow { (panelMotion.height.value / halfPx.coerceAtLeast(1f)).coerceIn(0f, 1f) }
            .collect { panelFraction.floatValue = it }
    }

    AnimatedVisibility(
        visibleState = visibilityState,
        modifier = modifier,
        enter = slideInVertically { it },
        exit = slideOutVertically { it },
    ) {
        val resources = LocalResources.current
        val epubOpening = ready.epubOpening
        val chapterContexts = remember(
            ready.navigation, ready.chapterStarts, ready.chapterTitles, ready.chapterDepths, ready.items.size,
        ) {
            ReaderChapterContexts(
                ready.navigation, ready.chapterStarts, ready.chapterTitles,
                ready.chapterDepths, ready.items.size,
            )
        }
        val sourceNavigation = epubOpening?.navigation.orEmpty()
        val sourceContents = remember(sourceNavigation) { ReaderContentsTree(sourceNavigation.map { it.depth }) }
        val sourceNavigationByDocument = remember(sourceNavigation) {
            sourceNavigation.indices.groupBy { sourceNavigation[it].destination.spineOrdinal }
        }
        val sourceDocumentNumbers = remember(epubOpening) {
            epubOpening?.documents.orEmpty().mapIndexed { index, document -> document.spineOrdinal to index + 1 }.toMap()
        }
        fun sourceNavigationIndex(destination: EpubSourceDestination, title: String? = null): Int? {
            val sameDocument = sourceNavigationByDocument[destination.spineOrdinal].orEmpty()
            return sameDocument.firstOrNull { title != null && sourceNavigation[it].title == title }
                ?: sameDocument.firstOrNull { sourceNavigation[it].destination == destination }
                ?: sameDocument.firstOrNull()
        }
        fun sourceParents(index: Int): List<String> = sourceContents.ancestorsOf(index).asReversed()
            .mapNotNull { sourceNavigation[it].title?.takeIf(String::isNotBlank) }
        val chapterUiState by remember(
            pendingChapter, settings.readingMode, livePagedProgress, displayedIndex,
            ready.chapterStarts, chapterContexts, ready.epubDestination, sourceNavigation, sourceContents,
        ) {
            derivedStateOf {
                val uiItem = pendingChapter?.flatItemIndex
                    ?: livePagedProgress.value?.itemIndex.takeIf { settings.readingMode == ReadingMode.PAGES }
                    ?: displayedIndex.intValue
                val chapter = ReaderNavigationPolicy.chapterIndexAt(ready.chapterStarts, uiItem)
                val local = chapterContexts.at(uiItem, chapter)
                val sourceIndex = ready.epubDestination?.let { sourceNavigationIndex(it, local.title) }
                val context = if (sourceIndex == null) local else local.copy(
                    title = local.title ?: sourceNavigation[sourceIndex].title,
                    parents = sourceParents(sourceIndex),
                    navigationIndex = sourceIndex,
                )
                Triple(chapter, context, uiItem)
            }
        }
        val currentChapter = chapterUiState.first
        val chapterContext = chapterUiState.second
        val currentFlatItemIndex = chapterUiState.third
        // The page starts remain available to the expanded table of contents.
        val indexedPages = renderedPageIndex.value.takeIf { settings.readingMode == ReadingMode.PAGES }
        val chapterStartPages = remember(pagination, ready.chapterStarts, indexedPages, settings.startChaptersOnNewPage) {
            if (indexedPages != null) ready.chapterStarts.indices.map {
                if (settings.startChaptersOnNewPage) indexedPages.chapterStartPage(it, ready.chapterStarts) ?: -1
                else indexedPages.pageAt(ready.chapterStarts[it])
            }
            else pagination?.takeIf { !it.partial }?.pages?.takeIf { it.isNotEmpty() }?.let { pages ->
                ready.chapterStarts.map { start ->
                    ReaderNavigationPolicy.pageIndexForLocation(pages, ReaderReturnLocation.Main(start)) ?: 0
                }
            }
        }
        val totalPages by remember(pagePosition) { derivedStateOf { pagePosition.value?.second } }
        // Indexed seeks retain the source-element percentage throughout layout preparation.
        val usePages = totalPages != null && chapterStartPages != null && indexedPages == null &&
            settings.readingMode == ReadingMode.PAGES
        val bookChapterStarts = remember(ready.navigation, ready.chapterStarts, ready.chapterDepths, ready.items.size) {
            readerBookChapterStarts(ready.navigation, ready.chapterStarts, ready.chapterDepths, ready.items.size)
        }
        val bookChapterStops = remember(
            ready.book.isMarkdownBundle, bookChapterStarts, fullPages, usePages,
            ready.items.size, epubOpening, settings.readingMode, scrollProgressModel,
        ) {
            if (ready.book.isMarkdownBundle) {
                emptyList()
            } else if (epubOpening != null) {
                val destinations = sourceNavigation.map { it.destination }
                    .filter { it.spineOrdinal in sourceDocumentNumbers }
                destinations.ifEmpty { epubOpening.documents }.map { epubOpening.fraction(it, 0f) }.distinct().sorted()
            } else if (settings.readingMode == ReadingMode.SCROLL) {
                bookChapterStarts.map { start -> scrollProgressModel.fractionForGlobalItem(start) }
            } else bookChapterStarts.map { start ->
                if (usePages && fullPages != null) {
                    (ReaderNavigationPolicy.pageIndexForLocation(fullPages, ReaderReturnLocation.Main(start)) ?: 0)
                        .toFloat() / (fullPages.size - 1).coerceAtLeast(1)
                } else start.toFloat() / (ready.items.size - 1).coerceAtLeast(1)
            }
        }
        val pagesLeftAtFraction = remember(indexedPages, fullPages, usePages, ready.chapterStarts, ready.items.size) {
            when {
                usePages && fullPages != null -> { fraction: Float ->
                    val page = ReaderNavigationPolicy.progressTargetIndex(fraction, 0, fullPages.lastIndex)
                    pageCounterInfoForPage(fullPages, page) {
                        ReaderNavigationPolicy.chapterIndexAt(ready.chapterStarts, it)
                    }?.pagesLeftInChapter
                }
                indexedPages != null -> { fraction: Float ->
                    val item = ReaderNavigationPolicy.progressTargetIndex(fraction, 0, ready.items.lastIndex)
                    indexedPages.counter(indexedPages.pageAt(item, Int.MAX_VALUE), ready.chapterStarts)?.pagesLeftInChapter
                }
                else -> null
            }
        }
        val chapterAtFraction = remember(
            ready.book.title, ready.chapterStarts, ready.items.size, chapterContexts, usePages, totalPages, fullPages,
            chapterStartPages, resources, pendingChapter, chapterContext, currentChapter, epubOpening, sourceContents,
            settings.readingMode, scrollProgressModel,
        ) {
            { f: Float ->
                if (epubOpening != null) {
                    val (destination, _) = epubOpening.locate(f)
                    val index = sourceNavigationIndex(destination)
                    val title = index?.let { sourceNavigation[it].title }?.takeIf(String::isNotBlank)
                    val number = sourceDocumentNumbers[destination.spineOrdinal] ?: 1
                    ReaderChapterPreview(
                        chapterId = index?.let { "nav_$it" } ?: destination.spineOrdinal,
                        label = title ?: resources.getString(R.string.reader_chapter_n, number),
                        parents = index?.let { readerVisibleChapterParents(ready.book.title, sourceParents(it)) }.orEmpty(),
                    )
                } else if (ready.book.isMarkdownBundle || pendingChapter != null) {
                    ReaderChapterPreview(
                        chapterId = chapterContext.navigationIndex?.let { "nav_$it" } ?: "chap_$currentChapter",
                        label = chapterContext.title
                            ?: resources.getString(R.string.reader_chapter_n, currentChapter + 1),
                        parents = if (ready.book.isMarkdownBundle) emptyList()
                        else readerVisibleChapterParents(ready.book.title, chapterContext.parents),
                    )
                } else if (settings.readingMode == ReadingMode.SCROLL) {
                    val safeItem = scrollProgressModel.resolvePosition(f).globalItemIndex
                        .coerceIn(0, (ready.items.size - 1).coerceAtLeast(0))
                    val chapter = ReaderNavigationPolicy.chapterIndexAt(ready.chapterStarts, safeItem)
                    val ctx = chapterContexts.at(safeItem, chapter)
                    ReaderChapterPreview(
                        chapterId = ctx.navigationIndex?.let { "nav_$it" } ?: "chap_$chapter",
                        label = ctx.title?.takeIf(String::isNotBlank)
                            ?: resources.getString(R.string.reader_chapter_n, chapter + 1),
                        parents = readerVisibleChapterParents(ready.book.title, ctx.parents),
                    )
                } else resolveReaderChapterPreview(
                    fraction = f,
                    usePages = usePages,
                    pageCount = if (usePages) totalPages else null,
                    fullPages = fullPages,
                    chapterStartPages = chapterStartPages,
                    chapterStarts = ready.chapterStarts,
                    itemCount = ready.items.size,
                    chapterAtItem = { ReaderNavigationPolicy.chapterIndexAt(ready.chapterStarts, it) },
                    chapterContexts = chapterContexts,
                    bookTitle = ready.book.title,
                    defaultChapterName = { chap -> resources.getString(R.string.reader_chapter_n, chap + 1) },
                )
            }
        }
        val bookmarked by remember(book, bookmarkWindow, displayedIndex) {
            derivedStateOf {
                val current = displayedIndex.intValue
                book?.bookmarks?.any { it.flatIndex in current..(current + bookmarkWindow) } == true
            }
        }
        val chapterParents = remember(ready.book.title, chapterContext.parents) {
            readerVisibleChapterParents(ready.book.title, chapterContext.parents)
        }
        val chapterLabel = chapterContext.title
            ?: stringResource(R.string.reader_chapter_n, currentChapter + 1)

        Column(
            modifier = readerBarFade()
                .fillMaxWidth()
                .padding(start = outerStart, end = outerEnd, top = outerTop, bottom = outerBottom),
        ) {
            // Share chrome motion, but cancel the panel's upward growth for
            // the exiting button. It fades at its original position while
            // settings open immediately underneath it.
            ReaderReturnAffordance(
                // Reveal as soon as the panel clears the button, without
                // waiting for the spring's almost invisible settling tail.
                visible = showReturnButton && !panelOpen && panelClearedReturn,
                colors = colors,
                onClick = onReturn,
                label = returnLabel,
                icon = returnIcon,
                containerColor = if (appSettings.theme == AppTheme.SEPIA) colors.controlButton else colors.chrome,
                modifier = Modifier
                    .align(AbsoluteAlignment.Right)
                    .absolutePadding(
                        left = lerp(safeLeft, 0.dp, floatingProgress),
                        right = lerp(safeRight + 8.dp, 0.dp, floatingProgress),
                    )
                    // Align the button face, excluding the shadow's invisible
                    // horizontal gutter from the width used by the Column.
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val gutter = 12.dp.roundToPx()
                        layout((placeable.width - gutter * 2).coerceAtLeast(0), placeable.height) {
                            placeable.place(-gutter, 0)
                        }
                    }
                    .zIndex(1f)
                    .graphicsLayer { translationY = panelHeight.value },
            )
            ReaderBarSurface(
                colors = colors,
                chromeStyle = chromeStyle,
                topBar = false,
                floatingProgress = floatingProgress,
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        val visiblePx = panelHeight.value.roundToInt().coerceAtLeast(0)
                        val frac = if (showCollapsedHandle) 1f
                            else (panelHeight.value / handleRevealPx).coerceIn(0f, 1f)
                        val currentHandlePx = (handleFullPx * frac).roundToInt()
                        val measuredChromePx = (
                            size.height - visiblePx - currentHandlePx + handleFullPx - currentPaddingPx
                            ).toFloat().coerceAtLeast(0f)
                        if (abs(measuredChromePx - barChromePx) > 1.5f) {
                            barChromePx = measuredChromePx
                        }
                    },
            ) {
                Column(
                    modifier = Modifier
                        .then(panelDrag)
                        .padding(start = innerStart, end = innerEnd, top = innerTop, bottom = innerBottom),
                ) {
                    ReaderFooterProgressHost(
                        ready = ready,
                        book = book,
                        settings = settings,
                        usePages = usePages,
                        displayedIndex = displayedIndex,
                        pagePosition = pagePosition,
                        livePagedProgress = livePagedProgress,
                        scrollProgressModel = scrollProgressModel,
                        liveScrollProgress = liveScrollProgress,
                        scrollUserActive = scrollUserActive,
                        epubOpeningFraction = epubOpeningFraction,
                        epubOpeningFractionForLocal = epubOpeningFractionForLocal,
                        chapterLabel = chapterLabel,
                        chapterParents = chapterParents,
                        bookPageCount = if (usePages) totalPages else null,
                        chapterStops = bookChapterStops,
                        pagesLeftAtFraction = pagesLeftAtFraction,
                        chapterAtFraction = chapterAtFraction,
                        progressValuesReady = progressValuesReady,
                        seekPending = seekPending,
                        externalSeekActive = externalSeekActive,
                        colors = colors,
                        chromeStyle = chromeStyle,
                        floatingProgress = floatingProgress,
                        floatingTrackWidthDifference = settingsStartGutter + settingsEndGutter,
                        contentsSelected = panelOpen && panelContent == BarPanel.CONTENTS,
                        settingsSelected = panelOpen && panelContent == BarPanel.SETTINGS,
                        onContents = { togglePanel(BarPanel.CONTENTS) },
                        onSettings = { togglePanel(BarPanel.SETTINGS) },
                        onSeekBook = onSeekBook,
                        panelContent = {
                            // Follow the actual drawer height, including reversed drags and
                            // predictive Back, without recomposing on every animation frame.
                            if (handleMounted) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            alpha = if (showCollapsedHandle) 1f
                                                else (panelHeight.value / handleRevealPx).coerceIn(0f, 1f)
                                            clip = true
                                        }
                                        .layout { measurable, constraints ->
                                            val fraction = if (showCollapsedHandle) 1f
                                                else (panelHeight.value / handleRevealPx).coerceIn(0f, 1f)
                                            val visibleHandlePx = (handleFullPx * fraction).roundToInt().coerceAtLeast(0)
                                            val placeable = measurable.measure(
                                                constraints.copy(minHeight = handleFullPx, maxHeight = handleFullPx),
                                            )
                                            layout(placeable.width, visibleHandlePx) {
                                                placeable.place(0, 0)
                                            }
                                        },
                                ) {
                                    ReaderPanelHandle(
                                        colors = colors,
                                        expanded = expanded,
                                        open = panelOpen,
                                        onToggleExpand = {
                                            when {
                                                !panelOpen -> togglePanel(panelContent)
                                                else -> {
                                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                    settlePanel(
                                                        if (!expanded) fullPx
                                                        else if (halfPx < fullPx - 1f) halfPx
                                                        else 0f,
                                                    )
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                            // Panel revealed by the pull: settings or contents/bookmarks/
                            // quotes, depending on which button summoned it.
                            if (panelMounted) {
                                val panelMeasureState = remember { intArrayOf(0) }
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .clipToBounds()
                                        .layout { measurable, constraints ->
                                            val visiblePx = panelHeight.value.roundToInt().coerceIn(0, constraints.maxHeight)
                                            val targetPx = revealedPanelHeight(panelMotion.targetHeight)
                                                .roundToInt().coerceIn(0, constraints.maxHeight)
                                            val maxPx = revealedPanelHeight(fullPx).roundToInt().coerceIn(0, constraints.maxHeight)
                                            val peekPx = halfPx.roundToInt().coerceIn(0, maxPx)
                                            var measurePx = panelMeasureState[0].coerceAtMost(constraints.maxHeight)
                                            if (panelMotion.isDragging) {
                                                if (visiblePx > measurePx || measurePx == 0) {
                                                    measurePx = if (visiblePx <= peekPx && peekPx > 0) peekPx else maxPx
                                                }
                                            } else if (targetPx > 0) {
                                                if (targetPx > measurePx || visiblePx <= targetPx) {
                                                    measurePx = targetPx
                                                }
                                            } else if (measurePx == 0) {
                                                measurePx = peekPx.coerceAtLeast(visiblePx)
                                            }
                                            measurePx = measurePx.coerceIn(visiblePx, constraints.maxHeight)
                                            panelMeasureState[0] = measurePx
                                            val placeable = measurable.measure(
                                                constraints.copy(minHeight = measurePx, maxHeight = measurePx),
                                            )
                                            layout(placeable.width, visiblePx) {
                                                placeable.place(0, 0)
                                            }
                                        },
                                ) {
                                    Column(
                                        Modifier
                                            .fillMaxSize()
                                            .texturedBackground(colors.chrome)
                                            .then(
                                                if (appSettings.expandReaderPanelsOnSwipe) {
                                                    Modifier.nestedScroll(panelNestedScroll)
                                                } else Modifier,
                                            ),
                                    ) {
                                        when (panelContent) {
                                            BarPanel.SETTINGS -> {
                                                val pageCounterInfo by remember(
                                                    pagePosition, livePagedProgress, indexedPages, pagination, usePages, ready,
                                                ) {
                                                    derivedStateOf {
                                                        val pageInfo = pagePosition.value
                                                        if (pageInfo != null && (usePages || indexedPages != null)) {
                                                            val currentPageIndex = (livePagedProgress.value?.ordinal ?: pageInfo.first.toFloat())
                                                                .roundToInt()
                                                                .coerceIn(0, (pageInfo.second - 1).coerceAtLeast(0))
                                                            if (indexedPages != null) {
                                                                indexedPages.counter(currentPageIndex, ready.chapterStarts)
                                                            } else {
                                                                pagination?.takeIf { !it.partial && it.pages.size == pageInfo.second }?.let {
                                                                    pageCounterInfoForPage(it.pages, currentPageIndex, ready::chapterAt)
                                                                }
                                                            }
                                                        } else null
                                                    }
                                                }
                                                ReaderSettingsPanel(
                                                    settings = settings,
                                                    appSettings = appSettings,
                                                    colors = colors,
                                                    modifier = Modifier.weight(1f).padding(
                                                        start = settingsStartGutter.coerceAtLeast(0.dp),
                                                        end = settingsEndGutter.coerceAtLeast(0.dp),
                                                    ),
                                                    preserveScrollEnd = true,
                                                    isMarkdown = ready.book.format == BookFormat.MD,
                                                    publisherStyle = ready.publisherStyle,
                                                    brightness = brightness,
                                                    pageCounterInfo = pageCounterInfo,
                                                    onUpdate = onUpdate,
                                                    onUpdateApp = onUpdateApp,
                                                    onBrightnessChange = onBrightnessChange,
                                                    onPeekHeight = { measured ->
                                                        val target = measured +
                                                            with(density) { 10.dp.toPx() }
                                                        if (abs(target - halfPx) > 2f) {
                                                            val previous = halfPx
                                                            preferredPeekPx = target
                                                            panelMotion.updatePeek(previous, target.coerceAtMost(peekLimitPx))
                                                        }
                                                    },
                                                )
                                            }

                                            BarPanel.CONTENTS -> ReaderPanelsContent(
                                                colorScheme = panelScheme,
                                                ready = ready,
                                                book = book,
                                                currentChapter = currentChapter,
                                                currentNavigationIndex = chapterContext.navigationIndex,
                                                currentFlatIndex = currentFlatItemIndex,
                                                openRequest = contentsOpenRequest,
                                                chapterStartPages = chapterStartPages,
                                                onChapterClick = onChapterClick,
                                                onBookmarkClick = { flatIndex ->
                                                    settlePanel(0f)
                                                    onBookmarkClick(flatIndex)
                                                },
                                                onRemoveBookmark = onRemoveBookmark,
                                                colors = colors,
                                                quoteActions = QuoteActions(
                                                    onOpen = { quote ->
                                                        settlePanel(0f)
                                                        quoteActions.onOpen(quote)
                                                    },
                                                    onCopy = quoteActions.onCopy,
                                                    onNote = quoteActions.onNote,
                                                    onRecolor = quoteActions.onRecolor,
                                                    onRemove = quoteActions.onRemove,
                                                ),
                                                quotesNewestFirst = appSettings.readerQuotesNewestFirst,
                                                onQuotesNewestFirst = { newest -> onUpdateApp { it.copy(readerQuotesNewestFirst = newest) } },
                                                bookmarked = bookmarked,
                                                onToggleBookmark = onToggleBookmark,
                                            )
                                        }
                                    }
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

/** Isolates high-frequency live scroll/swipe progress reads to the footer progress bar. */
@Composable
private fun ReaderFooterProgressHost(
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
    chapterStops: List<Float>,
    pagesLeftAtFraction: ((Float) -> Int?)?,
    chapterAtFraction: (Float) -> ReaderChapterPreview,
    progressValuesReady: Boolean,
    seekPending: Boolean,
    externalSeekActive: Boolean,
    colors: ReaderColors,
    chromeStyle: ReaderChromeStyle,
    floatingProgress: Float,
    floatingTrackWidthDifference: Dp,
    contentsSelected: Boolean,
    settingsSelected: Boolean,
    onContents: () -> Unit,
    onSettings: () -> Unit,
    onSeekBook: (Float) -> Boolean,
    panelContent: @Composable () -> Unit,
) {
    val pageInfo = pagePosition.value
    val paged = settings.readingMode == ReadingMode.PAGES
    val pagedProgress = if (paged) livePagedProgress.value else null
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
            usePages && pageInfo != null -> {
                (pagedProgress?.ordinal ?: pageInfo.first.toFloat()) / (pageInfo.second - 1).coerceAtLeast(1)
            }
            activeNoteSlice != null -> activeNoteSlice.fractionForPosition(itemPosition)
            else -> itemPosition / (ready.items.size - 1).coerceAtLeast(1)
        }
    }
    ReaderChapterFooter(
        chapterLabel = chapterLabel,
        chapterParents = chapterParents,
        bookFraction = bookFraction.coerceIn(0f, 1f),
        bookPageCount = bookPageCount,
        chapterStops = chapterStops,
        paged = paged,
        pagesLeftInChapter = pagedProgress?.pagesLeftInChapter,
        pagesLeftAtFraction = pagesLeftAtFraction,
        itemCount = if (paged) (activeNoteSlice?.itemCount ?: ready.items.size).takeIf { ready.epubOpening == null } else null,
        chapterAtFraction = chapterAtFraction,
        progressValuesReady = progressValuesReady,
        approximateProgress = ready.epubOpening != null,
        seekPending = seekPending,
        externalSeekActive = externalSeekActive,
        userScrollActive = !paged && scrollUserActive.value,
        colors = colors,
        chromeStyle = chromeStyle,
        floatingProgress = floatingProgress,
        floatingTrackWidthDifference = floatingTrackWidthDifference,
        contentsSelected = contentsSelected,
        settingsSelected = settingsSelected,
        onContents = onContents,
        onSettings = onSettings,
        onSeekBook = onSeekBook,
        panelContent = panelContent,
    )
}
