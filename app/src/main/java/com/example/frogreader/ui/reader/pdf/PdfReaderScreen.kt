@file:Suppress("RestrictedApi")
@file:OptIn(androidx.pdf.ExperimentalPdfApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.example.frogreader.ui.reader.pdf

import com.example.frogreader.ui.theme.texturedBackground
import com.example.frogreader.ui.theme.LocalPageTexture
import com.example.frogreader.ui.motion.FrogMotion
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedVisibility
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.reader.earlierReadingLabel
import com.example.frogreader.ui.reader.EarlierReading
import com.example.frogreader.ui.reader.EarlierReadingMessages
import com.example.frogreader.ui.reader.LocalBookArrival
import android.content.ClipData
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.pdf.Highlight
import androidx.pdf.PdfDocument
import androidx.pdf.PdfPoint
import androidx.pdf.PdfRect
import androidx.pdf.compose.PdfViewerState
import androidx.pdf.view.PdfInitialViewport
import androidx.pdf.view.PdfSharedCacheDocument
import androidx.pdf.selection.model.TextSelection
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.MainActivity
import com.example.frogreader.R
import com.example.frogreader.data.db.TraceKind
import com.example.frogreader.data.effectiveTheme
import com.example.frogreader.data.model.*
import com.example.frogreader.data.pdf.PdfCapabilities
import com.example.frogreader.data.pdf.annotations.PDF_YELLOW_HIGHLIGHT_ARGB
import com.example.frogreader.data.translation.ExternalTextAction
import com.example.frogreader.ui.components.showMessage
import com.example.frogreader.ui.components.MessageTone
import com.example.frogreader.ui.components.FrogSnackbarHost
import com.example.frogreader.ui.reader.*
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.ui.theme.MaterialTypography
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.isDark
import com.example.frogreader.ui.translation.rememberExternalTextAction
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlin.math.roundToInt

/** Reader route for fixed-layout books; the application still owns all chrome and personal data. */
@Composable
internal fun PdfReaderScreen(
    bookId: String,
    initialQuoteId: String?,
    initialBookmarkId: String?,
    onBack: () -> Unit,
    onExitToLibrary: () -> Unit,
    contentMotion: Modifier = Modifier,
    updateNotice: ReaderUpdateNotice? = null,
    onOpenReading: ((bookId: String, readingId: String) -> Unit)? = null,
    onOpenPassages: ((String) -> Unit)? = null,
) {
    val model: PdfReaderViewModel = viewModel(key = "pdf-reader-$bookId", factory = PdfReaderViewModel.factory(bookId))
    val notes = rememberPdfNotesState(bookId, model.writeSessionId)
    val state by model.state.collectAsStateWithLifecycle()
    val book by model.book.collectAsStateWithLifecycle()
    val readerSettings by model.settings.collectAsStateWithLifecycle()
    val appSettings by model.appSettings.collectAsStateWithLifecycle()
    val saveError by model.saveError.collectAsStateWithLifecycle()
    val pdfAnnotationError by model.pdfAnnotationError.collectAsStateWithLifecycle()
    val finished by model.finished.collectAsStateWithLifecycle()
    val review by model.completionReview.collectAsStateWithLifecycle()
    // Back from another screen, the last page and its picture are there already.
    val finishedBefore = remember(model) { model.finished.value }
    LaunchedEffect(model) { model.refreshCompletionReview() }
    val appTheme = appSettings.effectiveTheme(androidx.compose.foundation.isSystemInDarkTheme())
    val theme = readerSettings.pdfTheme ?: appTheme
    // A finished document has no last page of its own to open on: the menus come with it, and "Read again" in them.
    var chrome by rememberSaveable(bookId) {
        mutableStateOf(model.earlier.kind.value == EarlierReading.Kind.FINISHED && initialQuoteId == null && initialBookmarkId == null)
    }
    var panel by rememberSaveable(bookId) { mutableIntStateOf(0) }
    var searchVisible by rememberSaveable(bookId) { mutableStateOf(false) }
    var drawerOpen by remember { mutableStateOf(false) }
    var resumed by remember { mutableStateOf(false) }
    var brightness by remember { mutableStateOf<Float?>(null) }
    val activity = LocalActivity.current
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(activity) {
        (activity?.applicationContext as? FrogReaderApp)?.pdfSandboxWarmup?.markPdfLibraryPresent()
    }
    val cameraBand = rememberCameraBand(appSettings.hideCamera)
    // The page of the book, opened over the PDF, is not a reading page. The PDF under it stays where it is.
    val bandShown = if (panel == 3 && cameraBand.top > 0) CameraBand() else cameraBand
    SystemBarsEffect(
        theme = if (panel == 3) appTheme else theme,
        chromeVisible = chrome || drawerOpen || panel != 0 || searchVisible || finished ||
            notes.draft.value != null || notes.viewedId.value != null || state !is PdfReaderState.Ready,
        restoreTheme = appTheme,
        blackTop = bandShown.top > 0,
    )
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val pdfWriteErrorMessage = stringResource(R.string.pdf_note_write_error)
    val pdfWriteRetry = stringResource(R.string.reading_log_reader_retry)
    LaunchedEffect(pdfAnnotationError) {
        if (pdfAnnotationError && snackbar.showMessage(pdfWriteErrorMessage, MessageTone.PROBLEM, pdfWriteRetry)) model.retryPdfAnnotations()
    }
    val copy: (String) -> Unit = { text -> scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(book?.title, text))) } }

    DisposableEffect(owner, model) {
        resumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        val observer = LifecycleEventObserver { _, event ->
            resumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                model.savePosition()
                model.setReadingActive(false)
                model.bookOnScreen(false)
            } else if (event == Lifecycle.Event.ON_RESUME) model.bookOnScreen(true)
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            model.savePosition()
            model.setReadingActive(false)
            model.bookOnScreen(false)
        }
    }
    LaunchedEffect(model, theme) { model.noticeLook(theme.name) }
    DisposableEffect(activity, appSettings.keepScreenOn, resumed, state) {
        val window = activity?.window
        if (appSettings.keepScreenOn && resumed && state is PdfReaderState.Ready) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    DisposableEffect(activity) {
        val initialBrightness = activity?.window?.attributes?.screenBrightness
        onDispose { if (initialBrightness != null) activity?.window?.let { window ->
            window.attributes = window.attributes.apply { screenBrightness = initialBrightness }
        } }
    }
    val changeBrightness: (Float?) -> Unit = { value ->
        brightness = value
        activity?.window?.let { window -> window.attributes = window.attributes.apply {
            screenBrightness = value ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        } }
    }

    BackHandler(panel != 0 || searchVisible || finished) {
        when {
            panel != 0 -> panel = 0
            searchVisible -> searchVisible = false
            finished -> model.saveCompletionReview(onExitToLibrary)
        }
    }
    val arrival = LocalBookArrival.current
    LaunchedEffect(state) { if (state is PdfReaderState.Password || state == PdfReaderState.Error) arrival.shown() }
    FrogReaderTheme(theme, appSettings.dynamicColor, appSettings.backgroundTexture, typography = MaterialTypography, motionScheme = MaterialTheme.motionScheme) {
        val scheme = MaterialTheme.colorScheme
        val colors = readerColors(theme, scheme)
        val notice = updateNotice.takeIf { state is PdfReaderState.Ready && book != null }
        ReaderUpdateLayout(notice, colors, ReaderChromeStyle.REGULAR, cameraBand = bandShown) {
            when (val current = state) {
                PdfReaderState.Loading -> Box(Modifier.fillMaxSize().background(colors.background), contentAlignment = Alignment.Center) {
                    if (rememberDelayedReaderLoading(true, ReaderHeavyLoadMillis)) LoadingIndicator()
                }
                is PdfReaderState.Password -> PdfPasswordPrompt(current.textAvailable, onBack, model::load)
                PdfReaderState.Error -> Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.pdf_error_title), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.pdf_error_message), Modifier.padding(vertical = 12.dp))
                    Row { TextButton(onClick = { model.load() }) { Text(stringResource(R.string.reading_log_reader_retry)) }
                        TextButton(onClick = onBack) { Text(stringResource(R.string.reader_back)) } }
                }
                is PdfReaderState.Ready -> key(current.document) {
                    book?.let { liveBook ->
                        PdfReadingSurface(
                            current.document, liveBook, model, colors, chrome, { chrome = !chrome },
                            searchVisible, { searchVisible = it; if (it) model.noticeUse(TraceKind.FIND) }, panel, { panel = it },
                            resumed && panel == 0 && !searchVisible && !finished && !saveError,
                            initialQuoteId, initialBookmarkId, snackbar, copy, onBack, contentMotion,
                            drawerOpen, { drawerOpen = it }, brightness, changeBrightness,
                            interactionsEnabled = resumed && panel == 0 && !finished && !saveError,
                            notes = notes,
                            // ReaderUpdateLayout is an overlay and never shrinks the reader viewport.
                            hasUpdateNotice = false,
                            darkTheme = theme.isDark(),
                            cameraBand = cameraBand,
                        )
                        if (panel == 3) FrogReaderTheme(appTheme, appSettings.dynamicColor, appSettings.backgroundTexture) {
                            com.example.frogreader.ui.library.BookInfoScreen(bookId = bookId, onBack = { panel = 0 })
                        }
                    }
                }
            }
            book?.let { finishedBook ->
                AnimatedVisibility(finished, enter = slideInVertically(FrogMotion.moveOffset) { it }, exit = slideOutVertically(FrogMotion.moveOffset) { it }) {
                    val bookEnd = remember { ReaderBookEnd() }
                    val drawn = remember { Animatable(if (finishedBefore) 1f else 0f) }
                    LaunchedEffect(Unit) { drawn.animateTo(1f, FrogMotion.fill(.002f)) }
                    CompletionPage(
                        info = CompletionInfo(finishedBook, model.coverFile(), review = review, intervals = rememberReadingIntervals(finishedBook)),
                        actions = CompletionActions(
                            onRate = model::setCompletionRating, onReview = model::setCompletionReview,
                            onLeave = { model.saveCompletionReview(onExitToLibrary) }, onWriting = { bookEnd.writing = it },
                            onReading = onOpenReading?.let { open -> { id -> model.saveCompletionReview { open(bookId, id) } } },
                            onQuotes = onOpenPassages?.let { open -> { model.saveCompletionReview { open(bookId) } } },
                        ),
                        colors = colors, modifier = Modifier.fillMaxSize().texturedBackground(colors.background, LocalPageTexture.current),
                        keyboard = bookEndKeyboard(bookEnd), drawn = { drawn.value },
                    )
                }
            }
            EarlierReadingMessages(
                model.earlier, snackbar, visible = state is PdfReaderState.Ready,
                onCount = model::countReading, onUndo = model::undoReadingAgain,
            )
            FrogSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 100.dp))
        }
        if (saveError) AlertDialog(
            onDismissRequest = {}, containerColor = scheme.floatingSurface,
            title = { Text(stringResource(R.string.reading_log_reader_save_error_title)) },
            text = { Text(stringResource(R.string.reading_log_reader_save_error)) },
            confirmButton = { TextButton(onClick = model::retryWrites) { Text(stringResource(R.string.reading_log_reader_retry)) } },
            dismissButton = { TextButton(onClick = onBack) { Text(stringResource(R.string.pdf_leave_unsaved)) } },
        )
    }
}

