package com.example.frogreader.ui.profile

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.ReadingQueueEntry
import com.example.frogreader.ui.components.SheetClose
import com.example.frogreader.ui.components.SheetHeading
import com.example.frogreader.ui.components.SheetPrimary
import com.example.frogreader.ui.components.SheetRow
import com.example.frogreader.ui.components.SheetTone
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.library.BookCover
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.sheetControl
import java.io.File
import kotlinx.coroutines.flow.first

internal val ColorScheme.queueInset: Color
    get() = if (surface.luminance() > .5f) surfaceContainerHigh else surfaceContainerHighest

@Composable
internal fun QueueCover(book: Book?, file: File?, width: Dp) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.width(width).aspectRatio(2f / 3f).clip(RoundedCornerShape(width / 6))
        .background(colors.queueInset), contentAlignment = Alignment.Center) {
        if (book != null && (book.fileName != null || file != null)) {
            BookCover(book, file, titleSize = 9.sp, padding = 4.dp, mini = true)
        } else {
            Icon(frogIcon(R.drawable.ic_fr_book), null, Modifier.size(width * .48f), tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun QueueNote(text: String, full: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.height(IntrinsicSize.Min)) {
        Box(Modifier.width(2.dp).fillMaxHeight().background(colors.primary.copy(alpha = if (full) 1f else .65f)))
        Text(text, Modifier.padding(start = if (full) 12.dp else 8.dp),
            fontSize = if (full) 14.sp else 13.5.sp, lineHeight = if (full) 20.sp else 18.5.sp,
            letterSpacing = 0.sp, fontWeight = FontWeight(450),
            color = if (full) colors.onSurface else lerp(colors.onSurface, colors.onSurfaceVariant, .28f),
            // Older backups can contain much longer notes than the current 100-character limit.
            maxLines = if (full || text.length <= ReadingQueueEntry.NOTE_LIMIT) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun QueueBookSheet(
    entry: ReadingQueueEntry, index: Int, entries: List<ReadingQueueEntry>, coverOf: (Book) -> File?,
    choosingPosition: Boolean, close: () -> Unit, back: () -> Unit, positions: () -> Unit,
    edit: () -> Unit, read: () -> Unit, delete: () -> Unit, move: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val book = entry.attachment
    val format = book?.takeIf { it.fileName != null }?.format?.name
    val rank = stringResource(R.string.rq_index, index + 1, entries.size)
    var measured by remember(entry.id) { mutableIntStateOf(0) }
    val height = if (measured > 0) with(LocalDensity.current) { measured.toDp() } else 360.dp
    val step = FrogMotion.rememberStep()
    AnimatedContent(targetState = choosingPosition, label = "queue position",
        transitionSpec = { step(targetState) }) { showingPositions ->
        if (showingPositions) {
            QueuePositions(entries, index, rank, back, close, move, Modifier.height(height))
        } else {
            Column(Modifier.fillMaxWidth().onSizeChanged { measured = it.height }.verticalScroll(rememberScrollState())) {
                SheetHeading(entry.title, entry.author, format ?: stringResource(R.string.rq_no_file), close) {
                    QueueCover(book, book?.let(coverOf), 48.dp)
                }
                Spacer(Modifier.height(14.dp))
                if (entry.note.isNotBlank()) {
                    QueueNote(entry.note.trim(), full = true)
                    Spacer(Modifier.height(16.dp))
                }
                SheetPrimary(stringResource(if (format != null) R.string.reading_queue_start else R.string.fr_attach), null, read)
                Spacer(Modifier.height(3.dp))
                if (entries.size > 1) {
                    SheetRow(R.drawable.ic_fr_list_ordered, stringResource(R.string.rq_position), positions,
                        value = if (index == 0) stringResource(R.string.fr_next) else rank)
                    Spacer(Modifier.height(3.dp))
                }
                SheetRow(R.drawable.ic_fr_pencil, stringResource(R.string.rq_edit_note), edit, last = true)
                Spacer(Modifier.height(10.dp))
                SheetRow(R.drawable.ic_fr_list_minus, stringResource(R.string.fr_from_queue), delete,
                    first = true, last = true, tone = SheetTone.DANGER, trailing = null)
            }
        }
    }
}

@Composable
private fun QueuePositions(entries: List<ReadingQueueEntry>, index: Int, rank: String,
    back: () -> Unit, close: () -> Unit, move: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val others = remember(entries, index) { entries.filterIndexed { i, _ -> i != index } }
    val state = rememberLazyListState()
    LaunchedEffect(index, others) {
        val viewport = snapshotFlow { state.layoutInfo.viewportSize.height }.first { it > 0 }
        if (index > 0) {
            val rowHeight = state.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
            state.scrollToItem(index - 1, -((viewport - rowHeight) / 2).coerceAtLeast(0))
        }
    }
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = back) { Icon(frogIcon(R.drawable.ic_fr_arrow_left),
                stringResource(R.string.reader_back), Modifier.size(21.dp)) }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.rq_position), fontSize = 18.5.sp, lineHeight = 23.sp, letterSpacing = (-.35).sp, fontWeight = FontWeight.Bold)
                Row(Modifier.padding(top = 2.dp)) {
                    Text(entries[index].title, Modifier.weight(1f, fill = false), fontSize = 14.sp,
                        lineHeight = 19.sp, letterSpacing = 0.sp, color = colors.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(" · $rank", fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = 0.sp, color = colors.onSurfaceVariant)
                }
            }
            SheetClose(close)
        }
        Spacer(Modifier.height(14.dp))
        PositionOption(0, stringResource(R.string.fr_next), index == 0, move)
        Spacer(Modifier.height(6.dp))
        LazyColumn(state = state, modifier = Modifier.weight(1f).fillMaxWidth().drawWithContent {
            drawContent()
            val info = state.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull() ?: return@drawWithContent
            val total = first.size * info.totalItemsCount.toFloat()
            if (total > size.height && size.height > 0f) {
                val thumb = (size.height * size.height / total).coerceAtLeast(18.dp.toPx()).coerceAtMost(size.height)
                val fraction = ((first.index * first.size - first.offset) / (total - size.height)).coerceIn(0f, 1f)
                drawRoundRect(colors.onSurfaceVariant.copy(alpha = .42f),
                    Offset(size.width - 3.dp.toPx(), fraction * (size.height - thumb)),
                    Size(3.dp.toPx(), thumb), CornerRadius(2.dp.toPx()))
            }
        }) {
            itemsIndexed(others, key = { _, other -> other.id }) { i, other ->
                PositionOption(i + 1, stringResource(R.string.rq_after, other.title), index == i + 1, move)
            }
        }
    }
}

@Composable
private fun PositionOption(target: Int, label: String, current: Boolean, move: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val background = when {
        current -> colors.highlightSurface
        target == 0 -> colors.sheetControl
        else -> Color.Transparent
    }
    val ink = when {
        current -> colors.onHighlightSurface
        target == 0 -> colors.primary
        else -> colors.onSurface
    }
    val press = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().pressScale(press).heightIn(min = 52.dp).clip(RoundedCornerShape(if (target == 0) 16.dp else 14.dp))
        .background(background).selectable(current, press, LocalIndication.current, role = Role.RadioButton) { move(target) }
        .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text((target + 1).toString(), Modifier.widthIn(min = 24.dp), textAlign = TextAlign.Center,
            fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ink)
        Text(label, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = ink)
        if (current) Icon(frogIcon(R.drawable.ic_fr_check), null, Modifier.size(20.dp), tint = colors.primary)
    }
}
