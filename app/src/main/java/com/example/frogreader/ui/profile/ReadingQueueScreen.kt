package com.example.frogreader.ui.profile

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.ReadingQueueEntry
import com.example.frogreader.ui.components.ListReorder
import com.example.frogreader.ui.components.ReorderEffect
import com.example.frogreader.ui.components.reorderBounds
import com.example.frogreader.ui.components.showMessage
import com.example.frogreader.ui.components.MessageTone
import com.example.frogreader.ui.components.FrogSnackbarHost
import com.example.frogreader.ui.components.QuestionSheet
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.dock.ScreenDock
import com.example.frogreader.ui.dock.dockAdd
import com.example.frogreader.ui.motion.FollowKeyboard
import com.example.frogreader.ui.motion.KeyboardLeavesWith
import com.example.frogreader.ui.motion.KeyboardSheetEntrance
import com.example.frogreader.ui.motion.standOnKeyboard
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.slideAway
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.texturedBackground
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun ReadingQueueScreen(onBack: () -> Unit, onOpenBook: (String) -> Unit,
    addRequested: Boolean = false,
    onAddRequestConsumed: () -> Unit = {},
) {
    val vm: ReadingQueueViewModel = viewModel(factory = ReadingQueueViewModel.Factory)
    val entries by vm.entries.collectAsStateWithLifecycle()
    val ready by vm.ready.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val editor by vm.editor.collectAsStateWithLifecycle()
    val addedEntryId by vm.addedEntryId.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val currentOpenBook by rememberUpdatedState(onOpenBook)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), vm::attachFile)
    LaunchedEffect(addRequested, ready) {
        if (ready && addRequested) {
            vm.edit()
            onAddRequestConsumed()
        }
    }
    val haptics = LocalFrogHaptics.current
    LaunchedEffect(vm, resources, haptics) {
        vm.events.collect { event ->
            when (event) {
                is ReadingQueueEvent.OpenBook -> currentOpenBook(event.id)
                is ReadingQueueEvent.Saved -> if (event.ok) haptics.confirm() else haptics.reject()
                is ReadingQueueEvent.Failed -> launch {
                    haptics.reject()
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showMessage(resources.getString(event.message), MessageTone.PROBLEM)
                }
                is ReadingQueueEvent.Deleted -> launch {
                    haptics.confirm()
                    snackbar.currentSnackbarData?.dismiss()
                    val undo = snackbar.showMessage(resources.getString(R.string.reading_queue_deleted, event.entry.title),
                        MessageTone.REMOVED, resources.getString(R.string.quotes_bookmarks_undo))
                    if (undo) vm.undo(event) else vm.finishDelete(event)
                }
            }
        }
    }
    ReadingQueueContent(entries, ready, busy, editor, snackbar, vm::coverFor,
        ReadingQueueActions(onBack, { vm.edit() }, vm::edit, vm::change, vm::dismissEditor, vm::save,
            vm::delete, { id ->
                vm.selectFileTarget(id)
                picker.launch(arrayOf("*/*"))
            }, vm::removeDraftFile, vm::startReading, vm::beginReorder, vm::move, vm::finishReorder, vm::moveAccessibly),
        addedEntryId = addedEntryId, onAddedEntryShown = vm::acknowledgeAddedEntry,
)
}

