package com.example.frogreader.ui.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frogreader.R
import com.example.frogreader.data.LibraryViewMode
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.bookOrderKey
import com.example.frogreader.data.search.LibrarySearchRepository
import com.example.frogreader.data.search.RankedLibraryBook
import com.example.frogreader.data.search.SearchTextNormalizer
import com.example.frogreader.ui.components.showMessage
import com.example.frogreader.ui.components.MessageTone
import com.example.frogreader.ui.components.FrogSnackbarHost
import com.example.frogreader.ui.components.QuestionSheet
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.dock.DockItem
import com.example.frogreader.ui.dock.DockPage
import com.example.frogreader.ui.dock.DockSpec
import com.example.frogreader.ui.dock.DockTone
import com.example.frogreader.ui.dock.ScreenDock
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.nav.LocalBookOpening
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.rememberResort
import com.example.frogreader.ui.pluralText
import com.example.frogreader.ui.theme.texturedBackground
import kotlin.math.roundToInt

private val ListGap = 3.dp

private val HeaderBottomInset = 6.dp

private val HeaderToBooksGap = 8.dp

private val SidePadding = 16.dp

private val BottomInset = 20.dp

/**
 * Which shelf, if any, has just been created and still owes the user an
 * arrival animation.
 *
 * A holder rather than a bare `String?` so the tiles can read it themselves.
 * Read at the `items` call site instead, creating one folder would invalidate
 * every book tile on screen twice.
 */
@Stable
internal class ShelfPopState {
    /**
     * The book or folder that has just appeared, so it can grow into place
     * while the tiles around it slide aside. Books use it too now: one arriving
     * from outside the app should be visible as an arrival, not just be there
     * the next time you look.
     */
    var entryId by mutableStateOf<String?>(null)
}

/** What the grid showed last. Not state: it is written and read in the same composition. */
private class FoundEntries {
    var list: List<LibraryEntry>? = null
}

/** Scale a brand-new folder grows from. */
internal const val ShelfPopFrom = 0.62f

/** How small the entries get while the grid turns into a list behind them. */
private const val ModeSwapScale = 0.92f

internal val IdleArrivalState: State<Float> = mutableStateOf(1f)

/**
 * The arrival animation for [entryId], or a flat `1f` for every entry that has
 * been there all along — so existing items allocate no [Animatable] or
 * [LaunchedEffect] when scrolling or switching between grid and list modes.
 */
