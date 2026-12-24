package com.example.frogreader.ui.library

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Surface
import com.example.frogreader.ui.components.FrogField
import com.example.frogreader.ui.components.FrogMenu
import com.example.frogreader.ui.components.FrogMenuItem
import com.example.frogreader.ui.theme.texturedBackground
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.motion.rememberLast
import com.example.frogreader.ui.motion.turnedWhen
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.FolderScanner
import com.example.frogreader.data.ImportShelfDestination
import com.example.frogreader.data.model.Shelf
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.dock.DockItem
import com.example.frogreader.ui.dock.DockSpec
import com.example.frogreader.ui.dock.DockTone
import com.example.frogreader.ui.dock.ScreenDock
import com.example.frogreader.ui.dock.dockClearance
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.theme.cardSurface

/**
 * What was found in the folder the user picked, and which of it to add.
 *
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun ScanFolderScreen(
    treeUri: Uri,
    onDismiss: () -> Unit,
    onPickAnotherFolder: () -> Unit,
    /** Reported once a batch finishes, so the library can say what happened. */
    onFinished: (added: Int, failed: Int) -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalFrogHaptics.current
    val scope = rememberCoroutineScope()
    val app = context.applicationContext as FrogReaderApp
    val frog = LocalFrogColors.current
    val scheme = MaterialTheme.colorScheme

    val state = remember(treeUri) {
        ScanFolderState(
            repository = app.bookRepository,
            scope = scope,
            cacheDir = context.cacheDir,
        )
    }

    LaunchedEffect(treeUri) { state.start(context, treeUri) }
    DisposableEffect(treeUri) { onDispose { state.dispose() } }

    val visible by remember(state) { derivedStateOf { state.visibleRows } }
    val importing = state.importing
    val selectedBooks = state.selectedCount
    val totalSelected = state.totalSelectedToImport
    val folderName = remember(treeUri) { FolderScanner.folderName(treeUri) }
    val shelves by app.bookRepository.shelves.collectAsStateWithLifecycle()
    val destination = state.shelfDestination
    val showShelfPicker = !state.isCollectionModeActive || selectedBooks > 0
    val available = !showShelfPicker || destination !is ImportShelfDestination.Existing ||
        shelves.any { it.id == destination.shelfId }
    val shelfValid = !showShelfPicker || state.shelfNameValid
    val canAdd = totalSelected > 0 && importing == null && available && shelfValid

    val showSearchField = when {
        state.isCollectionModeActive -> state.companionBookRowsCount >= 3
        else -> state.rows.isNotEmpty()
    }

    val hasActions = state.hasAnyContent && !state.accessLost

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .texturedBackground(scheme.surface)
                .imePadding(),
        ) {
            // ---------------------------------------------------------- header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .texturedBackground(scheme.surface)
                    .padding(WindowInsets.statusBarsIgnoringVisibility.asPaddingValues())
                    .padding(bottom = 14.dp),
            ) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    androidx.compose.material3.IconButton(onClick = onDismiss) {
                        Icon(frogIcon(R.drawable.ic_fr_x), stringResource(R.string.dup_action_cancel))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = folderName ?: stringResource(R.string.scan_folder_fallback),
                            fontSize = 19.sp,
                            lineHeight = 23.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp,
                            color = frog.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val summary = state.rootSummary
                        Text(
                            text = when {
                                state.scanning -> pluralStringResource(
                                    R.plurals.scan_looking,
                                    state.rows.size,
                                    state.rows.size,
                                )

                                state.isCollectionModeActive && summary != null -> {
                                    val attachments = if (state.includePdfsInCollection) {
                                        summary.totalAttachmentCount
                                    } else {
                                        summary.otherAttachmentCount
                                    }
                                    val originLabel = stringResource(markdownOriginFormatLabelRes(state.rootCollectionOrigin))
                                    val counts = markdownBundleSummaryLabel(summary.noteCount, attachments)
                                    "$originLabel · $counts"
                                }

                                else -> pluralStringResource(
                                    R.plurals.scan_found,
                                    state.rows.size,
                                    state.rows.size,
                                    state.alreadyInLibraryCount,
                                )
                            },
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = frog.ink2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Unfolding(showSearchField) {
                    FrogSearchField(
                        query = state.query,
                        onQueryChange = { state.query = it },
                        hint = stringResource(R.string.scan_search_placeholder),
                        modifier = Modifier
                            .padding(start = 16.dp, end = 16.dp, top = 14.dp)
                            .fillMaxWidth(),
                    )
                }
            }

            // ----------------------------------------------------------- body
            Box(modifier = Modifier.weight(1f)) {
                val stage = when {
                    state.accessLost -> ScanStage.LOST
                    !state.hasAnyContent -> if (state.scanning) ScanStage.LOOKING else ScanStage.EMPTY
                    state.isCollectionModeActive -> ScanStage.COLLECTION
                    else -> ScanStage.FILES
                }
                AnimatedContent(stage, Modifier.fillMaxSize(), { FrogMotion.swap() }, label = "scan") { shown ->
                // The list on its way out keeps the rows it had.
                val visible = rememberLast(visible.takeIf { shown == stage }) ?: visible
                when (shown) {
                    ScanStage.LOST -> ScanEmpty(
                        icon = frogIcon(R.drawable.ic_fr_folder_x),
                        title = stringResource(R.string.scan_access_lost),
                        subtitle = stringResource(R.string.scan_access_lost_hint),
                        actionLabel = stringResource(R.string.scan_pick_again),
                        onAction = onPickAnotherFolder,
                    )

                    ScanStage.LOOKING -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            LoadingIndicator(Modifier.size(48.dp))
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = stringResource(R.string.scan_title),
                                fontSize = 13.sp,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }

                    ScanStage.EMPTY -> ScanEmpty(
                        icon = frogIcon(R.drawable.ic_fr_folder_x),
                        title = stringResource(R.string.scan_empty),
                        subtitle = stringResource(R.string.scan_empty_hint),
                        actionLabel = stringResource(R.string.scan_pick_again),
                        onAction = onPickAnotherFolder,
                    )

                    ScanStage.COLLECTION -> ScanCollectionBody(
                        state = state,
                        folderName = folderName ?: stringResource(R.string.scan_folder_fallback),
                        companionRows = visible,
                        enabled = importing == null,
                        onSelectMode = {
                            if (it != state.importMode) haptics.tick()
                            state.chooseImportMode(it)
                        },
                        onToggleCollection = {
                            haptics.tick()
                            state.toggleCollectionSelected()
                        },
                        onToggleIncludePdfs = {
                            haptics.tick()
                            state.chooseIncludePdfs(!state.includePdfsInCollection)
                        },
                        onToggleRow = { id ->
                            haptics.tick()
                            state.toggleSelected(id)
                        },
                        onSelectAllCompanions = { selectAll ->
                            haptics.tick()
                            state.setAllSelected(selectAll)
                        },
                        onRetry = { state.retry(it) },
                    )

                    ScanStage.FILES -> Column(modifier = Modifier.fillMaxSize()) {
                        Unfolding(state.canOfferCollectionMode) {
                            ScanImportModeSelector(
                                isVault = state.rootIsObsidianVault,
                                selectedMode = state.importMode,
                                enabled = importing == null,
                                onSelect = {
                                    if (it != state.importMode) haptics.tick()
                                    state.chooseImportMode(it)
                                },
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp),
                            )
                        }

                        ScanHeading(
                            text = if (selectedBooks > 0) pluralStringResource(R.plurals.scan_selected_count, selectedBooks, selectedBooks)
                                else stringResource(R.string.scan_section_found),
                            rows = visible,
                            enabled = importing == null,
                            modifier = Modifier.padding(start = 19.dp, end = 16.dp, top = 8.dp, bottom = 2.dp),
                        ) {
                            haptics.tick()
                            state.setAllSelected(it)
                        }

                        Swap(visible.isEmpty(), Modifier.fillMaxSize()) { nothing -> if (nothing) {
                            ScanEmpty(
                                icon = frogIcon(R.drawable.ic_fr_search),
                                title = stringResource(R.string.scan_empty_search),
                                subtitle = null,
                                actionLabel = null,
                                onAction = {},
                            )
                        } else {
                            val rows = rememberLast(visible.takeIf { it.isNotEmpty() }) ?: visible
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    bottom = 16.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                itemsIndexed(rows, key = { _, row -> row.id }, contentType = { _, _ -> 0 }) { index, row ->
                                    ScanRowCard(
                                        modifier = moving(),
                                        row = row,
                                        first = index == 0,
                                        last = index == rows.lastIndex,
                                        enabled = importing == null,
                                        onToggle = {
                                            haptics.tick()
                                            state.toggleSelected(row.id)
                                        },
                                        onRetry = { state.retry(row.id) },
                                    )
                                }
                            }
                        } }
                    }
                } }
            }

            // ------------------------------------------------------ add button
            AnimatedVisibility(hasActions, enter = FrogMotion.unfold(Alignment.Bottom), exit = FrogMotion.fold(Alignment.Bottom)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .texturedBackground(scheme.surface)
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = dockClearance()),
                ) {
                    val bottom = when {
                        importing != null -> ScanBottom.PROGRESS
                        showShelfPicker -> ScanBottom.SHELF
                        else -> ScanBottom.NOTHING
                    }
                    AnimatedContent(bottom, Modifier.fillMaxWidth(), { swapInPlace() }, label = "scan bottom") { shown ->
                        when (shown) {
                            ScanBottom.PROGRESS -> rememberLast(importing)?.let { ScanProgress(it) }
                            ScanBottom.SHELF -> ScanShelfPicker(
                                destination = destination,
                                folderName = folderName.orEmpty(),
                                shelves = shelves,
                                onSelect = state::chooseShelf,
                                modifier = Modifier.padding(bottom = 12.dp),
                            )
                            ScanBottom.NOTHING -> {}
                        }
                    }
                }
            }
        }

        ScreenDock(if (!hasActions) DockSpec.None else DockSpec(listOf(DockItem(
            key = "scan:add", icon = frogIcon(R.drawable.ic_fr_check), label = scanPrimaryButtonLabel(state),
            tone = DockTone.SAVE, enabled = canAdd, busy = importing != null,
        ) {
            state.addSelected { added, failed ->
                onFinished(added, failed)
                if (failed == 0) onDismiss()
            }
        }), fade = false))

        val conflict by state.conflicts.current.collectAsStateWithLifecycle()
        conflict?.let { pending ->
            BookFileSheet(
                conflict = pending,
                onChoice = { choice, applyToRest -> state.answerConflict(choice, applyToRest) },
            )
        }
    }
}

