package com.example.frogreader.ui.reader

import com.example.frogreader.ui.components.FrogSnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import com.example.frogreader.ui.translation.rememberExternalTextAction
import com.example.frogreader.data.translation.ExternalTextAction
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.magnifier
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ManageSearch
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.IntState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.zIndex
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Velocity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.example.frogreader.MainActivity
import com.example.frogreader.R
import com.example.frogreader.ui.theme.appColorSchemeFor
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.parser.EpubSourceDestination
import com.example.frogreader.data.PageTurnAnimation
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.EXTERNAL_LINK_TAG
import com.example.frogreader.data.model.FOOTNOTE_TAG
import com.example.frogreader.data.model.LINK_TAG
import com.example.frogreader.data.model.LinkedDocumentTarget
import com.example.frogreader.data.model.MARKDOWN_ABBR_TAG
import com.example.frogreader.data.model.MARKDOWN_SYNTAX_TAG
import com.example.frogreader.data.model.MARKDOWN_TAG_PILL_TAG
import com.example.frogreader.data.model.MARKDOWN_UNRESOLVED_LINK_TAG
import com.example.frogreader.data.model.MarkdownBoxKind
import com.example.frogreader.data.model.MarkdownBoxMeta
import com.example.frogreader.data.model.MarkdownPropertyEntry
import com.example.frogreader.data.model.NoteDocument
import com.example.frogreader.data.model.PageProgression
import com.example.frogreader.data.model.ParagraphStyle
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.data.model.ReaderChromeStyle
import com.example.frogreader.ui.reader.selection.BookSelection
import com.example.frogreader.ui.reader.selection.BookAnchor
import com.example.frogreader.ui.reader.selection.ReaderHighlights
import com.example.frogreader.ui.reader.selection.QuoteHighlight
import com.example.frogreader.ui.reader.selection.quoteHighlights
import com.example.frogreader.ui.reader.selection.SelectionAutoAdvance
import com.example.frogreader.ui.reader.selection.SelectionAutoAdvanceEffect
import com.example.frogreader.ui.reader.selection.SelectionController
import com.example.frogreader.ui.reader.selection.SelectionHandles
import com.example.frogreader.ui.reader.selection.SelectionText
import com.example.frogreader.ui.reader.selection.bookSelectionGestures
import com.example.frogreader.ui.reader.selection.range
import com.example.frogreader.ui.reader.selection.readerHighlights
import com.example.frogreader.ui.reader.selection.rememberReaderHighlights
import com.example.frogreader.ui.reader.selection.rememberTextFragment
import com.example.frogreader.data.effectiveTheme
import com.example.frogreader.ui.theme.canonicalMarkdownCalloutType
import com.example.frogreader.ui.theme.isDark
import com.example.frogreader.ui.theme.floatingSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import java.io.File
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReaderScreen(
    bookId: String,
    onBack: () -> Unit,
    onExitToLibrary: () -> Unit = onBack,
    initialQuoteId: String? = null,
    initialBookmarkId: String? = null,
    contentMotion: Modifier = Modifier,
    updateNotice: ReaderUpdateNotice? = null,
) {
    val readerApp = LocalContext.current.applicationContext as com.example.frogreader.FrogReaderApp
    if (readerApp.bookRepository.bookById(bookId)?.format == com.example.frogreader.data.model.BookFormat.PDF) {
        com.example.frogreader.ui.reader.pdf.PdfReaderScreen(
            bookId, initialQuoteId, initialBookmarkId, onBack, onExitToLibrary, contentMotion, updateNotice,
        )
        return
    }
    val viewModel: ReaderViewModel =
        viewModel(key = "reader-$bookId", factory = ReaderViewModel.factory(bookId))
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
    val offerReread by viewModel.offerReread.collectAsStateWithLifecycle()
    val completionVisible by viewModel.completionVisible.collectAsStateWithLifecycle()
    val readingGeneration by viewModel.readingGeneration.collectAsStateWithLifecycle()
    val restartingReading by viewModel.restartingReading.collectAsStateWithLifecycle()
    val resumingReading by viewModel.resumingReading.collectAsStateWithLifecycle()
    val rereadError by viewModel.rereadError.collectAsStateWithLifecycle()
    val readingSaveError by viewModel.readingSaveError.collectAsStateWithLifecycle()
    var rereadChoiceHandled by rememberSaveable(bookId) { mutableStateOf(false) }
    LaunchedEffect(initialQuoteId, initialBookmarkId, offerReread, rereadChoiceHandled) {
        if (initialQuoteId != null || initialBookmarkId != null || rereadChoiceHandled) viewModel.keepPreviousReading()
    }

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
    SystemBarsEffect(readerTheme, chromeVisible || completionVisible)
    val opening = rememberReaderOpeningMotion(bookId)

    val notice = updateNotice.takeIf { state is ReaderState.Ready }
    val chromeScheme = appColorSchemeFor(readerTheme, readerAppSettings.dynamicColor)
    val colors = remember(readerTheme, chromeScheme) { readerColors(readerTheme, chromeScheme) }
    ReaderUpdateLayout(notice, colors, readerAppSettings.readerChromeStyle) {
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

            is ReaderState.Ready -> key(readingGeneration) {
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
                    onBack = onBack,
                    onExitToLibrary = onExitToLibrary,
                    opening = opening,
                    contentMotion = contentMotion,
                    // ReaderUpdateLayout is an overlay and never shrinks the reader viewport.
                    hasUpdateNotice = false,
                )
            }
        }
        if (state != ReaderState.Error) {
            // One loader stays composed through parsing, pagination and the entrance.
            if (state == ReaderState.Loading && opening.finished) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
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
        ReaderRereadDialog(
            visible = offerReread && !rereadChoiceHandled && opening.finished &&
                initialQuoteId == null && initialBookmarkId == null,
            book = ready.book,
            cover = viewModel.coverFileFor(ready.book),
            busy = restartingReading,
            resuming = resumingReading,
            error = rereadError,
            onBrowse = {
                if (viewModel.keepPreviousReading()) {
                    rereadChoiceHandled = true
                }
            },
            onReadAgain = viewModel::beginReadingAgain,
            onResume = viewModel::resumeReading,
        )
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

private data class VisibleNote(
    val key: String,
    val document: NoteDocument,
    val itemIndex: Int = 0,
    val scrollOffset: Int = 0,
    /** Main/linked surface that remains underneath this transient sheet. */
    val underlay: ReaderReturnLocation,
    val contextualReturn: Boolean = false,
)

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
    onBack: () -> Unit,
    onExitToLibrary: () -> Unit,
    opening: ReaderOpeningMotion,
    contentMotion: Modifier,
    hasUpdateNotice: Boolean,
) {
    val haptics = LocalHapticFeedback.current
    val clipboard = LocalClipboard.current
    val clipboardScope = rememberCoroutineScope()
    val resources = LocalResources.current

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
    val latestReadingMode by rememberUpdatedState(settings.readingMode)
    var initialQuoteOrBookmarkConsumed by rememberSaveable(ready.book.id, initialQuoteId, initialBookmarkId) {
        mutableStateOf(false)
    }
    fun consumePositionSeek(consumed: ReaderReturnLocation.Main) {
        // A completed animation must not clear a newer tap awaiting its frame.
        if (seekPosition != consumed) return
        if (chapterSeek && latestReadingMode == ReadingMode.PAGES) {
            displayedIndex.intValue = consumed.flatItemIndex
        }
        seekPosition = null
        chapterSeek = false
        initialQuoteOrBookmarkConsumed = true
    }
    fun interruptChapterSeek(
        interrupted: ReaderReturnLocation.Main,
        layoutChanged: Boolean,
    ) {
        if (seekPosition != interrupted || !chapterSeek) return
        // Layout/mode rebuilds must retry the anchor in the new reader. A
        // gesture interrupting the same reader instead takes over immediately.
        if (layoutChanged || latestReadingMode != ReadingMode.PAGES) return
        seekPosition = null
        chapterSeek = false
    }

    // Parsing finishes before pagination and saved-anchor restoration. The
    // screen's persistent loader waits for both before handing over to text.
    var readingSurfaceReady by remember(ready.book.id) { mutableStateOf(false) }
    val openingPositionReady = readingSurfaceReady &&
        (initialQuoteId == null && initialBookmarkId == null || initialQuoteOrBookmarkConsumed) &&
        seekTarget == null && seekFraction == null && seekPosition == null
    val canPrepareBook = openingPositionReady || (readingSurfaceReady && ready.epubOpening != null)
    LaunchedEffect(canPrepareBook) {
        if (canPrepareBook) viewModel.recordOpeningSurfaceReady()
    }
    LaunchedEffect(openingPositionReady) {
        if (openingPositionReady) opening.onContentReady()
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
    // Keep the rendered page and its source position together during a turn.
    val livePagedProgress = remember(ready.sourceGeneration) { mutableStateOf<ReaderPagedProgress?>(null) }
    val liveScrollPosition = remember(ready.sourceGeneration) { mutableStateOf<Float?>(null) }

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

    // Volume-key page turning: the activity forwards key presses into this
    // flow. A flow (not a state read by a LaunchedEffect key) so consuming an
    // event never restarts the effect and cancels the scroll it just started.
    val turnEvents = remember { MutableSharedFlow<Boolean>(extraBufferCapacity = 4) }
    val mainActivity = activity as? MainActivity
    DisposableEffect(mainActivity) {
        val handler: (Boolean) -> Boolean = handler@{ forward ->
            if (!viewModel.appSettings.value.volumeKeyPaging) return@handler false
            if (viewModel.completionVisible.value) return@handler false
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
    val offerReread by viewModel.offerReread.collectAsStateWithLifecycle()
    val readingSaveError by viewModel.readingSaveError.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var seekCompletion by remember(ready.sourceGeneration) { mutableStateOf(false) }
    val reviewKeyboardVisible = completionVisible && WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var topChromeHeight by remember { mutableIntStateOf(0) }
    val completionPadding = WindowInsets.systemBarsIgnoringVisibility.only(
        WindowInsetsSides.Horizontal + WindowInsetsSides.Top,
    ).asPaddingValues()
    val reviewKeyboard = LocalSoftwareKeyboardController.current
    val reviewFocus = LocalFocusManager.current
    fun saveReviewAndExit() {
        reviewFocus.clearFocus()
        reviewKeyboard?.hide()
        viewModel.saveCompletionReview(onExitToLibrary)
    }
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    resumed = true
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    resumed = false
                    viewModel.setReadingActive(false)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setReadingActive(false)
        }
    }
    val panelClosed by remember(panelFraction) { derivedStateOf { panelFraction.floatValue <= 0.01f } }
    val readingActive = opening.finished && resumed && !completionVisible && !offerReread && !seekCompletion && !readingSaveError &&
        !searchVisible && noteToShow == null && panelClosed
    LaunchedEffect(readingActive) { viewModel.setReadingActive(readingActive) }
    fun openReview() {
        selection.clear()
        seekTarget = null
        seekFraction = null
        seekPosition = null
        chapterSeek = false
        seekCompletion = true
        viewModel.setReadingActive(false)
    }
    var wasCompletionVisible by remember { mutableStateOf(false) }
    LaunchedEffect(completionVisible) {
        if (completionVisible) {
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
    val returnTimeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        originalTimeoutMillis = ReaderNavigationSession.DEFAULT_TIMEOUT_MILLIS,
        containsIcons = true,
        containsText = true,
        containsControls = true,
    ) ?: ReaderNavigationSession.DEFAULT_TIMEOUT_MILLIS
    LaunchedEffect(returnTimeout) { viewModel.setReturnTimeoutMillis(returnTimeout) }
    val navigationBackAvailable = navigationReturnLocation != null
    val snackbar = remember { SnackbarHostState() }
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
    val openingSourceSeekPending by viewModel.epubOpeningSeekPending.collectAsStateWithLifecycle()
    val waitingForDestination = openingSourceSeekPending || pendingAuxiliaryLocation != null || when (settings.readingMode) {
        ReadingMode.SCROLL -> (!ready.globalCoordinatesReady && (seekFraction != null || seekCompletion)) ||
            seekTarget?.let { ready.items.getOrNull(it)?.isLoading != false } == true ||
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
            page?.plus(1)
        }
    } else null
    val currentReturnLabel = returnPageNumber?.let { stringResource(R.string.reader_return_page, it) }
        ?: stringResource(R.string.reader_return)
    // The final pop clears the destination before AnimatedVisibility finishes
    // its exit. Keep the last real label until that button leaves the screen.
    var returnLabel by remember { mutableStateOf(currentReturnLabel) }
    if (navigationBackAvailable) returnLabel = currentReturnLabel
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
                seekPosition = surface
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

    fun navigateWithHistory(target: ReaderReturnLocation) {
        val origin = currentReturnLocation()
        if (origin == target) {
            if (seekPosition != null) restoreReturnLocation(target)
            return
        }
        viewModel.rememberNavigationOrigin(
            origin, expires = origin is ReaderReturnLocation.Main && target is ReaderReturnLocation.Main,
        )
        restoreReturnLocation(target)
        if (target is ReaderReturnLocation.Main) onShowChrome()
    }

    fun navigateBackInBook() {
        val target = viewModel.takeNavigationOrigin() ?: return
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        restoreReturnLocation(target)
        if (target is ReaderReturnLocation.Main) onShowChrome()
    }

    LaunchedEffect(ready.auxiliaryContentReady, pendingAuxiliaryLocation) {
        if (ready.auxiliaryContentReady) pendingAuxiliaryLocation?.let(::restoreReturnLocation)
    }

    LaunchedEffect(ready.book.id, initialQuoteId, initialBookmarkId, ready.globalCoordinatesReady) {
        if (!ready.globalCoordinatesReady) return@LaunchedEffect
        if (!initialQuoteOrBookmarkConsumed && (initialQuoteId != null || initialBookmarkId != null)) {
            val target = quoteOrBookmarkTarget(liveBook ?: ready.book, initialQuoteId, initialBookmarkId, ready.items.size)
            if (target == null) {
                initialQuoteOrBookmarkConsumed = true
                snackbar.showSnackbar(resources.getString(R.string.quotes_bookmarks_target_unavailable), duration = SnackbarDuration.Long)
            } else {
                val origin = currentReturnLocation()
                if (origin != target) viewModel.rememberNavigationOrigin(origin, expires = true)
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
    val quoteRanges = remember(liveBook) {
        quoteHighlights(liveBook?.quotes.orEmpty())
    }
    // RenderPart keeps one stable handler for the current immutable item stream,
    // but every action must call the latest composition. In particular the
    // reading mode and safe-top reference can change without rebuilding Ready;
    // retaining the original lambdas made Back capture a page/scroll origin
    // using stale coordinates after such a change.
    val latestOnNote = rememberUpdatedState<(String, NoteDocument) -> Unit> { key, note ->
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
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
        navigateWithHistory(ReaderReturnLocation.Main(itemIndex))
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
        }
    }
    val latestOnMarkdownAbbr = rememberUpdatedState<(String) -> Unit> { expansion ->
        val trimmed = expansion.trim()
        if (trimmed.isNotEmpty()) {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            clipboardScope.launch {
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showSnackbar(trimmed, duration = SnackbarDuration.Short)
            }
        }
    }
    val latestOnMarkdownUnresolvedLink = rememberUpdatedState<(String) -> Unit> { target ->
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        val trimmed = target.trim()
        val message = if (trimmed.isNotEmpty()) {
            "Linked note not included: $trimmed"
        } else {
            "Linked note is not included in this file"
        }
        clipboardScope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message, duration = SnackbarDuration.Short)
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

    // Local fallback collapsible fold state until Stage 2 integration wires
    // ReaderViewModel.toggledCollapsibleIds and viewModel.toggleMarkdownCollapsible.
    var localToggledCollapsibleIds by rememberSaveable(
        ready.book.id,
        stateSaver = listSaver(
            save = { it.toList() },
            restore = { it.toSet() },
        ),
    ) {
        mutableStateOf(emptySet<String>())
    }
    val toggledCollapsibleIds: Set<String> = localToggledCollapsibleIds
    val onToggleCollapsible: (boxId: String, anchorItemIndex: Int) -> Unit = { boxId, _ ->
        localToggledCollapsibleIds = if (boxId in localToggledCollapsibleIds) {
            localToggledCollapsibleIds - boxId
        } else {
            localToggledCollapsibleIds + boxId
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // Navigation fades the full page; only its foreground shrinks.
            // Keeping paper outside the scale avoids a detached rectangular sheet.
            .background(colors.background)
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
                    livePosition = liveScrollPosition,
                    seekTarget = seekTarget,
                    onSeekConsumed = { seekTarget = null },
                    seekFraction = seekFraction,
                    onSeekFractionConsumed = { seekFraction = null },
                    seekPosition = seekPosition,
                    onSeekPositionConsumed = ::consumePositionSeek,
                    onToggleChrome = {
                        onToggleChrome()
                        searchHighlight = null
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
                    completionPadding = completionPadding,
                    onSaveReview = ::saveReviewAndExit,
                    onExitReview = ::saveReviewAndExit,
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
                    livePagedProgress = livePagedProgress,
                    seekTarget = seekTarget,
                    onSeekConsumed = { seekTarget = null },
                    seekFraction = seekFraction,
                    onSeekFractionConsumed = { seekFraction = null },
                    seekPosition = seekPosition,
                    animateSeekPosition = chapterSeek,
                    onSeekPositionConsumed = ::consumePositionSeek,
                    onChapterSeekInterrupted = ::interruptChapterSeek,
                    onToggleChrome = {
                        onToggleChrome()
                        searchHighlight = null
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
                    completionPadding = completionPadding,
                    onSaveReview = ::saveReviewAndExit,
                    onExitReview = ::saveReviewAndExit,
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
                    // The chapter of the SELECTION, not of the page being
                    // shown: an auto-turning drag can end several chapters
                    // away from where the quote began.
                    viewModel.addQuote(
                        text = selected,
                        chapterIndex = ready.chapterAt(range.start.itemIndex),
                        range = range,
                        color = color,
                    )
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                }
                selection.clear()
            },
            onTranslate = {
                translateSelection(selectedText())
            },
            onDefine = {
                defineSelection(selectedText())
            },
            onExternalSearch = {
                searchSelection(selectedText())
            },
            onCopy = {
                val selected = selectedText()
                if (selected.isNotEmpty()) {
                    clipboardScope.launch {
                        clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText(ready.book.title, selected)))
                    }
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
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
        val pendingChapter = seekPosition?.takeIf { chapterSeek }
        val epubOpening = ready.epubOpening

        fun commitProgressSeek(changed: Boolean, seek: () -> Unit): Boolean {
            if (!changed) return false
            // Capture the exact reading origin immediately before the jump is
            // committed. Starting or cancelling a thumb gesture must not add
            // a phantom browser-history entry.
            if (epubOpening == null) viewModel.rememberNavigationOrigin(currentReturnLocation(), expires = true)
            seek()
            return true
        }

        ReaderBottomBar(
            visible = chromeVisible && !completionVisible && !seekCompletion,
            chromeMorph = chromeMorph,
            showReturnButton = !completionVisible && (navigationBackAvailable || lastPageVisible) &&
                linkedDocumentId == null && noteToShow == null && !searchVisible && !selection.active,
            returnLabel = if (lastPageVisible) stringResource(R.string.reading_log_reader_review) else returnLabel,
            returnIcon = if (lastPageVisible) Icons.Rounded.Star else Icons.AutoMirrored.Rounded.Undo,
            onReturn = { if (lastPageVisible) openReview() else navigateBackInBook() },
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
            liveScrollPosition = liveScrollPosition,
            renderedPageIndex = renderedPageIndex,
            pendingChapter = pendingChapter,
            bookmarkWindow = viewModel.bookmarkWindow,
            epubOpeningFraction = viewModel::epubOpeningFraction,
            progressValuesReady = epubOpening != null || ready.globalCoordinatesReady || settings.readingMode == ReadingMode.SCROLL,
            ready = ready,
            book = liveBook,
            seekPending = seekTarget != null || seekFraction != null || openingSourceSeekPending,
            externalSeekActive = seekPosition != null || seekCompletion,
            onSeekBook = { f ->
                val currentDisplayed = displayedIndex.intValue
                val pageInfo = pagePosition.value
                val pagedProgress = livePagedProgress.value.takeIf { settings.readingMode == ReadingMode.PAGES }
                val indexedPages = renderedPageIndex.value.takeIf { settings.readingMode == ReadingMode.PAGES }
                val hasChapterStartPages = indexedPages != null ||
                    pagination?.takeIf { !it.partial }?.pages?.isNotEmpty() == true
                val usePages = pageInfo != null && hasChapterStartPages && indexedPages == null &&
                    settings.readingMode == ReadingMode.PAGES
                val item = if (settings.readingMode == ReadingMode.SCROLL) liveScrollPosition.value
                    else pagedProgress?.itemPosition
                val currentFraction = when {
                    epubOpening != null -> viewModel.epubOpeningFraction(item ?: currentDisplayed.toFloat())
                        ?: ready.book.progress.fraction
                    !ready.globalCoordinatesReady -> liveBook?.progress?.fraction ?: ready.book.progress.fraction
                    usePages -> (pagedProgress?.ordinal ?: pageInfo.first.toFloat()) / (pageInfo.second - 1).coerceAtLeast(1)
                    else -> (item ?: currentDisplayed.toFloat()) / (ready.items.size - 1).coerceAtLeast(1)
                }
                if (epubOpening != null) {
                    val targetFraction = ReaderNavigationPolicy.pendingBookFractionSeek(currentFraction, f)
                    commitProgressSeek(targetFraction != null) {
                        selection.clear()
                        viewModel.seekEpubOpening(checkNotNull(targetFraction))
                    }
                } else if (!ready.globalCoordinatesReady ||
                    settings.readingMode == ReadingMode.PAGES && !usePages && ready.windowRange == null) {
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
                    val targetItem = ReaderNavigationPolicy.progressTargetIndex(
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
            },
            settings = settings,
            appSettings = appSettings,
            brightness = brightness,
            onUpdate = { transform -> viewModel.updateSettings(transform) },
            onUpdateApp = { transform -> viewModel.updateAppSettings(transform) },
            onBrightnessChange = setBrightness,
            onChapterClick = { target ->
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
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
            onBookmarkClick = bookmarkClick@{ flatIndex ->
                if (ready.epubOpening != null) return@bookmarkClick
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                navigateWithHistory(ReaderReturnLocation.Main(flatIndex))
            },
            onRemoveBookmark = { viewModel.removeBookmark(it) },
            onCopyQuote = { text ->
                clipboardScope.launch {
                    clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText(ready.book.title, text)))
                }
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            },
            onQuoteClick = quoteClick@{ quote ->
                if (ready.epubOpening != null) return@quoteClick
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                // Anchored quotes know exactly where they are; the char-precise
                // seek lands on the right page even mid-paragraph.
                navigateWithHistory(
                    ReaderReturnLocation.Main(quote.startItem, charOffset = quote.startChar),
                )
            },
            onRemoveQuote = { viewModel.removeQuote(it) },
            onToggleBookmark = toggleBookmark@{
                if (ready.epubOpening != null) return@toggleBookmark
                val currentDisplayed = displayedIndex.intValue
                val currentBookmarked = liveBook?.bookmarks?.any {
                    it.flatIndex in currentDisplayed..(currentDisplayed + viewModel.bookmarkWindow)
                } == true
                haptics.performHapticFeedback(
                    if (currentBookmarked) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn,
                )
                viewModel.toggleBookmarkAt(currentDisplayed)
            },
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        val statusBarTop = WindowInsets.systemBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
        val chromeShift = animateFloatAsState(
            targetValue = if (chromeVisible) 1f else 0f,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "readerOverlayChromeShift",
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
                    returnLabel = returnLabel,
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
            returnLabel = returnLabel,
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

/** Lazy index 0 is the sheet title; the N rich elements occupy indices 1..N. */
internal fun noteInitialLazyIndex(savedIndex: Int, elementCount: Int): Int =
    savedIndex.coerceIn(0, elementCount.coerceAtLeast(0))

/** Only a nested note owns Back; an ordinary note should retain sheet-dismiss semantics. */
internal fun shouldReturnToPreviousNote(
    contextualReturn: Boolean,
    navigationBackAvailable: Boolean,
): Boolean = contextualReturn && navigationBackAvailable

/** Explicit in-book return; visually distinct from the reader's exit arrow. */
@Composable
private fun ReaderReturnAffordance(
    visible: Boolean,
    colors: ReaderColors,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.AutoMirrored.Rounded.Undo,
    containerColor: Color = colors.chrome,
) {
    val transition = remember { MutableTransitionState(false) }
    transition.targetState = visible
    AnimatedVisibility(
        visibleState = transition,
        modifier = modifier,
        enter = scaleIn(
            initialScale = 0.9f,
            animationSpec = keyframes {
                durationMillis = 180
                0.9f at 0
                1.025f at 100
                1f at 180
            },
        ) + fadeIn(tween(70)),
        exit = scaleOut(targetScale = 0.94f, animationSpec = tween(100)) + fadeOut(tween(100)),
    ) {
        // 12dp of space keeps the explicit blur and its offset
        // entirely inside the animated layer instead of cutting off a
        // platform elevation shadow whose extent depends on screen position.
        Box(Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.padding(12.dp)) {
            ReaderReturnButton(
                colors = colors, onClick = onClick, label = label, enabled = visible,
                icon = icon, containerColor = containerColor,
            )
        }
    }
}

@Composable
private fun ReaderReturnButton(
    colors: ReaderColors,
    onClick: () -> Unit,
    label: String,
    enabled: Boolean,
    icon: ImageVector,
    containerColor: Color,
) {
    val shape = RoundedCornerShape(24.dp)
    val light = colors.background.luminance() > 0.5f
    // Even a non-clickable Material Surface installs a pointer-input barrier.
    // Use a drawing-only Box so the exit animation cannot intercept bar taps.
    Box(
        modifier = Modifier
            .dropShadow(
                shape,
                Shadow(
                    radius = if (light) 5.dp else 6.dp,
                    offset = DpOffset(0.dp, if (light) 1.dp else 2.dp),
                    color = colors.shadow.copy(alpha = if (light) 0.10f else 0.16f),
                ),
            )
            .background(containerColor, shape)
            .clip(shape)
            .then(
                if (enabled) Modifier.clickable(role = Role.Button, onClick = onClick)
                else Modifier.clearAndSetSemantics {},
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                color = colors.onChrome,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Bottom sheet with the complete rich block stream of a tapped footnote. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteSheet(
    noteKey: String,
    note: NoteDocument,
    initialItem: Int,
    initialScrollOffset: Int,
    settings: ReaderSettings,
    appSettings: AppSettings,
    fontSize: Float,
    colors: ReaderColors,
    bookFonts: Map<String, androidx.compose.ui.text.font.FontFamily>,
    language: String?,
    footnotes: FootnoteHandler?,
    systemBackReturnsToPreviousNote: Boolean,
    showReturnButton: Boolean,
    returnLabel: String,
    onReturn: () -> Unit,
    onPositionChanged: (itemIndex: Int, scrollOffset: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.background,
        contentColor = colors.text,
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = !systemBackReturnsToPreviousNote,
            shouldDismissOnClickOutside = true,
        ),
    ) {
        // This handler is inside the dialog and replaces its dismiss handler
        // only for a note opened from another note. Back then mirrors the
        // contextual return chip and leaves the underlying note visible.
        BackHandler(enabled = systemBackReturnsToPreviousNote, onBack = onReturn)
        // Keep the already-visible modal surface while giving every note its
        // own list state. Re-keying the whole sheet would make nested notes
        // disappear and slide in again instead of replacing their content.
        key(noteKey) {
            val notePlan = remember(note) {
                planPublisherChapter(note.elements, note.publisherBoxes)
            }
            // Lazy index 0 is the synthetic title; note elements occupy 1..N.
            // The saved position is already a LazyColumn index, so N is valid.
            val initialIndex = noteInitialLazyIndex(initialItem, note.elements.size)
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = initialIndex,
                initialFirstVisibleItemScrollOffset = initialScrollOffset.coerceAtLeast(0),
            )
            LaunchedEffect(noteKey, listState) {
                snapshotFlow {
                    listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                }.collect { (item, offset) -> onPositionChanged(item, offset) }
            }
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    // Notes may be longer than whole chapters. Keep the sheet
                    // bounded and let the block surface scroll independently of
                    // the book underneath.
                    .heightIn(max = sheetMaxContentHeight()),
            ) {
                val returnRightPadding = WindowInsets.navigationBars.asPaddingValues()
                    .calculateRightPadding(LayoutDirection.Ltr) + 16.dp
                val contentWidth = maxWidth -
                    ReaderMetrics.horizontalPadding(settings) * 2
                var noteToggledIds by remember(noteKey) { mutableStateOf(emptySet<String>()) }
                val onToggleNoteCollapsible: (String, Int) -> Unit = { boxId, _ ->
                    noteToggledIds = if (boxId in noteToggledIds) noteToggledIds - boxId else noteToggledIds + boxId
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 84.dp),
                ) {
                    item(key = "note-title") {
                        Text(
                            text = stringResource(R.string.reader_note_title),
                            style = MaterialTheme.typography.titleLarge.copy(color = colors.text),
                            modifier = Modifier.padding(
                                start = 24.dp,
                                end = 24.dp,
                                bottom = 12.dp,
                            ),
                        )
                    }
                    items(note.elements.size, key = { it }) { index ->
                        if (index in notePlan.suppressedElements && settings.bookStyles) {
                            return@items
                        }
                        val itemBoxes = notePlan.boxesByElement[index]
                        if (itemBoxes.isHiddenByMarkdownCollapsible(noteToggledIds, settings.showMarkdownProperties)) {
                            return@items
                        }
                        val plannedFloat = notePlan.floatByTarget[index]
                        RenderPart(
                            element = note.elements[index],
                            textOverride = null,
                            isParagraphStart = true,
                            imageHeightPx = null,
                            settings = settings,
                            appSettings = appSettings,
                            fontSize = fontSize,
                            colors = colors,
                            contentWidth = contentWidth,
                            bookFonts = bookFonts,
                            language = language,
                            footnotes = footnotes,
                            itemIndex = index,
                            publisherBoxes = itemBoxes,
                            publisherFloat = plannedFloat?.let { float ->
                                ReaderPublisherFloat(
                                    side = float.side,
                                    style = float.style,
                                    contents = float.contents.map { content ->
                                        ReaderPublisherFloatContent(
                                            sourceItemIndex = content.sourceElementIndex,
                                            element = content.element,
                                            publisherBoxes = content.publisherBoxes,
                                        )
                                    },
                                )
                            },
                            toggledCollapsibleIds = noteToggledIds,
                            onToggleCollapsible = onToggleNoteCollapsible,
                        )
                    }
                }
                ReaderReturnAffordance(
                    visible = showReturnButton,
                    colors = colors,
                    onClick = onReturn,
                    label = returnLabel,
                    modifier = Modifier
                        .align(AbsoluteAlignment.BottomRight)
                        .absolutePadding(right = returnRightPadding, bottom = 12.dp),
                )
            }
        }
    }
}

/**
 * Full-size transient reader for a linked document outside EPUB reading
 * order. It deliberately has no completion page, book progress, search or
 * bookmarks: closing it returns to the exact main page underneath. Rendering
 * still goes through [RenderPart], so CSS, tables, SVG/GIF images, embedded
 * fonts and internal links use the same engine as ordinary chapters.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinkedDocumentOverlay(
    document: ReaderLinkedDocument,
    initialItem: Int,
    initialScrollOffset: Int,
    seek: ReaderReturnLocation.Linked?,
    onSeekConsumed: () -> Unit,
    settings: ReaderSettings,
    appSettings: AppSettings,
    fontSize: Float,
    colors: ReaderColors,
    bookFonts: Map<String, androidx.compose.ui.text.font.FontFamily>,
    language: String?,
    footnotes: FootnoteHandler?,
    showReturnButton: Boolean,
    returnLabel: String,
    onReturn: () -> Unit,
    onBack: () -> Unit,
    onPositionChanged: (itemIndex: Int, scrollOffset: Int) -> Unit,
) {
    val initialIndex = if (document.items.isEmpty()) {
        0
    } else {
        resolvePublisherFloatTarget(document.items, initialItem)
    }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialIndex,
        initialFirstVisibleItemScrollOffset = initialScrollOffset.coerceAtLeast(0),
    )
    LaunchedEffect(document.id, seek) {
        val target = seek
        if (target != null && target.documentId == document.id && document.items.isNotEmpty()) {
            listState.scrollToItem(
                resolvePublisherFloatTarget(document.items, target.itemIndex),
                target.scrollOffset.coerceAtLeast(0),
            )
            onSeekConsumed()
        }
    }
    LaunchedEffect(document.id, listState) {
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { (item, offset) -> onPositionChanged(item, offset) }
    }
    val stableInsets = WindowInsets.systemBarsIgnoringVisibility.asPaddingValues()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        val returnRightPadding = stableInsets.calculateRightPadding(LayoutDirection.Ltr) + 16.dp
        val contentWidth = maxWidth - ReaderMetrics.horizontalPadding(settings) * 2
        val viewportHeight = maxHeight - stableInsets.calculateTopPadding() -
            stableInsets.calculateBottomPadding()
        ReaderScrollImagePrefetchEffect(
            items = document.items,
            listState = listState,
            settings = settings,
            fontSize = fontSize,
            contentWidth = contentWidth,
            viewportHeight = viewportHeight,
        )
        var linkedToggledIds by remember(document.id) { mutableStateOf(emptySet<String>()) }
        val onToggleLinkedCollapsible: (String, Int) -> Unit = { boxId, _ ->
            linkedToggledIds = if (boxId in linkedToggledIds) linkedToggledIds - boxId else linkedToggledIds + boxId
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = stableInsets.calculateTopPadding() + 76.dp,
                bottom = stableInsets.calculateBottomPadding() + 48.dp,
            ),
        ) {
            items(document.items.size, key = { it }) { index ->
                val readerItem = document.items[index]
                if (readerItem.suppressedByPublisherFloat && settings.bookStyles) {
                    return@items
                }
                if (readerItem.publisherBoxes.isHiddenByMarkdownCollapsible(linkedToggledIds, settings.showMarkdownProperties)) {
                    return@items
                }
                RenderPart(
                    element = readerItem.element,
                    textOverride = null,
                    isParagraphStart = true,
                    imageHeightPx = null,
                    settings = settings,
                    appSettings = appSettings,
                    fontSize = fontSize,
                    colors = colors,
                    contentWidth = contentWidth,
                    bookFonts = bookFonts,
                    viewportHeight = maxHeight - stableInsets.calculateTopPadding() -
                        stableInsets.calculateBottomPadding(),
                    language = language,
                    footnotes = footnotes,
                    itemIndex = index,
                    publisherBoxes = readerItem.publisherBoxes,
                    publisherFloat = readerItem.publisherFloat,
                    toggledCollapsibleIds = linkedToggledIds,
                    onToggleCollapsible = onToggleLinkedCollapsible,
                )
            }
        }

        Surface(
            color = colors.chrome,
            contentColor = colors.onChrome,
            shadowElevation = 4.dp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(top = stableInsets.calculateTopPadding())
                    .height(64.dp)
                    .padding(horizontal = 8.dp),
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.reader_back),
                    )
                }
                Text(
                    text = document.title ?: stringResource(R.string.reader_contents),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }

        ReaderReturnAffordance(
            visible = showReturnButton,
            colors = colors,
            onClick = onReturn,
            label = returnLabel,
            modifier = Modifier
                .align(AbsoluteAlignment.BottomRight)
                .absolutePadding(
                    right = returnRightPadding,
                    bottom = stableInsets.calculateBottomPadding() + 18.dp,
                ),
        )
    }
}

/**
 * Resolves link taps: a key with a note behind it opens the note popup,
 * anything else that names a place in the book jumps there (Contents
 * entries, cross-references).
 */
class FootnoteHandler(
    val notes: Map<String, NoteDocument>,
    val onNote: (key: String, note: NoteDocument) -> Unit,
    val linkTargets: Map<String, Int> = emptyMap(),
    val onNavigate: (Int) -> Unit = {},
    val linkedDocumentTargets: Map<String, LinkedDocumentTarget> = emptyMap(),
    val onNavigateLinked: (LinkedDocumentTarget) -> Unit = {},
    internal val onMissingNote: ((String) -> Unit)? = null,
    val onMarkdownTag: ((String) -> Unit)? = null,
    val onMarkdownAbbr: ((String) -> Unit)? = null,
    val onMarkdownUnresolvedLink: ((String) -> Unit)? = null,
) {
    // One listener per book, shared by all links and recompositions. New
    // lambdas per reference make otherwise identical AnnotatedStrings unequal
    // and force Compose to rebuild link layout during scrolling.
    internal val linkInteractionListener = LinkInteractionListener { link ->
        (link as? LinkAnnotation.Clickable)?.let { open(it.tag) }
    }
    internal val markdownTagListener = LinkInteractionListener { link ->
        (link as? LinkAnnotation.Clickable)?.let { onMarkdownTag?.invoke(it.tag) }
    }
    internal val markdownAbbrListener = LinkInteractionListener { link ->
        (link as? LinkAnnotation.Clickable)?.let { onMarkdownAbbr?.invoke(it.tag) }
    }
    internal val markdownUnresolvedLinkListener = LinkInteractionListener { link ->
        (link as? LinkAnnotation.Clickable)?.let { onMarkdownUnresolvedLink?.invoke(it.tag) }
    }

    /** True when tapping [key] does something. */
    fun handles(key: String): Boolean =
        key in notes || key in linkTargets || key in linkedDocumentTargets

    fun open(key: String) {
        val note = notes[key]
        if (note != null) {
            onNote(key, note)
            return
        }
        linkTargets[key]?.let {
            onNavigate(it)
            return
        }
        val linked = linkedDocumentTargets[key]
        if (linked != null) onNavigateLinked(linked) else onMissingNote?.invoke(key)
    }
}

/**
 * Highlights footnote references with the accent color and makes them
 * tappable. Adding color/links does not change text metrics, so paginated
 * text still fits its measured page.
 */
internal fun AnnotatedString.withFootnoteLinks(
    accent: Color,
    handler: FootnoteHandler?,
): AnnotatedString {
    val internalRefs = if (handler == null) {
        emptyList()
    } else {
        getStringAnnotations(FOOTNOTE_TAG, 0, length).filter {
            handler.handles(it.item) || handler.onMissingNote != null
        } + getStringAnnotations(LINK_TAG, 0, length).filter { handler.handles(it.item) }
    }
    val externalRefs = getStringAnnotations(EXTERNAL_LINK_TAG, 0, length)
    val tagRefs = if (handler?.onMarkdownTag != null) {
        getStringAnnotations(MARKDOWN_TAG_PILL_TAG, 0, length)
    } else {
        emptyList()
    }
    val abbrRefs = if (handler?.onMarkdownAbbr != null) {
        getStringAnnotations(MARKDOWN_ABBR_TAG, 0, length)
    } else {
        emptyList()
    }
    val unresolvedRefs = if (handler?.onMarkdownUnresolvedLink != null) {
        getStringAnnotations(MARKDOWN_UNRESOLVED_LINK_TAG, 0, length)
    } else {
        emptyList()
    }
    if (internalRefs.isEmpty() && externalRefs.isEmpty() &&
        tagRefs.isEmpty() && abbrRefs.isEmpty() && unresolvedRefs.isEmpty()
    ) return this

    val builder = AnnotatedString.Builder(this)
    val styles = TextLinkStyles(
        style = SpanStyle(
            color = accent,
            textDecoration = TextDecoration.None,
        ),
        pressedStyle = SpanStyle(
            color = accent,
            textDecoration = TextDecoration.None,
            background = accent.copy(alpha = 0.18f),
        ),
    )
    for (ref in internalRefs) {
        builder.addLink(
            LinkAnnotation.Clickable(
                tag = ref.item,
                styles = styles,
                linkInteractionListener = handler?.linkInteractionListener,
            ),
            ref.start,
            ref.end,
        )
    }
    for (ref in externalRefs) {
        builder.addLink(
            LinkAnnotation.Url(url = ref.item, styles = styles),
            ref.start,
            ref.end,
        )
    }
    if (tagRefs.isNotEmpty() || abbrRefs.isNotEmpty() || unresolvedRefs.isNotEmpty()) {
        val markdownTapStyles = TextLinkStyles(
            style = null,
            pressedStyle = SpanStyle(background = accent.copy(alpha = 0.14f)),
        )
        for (ref in tagRefs) {
            if (ref.start in 0 until length && ref.end in (ref.start + 1)..length) {
                builder.addLink(
                    LinkAnnotation.Clickable(
                        tag = ref.item,
                        styles = markdownTapStyles,
                        linkInteractionListener = handler?.markdownTagListener,
                    ),
                    ref.start,
                    ref.end,
                )
            }
        }
        for (ref in abbrRefs) {
            if (ref.start in 0 until length && ref.end in (ref.start + 1)..length) {
                builder.addLink(
                    LinkAnnotation.Clickable(
                        tag = ref.item,
                        styles = markdownTapStyles,
                        linkInteractionListener = handler?.markdownAbbrListener,
                    ),
                    ref.start,
                    ref.end,
                )
            }
        }
        for (ref in unresolvedRefs) {
            if (ref.start in 0 until length && ref.end in (ref.start + 1)..length) {
                val targetLabel = ref.item.ifBlank { text.substring(ref.start, ref.end) }
                builder.addLink(
                    LinkAnnotation.Clickable(
                        tag = targetLabel,
                        styles = markdownTapStyles,
                        linkInteractionListener = handler?.markdownUnresolvedLinkListener,
                    ),
                    ref.start,
                    ref.end,
                )
            }
        }
    }
    return builder.toAnnotatedString()
}

/**
 * Paints every occurrence of the search term (case-insensitively) after a
 * jump from search results. Background-only, so page metrics don't change.
 * Cleared when the reader taps the page.
 */
internal fun AnnotatedString.withSearchHighlight(
    term: String?,
    highlight: Color,
): AnnotatedString {
    if (term.isNullOrBlank()) return this
    var builder: AnnotatedString.Builder? = null
    var index = text.indexOf(term, ignoreCase = true)
    while (index >= 0) {
        val target = builder ?: AnnotatedString.Builder(this).also { builder = it }
        target.addStyle(SpanStyle(background = highlight), index, index + term.length)
        index = text.indexOf(term, index + term.length, ignoreCase = true)
    }
    return builder?.toAnnotatedString() ?: this
}

// -------------------------------------------------------------------- scroll

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ScrollReader(
    ready: ReaderState.Ready,
    settings: ReaderSettings,
    appSettings: AppSettings,
    fontSize: Float,
    colors: ReaderColors,
    viewModel: ReaderViewModel,
    displayedIndex: MutableIntState,
    livePosition: androidx.compose.runtime.MutableState<Float?>,
    seekTarget: Int?,
    onSeekConsumed: () -> Unit,
    seekFraction: Float?,
    onSeekFractionConsumed: () -> Unit,
    seekPosition: ReaderReturnLocation.Main?,
    onSeekPositionConsumed: (ReaderReturnLocation.Main) -> Unit,
    onToggleChrome: () -> Unit,
    pinchHandlers: PinchHandlers,
    brightnessHandlers: BrightnessHandlers?,
    turnEvents: SharedFlow<Boolean>,
    footnotes: FootnoteHandler?,
    quoteRanges: List<QuoteHighlight>,
    searchHighlight: String?,
    selection: SelectionController,
    seekCompletion: Boolean,
    onSeekCompletionConsumed: () -> Unit,
    completionPadding: PaddingValues,
    onSaveReview: () -> Unit,
    onExitReview: () -> Unit,
    onContentReady: () -> Unit,
    toggledCollapsibleIds: Set<String> = emptySet(),
    onToggleCollapsible: (boxId: String, anchorItemIndex: Int) -> Unit = { _, _ -> },
) {
    val scope = rememberCoroutineScope()
    val readingGeneration = remember { viewModel.readingGeneration.value }
    val liveBook by viewModel.book.collectAsStateWithLifecycle()
    val completionVisible by viewModel.completionVisible.collectAsStateWithLifecycle()
    val reviewState by viewModel.completionReview.collectAsStateWithLifecycle()
    val rawInitialIndex = viewModel.currentFlatIndex.coerceIn(0, ready.items.size - 1)
    val initialIndex = resolvePublisherFloatTarget(ready.items, rawInitialIndex)
    val listState = key(ready.sourceGeneration) {
        // The ViewModel translated the visible source leaf before publishing
        // the new window. Reuse its pixel offset after moving that leaf.
        rememberLazyListState(
            initialFirstVisibleItemIndex = initialIndex,
            initialFirstVisibleItemScrollOffset = if (initialIndex == rawInitialIndex) viewModel.currentScrollOffset else 0,
        )
    }
    val density = LocalDensity.current
    val stableInsets = WindowInsets.systemBarsIgnoringVisibility.asPaddingValues()
    val topContentPadding = stableInsets.calculateTopPadding() + 20.dp
    val topContentPaddingPx = with(density) { topContentPadding.roundToPx() }
    val readingTopReferencePx = with(density) { topContentPadding.toPx() }
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    DisposableEffect(viewModel) {
        onDispose { livePosition.value = null }
    }
    LaunchedEffect(completionVisible, imeVisible, ready.items.size, topContentPaddingPx) {
        if (completionVisible && imeVisible && ready.globalCoordinatesReady) {
            listState.animateScrollToItem(ready.items.size, topContentPaddingPx)
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.size > 0 } }
            .first { it }
        onContentReady()
    }
    fun currentScrollLocation(): ReaderReturnLocation.Main {
        val index = listState.firstVisibleItemIndex.coerceIn(ready.items.indices)
        val anchor = selection.spaceSize?.let { size ->
            selection.anchorAt(
                point = Offset(size.width / 2f, readingTopReferencePx),
                maxVerticalGap = with(density) { 96.dp.toPx() },
            )
        }?.takeIf { it.itemIndex == index }
        return ReaderReturnLocation.Main(
            flatItemIndex = index,
            charOffset = anchor?.charOffset,
            scrollOffset = listState.firstVisibleItemScrollOffset,
        )
    }

    val latestReady by rememberUpdatedState(ready)

    fun measuredScrollPosition(): Float? {
        val layoutInfo = listState.layoutInfo
        val visible = layoutInfo.visibleItemsInfo
        return scrollProgressItemPosition(
            visibleCount = visible.size,
            indexAt = { visible[it].index },
            offsetAt = { visible[it].offset },
            sizeAt = { visible[it].size },
            contentItemCount = ready.items.size,
            itemSpacing = layoutInfo.mainAxisItemSpacing,
        )
    }

    LaunchedEffect(ready, listState, seekTarget, seekPosition, seekFraction) {
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
                if (seekTarget != null || seekPosition != null || seekFraction != null) return@collect
                val flat = index.coerceAtMost(ready.items.lastIndex)
                if (ready.windowRange != null) viewModel.requestWindow(flat)
                if (ready.items[flat].isLoading) return@collect
                displayedIndex.intValue = flat
                val effectiveOffset = if (index < ready.items.size) offset else 0
                viewModel.observeVisiblePosition(flat, effectiveOffset, sourceGeneration = ready.sourceGeneration)
                val completionState = scrollCompletionState(
                    firstVisibleItemIndex = index,
                    contentItemCount = ready.items.size,
                    globalCoordinatesReady = ready.globalCoordinatesReady,
                )
                viewModel.observeCompletionPosition(
                    lastPage = completionState.lastPage,
                    completion = completionState.completion,
                )
            }
    }
    // A single long fling can move several screens without using the TOC or
    // progress track. Offer the same safety net only after a genuinely large
    // physical displacement; ordinary reading, page-edge taps and volume-key
    // steps stay well below the threshold.
    LaunchedEffect(listState, ready.sourceGeneration) {
        var origin: ReaderReturnLocation.Main? = null
        var previousOffsets = emptyMap<Int, Int>()
        var travelledPx = 0f
        var viewportPx = 1
        snapshotFlow {
            Triple(
                listState.isScrollInProgress,
                listState.layoutInfo.visibleItemsInfo.map { it.index to it.offset },
                listState.layoutInfo.viewportSize.height.coerceAtLeast(1),
            )
        }.collect { (moving, visible, viewport) ->
            val currentOffsets = visible.toMap()
            viewportPx = viewport
            if (moving && origin == null) {
                origin = currentScrollLocation()
                travelledPx = 0f
            }
            if (moving) {
                val common = previousOffsets.keys.firstOrNull { it in currentOffsets }
                if (common != null) {
                    travelledPx += abs(
                        previousOffsets.getValue(common) - currentOffsets.getValue(common),
                    )
                }
            } else {
                val start = origin
                if (start != null && latestReady.epubOpening == null && !selection.active &&
                    ReaderNavigationPolicy.isLargeScrollJump(travelledPx, viewportPx)
                ) {
                    val end = currentScrollLocation()
                    if (end != start) viewModel.rememberNavigationOrigin(start, expires = true)
                }
                origin = null
                travelledPx = 0f
            }
            previousOffsets = currentOffsets
        }
    }
    // Keep the last measured progress until the destination is laid out. An
    // indexed seek can replace the chapter window before the list snaps to it.
    val positionSeekPending = seekPosition != null
    LaunchedEffect(listState, ready.items.size, positionSeekPending) {
        if (positionSeekPending) return@LaunchedEffect
        snapshotFlow { measuredScrollPosition() }
            .collect { position -> position?.let { livePosition.value = it } }
    }
    LaunchedEffect(listState, ready.sourceGeneration, ready.items.size, positionSeekPending) {
        if (positionSeekPending) return@LaunchedEffect
        val itemCount = ready.items.size
        val sourceGen = ready.sourceGeneration
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collectLatest { (index, offset) ->
                delay(400.milliseconds)
                if (index < itemCount) {
                    viewModel.saveProgress(index, offset, sourceGeneration = sourceGen)
                }
            }
    }
    LaunchedEffect(seekTarget, ready) {
        val target = seekTarget ?: return@LaunchedEffect
        if (!ready.contentComplete && target !in ready.items.indices) return@LaunchedEffect
        val sourceItem = target.coerceIn(0, ready.items.size - 1)
        if (ready.items[sourceItem].isLoading) {
            viewModel.requestWindow(sourceItem)
            return@LaunchedEffect
        }
        val visibleItem = resolvePublisherFloatTarget(ready.items, sourceItem)
        livePosition.value = sourceItem.toFloat()
        listState.scrollToItem(visibleItem)
        onSeekConsumed()
    }
    LaunchedEffect(seekCompletion, ready.globalCoordinatesReady, topContentPaddingPx) {
        if (seekCompletion && ready.globalCoordinatesReady) {
            try {
                listState.animateScrollToItem(ready.items.size, topContentPaddingPx)
            } finally {
                onSeekCompletionConsumed()
            }
        }
    }
    LaunchedEffect(seekFraction, ready) {
        val fraction = seekFraction ?: return@LaunchedEffect
        if (!ready.globalCoordinatesReady) return@LaunchedEffect
        val item = (fraction * (ready.items.size - 1)).roundToInt()
            .coerceIn(0, ready.items.size - 1)
        if (ready.items[item].isLoading) {
            viewModel.requestWindow(item)
            return@LaunchedEffect
        }
        livePosition.value = item.toFloat()
        listState.scrollToItem(resolvePublisherFloatTarget(ready.items, item))
        onSeekFractionConsumed()
    }
    LaunchedEffect(seekPosition, ready) {
        val position = seekPosition ?: return@LaunchedEffect
        if (!ready.contentComplete && position.flatItemIndex !in ready.items.indices) return@LaunchedEffect
        val sourceTarget = position.flatItemIndex.coerceIn(0, ready.items.size - 1)
        if (ready.items[sourceTarget].isLoading) {
            viewModel.requestWindow(sourceTarget)
            return@LaunchedEffect
        }
        val visibleTarget = resolvePublisherFloatTarget(ready.items, sourceTarget)
        val charOffset = position.charOffset
        if (charOffset == null) {
            listState.scrollToItem(visibleTarget, position.scrollOffset.coerceAtLeast(0))
        } else {
            // Source characters survive font, width, orientation and mode
            // changes; a stored pixel offset does not. Compose the item first,
            // then place the bidi-aware source caret back at the same safe-top
            // reference line. Pixel offset remains the non-text fallback.
            listState.scrollToItem(visibleTarget)
            var restored = false
            repeat(3) {
                withFrameNanos { }
                val caret = selection.caretAt(BookAnchor(sourceTarget, charOffset))
                if (caret != null) {
                    val correction = caret.top - readingTopReferencePx
                    if (abs(correction) > 0.5f) listState.scrollBy(correction)
                    restored = true
                }
            }
            if (!restored) {
                listState.scrollToItem(
                    visibleTarget,
                    position.scrollOffset.coerceAtLeast(0),
                )
            }
        }
        displayedIndex.intValue = listState.firstVisibleItemIndex.coerceIn(ready.items.indices)
        measuredScrollPosition()?.let { livePosition.value = it }
        onSeekPositionConsumed(position)
    }
    LaunchedEffect(listState) {
        turnEvents.collect { forward ->
            val viewport = listState.layoutInfo.viewportSize.height * 0.88f
            listState.animateScrollBy(if (forward) viewport else -viewport)
        }
    }
    DisposableEffect(listState, ready.sourceGeneration) {
        onDispose {
            if (readingGeneration == viewModel.readingGeneration.value) {
                val currentReady = latestReady
                val index = listState.firstVisibleItemIndex
                if (index < currentReady.items.size) {
                    viewModel.saveProgress(
                        index,
                        listState.firstVisibleItemScrollOffset,
                        sourceGeneration = currentReady.sourceGeneration,
                    )
                }
            }
        }
    }

    val highlights = rememberReaderHighlights(
        controller = selection,
        quotes = quoteRanges,
        quoteColors = remember(colors) { QuoteColor.entries.associateWith(colors::quoteHighlight) },
        selectionColor = colors.selection,
    )
    // A selection drag held at the top or bottom edge scrolls the list along.
    DisposableEffect(selection, listState) {
        val mine = SelectionAutoAdvance(
            paged = false,
            step = { _, pixels -> listState.scrollBy(pixels) },
        )
        selection.advance = mine
        selection.surfaceMoving = { listState.isScrollInProgress }
        // Only clear what is still ours: switching reading modes composes the
        // other one's effect around this one's disposal.
        onDispose {
            if (selection.advance === mine) {
                selection.advance = null
                selection.surfaceMoving = { false }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val contentWidth = maxWidth - ReaderMetrics.horizontalPadding(settings) * 2
        val viewportHeight = maxHeight - stableInsets.calculateTopPadding() -
            stableInsets.calculateBottomPadding()
        ReaderScrollImagePrefetchEffect(
            items = ready.items,
            listState = listState,
            settings = settings,
            fontSize = fontSize,
            contentWidth = contentWidth,
            viewportHeight = viewportHeight,
        )
        LazyColumn(
            state = listState,
            userScrollEnabled = true,
            modifier = Modifier
                .fillMaxSize()
                .readerGestures(
                    enabled = !completionVisible,
                    onTapLeft = {
                        scope.launch {
                            val delta = ReaderProgression.horizontalTapDelta(
                                leftEdge = true,
                                progression = ready.pageProgression,
                            )
                            listState.animateScrollBy(
                                delta * listState.layoutInfo.viewportSize.height * 0.88f,
                            )
                        }
                    },
                    onTapRight = {
                        scope.launch {
                            val delta = ReaderProgression.horizontalTapDelta(
                                leftEdge = false,
                                progression = ready.pageProgression,
                            )
                            listState.animateScrollBy(
                                delta * listState.layoutInfo.viewportSize.height * 0.88f,
                            )
                        }
                    },
                    onTapCenter = onToggleChrome,
                    pinchHandlers = pinchHandlers,
                    brightnessHandlers = brightnessHandlers,
                ),
            contentPadding = PaddingValues(
                top = topContentPadding,
                bottom = if (ready.globalCoordinatesReady) 0.dp else stableInsets.calculateBottomPadding() + 48.dp,
            ),
        ) {
            items(ready.items.size, key = { it }) { index ->
                val readerItem = ready.items[index]
                if (readerItem.isLoading) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 180.dp), contentAlignment = Alignment.Center) {
                        LoadingIndicator()
                    }
                    return@items
                }
                if (readerItem.suppressedByPublisherFloat && settings.bookStyles) {
                    return@items
                }
                if (readerItem.publisherBoxes.isHiddenByMarkdownCollapsible(
                        toggledCollapsibleIds = toggledCollapsibleIds,
                        showMarkdownProperties = settings.showMarkdownProperties,
                    )
                ) {
                    return@items
                }
                RenderPart(
                    element = readerItem.element,
                    textOverride = null,
                    isParagraphStart = true,
                    imageHeightPx = null,
                    settings = settings,
                    appSettings = appSettings,
                    fontSize = fontSize,
                    colors = colors,
                    contentWidth = contentWidth,
                    bookFonts = ready.bookFonts,
                    viewportHeight = maxHeight - stableInsets.calculateTopPadding() -
                        stableInsets.calculateBottomPadding(),
                    language = ready.language,
                    footnotes = footnotes,
                    searchHighlight = searchHighlight,
                    highlights = highlights,
                    itemIndex = index,
                    publisherBoxes = readerItem.publisherBoxes,
                    publisherFloat = readerItem.publisherFloat,
                    toggledCollapsibleIds = toggledCollapsibleIds,
                    onToggleCollapsible = onToggleCollapsible,
                )
            }
            if (ready.globalCoordinatesReady) item(key = "completion") {
                CompletionPage(
                    book = liveBook,
                    colors = colors,
                    cover = liveBook?.let(viewModel::coverFileFor),
                    readingLogEntry = viewModel.readingLogEntry.collectAsStateWithLifecycle().value,
                    saved = viewModel.finishSaved.collectAsStateWithLifecycle().value,
                    reviewState = reviewState,
                    onRatingChange = viewModel::setCompletionRating,
                    onReviewChange = viewModel::setCompletionReview,
                    onSaveReview = onSaveReview,
                    onExit = onExitReview,
                    contentPadding = completionPadding,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(maxHeight)
                        .navigationBarsPadding()
                        .imePadding(),
                )
            } else item(key = "loading-remainder") {
                Box(Modifier.fillMaxWidth().heightIn(min = 180.dp), contentAlignment = Alignment.Center) {
                    ReaderLoadingNextPages(colors)
                }
            }
        }
    }
}

// -------------------------------------------------------------------- pages

private fun sourcePaginationSuffix(generation: Int): String =
    if (generation == 0) "" else "|source=$generation"

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PagedReader(
    ready: ReaderState.Ready,
    settings: ReaderSettings,
    appSettings: AppSettings,
    colors: ReaderColors,
    viewModel: ReaderViewModel,
    displayedIndex: MutableIntState,
    pagePosition: androidx.compose.runtime.MutableState<Pair<Int, Int>?>,
    renderedPageIndex: androidx.compose.runtime.MutableState<ReaderPageIndex?>,
    livePagedProgress: androidx.compose.runtime.MutableState<ReaderPagedProgress?>,
    seekTarget: Int?,
    onSeekConsumed: () -> Unit,
    seekFraction: Float?,
    onSeekFractionConsumed: () -> Unit,
    seekPosition: ReaderReturnLocation.Main?,
    animateSeekPosition: Boolean,
    onSeekPositionConsumed: (ReaderReturnLocation.Main) -> Unit,
    onChapterSeekInterrupted: (ReaderReturnLocation.Main, Boolean) -> Unit,
    onToggleChrome: () -> Unit,
    pinchHandlers: PinchHandlers,
    brightnessHandlers: BrightnessHandlers?,
    turnEvents: SharedFlow<Boolean>,
    footnotes: FootnoteHandler?,
    quoteRanges: List<QuoteHighlight>,
    searchHighlight: String?,
    selection: SelectionController,
    seekCompletion: Boolean,
    onSeekCompletionConsumed: () -> Unit,
    completionPadding: PaddingValues,
    onSaveReview: () -> Unit,
    onExitReview: () -> Unit,
    onContentReady: () -> Unit,
    toggledCollapsibleIds: Set<String> = emptySet(),
    onToggleCollapsible: (boxId: String, anchorItemIndex: Int) -> Unit = { _, _ -> },
) {
    val appContext = LocalContext.current.applicationContext
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val measurer = remember(appContext, density, layoutDirection) {
        createReaderTextMeasurer(createFontFamilyResolver(appContext), density, layoutDirection, cacheSize = 0)
    }
    val liveBook by viewModel.book.collectAsStateWithLifecycle()
    val completionVisible by viewModel.completionVisible.collectAsStateWithLifecycle()
    val reviewState by viewModel.completionReview.collectAsStateWithLifecycle()
    var pageFooterText by remember { mutableStateOf("") }
    var pageFooterVisible by remember { mutableStateOf(false) }
    // One turn is enough to express the intent to continue. It lives above
    // pager generations so an expanded preview or full layout can fulfil it.
    var pendingForwardTurn by remember(ready.book.id, settings, ready.sourceGeneration) {
        mutableStateOf<ReaderReturnLocation.Main?>(null)
    }
    var pendingBackwardTurn by remember(ready.book.id, settings, ready.sourceGeneration) {
        mutableStateOf<ReaderReturnLocation.Main?>(null)
    }
    var pendingExactTurn by remember(ready.book.id, settings, ready.sourceGeneration) {
        mutableStateOf<Pair<ReaderPageIndex, Int>?>(null)
    }
    val epubOpening = ready.epubOpening
    val sourceOrdinal = ready.epubDestination?.spineOrdinal
    val canTurnToPreviousSource = epubOpening?.documents?.firstOrNull()?.spineOrdinal?.let { sourceOrdinal != it } == true
    val canTurnToNextSource = epubOpening?.documents?.lastOrNull()?.spineOrdinal?.let { sourceOrdinal != it } == true
    val explicitSeek = seekTarget != null || seekFraction != null || seekPosition != null || seekCompletion
    val latestExplicitSeek by rememberUpdatedState(explicitSeek)
    LaunchedEffect(explicitSeek) {
        if (explicitSeek) {
            pendingForwardTurn = null
            pendingBackwardTurn = null
            pendingExactTurn = null
        }
    }
    val paperCurl = settings.pageTurnAnimation == PageTurnAnimation.PAGE_CURL
    val cascade = settings.pageTurnAnimation == PageTurnAnimation.CASCADE
    val noAnimation = settings.pageTurnAnimation == PageTurnAnimation.NONE
    val sheetPages = paperCurl || cascade

    // Element-based progress takes over again when paged mode leaves.
    DisposableEffect(viewModel) {
        onDispose {
            viewModel.cancelPageIndex()
            pagePosition.value = null
            renderedPageIndex.value = null
            livePagedProgress.value = null
        }
    }
    val uiLayoutIsRtl = layoutDirection == LayoutDirection.Rtl
    val workerCount = if (settings.startChaptersOnNewPage) {
        LocalReaderPageWorkerCount.current.coerceIn(1, MAX_CHAPTER_LAYOUT_WORKERS)
    } else 1
    val indexMeasurers = remember(appContext, density, layoutDirection, workerCount) {
        List(workerCount) {
            createReaderTextMeasurer(
                fontFamilyResolver = createFontFamilyResolver(appContext),
                density = density,
                layoutDirection = layoutDirection,
                cacheSize = 0,
            )
        }
    }
    val localeTags = androidx.compose.ui.platform.LocalConfiguration.current.locales.toLanguageTags()
    val layoutEnvironment = "rtl=$uiLayoutIsRtl|locale=$localeTags|${android.os.Build.FINGERPRINT}"
    val exactPageIndex by viewModel.exactPageIndex.collectAsStateWithLifecycle()
    val pageIndexCalculation by viewModel.pageIndexCalculation.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val stableInsets = WindowInsets.systemBarsIgnoringVisibility.asPaddingValues()
        val topPadding = stableInsets.calculateTopPadding() + 16.dp
        val bottomPadding = stableInsets.calculateBottomPadding() + 40.dp

        val contentWidthPx = with(density) {
            (maxWidth - ReaderMetrics.horizontalPadding(settings) * 2).roundToPx()
        }
        val contentHeightPx = with(density) {
            (maxHeight - topPadding - bottomPadding).roundToPx()
        }

        val spec = remember(
            contentWidthPx,
            contentHeightPx,
            density.density,
            density.fontScale,
            settings,
            ready,
        ) {
            PaginationSpec(
                contentWidthPx, contentHeightPx, density, settings, settings.fontSizeSp,
                bookFonts = ready.bookFonts,
                embeddedFontSignature = ready.embeddedFontSignature,
                language = ready.language,
            )
        }
        val indexedRange = ready.windowRange
        val provisionalRange = ready.items.indices.takeIf { epubOpening != null }
        val sourceSuffix = sourcePaginationSuffix(ready.sourceGeneration)
        val paginationKey = when {
            indexedRange != null -> "${spec.key}|window=${indexedRange.first}:${indexedRange.last}"
            ready.contentComplete -> spec.key
            else -> "${spec.key}|prefix=${ready.items.size}"
        } + "|environment=$layoutEnvironment" + sourceSuffix
        val needsGlobalIndex = indexedRange != null && !ready.contentComplete && epubOpening == null
        val layout = exactPageIndex?.takeIf {
            needsGlobalIndex && it.specKey == spec.key && it.environment == layoutEnvironment
        }
        val continuousLayout = layout?.takeIf { it.geometryKey != null }
        val exactWindowKey = "${spec.key}|continuous|environment=$layoutEnvironment$sourceSuffix"
        val requestedExactPage = continuousLayout?.index?.seekPage(
            ready.items.lastIndex, seekTarget, seekFraction, seekPosition, seekCompletion,
        )
        val holder by viewModel.pagination.collectAsStateWithLifecycle()
        LaunchedEffect(spec.key, needsGlobalIndex, layoutEnvironment, ready.book.id) {
            if (needsGlobalIndex) {
                val cover = ready.items.firstOrNull().takeIf { ready.chapterStarts.firstOrNull() == 1 }
                viewModel.ensureExactPageIndex(spec, layoutEnvironment, cover, indexMeasurers)
            } else viewModel.cancelPageIndex()
        }
        LaunchedEffect(continuousLayout, requestedExactPage, paginationKey) {
            val exact = continuousLayout ?: return@LaunchedEffect
            val visible = viewModel.pagination.value
            if (requestedExactPage == null && (visible?.key == paginationKey || visible?.exactIndex === exact.index)) {
                // A background layout can update the counter without replacing a visible local page.
                return@LaunchedEffect
            }
            val anchor = pendingBackwardTurn ?: pendingForwardTurn ?: ReaderReturnLocation.Main(
                viewModel.currentFlatIndex, viewModel.currentCharOffset,
            )
            val page = requestedExactPage ?: exact.index.pageAt(anchor.flatItemIndex, anchor.charOffset ?: 0)
            viewModel.requestExactPageWindow(exact, exactWindowKey, settings, page)
        }
        LaunchedEffect(paginationKey, ready, continuousLayout) {
            if (continuousLayout != null) return@LaunchedEffect
            if (needsGlobalIndex && !settings.startChaptersOnNewPage &&
                viewModel.hasCachedPageLayout(spec.key, layoutEnvironment)
            ) return@LaunchedEffect
            val previewAnchor = resolvePreviewAnchorForSeek(
                itemCount = ready.items.size,
                globalCoordinatesReady = ready.globalCoordinatesReady,
                seekPosition = seekPosition,
                seekTarget = seekTarget,
                seekFraction = seekFraction,
                seekCompletion = seekCompletion,
                pendingBackwardTurn = pendingBackwardTurn,
                pendingForwardTurn = pendingForwardTurn,
                currentFlatIndex = viewModel.currentFlatIndex,
                currentCharOffset = viewModel.currentCharOffset,
            )
            if (indexedRange != null && ready.items.isNotEmpty() &&
                previewAnchor.flatItemIndex.coerceIn(ready.items.indices) !in indexedRange
            ) {
                viewModel.requestWindow(previewAnchor.flatItemIndex)
                return@LaunchedEffect
            }
            // A chapter start is an exact restart boundary. Continuous and
            // single-chapter books instead start at zero; the preview stops
            // after a few closed pages past the actual saved text.
            val nearby = openingPaginationRange(
                ready.chapterStarts, ready.items.size, previewAnchor.flatItemIndex,
                settings.startChaptersOnNewPage,
            )
            val quickRange = indexedRange?.let { range ->
                if (previewAnchor.flatItemIndex in range && nearby != null) {
                    ReaderPaginationRange(maxOf(range.first, nearby.fromIndex), minOf(range.last + 1, nearby.toIndex))
                } else ReaderPaginationRange(range.first, range.last + 1)
            } ?: nearby ?: ReaderPaginationRange(0, ready.items.size)
            val effectiveQuickRange = if (settings.startChaptersOnNewPage && indexedRange != null) {
                val quickStart = resolveExactQuickPaginationStart(
                    exactIndex = layout?.index,
                    items = ready.items,
                    quickRange = quickRange,
                    target = previewAnchor,
                )
                ReaderPaginationRange(quickStart, quickRange.toIndex)
            } else {
                quickRange
            }
            val quick: (suspend () -> List<BookPage>)? =
                effectiveQuickRange.let { range ->
                    { paginateBook(ready.items, measurer, spec, range.fromIndex, range.toIndex,
                        stopAfterLocation = previewAnchor) }
                }
            viewModel.ensurePagination(
                paginationKey, settings, ready.items, quick,
                quickRange = effectiveQuickRange.fromIndex until effectiveQuickRange.toIndex,
                awaitPreviewPresentation = true,
                contentComplete = ready.contentComplete,
                preparedRange = indexedRange ?: provisionalRange,
                onWholeBookLayout = { viewModel.cacheExactPageIndex(ready, spec, layoutEnvironment, it) },
            ) {
                if (indexedRange == null) paginateBook(ready.items, measurer, spec)
                else paginateBook(ready.items, measurer, spec, indexedRange.first, indexedRange.last + 1)
            }
        }

        val current = holder
        if (current == null || current.pages.isEmpty()) {
            SideEffect {
                pagePosition.value = null
                renderedPageIndex.value = null
                livePagedProgress.value = null
                pageFooterVisible = false
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoadingIndicator()
            }
            return@BoxWithConstraints
        }
        // Stale pages stay on screen while the new layout computes in the
        // background. They render with the settings they were MEASURED with,
        // so nothing shifts twice: the text changes exactly once, when the
        // new page layout lands (the corner spinner shows the wait).
        val matchesLocalWindow = current.key == paginationKey
        val activeContinuousLayout = continuousLayout?.takeIf {
            current.key == exactWindowKey && current.exactIndex === it.index
        }
        val matchesLayout = matchesLocalWindow || activeContinuousLayout != null
        val sameSpecLocalWindow = indexedRange != null && isSameSpecWindowKey(
            holderKey = current.key,
            specKey = spec.key,
            layoutEnvironment = layoutEnvironment,
            sourceSuffix = sourceSuffix,
        )
        val sourceCoordinatesMatch = current.key.endsWith(sourceSuffix)
        val recomputing = !matchesLayout || current.partial
        val exactStartPage = current.exactStartPage
        val candidate = layout?.index.takeIf { matchesLayout || sameSpecLocalWindow }
        val globalPageOffset = remember(candidate, current, activeContinuousLayout) {
            if (activeContinuousLayout != null) exactStartPage
            else if (candidate != null && continuousLayout == null) {
                current.itemRange?.first?.let { candidate.offsetOf(current.pages, it) }
            } else null
        }
        val visiblePageIndex = candidate.takeIf {
            globalPageOffset != null || continuousLayout != null && (matchesLocalWindow || sameSpecLocalWindow)
        }
        val pageNumbersReady = !recomputing || visiblePageIndex != null
        val renderSettings = if (matchesLayout) settings else current.settings
        val renderContentWidth = maxWidth - ReaderMetrics.horizontalPadding(renderSettings) * 2

        key(current) {
            // A fresh layout generation per pager rebuild: a settings change
            // disposes this whole subtree and composes a new one, and for a
            // frame both are registered.
            val pages = current.pages
            val realPageCount = pages.size
            // Land on the page holding the exact CHARACTER the reader was at:
            // element granularity alone jumps back to the paragraph start
            // when a page began mid-paragraph and the book is re-paginated.
            val restoredPage = ReaderNavigationPolicy.pageIndexForLocation(
                pages,
                ReaderReturnLocation.Main(viewModel.currentFlatIndex, viewModel.currentCharOffset),
            ) ?: 0
            val preparedRange = current.itemRange ?: indexedRange
            val indexedWindow = indexedRange != null
            val completeAtBookEnd = if (!ready.globalCoordinatesReady) false
            else if (exactStartPage != null && current.exactIndex != null) {
                exactStartPage + realPageCount == current.exactIndex.size
            } else !current.partial || indexedWindow && current.rangeComplete && preparedRange?.last == ready.items.lastIndex
            val pageWindow = ReaderPagerWindow(
                realPageCount = realPageCount,
                loadingBefore = canTurnToPreviousSource ||
                    (exactStartPage ?: if (indexedWindow) preparedRange?.first ?: 0 else 0) > 0,
                completionAfter = completeAtBookEnd,
            )
            val pendingTurn = pendingForwardTurn.takeUnless { explicitSeek || exactStartPage != null }
            val pendingBack = pendingBackwardTurn.takeUnless { explicitSeek || exactStartPage != null }
            val continuedPage = pendingTurn?.let { anchor ->
                if (preparedPagesContainLocation(pages, anchor, preparedRange, current.rangeComplete)) {
                    ReaderNavigationPolicy.pageIndexForLocation(pages, anchor)
                } else ReaderNavigationPolicy.pageForPreparedContinuation(
                    pages, anchor, partialPagination = !completeAtBookEnd,
                )
            }
            val backwardPage = pendingBack?.takeIf {
                preparedPagesContainLocation(pages, it, preparedRange, current.rangeComplete)
            }?.let { ReaderNavigationPolicy.pageIndexForLocation(pages, it) }
            val pendingOrdinal = pendingExactTurn?.takeIf { !explicitSeek && it.first === current.exactIndex }?.second
            val pendingSourceTurn = (pendingBackwardTurn ?: pendingForwardTurn).takeUnless { explicitSeek }
            val exactInitialPage = (requestedExactPage ?: pendingOrdinal ?: pendingSourceTurn?.let {
                activeContinuousLayout?.index?.pageAt(it.flatItemIndex, it.charOffset ?: 0)
            })?.let(current::exactPageOffset)
            val seekInitialPage = resolveSeekInitialPagerPage(
                matchesLayout = matchesLayout,
                usesContinuousLayout = continuousLayout != null,
                pages = pages,
                pageWindow = pageWindow,
                preparedRange = preparedRange,
                partial = current.partial,
                rangeComplete = current.rangeComplete,
                indexedWindow = indexedWindow,
                globalCoordinatesReady = ready.globalCoordinatesReady,
                completeAtBookEnd = completeAtBookEnd,
                itemCount = ready.items.size,
                seekPosition = seekPosition,
                seekTarget = seekTarget,
                seekFraction = seekFraction,
                seekCompletion = seekCompletion,
            )
            val initialPage = when {
                exactInitialPage != null -> pageWindow.pagerPage(exactInitialPage)
                seekInitialPage != null -> seekInitialPage
                backwardPage != null -> pageWindow.pagerPage(backwardPage)
                pendingBack != null && pageWindow.loadingBefore -> 0
                continuedPage == realPageCount -> pageWindow.afterPage
                continuedPage != null -> pageWindow.pagerPage(continuedPage)
                pendingTurn != null && current.partial -> pageWindow.afterPage
                else -> pageWindow.pagerPage(restoredPage)
            }
            // Virtual loading destinations at both boundaries let swipes,
            // curl, accessibility and hardware keys request adjacent windows.
            val pagerState = rememberPagerState(initialPage = initialPage) { pageWindow.pageCount }
            var reportedPage by remember(pagerState) { mutableIntStateOf(-1) }
            val prefetchPages = remember(pages, pageWindow.firstContentPage) {
                if (!pageWindow.loadingBefore) pages
                else listOf(BookPage(emptyList(), preparedRange?.first ?: 0)) + pages
            }
            ReaderPagedImagePrefetchEffect(
                pages = prefetchPages,
                pagerState = pagerState,
                settings = renderSettings,
                contentWidth = renderContentWidth,
                viewportHeightPx = contentHeightPx,
            )
            val curlTouch = remember(pagerState) { PageCurlTouch() }
            val instantPagePosition = remember(pagerState) { mutableStateOf<Float?>(null) }
            LaunchedEffect(pagerState, curlTouch) {
                snapshotFlow {
                    Triple(
                        pagerState.currentPage,
                        pagerState.currentPageOffsetFraction,
                        pagerState.isScrollInProgress || curlTouch.pressed,
                    )
                }.collect { (page, offset, moving) ->
                    curlTouch.onPagerState(page, offset, moving)
                }
            }
            val pageTurnSpec = remember(paperCurl, cascade, noAnimation) {
                when {
                    paperCurl -> paperPageTurnSpec()
                    cascade -> cascadePageTurnSpec()
                    noAnimation -> snap<Float>()
                    else -> spring<Float>()
                }
            }
            val cascadeSnapSpec = remember(pagerState) {
                CascadePageSnapSpec { pagerState.layoutInfo.pageSize }
            }
            val selectionTurnSpec = remember { selectionPageTurnSpec() }
            LaunchedEffect(pagerState, noAnimation) {
                if (noAnimation) {
                    curlTouch.reset(pagerState.currentPage)
                    pagerState.scrollToPage(pagerState.currentPage)
                }
            }
            LaunchedEffect(pagerState, matchesLayout) {
                if (!matchesLayout) return@LaunchedEffect
                snapshotFlow {
                    pagerState.layoutInfo.visiblePagesInfo.any { it.index == pagerState.currentPage }
                }.first { it }
                withFrameNanos { }
                viewModel.onPaginationPresented(current)
                onContentReady()
            }

            // Last page of the chapter each page belongs to (for the footer).
            val chapterLastPage = remember(current, ready.chapterStarts) {
                val chapterOf = IntArray(realPageCount) { ready.chapterAt(pages[it].firstItemIndex) }
                val last = IntArray(realPageCount)
                for (i in realPageCount - 1 downTo 0) {
                    last[i] = if (i == realPageCount - 1 || chapterOf[i + 1] != chapterOf[i]) {
                        i
                    } else {
                        last[i + 1]
                    }
                }
                last
            }

            fun ordinalAt(contentPage: Int, anchor: ReaderReturnLocation.Main? = null): Int = when {
                globalPageOffset != null -> globalPageOffset + contentPage
                visiblePageIndex != null -> {
                    val page = pages[contentPage]
                    val location = anchor ?: if (reportedPage == contentPage) {
                        ReaderReturnLocation.Main(viewModel.currentFlatIndex, viewModel.currentCharOffset).takeIf {
                            paginationContainsLocation(pages.subList(contentPage, contentPage + 1), it)
                        }
                    } else null
                    visiblePageIndex.pageAt(
                        location?.flatItemIndex ?: page.firstItemIndex,
                        location?.charOffset ?: page.firstCharOffset,
                    )
                }
                else -> contentPage
            }

            fun counterAt(contentPage: Int, anchor: ReaderReturnLocation.Main? = null): PageCounterInfo? {
                if (visiblePageIndex != null) return visiblePageIndex.counter(ordinalAt(contentPage, anchor), ready.chapterStarts)
                if (recomputing) return null
                return PageCounterInfo(contentPage + 1, realPageCount, chapterLastPage[contentPage] - contentPage)
            }

            val preparedThrough = (preparedRange?.last ?: ready.items.lastIndex)
                .takeIf { current.rangeComplete }
            val previousOrdinal = globalPageOffset?.minus(1)?.takeIf { it >= 0 }
            val nextOrdinal = globalPageOffset?.plus(realPageCount)?.takeIf {
                visiblePageIndex != null && it < visiblePageIndex.size
            }
            val previousItem = previousOrdinal?.let { visiblePageIndex?.itemAt(it)?.toFloat() }
                ?: (preparedRange?.first?.minus(1)?.takeIf { it >= 0 })?.toFloat()
            val nextItem = (nextOrdinal?.let { visiblePageIndex?.itemAt(it)?.toFloat() }
                ?: preparedThrough?.plus(1)?.takeIf { it < ready.items.size || canTurnToNextSource }?.toFloat())
                ?.coerceAtLeast(pages.last().progressItemPosition())

            fun progressAt(position: Float): ReaderPagedProgress {
                val contentPage = position.roundToInt().coerceIn(pages.indices)
                val itemIndex = pages[contentPage].firstItemIndex
                val chapter = ready.chapterAt(itemIndex)
                val chapterEnd = ready.chapterStarts.getOrNull(chapter + 1)
                    ?: ready.items.size.takeIf { ready.globalCoordinatesReady || epubOpening != null }
                val ordinal = if (pageNumbersReady) interpolatePagePosition(position) { page ->
                    when {
                        page < 0 && previousOrdinal != null -> previousOrdinal
                        page >= realPageCount && nextOrdinal != null -> nextOrdinal
                        else -> ordinalAt(page.coerceIn(pages.indices))
                    }.toFloat()
                } else null
                val itemPosition = interpolatePagePosition(position) { page ->
                    when {
                        page < 0 -> previousItem ?: pages.first().progressItemPosition()
                        page >= realPageCount -> nextItem ?: pages.last().progressItemPosition()
                        else -> pages[page].progressItemPosition()
                    }
                }
                val pagesLeft = counterAt(contentPage)?.pagesLeftInChapter ?: pagesLeftInPreparedChapter(
                    contentPage, chapterLastPage[contentPage], pages.lastIndex, preparedThrough, chapterEnd,
                )
                return ReaderPagedProgress(ordinal, itemPosition, itemIndex, pagesLeft)
            }

            fun showSeekPosition(page: Int) {
                instantPagePosition.value = null
                livePagedProgress.value = progressAt(page.toFloat())
            }

            fun requestContinuation(location: ReaderReturnLocation.Main) {
                val exact = continuousLayout
                if (exact == null) viewModel.requestWindow(location.flatItemIndex.coerceIn(ready.items.indices))
                else viewModel.requestExactPageWindow(
                    exact, exactWindowKey, settings, exact.index.pageAt(location.flatItemIndex, location.charOffset ?: 0),
                )
            }

            LaunchedEffect(pagerState, ready, matchesLayout, sourceCoordinatesMatch, globalPageOffset, visiblePageIndex) {
                snapshotFlow {
                    if (!sourceCoordinatesMatch) null else {
                        val page = curlTouch.visualPosition ?: instantPagePosition.value
                            ?: (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                        progressAt(page - pageWindow.firstContentPage)
                    }
                }.collect { livePagedProgress.value = it }
            }
            LaunchedEffect(pagerState, explicitSeek, visiblePageIndex, globalPageOffset, continuousLayout, matchesLocalWindow) {
                if (continuedPage != null && pendingForwardTurn == pendingTurn) pendingForwardTurn = null
                if (backwardPage != null && pendingBackwardTurn == pendingBack) pendingBackwardTurn = null
                snapshotFlow { pagerState.settledPage }.collect { settled ->
                    if (latestExplicitSeek) return@collect
                    if (!matchesLocalWindow && activeContinuousLayout == null) return@collect
                    val contentPage = pageWindow.contentPage(settled)
                    viewModel.observeCompletionPosition(
                        lastPage = completeAtBookEnd && contentPage == realPageCount - 1,
                        completion = completeAtBookEnd && settled == pageWindow.afterPage,
                    )
                    if (activeContinuousLayout != null && exactStartPage != null) {
                        val adjacentPage = when {
                            settled < pageWindow.firstContentPage -> exactStartPage - 1
                            settled == pageWindow.afterPage && !completeAtBookEnd -> exactStartPage + realPageCount
                            else -> null
                        }
                        if (adjacentPage != null) {
                            pendingExactTurn = activeContinuousLayout.index to adjacentPage
                            viewModel.requestExactPageWindow(activeContinuousLayout, exactWindowKey, settings, adjacentPage)
                            return@collect
                        }
                        if (contentPage != null && pendingExactTurn != null) {
                            pendingExactTurn = null
                            // Returning to an already displayed page supersedes a pending edge turn.
                            viewModel.requestExactPageWindow(
                                activeContinuousLayout, exactWindowKey, settings, exactStartPage + contentPage,
                            )
                        }
                    }
                    if (settled < pageWindow.firstContentPage) {
                        if (canTurnToPreviousSource) {
                            viewModel.advanceEpubOpening(forward = false)
                            return@collect
                        }
                        if (!latestExplicitSeek && pendingBackwardTurn == null) {
                            val target = ((preparedRange?.first ?: pages.first().firstItemIndex) - 1).coerceAtLeast(0)
                            val location = ReaderReturnLocation.Main(target, Int.MAX_VALUE)
                            pendingBackwardTurn = location
                            pendingForwardTurn = null
                            requestContinuation(location)
                        }
                        return@collect
                    }
                    if (settled == pageWindow.afterPage) {
                        if (epubOpening != null && current.rangeComplete) {
                            if (canTurnToNextSource) viewModel.advanceEpubOpening(forward = true)
                            return@collect
                        }
                        if (!completeAtBookEnd && !latestExplicitSeek) {
                            if (pendingForwardTurn == null) {
                                pendingForwardTurn = if (indexedWindow && current.rangeComplete && preparedRange != null) {
                                    ReaderReturnLocation.Main(preparedRange.last + 1)
                                } else ReaderNavigationPolicy.continuationAfter(pages.last())
                                pendingBackwardTurn = null
                            }
                            if (indexedWindow) pendingForwardTurn?.let(::requestContinuation)
                        } else if (completeAtBookEnd) {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        }
                        return@collect
                    }
                    if (contentPage == null) return@collect
                    pendingForwardTurn = null
                    pendingBackwardTurn = null
                    val anchor = ReaderReturnLocation.Main(viewModel.currentFlatIndex, viewModel.currentCharOffset)
                    val keepRestoredAnchor = (reportedPage < 0 || reportedPage == contentPage) && indexedWindow && exactStartPage == null &&
                        !current.settings.startChaptersOnNewPage && pendingTurn == null && pendingBack == null &&
                        paginationContainsLocation(pages.subList(contentPage, contentPage + 1), anchor)
                    reportedPage = contentPage
                    if (keepRestoredAnchor) {
                        // The locally cut page can start before the saved text. Keep its exact
                        // source anchor until the canonical page or an actual turn is presented.
                        displayedIndex.intValue = anchor.flatItemIndex
                        val count = counterAt(contentPage, anchor)
                        if (count != null) viewModel.saveProgress(
                            anchor.flatItemIndex, 0, anchor.charOffset ?: 0, count,
                            sourceGeneration = ready.sourceGeneration,
                        )
                        return@collect
                    }
                    val flatIndex = pages[contentPage].firstItemIndex
                    displayedIndex.intValue = flatIndex
                    viewModel.saveProgress(
                        flatIndex, 0, pages[contentPage].firstCharOffset, counterAt(contentPage),
                        sourceGeneration = ready.sourceGeneration,
                    )
                    if (indexedWindow && settings.startChaptersOnNewPage) viewModel.requestWindow(flatIndex)
                }
            }

            /**
             * The chapter tick belongs to the gesture, not to the animation
             * that follows it: `settledPage` only arrives once the page has
             * finished gliding into place, which is felt as a late buzz.
             * `targetPage` is known the moment the turn is committed.
             */
            LaunchedEffect(pagerState, pages) {
                var initialChapter = -1
                var gestureTickedChapter = -1
                var lastTargetPage = -1
                snapshotFlow {
                    Triple(
                        curlTouch.releasePage ?: pagerState.targetPage,
                        pagerState.isScrollInProgress || curlTouch.gesture != null,
                        pagerState.currentPage,
                    )
                }.collect { (target, inProgress, current) ->
                    if (!inProgress) {
                        initialChapter = -1
                        gestureTickedChapter = -1
                        lastTargetPage = -1
                        return@collect
                    }

                    if (initialChapter == -1) {
                        initialChapter = pageWindow.contentPage(current)?.let(pages::getOrNull)?.let {
                            ready.chapterAt(it.firstItemIndex)
                        } ?: -1
                        lastTargetPage = target
                    }

                    val page = pageWindow.contentPage(target)?.let(pages::getOrNull) ?: return@collect
                    val chapter = ready.chapterAt(page.firstItemIndex)

                    // Only page turns (swipes/taps) tick; jumps from the TOC or
                    // search carry their own feedback and must not buzz twice.
                    // We also gate by the chapter we've already ticked for in
                    // this gesture to avoid "triple vibrations" from pager
                    // flicker at the chapter boundary.
                    val isStep = lastTargetPage != -1 && abs(target - lastTargetPage) <= 1
                    if (isStep && chapter != initialChapter && chapter != gestureTickedChapter) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        gestureTickedChapter = chapter
                    }

                    lastTargetPage = target
                }
            }
            LaunchedEffect(seekTarget, matchesLayout, requestedExactPage) {
                val target = seekTarget ?: return@LaunchedEffect
                if (continuousLayout == null && indexedRange != null && ready.items.isNotEmpty() &&
                    target.coerceIn(ready.items.indices) !in indexedRange
                ) {
                    viewModel.requestWindow(target)
                    return@LaunchedEffect
                }
                if (!matchesLayout || continuousLayout != null && activeContinuousLayout == null) return@LaunchedEffect
                val location = ReaderReturnLocation.Main(target, Int.MAX_VALUE)
                if (activeContinuousLayout == null && current.partial && !preparedPagesContainLocation(
                        pages, location, preparedRange, current.rangeComplete,
                    )
                ) {
                    if (indexedWindow) viewModel.requestWindow(target)
                    return@LaunchedEffect
                }
                val page = if (activeContinuousLayout != null) {
                    requestedExactPage?.let(current::exactPageOffset) ?: return@LaunchedEffect
                } else ReaderNavigationPolicy.pageIndexForLocation(pages, location) ?: 0
                val targetPage = pageWindow.pagerPage(page)
                curlTouch.reset(pagerState.currentPage)
                showSeekPosition(page)
                if (pagerState.currentPage != targetPage) {
                    pagerState.scrollToPage(targetPage)
                }
                displayedIndex.intValue = pages[page].firstItemIndex
                onSeekConsumed()
            }
            LaunchedEffect(seekCompletion, completeAtBookEnd, matchesLayout, requestedExactPage) {
                if (!seekCompletion) return@LaunchedEffect
                if (continuousLayout == null && indexedRange != null && ready.globalCoordinatesReady &&
                    ready.items.isNotEmpty() && ready.items.lastIndex !in indexedRange
                ) {
                    viewModel.requestWindow(ready.items.lastIndex)
                    return@LaunchedEffect
                }
                if (!matchesLayout || continuousLayout != null && activeContinuousLayout == null) return@LaunchedEffect
                if (!completeAtBookEnd) {
                    if (indexedWindow && activeContinuousLayout == null) viewModel.requestWindow(ready.items.lastIndex)
                    return@LaunchedEffect
                }
                try {
                    curlTouch.reset(pagerState.currentPage)
                    if (pagerState.currentPage != pageWindow.afterPage) {
                        pagerState.turnReaderPage(pageWindow.afterPage, settings.pageTurnAnimation, readerChapterSwitchSpec())
                    }
                    onSeekCompletionConsumed()
                } catch (cancelled: CancellationException) {
                    if (viewModel.pagination.value === current) onSeekCompletionConsumed()
                    throw cancelled
                }
            }
            LaunchedEffect(seekFraction, matchesLayout, requestedExactPage, ready.globalCoordinatesReady) {
                val fraction = seekFraction ?: return@LaunchedEffect
                if (continuousLayout == null && indexedRange != null && ready.globalCoordinatesReady &&
                    ready.items.isNotEmpty()
                ) {
                    val target = ReaderNavigationPolicy.progressTargetIndex(fraction, 0, ready.items.lastIndex)
                    if (target !in indexedRange) {
                        viewModel.requestWindow(target)
                        return@LaunchedEffect
                    }
                }
                if (!matchesLayout || continuousLayout != null && activeContinuousLayout == null) return@LaunchedEffect
                val page = if (activeContinuousLayout != null) {
                    requestedExactPage?.let(current::exactPageOffset) ?: return@LaunchedEffect
                } else if (indexedWindow && ready.globalCoordinatesReady) {
                    val target = ReaderNavigationPolicy.progressTargetIndex(fraction, 0, ready.items.lastIndex)
                    val location = ReaderReturnLocation.Main(target)
                    if (!preparedPagesContainLocation(pages, location, preparedRange, current.rangeComplete)) {
                        viewModel.requestWindow(target)
                        return@LaunchedEffect
                    }
                    ReaderNavigationPolicy.pageIndexForLocation(pages, location) ?: return@LaunchedEffect
                } else {
                    if (!ReaderNavigationPolicy.canConsumeBookFractionSeek(current.partial)) return@LaunchedEffect
                    ReaderNavigationPolicy.progressTargetIndex(fraction, 0, realPageCount - 1)
                }
                val targetPage = pageWindow.pagerPage(page)
                curlTouch.reset(pagerState.currentPage)
                showSeekPosition(page)
                if (pagerState.currentPage != targetPage) {
                    pagerState.scrollToPage(targetPage)
                }
                displayedIndex.intValue = pages[page].firstItemIndex
                onSeekFractionConsumed()
            }
            LaunchedEffect(seekPosition, matchesLayout, requestedExactPage) {
                val position = seekPosition ?: return@LaunchedEffect
                val item = position.flatItemIndex
                if (continuousLayout == null && indexedRange != null && ready.items.isNotEmpty() &&
                    item.coerceIn(ready.items.indices) !in indexedRange
                ) {
                    viewModel.requestWindow(item)
                    return@LaunchedEffect
                }
                if (!matchesLayout || continuousLayout != null && activeContinuousLayout == null) return@LaunchedEffect
                if (activeContinuousLayout == null && current.partial && !preparedPagesContainLocation(
                        pages, position, preparedRange, current.rangeComplete,
                    )
                ) {
                    if (indexedWindow) viewModel.requestWindow(item)
                    return@LaunchedEffect
                }
                val page = if (activeContinuousLayout != null) {
                    requestedExactPage?.let(current::exactPageOffset) ?: return@LaunchedEffect
                } else ReaderNavigationPolicy.pageIndexForLocation(pages, position) ?: return@LaunchedEffect
                val targetPage = pageWindow.pagerPage(page)
                curlTouch.reset(pagerState.currentPage)
                if (pagerState.currentPage == targetPage) {
                    showSeekPosition(page)
                } else if (animateSeekPosition) {
                    try {
                        pagerState.turnReaderPage(targetPage, settings.pageTurnAnimation, readerChapterSwitchSpec())
                    } catch (cancelled: CancellationException) {
                        onChapterSeekInterrupted(position, viewModel.pagination.value !== current)
                        throw cancelled
                    }
                } else {
                    showSeekPosition(page)
                    pagerState.scrollToPage(targetPage)
                }
                if (!animateSeekPosition) displayedIndex.intValue = pages[page].firstItemIndex
                onSeekPositionConsumed(position)
            }
            LaunchedEffect(pagerState, pageTurnSpec, sourceCoordinatesMatch) {
                turnEvents.collect { forward ->
                    if (!sourceCoordinatesMatch) return@collect
                    instantPagePosition.value = null
                    curlTouch.reset(pagerState.currentPage)
                    val delta = if (forward) 1 else -1
                    pagerState.turnReaderPage(
                        pageWindow.clampPagerPage(pagerState.currentPage + delta),
                        animation = settings.pageTurnAnimation,
                        animationSpec = pageTurnSpec,
                    )
                }
            }

            // A selection drag held at the left or right edge turns pages.
            // Clamped to the real pages: auto-turning onto the completion
            // screen would mark the book finished and buzz for it.
            DisposableEffect(selection, pagerState, realPageCount, pageTurnSpec, selectionTurnSpec) {
                val mine = SelectionAutoAdvance(
                    paged = true,
                    step = { direction, _ ->
                        curlTouch.reset(pagerState.currentPage)
                        val logicalDirection = ReaderProgression.selectionPageDelta(
                            direction,
                            ready.pageProgression,
                        )
                        pagerState.turnReaderPage(
                            (pagerState.currentPage + logicalDirection).coerceIn(
                                if (indexedWindow) 0 else pageWindow.firstContentPage,
                                if (indexedWindow && !completeAtBookEnd) pageWindow.afterPage
                                else pageWindow.pagerPage(realPageCount - 1),
                            ),
                            animation = settings.pageTurnAnimation,
                            animationSpec = selectionTurnSpec,
                        )
                    },
                    settle = {
                        curlTouch.reset(pagerState.currentPage)
                        pagerState.turnReaderPage(pagerState.currentPage, settings.pageTurnAnimation, pageTurnSpec)
                    },
                )
                selection.advance = mine
                selection.surfaceMoving = { pagerState.isScrollInProgress || curlTouch.gesture != null }
                onDispose {
                    if (selection.advance === mine) {
                        selection.advance = null
                        selection.surfaceMoving = { false }
                    }
                }
            }

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = sourceCoordinatesMatch && !paperCurl && !noAnimation,
                beyondViewportPageCount = 1,
                flingBehavior = when {
                    paperCurl -> PagerDefaults.flingBehavior(
                        pagerState,
                        snapAnimationSpec = tween(280, easing = FastOutSlowInEasing),
                    )
                    cascade -> PagerDefaults.flingBehavior(
                        pagerState,
                        snapAnimationSpec = cascadeSnapSpec,
                    )
                    else -> PagerDefaults.flingBehavior(pagerState)
                },
                overscrollEffect = if (sheetPages || noAnimation) null else androidx.compose.foundation.rememberOverscrollEffect(),
                reverseLayout = ReaderProgression.usesReversePagerLayout(
                    ready.pageProgression,
                    uiLayoutIsRtl = uiLayoutIsRtl,
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (!sourceCoordinatesMatch) {
                        Modifier
                    } else if (paperCurl) {
                        Modifier
                            .pageCurlGestures(curlTouch, pagerState, ready.pageProgression == PageProgression.RTL)
                            .paperPageSemantics(pagerState, curlTouch, ready.pageProgression == PageProgression.RTL, scope)
                    } else if (noAnimation) {
                        Modifier
                            .instantPageGestures(pagerState, ready.pageProgression == PageProgression.RTL, instantPagePosition)
                            .instantPageSemantics(pagerState, ready.pageProgression == PageProgression.RTL)
                    } else Modifier)
                    .readerGestures(
                        enabled = sourceCoordinatesMatch && !completionVisible,
                        tapGestureKey = pageTurnSpec,
                        onTapLeft = {
                            scope.launch {
                                val delta = ReaderProgression.horizontalTapDelta(
                                    leftEdge = true,
                                    progression = ready.pageProgression,
                                )
                                pagerState.turnReaderPage(
                                    pageWindow.clampPagerPage(pagerState.currentPage + delta),
                                    animation = settings.pageTurnAnimation,
                                    animationSpec = pageTurnSpec,
                                )
                            }
                        },
                        onTapRight = {
                            scope.launch {
                                val delta = ReaderProgression.horizontalTapDelta(
                                    leftEdge = false,
                                    progression = ready.pageProgression,
                                )
                                pagerState.turnReaderPage(
                                    pageWindow.clampPagerPage(pagerState.currentPage + delta),
                                    animation = settings.pageTurnAnimation,
                                    animationSpec = pageTurnSpec,
                                )
                            }
                        },
                        onTapCenter = onToggleChrome,
                        pinchHandlers = pinchHandlers,
                        brightnessHandlers = brightnessHandlers,
                    ),
            ) { pageIndex ->
                val contentPageIndex = pageWindow.contentPage(pageIndex)
                val pageContent: @Composable () -> Unit = {
                    if (contentPageIndex != null) {
                        // Both the text and its handles are captured into the
                        // same sheet, including Stack parallax and Curl folds.
                        val highlights = rememberReaderHighlights(
                            controller = selection,
                            quotes = quoteRanges,
                            quoteColors = remember(colors) { QuoteColor.entries.associateWith(colors::quoteHighlight) },
                            selectionColor = colors.selection,
                        )
                        Box(Modifier.fillMaxSize()) {
                            PageView(
                                page = pages[contentPageIndex],
                                settings = renderSettings,
                                appSettings = appSettings,
                                colors = colors,
                                topPadding = topPadding,
                                bottomPadding = bottomPadding,
                                contentWidth = renderContentWidth,
                                viewportHeight = with(density) { contentHeightPx.toDp() },
                                bookFonts = ready.bookFonts,
                                language = ready.language,
                                bookId = ready.book.id,
                                footnotes = footnotes.takeIf { sourceCoordinatesMatch },
                                searchHighlight = searchHighlight,
                                highlights = highlights,
                                toggledCollapsibleIds = toggledCollapsibleIds,
                                onToggleCollapsible = onToggleCollapsible,
                            )
                            SelectionHandles(selection, colors.accent, pageEpoch = highlights.epoch)
                            val counter = if (sheetPages && settings.showPageCounter) counterAt(contentPageIndex) else null
                            if (counter != null) {
                                // The footer belongs to this particular sheet,
                                // so it follows the turn together with the text.
                                Text(
                                    text = readerPageFooterText(
                                        counter, settings.showChapterPagesLeft, settings.showTotalPageCount,
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.pageCounterText,
                                    modifier = Modifier.align(Alignment.BottomCenter)
                                        .padding(bottom = stableInsets.calculateBottomPadding() + 10.dp),
                                )
                            }
                        }
                    } else if (pageIndex < pageWindow.firstContentPage || !completeAtBookEnd) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            ReaderLoadingNextPages(colors)
                        }
                    } else {
                        CompletionPage(
                            book = liveBook,
                            colors = colors,
                            cover = liveBook?.let(viewModel::coverFileFor),
                            readingLogEntry = viewModel.readingLogEntry.collectAsStateWithLifecycle().value,
                            saved = viewModel.finishSaved.collectAsStateWithLifecycle().value,
                            reviewState = reviewState,
                            onRatingChange = viewModel::setCompletionRating,
                            onReviewChange = viewModel::setCompletionReview,
                            onSaveReview = onSaveReview,
                            onExit = onExitReview,
                            contentPadding = completionPadding,
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding()
                                .imePadding(),
                        )
                    }
                }
                if (paperCurl) {
                    PaperPage(
                        pager = pagerState,
                        pageIndex = pageIndex,
                        rtl = ready.pageProgression == PageProgression.RTL,
                        touch = curlTouch,
                        colors = colors,
                        content = pageContent,
                    )
                } else if (cascade) {
                    CascadePage(
                        pager = pagerState,
                        pageIndex = pageIndex,
                        rtl = ready.pageProgression == PageProgression.RTL,
                        touch = curlTouch,
                        colors = colors,
                        content = pageContent,
                    )
                } else {
                    pageContent()
                }
            }

            val shownPage = pageWindow.contentPage(pagerState.currentPage)
            val settledPage = pageWindow.contentPage(pagerState.settledPage)
            val counter = if (settings.showPageCounter && shownPage != null) counterAt(shownPage) else null
            val footerText = if (counter != null) {
                readerPageFooterText(counter, settings.showChapterPagesLeft, settings.showTotalPageCount)
            } else null
            SideEffect {
                // Old complete pages and quick chapter pages remain renderable,
                // but publish counts only for the complete requested layout.
                renderedPageIndex.value = visiblePageIndex
                val settledCounter = counterAt(
                    settledPage ?: if (pagerState.settledPage < pageWindow.firstContentPage) 0 else realPageCount - 1,
                )
                pagePosition.value = settledCounter?.let { (it.currentPage - 1) to it.totalPages }
                pageFooterVisible = !sheetPages && footerText != null
                if (footerText != null) pageFooterText = footerText
            }
        }

        // Keep this outside the pager's layout key so a quick/full holder swap
        // cannot interrupt the counter's exit or flash a chapter-only total.
        if (!sheetPages) AnimatedVisibility(
            visible = pageFooterVisible,
            modifier = Modifier.align(Alignment.BottomCenter)
                .padding(bottom = stableInsets.calculateBottomPadding() + 10.dp),
            enter = if (noAnimation) EnterTransition.None else fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 3 },
            exit = if (noAnimation) ExitTransition.None else fadeOut(tween(120)) + slideOutVertically(tween(120)) { it / 3 },
        ) {
            Text(
                text = pageFooterText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.pageCounterText,
                modifier = if (pageFooterVisible) Modifier else Modifier.clearAndSetSemantics {},
            )
        }

        val calculatingPageCount = visiblePageIndex == null && pageIndexCalculation == (spec.key to layoutEnvironment)
        if (rememberDelayedReaderLoading(!matchesLayout || calculatingPageCount)) {
            LoadingIndicator(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = topPadding, end = 20.dp)
                    .size(28.dp),
            )
        }
    }
}