@Composable
internal fun rememberEntryArrival(
    entryId: String,
    pop: ShelfPopState,
    // A cover lands like a small thing. A row as wide as the screen does not bounce.
    spec: AnimationSpec<Float> = FrogMotion.pop(.001f),
): State<Float> {
    val justCreated = pop.entryId == entryId
    val animating = remember(entryId) { mutableStateOf(justCreated) }
    if (justCreated && !animating.value) {
        animating.value = true
    }
    if (!animating.value) return IdleArrivalState

    val arrival = remember(entryId) { Animatable(0f) }

    LaunchedEffect(justCreated) {
        if (justCreated) {
            // The tile can compose a frame before the new id reaches us — the
            // shelf flow and the callback are separate trips to the main
            // thread — so start from scratch rather than trust the initial.
            arrival.snapTo(0f)
            arrival.animateTo(1f, spec)
            pop.entryId = null
        } else if (arrival.value != 1f) {
            // A second folder created mid-animation cancels this effect. Never
            // leave a tile stranded at two-thirds size.
            arrival.animateTo(1f, spec)
        }
        animating.value = false
    }
    return arrival.asState()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun LibraryScreen(
    compactList: Boolean = false,
    columns: Int = 3,
    onHeroChange: ((LibraryHero?) -> Unit)? = null,
    viewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory),
    // Clearance for the navigation bar. Taken as CONTENT padding, not as a
    // margin: the grid's background still runs to the bottom of the screen and
    // its items scroll under the bar, which is the point of having one.
    contentPadding: PaddingValues = PaddingValues(),
    onOpenBook: (Book) -> Unit = {},
    onOpenMarkdownNote: (Book, String, String?) -> Unit = { book, _, _ -> onOpenBook(book) },
    onOpenSettings: () -> Unit = {},
    onEditBook: (Book) -> Unit = {},
    onBookInfo: (Book) -> Unit = {},
    onMyReading: (Book) -> Unit = onBookInfo,
    onPassages: (Book) -> Unit = {},
    /** Shared navigation and add button visibility, including library overlays. */
    onDockVisible: (Boolean) -> Unit = {},
    dockVisible: Boolean = true,
    onTabSwipeEnabled: (Boolean) -> Unit = {},
    dockScrollEnabled: Boolean = true,
    profileProgress: () -> Float = { 0f },
    settingsHasBadge: Boolean = false,
    updateBanner: (@Composable () -> Unit)? = null,
) {
    val isLoaded by viewModel.isLoaded.collectAsStateWithLifecycle()
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val books by viewModel.books.collectAsStateWithLifecycle()
    val readingQueue by viewModel.readingQueue.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val searchedBooks by viewModel.searchedBooks.collectAsStateWithLifecycle()
    val dismissedHeroKey by viewModel.dismissedHeroKey.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val haptics = LocalFrogHaptics.current
    val resources = LocalResources.current
    val density = LocalDensity.current

    var openBundleId by rememberSaveable { mutableStateOf<String?>(null) }
    var restoredOpenBundleId by remember { mutableStateOf(openBundleId) }
    var bundleRenameOnOpen by remember { mutableStateOf(false) }
    var relinkFolderBookId by rememberSaveable { mutableStateOf<String?>(null) }
    val relinkFolderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        val bookId = relinkFolderBookId
        relinkFolderBookId = null
        if (treeUri != null && bookId != null) {
            viewModel.refreshMarkdownBundle(bookId, overrideTreeUri = treeUri)
        }
    }
    var mountedBundle by remember {
        mutableStateOf(openBundleId?.let { id -> books.firstOrNull { it.id == id } })
    }
    LaunchedEffect(books, openBundleId) {
        val id = openBundleId ?: return@LaunchedEffect
        val match = books.firstOrNull { it.id == id && it.isMarkdownBundle && it.fileName != null }
        if (match != null) {
            mountedBundle = match
        } else {
            restoredOpenBundleId = null
            openBundleId = null
        }
    }
    val openLibraryBook: (Book) -> Unit = { book ->
        when {
            !book.isMarkdownBundle -> onOpenBook(book)
            book.fileName == null -> onBookInfo(book)
            else -> {
                restoredOpenBundleId = null
                mountedBundle = book
                openBundleId = book.id
            }
        }
    }
    var openShelfId by rememberSaveable { mutableStateOf<String?>(null) }
    // Tracks an openShelfId restored across configuration change so ShelfPanel
    // starts already expanded at 1f instead of replaying its open spring.
    var restoredOpenShelfId by remember { mutableStateOf(openShelfId) }
    // The panel opens with the cursor already in the name field when the folder
    // was just made, or when the menu's Rename asked for it.
    var renameOnOpen by remember { mutableStateOf(false) }
    var searchOnOpen by remember { mutableStateOf(false) }

    // Long-press machinery: which item's menu is showing, and which sheet the
    // menu opened after it.
    val screenOrigin = remember { arrayOf(Offset.Zero) }
    val pop = remember { ShelfPopState() }
    val selection = remember { LibrarySelection() }
    var menuRequest by remember { mutableStateOf<MenuRequest?>(null) }
    var addToShelfFor by remember { mutableStateOf<AddToShelfRequest?>(null) }
    var shelfToDelete by remember { mutableStateOf<String?>(null) }
    var pendingRemoval by remember { mutableStateOf<PendingRemoval?>(null) }
    var addBooksToShelf by remember { mutableStateOf<String?>(null) }

    val searching = query.isNotBlank()

    // Back peels one layer at a time: the selection first, then an open folder.
    BackHandler(enabled = selection.active) { selection.clear() }

    // Keep the current collection in All books so opening its folder remains
    // independent of the hero's Continue action. Swiping the hero left dismisses
    // it from the bottom dock and returns it smoothly to slot #1 in the library.
    val rawHeroBook = remember(books) {
        books.firstOrNull { it.lastOpenedAtMillis != null } ?: books.firstOrNull()
    }
    val heroDismissed = rawHeroBook != null && heroDismissKey(rawHeroBook) == dismissedHeroKey
    val heroBook = rawHeroBook.takeUnless { heroDismissed }
    val sqlRankedForQuery = searchedBooks?.takeIf { it.first == query }?.second
    var category by rememberSaveable { mutableStateOf(0) }
    var sort by rememberSaveable { mutableStateOf(0) }
    val activeSort = sort.coerceIn(0, 2)
    // Ranking a big library takes longer than a frame. While a letter is being looked up, what was found
    // for the previous one stays: it is replaced within a few frames.
    val found = remember { FoundEntries() }
    val visibleEntries = found.list.takeIf { searching && sqlRankedForQuery == null } ?: remember(entries, books, query, sqlRankedForQuery, heroBook, rawHeroBook, heroDismissed, category, activeSort, searching) {
        val results = filterEntries(entries, books, query, sqlRankedForQuery).filter { entry ->
            val book = (entry as? LibraryEntry.BookEntry)?.book
            if (searching) {
                true
            } else when (category) {
                1 -> book?.libraryReadingAction == LibraryReadingAction.CONTINUE && !book.isMarkdownBundle
                2 -> entry is LibraryEntry.ShelfEntry
                3 -> book?.isMarkdownBundle == true
                4 -> book?.libraryReadPercent == 100
                else -> book == null || book.isMarkdownBundle || book.id != heroBook?.id
            }
        }
        when (activeSort) {
            1 -> results.sortedBy { (it as? LibraryEntry.BookEntry)?.book?.title?.lowercase()
                ?: (it as LibraryEntry.ShelfEntry).shelf.name.lowercase() }
            2 -> results.sortedByDescending {
                (it as? LibraryEntry.BookEntry)?.book?.takeUnless { book -> book.isMarkdownBundle }?.libraryProgressFraction
            }
            else -> if (category == 0 && !searching && heroDismissed) {
                promoteDismissedHeroFirst(results, rawHeroBook.id)
            } else {
                results
            }
        }
    }
    found.list = visibleEntries

    // What the panel is drawing. It deliberately outlives `openShelfId`: the
    // panel has to stay mounted while it slides off screen, and it has
    // to keep its last contents when the shelf itself dissolves underneath it
    // (pull the second-to-last book out and there is no shelf left to read).
    var mountedShelf by remember {
        mutableStateOf(
            openShelfId?.let { id ->
                entries.filterIsInstance<LibraryEntry.ShelfEntry>()
                    .firstOrNull { it.shelf.id == id }
            },
        )
    }
    LaunchedEffect(entries, openShelfId) {
        val id = openShelfId ?: return@LaunchedEffect
        val match = entries.filterIsInstance<LibraryEntry.ShelfEntry>()
            .firstOrNull { it.shelf.id == id }
        if (match != null) {
            mountedShelf = match
        } else {
            // The shelf is gone — dissolved down to one book, or restored from
            // a saved state that outlived it. Close, don't sit there holding an
            // id that nothing can open (and that Back would keep swallowing).
            restoredOpenShelfId = null
            openShelfId = null
        }
    }
    // Opening seeds it from the click instead of waiting for that effect, so
    // the panel is there on the very frame the folder is tapped.
    val onOpenShelf: (LibraryEntry.ShelfEntry) -> Unit = { entry ->
        restoredOpenShelfId = null
        mountedShelf = entry
        openShelfId = entry.shelf.id
    }

    // A shelf the view model wants opened: made by the FAB, or made just now to
    // hold the books the user picked "add to a new shelf" for. Either way it
    // arrives unnamed, so it opens with the name field ready.
    val openShelfRequest by viewModel.openShelfRequest.collectAsStateWithLifecycle()
    LaunchedEffect(openShelfRequest, entries) {
        val id = openShelfRequest ?: return@LaunchedEffect
        val match = entries.filterIsInstance<LibraryEntry.ShelfEntry>()
            .firstOrNull { it.shelf.id == id }
            // The id lands a beat before the shelves flow catches up. Wait for
            // the entry rather than opening a panel with nothing behind it.
            ?: return@LaunchedEffect
        selection.clear()
        pop.entryId = id
        renameOnOpen = true
        onOpenShelf(match)
        viewModel.consumeOpenShelfRequest()
    }

    val bookOpening = LocalBookOpening.current
    SideEffect { bookOpening?.noCard = searching || openShelfId != null || openBundleId != null }
    val dockAvailable = openShelfId == null && openBundleId == null && !selection.active && addBooksToShelf == null
    val reportDock by rememberUpdatedState(onDockVisible)
    val reportTabSwipe by rememberUpdatedState(onTabSwipeEnabled)
    val observeDockScroll by rememberUpdatedState(dockScrollEnabled && dockAvailable)
    val gridState = rememberLazyGridState()
    var headerHeight by remember(density) { mutableStateOf(112.dp) }
    val barMotion = LocalLibraryBarMotion.current
    val overlapLimit = remember(gridState, density) {
        derivedStateOf {
            // firstVisibleItemIndex skips short rows still visible in the top padding.
            val layout = gridState.layoutInfo
            val first = layout.visibleItemsInfo.firstOrNull() ?: return@derivedStateOf 0f
            libraryBarLimit(
                firstRowOffset = if (first.index == 0) first.offset.y else null,
                viewportStart = layout.viewportStartOffset,
                height = with(density) { headerHeight.roundToPx() },
            )
        }
    }
    val limit = remember(gridState, overlapLimit) {
        derivedStateOf {
            val layout = gridState.layoutInfo
            val items = layout.visibleItemsInfo
            if (items.isEmpty()) return@derivedStateOf 0f
            if (items.first().index == 0 && items.last().index == layout.totalItemsCount - 1 &&
                !libraryCanCollapse(
                    firstTop = items.first().offset.y,
                    lastBottom = items.maxOf { it.offset.y + it.size.height },
                    afterPadding = layout.afterContentPadding,
                    viewportHeight = layout.viewportSize.height,
                )
            ) return@derivedStateOf 0f
            overlapLimit.value
        }
    }
    val atStart by remember(limit) { derivedStateOf { limit.value == 0f } }
    // Expose only the space below the last row. Read layout data in the draw pass.
    val bottomClearance = remember(gridState) {
        derivedStateOf {
            val layout = gridState.layoutInfo
            val items = layout.visibleItemsInfo
            when {
                items.isEmpty() -> Int.MAX_VALUE
                items.last().index < layout.totalItemsCount - 1 -> 0
                else -> (layout.viewportEndOffset - items.maxOf { it.offset.y + it.size.height })
                    .coerceAtLeast(0)
            }
        }
    }
    DisposableEffect(barMotion, limit, bottomClearance, dockAvailable) {
        if (dockAvailable && barMotion != null) {
            barMotion.limit = limit
            barMotion.bottomClearance = bottomClearance
        }
        onDispose {
            if (barMotion?.limit === limit) {
                barMotion.limit = null
                barMotion.bottomClearance = null
            }
        }
    }
    val canScrollGrid by remember(gridState) {
        derivedStateOf { gridState.canScrollForward || gridState.canScrollBackward }
    }
    val dockScroll = remember(density) {
        LibraryDockScrollState(
            hideThreshold = with(density) { 24.dp.toPx() },
            showThreshold = with(density) { 12.dp.toPx() },
        )
    }
    // Request index zero on the next measure, overriding LazyGrid's stable-key
    // anchor only for explicit changes to how the library is presented.
    fun showFirstEntry() {
        gridState.requestScrollToItem(0)
        dockScroll.reset()
        barMotion?.reset()
        if (dockAvailable) reportDock(true)
    }

    val dockScrollConnection = remember(dockScroll, limit, barMotion, density) {
        object : NestedScrollConnection {
            private var flinging = false

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) flinging = false
                if (!observeDockScroll || consumed.y == 0f ||
                    (source != NestedScrollSource.UserInput && !flinging)
                ) return Offset.Zero

                val wasVisible = dockScroll.visible
                val room = limit.value
                val next = dockScroll.onDrag(consumed.y, canHide = room > 0f, contact = room < 1f)
                if (!next && consumed.y < 0f) {
                    barMotion?.push(-consumed.y, with(density) { headerHeight.toPx() })
                }
                if (next != wasVisible) reportDock(next)
                return Offset.Zero
            }

            // Continue the same gesture through inertia. Velocity alone must not toggle the bars.
            override suspend fun onPreFling(available: Velocity): Velocity {
                flinging = observeDockScroll && available.y != 0f
                if (!flinging) dockScroll.endGesture()
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                flinging = false
                dockScroll.endGesture()
                return Velocity.Zero
            }
        }
    }
    LaunchedEffect(dockAvailable, dockScrollEnabled, canScrollGrid, atStart, dockScroll) {
        reportTabSwipe(dockAvailable)
        when {
            !dockAvailable -> {
                dockScroll.reset()
                reportDock(false)
            }
            !dockScrollEnabled || !canScrollGrid || atStart -> {
                dockScroll.reset()
                reportDock(true)
            }
            // A closed folder, vault or selection gives the bars back in the middle of the list too.
            dockScroll.visible -> reportDock(true)
        }
    }
    LaunchedEffect(dockVisible, dockScroll) {
        if (dockVisible && !dockScroll.visible) {
            dockScroll.setVisible(true)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            reportDock(true)
            reportTabSwipe(true)
        }
    }

    // Ticks whose entries have been deleted out from under them. Books INSIDE a
    // shelf count as still there: they are not top-level entries, and dropping
    // them would wipe a selection made in an open folder on its first frame.
    LaunchedEffect(entries) {
        if (!selection.active) return@LaunchedEffect
        val alive = HashSet<String>()
        entries.forEach { entry ->
            alive += entry.id
            if (entry is LibraryEntry.ShelfEntry) {
                entry.books.forEach { alive += bookOrderKey(it.id) }
            }
        }
        selection.retain(alive)
    }

    LaunchedEffect(resources) {
        viewModel.messages.collect { message ->
            when (message) {
                is LibraryMessage.Removed -> {
                    haptics.confirm()
                    var undo = false
                    try {
                        undo = snackbarHostState.showMessage(
                            if (message.receipt.books.isNotEmpty()) resources.getString(R.string.fr_removed)
                            else context.pluralText(R.plurals.folders_removed, message.receipt.shelves.size),
                            MessageTone.REMOVED, resources.getString(R.string.quotes_bookmarks_undo),
                        )
                    } finally {
                        viewModel.resolveRemoval(message.receipt, undo)
                    }
                }

                LibraryMessage.ShelfUpdateFailed -> {
                    haptics.reject()
                    snackbarHostState.showMessage(resources.getString(R.string.shelf_update_failed), MessageTone.PROBLEM)
                }

                is LibraryMessage.Imported -> {
                    haptics.confirm()
                    snackbarHostState.showMessage(resources.getString(R.string.library_imported, message.title), MessageTone.DONE)
                }

                is LibraryMessage.Replaced -> {
                    haptics.confirm()
                    snackbarHostState.showMessage(resources.getString(R.string.library_replaced, message.title), MessageTone.DONE)
                }

                is LibraryMessage.Returned -> {
                    haptics.confirm()
                    snackbarHostState.showMessage(resources.getString(R.string.removed_returned, message.title), MessageTone.DONE)
                }

                is LibraryMessage.ImportedMany -> {
                    if (message.failed > 0) haptics.reject() else haptics.confirm()
                    snackbarHostState.showMessage(
                        if (message.failed > 0) {
                            context.pluralText(R.plurals.library_imported_many_partial, message.added, message.added, message.failed)
                        } else {
                            context.pluralText(R.plurals.library_imported_many, message.added, message.added)
                        },
                        if (message.failed > 0) MessageTone.PROBLEM else MessageTone.DONE,
                    )
                }

                LibraryMessage.ImportCancelled -> {
                    snackbarHostState.showMessage(resources.getString(R.string.library_import_cancelled), MessageTone.NOTE)
                }

                LibraryMessage.ImportFailed -> {
                    haptics.reject()
                    snackbarHostState.showMessage(resources.getString(R.string.library_import_failed), MessageTone.PROBLEM)
                }

                LibraryMessage.ImportFailedDrm -> {
                    haptics.reject()
                    snackbarHostState.showMessage(resources.getString(R.string.library_import_failed_drm), MessageTone.PROBLEM)
                }

                LibraryMessage.ImportFailedTooLarge -> {
                    haptics.reject()
                    snackbarHostState.showMessage(resources.getString(R.string.library_import_failed_too_large), MessageTone.PROBLEM)
                }

                is LibraryMessage.BundleRefreshed -> {
                    haptics.confirm()
                    val notesLabel = context.pluralText(
                        R.plurals.markdown_bundle_note_count,
                        message.noteCount,
                        message.noteCount,
                    )
                    snackbarHostState.showMessage(resources.getString(R.string.markdown_bundle_refreshed, notesLabel), MessageTone.DONE)
                }

                is LibraryMessage.BundleUpToDate -> {
                    snackbarHostState.showMessage(resources.getString(R.string.markdown_bundle_up_to_date), MessageTone.NOTE)
                }

                is LibraryMessage.BundleRefreshAccessLost -> {
                    haptics.reject()
                    relinkFolderBookId = message.bookId
                }

                LibraryMessage.BundleRefreshFailed -> {
                    haptics.reject()
                    snackbarHostState.showMessage(resources.getString(R.string.markdown_bundle_refresh_failed), MessageTone.PROBLEM)
                }
            }
        }
    }

    // A book added from outside the app: hand its id to the grid so the tile
    // grows into place, and clear it so a rotation does not replay the arrival.
    val arrived by viewModel.arrived.collectAsStateWithLifecycle()
    LaunchedEffect(arrived) {
        val id = arrived ?: return@LaunchedEffect
        pop.entryId = id
        viewModel.consumeArrival()
    }

    // shape. Done in one frame it reads as a stutter, so fade the entries out,
    // relayout while they are invisible, and fade them back — the Material
    // fade-through. `renderMode` is what is actually on screen; `viewMode` is
    // what was asked for.
    var renderMode by remember { mutableStateOf(viewMode) }
    var swapSettling by remember { mutableStateOf(false) }
    // Only a tap on the toggle earns a transition. The persisted mode arrives
    // from DataStore a beat after the first frame, and animating that would
    // make every cold start look like the app changed its mind.
    var userChoseMode by remember { mutableStateOf(false) }
    val resort = rememberResort(visibleEntries)
    val swapping = swapSettling || resort.running
    val swap = remember { Animatable(1f) }
    LaunchedEffect(viewMode) {
        if (viewMode != renderMode) {
            if (userChoseMode) {
                swap.animateTo(0f, FrogMotion.fade(.1f))
                showFirstEntry()
            }
            swapSettling = true
            renderMode = viewMode
        }
        userChoseMode = false
        // Never skip this tail, even when the modes already match. Toggling
        // back mid-fade cancels and restarts this effect with viewMode already
        // equal to renderMode, and an early return there would strand the grid
        // at whatever alpha it had reached — permanently half-invisible.
        if (swap.value < 1f) {
            swap.animateTo(1f, FrogMotion.fade(.004f))
        }
        swapSettling = false
    }
    // Content types for the grid, so LazyGrid can reuse a book tile for another
    // book instead of composing it from scratch. Hoisted rather than built per
    // item: the lambda below runs during measurement, on every item.
    val bookType = remember(renderMode) { "${renderMode.name}:book" }
    val shelfType = remember(renderMode) { "${renderMode.name}:shelf" }

    val swapProgress = swap.asState()
    // Hoisted so the lambda instance is stable, and read only from inside
    // graphicsLayer: the fade runs in the draw phase and recomposes nothing.
    val modeFade = remember(swapProgress) {
        Modifier.graphicsLayer {
            val progress = swapProgress.value
            alpha = progress
            scaleX = lerp(ModeSwapScale, 1f, progress)
            scaleY = scaleX
        }
    }

    // The GRID's own selection run, not any run at all: books ticked inside an
    // open folder must not put checkmarks on the tiles behind it, and a tap out
    // there must still open what it hits.
    val gridSelecting = selection.scope == SelectionScope.Grid

    // A tap either opens the thing or ticks it — never both, or a selection run
    // would keep dropping the user into the reader.
    val currentOnEntryClick by rememberUpdatedState<(LibraryEntry) -> Unit> { entry ->
        if (gridSelecting) {
            haptics.tick()
            selection.toggle(entry.id)
        } else {
            when (entry) {
                is LibraryEntry.BookEntry -> openLibraryBook(entry.book)
                is LibraryEntry.ShelfEntry -> onOpenShelf(entry)
            }
        }
    }
    val currentOnEntryLongPress by rememberUpdatedState<(LibraryEntry) -> Unit> { entry ->
        if (gridSelecting) {
            haptics.tick()
            selection.toggle(entry.id)
        } else {
            haptics.hold()
            val target = when (entry) {
                is LibraryEntry.BookEntry ->
                    MenuTarget.BookTarget(entry.book.id, entry.id, shelfId = null)

                is LibraryEntry.ShelfEntry ->
                    MenuTarget.ShelfTarget(entry.shelf.id, entry.id)
            }
            menuRequest = MenuRequest(target)
        }
    }

    // `combinedClickable` has no timeout parameter — it reads one from the
    // ambient ViewConfiguration. The platform's 500ms is tuned for text
    // selection; on a grid of covers, where the menu is the point of holding
    // one, it feels like the app is thinking. Delegation keeps every other
    // member (touch slop, fling velocity, double-tap window) at its real value.
    val platformViewConfiguration = LocalViewConfiguration.current
    val quickLongPress = remember(platformViewConfiguration) {
        object : ViewConfiguration by platformViewConfiguration {
            override val longPressTimeoutMillis: Long = MenuHoldMillis
        }
    }

    CompositionLocalProvider(LocalViewConfiguration provides quickLongPress) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .texturedBackground(MaterialTheme.colorScheme.surface)
                .onGloballyPositioned { screenOrigin[0] = it.positionInRoot() },
        ) {
            val showHero = heroBook != null && !searching && dockAvailable
            val heroSpace = animateDpAsState(if (showHero) 86.dp else 0.dp, FrogMotion.move(.5.dp), label = "heroSpace")
            // An open folder covers the books: moving them behind it would be work nobody sees.
            val keepHeroSpace = showHero || (heroBook != null && !searching && !gridSelecting)
            val gridHeroSpace = animateDpAsState(if (keepHeroSpace) 86.dp else 0.dp, FrogMotion.move(.5.dp), label = "gridHeroSpace")
            val dockSpace = contentPadding.calculateBottomPadding()
            // Read while the grid is measured, so a moving header or dock lays it out again without composing it.
            val tileKey = rememberTileKeys(remember(visibleEntries) { visibleEntries.map { it.id } },
                if (renderMode == LibraryViewMode.GRID) columns else 1)
            val gridPadding = remember(gridHeroSpace, dockSpace, density) {
                object : PaddingValues {
                    // Reserve the initial clearance once. Only the controls move with the dock.
                    override fun calculateTopPadding() = headerHeight + HeaderToBooksGap
                    override fun calculateBottomPadding() = gridHeroSpace.value + BottomInset + dockSpace
                    override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 0.dp
                    override fun calculateRightPadding(layoutDirection: LayoutDirection) = 0.dp
                }
            }
            // List shares the three-column toolbar, independent of the saved grid density.
            val headerColumns = libraryHeaderColumns(viewMode, columns)
            val headerCorner = gridTileCorner(headerColumns)
            val gridRowGap = if (renderMode == LibraryViewMode.LIST) ListGap else libraryRowGap(columns)
            val headerColor = MaterialTheme.colorScheme.surface
            val headerShape = RoundedCornerShape(bottomStart = headerCorner, bottomEnd = headerCorner)
            val shadowInk = MaterialTheme.colorScheme.scrim
            val shadowOpacity = if (headerColor.luminance() > .5f) .11f else .22f
            val pinHeader = searching || gridSelecting || WindowInsets.isImeVisible || !dockAvailable || !canScrollGrid
            val headerOffset = { if (pinHeader) 0f else barMotion?.value?.coerceIn(0f, 1f) ?: 0f }
            Box(Modifier.fillMaxSize()
                .padding(WindowInsets.systemBarsIgnoringVisibility
                    .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal).asPaddingValues())
                .clipToBounds()) {
                LibraryHeader(
                    corner = headerCorner,
                    query = query,
                    onQueryChange = viewModel::setQuery,
                    onOpenSettings = onOpenSettings,
                    settingsHasBadge = settingsHasBadge,
                    updateBanner = updateBanner,
                    modifier = Modifier
                        .zIndex(1f)
                        .onSizeChanged { headerHeight = with(density) { it.height.toDp() } }
                        .graphicsLayer {
                            translationY = -size.height * headerOffset()
                        }
                        // Extend the status area to both edges. Only the controls have gutters.
                        .dropShadow(headerShape) {
                            radius = 7.dp.toPx()
                            offset = Offset(0f, 2.dp.toPx())
                            color = shadowInk
                            alpha = shadowOpacity * libraryHeaderShadowFraction(
                                overlapLimit.value, headerOffset(), headerHeight.toPx(),
                                HeaderToBooksGap.toPx(), profileProgress(),
                            )
                        }
                        .clip(headerShape)
                        .texturedBackground(headerColor)
                        .padding(bottom = HeaderBottomInset),
                ) {
                    // `entries`, not `books`: an empty shelf is the only thing in the
                    // library right after the FAB makes one, and the empty state would
                    // otherwise hide it. Hosting SectionRow inside the header keeps the
                    // Search → Controls → Books rhythm identical in both Grid and List.
                    if (entries.isNotEmpty()) {
                        SectionRow(
                            corner = headerCorner,
                            columns = headerColumns,
                            count = visibleEntries.size,
                            searching = searching,
                            category = category,
                            onCategory = { next ->
                                if (next != category) {
                                    haptics.tick()
                                    selection.clear()
                                    resort(::showFirstEntry) { category = next }
                                }
                            },
                            sort = activeSort,
                            onSort = { next ->
                                if (next != activeSort) {
                                    haptics.tick()
                                    resort(::showFirstEntry) { sort = next }
                                }
                            },
                            // `viewMode`, not `renderMode`: the segment lights
                            // up under the finger while the grid is still
                            // fading out behind it. That is most of what makes
                            // the toggle feel instant.
                            viewMode = viewMode,
                            onViewMode = { mode ->
                                if (mode != viewMode) {
                                    userChoseMode = true
                                    haptics.tick()
                                    viewModel.setViewMode(mode)
                                }
                            },
                            selection = selection.takeIf { it.scope == SelectionScope.Grid },
                            onSelectAll = {
                                if (visibleEntries.any { it.id !in selection }) haptics.tick()
                                selection.selectAll(visibleEntries.map { it.id })
                            },
                            onClearSelection = { selection.clear() },
                            modifier = Modifier,
                        )
                    }
                }
                LazyVerticalGrid(
                    state = gridState,
                    // One column in list mode, rather than giving every entry a
                    // full-line span: an ITEM whose span changes under an unchanged
                    // key makes LazyGrid place the same node twice ("Place was
                    // called on a node which was placed already"). Changing the
                    // column count keeps every entry at span 1 in both modes, which
                    // is what lets the keys below stay stable.
                    columns = GridCells.Fixed(if (renderMode == LibraryViewMode.GRID) columns else 1),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = SidePadding)
                        .then(resort.modifier)
                        .nestedScroll(dockScrollConnection),
                    contentPadding = gridPadding,
                    horizontalArrangement = Arrangement.spacedBy(libraryColumnGap(columns)),
                    verticalArrangement = Arrangement.spacedBy(gridRowGap),
                ) {
                    if (entries.isEmpty()) {
                        if (isLoaded) {
                            item(
                                span = { GridItemSpan(maxLineSpan) },
                                key = "library_empty",
                                contentType = "library_empty",
                            ) {
                                EmptyLibrary(Modifier.animateItem(FrogMotion.fadeAlpha, FrogMotion.itemPlacement, FrogMotion.fadeAlpha).padding(top = 64.dp))
                            }
                        }
                    } else if (visibleEntries.isEmpty() && (searching || category != 0)) {
                        item(
                            span = { GridItemSpan(maxLineSpan) },
                            key = "library_no_results",
                            contentType = "library_no_results",
                        ) {
                            NoSearchResults(Modifier.animateItem(FrogMotion.fadeAlpha, FrogMotion.itemPlacement, FrogMotion.fadeAlpha).padding(top = 48.dp))
                        }
                    } else {
                        itemsIndexed(
                            items = visibleEntries,
                            // The entry id and nothing of the mode, so a mode swap KEEPS every item
                            // slot: the cover's image node survives, its remembers
                            // survive, and normal updates keep their scroll anchor. Safe
                            // because entry items never declare a span — only the
                            // column count changes.
                            key = { _, entry -> tileKey(entry.id) },
                            contentType = { _, entry ->
                                if (entry is LibraryEntry.ShelfEntry) shelfType else bookType
                            },
                        ) { index, entry ->
                            val itemModifier = Modifier
                                .animateItem(
                                    fadeInSpec = FrogMotion.fadeAlpha.takeUnless { swapping },
                                    // Suppressed outright across a mode swap: every item keeps its slot, so
                                    // every one of them would fly from its grid position to its row position
                                    // while fading in. The cross-fade carries that motion instead.
                                    placementSpec = FrogMotion.itemPlacement.takeUnless { swapping },
                                    fadeOutSpec = FrogMotion.fadeAlpha.takeUnless { swapping },
                                )
                                .then(modeFade)

                            val ticked = gridSelecting && entry.id in selection
                            val currentEntry by rememberUpdatedState(entry)
                            val click = remember(entry.id) { { currentOnEntryClick(currentEntry) } }
                            val longPress = remember(entry.id) { { currentOnEntryLongPress(currentEntry) } }

                            when (entry) {
                                is LibraryEntry.BookEntry -> if (renderMode == LibraryViewMode.GRID) {
                                    BookGridTile(
                                        book = entry.book,
                                        columns = columns,
                                        coverFile = viewModel.coverFileFor(entry.book),
                                        pop = pop,
                                        selecting = gridSelecting,
                                        selected = ticked,
                                        onClick = click,
                                        onLongClick = longPress,
                                        modifier = itemModifier,
                                    )
                                } else {
                                    BookListRow(
                                        compact = compactList,
                                        first = index == 0,
                                        last = index == visibleEntries.lastIndex,
                                        book = entry.book,
                                        coverFile = viewModel.coverFileFor(entry.book),
                                        pop = pop,
                                        selecting = gridSelecting,
                                        selected = ticked,
                                        onClick = click,
                                        onLongClick = longPress,
                                        modifier = itemModifier,
                                    )
                                }

                                is LibraryEntry.ShelfEntry -> if (renderMode == LibraryViewMode.GRID) {
                                    ShelfGridTile(
                                        entry = entry,
                                        columns = columns,
                                        coverOf = viewModel::coverFileFor,
                                        pop = pop,
                                        selecting = gridSelecting,
                                        selected = ticked,
                                        onClick = click,
                                        onLongClick = longPress,
                                        modifier = itemModifier,
                                    )
                                } else {
                                    val shelfId = entry.shelf.id
                                    val onAddBooks = remember(shelfId) { { addBooksToShelf = shelfId } }
                                    ShelfListRow(
                                        compact = compactList,
                                        rowShape = libraryRowShape(index == 0, index == visibleEntries.lastIndex),
                                        entry = entry,
                                        coverOf = viewModel::coverFileFor,
                                        pop = pop,
                                        selecting = gridSelecting,
                                        selected = ticked,
                                        onClick = click,
                                        onLongClick = longPress,
                                        onAddBooks = onAddBooks,
                                        modifier = itemModifier,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showHero) {
                val chapterTitle by androidx.compose.runtime.key(heroBook.id, heroBook.fileName, heroBook.progress.chapterIndex) {
                    produceState(viewModel.knownChapterTitle(heroBook)) { value = viewModel.currentChapterTitle(heroBook) }
                }
                val coverFile = viewModel.coverFileFor(heroBook)
                val accent by androidx.compose.runtime.key(heroBook.id, coverFile) {
                    produceState(coverFile?.let(CoverAccent::cached)) {
                        value = if (coverFile != null) CoverAccent.of(coverFile)
                            else if (!heroBook.isMarkdownBundle) plateColors(heroBook.title).second else null
                    }
                }
                val content by rememberUpdatedState<@Composable () -> Unit> {
                    HeroCard(
                        coverAccent = accent,
                        chapterTitle = chapterTitle,
                        book = heroBook,
                        coverFile = coverFile,
                        onOpenBook = { onOpenBook(heroBook) },
                        onBrowseBundle = { openLibraryBook(heroBook) },
                        onMenu = {
                            haptics.hold()
                            menuRequest = MenuRequest(MenuTarget.BookTarget(heroBook.id, bookOrderKey(heroBook.id),
                                shelfId = entries.filterIsInstance<LibraryEntry.ShelfEntry>()
                                    .firstOrNull { heroBook.id in it.shelf.bookIds }?.shelf?.id,
                                fromHero = true))
                        },
                    )
                }
                if (onHeroChange != null) {
                    val reportHero by rememberUpdatedState(onHeroChange)
                    val heroKey = heroDismissKey(heroBook)
                    val onDismissHero by rememberUpdatedState {
                        pop.entryId = heroBook.id
                        viewModel.dismissHero(heroBook)
                    }
                    DisposableEffect(heroKey, accent) {
                        reportHero(
                            LibraryHero(
                                key = heroKey,
                                bookId = heroBook.id.takeIf { heroBook.fileName != null &&
                                    (!heroBook.isMarkdownBundle || heroBook.lastOpenedAtMillis != null) },
                                accent = accent,
                                onDismiss = { onDismissHero() },
                            ) { content() },
                        )
                        onDispose { reportHero(null) }
                    }
                } else {
                    Box(Modifier.align(Alignment.BottomCenter)
                        .padding(horizontal = SidePadding).padding(bottom = contentPadding.calculateBottomPadding())) {
                        content()
                    }
                }
            }
            FrogSnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter).zIndex(2f)
                    // The bar's height already carries the system inset.
                    .padding(bottom = dockSpace + 16.dp)
                    .offset { IntOffset(0, -heroSpace.value.roundToPx()) },
            )

            mountedShelf?.let { shelfEntry ->
                ShelfPanel(
                    entry = shelfEntry,
                    listMode = renderMode == LibraryViewMode.LIST,
                    columns = columns,
                    compact = compactList,
                    onMoveSelected = {
                        addToShelfFor = AddToShelfRequest(selection.selectedBookIds(), shelfEntry.shelf.id)
                    },
                    onSort = { viewModel.setShelfSortMode(shelfEntry.shelf.id, it) },
                    expanded = openShelfId == shelfEntry.shelf.id,
                    startExpanded = restoredOpenShelfId == shelfEntry.shelf.id,
                    coverOf = viewModel::coverFileFor,
                    selection = selection,
                    renameOnOpen = renameOnOpen,
                    onRename = { newName -> viewModel.renameShelf(shelfEntry.shelf.id, newName) },
                    onRenameHandled = { renameOnOpen = false },
                    searchOnOpen = searchOnOpen,
                    onSearchHandled = { searchOnOpen = false },
                    onOpenBook = openLibraryBook,
                    onLongPressBook = { book ->
                        haptics.hold()
                        menuRequest = MenuRequest(
                            target = MenuTarget.BookTarget(
                                bookId = book.id,
                                entryId = bookOrderKey(book.id),
                                shelfId = shelfEntry.shelf.id,
                            ),
                        )
                    },
                    onShelfMenu = { anchor ->
                        menuRequest = MenuRequest(
                            MenuTarget.ShelfTarget(shelfEntry.shelf.id, shelfEntry.id),
                            anchor,
                        )
                    },
                    onAddBooks = { addBooksToShelf = shelfEntry.shelf.id },
                    onRemoveSelected = {
                        viewModel.removeFromShelf(shelfEntry.shelf.id, selection.selectedBookIds())
                        selection.clear()
                    },
                    onDeleteSelected = {
                        pendingRemoval = PendingRemoval(selection.selectedBookIds())
                    },
                    onDismiss = {
                        // A selection made inside the folder has nowhere to be
                        // acted on once the folder is gone.
                        if (selection.scope is SelectionScope.Shelf) selection.clear()
                        openShelfId = null
                    },
                    // Unmount only once it has slid away — and only if
                    // nothing reopened it in the meantime.
                    onClosed = {
                        if (openShelfId == null) {
                            restoredOpenShelfId = null
                            mountedShelf = null
                        }
                    },
                )
            }

            mountedBundle?.let { bundle ->
                MarkdownBundlePanel(
                    book = bundle,
                    expanded = openBundleId == bundle.id,
                    startExpanded = restoredOpenBundleId == bundle.id,
                    renameOnOpen = bundleRenameOnOpen,
                    onRename = { newName -> viewModel.renameBook(bundle.id, newName) },
                    onRenameHandled = { bundleRenameOnOpen = false },
                    onOpenNote = { path ->
                        openBundleId = null
                        onOpenMarkdownNote(bundle, path, null)
                    },
                    onOpenNoteFromCanvas = { path, canvasTarget ->
                        openBundleId = null
                        onOpenMarkdownNote(bundle, path, canvasTarget)
                    },
                    onBundleMenu = { anchor ->
                        menuRequest = MenuRequest(
                            MenuTarget.BookTarget(
                                bookId = bundle.id,
                                entryId = bookOrderKey(bundle.id),
                                shelfId = null,
                            ),
                            anchor,
                        )
                    },
                    onDismiss = { openBundleId = null },
                    onClosed = {
                        if (openBundleId == null) {
                            restoredOpenBundleId = null
                            mountedBundle = null
                        }
                    },
                )
            }

            ScreenDock(DockSpec(listOf(
                DockItem("select:folder", frogIcon(R.drawable.ic_fr_folder_plus), stringResource(R.string.library_menu_add_to_shelf),
                    DockTone.ACTION, selected = true, enabled = selection.selectedBookIds().isNotEmpty()) {
                    addToShelfFor = AddToShelfRequest(selection.selectedBookIds())
                },
                // A folder in the selection is DISSOLVED, not emptied: the books it held stay. Wiping
                // a folder's books needs the folder's own menu, where both options are spelled out.
                DockItem("select:remove", frogIcon(R.drawable.ic_fr_trash_2), stringResource(R.string.library_delete_confirm),
                    DockTone.DANGER, enabled = selection.selectedBookIds().isNotEmpty() || selection.selectedShelfIds().isNotEmpty()) {
                    pendingRemoval = PendingRemoval(selection.selectedBookIds(), selection.selectedShelfIds())
                },
            )), active = selection.scope == SelectionScope.Grid)

            // The long-press menu, inside this Box so it can be laid over the item
            // it belongs to. The Box draws nothing and takes the item's exact rect;
            // the DropdownMenu inside anchors to it and flips above near the bottom
            // of the screen, which is what makes it read as belonging to the cover.
            menuRequest?.let { request ->
                val target = request.target
                val anchor = request.anchor
                val menuEntry = (target as? MenuTarget.ShelfTarget)?.let { folder ->
                    entries.filterIsInstance<LibraryEntry.ShelfEntry>().firstOrNull { it.shelf.id == folder.shelfId }
                }
                val bookOf = { id: String -> books.firstOrNull { it.id == id } }

                Box(
                    modifier = Modifier
                        .offset {
                            val local = anchor.topLeft - screenOrigin[0]
                            IntOffset(local.x.roundToInt(), local.y.roundToInt())
                        }
                        .size(
                            width = with(density) { anchor.width.toDp() },
                            height = with(density) { anchor.height.toDp() },
                        ),
                ) {
                    val chosen = (target as? MenuTarget.BookTarget)?.bookId?.let(bookOf)
                    if (chosen != null) {
                        val place = target as MenuTarget.BookTarget
                        BookActionSheet(chosen, viewModel.coverFileFor(chosen),
                            onDismiss = { menuRequest = null },
                            onRead = if (chosen.id == openBundleId) null else ({ menuRequest = null; openLibraryBook(chosen) }),
                            onInfo = { menuRequest = null; onBookInfo(chosen) },
                            onShelf = {
                                menuRequest = null
                                addToShelfFor = AddToShelfRequest(listOf(chosen.id), place.shelfId)
                            },
                            onReading = { menuRequest = null; onMyReading(chosen) },
                            onPassages = { menuRequest = null; onPassages(chosen) },
                            onEdit = { menuRequest = null; onEditBook(chosen) },
                            onRename = {
                                menuRequest = null
                                bundleRenameOnOpen = true
                                openLibraryBook(chosen)
                            },
                            onRefresh = { menuRequest = null; viewModel.refreshMarkdownBundle(chosen.id) },
                            onSelect = if (place.fromHero || chosen.id == openBundleId) null else ({
                                menuRequest = null
                                selection.start(place.shelfId?.let { SelectionScope.Shelf(it) } ?: SelectionScope.Grid, place.entryId)
                            }),
                            onRemove = place.shelfId?.let { id ->
                                { menuRequest = null; viewModel.removeFromShelf(id, listOf(chosen.id)) }
                            },
                            onDelete = { menuRequest = null; pendingRemoval = PendingRemoval(listOf(chosen.id)) })
                    } else if (menuEntry != null && menuEntry.shelf.id != openShelfId) {
                        val folderId = menuEntry.shelf.id
                        FolderActionSheet(
                            entry = menuEntry,
                            queuedBookIds = readingQueue.mapNotNullTo(mutableSetOf()) { it.attachment?.id },
                            coverOf = viewModel::coverFileFor,
                            actions = FolderSheetActions(
                                open = { onOpenShelf(menuEntry) },
                                addBooks = { addBooksToShelf = folderId },
                                rename = { renameOnOpen = true; onOpenShelf(menuEntry) },
                                search = { searchOnOpen = true; onOpenShelf(menuEntry) },
                                select = {
                                    onOpenShelf(menuEntry)
                                    selection.beginShelf(SelectionScope.Shelf(folderId))
                                },
                                sort = { viewModel.setShelfSortMode(folderId, it) },
                                color = { viewModel.setFolderColor(folderId, it) },
                                queue = {
                                    haptics.confirm()
                                    viewModel.queueBooks(it)
                                },
                                unqueue = {
                                    haptics.tick()
                                    viewModel.unqueueBooks(it)
                                },
                                removeFolder = { viewModel.removeFolder(folderId) },
                                deleteWithBooks = { viewModel.deleteShelfWithBooks(folderId) },
                            ),
                            onDismiss = { menuRequest = null },
                        )
                    } else if (menuEntry != null) OpenFolderMenu(
                        folderColor = menuEntry.shelf.color,
                        onSelect = if (menuEntry.books.isEmpty()) null else ({
                            selection.beginShelf(SelectionScope.Shelf(menuEntry.shelf.id))
                        }),
                        onFolderColor = { color ->
                            if (color != menuEntry.shelf.color) haptics.tick()
                            viewModel.setFolderColor(menuEntry.shelf.id, color)
                        },
                        onRename = { renameOnOpen = true },
                        onDelete = { shelfToDelete = menuEntry.shelf.id },
                        onDismiss = { menuRequest = null },
                    )
                }
            }

            DockPage(stringResource(R.string.shelf_add_books), addBooksToShelf, onBack = { addBooksToShelf = null }) { shelfId ->
                val target = entries.filterIsInstance<LibraryEntry.ShelfEntry>()
                    .firstOrNull { it.shelf.id == shelfId }
                // Which shelf each book is on, already resolved to a display name: the
                // row that renders it is not a composable and cannot look one up.
                val unnamed = stringResource(R.string.shelf_unnamed)
                val shelfOf = remember(entries, unnamed) {
                    entries.filterIsInstance<LibraryEntry.ShelfEntry>()
                        .flatMap { entry ->
                            val label = entry.shelf.name.ifBlank { unnamed }
                            entry.books.map { it.id to (entry.shelf.id to label) }
                        }
                        .toMap()
                }
                AddBooksToShelfScreen(
                    shelfName = target?.let { shelfName(it) }.orEmpty(),
                    candidates = remember(books, shelfOf, shelfId) {
                        books.filterNot { shelfOf[it.id]?.first == shelfId }
                    },
                    shelfNameOf = { book -> shelfOf[book.id]?.second },
                    coverOf = viewModel::coverFileFor,
                    onConfirm = { bookIds ->
                        haptics.confirm()
                        viewModel.addToShelf(shelfId, bookIds)
                        addBooksToShelf = null
                    },
                    onDismiss = { addBooksToShelf = null },
                )
            }
        }
    }

    addToShelfFor?.let { request ->
        AddToShelfSheet(
            shelves = entries.filterIsInstance<LibraryEntry.ShelfEntry>(),
            exceptShelfId = request.fromShelfId,
            onNewShelf = {
                // The shelf is only addressable once the write lands, so the
                // view model reports its id back and the screen opens it there.
                viewModel.createShelf(request.bookIds)
                selection.clear()
                addToShelfFor = null
            },
            onPick = { shelfId ->
                haptics.confirm()
                viewModel.addToShelf(shelfId, request.bookIds)
                selection.clear()
                addToShelfFor = null
            },
            onDismiss = { addToShelfFor = null },
        )
    }

    if (relinkFolderBookId != null) {
        QuestionSheet(
            title = stringResource(R.string.markdown_bundle_refresh_access_lost_title),
            detail = stringResource(R.string.markdown_bundle_refresh_access_lost_message),
            confirm = stringResource(R.string.markdown_bundle_refresh_pick_folder),
            danger = false,
            // The picker's answer needs the id, so the question stays until then.
            waits = true,
            onConfirm = { relinkFolderPicker.launch(null) },
            onDismiss = { relinkFolderBookId = null },
        )
    }

    shelfToDelete?.let { shelfId ->
        DeleteShelfSheet(
            onRemoveShelf = {
                viewModel.removeFolder(shelfId)
                if (openShelfId == shelfId) openShelfId = null
                selection.clear()
                shelfToDelete = null
            },
            onDeleteBooks = {
                viewModel.deleteShelfWithBooks(shelfId)
                if (openShelfId == shelfId) openShelfId = null
                selection.clear()
                shelfToDelete = null
            },
            onDismiss = { shelfToDelete = null },
        )
    }

    pendingRemoval?.let { removal ->
        val onlyBook = removal.bookIds.singleOrNull()
            ?.takeIf { removal.isSingleBook }
            ?.let { id -> books.firstOrNull { it.id == id } }
        QuestionSheet(
            title = if (onlyBook != null) {
                stringResource(R.string.library_delete_title)
            } else {
                stringResource(R.string.library_selection_delete_title)
            },
            // One book gets named. A pile of them gets counted.
            detail = onlyBook
                ?.let { stringResource(R.string.library_delete_message, it.title) }
                ?: (removal.describe() + "\n" + stringResource(R.string.fr_keep)),
            confirm = stringResource(R.string.library_delete_confirm),
            icon = R.drawable.ic_fr_trash_2,
            onConfirm = {
                viewModel.deleteBooks(removal.bookIds, removal.shelfIds)
                selection.clear()
                pendingRemoval = null
            },
            onDismiss = { pendingRemoval = null },
        )
    }

    // The duplicate dialog and the import preview are hosted by MainActivity,
    // not here: a book opened from another app can arrive while the reader is
    // on screen, and this composable would not be there to ask.
}

