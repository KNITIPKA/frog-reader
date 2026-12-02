package com.example.frogreader.ui.library

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frogreader.R
import com.example.frogreader.data.BookSharing
import com.example.frogreader.data.ReadingLogDeletion
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.EditableBookMetadata
import com.example.frogreader.ui.profile.readingLogProgressPercent
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.theme.floatingSurface

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookInfoScreen(
    bookId: String,
    onBack: () -> Unit,
    readingLogId: String? = null,
    reviewRequested: Boolean = false,
    editRequested: Boolean = false,
    onOpenBook: (() -> Unit)? = null,
    onEditReadingLog: (String) -> Unit = {},
    onOpenReadingLog: (String) -> Unit = {},
    onReadingLogDeleted: ((ReadingLogDeletion) -> Unit)? = null,
) {
    val model: BookInfoViewModel = viewModel(factory = BookInfoViewModel.factory(bookId, readingLogId))
    val state by model.state.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(editRequested && readingLogId == null) }
    var pendingEditorDirty by remember { mutableStateOf(false) }
    var discard by rememberSaveable { mutableStateOf(false) }
    var removingReading by rememberSaveable { mutableStateOf(false) }
    val readingDeletedCallback by rememberUpdatedState(onReadingLogDeleted ?: { _: ReadingLogDeletion -> onBack() })
    LaunchedEffect(state.readingRemoved) {
        if (state.readingRemoved) {
            val receipt = state.removedReading
            model.readingRemovalHandled()
            if (receipt != null) readingDeletedCallback(receipt) else onBack()
        }
    }
    val metadata: BookMetadataViewModel? = if (editing) viewModel(
        key = "metadata:$bookId",
        factory = BookMetadataViewModel.factory(bookId),
    ) else null
    val editor = metadata?.state?.collectAsStateWithLifecycle()?.value
    val savedAtEntry = remember(metadata) { metadata?.state?.value?.savedGeneration ?: 0 }
    LaunchedEffect(metadata) { metadata?.startEditing() }
    LaunchedEffect(editor?.savedGeneration) {
        if (editor != null && editor.savedGeneration > savedAtEntry) {
            pendingEditorDirty = false
            editing = false
        }
    }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val cancelEdit = {
        focus.clearFocus()
        keyboard?.hide()
        metadata?.discardChanges()
        pendingEditorDirty = false
        editing = false
    }
    val closeEdit = {
        if (editor?.busy != true) {
            if (editor?.dirty == true || pendingEditorDirty) discard = true else cancelEdit()
        }
    }
    BackHandler(editing, onBack = closeEdit)
    BackHandler(state.removingReading) { }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) metadata?.pickCover(uri)
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) metadata?.export(uri)
    }
    val actions = BookDetailsEditActions(
        change = { metadata?.change(it) },
        changeReview = { rating, review -> metadata?.changeReview(rating, review) },
        save = { focus.clearFocus(); keyboard?.hide(); metadata?.save() },
        cancel = closeEdit,
        pickCover = {
            focus.clearFocus()
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        removeCover = { metadata?.removeCover() },
        resetCover = { metadata?.resetCover() },
        export = { metadata?.let { export.launch(it.exportName()) } },
        retry = { metadata?.load() },
    )
    var reviewHandled by rememberSaveable { mutableStateOf(false) }
    var reviewSheet by rememberSaveable { mutableStateOf(false) }
    var draftReview by rememberSaveable { mutableStateOf("") }
    var originalReview by rememberSaveable { mutableStateOf("") }
    var discardReview by rememberSaveable { mutableStateOf(false) }
    val reviewDirty = draftReview.trim() != originalReview.trim()
    val currentReviewBusy by rememberUpdatedState(state.reviewSaving)
    val currentReviewDirty by rememberUpdatedState(reviewDirty)
    val closeReview = {
        if (!state.reviewSaving) {
            if (reviewDirty) discardReview = true else reviewSheet = false
        }
    }
    val reviewSheetState = key(reviewSheet) {
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            confirmValueChange = { target ->
                if (target != SheetValue.Hidden) true
                else if (currentReviewBusy) false
                else if (currentReviewDirty) {
                    discardReview = true
                    false
                } else true
            },
        )
    }
    val openReviewSheet = {
        val text = if (readingLogId != null) state.readingLogEntry?.review else state.book?.let { it.review.orEmpty() }
        if (text != null && !state.reviewSaving) {
            draftReview = text
            originalReview = text
            reviewSheet = true
        }
    }
    val editReview = {
        val reading = state.readingLogEntry
        if (reading != null) onEditReadingLog(reading.id)
        else openReviewSheet()
    }
    LaunchedEffect(reviewRequested, state.loading) {
        if (reviewRequested && !reviewHandled && !state.loading && state.book != null) {
            reviewHandled = true
            editReview()
        }
    }
    var seenReviewSave by remember(model) { mutableIntStateOf(state.reviewSavedGeneration) }
    LaunchedEffect(state.reviewSavedGeneration) {
        if (seenReviewSave != state.reviewSavedGeneration) {
            seenReviewSave = state.reviewSavedGeneration
            reviewSheet = false
        }
    }
    val context = LocalContext.current
    val activity = LocalActivity.current
    val isLight = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    LaunchedEffect(isLight) {
        val window = activity?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = isLight
            isAppearanceLightNavigationBars = isLight
        }
    }
    val chooserTitle = stringResource(R.string.book_info_share_chooser)
    LaunchedEffect(state.preparedShare) {
        val shared = state.preparedShare ?: return@LaunchedEffect
        try {
            context.startActivity(Intent.createChooser(BookSharing.intent(context, shared), chooserTitle))
            model.shareFinished()
        } catch (error: Exception) {
            model.shareFinished(error.message ?: "No app could open the share menu.")
        }
    }
    BookInfoContent(
        state = state,
        onBack = { if (!state.removingReading) { if (editing) closeEdit() else onBack() } },
        onEdit = { if (state.readingLogEntry != null) editReview() else editing = true },
        onShare = model::share,
        onReview = editReview,
        onOpenBook = onOpenBook,
        onRateBook = model::saveBookRating,
        onOpenReadingLog = onOpenReadingLog,
        onRemoveReading = { removingReading = true },
        onRateReadingLog = model::saveReadingLogRating,
        onEditReadingLogReview = openReviewSheet,
        editor = editor,
        editActions = actions,
        onPendingEditorDirtyChange = { pendingEditorDirty = it },
    )
    if (removingReading) {
        AlertDialog(
            onDismissRequest = { if (!state.removingReading) removingReading = false },
            containerColor = MaterialTheme.colorScheme.floatingSurface,
            title = { Text(stringResource(R.string.reading_log_delete_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.reading_log_delete_hint))
                    if (state.readingRemovalError) {
                        Text(
                            text = stringResource(R.string.reading_log_action_failed),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = model::removeReading, enabled = !state.removingReading) {
                    if (state.removingReading) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = stringResource(if (state.readingRemovalError) R.string.metadata_retry else R.string.reading_log_remove_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { removingReading = false }, enabled = !state.removingReading) {
                    Text(stringResource(R.string.library_delete_cancel))
                }
            },
        )
    }
    if (reviewSheet) {
        ModalBottomSheet(
            onDismissRequest = closeReview,
            sheetState = reviewSheetState,
            containerColor = MaterialTheme.colorScheme.floatingSurface,
            sheetGesturesEnabled = !state.reviewSaving,
            modifier = Modifier.imePadding(),
        ) {
            val sheetFocus = LocalFocusManager.current
            val sheetKeyboard = LocalSoftwareKeyboardController.current
            val reviewFocus = remember { FocusRequester() }
            val reviewLabel = stringResource(R.string.reading_log_review)
            var focusPending by rememberSaveable { mutableStateOf(true) }
            LaunchedEffect(reviewSheetState.currentValue, state.reviewSaving) {
                if (focusPending && reviewSheetState.currentValue == SheetValue.Expanded && !state.reviewSaving) {
                    focusPending = false
                    reviewFocus.requestFocus()
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(if (originalReview.isBlank()) R.string.reading_log_add_review else R.string.reading_log_edit_review),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    IconButton(onClick = closeReview, enabled = !state.reviewSaving) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.reading_queue_close))
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    val logColors = LocalFrogColors.current.readingLog
                    val sheetColors = MaterialTheme.colorScheme
                    OutlinedTextField(
                        value = draftReview,
                        onValueChange = { draftReview = it.take(20_000) },
                        modifier = Modifier.fillMaxWidth().focusRequester(reviewFocus)
                            .semantics { contentDescription = reviewLabel },
                        enabled = !state.reviewSaving,
                        placeholder = { Text(stringResource(R.string.reading_log_review_prompt)) },
                        minLines = 3,
                        maxLines = 8,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = logColors.noteContainer,
                            unfocusedContainerColor = logColors.noteContainer,
                            disabledContainerColor = logColors.noteContainer,
                            focusedBorderColor = sheetColors.primary,
                            unfocusedBorderColor = logColors.noteBorder,
                            disabledBorderColor = logColors.noteBorder,
                        ),
                    )
                    if (state.reviewError) {
                        Text(
                            text = stringResource(R.string.reading_log_save_failed),
                            color = sheetColors.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Button(
                    onClick = {
                        sheetFocus.clearFocus()
                        sheetKeyboard?.hide()
                        model.saveReview(draftReview)
                    },
                    enabled = !state.reviewSaving && reviewDirty,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                        .heightIn(min = 52.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(stringResource(R.string.edit_save))
                }
            }
        }
    }
    if (discard || discardReview) {
        AlertDialog(
            onDismissRequest = { discard = false; discardReview = false },
            containerColor = MaterialTheme.colorScheme.floatingSurface,
            title = { Text(stringResource(R.string.metadata_discard_title)) },
            text = { Text(stringResource(R.string.metadata_discard_hint)) },
            confirmButton = {
                TextButton(onClick = {
                    if (discard) {
                        discard = false
                        cancelEdit()
                    } else {
                        discardReview = false
                        reviewSheet = false
                    }
                }) {
                    Text(stringResource(R.string.metadata_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { discard = false; discardReview = false }) {
                    Text(stringResource(R.string.metadata_keep_editing))
                }
            },
        )
    }
    if (state.shareError != null) {
        var details by remember(state.shareError) { mutableStateOf(false) }
        AlertDialog(
            containerColor = MaterialTheme.colorScheme.floatingSurface,
            tonalElevation = 0.dp,
            onDismissRequest = model::dismissError,
            title = { Text(stringResource(R.string.book_info_share_error)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.book_info_share_error_hint))
                    TextButton(onClick = { details = !details }) { Text(stringResource(R.string.metadata_error_details)) }
                    if (details) {
                        SelectionContainer {
                            Text(
                                text = state.shareError.orEmpty(),
                                modifier = Modifier
                                    .heightIn(max = 220.dp)
                                    .verticalScroll(rememberScrollState()),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { model.dismissError(); model.share() }) {
                    Text(stringResource(R.string.metadata_retry))
                }
            },
            dismissButton = {
                TextButton(onClick = model::dismissError) {
                    Text(stringResource(R.string.metadata_close))
                }
            },
        )
    }
}

@Composable
internal fun BookInfoContent(
    state: BookInfoState,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onReview: () -> Unit = {},
    onOpenBook: (() -> Unit)? = null,
    onRateBook: ((Int?) -> Unit)? = null,
    onOpenReadingLog: (String) -> Unit = {},
    onRemoveReading: () -> Unit = {},
    onRateReadingLog: ((Int?) -> Unit)? = null,
    onEditReadingLogReview: (() -> Unit)? = null,
    editor: MetadataEditorState? = null,
    editActions: BookDetailsEditActions = BookDetailsEditActions(),
    onPendingEditorDirtyChange: (Boolean) -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
) {
    val colors = MaterialTheme.colorScheme
    val book = state.book ?: editor?.book

    // Reading Log entry detail view keeps its dedicated ReadingLog layout.
    if (state.readingLogEntry != null) {
        ReadingLogEntryInfoContent(
            state = state,
            book = book,
            onBack = onBack,
            onEdit = onEdit,
            onShare = onShare,
            onReview = onReview,
            onOpenReadingLog = onOpenReadingLog,
            onRemoveReading = onRemoveReading,
            onRateReadingLog = onRateReadingLog,
            onEditReadingLogReview = onEditReadingLogReview,
            scrollState = scrollState,
        )
        return
    }

    var aboutSaving by rememberSaveable { mutableStateOf(false) }
    var errorDetails by rememberSaveable(editor?.error) { mutableStateOf(false) }

    when {
        state.loading && book == null -> {
            Surface(Modifier.fillMaxSize(), color = colors.surface, contentColor = colors.onSurface) {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.metadata_back))
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
        }
        book == null -> {
            Surface(Modifier.fillMaxSize(), color = colors.surface, contentColor = colors.onSurface) {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.metadata_back))
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.book_info_missing), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
        else -> {
            val editScrollState = rememberScrollState()
            val canEdit = state.fileAvailable && book.format.supportsLibraryMetadataEditing

            AnimatedContent(
                targetState = editor != null,
                transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
                label = "bookInfoEditTransition",
            ) { isEditing ->
                if (isEditing && editor != null) {
                    BookMetadataEditorView(
                        book = book,
                        cover = state.cover,
                        editor = editor,
                        actions = editActions,
                        onShowAboutSaving = { aboutSaving = true },
                        onShowErrorDetails = { errorDetails = true },
                        onPendingDirtyChange = onPendingEditorDirtyChange,
                        scrollState = editScrollState,
                    )
                } else {
                    LibraryBookInfoView(
                        state = state,
                        book = book,
                        canEdit = canEdit,
                        onBack = onBack,
                        onEdit = onEdit,
                        onShare = onShare,
                        onOpenBook = onOpenBook,
                        onRateBook = onRateBook,
                        onEditReview = onReview,
                        onOpenReadingLog = onOpenReadingLog,
                        scrollState = scrollState,
                    )
                }
            }
        }
    }

    if (aboutSaving) {
        AlertDialog(
            onDismissRequest = { aboutSaving = false },
            containerColor = colors.floatingSurface,
            title = { Text(stringResource(R.string.metadata_about_saving)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(if (book?.format == BookFormat.PDF) R.string.pdf_metadata_hint else R.string.metadata_file_hint))
                    if (editor?.fileInfo?.titleOnly == true) {
                        Text(stringResource(R.string.metadata_palmdoc_hint))
                    } else {
                        editor?.fileInfo?.charset?.takeIf { it != "UTF-8" }?.let {
                            Text(stringResource(R.string.metadata_charset_hint, it))
                        }
                        if (book?.format == BookFormat.MOBI) {
                            Text(stringResource(R.string.metadata_mobi_hint))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { aboutSaving = false }) {
                    Text(stringResource(R.string.metadata_close))
                }
            },
        )
    }

    if (errorDetails && editor?.error != null) {
        AlertDialog(
            onDismissRequest = { errorDetails = false },
            containerColor = colors.floatingSurface,
            title = { Text(stringResource(R.string.metadata_error_details)) },
            text = {
                SelectionContainer {
                    Text(
                        text = editor.error,
                        modifier = Modifier
                            .heightIn(max = 300.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { errorDetails = false }) {
                    Text(stringResource(R.string.metadata_close))
                }
            },
        )
    }
}

@Composable
private fun ReadingLogEntryInfoContent(
    state: BookInfoState,
    book: com.example.frogreader.data.model.Book?,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onReview: () -> Unit,
    onOpenReadingLog: (String) -> Unit,
    onRemoveReading: () -> Unit,
    onRateReadingLog: ((Int?) -> Unit)?,
    onEditReadingLogReview: (() -> Unit)?,
    scrollState: ScrollState,
) {
    val colors = MaterialTheme.colorScheme
    val enabled = !state.removingReading
    var menu by remember { mutableStateOf(false) }
    val reading = state.readingLogEntry ?: return

    Surface(Modifier.fillMaxSize(), color = colors.surface, contentColor = colors.onSurface) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, enabled = enabled) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.metadata_back))
                }
                Text(
                    text = stringResource(R.string.reading_log_details),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FilledTonalButton(
                    onClick = onEdit,
                    enabled = enabled && !state.sharing,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Rounded.Edit, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.library_menu_edit))
                }
                Box {
                    IconButton(onClick = { menu = true }, enabled = enabled && !state.sharing) {
                        if (state.sharing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.MoreVert, stringResource(R.string.metadata_more_actions))
                    }
                    DropdownMenu(menu, { menu = false }, containerColor = colors.floatingSurface, tonalElevation = 0.dp) {
                        if (state.fileAvailable) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.book_info_share)) },
                                leadingIcon = { Icon(Icons.Rounded.Share, null) },
                                onClick = { menu = false; onShare() },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.reading_log_remove_action), color = colors.error) },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = colors.error) },
                            onClick = { menu = false; onRemoveReading() },
                        )
                    }
                }
            }

            if (book == null) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.book_info_missing), style = MaterialTheme.typography.bodyLarge)
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 680.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val resolvedFormat = if (!state.logOnly) state.fileInfo?.label ?: book.format.name else reading.bookFormat?.name
                        val resolvedProgress = readingLogProgressPercent(reading, state.activeProgressFraction)
                        ReadingLogHeroHeader(
                            entry = reading,
                            cover = state.cover,
                            progressPercent = resolvedProgress,
                            format = resolvedFormat,
                        )
                        ReadingLogDetails(
                            entry = reading,
                            onEdit = onReview,
                            format = resolvedFormat,
                            progressPercent = resolvedProgress,
                            onRate = onRateReadingLog,
                            onEditReview = onEditReadingLogReview ?: onReview,
                        )
                        val history = state.readingHistory.filter { it.id != reading.id }
                        if (history.isNotEmpty()) ReadingLogHistory(history, onOpenReadingLog)
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun BookPublicationSection(
    draft: EditableBookMetadata,
    change: ((EditableBookMetadata) -> Unit)? = null,
    enabled: Boolean = true,
    expandedInitially: Boolean = false,
) {
    var expanded by rememberSaveable { mutableStateOf(expandedInitially) }
    val unspecified = stringResource(R.string.book_info_not_specified)
    BookDetailSection(stringResource(R.string.metadata_edition)) {
        BookDetailPair(first = { modifier ->
            BookDetailField(
                draft.series, modifier, label = stringResource(R.string.details_series), placeholder = unspecified,
                onChange = change?.let { { series -> it(draft.copy(series = series)) } }, enabled = enabled,
            )
        }, second = { modifier ->
            BookDetailField(
                draft.seriesNumber, modifier, label = stringResource(R.string.metadata_series_number), placeholder = unspecified,
                onChange = change?.let { { number -> it(draft.copy(seriesNumber = number)) } }, enabled = enabled, maxLines = 1,
                isError = draft.seriesNumber.isNotBlank() && (draft.series.isBlank() || draft.seriesNumber.toFloatOrNull()?.let { it.isFinite() && it >= 0 } != true),
                supportingText = stringResource(R.string.metadata_series_hint),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
            )
        })
        BookDetailPair(first = { modifier ->
            BookDetailField(
                draft.publisher, modifier, label = stringResource(R.string.details_publisher), placeholder = unspecified,
                onChange = change?.let { { publisher -> it(draft.copy(publisher = publisher)) } }, enabled = enabled,
            )
        }, second = { modifier ->
            BookDetailField(
                draft.year, modifier, label = stringResource(R.string.details_year), placeholder = unspecified,
                onChange = change?.let { { year -> it(draft.copy(year = year)) } }, enabled = enabled, maxLines = 1,
                isError = draft.year.isNotBlank() && !draft.year.matches(BookYearRegex),
                supportingText = stringResource(R.string.metadata_year_hint),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            )
        })
        TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(0.dp)) {
            Text(stringResource(R.string.book_details_more))
            Spacer(Modifier.width(6.dp))
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.size(20.dp))
        }
        if (expanded) {
            BookDetailPair(first = { modifier ->
                BookDetailField(
                    draft.language, modifier, label = stringResource(R.string.details_language), placeholder = unspecified,
                    onChange = change?.let { { language -> it(draft.copy(language = language)) } }, enabled = enabled, maxLines = 1,
                    isError = draft.language.isNotBlank() && !draft.language.matches(BookLanguageRegex),
                    supportingText = stringResource(R.string.metadata_language_hint),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
            }, second = { modifier ->
                BookDetailField(
                    draft.isbn, modifier, label = stringResource(R.string.details_isbn), placeholder = unspecified,
                    onChange = change?.let { { isbn -> it(draft.copy(isbn = isbn)) } }, enabled = enabled,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
                )
            })
            BookDetailField(
                draft.translators.joinToString("\n"), label = stringResource(R.string.details_translators), placeholder = unspecified,
                onChange = change?.let { { translators -> it(draft.copy(translators = translators.split('\n'))) } }, enabled = enabled,
                supportingText = stringResource(R.string.metadata_one_per_line),
            )
        }
    }
}

private val BookYearRegex = Regex("[0-9]{4}")
private val BookLanguageRegex = Regex("[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})*")
