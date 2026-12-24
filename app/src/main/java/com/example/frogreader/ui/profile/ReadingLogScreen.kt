package com.example.frogreader.ui.profile

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frogreader.R
import com.example.frogreader.data.ReadingLogDeletion
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.ui.components.ListReorder
import com.example.frogreader.ui.components.showMessage
import com.example.frogreader.ui.components.MessageTone
import com.example.frogreader.ui.components.FrogSnackbarHost
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.components.rememberDirectPages
import com.example.frogreader.ui.dock.ScreenDock
import com.example.frogreader.ui.dock.dockAdd
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.TickOnSwipe
import com.example.frogreader.ui.motion.rememberBackPeek
import com.example.frogreader.ui.motion.rememberReadyPages
import com.example.frogreader.ui.motion.rememberResort
import com.example.frogreader.ui.motion.risingPage
import com.example.frogreader.ui.motion.underRisingPage
import com.example.frogreader.ui.theme.texturedBackground
import java.io.File
import kotlinx.coroutines.launch

@Composable
fun ReadingLogScreen(
    onBack: () -> Unit, onOpenEntry: (String) -> Unit,
    onCaptureCover: () -> Unit = {}, capturedCoverUri: Uri? = null, onCapturedCoverConsumed: () -> Unit = {},
    editEntryId: String? = null, onEditRequestConsumed: () -> Unit = {},
    addRequested: Boolean = false, onAddRequestConsumed: () -> Unit = {},
    deletedReading: ReadingLogDeletion? = null, onDeletedReadingConsumed: () -> Unit = {},
) {
    val vm: ReadingLogViewModel = viewModel(factory = ReadingLogViewModel.Factory)
    val entries by vm.sortedEntries.collectAsStateWithLifecycle()
    val activeProgress by vm.activeProgress.collectAsStateWithLifecycle()
    val ready by vm.ready.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val editor by vm.editor.collectAsStateWithLifecycle()
    var navigationEditId by rememberSaveable { mutableStateOf<String?>(null) }
    val sortName by vm.sort.collectAsStateWithLifecycle()
    val sort = ReadingLogSort.entries.firstOrNull { it.name == sortName } ?: ReadingLogSort.FINISHED_NEWEST
    val added by vm.addedEntryId.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), vm::attachCover)
    LaunchedEffect(capturedCoverUri, editor != null, busy) {
        if (capturedCoverUri != null && editor != null && !busy) { vm.attachCover(capturedCoverUri); onCapturedCoverConsumed() }
    }
    LaunchedEffect(editEntryId, ready) {
        if (ready && editEntryId != null) {
            entries.firstOrNull { it.id == editEntryId }?.let { navigationEditId = it.id; vm.edit(it) }
            onEditRequestConsumed()
        }
    }
    LaunchedEffect(addRequested, ready) {
        if (ready && addRequested) {
            vm.edit()
            onAddRequestConsumed()
        }
    }
    LaunchedEffect(editor != null, editEntryId) {
        if (editor == null && editEntryId == null) navigationEditId = null
    }
    val haptics = LocalFrogHaptics.current
    LaunchedEffect(vm, resources, haptics) {
        vm.events.collect { event -> launch {
            if (event !is ReadingLogEvent.Saved) snackbar.currentSnackbarData?.dismiss()
            when (event) {
                is ReadingLogEvent.Saved -> if (event.ok) haptics.confirm() else haptics.reject()
                ReadingLogEvent.Failed -> {
                    haptics.reject()
                    snackbar.showMessage(resources.getString(R.string.reading_log_action_failed), MessageTone.PROBLEM)
                }
                is ReadingLogEvent.Deleted -> {
                    if (!event.elsewhere) haptics.confirm()
                    val undo = snackbar.showMessage(resources.getString(R.string.reading_log_deleted, event.entry.title),
                        MessageTone.REMOVED, resources.getString(R.string.quotes_bookmarks_undo))
                    if (undo) vm.undo(event) else vm.finishDelete(event)
                }
            }
        } }
    }
    LaunchedEffect(deletedReading, ready) {
        if (ready && deletedReading != null) {
            vm.announceDeletedReading(deletedReading)
            onDeletedReadingConsumed()
        }
    }
    ReadingLogContent(entries, ready, busy, editor, sort, snackbar, vm::coverFor,
        ReadingLogActions(onBack, { vm.edit() }, onOpenEntry, vm::edit, vm::change, vm::dismissEditor, vm::save,
            vm::delete, vm::setSort, { picker.launch(arrayOf("image/*")) }, onCaptureCover, vm::removeCover,
            vm::beginReorder, vm::move, vm::finishReorder, vm::moveAccessibly), added, vm::acknowledgeAddedEntry,
        editorOpenedByNavigation = editor != null && editor?.draft?.id == navigationEditId,
        editorRequestPending = editEntryId != null || addRequested,
        activeProgress = activeProgress, bookOf = vm::bookFor)
}