@Composable
private fun readerPageFooterText(
    counter: PageCounterInfo,
    showChapterPagesLeft: Boolean,
    showTotalPageCount: Boolean,
): String {
    if (!showChapterPagesLeft) return if (showTotalPageCount) {
        stringResource(R.string.reader_page_number_total, counter.currentPage, counter.totalPages)
    } else {
        stringResource(R.string.reader_page_number, counter.currentPage)
    }
    val left = counter.pagesLeftInChapter
    return if (left == 0) {
        stringResource(R.string.reader_chapter_last_page)
    } else {
        pluralStringResource(R.plurals.reader_chapter_pages_left, left, left)
    }
}

@Composable
private fun PageView(
    page: BookPage,
    settings: ReaderSettings,
    appSettings: AppSettings,
    colors: ReaderColors,
    topPadding: androidx.compose.ui.unit.Dp,
    bottomPadding: androidx.compose.ui.unit.Dp,
    contentWidth: androidx.compose.ui.unit.Dp,
    viewportHeight: androidx.compose.ui.unit.Dp,
    bookFonts: Map<String, androidx.compose.ui.text.font.FontFamily>,
    language: String?,
    bookId: String,
    footnotes: FootnoteHandler?,
    searchHighlight: String?,
    highlights: ReaderHighlights,
    toggledCollapsibleIds: Set<String> = emptySet(),
    onToggleCollapsible: (boxId: String, anchorItemIndex: Int) -> Unit = { _, _ -> },
) {
    val allowsVerticalScroll = page.parts.any(PagePart::allowsVerticalScroll)
    val overflowScroll = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = topPadding, bottom = bottomPadding)
            .then(
                if (allowsVerticalScroll) {
                    // A single table row may be taller than the viewport and
                    // cannot be split without corrupting rowspan semantics.
                    // Keep every cell reachable instead of clipping it away.
                    Modifier.verticalScroll(overflowScroll)
                } else {
                    // While settings repaginate, old splits can briefly draw
                    // with new metrics; contain them to the page boundary.
                    Modifier.clipToBounds()
                },
            ),
    ) {
        page.parts.forEach { part ->
            RenderPart(
                element = part.element,
                textOverride = part.text,
                isParagraphStart = part.isParagraphStart,
                imageHeightPx = part.imageHeightPx,
                settings = settings,
                appSettings = appSettings,
                fontSize = settings.fontSizeSp,
                colors = colors,
                contentWidth = contentWidth,
                viewportHeight = viewportHeight,
                bookFonts = bookFonts,
                language = language,
                footnotes = footnotes,
                searchHighlight = searchHighlight,
                tableLayout = part.tableLayout,
                tableRowStart = part.rowStart,
                tableRowEnd = part.rowEnd,
                tableHeaderRepeated = part.headerRepeated,
                sideBox = part.sideBox,
                floatImagePath = part.floatImagePath,
                highlights = highlights,
                itemIndex = part.itemIndex,
                // charStart is only a character offset for text parts — a
                // table part stores its row range in the very same fields.
                charStart = if (part.text != null) part.charStart.coerceAtLeast(0) else 0,
                publisherBoxes = part.publisherBoxes,
                publisherStartsElement = part.publisherStartsElement,
                publisherEndsElement = part.publisherEndsElement,
                toggledCollapsibleIds = toggledCollapsibleIds,
                onToggleCollapsible = onToggleCollapsible,
            )
        }
    }
}

