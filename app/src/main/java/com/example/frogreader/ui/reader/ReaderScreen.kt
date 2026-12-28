package com.example.frogreader.ui.reader

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.magnifier
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frogreader.MainActivity
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.PageTurnAnimation
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.ReadingRestart
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.db.TraceKind
import com.example.frogreader.data.effectiveTheme
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.LinkedDocumentTarget
import com.example.frogreader.data.model.NoteDocument
import com.example.frogreader.data.model.PageProgression
import com.example.frogreader.data.parser.markdownBundleLinkSource
import com.example.frogreader.data.translation.ExternalTextAction
import com.example.frogreader.ui.components.FrogSnackbarHost
import com.example.frogreader.ui.components.MessageTone
import com.example.frogreader.ui.components.showMessage
import com.example.frogreader.ui.reader.selection.QuoteHighlight
import com.example.frogreader.ui.reader.selection.SelectionAutoAdvanceEffect
import com.example.frogreader.ui.reader.selection.SelectionController
import com.example.frogreader.ui.reader.selection.SelectionHandles
import com.example.frogreader.ui.reader.selection.SelectionText
import com.example.frogreader.ui.reader.selection.bookSelectionGestures
import com.example.frogreader.ui.reader.selection.isExactly
import com.example.frogreader.ui.reader.selection.notedQuoteAt
import com.example.frogreader.ui.reader.selection.quoteHighlights
import com.example.frogreader.ui.reader.selection.quoteUnder
import com.example.frogreader.ui.reader.selection.range
import com.example.frogreader.ui.theme.LocalPageTexture
import com.example.frogreader.ui.theme.appColorSchemeFor
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.rememberTexture
import com.example.frogreader.ui.theme.texturedBackground
import com.example.frogreader.ui.translation.rememberExternalTextAction
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReaderScreen(
    bookId: String,
    onBack: () -> Unit,
    onExitToLibrary: () -> Unit = onBack,
    initialQuoteId: String? = null,
    initialBookmarkId: String? = null,
    initialNotePath: String? = null,
    initialMarkdownFragment: String? = null,
    initialReturnCanvasTarget: String? = null,
    onOpenLinkedBook: ((String, String) -> Unit)? = null,
    /** From the last page: the statistics of a reading, and what was saved from the book. */
    onOpenReading: ((bookId: String, readingId: String) -> Unit)? = null,
    onOpenPassages: ((String) -> Unit)? = null,
    contentMotion: Modifier = Modifier,
    updateNotice: ReaderUpdateNotice? = null,
) {
    val readerApp = LocalContext.current.applicationContext as com.example.frogreader.FrogReaderApp
    if (readerApp.bookRepository.bookById(bookId)?.format == com.example.frogreader.data.model.BookFormat.PDF) {
        com.example.frogreader.ui.reader.pdf.PdfReaderScreen(
            bookId, initialQuoteId, initialBookmarkId, onBack, onExitToLibrary, contentMotion, updateNotice,
            onOpenReading, onOpenPassages,
        )
        return
    }
    // Brought back by Android after a while in the background, the book is where it was.
    var opened by rememberSaveable(bookId) { mutableStateOf(false) }
    val viewModel: ReaderViewModel =
        viewModel(key = "reader-$bookId", factory = ReaderViewModel.factory(
            bookId, initialNotePath, initialMarkdownFragment, keepsPlace = opened || initialQuoteId != null || initialBookmarkId != null,
        ))
    SideEffect { opened = true }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
    val readingGeneration by viewModel.readingGeneration.collectAsStateWithLifecycle()
    val readingSaveError by viewModel.readingSaveError.collectAsStateWithLifecycle()

    // A book opens onto its text, not onto its menus.
    //
    // Owned HERE rather than in ReaderContent for two reasons. It survives the
    // Loading→Ready swap — ReaderContent is only composed once the book is
    // parsed, so its rememberSaveable was being recreated on every open. And
    // the system bars now start hiding on the reader's very first frame:
    // driven from ReaderContent they only went away once the text appeared,
    // leaving the status and navigation bars sitting through the whole opening
    // and then sliding out as a second, separate step.
    var chromeVisible by rememberSaveable { mutableStateOf(false) }
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val readerTheme = appSettings.effectiveTheme(systemDark)
    val readerAppSettings = remember(appSettings, readerTheme) { appSettings.copy(theme = readerTheme) }
    val held by LocalBookArrival.current.let { way -> remember(way) { derivedStateOf { way.held() } } }
    val cameraBand = rememberCameraBand(appSettings.hideCamera)
    // Under a book still in the hand the library is on the screen, with its own status bar.
    SystemBarsEffect(readerTheme, chromeVisible || held, blackTop = cameraBand.top > 0 && !held)
    val arrival = LocalBookArrival.current
    val opening = rememberReaderOpeningMotion(
        bookId, pageAtHand = remember(viewModel) {
            initialQuoteId == null && initialBookmarkId == null && state is ReaderState.Ready && viewModel.pagination.value != null
        },
    )
    // Text that arrives in mid-air waits for the page to land: laying it out would make the way stutter.
    val readyAtStart = remember(viewModel) { state is ReaderState.Ready }
    val mayCompose by remember(arrival) { derivedStateOf { arrival.near() } }
    var composed by remember(viewModel) { mutableStateOf(readyAtStart) }
    if (mayCompose) SideEffect { composed = true }
    val landed by remember(arrival) { derivedStateOf { arrival.landed() } }
    LaunchedEffect(state) { if (state == ReaderState.Error) arrival.shown() }
    LifecycleResumeEffect(viewModel) {
        viewModel.open()
        onPauseOrDispose { }
    }

    // Reading again, the last page gives way to the first one: the text melts on the same paper and comes back.
    val leaf = remember(viewModel) { Animatable(1f) }
    val leafScope = rememberCoroutineScope()
    var shownGeneration by remember(viewModel) { mutableIntStateOf(viewModel.readingGeneration.value) }
    fun turnOver(change: () -> Unit) {
        leafScope.launch {
            leaf.animateTo(0f, FrogMotion.quick(.004f))
            change()
            viewModel.restartingReading.first { !it }
            withTimeoutOrNull(3_000) { snapshotFlow { shownGeneration }.first { it == viewModel.readingGeneration.value } }
            leaf.animateTo(1f, FrogMotion.move(.004f))
        }
    }

    val notice = updateNotice.takeIf { state is ReaderState.Ready }
    val chromeScheme = appColorSchemeFor(readerTheme, readerAppSettings.dynamicColor)
    val colors = remember(readerTheme, chromeScheme) { readerColors(readerTheme, chromeScheme) }
    var attachment by remember(bookId) { mutableStateOf<MarkdownBundleAttachment?>(null) }
    var pendingBundleNotePath by remember(bookId) { mutableStateOf<String?>(null) }
    var returnCanvasTarget by rememberSaveable(bookId, initialReturnCanvasTarget) {
        mutableStateOf(initialReturnCanvasTarget)
    }
    val launchedFromLibraryCanvas = remember(bookId, initialReturnCanvasTarget) {
        initialReturnCanvasTarget != null
    }
    val effectiveOnBack: () -> Unit = {
        val canvasTarget = returnCanvasTarget
        if (canvasTarget != null && attachment == null) {
            returnCanvasTarget = null
            attachment = MarkdownBundleAttachment(MarkdownBundleAttachmentKind.CANVAS, canvasTarget)
        } else {
            onBack()
        }
    }
    BackHandler(enabled = returnCanvasTarget != null && attachment == null) {
        effectiveOnBack()
    }
    val openAttachment = remember(bookId) {
        { request: MarkdownBundleAttachment -> attachment = request }
    }
    ReaderUpdateLayout(notice, colors, readerAppSettings.readerChromeStyle, cameraBand = cameraBand) {
        // The paper is there before the text.
        if (!composed || leaf.value < 1f) Box(Modifier.fillMaxSize().background(colors.background))
        when (val current = state) {
            ReaderState.Loading -> Unit

            ReaderState.Error -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.reader_error_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.reader_error_message),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    TextButton(onClick = onBack) { Text(stringResource(R.string.reader_back)) }
                }
            }

            is ReaderState.Ready -> if (composed || mayCompose) key(readingGeneration) {
                CompositionLocalProvider(
                    LocalOpenMarkdownBundleAttachment provides openAttachment,
                    LocalPageTexture provides rememberTexture(readerTheme, readerAppSettings.pageTexture),
                ) {
                    ReaderContent(
                        ready = current,
                        initialQuoteId = initialQuoteId,
                        initialBookmarkId = initialBookmarkId,
                        settings = settings,
                        viewModel = viewModel,
                        appSettings = readerAppSettings,
                        colors = colors,
                        chromeVisible = chromeVisible,
                        onToggleChrome = { chromeVisible = !chromeVisible },
                        onShowChrome = { chromeVisible = true },
                        onHideChrome = { chromeVisible = false },
                        onBack = effectiveOnBack,
                        onOpenLinkedBook = onOpenLinkedBook,
                        onExitToLibrary = onExitToLibrary,
                        onOpenReading = onOpenReading,
                        onOpenPassages = onOpenPassages,
                        opening = opening,
                        contentMotion = if (leaf.value < 1f) contentMotion.graphicsLayer { alpha = leaf.value } else contentMotion,
                        onShown = { shownGeneration = readingGeneration },
                        onReadAgain = { turnOver(viewModel::beginReadingAgain) },
                        onUndoReadAgain = { restart -> turnOver { viewModel.undoReadingAgain(restart) } },
                        // ReaderUpdateLayout is an overlay and never shrinks the reader viewport.
                        hasUpdateNotice = false,
                        pendingBundleNotePath = pendingBundleNotePath,
                        onConsumePendingBundleNote = { pendingBundleNotePath = null },
                    )
                }
            }
        }
        if (state != ReaderState.Error) {
            // One loader stays composed through parsing, pagination and the entrance.
            if (state == ReaderState.Loading && opening.finished) {
                if (rememberDelayedReaderLoading(true, ReaderHeavyLoadMillis)) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                }
            } else {
                ReaderOpeningOverlay(opening)
            }
        }
        if (appSettings.showReaderLoadHud) {
            val debugHud by viewModel.debugLoadHud.collectAsStateWithLifecycle()
            debugHud?.let { hud ->
                ReaderDebugLoadOverlay(
                    hud = hud,
                    versionLabel = stringResource(R.string.welcome_release_label),
                    onClear = viewModel::clearDebugLoadHudHistory,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(start = 8.dp, top = 4.dp, end = 8.dp),
                )
            }
        }
    }
    (state as? ReaderState.Ready)?.let { ready ->
        attachment?.let { request ->
            MarkdownBundleAttachmentDialog(
                attachment = request,
                book = ready.book,
                repository = readerApp.bookRepository,
                colors = colors,
                onDismiss = {
                    val exitAfterCanvas = launchedFromLibraryCanvas &&
                        request.kind == MarkdownBundleAttachmentKind.CANVAS
                    attachment = null
                    if (exitAfterCanvas) onBack()
                },
                onOpenNote = { notePath, canvasTarget ->
                    returnCanvasTarget = canvasTarget
                    attachment = null
                    pendingBundleNotePath = notePath
                },
            )
        }
    }
    if (readingSaveError) {
        AlertDialog(
            onDismissRequest = viewModel::dismissReadingSaveError,
            containerColor = MaterialTheme.colorScheme.floatingSurface,
            tonalElevation = 0.dp,
            title = { Text(stringResource(R.string.reading_log_reader_save_error_title)) },
            text = { Text(stringResource(R.string.reading_log_reader_save_error)) },
            confirmButton = {
                TextButton(onClick = viewModel::retryReadingSave) { Text(stringResource(R.string.reading_log_reader_retry)) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissReadingSaveError) { Text(stringResource(R.string.metadata_close)) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun ReaderContent(
    ready: ReaderState.Ready,
    initialQuoteId: String?,
    initialBookmarkId: String?,
    settings: ReaderSettings,
    viewModel: ReaderViewModel,
    appSettings: AppSettings,
    colors: ReaderColors,
    chromeVisible: Boolean,
    onToggleChrome: () -> Unit,
    onShowChrome: () -> Unit,
    onHideChrome: () -> Unit,
    onBack: () -> Unit,
    onOpenLinkedBook: ((String, String) -> Unit)?,
    onExitToLibrary: () -> Unit,
    onOpenReading: ((bookId: String, readingId: String) -> Unit)?,
    onOpenPassages: ((String) -> Unit)?,
    opening: ReaderOpeningMotion,
    contentMotion: Modifier,
    hasUpdateNotice: Boolean,
    pendingBundleNotePath: String? = null,
    onConsumePendingBundleNote: () -> Unit = {},
    onShown: () -> Unit,
    onReadAgain: () -> Unit,
    onUndoReadAgain: (ReadingRestart) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val clipboard = LocalClipboard.current
    val clipboardScope = rememberCoroutineScope()
    val resources = LocalResources.current
    val repository = (LocalContext.current.applicationContext as com.example.frogreader.FrogReaderApp).bookRepository
    val openLinkedAttachment = LocalOpenMarkdownBundleAttachment.current
    var missingBundleNote by rememberSaveable(ready.book.id) { mutableStateOf<Pair<String, String>?>(null) }

    val liveBook by viewModel.book.collectAsStateWithLifecycle()

    // How far the settings drawer is pulled up (0 closed → 1 half-open and
    // beyond). The top bar slides out along this SAME value, so both move in
    // perfect sync with the drawer's animation.
    val panelFraction = remember { mutableFloatStateOf(0f) }

    // Live font size for pinch-to-zoom; committed to settings on gesture end.
    var liveFontSize by remember(settings.fontSizeSp) { mutableFloatStateOf(settings.fontSizeSp) }

    // Reading position shared between modes and with the chrome.
    val displayedIndex = remember(ready.sourceGeneration) { mutableIntStateOf(viewModel.currentFlatIndex) }
    var seekTarget by remember(ready.sourceGeneration) { mutableStateOf<Int?>(null) }
    var seekFraction by remember(ready.sourceGeneration) { mutableStateOf<Float?>(null) }
    // Character-precise jump (item, char) — search results land on the exact
    // page even when the paragraph spans several pages.
    var seekPosition by remember(ready.sourceGeneration) { mutableStateOf<ReaderReturnLocation.Main?>(null) }
    var chapterSeek by remember(ready.sourceGeneration) { mutableStateOf(false) }
    // A jump of any kind: the bar names its place at once, not when the page has come.
    var jumpSeek by remember(ready.sourceGeneration) { mutableStateOf<ReaderReturnLocation.Main?>(null) }
    // A page chosen on the line of the bottom bar: the knob waits for it where it was let go.
    var lineSeek by remember(ready.sourceGeneration) { mutableStateOf<ReaderReturnLocation.Main?>(null) }
    val latestReadingMode by rememberUpdatedState(settings.readingMode)
    // The motion of a jump. It outlives the pages: they are laid out anew in the middle of it.
    val jumpScope = rememberCoroutineScope()
    val jump = remember(jumpScope) { ReaderJump(jumpScope) }
    // Whatever ends a jump, the page comes back.
    LaunchedEffect(seekPosition) { if (seekPosition == null) jump.arrive() }
    var initialQuoteOrBookmarkConsumed by rememberSaveable(ready.book.id, initialQuoteId, initialBookmarkId) {
        mutableStateOf(false)
    }
    fun consumePositionSeek(consumed: ReaderReturnLocation.Main) {
        // A completed animation must not clear a newer tap awaiting its frame.
        if (seekPosition != consumed) return
        jump.arrive()
        if (chapterSeek && latestReadingMode == ReadingMode.PAGES) {
            displayedIndex.intValue = consumed.flatItemIndex
        }
        seekPosition = null
        chapterSeek = false
        initialQuoteOrBookmarkConsumed = true
    }

    // Parsing finishes before pagination and saved-anchor restoration. The
    // screen's persistent loader waits for both before handing over to text.
    var readingSurfaceReady by remember(ready.book.id) { mutableStateOf(false) }
    val openingPositionReady = readingSurfaceReady &&
        (initialQuoteId == null && initialBookmarkId == null || initialQuoteOrBookmarkConsumed) &&
        seekTarget == null && seekFraction == null && seekPosition == null && !viewModel.startsAtEnd
    val canPrepareBook = openingPositionReady || (readingSurfaceReady && ready.epubOpening != null)
    val arrival = LocalBookArrival.current
    LaunchedEffect(canPrepareBook) {
        if (!canPrepareBook) return@LaunchedEffect
        snapshotFlow { arrival.landed() }.first { it }
        viewModel.recordOpeningSurfaceReady()
    }
    LaunchedEffect(openingPositionReady) {
        if (openingPositionReady) {
            opening.onContentReady()
            arrival.shown()
            onShown()
        }
    }
    // EPUB spine `linear="no"` content is a transient linked surface. It is
    // deliberately not inserted into the main item list, so opening it cannot
    // change reading progress or make it reachable by ordinary page turns.
    var linkedDocumentId by rememberSaveable(ready.book.id) { mutableStateOf<String?>(null) }
    var linkedDocumentItem by rememberSaveable(ready.book.id) { mutableIntStateOf(0) }
    var linkedDocumentScrollOffset by rememberSaveable(ready.book.id) { mutableIntStateOf(0) }
    var linkedDocumentSeek by remember { mutableStateOf<ReaderReturnLocation.Linked?>(null) }
    LaunchedEffect(ready) {
        val id = linkedDocumentId
        if (id != null && id !in ready.linkedDocuments) {
            linkedDocumentId = null
            linkedDocumentItem = 0
            linkedDocumentScrollOffset = 0
            linkedDocumentSeek = null
        }
    }

    // Book search: the query survives closing the overlay, the term found
    // last stays highlighted on the page until the reader taps the text.
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var searchInput by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }
    val searchQuery = searchInput.text
    var searchHighlight by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(searchQuery, ready) {
        delay(150.milliseconds) // debounce typing; the scan itself is fast
        viewModel.search(searchQuery)
    }

    // (current page, total pages) — set by paged mode for true page progress.
    val pagePosition = remember(ready.sourceGeneration) { mutableStateOf<Pair<Int, Int>?>(null) }
    val renderedPageIndex = remember(ready.sourceGeneration) { mutableStateOf<ReaderPageIndex?>(null) }
    val heldPages = remember(ready.sourceGeneration) { mutableStateOf<ReaderHeldPages?>(null) }
    // Keep the rendered page and its source position together during a turn.
    val livePagedProgress = remember(ready.sourceGeneration) { mutableStateOf<ReaderPagedProgress?>(null) }
    val liveScrollProgress = remember(ready.sourceGeneration) { mutableStateOf<ScrollProgressSample?>(null) }
    val scrollUserActive = remember(ready.sourceGeneration) { mutableStateOf(false) }

    val pinchHandlers = PinchHandlers(
        onPinch = { zoom -> liveFontSize = (liveFontSize * zoom).coerceIn(12f, 32f) },
        onPinchEnd = {
            haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
            val committed = liveFontSize.roundToInt().toFloat()
            viewModel.updateSettings { it.copy(fontSizeSp = committed) }
        },
    )

    // Screen brightness: vertical drag along the left edge of the screen.
    val activity = LocalActivity.current
    var brightness by remember { mutableStateOf<Float?>(null) }
    var brightnessVisibleUntil by remember { mutableLongStateOf(0L) }
    // Shared by the edge gesture and the settings panel; null = system level.
    val setBrightness: (Float?) -> Unit = { value ->
        activity?.window?.let { window ->
            brightness = value
            window.attributes = window.attributes.apply {
                screenBrightness = value
                    ?: android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }
    val brightnessHandlers = remember(activity, appSettings.brightnessSwipeEnabled) {
        if (!appSettings.brightnessSwipeEnabled) return@remember null
        BrightnessHandlers { delta ->
            val window = activity?.window ?: return@BrightnessHandlers
            val current = brightness
                ?: window.attributes.screenBrightness.takeIf { it >= 0f }
                ?: 0.5f
            // Drag in perceptual space (see brightnessPosition) so the dim
            // range is controllable and the real minimum is reachable.
            val updated = brightnessFromPosition(brightnessPosition(current) + delta)
            brightness = updated
            window.attributes = window.attributes.apply { screenBrightness = updated }
            brightnessVisibleUntil = System.currentTimeMillis() + 900
        }
    }
    DisposableEffect(activity) {
        onDispose {
            activity?.window?.let { window ->
                window.attributes = window.attributes.apply {
                    screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
            }
        }
    }

    // Keep the screen awake while reading (app setting).
    DisposableEffect(activity, appSettings.keepScreenOn) {
        val window = activity?.window
        if (appSettings.keepScreenOn) {
            window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(viewModel, appSettings.theme) { viewModel.noticeLook(appSettings.theme.name) }

    // Volume-key page turning: the activity forwards key presses into this
    // flow. A flow (not a state read by a LaunchedEffect key) so consuming an
    // event never restarts the effect and cancels the scroll it just started.
    val turnEvents = remember { MutableSharedFlow<Boolean>(extraBufferCapacity = 4) }
    val bookEnd = remember(ready.sourceGeneration) { ReaderBookEnd() }
    val mainActivity = activity as? MainActivity
    DisposableEffect(mainActivity, bookEnd) {
        val handler: (Boolean) -> Boolean = handler@{ forward ->
            if (!viewModel.appSettings.value.volumeKeyPaging) return@handler false
            if (bookEnd.typing) return@handler false
            // There is nothing after the last page, and a key that turned pages must not change the volume now.
            if (viewModel.completionVisible.value && forward) return@handler true
            if (searchVisible) return@handler false // search overlay is up
            if (linkedDocumentId != null) return@handler false // never turn the hidden main book
            turnEvents.tryEmit(forward)
        }
        mainActivity?.volumeKeyHandler = handler
        onDispose {
            if (mainActivity?.volumeKeyHandler == handler) mainActivity.volumeKeyHandler = null
        }
    }

    val context = LocalContext.current
    var diagnosticViewport by remember { mutableStateOf(IntSize.Zero) }
    CaptureReaderDiagnostics(ready, viewModel, settings, appSettings, liveFontSize, diagnosticViewport)

    // Selection in book coordinates — see ui/reader/selection. It lives here,
    // above both reading modes, so a page turn or a scroll never disturbs it.
    val pagination by viewModel.pagination.collectAsStateWithLifecycle()
    val sourceLayoutVisible = settings.readingMode == ReadingMode.SCROLL || ready.sourceGeneration == 0 ||
        pagination?.key?.endsWith(sourcePaginationSuffix(ready.sourceGeneration)) == true
    val selection = remember(ready.sourceGeneration) { SelectionController() }
    selection.textAt = { index ->
        viewModel.itemAt(ready, index)?.element?.let(SelectionText::elementText)
    }
    fun selectedText(): String = selection.selectedText(ready.items.size) {
        viewModel.itemAt(ready, it)?.element ?: ContentElement.Spacer()
    }

    // A rebuilt item list (the hide-footnotes toggle rewrites element texts)
    // moves every character offset in the book, so old anchors mean nothing.
    LaunchedEffect(ready.book.id, settings.hideFootnotes, ready.sourceGeneration) { selection.clear() }
    LaunchedEffect(ready.windowRange, pagination) {
        val selected = selection.selection
        if (selected != null && (viewModel.itemAt(ready, selected.start.itemIndex) == null ||
                viewModel.itemAt(ready, selected.end.itemIndex) == null)
        ) selection.clear()
    }
    // Switching between scroll and pages keeps the reading position but not
    // necessarily the view of the selection; carrying it over is confusing.
    LaunchedEffect(settings.readingMode) { selection.clear() }
    // Tappable footnote references ([53] → bottom sheet with the note).
    var noteToShow by remember(ready.sourceGeneration) { mutableStateOf<VisibleNote?>(null) }
    var pendingAuxiliaryLocation by remember(ready.book.id, ready.sourceGeneration) {
        mutableStateOf<ReaderReturnLocation?>(null)
    }
    val completionVisible by viewModel.completionVisible.collectAsStateWithLifecycle()
    val lastPageVisible by viewModel.lastPageVisible.collectAsStateWithLifecycle()
    val earlierReading by viewModel.earlier.kind.collectAsStateWithLifecycle()
    val readAnew by viewModel.earlier.readAnew.collectAsStateWithLifecycle()
    val readingSaveError by viewModel.readingSaveError.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    // The reader may have gone from the last page to the statistics: it opens there again.
    // A finished book opens there too, unless a certain passage was asked for.
    var seekCompletion by remember(ready.sourceGeneration) {
        mutableStateOf(viewModel.completionVisible.value || viewModel.startsAtEnd && initialQuoteId == null && initialBookmarkId == null)
    }
    LaunchedEffect(seekCompletion) { if (!seekCompletion) viewModel.startsAtEnd = false }
    LaunchedEffect(viewModel) { viewModel.refreshCompletionReview() }
    val reviewKeyboardVisible = completionVisible && WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var topChromeHeight by remember { mutableIntStateOf(0) }
    val reviewKeyboard = LocalSoftwareKeyboardController.current
    val reviewFocus = LocalFocusManager.current
    fun saveReviewAnd(leave: () -> Unit) {
        reviewFocus.clearFocus()
        reviewKeyboard?.hide()
        viewModel.saveCompletionReview(leave)
    }
    fun saveReviewAndExit() = saveReviewAnd(onExitToLibrary)
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    resumed = true
                    viewModel.bookOnScreen(true)
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    resumed = false
                    viewModel.setReadingActive(false)
                    viewModel.bookOnScreen(false)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setReadingActive(false)
            viewModel.bookOnScreen(false)
        }
    }
    val panelClosed by remember(panelFraction) { derivedStateOf { panelFraction.floatValue <= 0.01f } }
    val readingActive = opening.finished && resumed && !completionVisible && !seekCompletion && !readingSaveError &&
        !searchVisible && noteToShow == null && missingBundleNote == null && panelClosed
    LaunchedEffect(readingActive) {
        viewModel.setReadingActive(readingActive)
        while (readingActive) {
            kotlinx.coroutines.delay(30_000)
            viewModel.flushReadingTime()
        }
    }
    fun openReview() {
        selection.clear()
        seekTarget = null
        seekFraction = null
        seekPosition = null
        chapterSeek = false
        seekCompletion = true
        viewModel.setReadingActive(false)
    }
    val readAgain by rememberUpdatedState(onReadAgain)
    // A book that has only just been finished asks for a look back, not for another reading.
    val offersAgain = earlierReading == EarlierReading.Kind.FINISHED && !ready.book.isMarkdownBundle
    val completionActions = remember(viewModel, bookEnd, offersAgain) {
        CompletionActions(
            onRate = viewModel::setCompletionRating, onReview = viewModel::setCompletionReview,
            onLeave = { saveReviewAndExit() }, onWriting = { bookEnd.writing = it },
            onReading = onOpenReading?.let { open -> { id -> saveReviewAnd { open(ready.book.id, id) } } },
            onQuotes = onOpenPassages?.let { open -> { saveReviewAnd { open(ready.book.id) } } },
            onAgain = if (offersAgain) { { haptics.performHapticFeedback(HapticFeedbackType.Confirm); saveReviewAnd { readAgain() } } } else null,
        )
    }
    var wasCompletionVisible by remember { mutableStateOf(false) }
    LaunchedEffect(completionVisible) {
        if (completionVisible) {
            onHideChrome()
            selection.clear()
            searchVisible = false
            noteToShow = null
        } else if (wasCompletionVisible) {
            reviewFocus.clearFocus()
            reviewKeyboard?.hide()
        }
        wasCompletionVisible = completionVisible
    }
    BackHandler(enabled = completionVisible || seekCompletion) {
        if (reviewKeyboardVisible) {
            reviewFocus.clearFocus()
            reviewKeyboard?.hide()
        } else saveReviewAndExit()
    }
    val navigationReturnLocation by viewModel.navigationReturnLocation.collectAsStateWithLifecycle()
    val navigationReturnOffered by viewModel.navigationReturnOffered.collectAsStateWithLifecycle()
    LaunchedEffect(chromeVisible) { viewModel.showReturnWithBars(chromeVisible) }
    // Android can be told to give more time to act.
    val returnPatience = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        ReaderReturnHabits.Usual, containsIcons = true, containsText = true, containsControls = true,
    )?.takeIf { it > ReaderReturnHabits.Usual } ?: 0L
    LaunchedEffect(returnPatience) { viewModel.waitWithReturnAtLeast(returnPatience) }
    val navigationBackAvailable = navigationReturnLocation != null
    val snackbar = remember { SnackbarHostState() }
    var noteDraft by rememberSaveable(ready.book.id, stateSaver = QuoteNoteDraft.Saver) { mutableStateOf<QuoteNoteDraft?>(null) }
    var viewedNoteId by rememberSaveable(ready.book.id) { mutableStateOf<String?>(null) }
    val savedQuotes by rememberUpdatedState(liveBook?.quotes.orEmpty())
    // Asked only for a tap in the middle that no link or footnote took, so page turns stay as they are.
    // With the bars on screen a tap puts them away first.
    val barsShown by rememberUpdatedState(chromeVisible)
    fun openTappedNote(): Boolean {
        if (barsShown) return false
        val quote = selection.tappedCharacter()?.let { notedQuoteAt(it, savedQuotes) } ?: return false
        viewedNoteId = quote.id
        return true
    }
    BookNoteSheets(noteDraft, { noteDraft = it }, savedQuotes.firstOrNull { it.id == viewedNoteId }, { viewedNoteId = null }, viewModel::saveNote)
    val externalTextRequestGate = remember { Mutex() }
    val translateSelection = rememberExternalTextAction(
        action = ExternalTextAction.TRANSLATE,
        preferredApp = appSettings.defaultTranslator,
        requestGate = externalTextRequestGate,
        saveDefault = { viewModel.setDefaultTextApp(ExternalTextAction.TRANSLATE, it) },
        snackbar = snackbar,
        onLaunched = selection::clear,
    )
    val defineSelection = rememberExternalTextAction(
        action = ExternalTextAction.DEFINE,
        preferredApp = appSettings.defaultDictionary,
        requestGate = externalTextRequestGate,
        saveDefault = { viewModel.setDefaultTextApp(ExternalTextAction.DEFINE, it) },
        snackbar = snackbar,
        onLaunched = selection::clear,
    )
    val searchSelection = rememberExternalTextAction(
        action = ExternalTextAction.SEARCH,
        preferredApp = appSettings.defaultSearchApp,
        requestGate = externalTextRequestGate,
        saveDefault = { viewModel.setDefaultTextApp(ExternalTextAction.SEARCH, it) },
        snackbar = snackbar,
        onLaunched = selection::clear,
    )
    val toggledCollapsibleIds by viewModel.toggledCollapsibleIds.collectAsStateWithLifecycle()
    val onToggleCollapsible: (String, Int) -> Unit = viewModel::toggleMarkdownCollapsible

    val scrollBundleChapter = remember(
        ready.book.isMarkdownBundle,
        ready.chapterStarts,
        ready.items.size,
        seekPosition,
        seekTarget,
    ) {
        derivedStateOf {
            if (!ready.book.isMarkdownBundle || ready.chapterStarts.isEmpty()) {
                -1
            } else {
                val anchor = (seekPosition?.flatItemIndex ?: seekTarget ?: displayedIndex.intValue)
                    .coerceIn(0, (ready.items.size - 1).coerceAtLeast(0))
                ReaderNavigationPolicy.chapterIndexAt(ready.chapterStarts, anchor)
            }
        }
    }
    val scrollNoteSlice = remember(
        ready.book.isMarkdownBundle,
        ready.chapterStarts,
        ready.items.size,
        scrollBundleChapter.value,
    ) {
        val chapter = scrollBundleChapter.value
        if (!ready.book.isMarkdownBundle || chapter !in ready.chapterStarts.indices) {
            null
        } else {
            resolveMarkdownNoteSlice(
                isMarkdownBundle = true,
                chapterStarts = ready.chapterStarts,
                itemCount = ready.items.size,
                anchorGlobalIndex = ready.chapterStarts[chapter],
            )
        }
    }
    val scrollProgressModel = remember(
        ready,
        scrollNoteSlice,
        settings.bookStyles,
        settings.showMarkdownProperties,
        toggledCollapsibleIds,
    ) {
        val sliceStart = scrollNoteSlice?.startIndex ?: 0
        val sliceEnd = scrollNoteSlice?.endIndexExclusive ?: ready.items.size
        val hasTrailingCompletion = scrollNoteSlice == null && ready.globalCoordinatesReady && ready.epubOpening == null
        ScrollProgressModel.forReader(
            ready = ready,
            sliceStart = sliceStart,
            sliceEnd = sliceEnd,
            hasTrailingCompletion = hasTrailingCompletion,
            bookStyles = settings.bookStyles,
            showMarkdownProperties = settings.showMarkdownProperties,
            toggledCollapsibleIds = toggledCollapsibleIds,
        )
    }

    val openingSourceSeekPending by viewModel.epubOpeningSeekPending.collectAsStateWithLifecycle()
    val waitingForDestination = openingSourceSeekPending || pendingAuxiliaryLocation != null || when (settings.readingMode) {
        ReadingMode.SCROLL -> (!ready.globalCoordinatesReady && (seekFraction != null || seekCompletion)) ||
            seekTarget?.let { ready.items.getOrNull(it)?.isLoading != false } == true ||
            seekFraction?.let { fraction ->
                val targetItem = scrollProgressModel.resolvePosition(fraction).globalItemIndex
                ready.items.getOrNull(targetItem)?.isLoading != false
            } == true ||
            seekPosition?.let { ready.items.getOrNull(it.flatItemIndex)?.isLoading != false } == true
        ReadingMode.PAGES -> {
            val currentPages = pagination
            val exactIndex = currentPages?.exactIndex
            if (exactIndex != null) {
                exactIndex.seekPage(ready.items.lastIndex, seekTarget, seekFraction, seekPosition, seekCompletion)
                    ?.let { currentPages.exactPageOffset(it) == null } == true
            } else {
                seekCompletion && currentPages?.partial != false ||
                    seekFraction?.let { fraction ->
                        if (ready.windowRange != null && ready.globalCoordinatesReady &&
                            ready.items.isNotEmpty() && currentPages != null
                        ) {
                            !preparedPagesContainLocation(
                                currentPages.pages,
                                ReaderReturnLocation.Main(
                                    ReaderNavigationPolicy.progressTargetIndex(fraction, 0, ready.items.lastIndex),
                                ),
                                currentPages.itemRange,
                                currentPages.rangeComplete,
                            )
                        } else {
                            currentPages?.partial != false
                        }
                    } == true ||
                    seekTarget?.let { target ->
                        currentPages == null || currentPages.partial && !preparedPagesContainLocation(
                            currentPages.pages, ReaderReturnLocation.Main(target, Int.MAX_VALUE),
                            currentPages.itemRange, currentPages.rangeComplete,
                        )
                    } == true || seekPosition?.let { target ->
                        currentPages == null || currentPages.partial && !preparedPagesContainLocation(
                            currentPages.pages, target, currentPages.itemRange, currentPages.rangeComplete,
                        )
                    } == true
            }
        }
    }
    val showDestinationLoading = rememberDelayedReaderLoading(waitingForDestination)
    val returnPageNumber = if (settings.readingMode == ReadingMode.PAGES) {
        val origin = navigationReturnLocation as? ReaderReturnLocation.Main
        val pages = pagination?.takeIf { !it.partial }?.pages
        origin?.let {
            val page = renderedPageIndex.value?.pageAt(it.flatItemIndex, it.charOffset ?: 0)
                ?: pages?.let { fullPages -> ReaderNavigationPolicy.pageIndexForLocation(fullPages, origin) }
                ?: heldPages.value?.pageAt(it)
            page?.plus(1)
        }
    } else null
    // Scroll has no pages, so the way back is told by the part of the book.
    val returnPercent = (navigationReturnLocation as? ReaderReturnLocation.Main)?.takeIf {
        settings.readingMode == ReadingMode.SCROLL && ready.globalCoordinatesReady && ready.epubOpening == null && !ready.book.isMarkdownBundle
    }?.let { (scrollProgressModel.fractionForGlobalItem(it.flatItemIndex) * 100).roundToInt() }
    val currentReturnOffer = when {
        returnPageNumber != null -> ReaderReturnOffer(stringResource(R.string.reader_return_page, returnPageNumber), "$returnPageNumber")
        returnPercent != null -> ReaderReturnOffer(
            stringResource(R.string.reader_return_percent, returnPercent), stringResource(R.string.reader_book_percent_position, returnPercent),
        )
        else -> ReaderReturnOffer(stringResource(R.string.reader_return))
    }
    // The final pop clears the destination before AnimatedVisibility finishes
    // its exit. Keep the last real label until that button leaves the screen.
    var returnOffer by remember { mutableStateOf(currentReturnOffer) }
    if (navigationBackAvailable) returnOffer = currentReturnOffer
    val readerDensity = LocalDensity.current
    val readingTopReferencePx = with(readerDensity) {
        (WindowInsets.systemBarsIgnoringVisibility.asPaddingValues()
            .calculateTopPadding() + 20.dp).toPx()
    }

    fun currentBookSurfaceLocation(): ReaderReturnLocation {
        val documentId = linkedDocumentId
        return if (documentId != null) {
            ReaderReturnLocation.Linked(
                documentId = documentId,
                itemIndex = linkedDocumentItem,
                scrollOffset = linkedDocumentScrollOffset,
            )
        } else {
            val logicalAnchor = if (settings.readingMode == ReadingMode.SCROLL) {
                selection.spaceSize?.let { size ->
                    selection.anchorAt(
                        point = Offset(size.width / 2f, readingTopReferencePx),
                        maxVerticalGap = with(readerDensity) { 96.dp.toPx() },
                    )
                }?.takeIf { it.itemIndex == viewModel.currentFlatIndex }
            } else {
                null
            }
            ReaderReturnLocation.Main(
                flatItemIndex = viewModel.currentFlatIndex,
                charOffset = if (settings.readingMode == ReadingMode.PAGES) {
                    viewModel.currentCharOffset
                } else {
                    logicalAnchor?.charOffset
                },
                scrollOffset = viewModel.currentScrollOffset,
                bundleAnchor = ready.bundleAnchorAt(viewModel.currentFlatIndex),
            )
        }
    }

    fun currentReturnLocation(): ReaderReturnLocation = noteToShow?.let { visible ->
        ReaderReturnLocation.Note(
            noteKey = visible.key,
            itemIndex = visible.itemIndex,
            scrollOffset = visible.scrollOffset,
            underlay = visible.underlay,
            contextualReturn = visible.contextualReturn,
        )
    } ?: currentBookSurfaceLocation()

    fun restoreReturnLocation(location: ReaderReturnLocation) {
        if (location !is ReaderReturnLocation.Main && !ready.auxiliaryContentReady) {
            pendingAuxiliaryLocation = location
            viewModel.requestAuxiliaryContent()
            return
        }
        pendingAuxiliaryLocation = null
        chapterSeek = false
        seekTarget = null
        seekFraction = null
        seekPosition = null
        seekCompletion = false
        noteToShow = null
        selection.clear()
        fun restoreBookSurface(surface: ReaderReturnLocation): Boolean = when (surface) {
            is ReaderReturnLocation.Main -> {
                linkedDocumentId = null
                linkedDocumentItem = 0
                linkedDocumentScrollOffset = 0
                linkedDocumentSeek = null
                seekPosition = ready.resolveBundleAnchor(surface)
                true
            }

            is ReaderReturnLocation.Linked -> {
                if (surface.documentId !in ready.linkedDocuments) {
                    false
                } else {
                    linkedDocumentId = surface.documentId
                    linkedDocumentItem = surface.itemIndex
                    linkedDocumentScrollOffset = surface.scrollOffset
                    linkedDocumentSeek = surface
                    true
                }
            }

            is ReaderReturnLocation.Note -> restoreBookSurface(surface.underlay)
        }
        when (location) {
            is ReaderReturnLocation.Main,
            is ReaderReturnLocation.Linked -> restoreBookSurface(location)

            is ReaderReturnLocation.Note -> {
                if (!restoreBookSurface(location.underlay)) return
                val note = ready.notes[location.noteKey] ?: return
                noteToShow = VisibleNote(
                    key = location.noteKey,
                    document = note,
                    itemIndex = location.itemIndex,
                    scrollOffset = location.scrollOffset,
                    underlay = location.underlay,
                    contextualReturn = location.contextualReturn,
                )
            }
        }
    }

    /** Pages without a turning animation change at once, chapters too. */
    fun jumpTo(target: ReaderReturnLocation, origin: ReaderReturnLocation) {
        val from = seekPosition ?: origin as? ReaderReturnLocation.Main
        restoreReturnLocation(target)
        val to = seekPosition
        jumpSeek = to
        val paged = settings.readingMode == ReadingMode.PAGES
        if (from == null || to == null || !opening.finished || paged && settings.pageTurnAnimation == PageTurnAnimation.NONE) return
        jump.leave(readerJumpSide(from, to, reversed = paged && ready.pageProgression == PageProgression.RTL))
    }

    /** [followed]: through a link in the text, whose place is always worth returning to. */
    fun navigateWithHistory(target: ReaderReturnLocation, systemBack: Boolean = false, followed: Boolean = false) {
        val origin = currentReturnLocation()
        if (origin == target) {
            if (seekPosition != null) restoreReturnLocation(target)
            return
        }
        viewModel.rememberNavigationOrigin(
            origin,
            temporary = !systemBack && origin is ReaderReturnLocation.Main && target is ReaderReturnLocation.Main,
            systemBack = systemBack,
            followed = followed,
            target = target,
        )
        jumpTo(target, origin)
        if (target is ReaderReturnLocation.Main && !systemBack) onShowChrome()
    }

    fun navigateBackInBook() {
        val origin = currentReturnLocation()
        val target = viewModel.takeNavigationOrigin() ?: return
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        jumpTo(target, origin)
        if (target is ReaderReturnLocation.Main && !ready.book.isMarkdownBundle) onShowChrome()
    }

    LaunchedEffect(viewModel) {
        viewModel.takeMarkdownLinkedBookOrigin()?.let(::restoreReturnLocation)
    }

    LaunchedEffect(ready.auxiliaryContentReady, pendingAuxiliaryLocation) {
        if (ready.auxiliaryContentReady) pendingAuxiliaryLocation?.let(::restoreReturnLocation)
    }

    LaunchedEffect(pendingBundleNotePath, ready.markdownNotePaths, ready.chapterStarts) {
        val targetPath = pendingBundleNotePath ?: return@LaunchedEffect
        val chapterIdx = ready.markdownNotePaths.indexOf(targetPath)
        val flatIdx = ready.chapterStarts.getOrNull(chapterIdx)
        onConsumePendingBundleNote()
        if (flatIdx != null) {
            val location = ReaderReturnLocation.Main(flatIdx)
            navigateWithHistory(location)
            chapterSeek = seekPosition == location
        }
    }

    LaunchedEffect(ready.book.id, initialQuoteId, initialBookmarkId, ready.globalCoordinatesReady) {
        if (!ready.globalCoordinatesReady) return@LaunchedEffect
        if (!initialQuoteOrBookmarkConsumed && (initialQuoteId != null || initialBookmarkId != null)) {
            val target = quoteOrBookmarkTarget(liveBook ?: ready.book, initialQuoteId, initialBookmarkId, ready.items.size)
            if (target == null) {
                initialQuoteOrBookmarkConsumed = true
                snackbar.showMessage(resources.getString(R.string.quotes_bookmarks_target_unavailable), MessageTone.NOTE, duration = SnackbarDuration.Long)
            } else {
                val origin = currentReturnLocation()
                if (origin != target) viewModel.rememberNavigationOrigin(origin, temporary = true, target = target)
                restoreReturnLocation(target)
                onShowChrome()
            }
        }
    }

    BackHandler(enabled = selection.active) { selection.clear() }
    // History belongs to the explicit return control. Android Back in the
    // main text must reach the app navigator, even after many in-book jumps.
    BackHandler(enabled = !selection.active && linkedDocumentId != null) {
        if (navigationBackAvailable) {
            navigateBackInBook()
        } else {
            linkedDocumentId = null
            linkedDocumentItem = 0
            linkedDocumentScrollOffset = 0
            linkedDocumentSeek = null
        }
    }
    val bundleSystemBack by viewModel.navigationUsesSystemBack.collectAsStateWithLifecycle()
    BackHandler(enabled = ready.book.isMarkdownBundle && bundleSystemBack && !selection.active &&
        linkedDocumentId == null && noteToShow == null && !completionVisible,
    ) { navigateBackInBook() }
    // Turning "hide footnotes" on removes both their markers and any
    // transient note surface that was already open.
    LaunchedEffect(ready) {
        if (settings.hideFootnotes) {
            noteToShow = null
            if (pendingAuxiliaryLocation is ReaderReturnLocation.Note) pendingAuxiliaryLocation = null
        }
    }
    // Saved quotes, resolved to book coordinates — painted by the same path
    // machinery as the live selection, so each one marks exactly its own text.
    // New words wear the color of the note that is being written about them.
    val noted = noteDraft?.takeIf { it.quoteId == null && savedQuotes.none { quote -> quote.id == it.saveId } }
    val quoteRanges = remember(liveBook, noted?.range, noted?.color) {
        quoteHighlights(liveBook?.quotes.orEmpty()) + listOfNotNull(noted?.range?.let { QuoteHighlight(it, noted.color) })
    }
    // RenderPart keeps one stable handler for the current immutable item stream,
    // but every action must call the latest composition. In particular the
    // reading mode and safe-top reference can change without rebuilding Ready;
    // retaining the original lambdas made Back capture a page/scroll origin
    // using stale coordinates after such a change.
    val latestOnNote = rememberUpdatedState<(String, NoteDocument) -> Unit> { key, note ->
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        viewModel.noticeUse(TraceKind.NOTE)
        val previous = noteToShow
        if (previous != null) {
            viewModel.rememberNavigationOrigin(currentReturnLocation())
        }
        noteToShow = VisibleNote(
            key = key,
            document = note,
            underlay = previous?.underlay ?: currentBookSurfaceLocation(),
            contextualReturn = previous != null,
        )
    }
    val latestOnNavigate = rememberUpdatedState<(Int) -> Unit> { itemIndex ->
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        navigateWithHistory(ReaderReturnLocation.Main(itemIndex), systemBack = ready.book.isMarkdownBundle, followed = true)
    }
    val latestOnNavigateLinked = rememberUpdatedState<(LinkedDocumentTarget) -> Unit> { target ->
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        navigateWithHistory(
            ReaderReturnLocation.Linked(
                documentId = target.documentId,
                itemIndex = target.elementIndex,
            ),
        )
    }
    val latestOnMissingNote = rememberUpdatedState<(String) -> Unit> { key ->
        val previous = noteToShow
        if (previous != null) viewModel.rememberNavigationOrigin(currentReturnLocation())
        restoreReturnLocation(ReaderReturnLocation.Note(
            noteKey = key, itemIndex = 0, scrollOffset = 0,
            underlay = previous?.underlay ?: currentBookSurfaceLocation(),
            contextualReturn = previous != null,
        ))
    }
    val latestOnMarkdownTag = rememberUpdatedState<(String) -> Unit> { rawTag ->
        val trimmed = rawTag.trim()
        if (trimmed.isNotEmpty()) {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            val query = if (trimmed.startsWith("#")) trimmed else "#$trimmed"
            selection.clear()
            noteToShow = null
            onShowChrome()
            searchInput = TextFieldValue(query, selection = TextRange(query.length))
            searchVisible = true
            viewModel.noticeUse(TraceKind.FIND)
        }
    }
    val latestOnMarkdownAbbr = rememberUpdatedState<(String) -> Unit> { expansion ->
        val trimmed = expansion.trim()
        if (trimmed.isNotEmpty()) {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            clipboardScope.launch {
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showMessage(trimmed, MessageTone.NOTE)
            }
        }
    }
    fun openBundleLinkedBook(id: String, target: String) {
        val open = onOpenLinkedBook ?: return
        val fragment = target.substringAfter('#', "")
        viewModel.retainMarkdownLinkedBookOrigin(currentReturnLocation())
        open(id, if (target.startsWith("md:")) android.net.Uri.decode(fragment) else fragment)
    }
    val latestOnMarkdownUnresolvedLink = rememberUpdatedState<(String) -> Unit> action@ { target ->
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        val attachmentPrefix = com.example.frogreader.data.parser.MARKDOWN_BUNDLE_ATTACHMENT_LINK_PREFIX
        if (ready.book.isMarkdownBundle && target.startsWith(attachmentPrefix)) {
            val value = target.removePrefix(attachmentPrefix)
            val kind = MarkdownBundleAttachmentKind.fromEmbedKind(value.substringBefore(':'))
            if (kind != null) openLinkedAttachment?.invoke(MarkdownBundleAttachment(kind, value.substringAfter(':', "")))
            return@action
        }
        if (ready.book.isMarkdownBundle && target.startsWith("bundle:")) {
            val source = ready.bundleAnchorAt(viewModel.currentFlatIndex)?.path.orEmpty()
            val (notePath, reference) = com.example.frogreader.data.parser.markdownBundleLinkSource(target, source)
            clipboardScope.launch {
                val match = try {
                    repository.resolveMarkdownBundleLinkedNote(ready.book, notePath, reference)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: java.io.IOException) {
                    null
                }
                if (match != null && onOpenLinkedBook != null) {
                    openBundleLinkedBook(match.id, reference)
                } else {
                    val attachable = try {
                        repository.canAttachMarkdownBundleNote(ready.book, notePath, reference)
                    } catch (_: java.io.IOException) {
                        false
                    }
                    if (attachable) missingBundleNote = notePath to reference
                    else snackbar.showMessage(resources.getString(R.string.reader_bundle_attachment_error), MessageTone.PROBLEM)
                }
            }
            return@action
        }
        val trimmed = target.trim()
        val message = if (trimmed.isNotEmpty()) {
            "Linked note not included: $trimmed"
        } else {
            "Linked note is not included in this file"
        }
        clipboardScope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showMessage(message, MessageTone.NOTE)
        }
    }
    val footnotes = remember(ready) {
        FootnoteHandler(
            notes = ready.notes,
            onNote = { key, note -> latestOnNote.value(key, note) },
            linkTargets = ready.linkTargets,
            onNavigate = { itemIndex -> latestOnNavigate.value(itemIndex) },
            linkedDocumentTargets = ready.linkedDocumentTargets,
            onNavigateLinked = { target -> latestOnNavigateLinked.value(target) },
            onMissingNote = if (ready.auxiliaryContentReady) null else { key -> latestOnMissingNote.value(key) },
            onMarkdownTag = { tag -> latestOnMarkdownTag.value(tag) },
            onMarkdownAbbr = { expansion -> latestOnMarkdownAbbr.value(expansion) },
            onMarkdownUnresolvedLink = { target -> latestOnMarkdownUnresolvedLink.value(target) },
        )
    }

    missingBundleNote?.let { (source, target) ->
        MarkdownBundleLinkSheet(
            bundle = ready.book,
            sourceNotePath = source,
            target = target,
            colors = colors,
            onDismiss = { missingBundleNote = null },
            onAttached = { path ->
                missingBundleNote = null
                viewModel.openAttachedMarkdownNote(path, source, target, currentReturnLocation())
            },
            onLinkedBook = { book ->
                missingBundleNote = null
                openBundleLinkedBook(book.id, target)
            },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // Navigation fades the full page; only its foreground shrinks.
            // Keeping paper outside the scale avoids a detached rectangular sheet.
            .texturedBackground(colors.background, LocalPageTexture.current)
            .then(contentMotion)
            .readerOpeningReveal(opening)
            .onSizeChanged { diagnosticViewport = it }
            .then(if (opening.finished) Modifier else Modifier.clearAndSetSemantics { }),
    ) {
        // The selection's coordinate space: every anchor, handle and hit test
        // is expressed relative to this box, and its gesture detector is the
        // one that owns text selection now.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onPlaced { selection.space = it }
                .pointerInput(selection, completionVisible, sourceLayoutVisible) {
                    if (!completionVisible && sourceLayoutVisible) bookSelectionGestures(selection, haptics)
                }
                // The loupe over the character being chosen — a fingertip
                // covers about three words at reading size. The platform
                // magnifier is API 28+; Compose guards older devices and
                // applies the stronger zoom only where supported (API 29+).
                .magnifier(sourceCenter = { selection.magnifierSource() }, zoom = 1.6f),
        ) {
            when (settings.readingMode) {
                ReadingMode.SCROLL -> ScrollReader(
                    ready = ready,
                    settings = settings,
                    appSettings = appSettings,
                    fontSize = liveFontSize,
                    colors = colors,
                    viewModel = viewModel,
                    displayedIndex = displayedIndex,
                    noteSlice = scrollNoteSlice,
                    scrollProgressModel = scrollProgressModel,
                    liveProgress = liveScrollProgress,
                    userScrollActive = scrollUserActive,
                    seekTarget = seekTarget,
                    onSeekConsumed = { seekTarget = null },
                    seekFraction = seekFraction,
                    onSeekFractionConsumed = { seekFraction = null },
                    seekPosition = seekPosition,
                    jump = jump,
                    onSeekPositionConsumed = ::consumePositionSeek,
                    onToggleChrome = {
                        if (!openTappedNote()) {
                            onToggleChrome()
                            searchHighlight = null
                        }
                    },
                    searchHighlight = searchHighlight,
                    pinchHandlers = pinchHandlers,
                    brightnessHandlers = brightnessHandlers,
                    turnEvents = turnEvents,
                    footnotes = footnotes,
                    quoteRanges = quoteRanges,
                    selection = selection,
                    seekCompletion = seekCompletion,
                    onSeekCompletionConsumed = { seekCompletion = false },
                    bookEnd = bookEnd,
                    completionActions = completionActions,
                    onBookEndReached = onHideChrome,
                    onContentReady = { readingSurfaceReady = true },
                    toggledCollapsibleIds = toggledCollapsibleIds,
                    onToggleCollapsible = onToggleCollapsible,
                )

                ReadingMode.PAGES -> PagedReader(
                    ready = ready,
                    settings = settings,
                    appSettings = appSettings,
                    colors = colors,
                    viewModel = viewModel,
                    displayedIndex = displayedIndex,
                    pagePosition = pagePosition,
                    renderedPageIndex = renderedPageIndex,
                    heldPages = heldPages,
                    livePagedProgress = livePagedProgress,
                    seekTarget = seekTarget,
                    onSeekConsumed = { seekTarget = null },
                    seekFraction = seekFraction,
                    onSeekFractionConsumed = { seekFraction = null },
                    seekPosition = seekPosition,
                    jump = jump,
                    onSeekPositionConsumed = ::consumePositionSeek,
                    onToggleChrome = {
                        if (!openTappedNote()) {
                            onToggleChrome()
                            searchHighlight = null
                        }
                    },
                    searchHighlight = searchHighlight,
                    pinchHandlers = pinchHandlers,
                    brightnessHandlers = brightnessHandlers,
                    turnEvents = turnEvents,
                    footnotes = footnotes,
                    quoteRanges = quoteRanges,
                    selection = selection,
                    seekCompletion = seekCompletion,
                    onSeekCompletionConsumed = { seekCompletion = false },
                    bookEnd = bookEnd,
                    completionActions = completionActions,
                    onBookEndReached = onHideChrome,
                    onContentReady = { readingSurfaceReady = true },
                    toggledCollapsibleIds = toggledCollapsibleIds,
                    onToggleCollapsible = onToggleCollapsible,
                )
            }

            SelectionAutoAdvanceEffect(selection)
            if (settings.readingMode == ReadingMode.SCROLL) {
                SelectionHandles(selection, colors.accent)
            }
        }

        // Outside the reading box on purpose: it carries the selection
        // gesture, which swallows taps to dismiss the selection, and would
        // swallow taps on these buttons too. Declared after it, so it is
        // hit-tested first and drawn above the page.
        SelectionToolbar(
            controller = selection,
            colors = colors,
            quotes = liveBook?.quotes.orEmpty(),
            onRemoveQuotes = { quoteIds ->
                if (quoteIds.isNotEmpty()) {
                    viewModel.removeQuotes(quoteIds)
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                }
                selection.clear()
            },
            onQuote = { color ->
                val selected = selectedText()
                val range = selection.selection
                if (selected.isNotEmpty() && range != null && ready.epubOpening == null) {
                    val saved = quoteUnder(range, liveBook?.quotes.orEmpty())
                    when {
                        saved == null || saved.color != color && !saved.isExactly(range) -> viewModel.addQuote(
                            text = selected,
                            // The chapter of the SELECTION, not of the page being
                            // shown: an auto-turning drag can end several chapters
                            // away from where the quote began.
                            chapterIndex = ready.chapterAt(range.start.itemIndex),
                            range = range,
                            color = color,
                        )
                        saved.color != color -> viewModel.setQuoteColor(saved.id, color)
                    }
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                }
                selection.clear()
            },
            onNote = { saved ->
                val selected = selectedText()
                val range = selection.selection
                // A note on saved words joins their quote and keeps its color, instead of a second quote on top.
                if (saved != null) noteDraft = QuoteNoteDraft.of(saved)
                else if (selected.isNotEmpty() && range != null && ready.epubOpening == null) {
                    noteDraft = QuoteNoteDraft(selected, range = range, chapterIndex = ready.chapterAt(range.start.itemIndex))
                }
                selection.clear()
            },
            onTranslate = {
                viewModel.noticeUse(TraceKind.TRANSLATE)
                translateSelection(selectedText())
            },
            onDefine = {
                viewModel.noticeUse(TraceKind.DEFINE)
                defineSelection(selectedText())
            },
            onExternalSearch = {
                viewModel.noticeUse(TraceKind.WEB)
                searchSelection(selectedText())
            },
            onCopy = {
                val selected = selectedText()
                if (selected.isNotEmpty()) {
                    clipboardScope.launch {
                        clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText(ready.book.title, selected)))
                    }
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    viewModel.noticeUse(TraceKind.COPY)
                }
                selection.clear()
            },
        )

        BrightnessOverlay(
            brightness = brightness,
            visibleUntil = brightnessVisibleUntil,
            colors = colors,
            modifier = Modifier.align(Alignment.CenterStart),
        )

        val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
        val fullPages = pagination?.takeIf { !it.partial }?.pages
        // The last complete pagination: keeps the "go to page" card in place
        // even during the brief partial re-pagination after a settings change.
        var lastFullPages by remember { mutableStateOf<List<BookPage>?>(null) }
        LaunchedEffect(fullPages) { if (fullPages != null) lastFullPages = fullPages }
        val searchPages = fullPages ?: lastFullPages

        val topBarHeight = with(LocalDensity.current) { topChromeHeight.toDp() }

        ReaderSearchOverlay(
            visible = searchVisible,
            query = searchQuery,
            colors = colors,
            chapterTitles = ready.chapterTitles,
            results = searchResults,
            pages = searchPages,
            onResultClick = { match ->
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                searchHighlight = match.match
                navigateWithHistory(
                    ReaderReturnLocation.Main(match.itemIndex, charOffset = match.charStart),
                )
                searchVisible = false
            },
            onGoToPage = { page ->
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                searchPages?.getOrNull(page)?.let { target ->
                    navigateWithHistory(
                        ReaderReturnLocation.Main(
                            target.firstItemIndex,
                            charOffset = target.firstCharOffset,
                        ),
                    )
                }
                searchVisible = false
            },
            onClose = { searchVisible = false },
            topPadding = topBarHeight,
            contentComplete = ready.globalCoordinatesReady,
        )

        val chromeStyle = appSettings.readerChromeStyle
        val chromeMorph = rememberReaderChromeFloatingProgress(chromeStyle)
        ReaderTopBar(
            visible = chromeVisible && !completionVisible && !seekCompletion,
            title = ready.book.title,
            author = ready.book.author,
            colors = colors,
            chromeStyle = chromeStyle,
            chromeMorph = chromeMorph,
            searchVisible = searchVisible,
            searchInput = searchInput,
            onSearchInputChange = { searchInput = it },
            onSearch = {
                searchInput = searchInput.selectEntireSearchQuery()
                searchVisible = true
                viewModel.noticeUse(TraceKind.FIND)
            },
            onBack = onBack,
            onCloseSearch = { searchVisible = false },
            panelFraction = { panelFraction.floatValue },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .onSizeChanged { if (it.height > 0) topChromeHeight = it.height },
        )

        // The menu and heading acknowledge the chosen destination on the tap,
        // while actual reading progress still follows the rendered page.
        val pendingChapter = seekPosition?.takeIf { chapterSeek || it == jumpSeek }
        val epubOpening = ready.epubOpening

        fun commitProgressSeek(changed: Boolean, seek: () -> Unit): Boolean {
            if (!changed) return false
            // Capture the exact reading origin immediately before the jump is
            // committed. Starting or cancelling a thumb gesture must not add
            // a phantom browser-history entry.
            if (epubOpening == null) viewModel.rememberNavigationOrigin(currentReturnLocation(), temporary = true)
            seek()
            return true
        }

        val offersReturn = navigationBackAvailable && navigationReturnOffered
        // Once the last page looks out from below there is no need to point at it. In a book finished before, the review
        // is already behind: the way back to the place it was left at matters more.
        val offersReview = lastPageVisible && !(settings.readingMode == ReadingMode.SCROLL && bookEnd.seen) &&
            !(offersReturn && earlierReading != null)
        // The way to another reading is at hand with the menus, and never in the way without them.
        val offersEarlier = earlierReading.takeIf { !offersReturn && !offersReview && !ready.book.isMarkdownBundle }
        val showsReturn = !completionVisible && !bookEnd.reached && (offersReturn || offersReview || offersEarlier != null) &&
            linkedDocumentId == null && noteToShow == null && !searchVisible && !selection.active
        val offer = when {
            offersReview -> ReaderReturnOffer(stringResource(R.string.reading_log_reader_review), look = ReaderReturnLook.REVIEW)
            offersEarlier != null -> ReaderReturnOffer(earlierReadingLabel(offersEarlier), look = ReaderReturnLook.AGAIN)
            else -> returnOffer
        }
        // A button on its way out keeps the words it had.
        val shownOffer = remember { arrayOf(offer) }
        if (showsReturn) shownOffer[0] = offer
        ReaderBottomBar(
            visible = chromeVisible && !completionVisible && !seekCompletion,
            chromeMorph = chromeMorph,
            showReturnButton = showsReturn,
            returnOffer = shownOffer[0],
            onReturn = {
                when {
                    offersReview -> openReview()
                    offersEarlier == null -> navigateBackInBook()
                    else -> {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        if (readAnew) viewModel.countReading() else { onHideChrome(); onReadAgain() }
                    }
                }
            },
            // The pull-up panel is physically above the selection toolbar.
            // Its later-composed BackHandler must therefore close the panel
            // first; a second Back can clear the still-valid selection.
            allowBackDismiss = !searchVisible && linkedDocumentId == null,
            viewportBelowNoticePx = diagnosticViewport.height.takeIf { hasUpdateNotice && it > 0 },
            colors = colors,
            panelFraction = panelFraction,
            pagination = pagination,
            fullPages = fullPages,
            displayedIndex = displayedIndex,
            pagePosition = pagePosition,
            livePagedProgress = livePagedProgress,
            scrollProgressModel = scrollProgressModel,
            liveScrollProgress = liveScrollProgress,
            scrollUserActive = scrollUserActive,
            renderedPageIndex = renderedPageIndex,
            heldPages = heldPages,
            pendingChapter = pendingChapter,
            epubOpeningFraction = viewModel::epubOpeningFraction,
            epubOpeningFractionForLocal = viewModel::epubOpeningFractionForLocal,
            progressValuesReady = epubOpening != null || ready.globalCoordinatesReady,
            ready = ready,
            book = liveBook,
            seekPending = seekTarget != null || seekFraction != null || openingSourceSeekPending ||
                seekPosition != null && seekPosition == lineSeek,
            externalSeekActive = seekPosition != null && seekPosition != lineSeek || seekCompletion,
            onSeekBook = { f ->
                if (settings.readingMode == ReadingMode.SCROLL) {
                    val currentFraction = when {
                        epubOpening != null -> {
                            val local = liveScrollProgress.value?.fraction
                                ?: scrollProgressModel.fractionForGlobalItem(displayedIndex.intValue)
                            viewModel.epubOpeningFractionForLocal(local) ?: ready.book.progress.fraction
                        }
                        !ready.globalCoordinatesReady -> liveBook?.progress?.fraction ?: ready.book.progress.fraction
                        else -> liveScrollProgress.value?.fraction
                            ?: scrollProgressModel.fractionForGlobalItem(displayedIndex.intValue)
                    }
                    val targetFraction = ReaderNavigationPolicy.pendingBookFractionSeek(currentFraction, f)
                    if (epubOpening != null) {
                        commitProgressSeek(targetFraction != null) {
                            selection.clear()
                            viewModel.seekEpubOpening(checkNotNull(targetFraction))
                        }
                    } else {
                        commitProgressSeek(targetFraction != null) {
                            seekFraction = targetFraction
                            seekTarget = null
                            seekPosition = null
                            chapterSeek = false
                        }
                    }
                } else {
                    val currentDisplayed = displayedIndex.intValue
                    val pageInfo = pagePosition.value
                    val pagedProgress = livePagedProgress.value
                    val completePages = pagination?.takeIf { !it.partial }?.pages?.isNotEmpty() == true
                    // While pages are counted again the line still stands for the last count.
                    val held = heldPages.value.takeIf { renderedPageIndex.value == null && (pageInfo == null || !completePages) }
                    val indexedPages = renderedPageIndex.value ?: held?.index
                    val hasChapterStartPages = indexedPages != null || completePages
                    val usePages = pageInfo != null && hasChapterStartPages && indexedPages == null
                    val activeNoteSlice = resolveMarkdownNoteSlice(
                        isMarkdownBundle = ready.book.isMarkdownBundle,
                        chapterStarts = ready.chapterStarts,
                        itemCount = ready.items.size,
                        anchorGlobalIndex = currentDisplayed,
                    )
                    val item = pagedProgress?.itemPosition
                    val currentFraction = when {
                        epubOpening != null -> viewModel.epubOpeningFraction(item ?: currentDisplayed.toFloat())
                            ?: ready.book.progress.fraction
                        !ready.globalCoordinatesReady -> liveBook?.progress?.fraction ?: ready.book.progress.fraction
                        usePages -> (pagedProgress?.ordinal ?: pageInfo.first.toFloat()) / (pageInfo.second - 1).coerceAtLeast(1)
                        activeNoteSlice != null -> activeNoteSlice.fractionForPosition(item ?: currentDisplayed.toFloat())
                        else -> (item ?: currentDisplayed.toFloat()) / (ready.items.size - 1).coerceAtLeast(1)
                    }
                    if (epubOpening != null) {
                        val targetFraction = ReaderNavigationPolicy.pendingBookFractionSeek(currentFraction, f)
                        commitProgressSeek(targetFraction != null) {
                            selection.clear()
                            viewModel.seekEpubOpening(checkNotNull(targetFraction))
                        }
                    } else if (ready.globalCoordinatesReady && indexedPages != null && !ready.book.isMarkdownBundle) {
                        val targetPage = ReaderNavigationPolicy.progressTargetIndex(f, 0, indexedPages.size - 1)
                        val currentPage = held?.pageAt(pagedProgress?.place ?: ReaderReturnLocation.Main(currentDisplayed))
                            ?: pagedProgress?.ordinal?.roundToInt() ?: indexedPages.pageAt(currentDisplayed)
                        commitProgressSeek(targetPage != currentPage) {
                            val location = ReaderReturnLocation.Main(indexedPages.itemAt(targetPage), charOffset = indexedPages.charAt(targetPage))
                            lineSeek = location
                            seekPosition = location
                            seekFraction = null
                            seekTarget = null
                            chapterSeek = false
                        }
                    } else if (!ready.globalCoordinatesReady || !usePages && ready.windowRange == null) {
                        // A preview has local item/page coordinates. Retain the
                        // requested book fraction until the complete book maps it.
                        val pending = ReaderNavigationPolicy.pendingBookFractionSeek(currentFraction, f)
                        commitProgressSeek(pending != null) {
                            seekFraction = pending
                            seekTarget = null
                            seekPosition = null
                            chapterSeek = false
                        }
                    } else if (usePages) {
                        val targetPage = ReaderNavigationPolicy.progressTargetIndex(
                            fraction = f,
                            firstIndex = 0,
                            lastIndexInclusive = pageInfo.second - 1,
                        )
                        val currentPage = pagedProgress?.ordinal?.roundToInt() ?: pageInfo.first
                        commitProgressSeek(targetPage != currentPage) {
                            seekFraction = targetPage.toFloat() /
                                (pageInfo.second - 1).coerceAtLeast(1)
                            seekTarget = null
                            seekPosition = null
                            chapterSeek = false
                        }
                    } else {
                        val targetItem = activeNoteSlice?.globalIndexForFraction(f)
                            ?: ReaderNavigationPolicy.progressTargetIndex(
                                fraction = f,
                                firstIndex = 0,
                                lastIndexInclusive = ready.items.lastIndex,
                            )
                        commitProgressSeek(targetItem != currentDisplayed) {
                            seekTarget = targetItem
                            seekFraction = null
                            seekPosition = null
                            chapterSeek = false
                        }
                    }
                }
            },
            settings = settings,
            appSettings = appSettings,
            brightness = brightness,
            onUpdate = { transform -> viewModel.updateSettings(transform) },
            onUpdateApp = { transform -> viewModel.updateAppSettings(transform) },
            onBrightnessChange = setBrightness,
            onChapterClick = { target ->
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                when (target) {
                    is ReaderNavigationTarget.ReadingOrder -> {
                        val location = ReaderReturnLocation.Main(target.flatItemIndex)
                        navigateWithHistory(location)
                        chapterSeek = seekPosition == location
                    }

                    is ReaderNavigationTarget.Linked -> {
                        navigateWithHistory(
                            ReaderReturnLocation.Linked(
                                documentId = target.target.documentId,
                                itemIndex = target.target.elementIndex,
                            ),
                        )
                    }

                    is ReaderNavigationTarget.EpubSource -> {
                        selection.clear()
                        viewModel.openEpubDestination(target.destination)
                    }
                }
            },
            onOpenBookmark = openBookmark@{ bookmark ->
                if (ready.epubOpening != null) return@openBookmark
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                navigateWithHistory(ReaderReturnLocation.Main(bookmark.flatIndex))
            },
            onRemoveBookmark = { bookmark ->
                viewModel.removeBookmark(bookmark.id)
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                clipboardScope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    val undo = snackbar.showMessage(resources.getString(R.string.quotes_bookmarks_bookmark_deleted), MessageTone.REMOVED,
                        resources.getString(R.string.quotes_bookmarks_undo))
                    if (undo) viewModel.restoreBookmark(bookmark)
                }
            },
            quoteActions = QuoteActions(
                onOpen = openQuote@{ quote ->
                    if (ready.epubOpening != null) return@openQuote
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    // Anchored quotes know exactly where they are; the char-precise
                    // seek lands on the right page even mid-paragraph.
                    navigateWithHistory(
                        ReaderReturnLocation.Main(quote.startItem, charOffset = quote.startChar),
                    )
                },
                onCopy = { quote ->
                    clipboardScope.launch {
                        clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText(ready.book.title, quote.text)))
                    }
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                },
                onNote = { noteDraft = QuoteNoteDraft.of(it) },
                onRecolor = { quote, color -> viewModel.setQuoteColor(quote.id, color) },
                onRemove = { quote ->
                    viewModel.removeQuote(quote.id)
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    clipboardScope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        val undo = snackbar.showMessage(resources.getString(R.string.quotes_bookmarks_quote_deleted), MessageTone.REMOVED,
                            resources.getString(R.string.quotes_bookmarks_undo))
                        if (undo) viewModel.restoreQuote(quote)
                    }
                },
            ),
            onToggleBookmark = toggleBookmark@{ here ->
                if (ready.epubOpening != null) return@toggleBookmark
                haptics.performHapticFeedback(if (here != null) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                if (here != null) viewModel.removeBookmark(here.id) else viewModel.toggleBookmarkAt(displayedIndex.intValue)
            },
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        val statusBarTop = WindowInsets.systemBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
        val chromeShift = animateFloatAsState(
            targetValue = if (chromeVisible) 1f else 0f,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "readerOverlayChromeShift",
        )

        EarlierReadingMessages(
            viewModel.earlier, snackbar, visible = opening.finished && openingPositionReady,
            onCount = viewModel::countReading, onUndo = onUndoReadAgain,
        )
        FrogSnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 16.dp)
                .graphicsLayer {
                    translationY = -96.dp.toPx() * chromeShift.value
                },
        )

        val loadingBaseTop = statusBarTop + 20.dp
        val loadingChromeTop = if (topChromeHeight > 0) topBarHeight + 12.dp else loadingBaseTop
        AnimatedVisibility(
            visible = showDestinationLoading && opening.finished && linkedDocumentId == null &&
                noteToShow == null && !searchVisible,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = 24.dp)
                .padding(top = loadingBaseTop)
                .graphicsLayer {
                    translationY = (loadingChromeTop - loadingBaseTop).toPx() * chromeShift.value
                },
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(100)),
        ) {
            ReaderNavigationLoadingStatus(colors)
        }

    }

    linkedDocumentId?.let { id ->
        ready.linkedDocuments[id]?.let { document ->
            key(document.id) {
                LinkedDocumentOverlay(
                    document = document,
                    initialItem = linkedDocumentItem,
                    initialScrollOffset = linkedDocumentScrollOffset,
                    seek = linkedDocumentSeek,
                    onSeekConsumed = { linkedDocumentSeek = null },
                    settings = settings,
                    appSettings = appSettings,
                    fontSize = liveFontSize,
                    colors = colors,
                    bookFonts = ready.bookFonts,
                    language = ready.language,
                    footnotes = footnotes,
                    showReturnButton = navigationBackAvailable,
                    returnOffer = returnOffer,
                    onReturn = ::navigateBackInBook,
                    onBack = {
                        if (navigationBackAvailable) {
                            navigateBackInBook()
                        } else {
                            linkedDocumentId = null
                            linkedDocumentItem = 0
                            linkedDocumentScrollOffset = 0
                            linkedDocumentSeek = null
                        }
                    },
                    onPositionChanged = { item, offset ->
                        linkedDocumentItem = item
                        linkedDocumentScrollOffset = offset
                    },
                )
            }
        }
    }

    noteToShow?.let { note ->
        val returnToPreviousNote = shouldReturnToPreviousNote(
            contextualReturn = note.contextualReturn,
            navigationBackAvailable = navigationBackAvailable,
        )
        NoteSheet(
            noteKey = note.key,
            note = note.document,
            initialItem = note.itemIndex,
            initialScrollOffset = note.scrollOffset,
            settings = settings,
            appSettings = appSettings,
            fontSize = liveFontSize,
            colors = colors,
            bookFonts = ready.bookFonts,
            language = ready.language,
            footnotes = footnotes,
            systemBackReturnsToPreviousNote = returnToPreviousNote,
            showReturnButton = note.contextualReturn && navigationBackAvailable,
            returnOffer = returnOffer,
            onReturn = ::navigateBackInBook,
            onPositionChanged = { item, offset ->
                noteToShow = noteToShow?.let { current ->
                    if (current.key == note.key) {
                        current.copy(itemIndex = item, scrollOffset = offset)
                    } else {
                        current
                    }
                }
            },
            onDismiss = { noteToShow = null },
        )
    }
}
