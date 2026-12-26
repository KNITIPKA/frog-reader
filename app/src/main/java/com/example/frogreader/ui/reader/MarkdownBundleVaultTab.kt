package com.example.frogreader.ui.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.parser.MarkdownBundleFileEntry
import com.example.frogreader.data.parser.MarkdownBundleFileKind
import com.example.frogreader.data.parser.MarkdownBundleInventory
import com.example.frogreader.ui.library.MarkdownBundleFileSheet
import com.example.frogreader.ui.library.fileKindIcon
import com.example.frogreader.ui.library.fileKindLabelRes
import com.example.frogreader.ui.library.formatFileSize
import com.example.frogreader.ui.library.markdownBundleAllChildren
import com.example.frogreader.ui.library.markdownBundleAllPresentationRoot
import com.example.frogreader.ui.library.markdownBundleNativeAttachmentFor
import com.example.frogreader.ui.library.markdownBundleSearchItems
import com.example.frogreader.ui.library.markdownBundleSubfolderSubtitle
import com.example.frogreader.ui.library.openMarkdownBundleExternalEntry
import com.example.frogreader.ui.theme.texturedBackground
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal data class VaultTreeRow(
    val path: String,
    val name: String,
    val depth: Int,
    val folder: Boolean,
    val file: MarkdownBundleFileEntry? = null,
    val nestedNoteCount: Int = 0,
    val nestedOtherFileCount: Int = 0,
) {
    val isNote: Boolean get() = !folder && file?.kind == MarkdownBundleFileKind.NOTE
}

/** Extracts normalized H1–H6 headings for a single note inside an MD Bundle. */
internal fun markdownBundleNoteHeadings(
    items: List<ReaderItem>,
    chapterStarts: List<Int>,
    chapterIndex: Int,
): List<ReaderNavigationEntry> {
    val start = chapterStarts.getOrNull(chapterIndex) ?: return emptyList()
    val end = (chapterStarts.getOrNull(chapterIndex + 1) ?: items.size).coerceAtMost(items.size)
    if (start !in 0 until end) return emptyList()

    val raw = ArrayList<Triple<Int, String, Int>>()
    for (index in start until end) {
        val heading = items[index].element as? ContentElement.Heading ?: continue
        val text = heading.text.trim()
        if (text.isNotEmpty()) {
            raw += Triple(index, text, heading.level.coerceAtLeast(1))
        }
    }
    if (raw.isEmpty()) return emptyList()
    val minLevel = raw.minOf { it.third }
    return raw.map { (flatIndex, text, level) ->
        ReaderNavigationEntry(
            title = text,
            depth = (level - minLevel).coerceIn(0, 5),
            target = ReaderNavigationTarget.ReadingOrder(flatItemIndex = flatIndex, chapterIndex = chapterIndex),
        )
    }
}

/** Collects all subfolders except ancestors of [activeNotePath], so the active note starts visible. */
internal fun initialCollapsedVaultFolders(
    files: List<MarkdownBundleFileEntry>,
    rootFolder: String,
    activeNotePath: String?,
): Set<String> {
    val activeAncestors = HashSet<String>()
    if (activeNotePath != null) {
        var parent = activeNotePath.substringBeforeLast('/', "")
        while (parent.isNotEmpty() && parent != rootFolder) {
            activeAncestors += parent
            parent = parent.substringBeforeLast('/', "")
        }
    }
    val allFolders = HashSet<String>()
    fun collect(folder: String) {
        for (child in markdownBundleAllChildren(files, folder)) {
            if (child.folder) {
                allFolders += child.path
                collect(child.path)
            }
        }
    }
    collect(rootFolder)
    return allFolders - activeAncestors
}