// -------------------------------------------------------------------- shared

class PinchHandlers(
    val onPinch: (Float) -> Unit,
    val onPinchEnd: () -> Unit,
)

class BrightnessHandlers(
    /** delta is a fraction of full brightness (drag up → positive). */
    val onDelta: (Float) -> Unit,
)

/**
 * Tap zones (left/right/center), two-finger pinch for font size and a
 * brightness drag along the left screen edge.
 */
private fun Modifier.readerGestures(
    onTapLeft: () -> Unit,
    onTapRight: () -> Unit,
    onTapCenter: () -> Unit,
    pinchHandlers: PinchHandlers,
    brightnessHandlers: BrightnessHandlers?,
    enabled: Boolean = true,
    tapGestureKey: Any? = Unit,
): Modifier {
    if (!enabled) return this
    return this
        .pointerInput(tapGestureKey) {
            detectTapGestures { offset ->
                val width = size.width.toFloat()
                when {
                    offset.x < width * 0.22f -> onTapLeft()
                    offset.x > width * 0.78f -> onTapRight()
                    else -> onTapCenter()
                }
            }
        }
        .pointerInput(pinchHandlers) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                var zoomed = false
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.changes.count { it.pressed } >= 2) {
                        val zoom = event.calculateZoom()
                        if (zoom != 1f) {
                            pinchHandlers.onPinch(zoom)
                            zoomed = true
                            event.changes.forEach { it.consume() }
                        }
                    }
                    if (event.changes.none { it.pressed }) break
                }
                if (zoomed) pinchHandlers.onPinchEnd()
            }
        }
        .pointerInput(brightnessHandlers) {
            if (brightnessHandlers == null) return@pointerInput
            // Runs in the Initial pass so the edge drag wins over list scrolling.
            awaitEachGesture {
                val down = awaitFirstDown(
                    requireUnconsumed = false,
                    pass = PointerEventPass.Initial,
                )
                if (down.position.x > size.width * 0.12f) return@awaitEachGesture

                val slop = viewConfiguration.touchSlop
                var dragging = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    if (event.changes.count { it.pressed } > 1) break // pinch takes over
                    // Text selection runs on Initial too, one level up, and the
                    // page margin it starts in is inside this edge zone. Once it
                    // claims the gesture, the brightness is not ours to change.
                    if (change.isConsumed) break

                    val totalDx = change.position.x - down.position.x
                    val totalDy = change.position.y - down.position.y
                    if (!dragging) {
                        if (abs(totalDy) > slop && abs(totalDy) > abs(totalDx) * 1.5f) {
                            dragging = true
                        } else if (abs(totalDx) > slop) {
                            break // horizontal → let the pager/scroll have it
                        }
                    }
                    if (dragging) {
                        val dy = change.position.y - change.previousPosition.y
                        brightnessHandlers.onDelta(-dy / (size.height * 0.7f))
                        change.consume()
                    }
                }
            }
        }
}

