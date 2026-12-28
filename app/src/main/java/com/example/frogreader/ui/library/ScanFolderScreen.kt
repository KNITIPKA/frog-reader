package com.example.frogreader.ui.library

import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.FolderScanner
import com.example.frogreader.data.ImportShelfDestination
import com.example.frogreader.ui.components.FrogButton
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.dock.DockItem
import com.example.frogreader.ui.dock.DockSpec
import com.example.frogreader.ui.dock.DockTone
import com.example.frogreader.ui.dock.ScreenDock
import com.example.frogreader.ui.dock.dockClearance
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.pluralText
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.theme.texturedBackground

/**
 * What was found in the folder the user picked, and which of it to add. New books are on top; the ones the
 * library has are folded away at the bottom. Adding closes the page at once: the import queue does the rest.
 */
@Composable
fun ScanFolderScreen(
    treeUri: Uri,
    onDismiss: () -> Unit,
    onPickAnotherFolder: () -> Unit,
    onAdded: () -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val haptics = LocalFrogHaptics.current
    val app = context.applicationContext as FrogReaderApp
    val scheme = MaterialTheme.colorScheme

    val holder = viewModel<ScanFolderHolder>()
    val state = remember(treeUri) { holder.stateFor(treeUri, context, app.bookRepository) }
    DisposableEffect(holder) {
        onDispose { if (activity?.isChangingConfigurations != true) holder.close() }
    }
    // A folder that is gone must not be offered again.
    LaunchedEffect(state.accessLost) { if (state.accessLost) app.scanFolder.forget(treeUri) }

    val folderName = remember(treeUri) { FolderScanner.folderName(treeUri) } ?: stringResource(R.string.scan_folder_fallback)
    val shelves by app.bookRepository.shelves.collectAsStateWithLifecycle()
    val destination = state.shelfDestination
    val showShelfPicker = !state.isCollectionModeActive || state.selectedCount > 0
    val shelfReady = !showShelfPicker || state.shelfNameValid &&
        (destination !is ImportShelfDestination.Existing || shelves.any { it.id == destination.shelfId })
    val hasActions = state.hasAnyContent && !state.accessLost

    Box(Modifier.fillMaxSize()) {
        PickerPage(
            title = folderName,
            subtitle = scanSubtitle(state),
            query = state.query,
            onQueryChange = { state.query = it },
            searchHint = stringResource(R.string.scan_search_placeholder),
            onClose = onDismiss,
            searchable = hasActions && if (state.isCollectionModeActive) state.offeredCount >= 3 else state.offeredCount > 0,
        ) {
            Box(Modifier.weight(1f)) {
                val stage = when {
                    state.accessLost -> ScanStage.LOST
                    !state.hasAnyContent -> if (state.scanning) ScanStage.LOOKING else ScanStage.EMPTY
                    state.isCollectionModeActive -> ScanStage.COLLECTION
                    else -> ScanStage.FILES
                }
                AnimatedContent(stage, Modifier.fillMaxSize(), { FrogMotion.swap() }, label = "scan") { shown ->
                    when (shown) {
                        ScanStage.LOST -> ScanEmpty(
                            icon = frogIcon(R.drawable.ic_fr_folder_x),
                            title = stringResource(R.string.scan_access_lost),
                            subtitle = stringResource(R.string.scan_access_lost_hint),
                            actionLabel = stringResource(R.string.scan_pick_again),
                            onAction = onPickAnotherFolder,
                        )
                        ScanStage.LOOKING -> ScanLooking()
                        ScanStage.EMPTY -> ScanEmpty(
                            icon = frogIcon(R.drawable.ic_fr_folder_x),
                            title = stringResource(R.string.scan_empty),
                            subtitle = stringResource(R.string.scan_empty_hint),
                            actionLabel = stringResource(R.string.scan_pick_again),
                            onAction = onPickAnotherFolder,
                        )
                        ScanStage.COLLECTION -> {
                            val list = rememberLazyListState()
                            ReadWhatIsSeenFirst(state, list)
                            ScanCollectionBody(state, folderName, list)
                        }
                        ScanStage.FILES -> ScanFiles(state)
                    }
                }
            }

            AnimatedVisibility(hasActions, enter = FrogMotion.unfold(Alignment.Bottom), exit = FrogMotion.fold(Alignment.Bottom)) {
                Column(
                    Modifier.fillMaxWidth().texturedBackground(scheme.surface)
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = dockClearance()),
                ) {
                    Unfolding(showShelfPicker) {
                        ScanShelfPicker(destination, folderName, shelves, state::chooseShelf, Modifier.padding(bottom = 12.dp))
                    }
                }
            }
        }

        ScreenDock(if (!hasActions) DockSpec.None else DockSpec(listOf(DockItem(
            key = "scan:add", icon = frogIcon(R.drawable.ic_fr_check), label = scanPrimaryButtonLabel(state),
            tone = DockTone.SAVE, enabled = state.totalSelectedToImport > 0 && shelfReady,
        ) {
            val chosen = state.chosen()
            if (chosen.isNotEmpty()) {
                haptics.confirm()
                app.importQueue.add(chosen, destination.takeIf { showShelfPicker })
                onAdded()
            }
        }), fade = false))
    }
}