/** Builds a flattened, expandable Vault tree from [rootFolder] respecting [collapsedFolders]. */
internal fun buildVaultTreeRows(
    files: List<MarkdownBundleFileEntry>,
    rootFolder: String,
    collapsedFolders: Set<String>,
): List<VaultTreeRow> {
    val rows = ArrayList<VaultTreeRow>()
    fun walk(folder: String, depth: Int) {
        val children = markdownBundleAllChildren(files, folder)
        val duplicateNames = children.groupingBy { it.displayName.lowercase(Locale.ROOT) }.eachCount()
        for (child in children) {
            val label = if (!child.folder && child.isNote && (duplicateNames[child.displayName.lowercase(Locale.ROOT)] ?: 0) > 1) {
                child.fileName
            } else {
                child.displayName
            }
            rows += VaultTreeRow(
                path = child.path,
                name = label,
                depth = depth,
                folder = child.folder,
                file = child.file,
                nestedNoteCount = child.nestedNoteCount,
                nestedOtherFileCount = child.nestedOtherFileCount,
            )
            if (child.folder && child.path !in collapsedFolders) {
                walk(child.path, depth + 1)
            }
        }
    }
    walk(rootFolder, 0)
    return rows
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MarkdownBundleVaultTab(
    ready: ReaderState.Ready,
    currentChapter: Int,
    onOpenNote: (ReaderNavigationTarget) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isLight = scheme.surface.luminance() > 0.5f
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val repository = (context.applicationContext as? FrogReaderApp)?.bookRepository
    val openNativeAttachment = LocalOpenMarkdownBundleAttachment.current
    val scope = rememberCoroutineScope()

    var inventory by remember(ready.book.id, ready.book.fileName) { mutableStateOf<MarkdownBundleInventory?>(null) }
    var failed by remember(ready.book.id, ready.book.fileName) { mutableStateOf(false) }
    var query by rememberSaveable(ready.book.id) { mutableStateOf("") }
    var inspectedFile by remember(ready.book.id) { mutableStateOf<MarkdownBundleFileEntry?>(null) }
    var openingExternalPath by remember(ready.book.id) { mutableStateOf<String?>(null) }

    val openVaultFile: (MarkdownBundleFileEntry) -> Unit = { entry ->
        val native = markdownBundleNativeAttachmentFor(entry)
        when {
            native != null && openNativeAttachment != null -> {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                openNativeAttachment(native)
            }

            entry.kind == MarkdownBundleFileKind.IMAGE -> {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                inspectedFile = entry
            }

            repository != null && openingExternalPath == null -> {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                openingExternalPath = entry.path
                scope.launch {
                    try {
                        openMarkdownBundleExternalEntry(
                            context = context,
                            repository = repository,
                            book = ready.book,
                            path = entry.path,
                            kind = entry.kind,
                        )
                    } finally {
                        openingExternalPath = null
                    }
                }
            }
        }
    }

    LaunchedEffect(ready.book.id, ready.book.fileName, repository) {
        if (repository == null) {
            failed = true
            return@LaunchedEffect
        }
        try {
            inventory = repository.markdownBundleInventory(ready.book, includeAllImageRefs = true)
            failed = false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }

    val allFiles = inventory?.files.orEmpty()
    val rootFolder = remember(allFiles, ready.book.title) {
        markdownBundleAllPresentationRoot(allFiles, ready.book.title)
    }
    val rootPrefix = if (rootFolder.isEmpty()) "" else "$rootFolder/"
    val activeNotePath = remember(ready.markdownNotePaths, currentChapter) {
        ready.markdownNotePaths.getOrNull(currentChapter)
    }
    var collapsedFolders by remember(inventory, rootFolder) {
        mutableStateOf(
            if (inventory == null) emptySet()
            else initialCollapsedVaultFolders(allFiles, rootFolder, activeNotePath),
        )
    }
    // Keep ancestors of the active note expanded when switching notes.
    LaunchedEffect(activeNotePath, rootFolder) {
        if (activeNotePath == null) return@LaunchedEffect
        val ancestors = HashSet<String>()
        var parent = activeNotePath.substringBeforeLast('/', "")
        while (parent.isNotEmpty() && parent != rootFolder) {
            ancestors += parent
            parent = parent.substringBeforeLast('/', "")
        }
        if (ancestors.any { it in collapsedFolders }) {
            collapsedFolders = collapsedFolders - ancestors
        }
    }

    val trimmedQuery = query.trim()
    val searching = trimmedQuery.isNotEmpty()
    val rows = remember(allFiles, rootFolder, collapsedFolders, trimmedQuery) {
        if (trimmedQuery.isNotEmpty()) {
            markdownBundleSearchItems(allFiles, rootFolder, trimmedQuery).map { item ->
                VaultTreeRow(
                    path = item.path,
                    name = item.displayName,
                    depth = 0,
                    folder = false,
                    file = item.file,
                )
            }
        } else {
            buildVaultTreeRows(allFiles, rootFolder, collapsedFolders)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(20.dp))
            .texturedBackground(scheme.surfaceContainerLow),
    ) {
        // Compact inline search bar
        val searchFocus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 4.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (isLight) scheme.surfaceContainer else scheme.surfaceContainerHigh)
                .clickable {
                    runCatching { searchFocus.requestFocus() }
                    keyboard?.show()
                }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.markdown_bundle_search_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(searchFocus),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { query = "" },
                    modifier = Modifier.size(24.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.shelf_search_close),
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        if (inventory == null && !failed) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                color = scheme.primary,
                trackColor = scheme.surfaceContainerHigh,
            )
        } else if (failed) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.markdown_bundle_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        } else if (rows.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(
                        if (searching) R.string.markdown_bundle_search_empty else R.string.markdown_bundle_empty,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) {
                items(rows, key = { (if (it.folder) "d:" else "f:") + it.path }) { row ->
                    val indent = 16.dp * row.depth.coerceAtMost(4)
                    val relativeParent = remember(row.path, rootPrefix, searching) {
                        if (!searching) null
                        else row.path.removePrefix(rootPrefix).substringBeforeLast('/', "").takeIf { it.isNotEmpty() }
                    }
                    when {
                        row.folder -> {
                            val isCollapsed = row.path in collapsedFolders
                            val rotation by animateFloatAsState(if (isCollapsed) -90f else 0f, label = "vaultChevron")
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = indent)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(contentsRowBackground(scheme, current = false, group = true))
                                    .clickable(role = Role.Button) {
                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        collapsedFolders = if (isCollapsed) collapsedFolders - row.path else collapsedFolders + row.path
                                    }
                                    .heightIn(min = 46.dp)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(19.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = row.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = markdownBundleSubfolderSubtitle(row.nestedNoteCount, row.nestedOtherFileCount),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ExpandMore,
                                    contentDescription = stringResource(
                                        if (isCollapsed) R.string.reader_expand_section else R.string.reader_collapse_section,
                                    ),
                                    tint = scheme.primary,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .graphicsLayer { rotationZ = rotation },
                                )
                            }
                        }

                        row.isNote -> {
                            val chapterIndex = remember(ready.markdownNotePaths, row.path) {
                                ready.markdownNotePaths.indexOf(row.path)
                            }
                            val isCurrent = chapterIndex == currentChapter
                            val rowBackground = animateColorAsState(
                                contentsRowBackground(scheme, current = isCurrent, group = false),
                                animationSpec = readerChapterSwitchSpec(),
                                label = "vaultCurrentNoteRow",
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = indent)
                                    .clip(RoundedCornerShape(12.dp))
                                    .drawBehind { drawRect(rowBackground.value) }
                                    .semantics { selected = isCurrent }
                                    .clickable(enabled = chapterIndex >= 0, role = Role.Button) {
                                        val flatStart = ready.chapterStarts.getOrNull(chapterIndex) ?: return@clickable
                                        onOpenNote(ReaderNavigationTarget.ReadingOrder(flatStart, chapterIndex))
                                    }
                                    .heightIn(min = 46.dp)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = if (isCurrent) scheme.primary else scheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = row.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                        color = scheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (relativeParent != null) {
                                        Text(
                                            text = relativeParent,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = scheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (isCurrent) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = scheme.primaryContainer,
                                        tonalElevation = 0.dp,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.markdown_bundle_reading),
                                            fontSize = 10.sp,
                                            lineHeight = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = scheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }

                        else -> {
                            val entry = row.file ?: return@items
                            val isOpening = openingExternalPath == entry.path
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = indent)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = openingExternalPath == null, role = Role.Button) {
                                        openVaultFile(entry)
                                    }
                                    .heightIn(min = 44.dp)
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(scheme.secondaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (entry.kind == MarkdownBundleFileKind.IMAGE && entry.imageRef != null) {
                                        AsyncImage(
                                            model = entry.imageRef,
                                            contentDescription = entry.fileName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = fileKindIcon(entry.kind),
                                            contentDescription = null,
                                            tint = scheme.onSecondaryContainer,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = entry.fileName,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val meta = buildList {
                                        relativeParent?.let { add(it) }
                                        add(stringResource(fileKindLabelRes(entry.kind)))
                                        if (entry.sizeBytes > 0L) add(formatFileSize(entry.sizeBytes))
                                    }.joinToString(" · ")
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                val ext = entry.extension.takeIf { it.isNotEmpty() }?.uppercase(Locale.ROOT)?.take(5)
                                if (isOpening) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else if (ext != null) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isLight) scheme.surfaceContainerHigh else scheme.surfaceContainerHighest,
                                        border = BorderStroke(0.5.dp, scheme.outlineVariant.copy(alpha = 0.45f)),
                                        tonalElevation = 0.dp,
                                    ) {
                                        Text(
                                            text = ext,
                                            fontSize = 9.5.sp,
                                            lineHeight = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = scheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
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
                                book = ready.book,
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
