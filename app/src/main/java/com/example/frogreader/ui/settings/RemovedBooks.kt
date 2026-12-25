package com.example.frogreader.ui.settings

import com.example.frogreader.ui.components.MessageTone
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.parser.BookParsers
import com.example.frogreader.ui.components.FrogSheet
import com.example.frogreader.ui.components.SheetConfirm
import com.example.frogreader.ui.components.SheetError
import com.example.frogreader.ui.components.SheetHeading
import com.example.frogreader.ui.components.SheetPrimary
import com.example.frogreader.ui.components.SheetQuestion
import com.example.frogreader.ui.components.SheetRow
import com.example.frogreader.ui.components.SheetTone
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.library.BookFileSheet
import com.example.frogreader.ui.library.readPercent
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.motion.rememberLast
import com.example.frogreader.ui.profile.AnnotationBookCover
import com.example.frogreader.ui.profile.SlowProgressBar
import com.example.frogreader.ui.profile.rowShape
import com.example.frogreader.ui.stats.readingTime
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.sheetControl
import java.io.File

@Composable
internal fun RemovedBooksPage(
    onBack: () -> Unit,
    onOpenReading: (String) -> Unit,
    onOpenPassages: (String) -> Unit,
    onShowMessage: (String, MessageTone) -> Unit,
    viewModel: RemovedBooksViewModel = viewModel(factory = RemovedBooksViewModel.Factory),
) {
    val all by viewModel.books.collectAsStateWithLifecycle()
    val books = remember(all) { all.filter { it.archived }.sortedBy { it.title.lowercase() } }
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val pickedFile by viewModel.pickedFile.collectAsStateWithLifecycle()
    val haptics = LocalFrogHaptics.current
    val resources = LocalResources.current
    val show by rememberUpdatedState(onShowMessage)
    var eraseFailed by remember { mutableStateOf(false) }
    // The system picker may outlive this screen, so the book it is for is remembered with the state.
    var returning by rememberSaveable { mutableStateOf<String?>(null) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val id = returning
        returning = null
        if (uri != null && id != null) viewModel.returnWithFile(id, uri)
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val id = returning
        returning = null
        if (tree != null && id != null) viewModel.returnWithFolder(id, tree)
    }
    LaunchedEffect(viewModel, resources, haptics) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                is RemovedBooksEvent.Returned -> {
                    haptics.confirm()
                    show(resources.getString(R.string.removed_returned, event.title), MessageTone.DONE)
                }
                is RemovedBooksEvent.AlreadyInLibrary -> {
                    haptics.reject()
                    show(resources.getString(R.string.removed_already_here, event.title), MessageTone.NOTE)
                }
                RemovedBooksEvent.ReturnFailed -> {
                    haptics.reject()
                    show(resources.getString(R.string.removed_return_failed), MessageTone.PROBLEM)
                }
                RemovedBooksEvent.Erased -> haptics.confirm()
                RemovedBooksEvent.EraseFailed -> {
                    haptics.reject()
                    eraseFailed = true
                }
            }
        }
    }
    RemovedBooksContent(books, busy, eraseFailed, onBack, viewModel::coverOf, RemovedBookActions(
        returnToLibrary = { book ->
            returning = book.id
            if (book.canRefreshMarkdownBundleFromFolder) folderPicker.launch(null)
            else filePicker.launch(BookParsers.SUPPORTED_MIME_TYPES)
        },
        openReading = { onOpenReading(it.id) },
        openPassages = { onOpenPassages(it.id) },
        erase = { eraseFailed = false; viewModel.erase(it.id) },
        forgetFailure = { eraseFailed = false },
    ))
    pickedFile?.let { BookFileSheet(it, { choice, _ -> viewModel.answerPickedFile(choice) }, mayAdd = false) }
}

internal data class RemovedBookActions(
    val returnToLibrary: (Book) -> Unit = {},
    val openReading: (Book) -> Unit = {},
    val openPassages: (Book) -> Unit = {},
    val erase: (Book) -> Unit = {},
    val forgetFailure: () -> Unit = {},
)

@Composable
internal fun RemovedBooksContent(
    books: List<Book>, busy: Boolean, eraseFailed: Boolean, onBack: () -> Unit,
    coverOf: (Book) -> File? = { null }, actions: RemovedBookActions = RemovedBookActions(),
) {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    SettingsPageFrame(stringResource(R.string.fr_archive), onBack) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp)) {
                if (books.isEmpty()) item("empty") { NoRemovedBooks(Modifier.animateItem()) }
                else item("intro") {
                    Text(stringResource(R.string.removed_intro),
                        Modifier.animateItem().padding(start = 8.dp, end = 8.dp, bottom = 18.dp),
                        fontSize = 14.5.sp, lineHeight = 21.sp, letterSpacing = 0.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                itemsIndexed(books, key = { _, book -> book.id }) { index, book ->
                    RemovedBookRow(book, coverOf, first = index == 0, last = index == books.lastIndex, enabled = !busy,
                        Modifier.animateItem(FrogMotion.fadeAlpha, FrogMotion.itemPlacement, FrogMotion.fadeAlpha)
                            .padding(bottom = if (index == books.lastIndex) 0.dp else 3.dp)) { selectedId = book.id }
                }
            }
            SlowProgressBar(busy, Modifier.align(Alignment.TopCenter))
        }
    }
    val selected = books.firstOrNull { it.id == selectedId }
    val shown = rememberLast(selected)
    // Erasing takes the book off the list; the panel then leaves with the book it was about.
    if (selectedId != null && shown != null) RemovedBookSheet(shown, coverOf, open = selected != null, busy, eraseFailed, actions) {
        selectedId = null
        actions.forgetFailure()
    }
}