internal data class ReadingLogActions(
    val back: () -> Unit = {}, val add: () -> Unit = {}, val open: (String) -> Unit = {},
    val edit: (ReadingLogEntry) -> Unit = {}, val change: (ReadingLogEntry) -> Unit = {},
    val dismiss: () -> Unit = {}, val save: () -> Unit = {}, val delete: (ReadingLogEntry) -> Unit = {},
    val sort: (ReadingLogSort) -> Unit = {}, val gallery: () -> Unit = {}, val camera: () -> Unit = {}, val removeCover: () -> Unit = {},
    val beginDrag: (String) -> Boolean = { false }, val move: (String, Int) -> Unit = { _, _ -> },
    val endDrag: (Boolean) -> Unit = {}, val accessibleMove: (String, Int) -> Boolean = { _, _ -> false },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReadingLogContent(
    entries: List<ReadingLogEntry>, ready: Boolean, busy: Boolean, editor: ReadingLogEditor?, sort: ReadingLogSort,
    snackbar: SnackbarHostState, coverOf: (ReadingLogEntry) -> File? = { null }, actions: ReadingLogActions = ReadingLogActions(),
    addedEntryId: String? = null, onAddedEntryShown: (String) -> Unit = {},
    initialFilter: ReadingLogFilter = ReadingLogFilter.ALL,
    editorOpenedByNavigation: Boolean = false,
    editorRequestPending: Boolean = false,
    activeProgress: Map<String, Float> = emptyMap(),
    bookOf: (ReadingLogEntry) -> Book? = { null },
) {
    val colors = MaterialTheme.colorScheme
    val filters = ReadingLogFilter.entries
    val pagerState = rememberPagerState(initialPage = initialFilter.ordinal) { filters.size }
    val pages = rememberDirectPages(pagerState)
    val scope = rememberCoroutineScope()
    val listStates = List(filters.size) { rememberLazyListState() }
    val reorders = remember { listStates.map { ListReorder(it) } }
    val carrying = reorders.any { it.id != null }
    val currentActions by rememberUpdatedState(actions)
    val resort = rememberResort(entries)
    val haptic = LocalFrogHaptics.current
    var discard by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf<ReadingLogEntry?>(null) }
    var askToRemove by remember { mutableStateOf(false) }
    var removingEdited by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val dismiss = { focus.clearFocus(); keyboard?.hide(); actions.dismiss() }
    val close = { if (!busy && editor != null) { if (editor.dirty) discard = true else dismiss() } }
    val editorOpen = editor != null
    val pageProgress = remember { Animatable(if (editorOpen) 1f else 0f) }
    var retainedEditor by remember { mutableStateOf(editor) }
    val shownEditor = editor ?: retainedEditor
    SideEffect { if (editor != null) retainedEditor = editor }
    LaunchedEffect(editorOpen) {
        // A details → edit navigation already animates both routes. Do not run a second entrance.
        if (editorOpen && editorOpenedByNavigation) pageProgress.snapTo(1f)
        else pageProgress.animateTo(if (editorOpen) 1f else 0f,
            FrogMotion.move(.0005f))
        if (!editorOpen) retainedEditor = null
    }
    val pageMounted by remember(editorOpen, editorOpenedByNavigation) {
        derivedStateOf { editorOpen || (!editorOpenedByNavigation && pageProgress.value > 0f) }
    }
    val listBlocked = pageMounted || editorRequestPending
    val enabled = ready && !busy && !listBlocked && !carrying && menu == null
    // Do not recolor the list's controls underneath a fading page.
    val visuallyEnabled = ready
    TickOnSwipe(pagerState)
    val add = remember { { currentActions.add() } }
    LaunchedEffect(addedEntryId, entries, listBlocked) {
        val id = addedEntryId ?: return@LaunchedEffect
        val added = entries.firstOrNull { it.id == id } ?: return@LaunchedEffect
        if (!filters[pages.current].includes(added)) pagerState.scrollToPage(ReadingLogFilter.ALL.ordinal)
        if (listBlocked) return@LaunchedEffect
        withFrameNanos { }
        val index = entries.filter(filters[pages.current]::includes).indexOfFirst { it.id == id }
        if (index >= 0) listStates[pages.current].animateScrollToItem(index)
        onAddedEntryShown(id)
    }
    BackHandler(busy || listBlocked) { }
    val openMenu: (ReadingLogEntry, Boolean) -> Unit = remember { { entry, remove -> askToRemove = remove; menu = entry } }
    val showAll: () -> Unit = remember(pages) { { haptic.tick(); scope.launch { pages.goTo(ReadingLogFilter.ALL.ordinal) } } }
    val readyPages = rememberReadyPages(pagerState, ready) { listStates.any { it.isScrollInProgress } }
    val peek = rememberBackPeek(editorOpen && !busy, close)
    // An editor that is a page of its own belongs to the navigation, which moves the whole page.
    val risen = { if (editorOpen && editorOpenedByNavigation) 1f else pageProgress.value - peek() }
    Box(Modifier.fillMaxSize()) {
        Scaffold(modifier = Modifier.underRisingPage(risen).texturedBackground(colors.surface)
            .then(if (listBlocked) Modifier.clearAndSetSemantics {} else Modifier), containerColor = Color.Transparent, topBar = {
            TopAppBar(
                expandedHeight = 48.dp,
                title = { Text(stringResource(R.string.reading_log_title), fontSize = 21.sp, lineHeight = 25.sp, letterSpacing = (-.55).sp,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = { if (!busy && !listBlocked && !carrying) actions.back() }) {
                        Icon(frogIcon(R.drawable.ic_fr_arrow_left), stringResource(R.string.reader_back), Modifier.size(22.dp))
                    }
                },
                actions = {
                    // The bar has 4 dp of its own: the pill ends where the cards do.
                    if (ready) ReadingLogSortChoice(sort, enabled, { option ->
                        if (option != sort) {
                            haptic.tick()
                            // Every order starts from its first book, the manual one too.
                            resort({ listStates.forEach { it.requestScrollToItem(0) } }) { actions.sort(option) }
                        }
                    }, Modifier.padding(end = 12.dp))
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        }, snackbarHost = { if (!pageMounted) FrogSnackbarHost(snackbar) }, floatingActionButton = {
            // The app dock lies over this page; messages and Undo stay above it.
            Spacer(Modifier.size(60.dp))
        }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                if (!ready) SlowSpinner(Modifier.align(Alignment.Center))
                else Column(Modifier.fillMaxSize()) {
                    ReadingLogFilterBar(
                        entries = entries,
                        pages = pages,
                        enabled = enabled,
                        onFilter = { selected ->
                            val page = selected.ordinal
                            if (page != pages.target) haptic.tick()
                            scope.launch {
                                if (page == pages.settled && !pagerState.isScrollInProgress) {
                                    listStates[page].animateScrollToItem(0)
                                } else {
                                    pages.goTo(page)
                                }
                            }
                        },
                        modifier = Modifier.padding(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 8.dp),
                    )
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        HorizontalPager(
                            state = pagerState,
                            userScrollEnabled = enabled,
                            beyondViewportPageCount = readyPages,
                            modifier = Modifier.fillMaxSize(),
                            key = { slot -> filters[pages.pageAt(slot)].name },
                        ) { slot ->
                            val page = pages.pageAt(slot)
                            ReadingLogPage(
                                all = entries, filter = filters[page], sort = sort, list = listStates[page], reorder = reorders[page],
                                resort = resort, enabled = enabled, coverOf = coverOf, activeProgress = activeProgress, actions = actions,
                                onMenu = openMenu, onShowAll = showAll,
                            )
                        }
                    }
                }
                SlowProgressBar(busy, Modifier.align(Alignment.TopCenter))
            }
        }
        // While an editor is on its way the dock waits for its button instead of offering a new entry.
        ScreenDock(dockAdd({ if (ready && !carrying) add() }), active = !editorOpen && !editorRequestPending, fades = true)
        if (pageMounted && shownEditor != null) {
            ReadingLogAnimatedPageLayer(
                progress = risen,
                // Typing can start while the page is still coming up.
                interactive = editorOpen,
            ) {
                ReadingLogEditorForm(shownEditor, busy,
                    coverOf(shownEditor.draft), actions, close, snackbar, current = editorOpen,
                    book = remember(shownEditor.original) { bookOf(shownEditor.original) }, onRemove = { if (!busy) removingEdited = true })
            }
        }
    }
    if (discard && editor != null) ReadingLogDiscardSheet(editor.isNew, onDiscard = dismiss, onDismiss = { discard = false })
    if (removingEdited && editor != null) ReadingLogRemoveSheet(editor.original, onDismiss = { removingEdited = false },
        onRemove = { val entry = editor.original; dismiss(); actions.delete(entry) })
    menu?.let { entry ->
        ReadingLogEntrySheet(entry, coverOf(entry), askToRemove, onEdit = { actions.edit(entry) }, onRemove = { actions.delete(entry) },
            onDismiss = { menu = null })
    }
}

/** Stop the lifted card at the visible edges of its remembered-date group. */
internal fun sortLabel(sort: ReadingLogSort): Int = when (sort) {
    ReadingLogSort.FINISHED_NEWEST -> R.string.reading_log_finished_newest
    ReadingLogSort.FINISHED_OLDEST -> R.string.reading_log_finished_oldest
    ReadingLogSort.STARTED_NEWEST -> R.string.reading_log_started_newest
    ReadingLogSort.STARTED_OLDEST -> R.string.reading_log_started_oldest
    ReadingLogSort.MANUAL -> R.string.reading_log_manual
}

@Composable
private fun ReadingLogAnimatedPageLayer(
    progress: () -> Float,
    interactive: Boolean,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .risingPage(progress)
            .then(
                if (!interactive) {
                    Modifier.clearAndSetSemantics {}.pointerInput(Unit) {
                        // Block touches without making the form look disabled or "saving".
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                        }
                    }
                } else {
                    Modifier
                },
            ),
        content = { content() },
    )
}
