package com.example.frogreader.ui.profile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.ReadingQueueEntry
import com.example.frogreader.ui.components.ListReorder
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.components.reorderRow
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.theme.dockSurface
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop

internal const val QUEUE_LATER_KEY = "reading_queue_later"

/** The "Later" label is a list item of its own after the first book. */
internal fun queueListIndex(book: Int): Int = if (book == 0) 0 else book + 1

/**
 * One book of the queue: swipe actions, the card, and its part in a reorder.
 *
 * The list always sees the height of the settled card, even while the visible card is still
 * growing or shrinking. That keeps every slot below it still during the change.
 */
@Composable
internal fun ReadingQueueItem(
    entry: ReadingQueueEntry, index: Int, count: Int, nextTitle: String?, reorder: ListReorder,
    enabled: Boolean, busy: Boolean, coverOf: (Book) -> File?,
    onMenu: () -> Unit, onFile: () -> Unit, onAskForFile: () -> Unit, onRead: () -> Unit, onDelete: () -> Unit,
    onMove: (Int) -> Boolean, onDragStart: (Float) -> Unit, onDragEnd: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val held = reorder.id == entry.id
    val landing = reorder.landingId == entry.id
    val dragging = reorder.id != null
    val large = when {
        held -> index == 0 && !reorder.compact
        landing -> reorder.target == 0
        else -> index == 0
    }
    val size = animateFloatAsState(if (large) 1f else 0f, FrogMotion.move(.002f), label = "queue card size")
    val lift = animateFloatAsState(if (held) 1f else 0f, FrogMotion.quick(.004f), label = "queue card lift")
    // The first card answers "you will be replaced" when another book is held over it.
    val yielding = animateFloatAsState(if (dragging && index == 0 && !held && reorder.target == 0) 1f else 0f, FrogMotion.fade(.004f), label = "queue yield")
    val metrics = remember { QueueCardMetrics() }
    val resizing by remember { derivedStateOf { size.value > 0f && size.value < 1f } }

    if (held) SideEffect { reorder.rowStep = metrics.row + with(density) { 3.dp.toPx() } }

    Layout(
        modifier = modifier.zIndex(if (held || landing) 1f else if (resizing) .5f else 0f),
        contents = listOf(
            { if (held && index == 0) FirstPlaceSlot(reorder.target == 0, nextTitle) },
            {
                // Keep the grip under the finger: it sits higher in the large card than in a row.
                val grip = with(density) { 17.dp.toPx() }
                Box(Modifier.reorderRow(reorder, entry.id, index) { if (held && index == 0) -grip * (1f - size.value) else 0f }.graphicsLayer {
                    val scale = 1f + .014f * lift.value - .012f * yielding.value
                    scaleX = scale
                    scaleY = scale
                }) {
                    SwipeableQueueCard(entry, enabled, busy, onRead, onAskForFile, onDelete) {
                        ReadingQueueCard(
                            entry, index, count, reorder.indexIfDropped(index),
                            held, enabled, metrics, { size.value }, { lift.value }, { yielding.value }, coverOf,
                            onMenu, onFile, onRead, onDelete, onMove,
                            onDragStart = { rootY -> onDragStart(reorder.inViewport(rootY)) },
                            onDrag = { if (reorder.id == entry.id) reorder.dragBy(it) },
                            onDragEnd = onDragEnd,
                        )
                    }
                }
            },
        ),
    ) { (slotContent, cardContent), constraints ->
        val card = cardContent.first().measure(constraints)
        val height = (if (index == 0) metrics.hero else metrics.row).takeIf { it > 0 } ?: card.height
        val slot = slotContent.firstOrNull()?.measure(Constraints.fixed(card.width, height))
        layout(card.width, height) {
            slot?.place(0, 0)
            card.place(0, 0)
        }
    }
}