@Composable
private fun RemovedBookRow(book: Book, coverOf: (Book) -> File?, first: Boolean, last: Boolean, enabled: Boolean,
    modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val press = remember { MutableInteractionSource() }
    Surface(onClick, modifier.pressScale(press, 2.dp), enabled = enabled, shape = rowShape(first, last, 22.dp),
        color = colors.cardSurface, contentColor = colors.onSurface, interactionSource = press) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AnnotationBookCover(book, coverOf, width = 46.dp, height = 68.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(book.title, fontSize = 16.sp, lineHeight = 20.sp, letterSpacing = (-.2).sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                book.author?.takeIf(String::isNotBlank)?.let {
                    Text(it, fontSize = 13.5.sp, lineHeight = 18.sp, letterSpacing = 0.sp, color = colors.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(keptSummary(book, passages = true), fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium,
                    color = colors.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(frogIcon(R.drawable.ic_fr_chevron_right), null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
        }
    }
}

/** What is left of the book: how far it was read, how long, and with [passages] what was saved from it. */
@Composable
private fun keptSummary(book: Book, passages: Boolean): String = buildList {
    add(when {
        book.hasFinishedReading -> stringResource(R.string.removed_finished)
        book.readPercent > 0 -> stringResource(R.string.removed_read, book.readPercent)
        else -> stringResource(R.string.removed_not_started)
    })
    if (book.readingSeconds >= 60) add(readingTime(book.readingSeconds))
    if (passages && book.quotes.isNotEmpty()) add(pluralStringResource(R.plurals.quotes_bookmarks_quotes_count, book.quotes.size, book.quotes.size))
    if (passages && book.bookmarks.isNotEmpty()) add(pluralStringResource(R.plurals.quotes_bookmarks_bookmarks_count, book.bookmarks.size, book.bookmarks.size))
}.joinToString(" · ") { it.replace(' ', '\u00A0') } // A count never parts from its word.

@Composable
private fun RemovedBookSheet(
    book: Book, coverOf: (Book) -> File?, open: Boolean, busy: Boolean, eraseFailed: Boolean,
    actions: RemovedBookActions, onDismiss: () -> Unit,
) {
    var erasing by rememberSaveable(book.id) { mutableStateOf(false) }
    val leaveQuestion = { if (!busy) { erasing = false; actions.forgetFailure() } }
    FrogSheet(onDismiss, onBack = if (erasing) leaveQuestion else null, open = open, mayClose = { !busy || !open }) { close ->
        val step = FrogMotion.rememberStep()
        AnimatedContent(erasing, label = "removed book page", transitionSpec = { step(targetState) }) { question ->
            Column(Modifier.fillMaxWidth()) {
                if (question) {
                    SheetQuestion(stringResource(R.string.fr_forget), stringResource(R.string.fr_forget_note, book.title)) {
                        if (!busy) close(onDismiss)
                    }
                    SheetError(stringResource(R.string.removed_erase_failed).takeIf { eraseFailed })
                    SheetConfirm(stringResource(R.string.library_delete_cancel), stringResource(R.string.removed_erase_confirm),
                        onCancel = leaveQuestion, onConfirm = { actions.erase(book) },
                        cancelColor = MaterialTheme.colorScheme.sheetControl, enabled = !busy)
                } else {
                    SheetHeading(book.title, book.author, keptSummary(book, passages = false), { close(onDismiss) }, Modifier.padding(top = 12.dp, bottom = 14.dp)) {
                        AnnotationBookCover(book, coverOf, width = 56.dp, height = 84.dp)
                    }
                    SheetPrimary(stringResource(R.string.removed_return), stringResource(
                        if (book.canRefreshMarkdownBundleFromFolder) R.string.removed_return_folder else R.string.removed_return_file),
                        { close { onDismiss(); actions.returnToLibrary(book) } }, joined = false)
                    Spacer(Modifier.height(9.dp))
                    val saved = book.quotes.size + book.bookmarks.size
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        SheetRow(R.drawable.ic_fr_chart_column, stringResource(R.string.fr_my_reading),
                            { close { onDismiss(); actions.openReading(book) } }, first = true, last = saved == 0)
                        if (saved > 0) SheetRow(R.drawable.ic_fr_quote, stringResource(R.string.fr_saved),
                            { close { onDismiss(); actions.openPassages(book) } }, last = true, value = saved.toString())
                    }
                    Spacer(Modifier.height(9.dp))
                    SheetRow(R.drawable.ic_fr_trash_2, stringResource(R.string.fr_erase), { erasing = true },
                        first = true, last = true, detail = stringResource(R.string.removed_erase_hint), tone = SheetTone.DANGER, trailing = null)
                }
            }
        }
    }
}

@Composable
private fun NoRemovedBooks(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(vertical = 44.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(46.dp).background(colors.highlightSurface, RoundedCornerShape(15.dp)), Alignment.Center) {
            Icon(frogIcon(R.drawable.ic_fr_book_x), null, Modifier.size(21.dp), tint = colors.onHighlightSurface)
        }
        Spacer(Modifier.height(3.dp))
        Text(stringResource(R.string.fr_archive_empty), fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = (-.2).sp,
            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(stringResource(R.string.removed_empty_hint), fontSize = 13.5.sp, lineHeight = 19.sp, letterSpacing = 0.sp,
            color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
