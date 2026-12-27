package com.example.frogreader.ui.profile

import androidx.annotation.DrawableRes
import androidx.annotation.PluralsRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.Bookmark
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.components.showMessage
import com.example.frogreader.ui.components.MessageTone
import com.example.frogreader.ui.components.FrogSnackbarHost
import com.example.frogreader.ui.components.QuestionSheet
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.library.FrogSearchField
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.nav.InnerPages
import com.example.frogreader.ui.pluralText
import com.example.frogreader.ui.theme.sheetControl
import com.example.frogreader.ui.theme.texturedBackground
import com.example.frogreader.ui.theme.dockSurface
import java.io.File
import kotlinx.coroutines.flow.collectLatest

@Composable
fun QuotesAndBookmarksScreen(
    initialBookId: String? = null,
    /** Only [initialBookId] is shown, and Back leaves the screen. */
    alone: Boolean = false,
    onBack: () -> Unit,
    onOpenQuoteOrBookmark: (bookId: String, quoteId: String?, bookmarkId: String?) -> Unit,
    onBookInfo: (String) -> Unit,
) {
    val model: QuotesAndBookmarksViewModel = viewModel(factory = QuotesAndBookmarksViewModel.Factory)
    LaunchedEffect(initialBookId) { if (initialBookId != null) model.selectBook(initialBookId) }
    val books by model.books.collectAsStateWithLifecycle()
    val collectionState by model.collectionState.collectAsStateWithLifecycle()
    val annotationsState by model.annotationsState.collectAsStateWithLifecycle()
    val selectedBookId by model.selectedBookId.collectAsStateWithLifecycle()
    val libraryQuery by model.libraryQuery.collectAsStateWithLifecycle()
    val bookQuery by model.bookQuery.collectAsStateWithLifecycle()
    val newestFirst by model.newestFirst.collectAsStateWithLifecycle()
    val bookmarksNewestFirst by model.bookmarksNewestFirst.collectAsStateWithLifecycle()
    val editor by model.editor.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val haptics = LocalFrogHaptics.current
    LaunchedEffect(model, resources, haptics) {
        model.events.collectLatest { event ->
            when (event) {
                QuotesAndBookmarksEvent.Failed -> {
                    haptics.reject()
                    snackbar.showMessage(resources.getString(R.string.quotes_bookmarks_write_error), MessageTone.PROBLEM)
                }
                is QuotesAndBookmarksEvent.Deleted -> {
                    haptics.confirm()
                    val undo = snackbar.showMessage(
                        resources.getString(if (event.quote != null) R.string.quotes_bookmarks_quote_deleted else R.string.quotes_bookmarks_bookmark_deleted),
                        MessageTone.REMOVED, resources.getString(R.string.quotes_bookmarks_undo),
                    )
                    if (undo) model.undo(event)
                }
            }
        }
    }
    QuotesAndBookmarksContent(
        books = books, initialBookId = initialBookId, alone = alone, coverOf = model::coverFor, editor = editor, busy = busy, snackbar = snackbar,
        onBack = onBack, onOpenQuoteOrBookmark = onOpenQuoteOrBookmark, onBookInfo = onBookInfo,
        onEdit = model::edit, onThoughtChange = model::changeThought,
        onSaveThought = model::saveThought, onDiscardThought = model::discardThought,
        onRecolor = model::recolorQuote, onDeleteQuote = model::deleteQuote, onDeleteBookmark = model::deleteBookmark,
        uiBindings = QuotesAndBookmarksUiBindings(
            collection = collectionState.books,
            collectionReady = collectionState.ready,
            selectedBookId = selectedBookId,
            annotations = if (selectedBookId == null) null else annotationsState.annotations?.takeIf { it.book.id == selectedBookId },
            libraryQuery = libraryQuery,
            bookQuery = bookQuery,
            newestFirst = newestFirst,
            bookmarksNewestFirst = bookmarksNewestFirst,
            onSelectBook = model::selectBook,
            onLibraryQueryChange = model::setLibraryQuery,
            onBookQueryChange = model::setBookQuery,
            onToggleOrder = { quotes -> if (quotes) model.toggleNewestFirst() else model.toggleBookmarksNewestFirst() },
        ),
    )
}