internal data class ReadingQueueActions(
    val back: () -> Unit = {},
    val add: () -> Unit = {},
    val edit: (ReadingQueueEntry) -> Unit = {},
    val change: (String?, String?, String?) -> Unit = { _, _, _ -> },
    val dismiss: () -> Unit = {},
    val save: () -> Unit = {},
    val delete: (ReadingQueueEntry) -> Unit = {},
    val pickFile: (String?) -> Unit = {},
    val removeDraftFile: () -> Unit = {},
    val startReading: (ReadingQueueEntry) -> Unit = {},
    val beginDrag: () -> Boolean = { false },
    val move: (String, Int) -> Unit = { _, _ -> },
    val endDrag: (Boolean) -> Unit = {},
    val accessibleMove: (String, Int) -> Boolean = { _, _ -> false },
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReadingQueueContent(
    entries: List<ReadingQueueEntry>, ready: Boolean, busy: Boolean, editor: ReadingQueueEditor?,
    snackbar: SnackbarHostState, coverOf: (Book) -> File? = { null }, actions: ReadingQueueActions = ReadingQueueActions(),
    addedEntryId: String? = null, onAddedEntryShown: (String) -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val list = rememberLazyListState()
    val reorder = remember(list) { ListReorder(list, firstStays = true, listIndex = ::queueListIndex) }
    val haptics = LocalFrogHaptics.current
    val keys = remember(entries) { entries.map { it.id } }
    val currentActions by rememberUpdatedState(actions)
    var discard by rememberSaveable { mutableStateOf(false) }
    var filePromptId by rememberSaveable { mutableStateOf<String?>(null) }
    var menuId by rememberSaveable { mutableStateOf<String?>(null) }
    // Keep the current modal mounted while the ViewModel delivers the editor.
    LaunchedEffect(editor?.id) { if (editor != null) menuId = null }
    val menuIndex = keys.indexOf(menuId)
    val menuEntry = entries.getOrNull(menuIndex)
    var choosingPosition by rememberSaveable(menuId) { mutableStateOf(false) }
    var returnToBook by rememberSaveable { mutableStateOf(false) }
    var movedId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(movedId, busy, keys) {
        val id = movedId ?: return@LaunchedEffect
        if (busy) return@LaunchedEffect
        val target = keys.indexOf(id)
        if (target >= 0) list.animateScrollToItem(queueListIndex(target))
        movedId = null
    }
    var dismissalRequested by remember { mutableStateOf(false) }
    val dismiss = {
        menuId = if (returnToBook) editor?.id else null
        dismissalRequested = menuId == null
        returnToBook = false
        actions.dismiss()
    }
    val closeEditor = { if (!busy) { if (editor?.dirty == true) discard = true else dismiss() } }
    var sheetEditor by remember { mutableStateOf(editor) }
    val mountedEditor = editor ?: sheetEditor
    val latestEditor by rememberUpdatedState(editor)
    val latestBusy by rememberUpdatedState(busy)
    val opensWithKeyboard = mountedEditor != null && mountedEditor.id == null
    val sheetState = key(mountedEditor != null || menuEntry != null) {
        // New entries stay at their live expanded anchor and reveal with the first IME frame.
        // A show spring would keep chasing the changing keyboard height. Existing entries
        // retain Material's normal entrance because they do not request the keyboard.
        rememberBottomSheetState(initialValue = if (opensWithKeyboard) SheetValue.Expanded else SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded), confirmValueChange = { value ->
            if (value != SheetValue.Hidden || latestEditor == null) true
            else if (latestBusy) false
            else if (latestEditor?.dirty == true) { discard = true; false }
            else { dismissalRequested = true; true }
        })
    }
    val sheetEntrance = remember(sheetState) { KeyboardSheetEntrance(opensWithKeyboard) }
    LaunchedEffect(editor, menuId) {
        if (editor != null) {
            sheetEditor = editor
            dismissalRequested = false
        }
        else if (sheetEditor != null) {
            val done = { sheetEditor = null; dismissalRequested = false }
            when {
                menuEntry != null -> done()
                opensWithKeyboard -> { sheetEntrance.sink(); done() }
                else -> slideAway(sheetState, done)
            }
        }
    }
    val sheetPresentation = readingEntrySheetPresentation(editor != null, mountedEditor != null, dismissalRequested,
        sheetHiding = sheetState.currentValue != SheetValue.Hidden && sheetState.targetValue == SheetValue.Hidden)
    // The modal window still intercepts touches during its exit. Restore the controls'
    // appearance at the start of that exit rather than after its final animation frame.
    val controlsEnabled = menuEntry == null && !busy && !sheetPresentation.blocksInteraction && reorder.id == null && filePromptId == null
    val addAction = remember(reorder) { { if (reorder.id == null) currentActions.add() } }
    LaunchedEffect(addedEntryId, keys, busy, editor != null, sheetEditor != null) {
        val id = addedEntryId ?: return@LaunchedEffect
        val index = keys.indexOf(id)
        if (index >= 0 && !busy && editor == null && sheetEditor == null) {
            // Wait for the new row to be measured after closing the editor.
            withFrameNanos { }
            list.animateScrollToItem(queueListIndex(index))
            onAddedEntryShown(id)
        }
    }
    val scope = rememberCoroutineScope()
    var leaving by remember(sheetState) { mutableStateOf(false) }
    // Every way out of a book's panel slides it away first; what was chosen happens as it goes.
    val leaveMenu: (() -> Unit) -> Unit = { then ->
        if (!leaving) {
            leaving = true
            scope.slideAway(sheetState) { menuId = null; leaving = false; then() }
        }
    }
    val resources = LocalResources.current
    // Only news about the order: an editor that opens has no room for it.
    var nowFirst by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(editor != null) { if (editor != null) nowFirst?.cancel() }
    val release: (Boolean) -> Unit = release@{ cancel ->
        val id = reorder.id ?: return@release
        val from = reorder.from
        val target = if (cancel) from else reorder.target
        reorder.release(target)
        if (target != from) {
            if (target == 0) list.requestScrollToItem(0)
            else list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
            actions.move(id, target)
        }
        actions.endDrag(cancel)
        if (!cancel) haptics.drop()
        scope.launch { reorder.settle(id, target) }
        val next = if (target == from) null else if (target == 0) entries.getOrNull(from) else if (from == 0) entries.getOrNull(1) else null
        // Never push out a message that still offers Undo.
        if (next != null && snackbar.currentSnackbarData == null) nowFirst = scope.launch {
            snackbar.showMessage(resources.getString(R.string.reading_queue_now_first, next.title), MessageTone.DONE)
        }
    }
    ReorderEffect(reorder, keys)
    DisposableEffect(reorder) {
        onDispose { if (reorder.id != null) { reorder.stop(); currentActions.endDrag(true) } }
    }
    BackHandler(busy || editor != null || reorder.id != null) {
        when {
            busy -> Unit
            reorder.id != null -> release(true)
            else -> closeEditor()
        }
    }
    Box(Modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier.texturedBackground(colors.surface),
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                expandedHeight = 48.dp,
                title = {
                    Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.profile_reading_queue), Modifier.weight(1f),
                            fontSize = 21.sp, lineHeight = 25.sp, letterSpacing = (-.55).sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val count = remember(entries) { entries.count { it.attachment?.fileName != null } }
                        Swapping(if (ready && entries.isNotEmpty()) stringResource(R.string.fr_ready_count, count, entries.size) else "") {
                            Text(it, fontSize = 13.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium, color = colors.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = { if (editor != null) closeEditor() else if (!busy) actions.back() }) {
                    Icon(frogIcon(R.drawable.ic_fr_arrow_left), stringResource(R.string.reader_back), Modifier.size(22.dp))
                } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
        snackbarHost = { if (sheetEditor == null) FrogSnackbarHost(snackbar) },
        // The app dock lies over this page; messages and Undo stay above it.
        floatingActionButton = { Spacer(Modifier.size(60.dp)) },
        floatingActionButtonPosition = FabPosition.End,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            val moving = rememberMoving(remember(entries) { entries.map { it.id } })
            if (!ready) SlowSpinner(Modifier.align(Alignment.Center))
            else LazyColumn(
                state = list, modifier = Modifier.fillMaxSize().reorderBounds(reorder), userScrollEnabled = reorder.id == null,
                contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 98.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (entries.isEmpty() && editor == null) item("empty") {
                    Column(itemMotion(moving).fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(frogIcon(R.drawable.ic_fr_book_open), null, Modifier.size(40.dp), tint = colors.primary)
                        Text(stringResource(R.string.reading_queue_empty), style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.reading_queue_empty_hint), style = MaterialTheme.typography.bodyMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = colors.onSurfaceVariant)
                    }
                }
                entries.forEachIndexed { index, entry ->
                    item(entry.id, contentType = "reading_intention") {
                        ReadingQueueItem(
                            entry, index, entries.size, entries.getOrNull(1)?.title, reorder, controlsEnabled, busy, coverOf,
                            onMenu = { menuId = entry.id },
                            onFile = { actions.pickFile(entry.id) },
                            onAskForFile = { filePromptId = entry.id },
                            onRead = { actions.startReading(entry) }, onDelete = { actions.delete(entry) },
                            onMove = { target -> actions.accessibleMove(entry.id, target) },
                            onDragStart = { pointerY ->
                                if (actions.beginDrag()) {
                                    if (reorder.start(entry.id, index, pointerY)) haptics.lift()
                                    else actions.endDrag(true)
                                }
                            },
                            onDragEnd = { cancel -> if (reorder.id == entry.id) release(cancel) },
                            modifier = itemMotion(placed = moving && !reorder.active),
                        )
                    }
                    if (index == 0 && entries.size > 1) item(QUEUE_LATER_KEY, contentType = "later") {
                        LaterLabel(itemMotion(placed = moving && !reorder.active)
                            .graphicsLayer { translationY = reorder.translation(QUEUE_LATER_KEY, 0f) })
                    }
                }
            }
            SlowProgressBar(busy, Modifier.align(Alignment.TopCenter))
        }
    }
    ScreenDock(dockAdd({ if (ready) addAction() }))
    }
    if (menuEntry != null || mountedEditor != null) {
        val editing = editor != null || menuEntry == null
        val backToBook = choosingPosition || editor?.id != null
        val closeSheet = {
            returnToBook = false
            if (editing) closeEditor() else menuId = null
        }
        ModalBottomSheet(
            onDismissRequest = closeSheet,
            sheetState = sheetState,
            containerColor = colors.floatingSurface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            scrimColor = colors.scrim.copy(alpha = .55f),
            dragHandle = null,
            properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !backToBook),
            sheetGesturesEnabled = !opensWithKeyboard || sheetEntrance.finished,
            // Keep the top boundary independent of the sheet's animated offset.
            // IME padding belongs outside the Surface/anchors: the whole sheet follows
            // the keyboard insets rather than growing from padding inside its content.
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                .standOnKeyboard(sheetState, sheetEntrance),
            contentWindowInsets = {
                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
            },
        ) {
            KeyboardLeavesWith(sheetState, sheetEntrance)
            if (opensWithKeyboard) FollowKeyboard(sheetEntrance,
                closing = sheetPresentation.closing)
            BackHandler(backToBook) {
                if (choosingPosition) choosingPosition = false
                else if (!busy) { returnToBook = true; closeEditor() }
            }
            Column(Modifier.fillMaxWidth().texturedBackground(colors.floatingSurface).padding(horizontal = 18.dp)
                .padding(top = 10.dp, bottom = 10.dp)) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp)
                    .background(colors.onSurfaceVariant.copy(alpha = .35f), RoundedCornerShape(2.dp)))
                Spacer(Modifier.height(6.dp))
                // The page that leaves keeps its own book while its data is already gone.
                val formEditor = rememberLast(mountedEditor)
                val menuPage = rememberLast(menuEntry?.let { it to menuIndex })
                val step = FrogMotion.rememberStep()
                AnimatedContent(editing && mountedEditor != null, transitionSpec = { step(targetState) }, label = "queue sheet") { form ->
                    if (form && formEditor != null) Column {
                        // One frame later, so a message of the list that is just being taken away does not flash here.
                        var opened by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) { withFrameNanos { }; opened = true }
                        if (opened) FrogSnackbarHost(snackbar)
                        ReadingQueueEditorForm(formEditor, busy || editor == null, actions, closeSheet,
                            autoFocusTitle = editor != null && formEditor.id == null,
                            index = keys.indexOf(formEditor.id), count = entries.size)
                    } else if (!form && menuPage != null) {
                        val (book, index) = menuPage
                        QueueBookSheet(book, index, entries, coverOf, choosingPosition,
                            close = { leaveMenu { } }, back = { choosingPosition = false }, positions = { choosingPosition = true },
                            edit = { if (!leaving) actions.edit(book) },
                            read = {
                                leaveMenu {
                                    if (book.attachment?.fileName != null) actions.startReading(book) else actions.pickFile(book.id)
                                }
                            },
                            delete = { leaveMenu { actions.delete(book) } },
                            move = { target ->
                                if (target == index) choosingPosition = false
                                else if (!leaving) {
                                    haptics.tick()
                                    leaveMenu { if (actions.accessibleMove(book.id, target)) movedId = book.id }
                                }
                            })
                    }
                }
            }
        }
    }
    entries.firstOrNull { it.id == filePromptId }?.let { entry ->
        QuestionSheet(
            title = stringResource(R.string.reading_queue_add_file),
            detail = stringResource(R.string.reading_queue_file_prompt, entry.title),
            confirm = stringResource(R.string.reading_queue_add_file),
            danger = false,
            icon = R.drawable.ic_fr_paperclip,
            onConfirm = { actions.pickFile(entry.id) },
            onDismiss = { filePromptId = null },
        )
    }
    if (discard) QuestionSheet(
        title = stringResource(R.string.reading_queue_discard_title),
        detail = stringResource(R.string.reading_queue_discard_hint),
        confirm = stringResource(R.string.reading_queue_discard),
        cancel = stringResource(R.string.reading_queue_keep_editing),
        onConfirm = { dismiss() },
        onDismiss = { discard = false; returnToBook = false },
    )
}