private enum class ScanStage { LOOKING, LOST, EMPTY, COLLECTION, FILES }

/** "Looking… 12 found", then what the folder turned out to hold. */
@Composable
private fun scanSubtitle(state: ScanFolderState): String {
    val summary = state.rootSummary
    val count = state.rows.size
    return when {
        state.accessLost -> ""
        state.scanning -> pluralText(R.plurals.scan_looking, count, count)
        state.isCollectionModeActive && summary != null -> {
            val files = if (state.includePdfsInCollection) summary.totalAttachmentCount else summary.otherAttachmentCount
            stringResource(markdownOriginFormatLabelRes(state.rootCollectionOrigin)) + " · " +
                markdownBundleSummaryLabel(summary.noteCount, files)
        }
        else -> pluralText(R.plurals.scan_found, count, count, state.alreadyInLibraryCount)
    }
}

/** Titles and covers come first for the rows on the screen, wherever the list has been scrolled to. */
@Composable
private fun ReadWhatIsSeenFirst(state: ScanFolderState, list: LazyListState) = LaunchedEffect(state, list) {
    snapshotFlow { list.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String } }.collect(state::lookingAt)
}

@Composable
private fun ScanFiles(state: ScanFolderState) {
    val haptics = LocalFrogHaptics.current
    Column(Modifier.fillMaxSize()) {
        Unfolding(state.canOfferCollectionMode) {
            ScanImportModeSelector(
                isVault = state.rootIsObsidianVault,
                selectedMode = state.importMode,
                onSelect = {
                    if (it != state.importMode) haptics.tick()
                    state.chooseImportMode(it)
                },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        val selected = state.selectedCount
        ScanHeading(
            text = if (selected > 0) pluralText(R.plurals.scan_selected_count, selected, selected)
                else stringResource(R.string.scan_section_found),
            state = state,
            modifier = Modifier.padding(start = 19.dp, end = 16.dp, bottom = 2.dp),
        )
        val nothing = state.newRows.isEmpty() && state.knownRows.isEmpty()
        Swap(nothing, Modifier.fillMaxSize()) { empty ->
            if (empty) ScanEmpty(
                icon = frogIcon(R.drawable.ic_fr_search),
                title = stringResource(R.string.scan_empty_search),
                subtitle = null, actionLabel = null, onAction = {},
            ) else {
                val list = rememberLazyListState()
                ReadWhatIsSeenFirst(state, list)
                val rows = rememberScanRows(state, list)
                LazyColumn(
                    Modifier.fillMaxSize(), list,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) { scanRows(rows) }
            }
        }
    }
}

@Composable
private fun scanPrimaryButtonLabel(state: ScanFolderState): String {
    val selectedBooks = state.selectedCount
    if (state.collectionWillBeAdded) {
        val isVault = state.rootIsObsidianVault
        val updating = state.collectionExistingBookId != null
        return when {
            selectedBooks > 0 && isVault -> pluralText(
                R.plurals.scan_add_vault_and_books,
                selectedBooks,
                selectedBooks,
            )

            selectedBooks > 0 -> pluralText(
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
        pluralText(R.plurals.scan_add_n, selectedBooks, selectedBooks)
    } else {
        stringResource(R.string.scan_add_none)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ScanLooking() = Box(Modifier.fillMaxSize(), Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        LoadingIndicator(Modifier.size(48.dp))
        Spacer(Modifier.height(14.dp))
        Text(stringResource(R.string.scan_title), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ScanEmpty(icon: ImageVector, title: String, subtitle: String?, actionLabel: String?, onAction: () -> Unit) {
    val frog = LocalFrogColors.current
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        Column(Modifier.padding(horizontal = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(72.dp).clip(RoundedCornerShape(24.dp)).background(frog.chip), Alignment.Center) {
                Icon(icon, null, Modifier.size(32.dp), tint = frog.ink2)
            }
            Spacer(Modifier.height(16.dp))
            Text(title, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface, textAlign = TextAlign.Center)
            if (subtitle != null) {
                Spacer(Modifier.height(6.dp))
                Text(subtitle, fontSize = 13.sp, lineHeight = 18.sp, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            if (actionLabel != null) {
                Spacer(Modifier.height(18.dp))
                FrogButton(onAction) { Text(actionLabel) }
            }
        }
    }
}