internal data class QuotesAndBookmarksUiBindings(
    val collection: List<Book>,
    val collectionReady: Boolean,
    val selectedBookId: String?,
    val annotations: BookQuotesAndBookmarks?,
    val libraryQuery: String,
    val bookQuery: String,
    val newestFirst: Boolean,
    val bookmarksNewestFirst: Boolean,
    val onSelectBook: (String?) -> Unit,
    val onLibraryQueryChange: (String) -> Unit,
    val onBookQueryChange: (String) -> Unit,
    val onToggleOrder: (quotes: Boolean) -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuotesAndBookmarksContent(
    books: List<Book>,
    coverOf: (Book) -> File? = { null },
    editor: QuoteThoughtEditor? = null,
    busy: Boolean = false,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    initialBookId: String? = null,
    alone: Boolean = false,
    initialTab: Int? = null,
    onBack: () -> Unit = {},
    onOpenQuoteOrBookmark: (String, String?, String?) -> Unit = { _, _, _ -> },
    onBookInfo: (String) -> Unit = {},
    onEdit: (Book, Quote) -> Unit = { _, _ -> },
    onThoughtChange: (String) -> Unit = {},
    onSaveThought: () -> Unit = {},
    onDiscardThought: () -> Unit = {},
    onRecolor: (Book, Quote, QuoteColor) -> Unit = { _, _, _ -> },
    onDeleteQuote: (Book, Quote) -> Unit = { _, _ -> },
    onDeleteBookmark: (Book, Bookmark) -> Unit = { _, _ -> },
    uiBindings: QuotesAndBookmarksUiBindings? = null,
) {
    var localSelectedBookId by rememberSaveable { mutableStateOf(initialBookId) }
    var localLibraryQuery by rememberSaveable { mutableStateOf("") }
    var librarySearchVisible by rememberSaveable { mutableStateOf(false) }
    val selectedBookId = if (uiBindings != null) uiBindings.selectedBookId else localSelectedBookId
    var localBookQuery by rememberSaveable(selectedBookId) { mutableStateOf("") }
    var localNewestFirst by rememberSaveable { mutableStateOf(false) }
    var localBookmarksNewestFirst by rememberSaveable { mutableStateOf(true) }
    var leaveAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val libraryQuery = uiBindings?.libraryQuery ?: localLibraryQuery
    val bookQuery = uiBindings?.bookQuery ?: localBookQuery
    val newestFirst = uiBindings?.newestFirst ?: localNewestFirst
    val bookmarksNewestFirst = uiBindings?.bookmarksNewestFirst ?: localBookmarksNewestFirst
    val selectedBook = remember(books, selectedBookId) { books.firstOrNull { it.id == selectedBookId } }
    val collectionReady = uiBindings?.collectionReady ?: true
    val collection = uiBindings?.collection ?: remember(books, libraryQuery) { booksWithQuotesAndBookmarks(books, libraryQuery) }
    val displayedAnnotations = uiBindings?.annotations ?: remember(selectedBook, bookQuery, newestFirst, bookmarksNewestFirst) {
        selectedBook?.let { bookQuotesAndBookmarks(listOf(it), it.id, bookQuery, newestFirst, bookmarksNewestFirst) }
    }
    val bookListState = rememberLazyListState()
    val focusManager = LocalFocusManager.current

    fun selectBook(id: String?) {
        focusManager.clearFocus()
        if (uiBindings != null) uiBindings.onSelectBook(id)
        else localSelectedBookId = id
    }
    fun changeLibraryQuery(value: String) {
        if (uiBindings != null) uiBindings.onLibraryQueryChange(value) else localLibraryQuery = value
    }
    fun changeBookQuery(value: String) {
        if (uiBindings != null) uiBindings.onBookQueryChange(value) else localBookQuery = value
    }
    fun toggleLibrarySearch() {
        if (librarySearchVisible) focusManager.clearFocus()
        librarySearchVisible = !librarySearchVisible
        changeLibraryQuery("")
    }

    fun leaveEditor(action: () -> Unit) {
        if (editor?.saving == true) return
        if (editor?.dirty == true) leaveAction = action
        else { onDiscardThought(); action() }
    }
    // Only the search is ours to close. Otherwise Back belongs to the pages, which follow the finger.
    BackHandler(selectedBookId == null && librarySearchVisible) { toggleLibrarySearch() }

    Box(Modifier.fillMaxSize()) {
        // The book comes over once its passages are known, never as an empty page.
        val shownBookId = displayedAnnotations?.book?.id
        val leaveBook = { leaveEditor { if (alone) onBack() else selectBook(null) } }
        val way = remember(shownBookId, alone) { if (alone) listOf(shownBookId ?: Shelf) else listOfNotNull(Shelf, shownBookId) }
        InnerPages(way, onBack = leaveBook, arrival = initialBookId) { page ->
            if (page == Shelf && alone) Box(Modifier.fillMaxSize().texturedBackground(MaterialTheme.colorScheme.surface))
            else if (page == Shelf) PassagesFrame(
                title = stringResource(R.string.profile_quotes_bookmarks), query = libraryQuery.takeIf { librarySearchVisible },
                hint = stringResource(R.string.quotes_bookmarks_search_hint), onQuery = ::changeLibraryQuery,
                onToggleSearch = { leaveEditor { toggleLibrarySearch() } },
                onBack = { leaveEditor { if (librarySearchVisible) toggleLibrarySearch() else onBack() } },
            ) {
                if (!collectionReady) {
                    Box(Modifier.fillMaxSize()) { SlowSpinner(Modifier.align(Alignment.Center)) }
                } else {
                    val moving = rememberMoving(collection.map { it.id })
                    LazyColumn(
                        state = bookListState, modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        if (collection.isEmpty()) item("empty", contentType = "empty") {
                            EmptyQuotesAndBookmarks(itemMotion(moving), libraryQuery, R.drawable.ic_fr_quote, R.string.quotes_bookmarks_empty_collection,
                                R.string.quotes_bookmarks_empty_collection_hint) { changeLibraryQuery("") }
                        }
                        itemsIndexed(collection, key = { _, book -> book.id }, contentType = { _, _ -> "saved_book" }) { index, savedBook ->
                            SavedBookCard(itemMotion(moving), savedBook, coverOf, index == 0, index == collection.lastIndex) { selectBook(savedBook.id) }
                        }
                    }
                }
            } else {
                // The page that leaves keeps what it had: the values above are already the shelf's.
                val annotations = rememberLast(displayedAnnotations?.takeIf { it.book.id == page })
                val query = rememberLast(bookQuery.takeIf { selectedBookId == page }).orEmpty()
                val card = rememberSaveable(saver = Saver({ it.offset }, ::CollapsingBookCard)) { CollapsingBookCard(0f) }
                val collapsed by remember(card) { derivedStateOf { card.fraction > .65f } }
                var searching by rememberSaveable { mutableStateOf(false) }
                if (annotations != null) PassagesFrame(
                    title = if (collapsed) annotations.book.title else stringResource(R.string.profile_quotes_bookmarks), query = query.takeIf { searching },
                    hint = stringResource(R.string.quotes_bookmarks_search_book_hint), onQuery = ::changeBookQuery,
                    onToggleSearch = {
                        leaveEditor {
                            if (searching) focusManager.clearFocus()
                            searching = !searching
                            changeBookQuery("")
                            card.offset = 0f
                        }
                    },
                    onBack = leaveBook,
                ) {
                    val book = annotations.book
                    SavedPassagesPage(
                        annotations, card, coverOf, query, initialTab, newestFirst, bookmarksNewestFirst, busy || editor?.saving == true,
                        onToggleOrder = { quotes ->
                            if (uiBindings != null) uiBindings.onToggleOrder(quotes)
                            else if (quotes) localNewestFirst = !localNewestFirst
                            else localBookmarksNewestFirst = !localBookmarksNewestFirst
                        },
                        onClearSearch = { changeBookQuery("") },
                        onOpen = { quote, bookmark -> onOpenQuoteOrBookmark(book.id, quote?.id, bookmark?.id) },
                        onEditThoughts = { onEdit(book, it) },
                        onRecolor = { quote, color -> onRecolor(book, quote, color) },
                        onRemove = { quote, bookmark ->
                            quote?.let { onDeleteQuote(book, it) }
                            bookmark?.let { onDeleteBookmark(book, it) }
                        },
                        onBookInfo = { onBookInfo(book.id) },
                    )
                }
            }
        }
        FrogSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
    ThoughtSheet(editor, onThoughtChange, onSaveThought, onDiscardThought, onAskToDiscard = { leaveAction = {} })
    leaveAction?.let { action ->
        QuestionSheet(
            title = stringResource(R.string.quotes_bookmarks_discard_title),
            detail = stringResource(R.string.quotes_bookmarks_discard_message),
            confirm = stringResource(R.string.quotes_bookmarks_discard),
            cancel = stringResource(R.string.quotes_bookmarks_keep_editing),
            onConfirm = { onDiscardThought(); action() },
            onDismiss = { leaveAction = null },
        )
    }
}

/** The first of the inner pages. The others are ids of books. */
private const val Shelf = ""

/** A page of saved passages: its title, its own search ([query] while it is open) and the content. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PassagesFrame(
    title: String, query: String?, hint: String, onQuery: (String) -> Unit, onToggleSearch: () -> Unit, onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val searching = query != null
    Scaffold(
        // Under the title too: otherwise the smooth title and the grainy page meet in a visible line.
        modifier = Modifier.texturedBackground(colors.surface),
        containerColor = Color.Transparent,
        contentColor = colors.onSurface,
        topBar = {
            TopAppBar(
                title = {
                    Crossfade(title, animationSpec = FrogMotion.fadeAlpha, label = "saved passages title") {
                        Text(it, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-.5).sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(frogIcon(R.drawable.ic_fr_arrow_left), stringResource(R.string.reader_back), Modifier.size(22.dp))
                    }
                },
                actions = {
                    IconButton(onClick = onToggleSearch) {
                        Swapping(searching) { open ->
                            Icon(frogIcon(if (open) R.drawable.ic_fr_x else R.drawable.ic_fr_search),
                                stringResource(if (open) R.string.quotes_bookmarks_close_search else R.string.quotes_bookmarks_search),
                                Modifier.size(20.dp))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            Unfolding(query) { text ->
                val focus = remember { FocusRequester() }
                FrogSearchField(text, { if (searching) onQuery(it) }, hint,
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
                    containerColor = colors.dockSurface, focusRequester = focus, corner = 23.dp)
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
            Box(Modifier.fillMaxWidth().weight(1f)) { content() }
        }
    }
}

@Composable
private fun SavedBookCard(modifier: Modifier, book: Book, coverOf: (Book) -> File?, first: Boolean, last: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val press = remember { MutableInteractionSource() }
    Card(onClick = onClick, modifier = modifier.pressScale(press), shape = rowShape(first, last, 22.dp),
        colors = CardDefaults.cardColors(containerColor = colors.dockSurface), interactionSource = press) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AnnotationBookCover(book, coverOf, width = 46.dp, height = 68.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(book.title, style = MaterialTheme.typography.titleMedium, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                book.author?.takeIf { it.isNotBlank() }?.let { author ->
                    Text(author, style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FlowRow(Modifier.padding(top = 4.dp), Arrangement.spacedBy(5.dp), Arrangement.spacedBy(5.dp)) {
                    SavedCount(R.drawable.ic_fr_quote, R.plurals.quotes_bookmarks_quotes_count, book.quotes.size)
                    SavedCount(R.drawable.ic_fr_bookmark, R.plurals.quotes_bookmarks_bookmarks_count, book.bookmarks.size)
                }
            }
            Icon(frogIcon(R.drawable.ic_fr_chevron_right), null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SavedCount(@DrawableRes icon: Int, @PluralsRes words: Int, count: Int) {
    if (count == 0) return
    val colors = MaterialTheme.colorScheme
    val number = count.toString()
    val text = pluralText(words, count, count)
    Row(Modifier.background(colors.sheetControl, CircleShape).padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(frogIcon(icon), null, Modifier.size(12.dp), tint = colors.primary)
        Text(buildAnnotatedString {
            append(text)
            val at = text.indexOf(number)
            if (at >= 0) addStyle(SpanStyle(color = colors.onSurface, fontWeight = FontWeight.Bold), at, at + number.length)
        }, fontSize = 12.5.sp, lineHeight = 16.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium,
            color = colors.onSurfaceVariant, maxLines = 1)
    }
}
