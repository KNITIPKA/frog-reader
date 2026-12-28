package com.example.frogreader.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import com.example.frogreader.ui.components.NameSheet
import com.example.frogreader.ui.components.NoteSheet
import com.example.frogreader.ui.motion.rememberLast
import com.example.frogreader.ui.motion.turnedWhen
import com.example.frogreader.ui.pluralText
import com.example.frogreader.ui.theme.texturedBackground
import com.example.frogreader.ui.components.showMessage
import com.example.frogreader.ui.components.MessageTone
import com.example.frogreader.ui.components.QuestionSheet
import com.example.frogreader.ui.motion.Unfolding
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frogreader.R
import com.example.frogreader.data.BookSharing
import com.example.frogreader.data.ReadingLogDeletion
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.EditableBookMetadata
import com.example.frogreader.data.model.MarkdownBundleOrigin
import com.example.frogreader.ui.components.FrogSnackbarHost
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.dock.DockItem
import com.example.frogreader.ui.dock.DockPage
import com.example.frogreader.ui.dock.DockSpec
import com.example.frogreader.ui.dock.ScreenDock
import com.example.frogreader.ui.motion.LocalFrogHaptics

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookInfoScreen(
    bookId: String,
    onBack: () -> Unit,
    readingLogId: String? = null,
    initialPassId: String? = null,
    reviewRequested: Boolean = false,
    editRequested: Boolean = false,
    startReadingTab: Boolean = false,
    onPassages: (() -> Unit)? = null,
    onOpenBook: (() -> Unit)? = null,
    onOpenMarkdownNote: ((String) -> Unit)? = null,
    onEditReadingLog: (String) -> Unit = {},
    onReadingLogDeleted: ((ReadingLogDeletion) -> Unit)? = null,
) {
    val model: BookInfoViewModel = viewModel(factory = BookInfoViewModel.factory(bookId, readingLogId))
    val state by model.state.collectAsStateWithLifecycle()
    var chosenPass by rememberSaveable(bookId, readingLogId) { mutableStateOf(initialPassId) }
    val pass = state.readingHistory.firstOrNull { it.id == chosenPass } ?: state.readingLogEntry
        ?: state.readingHistory.firstOrNull { it.id == state.book?.activeReadingLogId }
        ?: state.readingHistory.maxByOrNull { it.createdAtMillis }
    var reviewTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var removalTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf(editRequested && readingLogId == null) }
    var pendingEditorDirty by remember { mutableStateOf(false) }
    var discard by rememberSaveable { mutableStateOf(false) }
    var removingReading by rememberSaveable { mutableStateOf(false) }
    var renamingBundle by rememberSaveable { mutableStateOf(false) }
    val readingDeletedCallback by rememberUpdatedState(onReadingLogDeleted ?: { _: ReadingLogDeletion -> onBack() })
    val scope = rememberCoroutineScope()
    val haptics = LocalFrogHaptics.current
    LaunchedEffect(state.readingRemoved) {
        if (state.readingRemoved) {
            haptics.confirm()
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
            haptics.confirm()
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
    BackHandler(state.removingReading) { }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) metadata?.pickCover(uri)
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) metadata?.export(uri)
    }
    val relinkFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
        model.dismissBundleAccessLost()
        if (treeUri != null) model.refreshBundleFromFolder(overrideTreeUri = treeUri)
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current
    LaunchedEffect(state.bundleRefreshFeedback, resources) {
        val feedback = state.bundleRefreshFeedback ?: return@LaunchedEffect
        model.clearBundleRefreshFeedback()
        when (feedback) {
            is BookInfoRefreshFeedback.Updated -> haptics.confirm()
            BookInfoRefreshFeedback.Failed -> haptics.reject()
            BookInfoRefreshFeedback.UpToDate -> Unit
        }
        val message = when (feedback) {
            is BookInfoRefreshFeedback.Updated -> {
                val notes = context.pluralText(
                    R.plurals.markdown_bundle_note_count,
                    feedback.noteCount,
                    feedback.noteCount,
                )
                resources.getString(R.string.markdown_bundle_refreshed, notes)
            }

            BookInfoRefreshFeedback.UpToDate -> resources.getString(R.string.markdown_bundle_up_to_date)
            BookInfoRefreshFeedback.Failed -> resources.getString(R.string.markdown_bundle_refresh_failed)
        }
        snackbarHostState.showMessage(message, when (feedback) {
            is BookInfoRefreshFeedback.Updated -> MessageTone.DONE
            BookInfoRefreshFeedback.UpToDate -> MessageTone.NOTE
            BookInfoRefreshFeedback.Failed -> MessageTone.PROBLEM
        })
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
    // Set once the panel is meant to go, saved or discarded: from then on nothing in it holds it back.
    var reviewLeaving by remember { mutableStateOf(false) }
    val leaveReview = { reviewLeaving = true }
    val openReviewSheet = {
        reviewTarget = pass?.id
        val text = pass?.review ?: state.book?.review.orEmpty()
        if (!state.reviewSaving) {
            draftReview = text
            originalReview = text
            reviewLeaving = false
            reviewSheet = true
        }
    }
    LaunchedEffect(reviewRequested, state.loading) {
        if (reviewRequested && !reviewHandled && !state.loading && state.book != null) {
            reviewHandled = true
            openReviewSheet()
        }
    }
    var seenReviewSave by remember(model) { mutableIntStateOf(state.reviewSavedGeneration) }
    LaunchedEffect(state.reviewSavedGeneration) {
        if (seenReviewSave != state.reviewSavedGeneration) {
            seenReviewSave = state.reviewSavedGeneration
            haptics.confirm()
            if (reviewSheet) leaveReview()
        }
    }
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
    Box(Modifier.fillMaxSize()) {
        BookInfoContent(
            state = state,
            startReadingTab = startReadingTab,
            readingOnly = readingLogId != null,
            onPassages = onPassages,
            onBack = { if (!state.removingReading) { if (editing) closeEdit() else onBack() } },
            onEdit = { editing = true },
            onRename = if (readingLogId == null && state.book?.isMarkdownBundle == true) {
                {
                    renamingBundle = true
                }
            } else {
                null
            },
            onRefreshBundle = if (readingLogId == null && state.book?.canRefreshMarkdownBundleFromFolder == true) {
                { model.refreshBundleFromFolder() }
            } else {
                null
            },
            onShare = model::share,
            onReview = openReviewSheet,
            onOpenBook = onOpenBook,
            onOpenMarkdownNote = onOpenMarkdownNote,
            onRateBook = model::saveBookRating,
            activePass = pass,
            onChoosePass = { chosenPass = it },
            onEditPass = onEditReadingLog,
            onRemoveReading = { removalTarget = pass?.id; removingReading = true },
            onRateReadingLog = { model.saveReadingLogRating(it, pass?.id) },
            editor = editor,
            editActions = actions,
            onPendingEditorDirtyChange = { pendingEditorDirty = it },
        )
        FrogSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        )
    }
    if (state.bundleRefreshAccessLost) QuestionSheet(
        title = stringResource(R.string.markdown_bundle_refresh_access_lost_title),
        detail = stringResource(R.string.markdown_bundle_refresh_access_lost_message),
        confirm = stringResource(R.string.markdown_bundle_refresh_pick_folder),
        danger = false,
        onConfirm = { relinkFolderPicker.launch(null) },
        onDismiss = model::dismissBundleAccessLost,
    )
    if (renamingBundle) NameSheet(
        title = stringResource(markdownOriginRenameTitleRes(state.book?.markdownBundleOrigin ?: MarkdownBundleOrigin.MDZIP)),
        placeholder = stringResource(R.string.markdown_bundle_name_hint),
        confirm = stringResource(R.string.markdown_bundle_rename_save),
        initial = state.book?.title.orEmpty(),
        onConfirm = model::renameBook,
        onDismiss = { renamingBundle = false },
    )
    if (removingReading) QuestionSheet(
        title = stringResource(R.string.reading_log_delete_title),
        detail = stringResource(R.string.reading_log_delete_hint),
        confirm = stringResource(if (state.readingRemovalError) R.string.metadata_retry else R.string.reading_log_remove_action),
        icon = R.drawable.ic_fr_trash_2,
        waits = true,
        busy = state.removingReading,
        error = stringResource(R.string.reading_log_action_failed).takeIf { state.readingRemovalError },
        onConfirm = { model.removeReading(removalTarget) },
        onDismiss = { removingReading = false },
    )
    if (reviewSheet) ReviewSheet(
        title = stringResource(if (originalReview.isBlank()) R.string.reading_log_add_review else R.string.reading_log_edit_review),
        text = draftReview,
        onChange = { draftReview = it.take(20_000) },
        open = !reviewLeaving,
        dirty = reviewDirty,
        saving = state.reviewSaving,
        failed = state.reviewError,
        onSave = { model.saveReview(draftReview, reviewTarget) },
        onAskToDiscard = { discardReview = true },
        onDismiss = { reviewSheet = false },
    )
    if (discard || discardReview) QuestionSheet(
        title = stringResource(R.string.metadata_discard_title),
        detail = stringResource(R.string.metadata_discard_hint),
        confirm = stringResource(R.string.metadata_discard),
        cancel = stringResource(R.string.metadata_keep_editing),
        onConfirm = if (discard) cancelEdit else ({ leaveReview() }),
        onDismiss = { discard = false; discardReview = false },
    )
    if (state.shareError != null) NoteSheet(stringResource(R.string.book_info_share_error), onDismiss = model::dismissError,
        action = stringResource(R.string.metadata_retry), onAction = model::share) {
        Text(stringResource(R.string.book_info_share_error_hint))
        ErrorDetails(rememberLast(state.shareError).orEmpty())
    }
}