/**
 * Word-prefix match over shelf names and, for books, SQLite FTS5 (`books_fts`) when
 * [sqlRankedBooks] has settled for [query], or synchronous [LibrarySearchRepository.rankBook] on the typing
 * frame before the background query arrives.
 *
 * Shelves and title hits come first — whole-word matches ahead of word prefixes, then by the
 * usual timestamp — keeping `Title > Author > Series > Description` so a blurb match can never
 * bury a title match.
 */
internal fun filterEntries(
    entries: List<LibraryEntry>,
    allBooks: List<Book>,
    query: String,
    sqlRankedBooks: List<RankedLibraryBook>? = null,
): List<LibraryEntry> {
    val needle = query.trim()
    if (needle.isEmpty()) return entries
    val tokens = SearchTextNormalizer.tokenize(needle)
    if (tokens.isEmpty()) return emptyList()

    val shelves = entries.filterIsInstance<LibraryEntry.ShelfEntry>()
        .mapNotNull { entry ->
            val score = SearchTextNormalizer.matchScore(
                listOf(SearchTextNormalizer.normalize(entry.shelf.name)),
                tokens,
            )
            if (score > 0) score to entry else null
        }
    val alreadyShown = shelves.flatMapTo(HashSet()) { (_, shelf) -> shelf.books.map { it.id } }

    // Search reaches INTO shelves: a book you can't find is worse than a book
    // shown outside its shelf for the duration of a query.
    val ranked: List<RankedLibraryBook> = if (sqlRankedBooks != null) {
        sqlRankedBooks.filter { it.book.id !in alreadyShown }
    } else {
        allBooks
            .filter { it.id !in alreadyShown }
            .mapNotNull { book -> LibrarySearchRepository.rankBook(book, tokens) }
    }

    // A shelf name is as direct a hit as a title, so shelves sit with the top
    // group and are ordered against it by relevance, then the usual timestamp.
    val topGroup = shelves.map { (score, entry) -> score to (entry as LibraryEntry) } +
        ranked.filter { it.tier == 0 }.map { it.relevance to LibraryEntry.BookEntry(it.book) }
    val titleEntries = topGroup
        .sortedWith(
            compareByDescending<Pair<Int, LibraryEntry>> { it.first }
                .thenByDescending { it.second.sortTs }
                .thenBy { it.second.id }
        )
        .map { it.second }
    val otherEntries = ranked.filter { it.tier > 0 }
        .sortedWith(
            compareBy<RankedLibraryBook> { it.tier }
                .thenByDescending { it.relevance }
        )
        .map { LibraryEntry.BookEntry(it.book) }

    return titleEntries + otherEntries
}

// ----------------------------------------------------------------- header
