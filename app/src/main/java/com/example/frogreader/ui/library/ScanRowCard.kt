package com.example.frogreader.ui.library

import kotlinx.coroutines.launch
import com.example.frogreader.ui.motion.FrogMotion
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import com.example.frogreader.ui.components.sheetRowShape
import com.example.frogreader.ui.motion.Swap
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.turnedWhen
import coil3.compose.AsyncImage
import com.example.frogreader.R
import com.example.frogreader.data.DuplicateMatch
import com.example.frogreader.data.model.MarkdownBundleOrigin
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.cardSurface

/** What the list below holds, and one touch for everything in it that is new. */
@Composable
internal fun ScanHeading(text: String, state: ScanFolderState, modifier: Modifier = Modifier) {
    val haptics = LocalFrogHaptics.current
    val all = state.allNewSelected
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        TextButton({
            haptics.tick()
            state.setAllSelected(!all)
        }, enabled = state.canSelectAll, contentPadding = PaddingValues(start = 8.dp, end = 3.dp)) {
            Swap(all) { Text(stringResource(if (it) R.string.scan_clear_all else R.string.scan_select_all)) }
        }
    }
}

/** The found books as a list shows them. */
@Stable
internal class ScanRows(val state: ScanFolderState, val fresh: List<ScanRow>, val known: List<ScanRow>, val open: Boolean, val onOpen: () -> Unit)

@Composable
internal fun rememberScanRows(state: ScanFolderState, list: LazyListState): ScanRows {
    val scope = rememberCoroutineScope()
    var open by rememberSaveable { mutableStateOf(false) }
    // A search looks through the folded part as well.
    return ScanRows(state, state.newRows, state.knownRows, open || state.query.isNotBlank()) {
        open = !open
        // At the end of a long list it would unfold below the edge, and seem to do nothing.
        if (open) scope.launch {
            withFrameNanos {}
            val layout = list.layoutInfo
            val heading = layout.visibleItemsInfo.firstOrNull { it.key == KnownHeading } ?: return@launch
            val room = layout.viewportEndOffset - heading.offset - heading.size
            val wanted = (layout.viewportEndOffset - layout.viewportStartOffset) / 2
            if (room < wanted) list.animateScrollBy((wanted - room).toFloat(), FrogMotion.move(.5f))
        }
    }
}

internal fun LazyListScope.scanRows(rows: ScanRows) {
    connected(rows.state, rows.fresh)
    if (rows.known.isEmpty()) return
    item(key = KnownHeading, contentType = KnownHeading) {
        KnownBooksHeading(rows.known.size, rows.open, rows.onOpen, moving().padding(top = if (rows.fresh.isEmpty()) 0.dp else 11.dp))
    }
    if (rows.open) connected(rows.state, rows.known)
}

private fun LazyListScope.connected(state: ScanFolderState, rows: List<ScanRow>) =
    itemsIndexed(rows, key = { _, row -> row.id }, contentType = { _, _ -> "row" }) { index, row ->
        val haptics = LocalFrogHaptics.current
        ScanRowCard(
            row, first = index == 0, last = index == rows.lastIndex,
            onToggle = {
                haptics.tick()
                state.toggleSelected(row.id)
            },
            onRetry = { state.retry(row.id) },
            modifier = moving(),
        )
    }

/** Folded, so that a folder scanned every week shows only what is new in it. */
@Composable
private fun KnownBooksHeading(count: Int, open: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val press = remember { MutableInteractionSource() }
    Row(
        modifier.fillMaxWidth().pressScale(press, 2.dp).clip(RoundedCornerShape(14.dp))
            .clickable(press, LocalIndication.current, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(start = 3.dp, end = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.scan_known_section, count), Modifier.weight(1f), fontSize = 15.sp, lineHeight = 19.sp,
            letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurfaceVariant)
        Icon(frogIcon(R.drawable.ic_fr_chevron_down), null, Modifier.size(18.dp).turnedWhen(open), tint = scheme.onSurfaceVariant)
    }
}

private const val KnownHeading = "known"