/** What went wrong in the program's own words, out of the way until asked for. */
@Composable
private fun ErrorDetails(text: String) {
    var open by remember { mutableStateOf(false) }
    Column {
        Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable { open = !open }.heightIn(min = 40.dp).padding(end = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.metadata_error_details), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Icon(frogIcon(R.drawable.ic_fr_chevron_down), null, Modifier.size(16.dp).turnedWhen(open), tint = MaterialTheme.colorScheme.primary)
        }
        Unfolding(open) { SelectionContainer { Text(text, fontSize = 13.sp, lineHeight = 18.sp) } }
    }
}

@Composable
internal fun BookInfoContent(
    state: BookInfoState,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onRename: (() -> Unit)? = null,
    onRefreshBundle: (() -> Unit)? = null,
    onReview: () -> Unit = {},
    onOpenBook: (() -> Unit)? = null,
    onOpenMarkdownNote: ((String) -> Unit)? = null,
    onRateBook: ((Int?) -> Unit)? = null,
    activePass: com.example.frogreader.data.model.ReadingLogEntry? = null,
    onChoosePass: (String) -> Unit = {},
    onEditPass: (String) -> Unit = {},
    onRemoveReading: () -> Unit = {},
    onRateReadingLog: ((Int?) -> Unit)? = null,
    editor: MetadataEditorState? = null,
    editActions: BookDetailsEditActions = BookDetailsEditActions(),
    onPendingEditorDirtyChange: (Boolean) -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
    startReadingTab: Boolean = false,
    readingOnly: Boolean = state.readingLogEntry != null,
    onPassages: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val book = state.book ?: editor?.book

    var readingTab by rememberSaveable { mutableStateOf(startReadingTab || readingOnly) }
    val readingScroll = rememberScrollState()
    var aboutSaving by rememberSaveable { mutableStateOf(false) }
    var errorDetails by rememberSaveable(editor?.error) { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
    when {
        state.loading && book == null -> {
            Surface(Modifier.fillMaxSize(), color = colors.surface, contentColor = colors.onSurface) {
                Column(Modifier.fillMaxSize().texturedBackground(colors.surface).statusBarsPadding().navigationBarsPadding()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) {
                            Icon(frogIcon(R.drawable.ic_fr_arrow_left), stringResource(R.string.metadata_back))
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
                Column(Modifier.fillMaxSize().texturedBackground(colors.surface).statusBarsPadding().navigationBarsPadding()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) {
                            Icon(frogIcon(R.drawable.ic_fr_arrow_left), stringResource(R.string.metadata_back))
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.book_info_missing), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
        else -> {
            val canEdit = !readingOnly && state.fileAvailable && book.format.supportsLibraryMetadataEditing

            LibraryBookInfoView(
                readingTab = readingTab,
                readingOnly = readingOnly,
                onPassages = onPassages,
                state = state,
                book = book,
                canEdit = canEdit,
                onBack = onBack,
                onEdit = onEdit,
                onRename = onRename,
                onRefreshBundle = onRefreshBundle,
                onShare = onShare,
                onOpenBook = onOpenBook,
                onOpenMarkdownNote = onOpenMarkdownNote,
                onRateBook = onRateBook,
                onEditReview = onReview,
                activePass = activePass,
                onChoosePass = onChoosePass,
                onEditPass = onEditPass,
                onRatePass = onRateReadingLog,
                onRemovePass = onRemoveReading,
                scrollState = scrollState,
                readingScroll = readingScroll,
            )
        }
    }
        ScreenDock(if (readingOnly || book == null && !state.loading) DockSpec.None else bookTabs(readingTab) { readingTab = it })
        // Over the book, which keeps its place and its open parts underneath.
        DockPage(stringResource(R.string.book_details_edit_title), editor, onBack) { editing ->
            val edited = book ?: editing.book
            if (edited != null) BookMetadataEditorView(
                book = edited,
                cover = state.cover,
                editor = editing,
                actions = editActions,
                onShowAboutSaving = { aboutSaving = true },
                onShowErrorDetails = { errorDetails = true },
                onPendingDirtyChange = onPendingEditorDirtyChange,
                scrollState = rememberScrollState(),
            )
        }
    }

    if (aboutSaving) NoteSheet(stringResource(R.string.metadata_about_saving), onDismiss = { aboutSaving = false }) {
        Text(stringResource(if (book?.format == BookFormat.PDF) R.string.pdf_metadata_hint else R.string.metadata_file_hint))
        if (editor?.fileInfo?.titleOnly == true) Text(stringResource(R.string.metadata_palmdoc_hint))
        else {
            editor?.fileInfo?.charset?.takeIf { it != "UTF-8" }?.let { Text(stringResource(R.string.metadata_charset_hint, it)) }
            if (book?.format == BookFormat.MOBI) Text(stringResource(R.string.metadata_mobi_hint))
        }
    }

    if (errorDetails && editor?.error != null) NoteSheet(stringResource(R.string.metadata_error_details), onDismiss = { errorDetails = false }) {
        SelectionContainer { Text(editor.error) }
    }
}

@Composable
private fun bookTabs(reading: Boolean, select: (Boolean) -> Unit) = DockSpec(listOf(
    DockItem("book:info", frogIcon(R.drawable.ic_fr_info), stringResource(R.string.fr_book), selected = !reading) { select(false) },
    DockItem("book:reading", frogIcon(R.drawable.ic_fr_chart_column), stringResource(R.string.fr_my_reading), selected = reading) { select(true) },
))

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
            Icon(if (expanded) frogIcon(R.drawable.ic_fr_chevron_up) else frogIcon(R.drawable.ic_fr_chevron_down), null, Modifier.size(20.dp))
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

internal val BookYearRegex = Regex("[0-9]{4}")
internal val BookLanguageRegex = Regex("[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})*")