/** The empty first place while its book is being carried. */
@Composable
private fun FirstPlaceSlot(keepsFirst: Boolean, nextTitle: String?) {
    val colors = MaterialTheme.colorScheme
    val near = animateFloatAsState(if (keepsFirst) 1f else 0f, FrogMotion.fade(.004f), label = "queue first place")
    Column(
        Modifier.fillMaxSize().drawBehind {
            val radius = CornerRadius(24.dp.toPx())
            val line = 1.5.dp.toPx()
            drawRoundRect(lerp(colors.dockSurface, colors.primary, .08f * near.value), cornerRadius = radius, alpha = .55f + .45f * near.value)
            drawRoundRect(lerp(colors.outlineVariant, colors.primary, near.value), Offset(line / 2, line / 2),
                Size(size.width - line, size.height - line), radius,
                Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))))
        }.padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(38.dp).background(lerp(colors.dockSurface, colors.primary, .16f), RoundedCornerShape(13.dp)), Alignment.Center) {
            Icon(frogIcon(R.drawable.ic_fr_bookmark_check), null, Modifier.size(19.dp), tint = colors.primary)
        }
        Text(stringResource(R.string.reading_queue_first), fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = .8.sp,
            fontWeight = FontWeight.Bold, color = colors.primary)
        Swapping(if (keepsFirst || nextTitle == null) stringResource(R.string.reading_queue_keep_first)
            else stringResource(R.string.reading_queue_moves_here, nextTitle), alignment = Alignment.Center) { text ->
            Text(text, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium,
                color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SwipeableQueueCard(
    entry: ReadingQueueEntry, enabled: Boolean, busy: Boolean,
    onRead: () -> Unit, onAskForFile: () -> Unit, onDelete: () -> Unit, card: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val hasFile = entry.attachment?.fileName != null
    val swipe = remember(entry.id) { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, positionalThreshold = { it * .4f }) }
    var handled by remember(swipe) { mutableStateOf(false) }
    val haptics = LocalFrogHaptics.current
    var touched by remember(swipe) { mutableStateOf(false) }
    LaunchedEffect(swipe) {
        // Only the finger is answered: the card's own way back crosses the same line.
        snapshotFlow { swipe.targetValue != SwipeToDismissBoxValue.Settled }.drop(1).collect { passed ->
            if (touched) haptics.threshold(passed)
        }
    }
    LaunchedEffect(busy, swipe.settledValue) {
        // A file prompt or a failed action leaves the row in place. Let the action start its save first.
        if (swipe.settledValue == SwipeToDismissBoxValue.Settled) handled = false
        else if (!busy) {
            delay(150)
            swipe.reset()
        }
    }
    SwipeToDismissBox(
        state = swipe, modifier = Modifier.watchTouch { touched = it }, gesturesEnabled = enabled,
        onDismiss = { direction ->
            // Material may call this again when its callback changes during a save.
            if (!handled && direction != SwipeToDismissBoxValue.Settled) {
                handled = true
                when {
                    direction == SwipeToDismissBoxValue.EndToStart -> onDelete()
                    hasFile -> onRead()
                    else -> onAskForFile()
                }
            }
        },
        backgroundContent = {
            val reading = swipe.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            val ink = if (reading) colors.onPrimaryContainer else colors.onErrorContainer
            Row(Modifier.fillMaxSize().graphicsLayer {
                val offset = try { swipe.requireOffset() } catch (_: IllegalStateException) { 0f }
                alpha = if (abs(offset) > .5f) 1f else 0f
            }.clip(RoundedCornerShape(24.dp)).background(if (reading) colors.primaryContainer else colors.errorContainer)
                .padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, if (reading) Alignment.Start else Alignment.End)) {
                Icon(frogIcon(if (!reading) R.drawable.ic_fr_trash_2 else if (hasFile) R.drawable.ic_fr_book_open
                    else R.drawable.ic_fr_paperclip), null, Modifier.size(20.dp), tint = ink)
                Text(stringResource(if (!reading) R.string.reading_queue_remove else if (hasFile) R.string.reading_queue_start
                    else R.string.reading_queue_add_file), color = ink, style = MaterialTheme.typography.labelLarge)
            }
        },
    ) { card() }
}

@Composable
internal fun LaterLabel(modifier: Modifier = Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.fr_later), Modifier.weight(1f), letterSpacing = 1.sp,
            fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, color = muted)
        Icon(frogIcon(R.drawable.ic_fr_grip_vertical), null, Modifier.size(15.dp), tint = muted)
        Text(stringResource(R.string.fr_drag), Modifier.padding(start = 3.dp), fontSize = 12.sp, letterSpacing = 0.sp,
            fontWeight = FontWeight.Medium, color = muted)
    }
}