/** One found book, archive or vault, in a connected list. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ScanRowCard(
    row: ScanRow,
    first: Boolean,
    last: Boolean,
    onToggle: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val press = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    val vault = row.kind != ScanRowKind.BOOK
    Row(
        modifier.fillMaxWidth().pressScale(press, 2.dp).clip(sheetRowShape(first, last)).background(scheme.cardSurface)
            .clickable(press, LocalIndication.current, enabled = row.selectable, onClick = onToggle)
            .padding(start = 11.dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Box(Modifier.size(38.dp, 56.dp).clip(RoundedCornerShape(7.dp)).background(scheme.surfaceContainerHighest), Alignment.Center) {
            if (vault) VaultCover(
                MarkdownBundleSummary(row.noteCount, row.attachmentCount).takeIf { row.kind == ScanRowKind.OBSIDIAN_VAULT },
                if (row.kind == ScanRowKind.OBSIDIAN_VAULT) MarkdownBundleOrigin.VAULT else MarkdownBundleOrigin.MDZIP,
            ) else Swap(row.cover) { cover ->
                if (cover != null) AsyncImage(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(frogIcon(R.drawable.ic_fr_book_open), null, Modifier.size(20.dp), tint = scheme.onSurfaceVariant)
            }
        }

        // The file name first, then what was read inside the file.
        AnimatedContent(row, Modifier.weight(1f), { swapInPlace() }, contentKey = { Triple(it.title, it.author, it.state) },
            label = "found book") { shown ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(shown.title, fontSize = 15.sp, lineHeight = 19.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold,
                    color = if (shown.state == ScanRowState.FAILED) scheme.onSurfaceVariant else scheme.onSurface,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    if (shown.kind == ScanRowKind.OBSIDIAN_VAULT) markdownBundleSummaryLabel(shown.noteCount, shown.attachmentCount)
                    else shown.author ?: stringResource(R.string.import_author_unknown),
                    fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.sp, color = scheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(scanMetaLine(shown), fontSize = 12.5.sp, lineHeight = 16.sp, letterSpacing = 0.sp, color = when (shown.state) {
                    ScanRowState.IN_LIBRARY -> scheme.primary
                    ScanRowState.FAILED -> scheme.error
                    else -> scheme.onSurfaceVariant
                }, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }

        Box(Modifier.size(40.dp), Alignment.Center) {
            Swap(row.state.takeIf { it == ScanRowState.PENDING || it == ScanRowState.FAILED }) { waiting ->
                when (waiting) {
                    ScanRowState.PENDING -> LoadingIndicator(Modifier.size(20.dp))
                    ScanRowState.FAILED -> IconButton(onRetry) {
                        Icon(frogIcon(R.drawable.ic_fr_refresh_cw), stringResource(R.string.scan_retry), Modifier.size(20.dp), tint = scheme.onSurfaceVariant)
                    }
                    else -> SelectionCheck(selected = row.selected)
                }
            }
        }
    }
}

/** "EPUB · 2.5 MB · Already added". */
@Composable
private fun scanMetaLine(row: ScanRow): String {
    val size = formatFileSize(row.sizeBytes)
    val formatLabel = when (row.kind) {
        ScanRowKind.OBSIDIAN_VAULT -> stringResource(R.string.markdown_vault_format_label)
        ScanRowKind.MARKDOWN_ZIP -> stringResource(R.string.markdown_mdzip_format_label)
        ScanRowKind.BOOK -> row.format.name
    }
    val status = when (row.state) {
        ScanRowState.IN_LIBRARY -> stringResource(
            if (row.kind == ScanRowKind.OBSIDIAN_VAULT) {
                R.string.scan_collection_already_added
            } else if (row.match == DuplicateMatch.SAME_FILE) {
                R.string.scan_state_in_library
            } else {
                R.string.scan_state_similar
            },
        )

        ScanRowState.FAILED -> stringResource(R.string.scan_state_failed)
        ScanRowState.PENDING -> stringResource(R.string.scan_state_reading)
        ScanRowState.READY -> null
    }
    return listOfNotNull("$formatLabel · $size", status).joinToString(" · ")
}
