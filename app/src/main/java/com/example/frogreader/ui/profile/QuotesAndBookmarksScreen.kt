package com.example.frogreader.ui.profile

import com.example.frogreader.ui.components.FrogSnackbarHost
import com.example.frogreader.ui.components.FrogSegmentedControl
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.Bookmark
import com.example.frogreader.data.model.DocumentLocation
import com.example.frogreader.data.model.Quote
import com.example.frogreader.ui.library.BookCover
import com.example.frogreader.ui.reader.bookmarkDocumentLocation
import com.example.frogreader.ui.reader.quoteDocumentLocation
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.quoteInk
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@Composable
fun QuotesAndBookmarksScreen(
    onBack: () -> Unit,
    onOpenQuoteOrBookmark: (bookId: String, quoteId: String?, bookmarkId: String?) -> Unit,
    onBookInfo: (String) -> Unit,
) {
    val model: QuotesAndBookmarksViewModel = viewModel(factory = QuotesAndBookmarksViewModel.Factory)
    val books by model.books.collectAsStateWithLifecycle()
    val collectionState by model.collectionState.collectAsStateWithLifecycle()
    val annotationsState by model.annotationsState.collectAsStateWithLifecycle()
    val selectedBookId by model.selectedBookId.collectAsStateWithLifecycle()
    val libraryQuery by model.libraryQuery.collectAsStateWithLifecycle()
    val bookQuery by model.bookQuery.collectAsStateWithLifecycle()
    val newestFirst by model.newestFirst.collectAsStateWithLifecycle()
    val editor by model.editor.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(model, resources) {
        model.events.collectLatest { event ->
            when (event) {
                QuotesAndBookmarksEvent.Failed -> snackbar.showSnackbar(resources.getString(R.string.quotes_bookmarks_write_error))
                is QuotesAndBookmarksEvent.Deleted -> {
                    val result = snackbar.showSnackbar(
                        resources.getString(if (event.quote != null) R.string.quotes_bookmarks_quote_deleted else R.string.quotes_bookmarks_bookmark_deleted),
                        actionLabel = resources.getString(R.string.quotes_bookmarks_undo),
                        withDismissAction = true,
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) model.undo(event)
                }
            }
        }
    }
    QuotesAndBookmarksContent(
        books = books, coverOf = model::coverFor, editor = editor, busy = busy, snackbar = snackbar,
        onBack = onBack, onOpenQuoteOrBookmark = onOpenQuoteOrBookmark, onBookInfo = onBookInfo,
        onEdit = model::edit, onThoughtChange = model::changeThought,
        onSaveThought = model::saveThought, onDiscardThought = model::discardThought,
        onDeleteQuote = model::deleteQuote, onDeleteBookmark = model::deleteBookmark,
        uiBindings = QuotesAndBookmarksUiBindings(
            collection = collectionState.books,
            collectionReady = collectionState.ready,
            selectedBookId = selectedBookId,
            annotations = if (selectedBookId == null) null else annotationsState.annotations?.takeIf { it.book.id == selectedBookId },
            libraryQuery = libraryQuery,
            bookQuery = bookQuery,
            newestFirst = newestFirst,
            onSelectBook = model::selectBook,
            onLibraryQueryChange = model::setLibraryQuery,
            onBookQueryChange = model::setBookQuery,
            onToggleNewestFirst = model::toggleNewestFirst,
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
    val onSelectBook: (String?) -> Unit,
    val onLibraryQueryChange: (String) -> Unit,
    val onBookQueryChange: (String) -> Unit,
    val onToggleNewestFirst: () -> Unit,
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
    initialTab: Int? = null,
    onBack: () -> Unit = {},
    onOpenQuoteOrBookmark: (String, String?, String?) -> Unit = { _, _, _ -> },
    onBookInfo: (String) -> Unit = {},
    onEdit: (Book, Quote) -> Unit = { _, _ -> },
    onThoughtChange: (String) -> Unit = {},
    onSaveThought: () -> Unit = {},
    onDiscardThought: () -> Unit = {},
    onDeleteQuote: (Book, Quote) -> Unit = { _, _ -> },
    onDeleteBookmark: (Book, Bookmark) -> Unit = { _, _ -> },
    uiBindings: QuotesAndBookmarksUiBindings? = null,
) {
    var localSelectedBookId by rememberSaveable { mutableStateOf(initialBookId) }
    var localLibraryQuery by rememberSaveable { mutableStateOf("") }
    var librarySearchVisible by rememberSaveable { mutableStateOf(false) }
    val selectedBookId = uiBindings?.selectedBookId ?: localSelectedBookId
    var localBookQuery by rememberSaveable(selectedBookId) { mutableStateOf("") }
    var bookSearchVisible by rememberSaveable(selectedBookId) { mutableStateOf(false) }
    var localNewestFirst by rememberSaveable { mutableStateOf(false) }
    var leaveAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var headerOffsetPx by rememberSaveable(selectedBookId) { mutableFloatStateOf(0f) }
    var headerHeightPx by remember(selectedBookId) { mutableIntStateOf(0) }
    val libraryQuery = uiBindings?.libraryQuery ?: localLibraryQuery
    val bookQuery = uiBindings?.bookQuery ?: localBookQuery
    val newestFirst = uiBindings?.newestFirst ?: localNewestFirst
    val selectedBook = remember(books, selectedBookId) { books.firstOrNull { it.id == selectedBookId } }
    val query = if (selectedBookId == null) libraryQuery else bookQuery
    val searchVisible = if (selectedBookId == null) librarySearchVisible else bookSearchVisible
    val colors = MaterialTheme.colorScheme
    val collectionReady = uiBindings?.collectionReady ?: true
    val collection = uiBindings?.collection ?: remember(books, libraryQuery) { booksWithQuotesAndBookmarks(books, libraryQuery) }
    val displayedAnnotations = uiBindings?.annotations ?: remember(selectedBook, bookQuery, newestFirst) {
        selectedBook?.let { bookQuotesAndBookmarks(listOf(it), it.id, bookQuery, newestFirst) }
    }
    val bookListState = rememberLazyListState()
    val headerCollapsed by remember(selectedBookId) {
        derivedStateOf {
            selectedBookId != null && headerHeightPx > 0 && -headerOffsetPx > headerHeightPx * 0.65f
        }
    }

    fun selectBook(id: String?) {
        if (uiBindings != null) uiBindings.onSelectBook(id)
        else localSelectedBookId = id
    }
    fun changeQuery(value: String) {
        if (selectedBookId == null) {
            if (uiBindings != null) uiBindings.onLibraryQueryChange(value) else localLibraryQuery = value
        } else {
            if (uiBindings != null) uiBindings.onBookQueryChange(value) else localBookQuery = value
        }
    }
    fun toggleSearch() {
        if (selectedBookId == null) {
            librarySearchVisible = !librarySearchVisible
            if (uiBindings != null) uiBindings.onLibraryQueryChange("") else localLibraryQuery = ""
        } else {
            bookSearchVisible = !bookSearchVisible
            if (uiBindings != null) uiBindings.onBookQueryChange("") else localBookQuery = ""
            headerOffsetPx = 0f
        }
    }

    fun leaveEditor(action: () -> Unit) {
        if (editor?.saving == true) return
        if (editor?.dirty == true) leaveAction = action
        else { onDiscardThought(); action() }
    }
    val goBack: () -> Unit = {
        leaveEditor {
            if (selectedBookId != null) selectBook(null)
            else if (searchVisible) toggleSearch()
            else onBack()
        }
    }
    BackHandler { goBack() }

    Scaffold(
        containerColor = colors.surface,
        snackbarHost = { FrogSnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    val collapsedBook = selectedBook?.takeIf { headerCollapsed }
                    Text(
                        text = collapsedBook?.title ?: stringResource(R.string.profile_quotes_bookmarks),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = goBack, enabled = editor?.saving != true) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.reader_back))
                    }
                },
                actions = {
                    IconButton(onClick = { leaveEditor { toggleSearch() } }) {
                        Icon(if (searchVisible) Icons.Rounded.Close else Icons.Rounded.Search,
                            stringResource(if (searchVisible) R.string.quotes_bookmarks_close_search else R.string.quotes_bookmarks_search))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            if (searchVisible) {
                OutlinedTextField(
                    value = query, onValueChange = { changeQuery(it) }, singleLine = true,
                    enabled = editor == null,
                    placeholder = { Text(stringResource(if (selectedBookId == null) R.string.quotes_bookmarks_search_hint else R.string.quotes_bookmarks_search_book_hint)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = if (query.isNotEmpty()) {{
                        IconButton(onClick = { changeQuery("") }, enabled = editor == null) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.quotes_bookmarks_clear_search))
                        }
                    }} else null,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
                )
            }
            AnimatedContent(
                targetState = displayedAnnotations,
                contentKey = { it?.book?.id },
                transitionSpec = {
                    val forward = initialState == null && targetState != null
                    val backward = initialState != null && targetState == null
                    when {
                        forward -> (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 5 } +
                            fadeIn(tween(240, easing = FastOutSlowInEasing)))
                            .togetherWith(slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { -it / 8 } +
                                fadeOut(tween(180, easing = FastOutSlowInEasing)))
                        backward -> (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 8 } +
                            fadeIn(tween(220, easing = FastOutSlowInEasing)))
                            .togetherWith(slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 5 } +
                                fadeOut(tween(180, easing = FastOutSlowInEasing)))
                        else -> fadeIn(tween(200, easing = FastOutSlowInEasing))
                            .togetherWith(fadeOut(tween(160, easing = FastOutSlowInEasing)))
                    }
                },
                label = "saved book",
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) { annotations ->
                if (annotations == null) {
                    if (!collectionReady) {
                        Box(Modifier.fillMaxSize()) {
                            CircularProgressIndicator(Modifier.align(Alignment.Center))
                        }
                    } else {
                        LazyColumn(
                            state = bookListState, modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (collection.isNotEmpty()) item("heading", contentType = "heading") {
                                CollectionLabel(stringResource(R.string.quotes_bookmarks_books_label))
                            }
                            if (collection.isEmpty()) item("empty", contentType = "empty") {
                                EmptyQuotesAndBookmarks(libraryQuery, R.string.quotes_bookmarks_empty_collection, R.string.quotes_bookmarks_empty_collection_hint)
                            }
                            items(collection, key = { it.id }, contentType = { "saved_book" }) { savedBook ->
                                SavedBookCard(savedBook, coverOf) { selectBook(savedBook.id) }
                            }
                        }
                    }
                } else key(annotations.book.id) {
                    val book = annotations.book
                    val pager = rememberPagerState(initialPage = initialTab ?: if (book.quotes.isEmpty()) 1 else 0) { 2 }
                    val scope = rememberCoroutineScope()
                    val nestedScrollConnection = remember(book.id) {
                        object : NestedScrollConnection {
                            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                                val maxCollapse = headerHeightPx.toFloat()
                                if (maxCollapse <= 0f) return Offset.Zero
                                if (available.y < 0f && headerOffsetPx > -maxCollapse) {
                                    val prev = headerOffsetPx
                                    headerOffsetPx = (prev + available.y).coerceIn(-maxCollapse, 0f)
                                    return Offset(0f, headerOffsetPx - prev)
                                }
                                if (available.y > 0f && headerOffsetPx < 0f) {
                                    val prev = headerOffsetPx
                                    headerOffsetPx = (prev + available.y).coerceIn(-maxCollapse, 0f)
                                    return Offset(0f, headerOffsetPx - prev)
                                }
                                return Offset.Zero
                            }
                        }
                    }
                    Column(Modifier.fillMaxSize().nestedScroll(nestedScrollConnection)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clipToBounds()
                                .layout { measurable, constraints ->
                                    val placeable = measurable.measure(constraints)
                                    headerHeightPx = placeable.height
                                    val clampedOffset = headerOffsetPx.roundToInt().coerceIn(-placeable.height, 0)
                                    val visibleHeight = (placeable.height + clampedOffset).coerceAtLeast(0)
                                    layout(placeable.width, visibleHeight) {
                                        placeable.placeRelative(0, clampedOffset)
                                    }
                                },
                        ) {
                            BookQuotesAndBookmarksHeader(book, coverOf)
                            QuotesAndBookmarksTabs(pager.currentPage, annotations.quoteCount, annotations.bookmarkCount) { index ->
                                leaveEditor {
                                    headerOffsetPx = 0f
                                    scope.launch { pager.animateScrollToPage(index) }
                                }
                            }
                        }
                        HorizontalPager(
                            state = pager, userScrollEnabled = editor == null,
                            modifier = Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.Top,
                        ) { page ->
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (book.fileName == null) item("missing", contentType = "missing_hint") {
                                    MissingBookHint { leaveEditor { onBookInfo(book.id) } }
                                }
                                if (page == 0) {
                                    if (annotations.quotes.isNotEmpty()) item("sort", contentType = "sort_toggle") {
                                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                                TextButton(
                                                    onClick = {
                                                        leaveEditor {
                                                            if (uiBindings != null) uiBindings.onToggleNewestFirst()
                                                            else localNewestFirst = !localNewestFirst
                                                        }
                                                    },
                                                    modifier = Modifier.heightIn(min = 30.dp),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                    colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant),
                                                ) {
                                                    Icon(Icons.Rounded.SwapVert, null, Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(
                                                        stringResource(if (newestFirst) R.string.quotes_bookmarks_newest_first else R.string.quotes_bookmarks_book_order),
                                                        style = MaterialTheme.typography.labelMedium,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (annotations.quotes.isEmpty()) item("empty", contentType = "empty") {
                                        EmptyQuotesAndBookmarks(bookQuery, R.string.quotes_bookmarks_empty_book_quotes, R.string.quotes_bookmarks_empty_quotes_hint)
                                    }
                                    items(annotations.quotes, key = { "quote:${it.id}" }, contentType = { "quote" }) { quote ->
                                        QuoteCard(
                                            book, quote, editor?.takeIf { it.bookId == book.id && it.quoteId == quote.id },
                                            busy = busy || editor?.saving == true,
                                            onEdit = { leaveEditor { onEdit(book, quote) } },
                                            onThoughtChange, onSaveThought,
                                            onCancel = { leaveEditor {} },
                                            onOpen = { leaveEditor { onOpenQuoteOrBookmark(book.id, quote.id, null) } },
                                            onDelete = { leaveEditor { onDeleteQuote(book, quote) } },
                                        )
                                    }
                                } else {
                                    if (annotations.bookmarks.isNotEmpty()) item("heading", contentType = "heading") {
                                        CollectionLabel(stringResource(R.string.quotes_bookmarks_newest_first))
                                    }
                                    if (annotations.bookmarks.isEmpty()) item("empty", contentType = "empty") {
                                        EmptyQuotesAndBookmarks(bookQuery, R.string.quotes_bookmarks_empty_book_bookmarks, R.string.quotes_bookmarks_empty_bookmarks_hint)
                                    }
                                    items(annotations.bookmarks, key = { "bookmark:${it.bookmark.id}" }, contentType = { "bookmark" }) { entry ->
                                        BookmarkCard(
                                            entry, busy,
                                            onOpen = { onOpenQuoteOrBookmark(book.id, null, entry.bookmark.id) },
                                            onBookInfo = { onBookInfo(book.id) },
                                            onDelete = { onDeleteBookmark(book, entry.bookmark) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

        }
    }
    if (leaveAction != null) {
        AlertDialog(
            onDismissRequest = { leaveAction = null },
            title = { Text(stringResource(R.string.quotes_bookmarks_discard_title)) },
            text = { Text(stringResource(R.string.quotes_bookmarks_discard_message)) },
            confirmButton = { TextButton(onClick = {
                val action = leaveAction
                leaveAction = null
                onDiscardThought()
                action?.invoke()
            }) { Text(stringResource(R.string.quotes_bookmarks_discard)) } },
            dismissButton = { TextButton(onClick = { leaveAction = null }) { Text(stringResource(R.string.quotes_bookmarks_keep_editing)) } },
            containerColor = colors.floatingSurface,
        )
    }
}

@Composable
private fun QuotesAndBookmarksTabs(selected: Int, quoteCount: Int, bookmarkCount: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val options = listOf(R.string.reader_quotes to quoteCount, R.string.reader_bookmarks to bookmarkCount)
    FrogSegmentedControl(
        count = options.size,
        selectedIndex = selected,
        onSelect = onSelect,
        containerColor = colors.surfaceContainer,
        indicatorColor = colors.primary,
        contentColor = colors.onSurfaceVariant,
        selectedContentColor = colors.onPrimary,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 6.dp),
        containerRadius = 16.dp,
        indicatorRadius = 13.dp,
        minItemHeight = 40.dp,
    ) { index, active, foreground ->
        val (label, count) = options[index]
        Text(
            stringResource(R.string.quotes_bookmarks_tab_count, stringResource(label), count),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 2,
            color = foreground,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun CollectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 2.dp, bottom = 2.dp))
}

@Composable
private fun AnnotationBookCover(book: Book, coverOf: (Book) -> File?, width: Dp = 42.dp, height: Dp = 60.dp) {
    val file = remember(book.id, book.coverFileName) { coverOf(book) }
    Box(Modifier.size(width, height).clip(RoundedCornerShape(6.dp))) {
        BookCover(book, file, titleSize = 7.sp, padding = 5.dp)
    }
}

@Composable
private fun SavedBookCard(book: Book, coverOf: (Book) -> File?, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(onClick = onClick, shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLowest)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AnnotationBookCover(book, coverOf, width = 38.dp, height = 54.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                book.author?.takeIf { it.isNotBlank() }?.let { author ->
                    Text(author, style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val quotes = pluralStringResource(R.plurals.quotes_bookmarks_quotes_count, book.quotes.size, book.quotes.size)
                val bookmarks = pluralStringResource(R.plurals.quotes_bookmarks_bookmarks_count, book.bookmarks.size, book.bookmarks.size)
                Text(stringResource(R.string.quotes_bookmarks_book_counts, quotes, bookmarks),
                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun BookQuotesAndBookmarksHeader(book: Book, coverOf: (Book) -> File?) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        AnnotationBookCover(book, coverOf, width = 36.dp, height = 50.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(book.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            book.author?.takeIf { it.isNotBlank() }?.let { author ->
                Text(author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun QuoteCard(
    book: Book, quote: Quote, editor: QuoteThoughtEditor?, busy: Boolean,
    onEdit: () -> Unit, onThoughtChange: (String) -> Unit, onSave: () -> Unit,
    onCancel: () -> Unit, onOpen: () -> Unit, onDelete: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable(quote.id) { mutableStateOf(false) }
    var hasOverflow by remember(quote.text) { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var shareFailed by remember { mutableStateOf(false) }
    val canToggleExpand = hasOverflow || expanded
    val location = remember(book, quote) { quoteDocumentLocation(book, quote) }
    val attributedText = remember(quote.text, book.title, book.author) {
        formatQuoteForCopy(quote.text, book.title, book.author)
    }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLowest),
        modifier = Modifier.clickable(
            enabled = canToggleExpand && editor == null,
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
        ) { expanded = !expanded },
    ) {
        Column(
            Modifier.fillMaxWidth().animateContentSize().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.FormatQuote, null, Modifier.size(18.dp), tint = colors.quoteInk(quote.color))
                    Text(
                        savedPassageLocationLabel(book, location, quote.chapterIndex),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f).padding(start = 6.dp),
                    )
                    if (editor == null && quote.note.isNullOrBlank()) {
                        TextButton(
                            onClick = onEdit,
                            enabled = !busy,
                            modifier = Modifier.heightIn(min = 28.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Icon(Icons.Rounded.EditNote, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                stringResource(R.string.quotes_bookmarks_add_thoughts),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.MoreVert, stringResource(R.string.quotes_bookmarks_actions), Modifier.size(18.dp))
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }, containerColor = colors.floatingSurface) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.selection_copy)) },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                                onClick = {
                                    scope.launch {
                                        clipboard.setClipEntry(
                                            ClipEntry(android.content.ClipData.newPlainText(book.title, attributedText)),
                                        )
                                    }
                                    showMenu = false
                                })
                            DropdownMenuItem(text = { Text(stringResource(R.string.book_info_share)) },
                                leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = {
                                    showMenu = false
                                    try {
                                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"; putExtra(Intent.EXTRA_TEXT, attributedText)
                                        }, null))
                                    } catch (_: android.content.ActivityNotFoundException) { shareFailed = true }
                                })
                            DropdownMenuItem(text = { Text(stringResource(R.string.quotes_bookmarks_open_in_book)) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, null) },
                                enabled = book.fileName != null && location != null && !busy,
                                onClick = { showMenu = false; onOpen() })
                            DropdownMenuItem(text = { Text(stringResource(R.string.reader_font_delete), color = colors.error) },
                                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = colors.error) }, enabled = !busy,
                                onClick = { showMenu = false; onDelete() })
                        }
                    }
                }
            }
            Text(
                quote.text,
                fontFamily = FontFamily.Serif,
                fontSize = 16.sp,
                lineHeight = 23.sp,
                maxLines = if (expanded) Int.MAX_VALUE else 5,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!expanded) hasOverflow = it.hasVisualOverflow },
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        enabled = canToggleExpand,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { expanded = !expanded },
            )
            if (canToggleExpand) {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                    TextButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.heightIn(min = 28.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant),
                    ) {
                        Text(
                            stringResource(if (expanded) R.string.quotes_bookmarks_show_less else R.string.quotes_bookmarks_read_more),
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.size(16.dp))
                    }
                }
            }
            if (location == null) {
                Text(stringResource(R.string.quotes_bookmarks_unlinked_quote), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (shareFailed) Text(stringResource(R.string.quotes_bookmarks_share_error), color = colors.error, style = MaterialTheme.typography.bodySmall)
            when {
                editor != null -> ThoughtEditor(editor, onThoughtChange, onSave, onCancel)
                !quote.note.isNullOrBlank() -> Surface(
                    shape = RoundedCornerShape(12.dp), color = colors.surfaceContainerLow,
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.quotes_bookmarks_my_thoughts),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = onEdit, enabled = !busy, modifier = Modifier.size(28.dp)) {
                                    Icon(
                                        Icons.Rounded.EditNote,
                                        stringResource(R.string.quotes_bookmarks_edit_thoughts),
                                        Modifier.size(18.dp),
                                        tint = colors.primary,
                                    )
                                }
                            }
                        }
                        Text(quote.note, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThoughtEditor(editor: QuoteThoughtEditor, onChange: (String) -> Unit, onSave: () -> Unit, onCancel: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = editor.text, onValueChange = onChange, label = { Text(stringResource(R.string.quotes_bookmarks_my_thoughts)) },
            placeholder = { Text(stringResource(R.string.quotes_bookmarks_thought_hint)) },
            modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 8,
            enabled = !editor.saving, isError = editor.failed, shape = RoundedCornerShape(14.dp),
            supportingText = if (editor.failed) {{ Text(stringResource(R.string.quotes_bookmarks_thought_error)) }} else null,
        )
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onCancel, enabled = !editor.saving) { Text(stringResource(R.string.backup_cancel)) }
            Button(onClick = onSave, enabled = !editor.saving, colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
            )) {
                if (editor.saving) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.edit_save))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookmarkCard(
    entry: SavedBookmark, busy: Boolean,
    onOpen: () -> Unit, onBookInfo: () -> Unit, onDelete: () -> Unit,
) {
    val (book, bookmark) = entry
    val colors = MaterialTheme.colorScheme
    var showMenu by remember { mutableStateOf(false) }
    val location = remember(book, bookmark) { bookmarkDocumentLocation(book, bookmark) }
    val excerpt = remember(bookmark.preview) { bookmarkExcerpt(bookmark.preview) }
    val canOpen = book.fileName != null && location != null
    Card(onClick = { if (canOpen) onOpen() else onBookInfo() }, shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLowest)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Bookmark, null, Modifier.size(16.dp), tint = colors.primary)
                    Text(
                        savedPassageLocationLabel(book, location, bookmark.chapterIndex),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f).padding(start = 6.dp),
                    )
                    Box {
                        IconButton(onClick = { showMenu = true }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.MoreVert, stringResource(R.string.quotes_bookmarks_actions), Modifier.size(18.dp))
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }, containerColor = colors.floatingSurface) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.reader_font_delete), color = colors.error) }, enabled = !busy,
                                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = colors.error) },
                                onClick = { showMenu = false; onDelete() })
                        }
                    }
                }
            }
            if (bookmark.preview.isNotBlank()) Text(excerpt, style = MaterialTheme.typography.bodyMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis, color = colors.onSurface)
            if (!canOpen) Text(stringResource(if (book.fileName == null) R.string.quotes_bookmarks_missing_book else R.string.quotes_bookmarks_unlinked_bookmark),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun savedPassageLocationLabel(book: Book, location: DocumentLocation?, legacyChapterIndex: Int): String =
    when (location) {
        is DocumentLocation.Pdf -> stringResource(R.string.saved_passage_pdf_page, location.pageIndex + 1)
        is DocumentLocation.Reflowable -> stringResource(R.string.reader_chapter_n, location.chapterIndex + 1)
        null -> if (book.format != BookFormat.PDF && legacyChapterIndex >= 0) {
            stringResource(R.string.reader_chapter_n, legacyChapterIndex + 1)
        } else stringResource(R.string.saved_passage_location_unavailable)
    }

@Composable
private fun MissingBookHint(onBookInfo: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.quotes_bookmarks_missing_book), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onBookInfo) { Text(stringResource(R.string.quotes_bookmarks_book_details)) }
        }
    }
}

@Composable
private fun EmptyQuotesAndBookmarks(query: String, title: Int, hint: Int) {
    Column(Modifier.fillMaxWidth().padding(vertical = 44.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(if (query.isBlank()) Icons.AutoMirrored.Rounded.MenuBook else Icons.Rounded.Search,
            null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(if (query.isBlank()) title else R.string.quotes_bookmarks_no_results), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(if (query.isBlank()) hint else R.string.quotes_bookmarks_no_results_hint),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
