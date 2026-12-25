package com.example.frogreader.ui.library

import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.LoadingIndicator
import com.example.frogreader.data.model.FolderColor
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.effectiveTheme
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.MarkdownBundleOrigin
import com.example.frogreader.data.parser.MarkdownBundleFileEntry
import com.example.frogreader.data.parser.MarkdownBundleFileKind
import com.example.frogreader.data.parser.MarkdownBundleInventory
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.reader.MarkdownBundleAttachment
import com.example.frogreader.ui.reader.MarkdownBundleAttachmentDialog
import com.example.frogreader.ui.reader.readerColors
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The last collection opened, so going back into it shows its files at once. */
private var lastInventory: Pair<String, MarkdownBundleInventory>? = null

/**
 * The open vault or archive: the same panel an ordinary folder opens in ([FolderPanel]),
 * with its folders, notes and other files.
 *
 * The archive stays one library item; these paths are never imported as separate books.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MarkdownBundlePanel(
    book: Book,
    expanded: Boolean,
    startExpanded: Boolean = false,
    renameOnOpen: Boolean = false,
    onRename: ((String) -> Unit)? = null,
    onRenameHandled: () -> Unit = {},
    onOpenNote: (String) -> Unit,
    onOpenNoteFromCanvas: ((String, String) -> Unit)? = null,
    onBundleMenu: ((Rect) -> Unit)? = null,
    onDismiss: () -> Unit,
    onClosed: () -> Unit,
) {
    val repository = (LocalContext.current.applicationContext as? FrogReaderApp)?.bookRepository
    val inventoryKey = "${book.id}|${book.fileName.orEmpty()}"
    var inventory by remember(book.id, book.fileName) {
        mutableStateOf(lastInventory?.takeIf { it.first == inventoryKey }?.second)
    }
    var failed by remember(book.id, book.fileName) { mutableStateOf(false) }

    LaunchedEffect(book.id, book.fileName, repository) {
        if (repository == null) {
            failed = true
            return@LaunchedEffect
        }
        try {
            val loaded = repository.markdownBundleInventory(book, includeAllImageRefs = true)
            BundleSummaryCache[inventoryKey] = loaded.toSummary()
            lastInventory = inventoryKey to loaded
            inventory = loaded
            failed = false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            inventory = null
            failed = true
        }
    }

    MarkdownBundleFolder(
        book = book,
        inventory = inventory,
        failed = failed,
        expanded = expanded,
        startExpanded = startExpanded,
        renameOnOpen = renameOnOpen,
        onRename = onRename,
        onRenameHandled = onRenameHandled,
        onOpenNote = onOpenNote,
        onOpenNoteFromCanvas = onOpenNoteFromCanvas,
        onBundleMenu = onBundleMenu,
        onDismiss = onDismiss,
        onClosed = onClosed,
    )
}

/** What the list under the header shows. The one on its way out keeps its own files. */
private class BundlePage(
    val place: String,
    val folder: String?,
    val query: String,
    val items: List<MarkdownBundleFolderItem>,
    val failed: Boolean,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MarkdownBundleFolder(
    book: Book,
    /** Null until the file is read. */
    inventory: MarkdownBundleInventory?,
    failed: Boolean,
    expanded: Boolean,
    startExpanded: Boolean = false,
    onOpenNote: (String) -> Unit,
    onOpenNoteFromCanvas: ((String, String) -> Unit)? = null,
    renameOnOpen: Boolean = false,
    onRename: ((String) -> Unit)? = null,
    onRenameHandled: () -> Unit = {},
    onBundleMenu: ((Rect) -> Unit)? = null,
    onDismiss: () -> Unit,
    onClosed: () -> Unit = {},
    initialFolder: String? = null,
) {
    val panel = rememberFolderPanelState(book.id, expanded, startExpanded, onDismiss, onClosed)
    val loading = inventory == null && !failed
    val context = LocalContext.current
    val app = context.applicationContext as? FrogReaderApp
    val repository = app?.bookRepository
    val appSettingsState = app?.settingsRepository?.appSettings?.collectAsStateWithLifecycle(initialValue = AppSettings())
    val scope = rememberCoroutineScope()

    var requestedFolder by rememberSaveable(book.id) { mutableStateOf(initialFolder) }
    var searchQuery by rememberSaveable(book.id) { mutableStateOf<String?>(null) }
    var inspectedFile by remember(book.id) { mutableStateOf<MarkdownBundleFileEntry?>(null) }
    var openAttachment by remember(book.id) { mutableStateOf<MarkdownBundleAttachment?>(null) }
    var openingExternalPath by remember(book.id) { mutableStateOf<String?>(null) }

    val openBundleFile: (MarkdownBundleFileEntry) -> Unit = { entry ->
        val native = markdownBundleNativeAttachmentFor(entry)
        when {
            native != null && repository != null -> {
                openAttachment = native
            }

            entry.kind == MarkdownBundleFileKind.IMAGE -> {
                inspectedFile = entry
            }

            repository != null && openingExternalPath == null -> {
                openingExternalPath = entry.path
                scope.launch {
                    try {
                        openMarkdownBundleExternalEntry(
                            context = context,
                            repository = repository,
                            book = book,
                            path = entry.path,
                            kind = entry.kind,
                        )
                    } finally {
                        openingExternalPath = null
                    }
                }
            }

            else -> {
                inspectedFile = entry
            }
        }
    }
    var draftName by remember(book.id) { mutableStateOf(book.title) }
    var renaming by remember(book.id) { mutableStateOf(false) }
    val nameFocus = remember { FocusRequester() }
    val currentDraftName by rememberUpdatedState(draftName)
    val savedTitle by rememberUpdatedState(book.title)
    val commitRename by rememberUpdatedState(onRename)

    LaunchedEffect(book.title) {
        if (!renaming) draftName = book.title
    }
    LaunchedEffect(renameOnOpen, expanded) {
        if (renameOnOpen && expanded && onRename != null) {
            requestedFolder = null
            searchQuery = null
            draftName = book.title
            renaming = true
            onRenameHandled()
        }
    }
    LaunchedEffect(renaming) {
        if (renaming) runCatching { nameFocus.requestFocus() }
    }
    fun finishRename() {
        val trimmed = currentDraftName.trim()
        if (trimmed.isNotEmpty() && trimmed != savedTitle) {
            commitRename?.invoke(trimmed)
        } else {
            draftName = savedTitle
        }
        renaming = false
    }
    DisposableEffect(book.id) {
        onDispose {
            val trimmed = currentDraftName.trim()
            if (trimmed.isNotEmpty() && trimmed != savedTitle) {
                commitRename?.invoke(trimmed)
            }
        }
    }

    val allFiles = inventory?.files.orEmpty()
    val rootFolder = remember(allFiles, book.title) { markdownBundleAllPresentationRoot(allFiles, book.title) }
    val folder = remember(allFiles, rootFolder, requestedFolder) {
        markdownBundleAllVisibleFolder(allFiles, rootFolder, requestedFolder)
    }
    val atRoot = folder == rootFolder
    val searching = searchQuery != null
    val activeQuery = searchQuery.orEmpty().trim()

    val children = remember(allFiles, folder) { markdownBundleAllChildren(allFiles, folder) }
    val displayedItems = remember(allFiles, children, rootFolder, activeQuery) {
        if (activeQuery.isEmpty()) children else markdownBundleSearchItems(allFiles, rootFolder, activeQuery)
    }
    val activeNotePath = remember(inventory, book.progress.chapterIndex, book.lastOpenedAtMillis) { inventory?.let { currentNote(it, book) } }
    val goUp = {
        requestedFolder = folder.substringBeforeLast('/', "").takeUnless { it == rootFolder }
    }
    val folderScroll = rememberSaveableStateHolder()

    // Peel inner layers before letting Back dismiss the panel.
    BackHandler(enabled = expanded && inspectedFile != null) { inspectedFile = null }
    BackHandler(enabled = expanded && inspectedFile == null && searching) { searchQuery = null }
    BackHandler(enabled = expanded && inspectedFile == null && !searching && renaming) { finishRename() }
    BackHandler(enabled = expanded && inspectedFile == null && !searching && !renaming && !atRoot) { goUp() }

    val origin = book.markdownBundleOrigin ?: MarkdownBundleOrigin.MDZIP
    FolderPanel(panel, FolderColor.DEFAULT, expanded, resting = atRoot && !searching, onDismiss, header = {
        FolderHeader(
            title = if (atRoot) FolderTitle(
                draftName,
                vaultFacts(origin, inventory?.noteCount ?: book.markdownBundleNoteCount, inventory?.otherFileCount ?: 0),
                place = folder,
            ) else FolderTitle(
                folder.substringAfterLast('/'),
                listOfNotNull(
                    // Deeper than one step the folder around it is named too.
                    folder.removePrefix("$rootFolder/").substringBeforeLast('/', "").substringAfterLast('/').ifEmpty { null },
                    markdownBundleSubfolderSubtitle(
                        children.count { it.isNote } + children.sumOf { it.nestedNoteCount },
                        children.count { !it.folder && !it.isNote } + children.sumOf { it.nestedOtherFileCount },
                    ),
                ).joinToString(" · "),
                place = folder,
            ),
            onNameChange = { draftName = it },
            renaming = renaming && atRoot && !searching,
            onStartRename = { renaming = true }.takeIf { atRoot && onRename != null },
            onRenamed = ::finishRename,
            nameFocus = nameFocus,
            nameHint = stringResource(R.string.markdown_bundle_name_hint),
            unnamed = stringResource(markdownOriginFormatLabelRes(origin)),
            searching = searching,
            onMenu = onBundleMenu,
            onDismiss = onDismiss,
            onUp = goUp.takeIf { !atRoot && !searching },
        )
    }) {
        FolderSearch(searchQuery, stringResource(R.string.markdown_bundle_search_hint), onOpen = {
            if (renaming) finishRename()
            folderScroll.removeState("search")
            searchQuery = ""
        }) { searchQuery = it }
        Spacer(Modifier.height(6.dp))

        val page = remember(displayedItems, loading, failed, activeQuery, folder) {
            val found = activeQuery.isNotEmpty()
            BundlePage(
                place = if (loading || failed) "state" else if (found) "search" else "dir:$folder",
                folder = folder.takeUnless { loading || failed || found },
                query = activeQuery,
                items = displayedItems,
                failed = failed,
            )
        }
        val step = FrogMotion.rememberStep()
        AnimatedContent(
            targetState = page,
            contentKey = { it.place },
            transitionSpec = {
                val from = initialState.folder
                val to = targetState.folder
                // The panel's own edge follows the new height.
                (if (from == null || to == null) swapInPlace()
                else step(from.isEmpty() || to.startsWith("$from/"))) using null
            },
            label = "vault files",
        ) { shown -> folderScroll.SaveableStateProvider(shown.place) {
            val list = rememberLazyListState()
            val lastQuery = remember { arrayOf(shown.query) }
            if (lastQuery[0] != shown.query) {
                lastQuery[0] = shown.query
                SideEffect { list.requestScrollToItem(0) }
            }
            // Two notes of one name differ only in the ending.
            val twins = remember(shown.items) { shown.items.groupingBy { it.displayName.lowercase(Locale.ROOT) }.eachCount().filterValues { it > 1 }.keys }
            LazyColumn(Modifier.fillMaxWidth(), list, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val message = when {
                    shown.failed -> R.string.markdown_bundle_unavailable
                    shown.place == "state" -> null
                    shown.items.isNotEmpty() -> null
                    shown.query.isNotEmpty() -> R.string.markdown_bundle_search_empty
                    else -> R.string.markdown_bundle_empty
                }
                if (message != null) item(key = "message") { MarkdownBundleEmptyMessage(stringResource(message), moving()) }
                else if (shown.place == "state") item(key = "loading") {
                    Box(Modifier.fillMaxWidth().height(120.dp), Alignment.Center) { LoadingIndicator(Modifier.size(40.dp)) }
                }
                itemsIndexed(
                    shown.items,
                    key = { _, it -> (if (it.folder) "d:" else "f:") + it.path },
                    contentType = { _, it -> it.group },
                ) { index, item ->
                    val first = shown.items.getOrNull(index - 1)?.group != item.group
                    BundleRow(
                        item = item,
                        first = first,
                        last = shown.items.getOrNull(index + 1)?.group != item.group,
                        color = folderControlColor(),
                        reading = activeNotePath == item.path,
                        // A found file may lie anywhere in the vault.
                        parent = if (shown.query.isEmpty()) null
                            else item.path.removePrefix("$rootFolder/").substringBeforeLast('/', "").ifEmpty { null },
                        ending = shown.query.isEmpty() && item.displayName.lowercase(Locale.ROOT) in twins,
                        busy = openingExternalPath == item.path,
                        onClick = {
                            val file = item.file
                            when {
                                item.folder -> requestedFolder = item.path
                                item.isNote -> onOpenNote(item.path)
                                file != null -> openBundleFile(file)
                            }
                        },
                        // Folders, notes and other files stand apart.
                        modifier = moving().padding(top = if (first && index > 0) 9.dp else 0.dp),
                    )
                }
            }
        } }
    }

    openAttachment?.let { attachment ->
        if (repository != null) {
            val scheme = MaterialTheme.colorScheme
            // The theme that is on the screen, which is not the chosen one while the app follows the system.
            val shownTheme = (appSettingsState?.value ?: AppSettings()).effectiveTheme(isSystemInDarkTheme())
            val readerPalette = remember(shownTheme, scheme) { readerColors(shownTheme, scheme) }
            MarkdownBundleAttachmentDialog(
                attachment = attachment,
                book = book,
                repository = repository,
                colors = readerPalette,
                onDismiss = { openAttachment = null },
                onOpenNote = { notePath, canvasTarget ->
                    openAttachment = null
                    if (onOpenNoteFromCanvas != null) {
                        onOpenNoteFromCanvas(notePath, canvasTarget)
                    } else {
                        onOpenNote(notePath)
                    }
                },
            )
        }
    }

    inspectedFile?.let { file ->
        MarkdownBundleFileSheet(
            entry = file,
            rootFolder = rootFolder,
            onOpenExternal = if (repository != null) {
                {
                    inspectedFile = null
                    openingExternalPath = file.path
                    scope.launch {
                        try {
                            openMarkdownBundleExternalEntry(
                                context = context,
                                repository = repository,
                                book = book,
                                path = file.path,
                                kind = file.kind,
                            )
                        } finally {
                            openingExternalPath = null
                        }
                    }
                }
            } else {
                null
            },
            onDismiss = { inspectedFile = null },
        )
    }
}