/** Small sun pill shown near the left edge while brightness changes. */
@Composable
private fun BrightnessOverlay(
    brightness: Float?,
    visibleUntil: Long,
    colors: ReaderColors,
    modifier: Modifier = Modifier,
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(visibleUntil) {
        if (visibleUntil == 0L) return@LaunchedEffect
        visible = true
        delay((visibleUntil - System.currentTimeMillis()).coerceAtLeast(0).milliseconds)
        visible = false
    }
    AnimatedVisibility(
        visible = visible && brightness != null,
        modifier = modifier,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Surface(
            color = colors.chrome,
            contentColor = colors.onChrome,
            shape = RoundedCornerShape(20.dp),
            shadowElevation = 4.dp,
            modifier = Modifier.padding(start = 20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Icon(
                    Icons.Rounded.WbSunny,
                    contentDescription = null,
                    tint = colors.accent,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${(brightnessPosition(brightness ?: 0f) * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

/** Renders one element (or a paginated fragment of it). */
@Composable
internal fun RenderPart(
    element: ContentElement,
    textOverride: androidx.compose.ui.text.AnnotatedString?,
    isParagraphStart: Boolean,
    imageHeightPx: Int?,
    settings: ReaderSettings,
    appSettings: AppSettings,
    fontSize: Float,
    colors: ReaderColors,
    contentWidth: androidx.compose.ui.unit.Dp,
    bookFonts: Map<String, androidx.compose.ui.text.font.FontFamily> = emptyMap(),
    language: String? = null,
    footnotes: FootnoteHandler? = null,
    searchHighlight: String? = null,
    /** Selection/quote painting — null outside the reader (previews). */
    highlights: ReaderHighlights? = null,
    /** Flat element index this part belongs to, for selection anchors. */
    itemIndex: Int = -1,
    /** Where this part's text starts inside the element (paged splits). */
    charStart: Int = 0,
    tableLayout: TableLayout? = null,
    tableRowStart: Int = -1,
    tableRowEnd: Int = -1,
    tableHeaderRepeated: Boolean = false,
    sideBox: SideBoxSpec? = null,
    floatImagePath: String? = null,
    publisherBoxes: List<ReaderPublisherBox> = emptyList(),
    publisherFloat: ReaderPublisherFloat? = null,
    publisherStartsElement: Boolean = true,
    publisherEndsElement: Boolean = true,
    /** Reading viewport for publisher vh image limits in scrolling mode. */
    viewportHeight: androidx.compose.ui.unit.Dp? = null,
    /** Shared collapsible fold-toggle state (`CALLOUT`, `DETAILS`, `PROPERTIES`). */
    toggledCollapsibleIds: Set<String> = emptySet(),
    /** Shared collapsible toggle callback (anchorItemIndex preserves paged reading position). */
    onToggleCollapsible: ((boxId: String, anchorItemIndex: Int) -> Unit)? = null,
    /** Optional explicit collapsed header id supplied by paginated `PagePart`. */
    collapsedBoxId: String? = null,
) {
    val density = LocalDensity.current
    val viewportHeightPx = with(density) { viewportHeight?.roundToPx() }
    val columnWidthPx = with(density) { contentWidth.roundToPx() }
    val inlineMeasurer = rememberTextMeasurer()
    val fittingWidths = remember(inlineMeasurer, density, settings, fontSize, bookFonts, language) {
        PublisherInlineWidthResolver(inlineMeasurer, density, settings, fontSize, bookFonts, language)
    }
    val fontSize = remember(publisherBoxes, columnWidthPx, fittingWidths) {
        fittingWidths.fittedFontSize(publisherBoxes, columnWidthPx)
    }
    val inlineWidths = remember(fittingWidths, fontSize) { fittingWidths.atFontSize(fontSize) }
    val fontSizePx = with(density) { fontSize.sp.toPx() }
    val (vTop, vBottom) = ReaderMetrics.verticalPaddings(element, fontSize, settings.bookStyles)
    val boxGeometry = remember(
        publisherBoxes,
        columnWidthPx,
        fontSizePx,
        publisherStartsElement,
        publisherEndsElement,
        settings.bookStyles,
        inlineWidths,
        viewportHeightPx,
    ) {
        publisherBoxGeometry(
            boxes = publisherBoxes,
            columnWidthPx = columnWidthPx,
            fontSizePx = fontSizePx,
            partStartsElement = publisherStartsElement,
            partEndsElement = publisherEndsElement,
            enabled = settings.bookStyles,
            inlineWidths = inlineWidths,
            viewportHeightPx = viewportHeightPx,
        )
    }
    val semanticFrameBoxes = remember(publisherBoxes) { publisherBoxes.markdownSemanticFrameBoxes() }
    val codeBlockBox = remember(publisherBoxes) { publisherBoxes.markdownCodeBlockBox() }
    val startingHeaderBox = remember(publisherBoxes, publisherStartsElement) {
        publisherBoxes.startingMarkdownHeaderBox(publisherStartsElement)
    }
    val semanticContentInsets = remember(semanticFrameBoxes, density) {
        computeMarkdownFrameContentInsetsPx(semanticFrameBoxes.size, density)
    }
    val effectiveBoxLeftPx = if (semanticFrameBoxes.isNotEmpty()) {
        maxOf(boxGeometry.contentLeftPx, semanticContentInsets.first)
    } else {
        boxGeometry.contentLeftPx
    }
    val effectiveBoxRightPx = if (semanticFrameBoxes.isNotEmpty()) {
        minOf(
            boxGeometry.contentRightPx,
            (columnWidthPx - semanticContentInsets.second).coerceAtLeast(effectiveBoxLeftPx + 1),
        )
    } else {
        boxGeometry.contentRightPx
    }
    val effectiveBoxContentWidthPx = (effectiveBoxRightPx - effectiveBoxLeftPx).coerceAtLeast(1)
    val boxContentWidth = with(density) { effectiveBoxContentWidthPx.toDp() }
    val (startInset, endInset) =
        ReaderMetrics.horizontalInsets(element, boxContentWidth, fontSize)
    val (leftInset, _) =
        ReaderMetrics.physicalHorizontalInsets(element, boxContentWidth, fontSize)
    val basePadding = ReaderMetrics.horizontalPadding(settings)
    val publisherLeftInset = with(density) { effectiveBoxLeftPx.toDp() }
    val publisherTopInset = with(density) { boxGeometry.topInsetPx.toDp() }
    val publisherBottomInset = with(density) { boxGeometry.bottomInsetPx.toDp() }
    val leftPadding = basePadding + publisherLeftInset + leftInset
    val semanticBottomPadding = if (semanticFrameBoxes.isNotEmpty() &&
        publisherEndsElement &&
        semanticFrameBoxes.any { it.endsAtElement }
    ) {
        MARKDOWN_FRAME_BOTTOM_CONTENT_PAD_DP + MARKDOWN_FRAME_OUTER_GAP_DP
    } else {
        0.dp
    }
    val effectiveVTop = vTop + publisherTopInset
    val effectiveVBottom = vBottom + publisherBottomInset + semanticBottomPadding
    val publisherOwnsBackground = settings.bookStyles &&
        hasPublisherBoxBackground(publisherBoxes)
    val innermostSemanticBackground = semanticFrameBoxes.lastOrNull()?.boxMeta?.let { meta ->
        when (meta.kind) {
            MarkdownBoxKind.CALLOUT -> colors.markdownCallout(meta.calloutType).background
            MarkdownBoxKind.DETAILS -> colors.embedCardBackground
            else -> null
        }
    }
    val surroundingBackground = innermostSemanticBackground ?: if (settings.bookStyles) {
        publisherBoxEffectiveBackground(publisherBoxes, colors.background)
    } else {
        colors.background
    }

    val actuallyInvert = appSettings.autoInvertImages && appSettings.theme == AppTheme.OLED
    val publisherInk = publisherColorPair(
        block = when (element) {
            is ContentElement.Paragraph -> element.block
            is ContentElement.Heading -> element.block
            is ContentElement.Table -> element.block
            else -> null
        },
        enabled = settings.bookStyles,
        defaultForeground = colors.text,
        surroundingBackground = surroundingBackground,
        backgroundAlreadyApplied = publisherOwnsBackground,
    ).foreground

    // The text gets the EXACT pixel width pagination measured with. Sizing
    // it with fillMaxWidth + paddings rounds every inset separately and can
    // end up 1px narrower — a word then wraps to an extra line only on
    // screen and the page bottom gets clipped.
    val exactTextWidth = with(density) {
        (effectiveBoxContentWidthPx - startInset.roundToPx() - endInset.roundToPx())
            .coerceAtLeast(1)
            .toDp()
    }

    // The book surface owns a deterministic physical coordinate system even
    // when Android's UI locale is RTL. The direct child remains full-width,
    // so an ambient RTL LazyColumn cannot cross-axis-align a narrow paragraph
    // to the opposite edge; paragraph TextDirection still comes from the book.
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr,
        LocalReaderColors provides colors,
    ) {
        val propertiesBox = publisherBoxes.firstOrNull { it.boxMeta?.kind == MarkdownBoxKind.PROPERTIES }
        if (propertiesBox != null) {
            if (!settings.showMarkdownProperties) return@CompositionLocalProvider
            val meta = propertiesBox.boxMeta
            if (meta != null && meta.properties.isNotEmpty()) {
                if (propertiesBox.startsAtElement && publisherStartsElement) {
                    val isPropertiesCollapsed = propertiesBox.id == collapsedBoxId ||
                        propertiesBox.isMarkdownCollapsed(toggledCollapsibleIds)
                    MarkdownPropertiesCard(
                        boxId = propertiesBox.id,
                        meta = meta,
                        colors = colors,
                        horizontalPadding = basePadding,
                        onTagClick = footnotes?.onMarkdownTag,
                        expanded = !isPropertiesCollapsed,
                        onToggle = if (onToggleCollapsible != null) {
                            { onToggleCollapsible(propertiesBox.id, itemIndex) }
                        } else {
                            null
                        },
                    )
                }
                return@CompositionLocalProvider
            }
        }

        val embedBox = publisherBoxes.firstOrNull { it.boxMeta?.kind == MarkdownBoxKind.EMBED_CARD }
        if (embedBox != null) {
            val meta = embedBox.boxMeta
            if (meta != null) {
                if (embedBox.startsAtElement && publisherStartsElement) {
                    val uriHandler = LocalUriHandler.current
                    val fallbackLabel = (element as? ContentElement.Paragraph)?.text?.text?.takeIf { it.isNotBlank() }
                    MarkdownEmbedCard(
                        meta = meta,
                        fallbackLabel = fallbackLabel,
                        colors = colors,
                        horizontalPadding = basePadding,
                        onOpenWebUrl = { url -> runCatching { uriHandler.openUri(url) } },
                    )
                }
                return@CompositionLocalProvider
            }
        }

        val columnLeftPx = with(density) { basePadding.toPx() }
        if (startingHeaderBox != null) {
            val headerMeta = startingHeaderBox.boxMeta
            if (headerMeta != null) {
                val isCollapsed = startingHeaderBox.id == collapsedBoxId ||
                    startingHeaderBox.isMarkdownCollapsed(toggledCollapsibleIds)
                val headerDepth = (semanticFrameBoxes.size - 1).coerceIn(0, MAX_MARKDOWN_NESTED_INSET_DEPTH)
                val headerStartPad = basePadding + MARKDOWN_NESTED_STEP_LEFT_DP * headerDepth
                val headerEndPad = basePadding + MARKDOWN_NESTED_STEP_RIGHT_DP * headerDepth
                val toggleHandler: (() -> Unit)? = if (headerMeta.collapsible && onToggleCollapsible != null) {
                    { onToggleCollapsible(startingHeaderBox.id, itemIndex) }
                } else {
                    null
                }
                val resolvedTitle = remember(headerMeta, element) {
                    resolveMarkdownBoxHeaderTitle(headerMeta, element)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawMarkdownSemanticFrames(
                            frames = semanticFrameBoxes,
                            colors = colors,
                            columnLeftPx = columnLeftPx,
                            columnWidthPx = columnWidthPx.toFloat(),
                            partStartsElement = publisherStartsElement,
                            partEndsElement = publisherEndsElement,
                            collapsedHeaderBoxId = if (isCollapsed) startingHeaderBox.id else null,
                        ),
                ) {
                    when (headerMeta.kind) {
                        MarkdownBoxKind.CALLOUT -> MarkdownCalloutHeader(
                            meta = headerMeta,
                            title = resolvedTitle,
                            colors = colors,
                            startPadding = headerStartPad,
                            endPadding = headerEndPad,
                            topOuterGap = if (headerDepth == 0) MARKDOWN_FRAME_OUTER_GAP_DP else MARKDOWN_NESTED_TOP_GAP_DP,
                            bottomOuterGap = if ((startingHeaderBox.endsAtElement && publisherEndsElement) || isCollapsed) {
                                MARKDOWN_FRAME_OUTER_GAP_DP
                            } else {
                                0.dp
                            },
                            isCollapsed = isCollapsed,
                            onToggle = toggleHandler,
                            footnotes = footnotes,
                            searchHighlight = searchHighlight,
                            highlights = highlights,
                            itemIndex = itemIndex,
                            charStart = charStart,
                            invertImages = actuallyInvert,
                            bookFonts = bookFonts,
                            publisherStyles = settings.bookStyles,
                        )

                        MarkdownBoxKind.DETAILS -> MarkdownDetailsHeader(
                            meta = headerMeta,
                            title = resolvedTitle,
                            colors = colors,
                            startPadding = headerStartPad,
                            endPadding = headerEndPad,
                            topOuterGap = if (headerDepth == 0) MARKDOWN_FRAME_OUTER_GAP_DP else MARKDOWN_NESTED_TOP_GAP_DP,
                            bottomOuterGap = if ((startingHeaderBox.endsAtElement && publisherEndsElement) || isCollapsed) {
                                MARKDOWN_FRAME_OUTER_GAP_DP
                            } else {
                                0.dp
                            },
                            isCollapsed = isCollapsed,
                            onToggle = toggleHandler,
                            footnotes = footnotes,
                            searchHighlight = searchHighlight,
                            highlights = highlights,
                            itemIndex = itemIndex,
                            charStart = charStart,
                            invertImages = actuallyInvert,
                            bookFonts = bookFonts,
                            publisherStyles = settings.bookStyles,
                        )

                        else -> Unit
                    }
                }
                return@CompositionLocalProvider
            }
        }

        if (codeBlockBox != null) {
            val codeMeta = codeBlockBox.boxMeta
            if (codeMeta != null) {
                val frameModifier = if (semanticFrameBoxes.isNotEmpty()) {
                    Modifier.drawMarkdownSemanticFrames(
                        frames = semanticFrameBoxes,
                        colors = colors,
                        columnLeftPx = columnLeftPx,
                        columnWidthPx = columnWidthPx.toFloat(),
                        partStartsElement = publisherStartsElement,
                        partEndsElement = publisherEndsElement,
                        collapsedHeaderBoxId = null,
                    )
                } else {
                    Modifier
                }
                val codeStartPad = if (semanticFrameBoxes.isNotEmpty()) {
                    basePadding + with(density) { semanticContentInsets.first.toDp() }
                } else {
                    basePadding
                }
                val codeEndPad = if (semanticFrameBoxes.isNotEmpty()) {
                    basePadding + with(density) { semanticContentInsets.second.toDp() }
                } else {
                    basePadding
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(frameModifier)
                        .padding(
                            start = codeStartPad,
                            end = codeEndPad,
                            top = if (codeBlockBox.startsAtElement && publisherStartsElement) 6.dp else 0.dp,
                            bottom = (if (codeBlockBox.endsAtElement && publisherEndsElement) 6.dp else 0.dp) +
                                semanticBottomPadding,
                        ),
                ) {
                    MarkdownCodeBlock(
                        element = element,
                        textOverride = textOverride,
                        meta = codeMeta,
                        drawTop = codeBlockBox.startsAtElement && publisherStartsElement,
                        drawBottom = codeBlockBox.endsAtElement && publisherEndsElement,
                        settings = settings,
                        fontSize = fontSize,
                        colors = colors,
                        bookFonts = bookFonts,
                        language = language,
                        searchHighlight = searchHighlight,
                        highlights = highlights,
                        itemIndex = itemIndex,
                        charStart = charStart,
                        invertImages = actuallyInvert,
                    )
                }
                return@CompositionLocalProvider
            }
        }

        val renderElementBox: @Composable () -> Unit = {
        Box(
            Modifier
                .fillMaxWidth()
                .drawPublisherBoxes(boxGeometry, columnLeftPx, fontSizePx, publisherInk),
        ) {
            when (element) {
        is ContentElement.Paragraph -> {
            // A float rendered as a plain block image above its paragraph
            // (publisher formatting off) — its own synthesized page part.
            if (floatImagePath != null) {
                val maxImageHeightPx = with(density) { ReaderMetrics.maxImageHeight.roundToPx() }
                val resolvedFloatHeightPx = imageHeightPx ?: remember(
                    floatImagePath, columnWidthPx, maxImageHeightPx,
                ) {
                    plainFloatImageHeightPx(
                        path = floatImagePath,
                        contentWidthPx = columnWidthPx,
                        maxHeightPx = maxImageHeightPx,
                    )
                }
                AsyncImage(
                    model = rememberReaderImageRequest(floatImagePath, columnWidthPx, resolvedFloatHeightPx),
                    contentDescription = element.block?.floatImage?.altText,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = basePadding, vertical = 12.dp)
                        .height(with(density) { resolvedFloatHeightPx.toDp() })
                        .imageInvertFilter(actuallyInvert),
                )
                return@Box
            }

            val defaultTextColor = when (element.style) {
                ParagraphStyle.QUOTE -> colors.secondaryText
                else -> colors.text
            }
            val colorPair = publisherColorPair(
                element.block,
                settings.bookStyles,
                defaultTextColor,
                surroundingBackground,
                backgroundAlreadyApplied = publisherOwnsBackground,
            )
            val linkColor = readableReaderForeground(colors.accent, colorPair.effectiveBackground)
            fun decorated(raw: androidx.compose.ui.text.AnnotatedString) =
                raw.withPublisherColors(settings.bookStyles, colorPair)
                    .withFootnoteLinks(linkColor, footnotes)
                    .withSearchHighlight(searchHighlight, colors.accent.copy(alpha = 0.3f))

            // Paged mode: a stored side-box composite part (drop cap/float).
            if (sideBox != null && textOverride != null) {
                val besideDisplay = remember(
                    textOverride, settings.bookStyles, colorPair,
                    colors, footnotes, searchHighlight,
                ) { decorated(textOverride) }
                SideBoxComposite(
                    element = element,
                    sideBox = sideBox,
                    besideText = besideDisplay,
                    settings = settings,
                    fontSize = fontSize,
                    bookFonts = bookFonts,
                    language = language,
                    colors = colors,
                    surroundingBackground = surroundingBackground,
                    publisherBackgroundAlreadyApplied = publisherOwnsBackground,
                    totalWidthPx = with(LocalDensity.current) { exactTextWidth.roundToPx() },
                    invertImages = actuallyInvert,
                    highlights = highlights,
                    itemIndex = itemIndex,
                    footnotes = footnotes,
                    searchHighlight = searchHighlight,
                    modifier = Modifier.absolutePadding(
                        left = leftPadding,
                        top = effectiveVTop,
                        bottom = effectiveVBottom,
                    ).then(
                        colorPair.background
                            ?.takeUnless { publisherOwnsBackground }
                            ?.let { Modifier.background(it) }
                            ?: Modifier,
                    ),
                )
                return@Box
            }

            // Scroll mode: plan the composite locally (whole paragraph in
            // one item — composite plus the full-width remainder below it).
            val isScrollMode = textOverride == null
            if (isScrollMode) {
                val scrollMeasurer = rememberTextMeasurer(cacheSize = 0)
                val density = LocalDensity.current
                val widthPx = with(density) { exactTextWidth.roundToPx() }
                val plan = remember(
                    element,
                    publisherFloat,
                    widthPx,
                    viewportHeightPx,
                    density.density,
                    density.fontScale,
                    settings,
                    fontSize,
                    language,
                    bookFonts,
                ) {
                    planSideBox(
                        element, scrollMeasurer, density, settings, fontSize,
                        bookFonts, language, widthPx,
                        publisherFloat = publisherFloat,
                        viewportHeightPx = viewportHeightPx,
                    )
                }
                val floatBlock = element.block?.floatImage
                    ?.takeIf { !settings.bookStyles }
                if (plan != null || floatBlock != null) {
                    Column(
                        Modifier
                            .absolutePadding(
                                left = leftPadding,
                                top = effectiveVTop,
                                bottom = effectiveVBottom,
                            )
                            .width(exactTextWidth)
                            .then(
                                colorPair.background
                                    ?.takeUnless { publisherOwnsBackground }
                                    ?.let { Modifier.background(it) }
                                    ?: Modifier,
                            ),
                    ) {
                        if (floatBlock != null) {
                            val maxImageHeightPx = with(density) { ReaderMetrics.maxImageHeight.roundToPx() }
                            val floatHeightPx = remember(
                                floatBlock.path, widthPx, maxImageHeightPx,
                            ) {
                                plainFloatImageHeightPx(
                                    path = floatBlock.path,
                                    contentWidthPx = widthPx,
                                    maxHeightPx = maxImageHeightPx,
                                )
                            }
                            AsyncImage(
                                model = rememberReaderImageRequest(floatBlock.path, widthPx, floatHeightPx),
                                contentDescription = floatBlock.altText,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .width(exactTextWidth)
                                    .padding(bottom = 12.dp)
                                    .height(with(density) { floatHeightPx.toDp() })
                                    .imageInvertFilter(actuallyInvert),
                            )
                        }
                        if (plan != null) {
                            val capLen = plan.capText?.length ?: 0
                            val beside = remember(
                                element, plan, settings.bookStyles, colorPair,
                                colors, footnotes, searchHighlight,
                            ) {
                                decorated(element.text.subSequence(capLen, plan.besideEndChar))
                            }
                            SideBoxComposite(
                                element = element,
                                sideBox = plan,
                                besideText = beside,
                                settings = settings,
                                fontSize = fontSize,
                                bookFonts = bookFonts,
                                language = language,
                                colors = colors,
                                surroundingBackground = surroundingBackground,
                                publisherBackgroundAlreadyApplied = publisherOwnsBackground,
                                totalWidthPx = widthPx,
                                invertImages = actuallyInvert,
                                highlights = highlights,
                                itemIndex = itemIndex,
                                footnotes = footnotes,
                                searchHighlight = searchHighlight,
                            )
                            if (plan.besideEndChar < element.text.length) {
                                val remainder = remember(
                                    element, plan, settings.bookStyles, colorPair,
                                    colors, footnotes, searchHighlight,
                                ) {
                                    decorated(
                                        element.text.subSequence(
                                            plan.besideEndChar, element.text.length,
                                        ),
                                    )
                                }
                                val remainderBidi = remember(remainder) {
                                    BidiLayoutText.of(remainder)
                                }
                                val tail = rememberTextFragment(
                                    highlights, itemIndex,
                                    charStart = plan.besideEndChar,
                                    length = element.text.length - plan.besideEndChar,
                                    bidi = remainderBidi,
                                )
                                ReaderText(
                                    text = remainderBidi.display,
                                    style = ReaderMetrics
                                        .textStyle(
                                            element, settings, fontSize,
                                            isParagraphStart = false,
                                            bookFonts = bookFonts,
                                            language = language,
                                        )
                                        .copy(color = colorPair.foreground),
                                    onTextLayout = { tail?.layout = it },
                                    modifier = Modifier
                                        .width(exactTextWidth)
                                        .readerHighlights(tail, highlights),
                                    invertImages = actuallyInvert, bookFonts = bookFonts,
                    publisherStyles = settings.bookStyles, maxWidthPx = with(density) { exactTextWidth.roundToPx() },
                                )
                            }
                        } else {
                            val whole = remember(
                                element, settings.bookStyles, colorPair,
                                colors, footnotes, searchHighlight,
                            ) {
                                decorated(element.text)
                            }
                            val wholeBidi = remember(whole) { BidiLayoutText.of(whole) }
                            val fragment = rememberTextFragment(
                                highlights, itemIndex, charStart = 0, length = element.text.length,
                                bidi = wholeBidi,
                            )
                            ReaderText(
                                text = wholeBidi.display,
                                style = ReaderMetrics
                                    .textStyle(
                                        element, settings, fontSize,
                                        isParagraphStart, bookFonts, language,
                                    )
                                    .copy(color = colorPair.foreground),
                                onTextLayout = { fragment?.layout = it },
                                modifier = Modifier
                                    .width(exactTextWidth)
                                    .readerHighlights(fragment, highlights),
                                invertImages = actuallyInvert, bookFonts = bookFonts,
                    publisherStyles = settings.bookStyles, maxWidthPx = with(density) { exactTextWidth.roundToPx() },
                            )
                        }
                    }
                    return@Box
                }
            }

            val raw = textOverride ?: element.text
            val decoratedDisplay = remember(
                raw, settings.bookStyles, colorPair, colors, footnotes, searchHighlight,
            ) {
                decorated(raw)
            }
            val bidiDisplay = remember(decoratedDisplay) {
                BidiLayoutText.of(decoratedDisplay)
            }
            val display = bidiDisplay.display
            val fragment = rememberTextFragment(
                highlights, itemIndex, charStart, raw.length, bidiDisplay,
            )
            ReaderText(
                text = display,
                style = ReaderMetrics
                    .textStyle(element, settings, fontSize, isParagraphStart, bookFonts, language)
                    .withPublisherHangingIndent(boxGeometry, density, isParagraphStart)
                    .copy(color = colorPair.foreground),
                onTextLayout = { fragment?.layout = it },
                modifier = Modifier
                    .absolutePadding(
                        left = leftPadding,
                        top = effectiveVTop,
                        bottom = effectiveVBottom,
                    )
                    .width(exactTextWidth)
                    .then(
                        colorPair.background
                            ?.takeUnless { publisherOwnsBackground }
                            ?.let { Modifier.background(it) }
                            ?: Modifier,
                    )
                    .readerHighlights(fragment, highlights),
                invertImages = actuallyInvert, bookFonts = bookFonts,
                    publisherStyles = settings.bookStyles, maxWidthPx = with(density) { exactTextWidth.roundToPx() },
            )
        }

        is ContentElement.Heading -> {
            val raw = textOverride ?: element.styledText
            val colorPair = publisherColorPair(
                element.block,
                settings.bookStyles,
                colors.text,
                surroundingBackground,
                backgroundAlreadyApplied = publisherOwnsBackground,
            )
            val linkColor = readableReaderForeground(colors.accent, colorPair.effectiveBackground)
            val decoratedDisplay = remember(
                raw, settings.bookStyles, colorPair, linkColor, footnotes, searchHighlight, colors.accent,
            ) {
                raw.withPublisherColors(settings.bookStyles, colorPair)
                    .withFootnoteLinks(linkColor, footnotes)
                    .withSearchHighlight(searchHighlight, colors.accent.copy(alpha = 0.3f))
            }
            val bidiDisplay = remember(decoratedDisplay) {
                BidiLayoutText.of(decoratedDisplay)
            }
            val display = bidiDisplay.display
            val fragment = rememberTextFragment(
                highlights, itemIndex, charStart, raw.length, bidiDisplay,
            )
            ReaderText(
                text = display,
                style = ReaderMetrics
                    .textStyle(element, settings, fontSize, isParagraphStart, bookFonts, language)
                    .withPublisherHangingIndent(boxGeometry, density, isParagraphStart)
                    .copy(color = colorPair.foreground),
                onTextLayout = { fragment?.layout = it },
                modifier = Modifier
                    .absolutePadding(
                        left = leftPadding,
                        top = effectiveVTop,
                        bottom = effectiveVBottom,
                    )
                    .width(exactTextWidth)
                    .then(
                        colorPair.background
                            ?.takeUnless { publisherOwnsBackground }
                            ?.let { Modifier.background(it) }
                            ?: Modifier,
                    )
                    .readerHighlights(fragment, highlights),
                invertImages = actuallyInvert, bookFonts = bookFonts,
                    publisherStyles = settings.bookStyles, maxWidthPx = with(density) { exactTextWidth.roundToPx() },
            )
        }

        is ContentElement.Image -> {
            val imageAppearance = publisherImageAppearance(
                element, settings.bookStyles, surroundingBackground, publisherInk, actuallyInvert,
            )
            val availableImageWidthPx = with(density) { exactTextWidth.roundToPx() }
            val publisherOwnsImageWidth = publisherBoxesOwnImageWidth(
                publisherBoxes,
                settings.bookStyles,
            )
            val maxImageHeightPx = with(density) { ReaderMetrics.maxImageHeight.roundToPx() }
            val effectiveViewportHeightPx = viewportHeightPx.takeIf { settings.bookStyles }
            val (displayImageWidthPx, displayImageHeightPx) = remember(
                element,
                availableImageWidthPx,
                fontSizePx,
                maxImageHeightPx,
                publisherOwnsImageWidth,
                effectiveViewportHeightPx,
                imageHeightPx,
            ) {
                val w = imageWidthPx(
                    element = element,
                    contentWidthPx = availableImageWidthPx,
                    fontSizePx = fontSizePx,
                    publisherOwnsWidth = publisherOwnsImageWidth,
                )
                val h = imageHeightPx ?: com.example.frogreader.ui.reader.imageHeightPx(
                    element = element,
                    contentWidthPx = availableImageWidthPx,
                    fontSizePx = fontSizePx,
                    maxHeightPx = maxImageHeightPx,
                    publisherOwnsWidth = publisherOwnsImageWidth,
                    viewportHeightPx = effectiveViewportHeightPx,
                )
                w to h
            }
            // Percentage-width block images are centered in their containing
            // publisher box. Full-width artwork is unchanged.
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .absolutePadding(
                        left = leftPadding,
                        top = effectiveVTop,
                        bottom = effectiveVBottom,
                    )
                    .width(exactTextWidth),
            ) {
                // No corner rounding: an illustration or a map is the book's
                // own artwork and must arrive exactly as authored.
                AsyncImage(
                    model = rememberReaderImageRequest(
                        path = element.path,
                        widthPx = displayImageWidthPx,
                        heightPx = displayImageHeightPx,
                    ),
                    contentDescription = element.altText,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .width(with(density) { displayImageWidthPx.toDp() })
                        .height(with(density) { displayImageHeightPx.coerceAtLeast(1).toDp() })
                        .then(imageAppearance.background?.let { Modifier.background(it) } ?: Modifier)
                        .imageInvertFilter(imageAppearance.invert),
                )
            }
        }

        ContentElement.Divider -> Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = effectiveVTop, bottom = effectiveVBottom),
            contentAlignment = Alignment.Center,
        ) {
            HorizontalDivider(
                color = colors.secondaryText.copy(alpha = 0.4f),
                modifier = Modifier.width(96.dp),
            )
        }

        is ContentElement.Spacer -> Spacer(
            Modifier.height(
                ReaderMetrics.spacerHeight(element, fontSize) +
                    effectiveVTop + effectiveVBottom,
            ),
        )

        is ContentElement.Table -> {
            // Paged mode delivers the measured layout with the part; scroll
            // mode measures once locally (no page-fit contract there).
            val scrollMeasurer = rememberTextMeasurer(cacheSize = 0)
            val density = LocalDensity.current
            val widthPx = effectiveBoxContentWidthPx
            val layout = tableLayout ?: remember(
                element,
                widthPx,
                density.density,
                density.fontScale,
                settings,
                fontSize,
                language,
                bookFonts,
            ) {
                measureTableLayout(
                    element, scrollMeasurer, density, settings,
                    fontSize, widthPx, language, bookFonts,
                )
            }
            val centeredTableInset = if (settings.bookStyles && publisherBoxes.lastOrNull()?.style?.horizontalAlign ==
                com.example.frogreader.data.model.PublisherBoxAlign.CENTER) {
                with(density) { ((widthPx - layout.tableWidthPx).coerceAtLeast(0) / 2f).toDp() }
            } else 0.dp
            TableBlock(
                table = element,
                layout = layout,
                rowStart = if (tableRowStart >= 0) tableRowStart else 0,
                rowEnd = if (tableRowEnd >= 0) tableRowEnd else element.rows.size,
                headerRepeated = tableHeaderRepeated,
                settings = settings,
                fontSize = fontSize,
                language = language,
                bookFonts = bookFonts,
                invertImages = actuallyInvert,
                footnotes = footnotes,
                searchHighlight = searchHighlight,
                colors = colors,
                surroundingBackground = surroundingBackground,
                publisherBackgroundAlreadyApplied = publisherOwnsBackground,
                highlights = highlights,
                itemIndex = itemIndex,
                viewportWidthPx = widthPx,
                modifier = Modifier.absolutePadding(
                    left = basePadding + publisherLeftInset + centeredTableInset,
                    top = effectiveVTop,
                    bottom = effectiveVBottom,
                ).then(
                    publisherColorPair(
                        element.block,
                        settings.bookStyles,
                        colors.text,
                        surroundingBackground,
                        backgroundAlreadyApplied = publisherOwnsBackground,
                    ).background
                        ?.takeUnless { publisherOwnsBackground }
                        ?.let { Modifier.background(it) }
                        ?: Modifier,
                ),
            )
            }
        }
    }
        }
        if (semanticFrameBoxes.isNotEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .drawMarkdownSemanticFrames(
                        frames = semanticFrameBoxes,
                        colors = colors,
                        columnLeftPx = columnLeftPx,
                        columnWidthPx = columnWidthPx.toFloat(),
                        partStartsElement = publisherStartsElement,
                        partEndsElement = publisherEndsElement,
                        collapsedHeaderBoxId = null,
                    ),
            ) {
                renderElementBox()
            }
        } else {
            renderElementBox()
        }
}
}

/** True when [target] is a safe HTTP/HTTPS URL that an embed card can open externally. */
internal fun isWebEmbedUrl(target: String?): Boolean {
    val trimmed = target?.trim() ?: return false
    return trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.startsWith("http://", ignoreCase = true)
}

internal fun markdownEmbedKindLabel(kind: String?): String = when (kind?.trim()?.lowercase()) {
    "note" -> "Note"
    "pdf" -> "PDF"
    "audio" -> "Audio"
    "video" -> "Video"
    "canvas" -> "Canvas"
    "base" -> "Base"
    "query" -> "Query"
    "web" -> "Web"
    else -> "Attachment"
}

private fun markdownEmbedKindIcon(kind: String?): ImageVector = when (kind?.trim()?.lowercase()) {
    "note" -> Icons.Rounded.Description
    "pdf" -> Icons.Rounded.PictureAsPdf
    "audio" -> Icons.Rounded.AudioFile
    "video" -> Icons.Rounded.VideoFile
    "canvas" -> Icons.Rounded.Dashboard
    "base" -> Icons.Rounded.TableChart
    "query" -> Icons.AutoMirrored.Rounded.ManageSearch
    "web" -> Icons.Rounded.Language
    else -> Icons.Rounded.AttachFile
}

/** Restrained YAML frontmatter Properties card styled purely from [ReaderColors]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarkdownPropertiesCard(
    boxId: String,
    meta: MarkdownBoxMeta,
    colors: ReaderColors,
    horizontalPadding: Dp,
    onTagClick: ((String) -> Unit)?,
    expanded: Boolean = !meta.defaultFolded,
    onToggle: (() -> Unit)? = null,
) {
    var localExpanded by remember(boxId, meta.defaultFolded) { mutableStateOf(!meta.defaultFolded) }
    val isExpanded = if (onToggle != null) expanded else localExpanded
    val handleToggle: () -> Unit = {
        if (onToggle != null) {
            onToggle()
        } else {
            localExpanded = !localExpanded
        }
    }
    val shape = RoundedCornerShape(12.dp)
    Surface(
        color = colors.propertiesBackground,
        contentColor = colors.text,
        shape = shape,
        border = BorderStroke(1.dp, colors.propertiesBorder),
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 6.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (meta.collapsible) {
                            Modifier
                                .semantics {
                                    stateDescription = if (isExpanded) "Expanded" else "Collapsed"
                                }
                                .clickable(role = Role.Button, onClick = handleToggle)
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = colors.propertiesKeyText,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = meta.title?.text?.takeIf { it.isNotBlank() } ?: "Properties",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.propertiesKeyText,
                    modifier = Modifier.weight(1f),
                )
                if (meta.collapsible) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = colors.propertiesKeyText,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (isExpanded) {
                HorizontalDivider(color = colors.propertiesBorder, thickness = 1.dp)
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    meta.properties.forEach { entry ->
                        MarkdownPropertyRow(
                            entry = entry,
                            colors = colors,
                            onTagClick = onTagClick,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarkdownPropertyRow(
    entry: MarkdownPropertyEntry,
    colors: ReaderColors,
    onTagClick: ((String) -> Unit)?,
) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = entry.key,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = colors.propertiesKeyText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .width(104.dp)
                .padding(end = 10.dp, top = 2.dp),
        )
        val kind = entry.valueType.trim().lowercase()
        when (kind) {
            "tags" -> {
                val tokens = entry.value.split(',', '\n')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                if (tokens.isEmpty()) {
                    Text(
                        text = entry.value,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.text,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        tokens.forEach { rawTag ->
                            val displayTag = if (rawTag.startsWith("#")) rawTag else "#$rawTag"
                            Surface(
                                color = colors.tagPillBackground,
                                contentColor = colors.tagPillText,
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, colors.tagPillBorder),
                                tonalElevation = 0.dp,
                                modifier = Modifier.then(
                                    if (onTagClick != null) {
                                        Modifier.clickable(role = Role.Button) { onTagClick(rawTag) }
                                    } else {
                                        Modifier
                                    },
                                ),
                            ) {
                                Text(
                                    text = displayTag,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.tagPillText,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }

            "list" -> {
                val items = entry.value.split(',', '\n')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                if (items.isEmpty()) {
                    Text(
                        text = entry.value,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.text,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        items.forEach { chip ->
                            Surface(
                                color = colors.control,
                                contentColor = colors.text,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, colors.propertiesBorder),
                                tonalElevation = 0.dp,
                            ) {
                                Text(
                                    text = chip,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.text,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }

            else -> {
                Text(
                    text = entry.value,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (kind == "link") colors.unresolvedLinkText else colors.text,
                    modifier = Modifier.weight(1f).padding(top = 2.dp),
                )
            }
        }
    }
}

/** Compact fallback card for deferred Obsidian attachments and external embeds. */
@Composable
private fun MarkdownEmbedCard(
    meta: MarkdownBoxMeta,
    fallbackLabel: String?,
    colors: ReaderColors,
    horizontalPadding: Dp,
    onOpenWebUrl: (String) -> Unit,
) {
    val target = meta.embedTarget?.trim().orEmpty()
    val isWeb = isWebEmbedUrl(target)
    val kindLabel = markdownEmbedKindLabel(meta.embedKind)
    val primaryLabel = target.ifEmpty {
        meta.title?.text?.takeIf { it.isNotBlank() } ?: fallbackLabel ?: kindLabel
    }
    val secondaryLabel = fallbackLabel
        ?.takeIf { it.isNotBlank() && !it.equals(primaryLabel, ignoreCase = true) }
    val shape = RoundedCornerShape(12.dp)
    Surface(
        color = colors.embedCardBackground,
        contentColor = colors.text,
        shape = shape,
        border = BorderStroke(1.dp, colors.embedCardBorder),
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 6.dp)
            .clip(shape)
            .then(
                if (isWeb) {
                    Modifier.clickable(role = Role.Button) { onOpenWebUrl(target) }
                } else {
                    Modifier
                },
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Surface(
                color = colors.control,
                contentColor = if (isWeb) colors.accent else colors.secondaryText,
                shape = RoundedCornerShape(8.dp),
                tonalElevation = 0.dp,
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = markdownEmbedKindIcon(meta.embedKind),
                        contentDescription = kindLabel,
                        tint = if (isWeb) colors.accent else colors.secondaryText,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = kindLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = colors.propertiesKeyText,
                )
                Text(
                    text = primaryLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (secondaryLabel != null) {
                    Text(
                        text = secondaryLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.secondaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (isWeb) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = "Open link",
                    tint = colors.accent,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private const val MAX_MARKDOWN_NESTED_INSET_DEPTH = 4
private val MARKDOWN_NESTED_STEP_LEFT_DP = 10.dp
private val MARKDOWN_NESTED_STEP_RIGHT_DP = 8.dp
private val MARKDOWN_FRAME_CONTENT_LEFT_DP = 14.dp
private val MARKDOWN_FRAME_CONTENT_RIGHT_DP = 12.dp
private val MARKDOWN_FRAME_OUTER_GAP_DP = 6.dp
private val MARKDOWN_NESTED_TOP_GAP_DP = 4.dp
private val MARKDOWN_FRAME_BOTTOM_CONTENT_PAD_DP = 6.dp
private val MARKDOWN_CALLOUT_ACCENT_BAR_DP = 3.5.dp

private fun computeMarkdownFrameContentInsetsPx(
    frameDepth: Int,
    density: androidx.compose.ui.unit.Density,
): Pair<Int, Int> {
    if (frameDepth <= 0) return 0 to 0
    val nestedSteps = (frameDepth - 1).coerceAtMost(MAX_MARKDOWN_NESTED_INSET_DEPTH)
    return with(density) {
        val left = (MARKDOWN_NESTED_STEP_LEFT_DP * nestedSteps + MARKDOWN_FRAME_CONTENT_LEFT_DP).roundToPx()
        val right = (MARKDOWN_NESTED_STEP_RIGHT_DP * nestedSteps + MARKDOWN_FRAME_CONTENT_RIGHT_DP).roundToPx()
        left to right
    }
}

/** Distinct Material Rounded icon for all 13 canonical Obsidian callout types. */
internal fun markdownCalloutIcon(type: String?): ImageVector = when (canonicalMarkdownCalloutType(type)) {
    "abstract" -> Icons.Rounded.Description
    "info" -> Icons.Rounded.Info
    "todo" -> Icons.Rounded.CheckCircleOutline
    "tip" -> Icons.Rounded.Lightbulb
    "success" -> Icons.Rounded.Check
    "question" -> Icons.AutoMirrored.Rounded.HelpOutline
    "warning" -> Icons.Rounded.WarningAmber
    "failure" -> Icons.Rounded.Cancel
    "danger" -> Icons.Rounded.Bolt
    "bug" -> Icons.Rounded.BugReport
    "example" -> Icons.AutoMirrored.Rounded.FormatListBulleted
    "quote" -> Icons.Rounded.FormatQuote
    else -> Icons.Rounded.Edit
}

/** Default capitalized label when a callout omits an explicit title. */
internal fun markdownCalloutDefaultTitle(type: String?): String {
    val raw = type?.trim()?.takeIf { it.isNotEmpty() } ?: canonicalMarkdownCalloutType(type)
    return raw.replaceFirstChar { ch ->
        if (ch.isLowerCase()) ch.titlecase() else ch.toString()
    }
}

/** Normalized uppercase header label for fenced code blocks (`KOTLIN`, `PYTHON`, `DIFF`, or `CODE`). */
internal fun normalizeCodeBlockLanguageLabel(language: String?): String =
    language?.trim()?.takeIf { it.isNotEmpty() }?.uppercase() ?: "CODE"

private fun resolveMarkdownBoxHeaderTitle(
    meta: MarkdownBoxMeta,
    element: ContentElement,
): AnnotatedString {
    meta.title?.takeIf { it.text.isNotBlank() }?.let { return it }
    (element as? ContentElement.Paragraph)?.text?.takeIf { it.text.isNotBlank() }?.let { return it }
    return AnnotatedString(
        when (meta.kind) {
            MarkdownBoxKind.CALLOUT -> markdownCalloutDefaultTitle(meta.calloutType)
            MarkdownBoxKind.DETAILS -> "Details"
            else -> ""
        },
    )
}

/**
 * Draws all enclosing Markdown `CALLOUT` and `DETAILS` frames in outer-to-inner
 * order, supporting 3+ levels of nesting with distinct left accent bars, tinted
 * backgrounds, nested hairline borders, and clean top/bottom closure (including
 * when a collapsible header is currently folded).
 */
private fun Modifier.drawMarkdownSemanticFrames(
    frames: List<ReaderPublisherBox>,
    colors: ReaderColors,
    columnLeftPx: Float,
    columnWidthPx: Float,
    partStartsElement: Boolean,
    partEndsElement: Boolean,
    collapsedHeaderBoxId: String?,
): Modifier {
    if (frames.isEmpty()) return this
    return drawBehind {
        val baseLeft = columnLeftPx.coerceIn(0f, size.width)
        val baseRight = (columnLeftPx + columnWidthPx).coerceIn(baseLeft, size.width)
        val stepLeftPx = MARKDOWN_NESTED_STEP_LEFT_DP.toPx()
        val stepRightPx = MARKDOWN_NESTED_STEP_RIGHT_DP.toPx()
        val outerGapPx = MARKDOWN_FRAME_OUTER_GAP_DP.toPx()
        val nestedTopGapPx = MARKDOWN_NESTED_TOP_GAP_DP.toPx()
        val accentWidthPx = MARKDOWN_CALLOUT_ACCENT_BAR_DP.toPx()
        val borderPx = 1.dp.toPx()
        val minFrameWidthPx = 48.dp.toPx()

        for ((index, box) in frames.withIndex()) {
            val meta = box.boxMeta ?: continue
            val depth = index.coerceAtMost(MAX_MARKDOWN_NESTED_INSET_DEPTH)
            val left = (baseLeft + stepLeftPx * depth).coerceAtMost(baseRight - minFrameWidthPx).coerceAtLeast(baseLeft)
            val right = (baseRight - stepRightPx * depth).coerceAtLeast(left + 2f).coerceAtMost(baseRight)
            val boxWidth = right - left
            if (boxWidth <= 1f || size.height <= 0f) continue

            val drawTop = partStartsElement && box.startsAtElement
            val drawBottom = (partEndsElement && box.endsAtElement) || box.id == collapsedHeaderBoxId
            val topY = if (drawTop) {
                if (depth == 0) outerGapPx else nestedTopGapPx
            } else {
                0f
            }
            val bottomInset = if (drawBottom) {
                if (depth == 0) outerGapPx else outerGapPx + (depth * 2).dp.toPx().coerceAtMost(6.dp.toPx())
            } else {
                0f
            }
            val bottomY = (size.height - bottomInset).coerceAtLeast(topY + 1f)
            val boxHeight = bottomY - topY

            when (meta.kind) {
                MarkdownBoxKind.CALLOUT -> {
                    val palette = colors.markdownCallout(meta.calloutType)
                    drawRect(
                        color = palette.background,
                        topLeft = Offset(left, topY),
                        size = Size(boxWidth, boxHeight),
                    )
                    drawRect(
                        color = palette.accent,
                        topLeft = Offset(left, topY),
                        size = Size(accentWidthPx.coerceAtMost(boxWidth), boxHeight),
                    )
                    val frameBorderColor = if (depth > 0) {
                        palette.accent.copy(alpha = 0.28f)
                    } else {
                        palette.accent.copy(alpha = 0.16f)
                    }
                    drawLine(frameBorderColor, Offset(right, topY), Offset(right, bottomY), borderPx)
                    if (drawTop) {
                        drawLine(frameBorderColor, Offset(left, topY), Offset(right, topY), borderPx)
                    }
                    if (drawBottom) {
                        drawLine(frameBorderColor, Offset(left, bottomY), Offset(right, bottomY), borderPx)
                    }
                }

                MarkdownBoxKind.DETAILS -> {
                    drawRect(
                        color = colors.embedCardBackground,
                        topLeft = Offset(left, topY),
                        size = Size(boxWidth, boxHeight),
                    )
                    drawLine(colors.embedCardBorder, Offset(left, topY), Offset(left, bottomY), borderPx)
                    drawLine(colors.embedCardBorder, Offset(right, topY), Offset(right, bottomY), borderPx)
                    if (drawTop) {
                        drawLine(colors.embedCardBorder, Offset(left, topY), Offset(right, topY), borderPx)
                    }
                    if (drawBottom) {
                        drawLine(colors.embedCardBorder, Offset(left, bottomY), Offset(right, bottomY), borderPx)
                    }
                }

                MarkdownBoxKind.CODE_BLOCK,
                MarkdownBoxKind.PROPERTIES,
                MarkdownBoxKind.EMBED_CARD,
                -> Unit
            }
        }
    }
}

@Composable
private fun MarkdownCalloutHeader(
    meta: MarkdownBoxMeta,
    title: AnnotatedString,
    colors: ReaderColors,
    startPadding: Dp,
    endPadding: Dp,
    topOuterGap: Dp,
    bottomOuterGap: Dp,
    isCollapsed: Boolean,
    onToggle: (() -> Unit)?,
    footnotes: FootnoteHandler?,
    searchHighlight: String?,
    highlights: ReaderHighlights?,
    itemIndex: Int,
    charStart: Int,
    invertImages: Boolean,
    bookFonts: Map<String, FontFamily>,
    publisherStyles: Boolean,
) {
    val palette = colors.markdownCallout(meta.calloutType)
    val linkColor = readableReaderForeground(colors.accent, palette.background)
    val decoratedTitle = remember(title, linkColor, footnotes, searchHighlight, colors.accent) {
        title.withFootnoteLinks(linkColor, footnotes)
            .withSearchHighlight(searchHighlight, colors.accent.copy(alpha = 0.3f))
    }
    val bidiTitle = remember(decoratedTitle) { BidiLayoutText.of(decoratedTitle) }
    val fragment = rememberTextFragment(
        highlights = highlights,
        itemIndex = itemIndex,
        charStart = charStart,
        length = title.length,
        bidi = bidiTitle,
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (isCollapsed) -90f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "calloutChevronRotation",
    )
    val rowModifier = Modifier
        .fillMaxWidth()
        .padding(
            start = startPadding,
            end = endPadding,
            top = topOuterGap,
            bottom = bottomOuterGap,
        )
        .then(
            if (meta.collapsible && onToggle != null) {
                Modifier
                    .semantics {
                        stateDescription = if (isCollapsed) "Collapsed" else "Expanded"
                    }
                    .clickable(role = Role.Button, onClick = onToggle)
            } else {
                Modifier
            },
        )
        .padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = rowModifier,
    ) {
        Icon(
            imageVector = markdownCalloutIcon(meta.calloutType),
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        ReaderText(
            text = bidiTitle.display,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.SemiBold,
                color = palette.titleColor,
            ),
            onTextLayout = { fragment?.layout = it },
            invertImages = invertImages,
            bookFonts = bookFonts,
            publisherStyles = publisherStyles,
            modifier = Modifier
                .weight(1f)
                .readerHighlights(fragment, highlights),
        )
        if (meta.collapsible) {
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (isCollapsed) "Expand" else "Collapse",
                tint = palette.titleColor,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = chevronRotation },
            )
        }
    }
}

@Composable
private fun MarkdownDetailsHeader(
    meta: MarkdownBoxMeta,
    title: AnnotatedString,
    colors: ReaderColors,
    startPadding: Dp,
    endPadding: Dp,
    topOuterGap: Dp,
    bottomOuterGap: Dp,
    isCollapsed: Boolean,
    onToggle: (() -> Unit)?,
    footnotes: FootnoteHandler?,
    searchHighlight: String?,
    highlights: ReaderHighlights?,
    itemIndex: Int,
    charStart: Int,
    invertImages: Boolean,
    bookFonts: Map<String, FontFamily>,
    publisherStyles: Boolean,
) {
    val linkColor = readableReaderForeground(colors.accent, colors.embedCardBackground)
    val decoratedTitle = remember(title, linkColor, footnotes, searchHighlight, colors.accent) {
        title.withFootnoteLinks(linkColor, footnotes)
            .withSearchHighlight(searchHighlight, colors.accent.copy(alpha = 0.3f))
    }
    val bidiTitle = remember(decoratedTitle) { BidiLayoutText.of(decoratedTitle) }
    val fragment = rememberTextFragment(
        highlights = highlights,
        itemIndex = itemIndex,
        charStart = charStart,
        length = title.length,
        bidi = bidiTitle,
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (isCollapsed) 0f else 90f,
        animationSpec = tween(durationMillis = 160),
        label = "detailsDisclosureRotation",
    )
    val rowModifier = Modifier
        .fillMaxWidth()
        .padding(
            start = startPadding,
            end = endPadding,
            top = topOuterGap,
            bottom = bottomOuterGap,
        )
        .then(
            if (meta.collapsible && onToggle != null) {
                Modifier
                    .semantics {
                        stateDescription = if (isCollapsed) "Collapsed" else "Expanded"
                    }
                    .clickable(role = Role.Button, onClick = onToggle)
            } else {
                Modifier
            },
        )
        .padding(start = 10.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = rowModifier,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = if (isCollapsed) "Expand" else "Collapse",
            tint = colors.propertiesKeyText,
            modifier = Modifier
                .size(20.dp)
                .graphicsLayer { rotationZ = chevronRotation },
        )
        Spacer(Modifier.width(6.dp))
        ReaderText(
            text = bidiTitle.display,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.Medium,
                color = colors.text,
            ),
            onTextLayout = { fragment?.layout = it },
            invertImages = invertImages,
            bookFonts = bookFonts,
            publisherStyles = publisherStyles,
            modifier = Modifier
                .weight(1f)
                .readerHighlights(fragment, highlights),
        )
    }
}

@Composable
private fun MarkdownCodeBlock(
    element: ContentElement,
    textOverride: AnnotatedString?,
    meta: MarkdownBoxMeta,
    drawTop: Boolean,
    drawBottom: Boolean,
    settings: ReaderSettings,
    fontSize: Float,
    colors: ReaderColors,
    bookFonts: Map<String, FontFamily>,
    language: String?,
    searchHighlight: String?,
    highlights: ReaderHighlights?,
    itemIndex: Int,
    charStart: Int,
    invertImages: Boolean,
) {
    val clipboard = LocalClipboard.current
    val clipboardScope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val langLabel = remember(meta.codeLanguage) { normalizeCodeBlockLanguageLabel(meta.codeLanguage) }
    val rawParagraph = element as? ContentElement.Paragraph
    val rawCodeText = textOverride ?: rawParagraph?.text ?: AnnotatedString(meta.rawCopyText.orEmpty())
    val copyPayload = meta.rawCopyText?.takeIf { it.isNotEmpty() } ?: rawCodeText.text
    var copiedNonce by remember { mutableIntStateOf(0) }
    var recentlyCopied by remember { mutableStateOf(false) }
    LaunchedEffect(copiedNonce) {
        if (copiedNonce > 0) {
            recentlyCopied = true
            delay(1800.milliseconds)
            recentlyCopied = false
        }
    }

    val shape = RoundedCornerShape(
        topStart = if (drawTop) 8.dp else 0.dp,
        topEnd = if (drawTop) 8.dp else 0.dp,
        bottomEnd = if (drawBottom) 8.dp else 0.dp,
        bottomStart = if (drawBottom) 8.dp else 0.dp,
    )
    Surface(
        color = colors.codeBlockBackground,
        contentColor = colors.text,
        shape = shape,
        border = BorderStroke(1.dp, colors.codeBlockBorder),
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (drawTop) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.codeHeaderBackground)
                        .padding(start = 12.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                ) {
                    Text(
                        text = langLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.codeHeaderText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (copyPayload.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        val copyTint = if (recentlyCopied) colors.accent else colors.codeHeaderText
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(role = Role.Button) {
                                    clipboardScope.launch {
                                        clipboard.setClipEntry(
                                            ClipEntry(android.content.ClipData.newPlainText(langLabel, copyPayload)),
                                        )
                                    }
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    copiedNonce++
                                }
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                        ) {
                            Icon(
                                imageVector = if (recentlyCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = if (recentlyCopied) "Copied" else "Copy code",
                                tint = copyTint,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (recentlyCopied) "Copied" else "Copy",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = copyTint,
                            )
                        }
                    }
                }
                HorizontalDivider(color = colors.codeBlockBorder, thickness = 1.dp)
            }

            val codeStyle = remember(rawParagraph, settings, fontSize, bookFonts, language, colors.text) {
                val base = if (rawParagraph != null) {
                    ReaderMetrics.textStyle(
                        element = rawParagraph,
                        settings = settings,
                        fontSize = fontSize,
                        isParagraphStart = false,
                        bookFonts = bookFonts,
                        language = language,
                    )
                } else {
                    androidx.compose.ui.text.TextStyle(
                        fontSize = (fontSize * 0.88f).sp,
                        lineHeight = (fontSize * 0.88f * 1.45f).sp,
                    )
                }
                base.copy(
                    fontFamily = FontFamily.Monospace,
                    color = colors.text,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                )
            }
            val decoratedCode = remember(rawCodeText, searchHighlight, colors.accent) {
                rawCodeText.withSearchHighlight(searchHighlight, colors.accent.copy(alpha = 0.3f))
            }
            val bidiCode = remember(decoratedCode) { BidiLayoutText.of(decoratedCode) }
            val fragment = rememberTextFragment(
                highlights = highlights,
                itemIndex = itemIndex,
                charStart = charStart,
                length = rawCodeText.length,
                bidi = bidiCode,
            )
            val codeLayoutState = remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
            val hasDiffTokens = remember(bidiCode.display) {
                bidiCode.display.getStringAnnotations(MARKDOWN_SYNTAX_TAG, 0, bidiCode.display.length)
                    .any { it.item == "add" || it.item == "del" }
            }
            val codeMeasurer = rememberTextMeasurer()
            val density = LocalDensity.current
            val naturalWidthPx = remember(bidiCode.display, codeStyle, codeMeasurer, density) {
                if (bidiCode.display.isEmpty()) 0 else {
                    codeMeasurer.measure(
                        text = bidiCode.display,
                        style = codeStyle,
                        softWrap = false,
                        constraints = Constraints(),
                    ).size.width
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                val availablePx = constraints.maxWidth.coerceAtLeast(1)
                val needsHorizontalScroll = naturalWidthPx > availablePx
                val diffBgModifier = if (hasDiffTokens) {
                    Modifier.drawBehind {
                        val layout = codeLayoutState.value ?: return@drawBehind
                        val text = bidiCode.display
                        val addedBg = colors.markdownSyntax.diffAddedBg
                        val deletedBg = colors.markdownSyntax.diffDeletedBg
                        for (ann in text.getStringAnnotations(MARKDOWN_SYNTAX_TAG, 0, text.length)) {
                            val bg = when (ann.item) {
                                "add" -> addedBg
                                "del" -> deletedBg
                                else -> null
                            } ?: continue
                            if (ann.start >= text.length) continue
                            val startLine = layout.getLineForOffset(ann.start.coerceIn(0, text.length - 1))
                            val endOffset = (ann.end - 1).coerceIn(ann.start, text.length - 1)
                            val endLine = layout.getLineForOffset(endOffset)
                            val top = layout.getLineTop(startLine)
                            val bottom = layout.getLineBottom(endLine)
                            if (bottom > top) {
                                drawRect(
                                    color = bg,
                                    topLeft = Offset(0f, top),
                                    size = Size(size.width, bottom - top),
                                )
                            }
                        }
                    }
                } else {
                    Modifier
                }

                if (needsHorizontalScroll) {
                    val scrollState = rememberScrollState()
                    val fadeColor = colors.codeBlockBackground
                    val trackColor = colors.track
                    val thumbColor = colors.secondaryText
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clipToBounds()
                            .drawWithContent {
                                drawContent()
                                val fadePx = 16.dp.toPx().coerceAtMost(size.width * 0.2f)
                                if (scrollState.canScrollForward && fadePx > 1f) {
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(Color.Transparent, fadeColor),
                                            startX = size.width - fadePx,
                                            endX = size.width,
                                        ),
                                        topLeft = Offset(size.width - fadePx, 0f),
                                        size = Size(fadePx, size.height),
                                    )
                                }
                                if (scrollState.canScrollBackward && fadePx > 1f) {
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(fadeColor, Color.Transparent),
                                            startX = 0f,
                                            endX = fadePx,
                                        ),
                                        topLeft = Offset(0f, 0f),
                                        size = Size(fadePx, size.height),
                                    )
                                }
                                val maxScroll = scrollState.maxValue
                                if (maxScroll > 0 && maxScroll < Int.MAX_VALUE && size.height > 2.dp.toPx()) {
                                    val barHeight = 2.dp.toPx()
                                    val barTop = size.height - barHeight
                                    val corner = CornerRadius(barHeight / 2f, barHeight / 2f)
                                    drawRoundRect(
                                        color = trackColor,
                                        topLeft = Offset(0f, barTop),
                                        size = Size(size.width, barHeight),
                                        cornerRadius = corner,
                                    )
                                    val totalSpan = (size.width + maxScroll.toFloat()).coerceAtLeast(size.width)
                                    val thumbWidth = (size.width * (size.width / totalSpan))
                                        .coerceIn(24.dp.toPx().coerceAtMost(size.width), size.width)
                                    val progress = (scrollState.value.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f)
                                    drawRoundRect(
                                        color = thumbColor,
                                        topLeft = Offset((size.width - thumbWidth) * progress, barTop),
                                        size = Size(thumbWidth, barHeight),
                                        cornerRadius = corner,
                                    )
                                }
                            },
                    ) {
                        ReaderText(
                            text = bidiCode.display,
                            style = codeStyle,
                            softWrap = false,
                            onTextLayout = { layout ->
                                codeLayoutState.value = layout
                                fragment?.layout = layout
                            },
                            invertImages = invertImages,
                            bookFonts = bookFonts,
                            publisherStyles = settings.bookStyles,
                            maxWidthPx = null,
                            modifier = Modifier
                                .horizontalScroll(
                                    state = scrollState,
                                    enabled = scrollState.maxValue > 0,
                                )
                                .then(diffBgModifier)
                                .readerHighlights(fragment, highlights),
                        )
                    }
                } else {
                    ReaderText(
                        text = bidiCode.display,
                        style = codeStyle,
                        softWrap = true,
                        onTextLayout = { layout ->
                            codeLayoutState.value = layout
                            fragment?.layout = layout
                        },
                        invertImages = invertImages,
                        bookFonts = bookFonts,
                        publisherStyles = settings.bookStyles,
                        maxWidthPx = availablePx,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(diffBgModifier)
                            .readerHighlights(fragment, highlights),
                    )
                }
            }
        }
    }
}

