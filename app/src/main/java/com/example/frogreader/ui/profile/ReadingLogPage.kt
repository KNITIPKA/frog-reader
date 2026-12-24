package com.example.frogreader.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.ui.components.FrogButton
import com.example.frogreader.ui.components.ListReorder
import com.example.frogreader.ui.components.ReorderEffect
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.components.reorderBounds
import com.example.frogreader.ui.components.reorderRow
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.Resort
import java.io.File
import kotlinx.coroutines.launch

/**
 * The readings of one filter. It knows nothing of the other pages or of which one is in front, so a swipe
 * between them moves finished pages and rebuilds none.
 */
@Composable
internal fun ReadingLogPage(
    all: List<ReadingLogEntry>, filter: ReadingLogFilter, sort: ReadingLogSort,
    list: LazyListState, reorder: ListReorder, resort: Resort, enabled: Boolean,
    coverOf: (ReadingLogEntry) -> File?, activeProgress: Map<String, Float>, actions: ReadingLogActions,
    /** The second value asks about removing right away. */
    onMenu: (ReadingLogEntry, Boolean) -> Unit, onShowAll: () -> Unit,
) {
    val haptic = LocalFrogHaptics.current
    val scope = rememberCoroutineScope()
    val entries = remember(all, filter) { all.filter(filter::includes) }
    val keys = remember(entries) { entries.map { it.id } }
    val placeInAll = remember(all) { all.withIndex().associate { (index, entry) -> entry.id to index } }
    // Books of one remembered month or year change places only among themselves.
    val groups = remember(entries, sort) { entries.map { readingLogReorderGroup(it, sort) } }
    val currentActions by rememberUpdatedState(actions)

    fun peersOf(index: Int): IntRange? = when (val group = groups.getOrNull(index)) {
        null -> if (sort == ReadingLogSort.MANUAL) entries.indices else null
        else -> groups.indexOf(group)..groups.lastIndexOf(group)
    }

    fun release(cancel: Boolean) {
        val id = reorder.id ?: return
        val target = if (cancel) reorder.from else reorder.target
        val moved = target != reorder.from
        reorder.release(target)
        if (moved) readingLogMoveTarget(all, entries, sort, id, target)?.let {
            // The list would otherwise follow the row it holds on to.
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
            actions.move(id, it)
        }
        actions.endDrag(cancel)
        if (!cancel) haptic.drop()
        scope.launch { reorder.settle(id, target) }
    }

    fun step(entry: ReadingLogEntry, index: Int): Boolean =
        entries.getOrNull(index)?.let { placeInAll[it.id] }?.takeIf { readingLogCanMove(all, sort, entry.id, it) }
            ?.let { actions.accessibleMove(entry.id, it) } ?: false

    ReorderEffect(reorder, keys)
    DisposableEffect(reorder) { onDispose { if (reorder.id != null) { reorder.stop(); currentActions.endDrag(true) } } }
    BackHandler(reorder.id != null) { release(true) }

    val moving = rememberMoving(keys)
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = list, userScrollEnabled = enabled,
            modifier = Modifier.fillMaxSize().reorderBounds(reorder).then(resort.modifier),
            contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 98.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (entries.isEmpty()) item("empty", contentType = "empty") {
                ReadingLogEmpty(all.isEmpty(), enabled, actions.add, onShowAll, itemMotion(moving))
            }
            itemsIndexed(entries, key = { _, it -> it.id }, contentType = { _, _ -> "reading_log_entry" }) { index, entry ->
                val held = reorder.id == entry.id
                val landing = reorder.landingId == entry.id
                val peers = peersOf(index)
                val lift = animateFloatAsState(if (held) 1f else 0f, FrogMotion.quick(.004f), label = "Reading Log lift")
                val elevated by remember(held, landing) { derivedStateOf { held || landing || lift.value > 0f } }
                val shownAt = reorder.indexIfDropped(index)
                Box(itemMotion(placed = moving && !resort.running && !reorder.active).zIndex(if (elevated) 1f else 0f)
                    .reorderRow(reorder, entry.id, index)
                    .graphicsLayer {
                        scaleX = 1f + .012f * lift.value
                        scaleY = scaleX
                        shadowElevation = 8.dp.toPx() * lift.value
                        shape = RoundedCornerShape(20.dp)
                    }) {
                    ReadingLogCard(
                        entry, coverOf(entry), held, enabled,
                        reorderable = peers != null && peers.first < peers.last,
                        canMoveUp = peers != null && index > peers.first,
                        canMoveDown = peers != null && index < peers.last,
                        open = { actions.open(entry.id) },
                        more = { onMenu(entry, false) },
                        edit = { actions.edit(entry) },
                        delete = { onMenu(entry, true) },
                        up = { step(entry, index - 1) },
                        down = { step(entry, index + 1) },
                        start = { y ->
                            if (peers != null && actions.beginDrag(entry.id)) {
                                val taken = reorder.start(entry.id, index, reorder.inViewport(y),
                                    within = peers, edges = keys[peers.first] to keys[peers.last])
                                if (taken) haptic.lift() else actions.endDrag(true)
                            }
                        },
                        move = { if (reorder.id == entry.id) reorder.dragBy(it) },
                        stop = { cancel -> if (reorder.id == entry.id) release(cancel) },
                        progressPercent = readingLogProgressPercent(entry, activeProgress[entry.id]),
                        first = shownAt == 0, last = shownAt == entries.lastIndex,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReadingLogEmpty(
    nothingAtAll: Boolean, enabled: Boolean, onAdd: () -> Unit, onShowAll: () -> Unit, modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(24.dp, 40.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(frogIcon(R.drawable.ic_fr_book_open), null, Modifier.size(44.dp), tint = colors.primary)
        Text(stringResource(if (nothingAtAll) R.string.reading_log_empty else R.string.reading_log_filter_empty),
            textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(stringResource(if (nothingAtAll) R.string.reading_log_empty_hint else R.string.reading_log_filter_empty_hint),
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        if (nothingAtAll) FrogButton(onClick = onAdd, enabled = enabled) { Text(stringResource(R.string.reading_log_add)) }
        else TextButton(onClick = onShowAll, enabled = enabled) { Text(stringResource(R.string.reading_log_show_all)) }
    }
}