@Composable
internal fun PdfReadingSurface(
    document: PdfDocument,
    book: Book,
    model: PdfReaderViewModel,
    colors: ReaderColors,
    chrome: Boolean,
    toggleChrome: () -> Unit,
    searchVisible: Boolean,
    setSearchVisible: (Boolean) -> Unit,
    panel: Int,
    setPanel: (Int) -> Unit,
    active: Boolean,
    initialQuoteId: String?,
    initialBookmarkId: String?,
    snackbar: SnackbarHostState,
    copy: (String) -> Unit,
    onBack: () -> Unit,
    contentMotion: Modifier,
    drawerOpen: Boolean,
    onDrawerOpenChange: (Boolean) -> Unit,
    brightness: Float?,
    changeBrightness: (Float?) -> Unit,
    interactionsEnabled: Boolean = active,
    notes: PdfNotesState = rememberPdfNotesState(book.id, model.writeSessionId),
    hasUpdateNotice: Boolean = false,
    darkTheme: Boolean = colors.background.luminance() < 0.5f,
    cameraBand: CameraBand = CameraBand(),
) {
    val readerSettings by model.settings.collectAsStateWithLifecycle()
    val background = colors.background
    val initialLocation = remember(document) {
        (pdfQuoteOrBookmarkTarget(book, initialQuoteId, initialBookmarkId, document.pageCount)
            ?: (book.progress.documentLocation as? DocumentLocation.Pdf))?.let {
                PdfCapabilities.normalizeLocation(it, document.pageCount)
            }
    }
    val initialPage = remember(document) {
        initialLocation?.pageIndex ?: PdfCapabilities.pageAt(book.progress.fraction, document.pageCount)
    }
    var currentLocation by remember { mutableStateOf(initialLocation) }
    var singlePageIndex by remember { mutableIntStateOf(initialPage) }
    var singlePage by remember { mutableStateOf(readerSettings.pdfSinglePage) }
    var incomingSinglePage by remember { mutableStateOf<Boolean?>(null) }
    var incomingPageIndex by remember { mutableIntStateOf(initialPage) }
    var continuousGeneration by remember { mutableIntStateOf(0) }
    var pagesGeneration by remember { mutableIntStateOf(0) }
    var continuousTarget by remember { mutableStateOf(initialLocation) }
    var pagesTarget by remember { mutableStateOf(initialLocation) }
    var pendingLocation by remember { mutableStateOf<DocumentLocation.Pdf?>(null) }
    var initialOpenComplete by remember { mutableStateOf(false) }
    val arrival = LocalBookArrival.current
    LaunchedEffect(initialOpenComplete) { if (initialOpenComplete) arrival.shown() }
    val mountContinuous = !singlePage || incomingSinglePage == false
    val mountPages = singlePage || incomingSinglePage == true
    val pageViewports = remember(document, pagesGeneration) {
        val loc = pagesTarget
        val startPage = if (incomingSinglePage == true) incomingPageIndex else singlePageIndex
        val fallback = document.unwrapCachedPdfDocument()?.nearestCachedPageInfo(startPage)
        PdfPageViewports(
            source = document,
            initialPage = startPage,
            initialTarget = if (loc != null && loc.pageIndex == startPage) PdfInitialViewport(
                pageIndex = 0, x = loc.x, y = loc.y, zoom = loc.zoom, fitWholePage = true,
                fallbackPageWidth = fallback?.width ?: 0, fallbackPageHeight = fallback?.height ?: 0,
            ) else PdfInitialViewport(
                pageIndex = 0, fitWholePage = true,
                fallbackPageWidth = fallback?.width ?: 0, fallbackPageHeight = fallback?.height ?: 0,
            ),
        )
    }
    DisposableEffect(pageViewports) { onDispose { pageViewports.close() } }
    val continuousViewport = remember(document, continuousGeneration) {
        val loc = continuousTarget
        val startPage = loc?.pageIndex ?: initialPage
        val fallback = document.unwrapCachedPdfDocument()?.nearestCachedPageInfo(startPage)
        PdfPageViewport(
            document = document,
            initialTarget = if (loc != null) PdfInitialViewport(
                pageIndex = loc.pageIndex, x = loc.x, y = loc.y, zoom = loc.zoom, fitWholePage = false,
                fallbackPageWidth = fallback?.width ?: 0, fallbackPageHeight = fallback?.height ?: 0,
            ) else PdfInitialViewport(
                pageIndex = startPage, fitWholePage = false,
                fallbackPageWidth = fallback?.width ?: 0, fallbackPageHeight = fallback?.height ?: 0,
            ),
        )
    }
    val pager = key(document, pagesGeneration) {
        val startPage = if (incomingSinglePage == true) incomingPageIndex else singlePageIndex
        rememberPagerState(initialPage = startPage) { document.pageCount }
    }
    val currentPager by rememberUpdatedState(pager)
    val viewport = if (singlePage) pageViewports.page(singlePageIndex) else continuousViewport
    val currentViewport by rememberUpdatedState(viewport)
    val renderDocument = viewport.document
    val viewer = viewport.viewer
    var size by remember { mutableStateOf(IntSize.Zero) }
    var ready by viewport::ready
    var viewportInitialized by viewport::initialized
    var pageWidth by viewport::pageWidth
    var fallbackFitZoom by viewport::fallbackFitZoom
    var restored by remember { mutableStateOf(false) }
    var openingSlow by remember { mutableStateOf(false) }
    var retrying by remember { mutableStateOf(false) }
    var pointerDown by remember { mutableStateOf(false) }
    var draggingPage by remember { mutableStateOf(false) }
    var pageTurnJob by remember { mutableStateOf<Job?>(null) }
    var settlingTarget by remember { mutableStateOf<Int?>(null) }
    SideEffect { if (mountPages) pageViewports.trim(if (draggingPage) pager.currentPage else singlePageIndex) }
    val composeView = androidx.compose.ui.platform.LocalView.current
    var loadedViewer by viewport::nativeView
    val haptics = LocalFrogHaptics.current
    var fastScrolling by remember(loadedViewer) { mutableStateOf(false) }
    var fastScrollTargetPage by remember(loadedViewer) { mutableStateOf<Int?>(null) }
    DisposableEffect(loadedViewer) {
        val native = loadedViewer
        native?.onFastScrollDragChanged = { held ->
            if (held) haptics.lift() else haptics.drop()
            fastScrolling = held
        }
        var lastPageAt = 0L
        native?.onFastScrollTargetPageChanged = { target ->
            // A slow finger feels every page. Flying past them stays silent.
            val now = android.os.SystemClock.uptimeMillis()
            if (fastScrolling && target != null && fastScrollTargetPage != null && now - lastPageAt > 70) haptics.detent()
            lastPageAt = now
            fastScrollTargetPage = target
        }
        onDispose {
            native?.onFastScrollDragChanged = null
            native?.onFastScrollTargetPageChanged = null
        }
    }
    val query by model.searchInput.collectAsStateWithLifecycle()
    var matchIndex by remember { mutableIntStateOf(0) }
    val search by model.search.collectAsStateWithLifecycle()
    val visibleSearchMatches = if (searchVisible) search.matches else emptyList()
    val outline by model.outline.collectAsStateWithLifecycle()
    val navigation by model.navigation.collectAsStateWithLifecycle()
    val earlierReading by model.earlier.kind.collectAsStateWithLifecycle()
    val readAnew by model.earlier.readAnew.collectAsStateWithLifecycle()
    val app by model.appSettings.collectAsStateWithLifecycle()
    val pageColorStyle = remember(colors, app.autoInvertPdf, darkTheme) {
        pdfPageColorStyle(colors, invert = app.autoInvertPdf && darkTheme)
    }
    val scope = rememberCoroutineScope()
    var searchMode by rememberSaveable(book.id) { mutableStateOf(PdfSearchMode.TEXT) }
    val panelFraction = remember { mutableFloatStateOf(0f) }
    var closeDrawerRequest by remember { mutableIntStateOf(0) }
    val textAvailable = remember(document) { document.supportsTextSearch() }
    val bookmarkDeleted = stringResource(R.string.quotes_bookmarks_bookmark_deleted)
    val undo = stringResource(R.string.quotes_bookmarks_undo)
    val selectionFailureMessage = stringResource(R.string.pdf_selection_error)
    LaunchedEffect(document) {
        (document as? ReaderPdfDocument)?.selectionFailures?.collect {
            snackbar.showMessage(selectionFailureMessage, MessageTone.PROBLEM)
        }
    }
    val rawSelection = viewer.currentSelection
    val selection = rawSelection as? TextSelection
    var noteDraft by notes.draft
    var viewedNoteId by notes.viewedId
    var pendingNoteId by notes.pendingId
    var pendingNoteText by notes.pendingText
    val noteOpen = noteDraft != null || viewedNoteId != null
    LaunchedEffect(book.quotes, pendingNoteId, pendingNoteText) {
        if (pendingNoteId != null && book.quotes.any { it.id == pendingNoteId && it.note.orEmpty() == pendingNoteText }) {
            noteDraft = null
            pendingNoteId = null
            pendingNoteText = null
        }
    }
    LaunchedEffect(book.quotes) {
        val draft = noteDraft
        if (draft?.quoteId == null && draft != null && book.quotes.any { it.id == draft.saveId && it.note == draft.note.trim() }) {
            noteDraft = null
        }
        if (viewedNoteId != null && book.quotes.none { it.id == viewedNoteId && !it.note.isNullOrBlank() }) viewedNoteId = null
    }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val page by remember(viewer, document, composeView, singlePage, singlePageIndex, draggingPage, pager) {
        derivedStateOf {
            if (singlePage) {
                if (draggingPage) pager.currentPage else singlePageIndex
            } else viewer.pageAtCenter(
                size = size,
                pageCount = document.pageCount,
                viewportReady = loadedViewer != null && loadedViewer === composeView.findPdfView(renderDocument),
                lastLocation = currentLocation,
            )
        }
    }
    SideEffect {
        val activePage = when (incomingSinglePage) {
            true -> incomingPageIndex
            false -> continuousTarget?.pageIndex ?: singlePageIndex
            null -> if (singlePage) singlePageIndex else page
        }
        setPdfPriorityPage(document, activePage)
    }
    LaunchedEffect(readerSettings.pdfSinglePage) {
        val desired = readerSettings.pdfSinglePage
        if (desired == singlePage) {
            // Cancel an in-flight switch back to the already-displayed mode without reloading.
            if (incomingSinglePage != null) {
                incomingSinglePage = null
                if (singlePage) continuousGeneration++ else pagesGeneration++
            }
            return@LaunchedEffect
        }
        if (incomingSinglePage == desired) return@LaunchedEffect
        settlingTarget = null
        pageTurnJob?.cancel()
        val live = currentLocation ?: DocumentLocation.Pdf(if (singlePage) singlePageIndex else page)
        val safe = PdfCapabilities.normalizeLocation(live, document.pageCount)
        setPdfPriorityPage(document, safe.pageIndex)
        if (!initialOpenComplete || size.width == 0 || size.height == 0) {
            pendingLocation = safe
            singlePageIndex = safe.pageIndex
            if (desired) {
                pagesTarget = safe
                pagesGeneration++
            } else {
                continuousTarget = safe
                continuousGeneration++
            }
            restored = false
            singlePage = desired
            incomingSinglePage = null
            return@LaunchedEffect
        }
        if (desired) {
            pagesTarget = safe
            incomingPageIndex = safe.pageIndex
            pagesGeneration++
        } else {
            continuousTarget = safe
            continuousGeneration++
        }
        incomingSinglePage = desired
    }
    val requestGate = remember { Mutex() }
    val translate = rememberExternalTextAction(ExternalTextAction.TRANSLATE, app.defaultTranslator,
        { model.setDefaultTextApp(ExternalTextAction.TRANSLATE, it) }, snackbar, requestGate, viewer::clearCurrentSelection)
    val define = rememberExternalTextAction(ExternalTextAction.DEFINE, app.defaultDictionary,
        { model.setDefaultTextApp(ExternalTextAction.DEFINE, it) }, snackbar, requestGate, viewer::clearCurrentSelection)
    val externalSearch = rememberExternalTextAction(ExternalTextAction.SEARCH, app.defaultSearchApp,
        { model.setDefaultTextApp(ExternalTextAction.SEARCH, it) }, snackbar, requestGate, viewer::clearCurrentSelection)
    val currentToggle by rememberUpdatedState(toggleChrome)

    fun closeSearch() {
        setSearchVisible(false)
        focus.clearFocus()
        keyboard?.hide()
    }

    LaunchedEffect(searchVisible) {
        // The route's Back handler closes search too, without going through the close button.
        if (!searchVisible) {
            focus.clearFocus()
            keyboard?.hide()
        }
    }
    LaunchedEffect(rawSelection) {
        // The native viewer can start a selection while the search field is open. Give that
        // selection its action bar instead of hiding both sets of controls.
        if (rawSelection != null && searchVisible) closeSearch()
    }

    suspend fun applyLocation(location: DocumentLocation.Pdf) {
        setPdfPriorityPage(document, location.pageIndex)
        val targetViewer = currentViewport.viewer
        targetViewer.zoomScroll { zoomTo(location.zoom) }
        targetViewer.scrollToPosition(PdfPoint(if (singlePage) 0 else location.pageIndex, location.x, location.y))
    }
    suspend fun navigate(location: DocumentLocation.Pdf) {
        settlingTarget = null
        pageTurnJob?.cancel()
        currentViewport.viewer.clearCurrentSelection()
        val safe = PdfCapabilities.normalizeLocation(location, document.pageCount)
        if (singlePage && safe.pageIndex != singlePageIndex) {
            pendingLocation = safe
            currentLocation = safe
            model.observePosition(safe)
            singlePageIndex = safe.pageIndex
            currentPager.scrollToPage(safe.pageIndex)
        } else if (!currentViewport.initialized) {
            pendingLocation = safe
        } else applyLocation(safe)
    }
    fun adoptPage(target: Int) {
        if (target != singlePageIndex) {
            pendingLocation = null
            currentLocation = DocumentLocation.Pdf(target)
            model.observePosition(DocumentLocation.Pdf(target))
            singlePageIndex = target
        }
    }
    fun goToPage(target: Int, fingerVelocity: Float = 0f) {
        val safe = target.coerceIn(0, document.pageCount - 1)
        pageTurnJob?.cancel()
        currentViewport.viewer.clearCurrentSelection()
        setPdfPriorityPage(document, safe)
        if (singlePage) {
            // Update the active page immediately so the bottom counter, priority queue, and
            // prefetch window advance on frame 0 without waiting for settling or rendering.
            adoptPage(safe)
            settlingTarget = safe
            pageTurnJob = scope.launch {
                try {
                    val targetPager = currentPager
                    if (kotlin.math.abs(safe - targetPager.currentPage) > 3) {
                        targetPager.scrollToPage(safe)
                    } else {
                        settlePdfPage(targetPager, safe, fingerVelocity)
                    }
                } finally {
                    if (settlingTarget == safe) settlingTarget = null
                }
            }
        } else {
            settlingTarget = null
            pageTurnJob = scope.launch {
                currentViewport.viewer.scrollToPage(safe)
            }
        }
    }
    fun turnPage(delta: Int) {
        if (restored && !draggingPage) goToPage((if (singlePage) singlePageIndex else page) + delta)
    }
    LaunchedEffect(ready, renderDocument, size, pendingLocation, viewportInitialized) {
        if (!ready || size.width == 0 || size.height == 0) return@LaunchedEffect
        if (singlePage && !viewportInitialized) return@LaunchedEffect
        if (viewportInitialized && pendingLocation == null && restored) return@LaunchedEffect
        val explicitPending = pendingLocation
        val target = explicitPending ?: initialLocation.takeIf { !restored }
        if (singlePage && target != null &&
            (renderDocument as? SinglePagePdfDocument)?.sourcePageIndex != target.pageIndex) return@LaunchedEffect
        fallbackFitZoom = viewer.zoom
        val infoPage = if (singlePage) 0 else target?.pageIndex ?: page
        val info = (renderDocument as? PdfSharedCacheDocument)?.cachedPageInfo(infoPage) ?: try {
            withContext(Dispatchers.IO) { renderDocument.getPageInfo(infoPage) }
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) { null } // A transient metadata failure must not take down the reader.
        pageWidth = info?.width ?: 0
        if (target != null) {
            val handledNatively = explicitPending == null && viewport.initialTarget != null &&
                ((singlePage && viewport.initialTarget.zoom != null) ||
                    (!singlePage && viewport.initialTarget.pageIndex == target.pageIndex))
            if (!handledNatively) {
                applyLocation(target)
            }
            // AndroidX may defer a distant scroll until target dimensions arrive. Keep
            // the opening cover in place until the destination, rather than page zero, renders.
            val rendered = withTimeoutOrNull(20_000) {
                while (true) {
                    val native = loadedViewer ?: composeView.findPdfView(renderDocument)
                    val targetPage = if (singlePage) 0 else target.pageIndex
                    if (native?.pdfDocument === renderDocument &&
                        targetPage >= native.firstVisiblePage &&
                        targetPage < native.firstVisiblePage + native.visiblePagesCount &&
                        native.arePagesFullyRendered()) break
                    withFrameNanos { }
                }
                true
            } ?: false
            if (!rendered) { openingSlow = true; return@LaunchedEffect }
        }
        pendingLocation = null
        viewportInitialized = true
        restored = true
        initialOpenComplete = true
    }
    LaunchedEffect(ready, viewportInitialized, restored, renderDocument) {
        openingSlow = false
        if (!ready || !viewportInitialized || !restored) { delay(20_000); openingSlow = true }
    }
    LaunchedEffect(retrying) {
        if (retrying) {
            // Remove AndroidView before the session closes its previous document.
            withFrameNanos { }
            model.load()
        }
    }
    LaunchedEffect(navigation, restored) {
        if (restored && navigation != null) {
            val target = PdfCapabilities.normalizeLocation(navigation!!, document.pageCount)
            navigate(target)
            model.consumeNavigation()
            model.observePosition(target)
        }
    }
    LaunchedEffect(restored, size, renderDocument, viewportInitialized) {
        if (!restored || !viewportInitialized || size.width == 0 || size.height == 0) return@LaunchedEffect
        var heightPage = -1
        var pageHeight = 0
        snapshotFlow {
            val window = renderDocument as? SinglePagePdfDocument
            val switching = (window != null) != singlePage ||
                (window != null && window.sourcePageIndex != singlePageIndex)
            if (fastScrolling || switching || loadedViewer == null || loadedViewer !== composeView.findPdfView(renderDocument) ||
                loadedViewer?.pdfDocument !== renderDocument) null
            else viewer.locationAtCenter(size).let {
                if (window != null) it.copy(pageIndex = window.sourcePageIndex) else it
            }
        }.distinctUntilChanged().collectLatest { location ->
            if (location == null) return@collectLatest
            currentLocation = location
            // Publish coordinates immediately so pause/back always sees the latest viewport.
            model.observePosition(location)
            if (heightPage != location.pageIndex) {
                pageHeight = try { withContext(Dispatchers.IO) { document.getPageInfo(location.pageIndex).height } }
                catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (_: Exception) { 0 }
                heightPage = location.pageIndex
            }
            val top = location.y - size.height / (2f * location.zoom)
            model.observePosition(location, if (pageHeight > 0) (top / pageHeight).coerceIn(0f, 0.999f) else 0f)
            delay(500)
            model.savePosition()
        }
    }
    DisposableEffect(active, ready, restored, viewportInitialized, rawSelection, drawerOpen, noteOpen, model) {
        model.setReadingActive(active && ready && restored && viewportInitialized && rawSelection == null && !drawerOpen && !noteOpen)
        onDispose { model.setReadingActive(false) }
    }
    LaunchedEffect(active, restored) {
        while (active && restored) { delay(15_000); model.flushTime() }
    }
    fun highlightArgb(color: QuoteColor) = if (color == QuoteColor.AMBER) PDF_YELLOW_HIGHLIGHT_ARGB else colors.quoteHighlight(color).toArgb()
    fun pageHighlights(visiblePages: IntRange, localPage: Boolean): List<Highlight> {
        fun PdfTextBounds.viewerRect() = toPdfRect().let {
            if (localPage) PdfRect(0, it.left, it.top, it.right, it.bottom) else it
        }
        val saved = book.quotes.flatMap { quote ->
            val color = highlightArgb(quote.color)
            val bounds = quote.pdfSelection.filter { it.pageIndex in visiblePages }
            PdfCapabilities.normalizeBounds(bounds, document.pageCount).map {
                Highlight(it.viewerRect(), color)
            }
        }
        val draft = noteDraft?.takeIf { it.quoteId == null && book.quotes.none { quote -> quote.id == it.saveId } }
            ?.let { note -> note.bounds.filter { it.pageIndex in visiblePages }.map {
                Highlight(it.viewerRect(), highlightArgb(note.color))
            } }.orEmpty()
        val found = visibleSearchMatches.flatMapIndexed { index, match -> match.bounds.filter { it.pageIndex in visiblePages }.map {
            Highlight(it.viewerRect(), (if (index == matchIndex) colors.selection else colors.quoteHighlight).toArgb())
        } }
        return saved + draft + found
    }
    LaunchedEffect(book.quotes, noteDraft?.bounds, noteDraft?.color, visibleSearchMatches, matchIndex, colors, ready, loadedViewer, renderDocument, viewer.firstVisiblePage, viewer.visiblePagesCount) {
        val native = loadedViewer ?: return@LaunchedEffect
        if (singlePage || !ready || !native.isAttachedToWindow || native.pdfDocument !== renderDocument) return@LaunchedEffect
        // Continuous mode limits overlays to the nearby source pages.
        native.setHighlights(pageHighlights((native.firstVisiblePage - 1).coerceAtLeast(0)..
            (native.firstVisiblePage + native.visiblePagesCount).coerceAtMost(document.pageCount - 1), false))
    }
    LaunchedEffect(incomingSinglePage, pagesGeneration, continuousGeneration, size) {
        val targetMode = incomingSinglePage ?: return@LaunchedEffect
        if (size.width == 0 || size.height == 0) return@LaunchedEffect
        if (targetMode) {
            val targetPage = incomingPageIndex
            val sheet = pageViewports.page(targetPage)
            withTimeoutOrNull(10_000) {
                while (!sheet.hasDisplayContent(size)) withFrameNanos { }
            }
            sheet.nativeView?.takeIf { it.isAttachedToWindow && it.pdfDocument === sheet.document }?.let { native ->
                native.setHighlights(pageHighlights(targetPage..targetPage, true))
            }
            sheet.ready = true
            sheet.initialized = true
            singlePageIndex = targetPage
            pendingLocation = null
            singlePage = true
            incomingSinglePage = null
            continuousGeneration++
            restored = true
            initialOpenComplete = true
        } else {
            val targetPage = continuousTarget?.pageIndex ?: singlePageIndex
            val readyNative = withTimeoutOrNull(10_000) {
                while (true) {
                    val native = continuousViewport.nativeView ?: composeView.findPdfView(document)
                    if (native != null && native.pdfDocument === document &&
                        native.width == size.width && native.height == size.height &&
                        targetPage >= native.firstVisiblePage &&
                        targetPage < native.firstVisiblePage + native.visiblePagesCount &&
                        (native.arePagesFullyRendered() || native.hasVisiblePageContent())
                    ) {
                        return@withTimeoutOrNull native
                    }
                    withFrameNanos { }
                }
                @Suppress("UNREACHABLE_CODE")
                null
            }
            readyNative?.let { native ->
                continuousViewport.nativeView = native
                continuousViewport.fallbackFitZoom = native.zoom
                val cachedInfo = (document as? PdfSharedCacheDocument)?.cachedPageInfo(targetPage)
                if (cachedInfo != null) continuousViewport.pageWidth = cachedInfo.width
                if (native.isAttachedToWindow) {
                    native.setHighlights(pageHighlights((native.firstVisiblePage - 1).coerceAtLeast(0)..
                        (native.firstVisiblePage + native.visiblePagesCount).coerceAtMost(document.pageCount - 1), false))
                }
            }
            continuousViewport.ready = true
            continuousViewport.initialized = true
            pendingLocation = null
            singlePage = false
            incomingSinglePage = null
            pagesGeneration++
            restored = true
            initialOpenComplete = true
        }
    }
    LaunchedEffect(search.query) { matchIndex = 0 }
    LaunchedEffect(search.query, search.matches.firstOrNull()) {
        if (!searchVisible) return@LaunchedEffect
        val first = search.matches.firstOrNull()?.bounds?.firstOrNull() ?: return@LaunchedEffect
        matchIndex = 0
        navigate(DocumentLocation.Pdf(first.pageIndex, (first.left + first.right) / 2, (first.top + first.bottom) / 2,
            currentLocation?.zoom ?: 1f))
    }
    val mainActivity = LocalActivity.current as? MainActivity
    val keysEnabled by rememberUpdatedState(app.volumeKeyPaging && interactionsEnabled && restored && (singlePage || (ready && viewportInitialized)) && rawSelection == null && !noteOpen)
    val currentTurnPage by rememberUpdatedState(::turnPage)
    DisposableEffect(mainActivity) {
        val handler: (Boolean) -> Boolean = handler@{ forward ->
            if (!keysEnabled) return@handler false
            currentTurnPage(if (forward) 1 else -1)
            true
        }
        mainActivity?.volumeKeyHandler = handler
        onDispose { if (mainActivity?.volumeKeyHandler == handler) mainActivity.volumeKeyHandler = null }
    }
    BackHandler(rawSelection != null) { viewer.clearCurrentSelection() }

    val controlsLabel = stringResource(R.string.pdf_show_controls)
    val previousLabel = stringResource(R.string.pdf_previous_page)
    val nextLabel = stringResource(R.string.pdf_next_page)
    val noteOpenLabel = stringResource(R.string.pdf_note_open, "%s")
    val pageFitsHorizontally by remember(viewer, pageWidth, size, fallbackFitZoom, loadedViewer) {
        derivedStateOf {
            // Subscribe to Compose zoom state so pinch-zoom invalidates this check immediately.
            val currentZoom = viewer.zoom
            val native = loadedViewer
            if (native != null && native.width > 0 && !native.canScrollHorizontallyInViewport) true
            else if (pageWidth > 0) currentZoom * pageWidth <= size.width * 1.05f
            else currentZoom <= fallbackFitZoom * 1.05f
        }
    }
    val pageScrollsVertically by remember(viewer, viewport.pageHeight, size, loadedViewer) {
        derivedStateOf {
            val currentZoom = viewer.zoom
            val native = loadedViewer
            if (native != null && native.height > 0) native.canScrollVerticallyInViewport
            else viewport.pageHeight > 0 && currentZoom * viewport.pageHeight > size.height * 1.02f
        }
    }
    DisposableEffect(loadedViewer, draggingPage, pager.currentPage, singlePageIndex, pageViewports, singlePage) {
        val views = buildSet {
            loadedViewer?.let(::add)
            if (singlePage) {
                pageViewports.composedPage(pager.currentPage)?.nativeView?.let(::add)
                pageViewports.composedPage(singlePageIndex)?.nativeView?.let(::add)
            }
        }
        views.forEach { it.isExternalPageDragActive = draggingPage }
        onDispose { views.forEach { it.isExternalPageDragActive = false } }
    }
    var pressedNoteId by remember { mutableStateOf<String?>(null) }
    var lastLinkOpenUptime by remember { mutableLongStateOf(0L) }
    val chromeVisible = (chrome || searchVisible) && rawSelection == null
    val chromeMotion = remember { PdfChromeMotion(chromeVisible) }
    val backdrop = rememberPdfChromeBackdrop(
        appearance = app.pdfToolbarAppearance,
        // Keep the PDF source while the panels are still drawing their exit animation.
        enabled = (chromeVisible || chromeMotion.mounted) && !fastScrolling,
    )
    fun noteAtScreen(screenOffset: Offset): Quote? {
        val native = currentViewport.nativeView ?: return null
        if (!interactionsEnabled || drawerOpen || !restored) return null
        val origin = IntArray(2)
        native.getLocationOnScreen(origin)
        val point = currentViewport.viewer.visibleOffsetToPdfPoint(
            screenOffset - Offset(origin[0].toFloat(), origin[1].toFloat())) ?: return null
        return pdfNoteAt(book.quotes, if (singlePage) singlePageIndex else point.pageNum, point.x, point.y)
    }
    Box(Modifier.fillMaxSize().background(background).belowCameraBand(cameraBand)) {
        val viewerModifier = Modifier.fillMaxSize().then(contentMotion)
            .pdfChromeSource(backdrop, background)
            .semantics { customActions = buildList {
                add(CustomAccessibilityAction(controlsLabel) { if (!chrome) currentToggle(); true })
                if (singlePage && page > 0) add(CustomAccessibilityAction(previousLabel) { turnPage(-1); true })
                if (singlePage && page < document.pageCount - 1) add(CustomAccessibilityAction(nextLabel) { turnPage(1); true })
                book.quotes.filter { !it.note.isNullOrBlank() && it.pdfSelection.any { bound -> bound.pageIndex == page } }
                    .forEach { quote ->
                        add(CustomAccessibilityAction(noteOpenLabel.replace("%s", quote.text.take(80))) {
                            viewedNoteId = quote.id
                            true
                        })
                    }
            } }
            .pdfSinglePageDrag(
                pager = pager,
                canScrollVertically = pageScrollsVertically,
                enabled = singlePage && interactionsEnabled && restored && !drawerOpen && !noteOpen &&
                    rawSelection == null && (!viewportInitialized || pageFitsHorizontally),
                onGrab = {
                    val activeTarget = settlingTarget
                    settlingTarget = null
                    pageTurnJob?.cancel()
                    activeTarget
                },
                onDragging = { draggingPage = it },
                onRelease = ::goToPage,
            )
            .pdfChromeTapObserver(
                selectionActive = rawSelection != null || draggingPage || noteOpen,
                onPointerDown = { pointerDown = it },
                onPress = { pressedNoteId = noteAtScreen(it)?.id },
                onTap = { screenOffset ->
                    val note = noteAtScreen(screenOffset)
                    if (note != null) {
                        viewedNoteId = note.id
                        true
                    } else if (
                        singlePage && !chrome && !searchVisible && !drawerOpen && !noteOpen &&
                        interactionsEnabled && restored && (!viewportInitialized || pageFitsHorizontally) && size.width > 0 &&
                        android.os.SystemClock.uptimeMillis() - lastLinkOpenUptime > 350L
                    ) {
                        val native = currentViewport.nativeView
                        val origin = IntArray(2)
                        native?.getLocationOnScreen(origin)
                        val localX = screenOffset.x - origin[0]
                        when {
                            localX < size.width * 0.22f -> {
                                if (singlePageIndex > 0) turnPage(-1)
                                true
                            }
                            localX > size.width * 0.78f -> {
                                if (singlePageIndex < document.pageCount - 1) turnPage(1)
                                true
                            }
                            else -> false
                        }
                    } else {
                        false
                    }
                },
                onToggle = toggleChrome,
            )
        fun openLink(uri: android.net.Uri, pageDocument: PdfDocument): Boolean {
            // Native link recognition and our tap observer can confirm the same press in either
            // order. A note on linked text must open its note sheet without also leaving the page.
            pressedNoteId?.let { viewedNoteId = it; pressedNoteId = null; return true }
            lastLinkOpenUptime = android.os.SystemClock.uptimeMillis()
            val destination = (pageDocument as? SinglePagePdfDocument)?.resolveInternalLink(uri)
            return if (destination != null) {
                scope.launch { navigate(DocumentLocation.Pdf(destination.pageNumber, destination.xCoordinate,
                    destination.yCoordinate, destination.zoom.takeIf { it > 0f } ?: viewer.zoom)) }
                true
            } else uri.scheme?.lowercase() !in setOf("http", "https", "mailto", "tel")
        }
        @Composable
        fun PagesLayer(isIncoming: Boolean, layerModifier: Modifier) {
            // Defer offscreen neighbor sheets while opening or switching so the target page
            // renders with zero contention, then mount the full prefetch window immediately.
            val prefetchCount = if (!isIncoming && initialOpenComplete && incomingSinglePage == null) PdfPrefetchPages else 0
            // PDF page order is physical and does not reverse with the UI language.
            CompositionLocalProvider(LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                HorizontalPager(
                    state = pager, beyondViewportPageCount = prefetchCount, userScrollEnabled = false,
                    modifier = layerModifier,
                    key = { it },
                ) { index ->
                    // Compose may prefetch beyond the requested window. Keep that extra
                    // composition lightweight instead of opening another native renderer.
                    val inWindow = kotlin.math.abs(index - pager.currentPage) <= prefetchCount ||
                        kotlin.math.abs(index - singlePageIndex) <= prefetchCount
                    if (!inWindow) {
                        Spacer(Modifier.fillMaxSize())
                        return@HorizontalPager
                    }
                    key(pageViewports, index) {
                        val sheet = pageViewports.page(index)
                        DisposableEffect(sheet) {
                            pageViewports.retain(index, sheet)
                            onDispose { pageViewports.release(index, sheet) }
                        }
                        LaunchedEffect(sheet, sheet.initialized, sheet.nativeView, book.quotes, noteDraft?.bounds, noteDraft?.color, visibleSearchMatches, matchIndex, colors) {
                            val native = sheet.nativeView
                            if (sheet.initialized && native?.isAttachedToWindow == true && native.pdfDocument === sheet.document) {
                                native.setHighlights(pageHighlights(index..index, true))
                            }
                        }
                        PdfPageViewer(sheet, colors, size, Modifier.fillMaxSize(), pageColorStyle, app.pdfSidewaysLock) { openLink(it, sheet.document) }
                    }
                }
            }
        }
        @Composable
        fun ContinuousLayer(layerModifier: Modifier) {
            key(document, continuousGeneration) {
                PdfPageViewer(continuousViewport, colors, size, layerModifier, pageColorStyle, app.pdfSidewaysLock) {
                    openLink(it, document)
                }
            }
        }
        if (!retrying) {
            // Fixed composition slots keep the incoming viewer instance alive across the swap
            // (zero View recreation or re-render), while zIndex(-1f) keeps it hidden behind the
            // active viewer until it has drawn from the shared bitmap cache.
            val activeModifier = (if (incomingSinglePage != null) Modifier.background(background) else Modifier)
                .then(viewerModifier)
                .onSizeChanged { size = it }
            if (mountPages) {
                PagesLayer(
                    isIncoming = !singlePage,
                    layerModifier = (if (singlePage) activeModifier else Modifier.fillMaxSize())
                        .zIndex(if (singlePage) 0f else -1f),
                )
            }
            if (mountContinuous) {
                ContinuousLayer(
                    layerModifier = (if (!singlePage) activeModifier else Modifier.fillMaxSize())
                        .zIndex(if (!singlePage) 0f else -1f),
                )
            }
        }
        if (!initialOpenComplete && (!restored || ((!ready || !viewportInitialized) && (!singlePage || openingSlow)))) Box(
            Modifier.fillMaxSize().background(background).pointerInput(Unit) {
                // Do not let a hidden native viewer move away from a pending restore.
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            }, contentAlignment = Alignment.Center,
        ) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (rememberDelayedReaderLoading(true, ReaderHeavyLoadMillis)) LoadingIndicator()
                if (openingSlow) {
                    Text(stringResource(R.string.pdf_opening_slow), Modifier.padding(vertical = 16.dp))
                    Row {
                        TextButton(onClick = { retrying = true }) { Text(stringResource(R.string.reading_log_reader_retry)) }
                        TextButton(onClick = onBack) { Text(stringResource(R.string.reader_back)) }
                    }
                }
            }
        }
        fun moveMatch(delta: Int) {
            if (search.matches.isEmpty()) return
            matchIndex = Math.floorMod(matchIndex + delta, search.matches.size)
            val match = search.matches[matchIndex]
            val rect = match.bounds.firstOrNull() ?: return
            focus.clearFocus()
            keyboard?.hide()
            scope.launch { navigate(DocumentLocation.Pdf(match.page, (rect.left + rect.right) / 2,
                (rect.top + rect.bottom) / 2, currentLocation?.zoom ?: 1f)) }
        }

        val systemBarsVisible = chrome || drawerOpen || panel != 0 || searchVisible || noteOpen
        val scrollable = loadedViewer?.takeUnless { singlePage }
        // The path of the scroll handle ends above the bottom bar even while the bar is away. It would otherwise grow
        // when the handle is let go, and the handle would slide down from under the finger.
        val restingBottom = with(LocalDensity.current) { (pdfClosedBarHeight(app.showCollapsedReaderHandle) + 4.dp).roundToPx() }
        DisposableEffect(scrollable, restingBottom) {
            scrollable?.setFastScrollTrackInsets(0, restingBottom)
            onDispose { scrollable?.setFastScrollTrackInsets(0, 0) }
        }
        PdfChromeOverlay(
            visible = chromeVisible,
            motion = chromeMotion,
            systemBarsVisible = systemBarsVisible,
            keepMounted = fastScrolling,
        ) { progress ->
            var headerHeight by remember { mutableIntStateOf(0) }
            var footerHeight by remember { mutableIntStateOf(0) }
            val density = LocalDensity.current
            val clearance = with(density) { 4.dp.roundToPx() }
            scrollable?.let { native ->
                DisposableEffect(native, restingBottom) {
                    onDispose { native.setFastScrollTrackInsets(0, restingBottom) }
                }
                LaunchedEffect(native, clearance, restingBottom, searchVisible, drawerOpen, app.showPdfTopBar) {
                    snapshotFlow {
                        val shown = progress.value
                        val headerShown = if (fastScrolling) 0f else shown
                        val top = if (app.showPdfTopBar) {
                            (headerHeight * headerShown).roundToInt().coerceAtLeast(0)
                        } else 0
                        // Only an open panel or the search take more. The offer to finish the book is in the middle.
                        val bottom = if (fastScrolling || !(searchVisible || drawerOpen)) 0
                            else (footerHeight * shown).roundToInt() + clearance
                        (if (top > 0) top + clearance else 0) to maxOf(bottom, restingBottom)
                    }.collect { (top, bottom) -> native.setFastScrollTrackInsets(top, bottom) }
                }
            }
            Box(
                Modifier.align(Alignment.TopCenter)
                    .onSizeChanged { headerHeight = it.height }
                    .graphicsLayer {
                        val shown = if (fastScrolling) 0f else progress.value
                        translationY = -this.size.height * (1f - shown)
                        alpha = if (fastScrolling) 0f else 1f
                    },
            ) {
                val bookmarked = book.bookmarks.any {
                    (it.documentLocation as? DocumentLocation.Pdf)?.pageIndex == page && !it.orphaned
                }
                PdfBookHeader(
                    title = book.title,
                    author = book.author,
                    colors = colors,
                    appearance = app.pdfToolbarAppearance,
                    backdrop = backdrop,
                    bookmarked = bookmarked,
                    onBack = onBack,
                    onBookmark = model::toggleBookmark,
                    visible = app.showPdfTopBar,
                )
            }
            Box(Modifier.align(Alignment.BottomCenter)
                .onSizeChanged { footerHeight = it.height }
                .graphicsLayer {
                    val shown = if (fastScrolling) 1f else progress.value
                    translationY = this.size.height * (1f - shown)
                }) {
                PdfBottomBar(
                    colors = colors,
                    appearance = app.pdfToolbarAppearance,
                    backdrop = backdrop,
                    scrubbing = fastScrolling,
                    page = fastScrollTargetPage ?: page,
                    pageCount = document.pageCount,
                    showCollapsedHandle = app.showCollapsedReaderHandle,
                    expandOnSwipe = app.expandReaderPanelsOnSwipe,
                    offer = when {
                        earlierReading != null -> earlierReadingLabel(checkNotNull(earlierReading))
                        book.status == ReadingStatus.READING && !book.hasFinishedReading && (if (singlePage) page == document.pageCount - 1 else
                            viewer.firstVisiblePage + viewer.visiblePagesCount >= document.pageCount) -> stringResource(R.string.pdf_finish_reading)
                        else -> null
                    },
                    onOffer = {
                        when {
                            earlierReading == null -> model.finishReading()
                            readAnew -> model.countReading()
                            else -> model.beginReadingAgain()
                        }
                    },
                    onPageIndicator = {
                        searchMode = PdfSearchMode.PAGE
                        viewer.clearCurrentSelection()
                        setSearchVisible(true)
                    },
                    onSearch = {
                        searchMode = PdfSearchMode.TEXT
                        viewer.clearCurrentSelection()
                        setSearchVisible(true)
                    },
                    onPanelOpenChange = onDrawerOpenChange,
                    panelFraction = panelFraction,
                    viewportBelowNoticePx = size.height.takeIf { (hasUpdateNotice || cameraBand.top > 0) && it > 0 },
                    topBarHeightPx = headerHeight,
                    closeRequest = closeDrawerRequest,
                    searchVisible = searchVisible,
                    searchContent = { panelColors ->
                        PdfSearchContent(
                            colors = panelColors,
                            active = searchVisible,
                            mode = searchMode,
                            onModeChange = { searchMode = it },
                            query = query,
                            onQueryChange = model::setSearchInput,
                            textStatus = when {
                                !textAvailable -> stringResource(R.string.pdf_text_unavailable)
                                search.error -> stringResource(R.string.pdf_search_error)
                                search.searching -> stringResource(R.string.pdf_searching, search.matches.size)
                                search.matches.isEmpty() -> stringResource(R.string.pdf_search_empty)
                                else -> stringResource(R.string.pdf_search_count, (matchIndex + 1).coerceAtMost(search.matches.size), search.matches.size) + if (search.limited) "+" else ""
                            },
                            hasMatches = search.matches.isNotEmpty(),
                            onPrevious = { moveMatch(-1) },
                            onNext = { moveMatch(1) },
                            currentPage = page,
                            pageCount = document.pageCount,
                            onGoToPage = { target ->
                                scope.launch {
                                    goToPage(target)
                                }
                            },
                            onClose = ::closeSearch,
                        )
                    },
                ) { currentPanel, panelColors ->
                    when (currentPanel) {
                        PdfBarPanel.CONTENTS -> PdfContentsPanel(
                            bookId = book.id,
                            pageCount = document.pageCount,
                            currentPage = page,
                            colors = panelColors,
                            onPageNavigate = { target -> goToPage(target) },
                            outlineState = outline,
                            onLoadOutline = model::loadOutline,
                            onRetryOutline = model::retryOutline,
                        )
                        PdfBarPanel.SAVED -> PdfSavedPanel(
                            book = book,
                            pageCount = document.pageCount,
                            currentPage = page,
                            colors = panelColors,
                            onNavigate = { target ->
                                closeDrawerRequest++
                                scope.launch { navigate(target) }
                            },
                            onBookmark = model::toggleBookmark,
                            onRemoveBookmark = { bookmark ->
                                model.removeBookmark(bookmark.id)
                                scope.launch {
                                    snackbar.currentSnackbarData?.dismiss()
                                    if (snackbar.showMessage(bookmarkDeleted, MessageTone.REMOVED, undo)) model.restoreBookmark(bookmark)
                                }
                            },
                            onRemoveQuote = model::removeQuote,
                            onCopy = copy,
                            onQuoteNote = { noteDraft = QuoteNoteDraft.of(it) },
                            onQuoteColor = model::setQuoteColor,
                            quotesNewestFirst = app.readerQuotesNewestFirst,
                            onQuotesNewestFirst = { newest -> model.updateAppSettings { it.copy(readerQuotesNewestFirst = newest) } },
                            bookmarksNewestFirst = app.readerBookmarksNewestFirst,
                            onBookmarksNewestFirst = { newest -> model.updateAppSettings { it.copy(readerBookmarksNewestFirst = newest) } },
                        )
                        PdfBarPanel.SETTINGS -> PdfReaderSettings(
                            colors = panelColors,
                            appSettings = app,
                            settings = readerSettings,
                            onUpdateSettings = model::updateSettings,
                            onUpdateAppSettings = model::updateAppSettings,
                            brightness = brightness,
                            onBrightness = changeBrightness,
                            onBookInfo = { setPanel(3) },
                        )
                    }
                }
            }

        }
        key(viewer) {
            PdfSelectionToolbar(
                selection = selection,
                visible = !pointerDown && viewer.gestureState == PdfViewerState.GESTURE_STATE_IDLE && !searchVisible && panel == 0 && !noteOpen,
                viewer = viewer, viewport = size, colors = colors, quotes = book.quotes,
                onRemoveQuotes = model::removeQuotes, onQuote = model::addQuote, onRecolor = model::setQuoteColor,
                onNote = { noteDraft = it },
                copy = { model.noticeUse(TraceKind.COPY); copy(it) },
                translate = { model.noticeUse(TraceKind.TRANSLATE); translate(it) },
                define = { model.noticeUse(TraceKind.DEFINE); define(it) },
                externalSearch = { model.noticeUse(TraceKind.WEB); externalSearch(it) },
                sourcePageIndex = singlePageIndex.takeIf { singlePage },
            )
        }
    }
    QuoteNoteEditor(noteDraft, saving = pendingNoteId != null, onDraftChange = { noteDraft = it }, onSave = { saved ->
        val note = saved.note
        pendingNoteText = note
        val existing = saved.quoteId?.let { id -> book.quotes.firstOrNull { it.id == id } }
        if (existing != null) {
            if (existing.note.orEmpty() == note) noteDraft = null else {
                pendingNoteId = existing.id
                model.saveNote(existing.copy(note = note))
            }
        } else pendingNoteId = model.addNote(saved.text, saved.bounds, saved.color, note, id = saved.saveId)
    }, onDismiss = { noteDraft = null; pendingNoteId = null; pendingNoteText = null })
    book.quotes.firstOrNull { it.id == viewedNoteId && !it.note.isNullOrBlank() }?.let { quote ->
        QuoteNoteViewer(quote, onEdit = {
            viewedNoteId = null
            noteDraft = QuoteNoteDraft.of(quote)
        }, onDismiss = { viewedNoteId = null })
    }
}

@Composable
private fun PdfPasswordPrompt(textAvailable: Boolean, onBack: () -> Unit, onUnlock: (String?) -> Unit) {
    var password by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().imePadding().padding(24.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.pdf_password_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(if (textAvailable) R.string.pdf_password_message else R.string.pdf_password_unsupported), Modifier.padding(vertical = 12.dp))
        if (textAvailable) {
            OutlinedTextField(password, { password = it }, singleLine = true,
                label = { Text(stringResource(R.string.pdf_password_label)) },
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            TextButton(onClick = { val submitted = password; password = ""; onUnlock(submitted) }) { Text(stringResource(R.string.pdf_unlock)) }
        }
        TextButton(onClick = onBack) { Text(stringResource(R.string.reader_back)) }
    }
}

private fun PdfTextBounds.toPdfRect() = PdfRect(pageIndex, left, top, right, bottom)