/** Hides/shows system bars with the chrome and keeps icon contrast correct. */
@Composable
internal fun SystemBarsEffect(
    theme: AppTheme,
    chromeVisible: Boolean,
    restoreTheme: AppTheme = theme,
) {
    val activity = LocalActivity.current
    val exitTheme by rememberUpdatedState(restoreTheme)

    LaunchedEffect(theme, chromeVisible) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !theme.isDark()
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
private fun ReaderBottomBar(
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
    liveScrollPosition: State<Float?>,
    renderedPageIndex: State<ReaderPageIndex?>,
    pendingChapter: ReaderReturnLocation.Main?,
    bookmarkWindow: Int,
    epubOpeningFraction: (Float) -> Float?,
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
    onCopyQuote: (String) -> Unit,
    onQuoteClick: (Quote) -> Unit,
    onRemoveQuote: (String) -> Unit,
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
                chapter to context
            }
        }
        val currentChapter = chapterUiState.first
        val chapterContext = chapterUiState.second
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
        val bookChapterStops = remember(bookChapterStarts, fullPages, usePages, ready.items.size, epubOpening) {
            if (epubOpening != null) {
                val destinations = sourceNavigation.map { it.destination }
                    .filter { it.spineOrdinal in sourceDocumentNumbers }
                destinations.ifEmpty { epubOpening.documents }.map { epubOpening.fraction(it, 0f) }.distinct().sorted()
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
                } else if (pendingChapter != null) {
                    ReaderChapterPreview(
                        chapterId = chapterContext.navigationIndex?.let { "nav_$it" } ?: "chap_$currentChapter",
                        label = chapterContext.title
                            ?: resources.getString(R.string.reader_chapter_n, currentChapter + 1),
                        parents = readerVisibleChapterParents(ready.book.title, chapterContext.parents),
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
                        liveScrollPosition = liveScrollPosition,
                        epubOpeningFraction = epubOpeningFraction,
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
                                            .background(colors.chrome)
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
                                                if (ready.book.format == BookFormat.MD) {
                                                    Surface(
                                                        color = colors.control,
                                                        contentColor = colors.onChrome,
                                                        shape = RoundedCornerShape(12.dp),
                                                        tonalElevation = 0.dp,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(
                                                                start = settingsStartGutter.coerceAtLeast(0.dp) + 16.dp,
                                                                end = settingsEndGutter.coerceAtLeast(0.dp) + 16.dp,
                                                                top = 4.dp,
                                                                bottom = 10.dp,
                                                            )
                                                            .clickable(role = Role.Switch) {
                                                                onUpdate { it.copy(showMarkdownProperties = !it.showMarkdownProperties) }
                                                            },
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(horizontal = 14.dp, vertical = 6.dp),
                                                        ) {
                                                            Text(
                                                                text = "Properties",
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                color = colors.onChrome,
                                                                modifier = Modifier.weight(1f),
                                                            )
                                                            Switch(
                                                                checked = settings.showMarkdownProperties,
                                                                onCheckedChange = { checked ->
                                                                    onUpdate { it.copy(showMarkdownProperties = checked) }
                                                                },
                                                                colors = SwitchDefaults.colors(
                                                                    checkedThumbColor = colors.onAccent,
                                                                    checkedTrackColor = colors.accent,
                                                                    uncheckedThumbColor = colors.onChromeVariant,
                                                                    uncheckedTrackColor = colors.controlStrong,
                                                                    uncheckedBorderColor = colors.controlStrong,
                                                                ),
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            BarPanel.CONTENTS -> ReaderPanelsContent(
                                                colorScheme = panelScheme,
                                                ready = ready,
                                                book = book,
                                                currentChapter = currentChapter,
                                                currentNavigationIndex = chapterContext.navigationIndex,
                                                openRequest = contentsOpenRequest,
                                                chapterStartPages = chapterStartPages,
                                                onChapterClick = onChapterClick,
                                                onBookmarkClick = { flatIndex ->
                                                    settlePanel(0f)
                                                    onBookmarkClick(flatIndex)
                                                },
                                                onRemoveBookmark = onRemoveBookmark,
                                                onCopyQuote = onCopyQuote,
                                                onQuoteClick = { quote ->
                                                    settlePanel(0f)
                                                    onQuoteClick(quote)
                                                },
                                                onRemoveQuote = onRemoveQuote,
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
    liveScrollPosition: State<Float?>,
    epubOpeningFraction: (Float) -> Float?,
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
    val itemPosition = (if (paged) pagedProgress?.itemPosition else liveScrollPosition.value)
        ?: displayedIndex.intValue.toFloat()
    val bookFraction = when {
        ready.epubOpening != null -> epubOpeningFraction(itemPosition) ?: ready.book.progress.fraction
        !ready.globalCoordinatesReady -> book?.progress?.fraction ?: ready.book.progress.fraction
        usePages && pageInfo != null -> {
            (pagedProgress?.ordinal ?: pageInfo.first.toFloat()) / (pageInfo.second - 1).coerceAtLeast(1)
        }
        else -> itemPosition / (ready.items.size - 1).coerceAtLeast(1)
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
        itemCount = ready.items.size.takeIf { ready.epubOpening == null },
        chapterAtFraction = chapterAtFraction,
        progressValuesReady = progressValuesReady,
        approximateProgress = ready.epubOpening != null,
        seekPending = seekPending,
        externalSeekActive = externalSeekActive,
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