private enum class ScanStage { LOOKING, LOST, EMPTY, COLLECTION, FILES }

private enum class ScanBottom { PROGRESS, SHELF, NOTHING }

@Composable
private fun ScanProgress(progress: ScanImportProgress) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = if (progress.packingCollection) {
                stringResource(R.string.scan_packing_collection)
            } else {
                stringResource(
                    R.string.scan_adding,
                    progress.done + 1,
                    progress.total,
                )
            },
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.6.sp,
            color = LocalFrogColors.current.ink2,
        )
        Spacer(Modifier.height(7.dp))
        val bar = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
        if (progress.packingCollection && progress.total <= 1) {
            LinearProgressIndicator(modifier = bar)
        } else {
            val done = animateFloatAsState(
                if (progress.total == 0) 0f else progress.done.toFloat() / progress.total,
                FrogMotion.fill(.002f), label = "importing",
            )
            LinearProgressIndicator(progress = { done.value }, modifier = bar)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun scanPrimaryButtonLabel(state: ScanFolderState): String {
    val selectedBooks = state.selectedCount
    if (state.collectionWillBeAdded) {
        val isVault = state.rootIsObsidianVault
        val updating = state.collectionExistingBookId != null
        return when {
            selectedBooks > 0 && isVault -> pluralStringResource(
                R.plurals.scan_add_vault_and_books,
                selectedBooks,
                selectedBooks,
            )

            selectedBooks > 0 -> pluralStringResource(
                R.plurals.scan_add_bundle_and_books,
                selectedBooks,
                selectedBooks,
            )

            isVault && updating -> stringResource(R.string.scan_update_vault)
            isVault -> stringResource(R.string.scan_add_vault)
            updating -> stringResource(R.string.scan_update_bundle)
            else -> stringResource(R.string.scan_add_bundle)
        }
    }
    return if (selectedBooks > 0) {
        pluralStringResource(R.plurals.scan_add_n, selectedBooks, selectedBooks)
    } else {
        stringResource(R.string.scan_add_none)
    }
}

@Composable
private fun ScanShelfPicker(
    destination: ImportShelfDestination?,
    folderName: String,
    shelves: List<Shelf>,
    onSelect: (ImportShelfDestination?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val haptics = LocalFrogHaptics.current
    fun pick(next: ImportShelfDestination?) {
        expanded = false
        if (next != destination) haptics.tick()
        onSelect(next)
    }
    val unnamedShelf = stringResource(R.string.shelf_unnamed)
    val label = when (destination) {
        null -> stringResource(R.string.scan_shelf_none)
        is ImportShelfDestination.New -> stringResource(R.string.scan_shelf_create)
        is ImportShelfDestination.Existing -> shelves.firstOrNull { it.id == destination.shelfId }
            ?.name?.ifBlank { unnamedShelf } ?: stringResource(R.string.scan_shelf_unavailable)
    }

    Column(modifier = modifier) {
        Box {
            val press = remember { MutableInteractionSource() }
            Surface(
                onClick = { expanded = true }, modifier = Modifier.fillMaxWidth().pressScale(press), interactionSource = press,
                shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.cardSurface,
            ) {
                Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.scan_shelf_target, label),
                        modifier = Modifier.weight(1f),
                        fontSize = 15.sp, lineHeight = 21.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(frogIcon(R.drawable.ic_fr_chevron_down), contentDescription = null, Modifier.size(18.dp).turnedWhen(expanded),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            FrogMenu(expanded, { expanded = false }) {
                FrogMenuItem(R.drawable.ic_fr_library, stringResource(R.string.scan_shelf_none), { pick(null) }, selected = destination == null)
                FrogMenuItem(R.drawable.ic_fr_folder_plus, stringResource(R.string.scan_shelf_create), {
                    pick(ImportShelfDestination.New((destination as? ImportShelfDestination.New)?.name ?: folderName))
                }, selected = destination is ImportShelfDestination.New)
                shelves.forEach { shelf ->
                    FrogMenuItem(R.drawable.ic_fr_folder, shelf.name.ifBlank { unnamedShelf }, { pick(ImportShelfDestination.Existing(shelf.id)) },
                        selected = (destination as? ImportShelfDestination.Existing)?.shelfId == shelf.id)
                }
            }
        }
        val naming = destination as? ImportShelfDestination.New
        Unfolding(naming != null, 8.dp) {
            FrogField(rememberLast(naming)?.name.orEmpty(), { if (naming != null) onSelect(ImportShelfDestination.New(it)) },
                stringResource(R.string.scan_shelf_name), stringResource(R.string.shelf_name_hint))
        }
        Unfolding(destination != null, 8.dp) {
            Text(
                text = stringResource(R.string.scan_shelf_duplicates),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun ScanEmpty(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    actionLabel: String?,
    onAction: () -> Unit,
) {
    val frog = LocalFrogColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 40.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(frog.chip),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = frog.ink2,
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = title,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
            if (actionLabel != null) {
                Spacer(Modifier.height(18.dp))
                MorphingButton(
                    onClick = onAction,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .height(44.dp)
                        .width(180.dp),
                ) {
                    Text(
                        text = actionLabel.uppercase(),
                        fontSize = 11.5.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}
