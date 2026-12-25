package com.example.frogreader.ui.profile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.ReadingQueueEntry
import com.example.frogreader.ui.components.FrogButton
import com.example.frogreader.ui.components.OnePhrase
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.library.CoverAccent
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.dockSurface
import com.example.frogreader.ui.theme.librarySurface
import java.io.File
import kotlin.math.roundToInt

private val COLLAPSE_WHITESPACE = Regex("\\s+")

/** Heights of both looks of a card, written while it is measured, and where its cover sits in each. */
internal class QueueCardMetrics {
    var row = 0
    var hero = 0
    var card: LayoutCoordinates? = null
    var rowCover: Rect? = null
    var heroCover: Rect? = null

    /** The cover's place at [size], 0 for a row and 1 for the large card. */
    fun cover(size: Float): Rect? {
        val from = rowCover ?: return heroCover
        val to = heroCover ?: return from
        return androidx.compose.ui.geometry.lerp(from, to, size)
    }
}

/**
 * A book in the queue as a compact row, as the large "Up next" card, or anywhere between.
 *
 * [size] runs from 0 (row) to 1 (large). In between both looks are laid out, the frame takes the
 * height between them, the cover travels as one object and the texts cross-fade around it.
 */
@Composable
internal fun ReadingQueueCard(
    entry: ReadingQueueEntry, index: Int, count: Int, shownIndex: Int, held: Boolean, enabled: Boolean,
    metrics: QueueCardMetrics, size: () -> Float, lift: () -> Float, yielding: () -> Float, coverOf: (Book) -> File?,
    onMenu: () -> Unit, onFile: () -> Unit, onRead: () -> Unit, onDelete: () -> Unit, onMove: (Int) -> Boolean,
    onDragStart: (Float) -> Unit, onDrag: (Float) -> Unit, onDragEnd: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val hasFile = entry.attachment?.fileName != null
    val readAction = stringResource(if (hasFile) R.string.reading_queue_start else R.string.reading_queue_add_file)
    val position = stringResource(R.string.reading_queue_position, index + 1, count)
    val up = stringResource(R.string.reading_queue_move_up)
    val down = stringResource(R.string.reading_queue_move_down)
    val remove = stringResource(R.string.reading_queue_remove)
    val book = entry.attachment
    val cover = book?.let(coverOf)
    // Whitespace cannot turn a short note into a very tall card. The saved text stays untouched.
    val note = remember(entry.note) { entry.note.replace(COLLAPSE_WHITESPACE, " ").trim() }
    val format = if (hasFile) requireNotNull(book).format.name else stringResource(R.string.fr_no_file)
    // The second book is next in line for the large card: have its tint ready before it grows.
    val accent by produceState<Color?>(null, cover, index <= 1 || shownIndex == 0) {
        if (cover != null && (index <= 1 || shownIndex == 0)) value = CoverAccent.of(cover)
    }
    val tint = accent ?: colors.primary
    val showHero by remember(index) { derivedStateOf { index == 0 || size() > 0f } }
    val showRow by remember(index, held) { derivedStateOf { index != 0 || held || size() < 1f } }
    // A lifted card and a card between two sizes is a separate object: all its corners are round.
    val top = animateFloatAsState(if (held) 18f else if (index <= 1) 24f else 6f, FrogMotion.quick(.1f), label = "queue corner top")
    val bottom = animateFloatAsState(if (held) 18f else if (index == 0 || index == count - 1) 24f else 6f, FrogMotion.quick(.1f), label = "queue corner bottom")
    val press = remember { MutableInteractionSource() }
    val shape = { RoundedCornerShape(top.value.dp, top.value.dp, bottom.value.dp, bottom.value.dp) }

    Layout(
        modifier = Modifier.fillMaxWidth()
            .pressScale(press)
            .graphicsLayer {
                shadowElevation = 12.dp.toPx() * lift()
                this.shape = shape()
                clip = true
            }
            .drawWithCache {
                val outline = shape().createOutline(this.size, layoutDirection, this)
                val glow = Brush.radialGradient(listOf(tint.copy(alpha = .24f), tint.copy(alpha = 0f)),
                    center = Offset(this.size.width * .08f, this.size.height * .18f), radius = this.size.width * .57f)
                val wash = Brush.linearGradient(listOf(tint.copy(alpha = .09f), tint.copy(alpha = 0f)),
                    end = Offset(this.size.width * .34f, this.size.height * .72f))
                onDrawWithContent {
                    drawRect(lerp(colors.dockSurface, colors.librarySurface, lift()))
                    drawRect(wash, alpha = size())
                    drawRect(glow, alpha = size())
                    drawContent()
                    val line = maxOf(lift(), yielding())
                    // Half of the stroke falls outside the clip.
                    if (line > 0f) drawOutline(outline, colors.primary, alpha = line, style = Stroke(3.dp.toPx()))
                }
            }
            .clickable(press, LocalIndication.current, enabled = enabled, onClick = onMenu)
            .semantics {
                stateDescription = position
                customActions = if (!enabled) emptyList() else buildList {
                    add(CustomAccessibilityAction(readAction) { if (hasFile) onRead() else onFile(); true })
                    if (index > 0) add(CustomAccessibilityAction(up) { onMove(index - 1) })
                    if (index < count - 1) add(CustomAccessibilityAction(down) { onMove(index + 1) })
                    add(CustomAccessibilityAction(remove) { onDelete(); true })
                }
            }
            .onPlaced { metrics.card = it },
        content = {
            if (showRow) {
                // Both looks move with the cover, so nothing slides across anything else.
                val shift = Modifier.graphicsLayer {
                    val mine = metrics.rowCover
                    translationY = if (mine == null) 0f else (metrics.cover(size()) ?: mine).top - mine.top
                    alpha = fade(1f - size())
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                RowLook(entry, format, shownIndex, note, shift,
                    Modifier.layoutId("row").then(if (index == 0) Modifier.clearAndSetSemantics { } else Modifier),
                    cover = {
                        Box(Modifier.onPlaced { metrics.rowCover = metrics.card?.localBoundingBoxOf(it, false) }
                            // Read the state first: a layer that has not read it is never drawn again.
                            .graphicsLayer { alpha = if (size() > 0f && metrics.heroCover != null) 0f else 1f }) {
                            QueueCover(book, cover, 40.dp)
                        }
                    },
                    handle = { DragHandle(entry, held, enabled, onDragStart, onDrag, onDragEnd) })
            }
            if (showHero) {
                val shift = Modifier.graphicsLayer {
                    val mine = metrics.heroCover
                    translationY = if (mine == null) 0f else (metrics.cover(size()) ?: mine).top - mine.top
                    alpha = fade(size())
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                HeroLook(entry, format, count, note, hasFile, enabled, onMenu, if (hasFile) onRead else onFile, shift,
                    Modifier.layoutId("hero"),
                    cover = {
                        Box(Modifier.onPlaced { metrics.heroCover = metrics.card?.localBoundingBoxOf(it, false) }
                            .graphicsLayer {
                                val mine = metrics.heroCover
                                val place = metrics.cover(size())
                                if (mine != null && place != null && mine.width > 0f) {
                                    transformOrigin = TransformOrigin(0f, 0f)
                                    scaleX = place.width / mine.width
                                    scaleY = scaleX
                                    translationX = place.left - mine.left
                                    translationY = place.top - mine.top
                                }
                                alpha = if (size() > 0f || held) 1f else 0f
                            }) { QueueCover(book, cover, 66.dp) }
                    },
                    handle = { DragHandle(entry, held, enabled, onDragStart, onDrag, onDragEnd) })
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minHeight = 0)
        val row = measurables.firstOrNull { it.layoutId == "row" }?.measure(loose)
        val hero = measurables.firstOrNull { it.layoutId == "hero" }?.measure(loose)
        row?.let { metrics.row = it.height }
        hero?.let { metrics.hero = it.height }
        val height = when {
            row == null -> hero?.height ?: 0
            hero == null -> row.height
            else -> lerp(row.height.toFloat(), hero.height.toFloat(), size()).roundToInt()
        }
        layout(constraints.maxWidth, height) {
            row?.place(0, 0)
            hero?.place(0, 0)
        }
    }
}

/** The two texts pass each other quickly: each is gone a little before the other is complete. */
private fun fade(amount: Float): Float = ((amount - .2f) / .8f).coerceIn(0f, 1f)

@Composable
private fun RowLook(
    entry: ReadingQueueEntry, format: String, shownIndex: Int, note: String, part: Modifier, modifier: Modifier,
    cover: @Composable () -> Unit, handle: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().padding(vertical = 11.dp).heightIn(min = 62.dp),
        verticalAlignment = if (note.isNotBlank()) Alignment.Top else Alignment.CenterVertically) {
        Box(part.widthIn(min = 38.dp).heightIn(min = 60.dp), contentAlignment = Alignment.Center) {
            Text((shownIndex + 1).toString(), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                color = if (shownIndex == 0) colors.primary else colors.onSurfaceVariant)
        }
        cover()
        Spacer(Modifier.width(10.dp))
        Column(part.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            QueueTitle(entry.title, large = false)
            OnePhrase { Row(verticalAlignment = Alignment.CenterVertically) {
                if (entry.author.isNotBlank()) QueueAuthor(entry.author, Modifier.weight(1f, fill = false), large = false)
                Text(if (entry.author.isBlank()) format else " · $format", fontSize = 13.5.sp,
                    lineHeight = 18.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium, color = colors.onSurfaceVariant)
            } }
            if (note.isNotBlank()) QueueNote(note, full = false, modifier = Modifier.padding(top = 3.dp))
        }
        Box(part.heightIn(min = 60.dp), contentAlignment = Alignment.Center) { handle() }
    }
}

@Composable
private fun HeroLook(
    entry: ReadingQueueEntry, format: String, count: Int, note: String, hasFile: Boolean, enabled: Boolean,
    onMenu: () -> Unit, onPrimary: () -> Unit, part: Modifier, modifier: Modifier,
    cover: @Composable () -> Unit, handle: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        Row(part.fillMaxWidth().heightIn(min = 48.dp).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(frogIcon(R.drawable.ic_fr_bookmark_check), null, Modifier.size(14.dp), tint = colors.primary)
            Text(stringResource(R.string.reading_queue_first), Modifier.padding(horizontal = 6.dp), fontSize = 12.sp,
                letterSpacing = .8.sp, fontWeight = FontWeight.Bold, color = colors.primary)
            Text("$format  ·".takeIf { LocalLayoutDirection.current == LayoutDirection.Rtl } ?: "·  $format", Modifier.weight(1f), fontSize = 12.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
            if (count > 1) handle()
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 99.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            cover()
            Spacer(Modifier.width(14.dp))
            Column(part.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                QueueTitle(entry.title, large = true)
                if (entry.author.isNotBlank()) QueueAuthor(entry.author, large = true)
                if (note.isNotBlank()) QueueNote(note, full = false, modifier = Modifier.padding(top = 3.dp))
            }
        }
        // The controls keep their look while a drag or a save makes them deaf for a moment.
        Row(part.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FrogButton(onClick = { if (enabled) onPrimary() }, modifier = Modifier.weight(1f)) {
                Icon(frogIcon(if (hasFile) R.drawable.ic_fr_book_open else R.drawable.ic_fr_paperclip), null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (hasFile) R.string.reading_queue_start else R.string.fr_attach), fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            val more = remember { MutableInteractionSource() }
            Surface(onClick = { if (enabled) onMenu() }, color = colors.queueInset, shape = RoundedCornerShape(16.dp),
                modifier = Modifier.pressScale(more).size(48.dp), interactionSource = more) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(frogIcon(R.drawable.ic_fr_ellipsis), stringResource(R.string.reading_queue_more))
                }
            }
        }
    }
}

@Composable
private fun QueueTitle(text: String, large: Boolean) = Text(text, fontSize = if (large) 19.sp else 16.5.sp,
    lineHeight = if (large) 23.sp else 20.sp, letterSpacing = (-.4).sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)

@Composable
private fun QueueAuthor(text: String, modifier: Modifier = Modifier, large: Boolean) = Text(text, modifier,
    fontSize = if (large) 14.sp else 13.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp,
    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun DragHandle(entry: ReadingQueueEntry, held: Boolean, enabled: Boolean,
    onStart: (Float) -> Unit, onDrag: (Float) -> Unit, onEnd: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(R.string.reading_queue_drag, entry.title)
    val start by rememberUpdatedState(onStart)
    val move by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEnd)
    val canStart by rememberUpdatedState(enabled)
    var rootY by remember { mutableFloatStateOf(0f) }
    Box(Modifier.size(48.dp).onGloballyPositioned { rootY = it.positionInRoot().y }
        .semantics { contentDescription = label }
        .pointerInput(entry.id) {
            detectDragGestures(
                onDragStart = { point -> if (canStart) start(rootY + point.y) },
                onDragEnd = { end(false) }, onDragCancel = { end(true) },
                onDrag = { change, amount -> change.consume(); move(amount.y) },
            )
        }, contentAlignment = Alignment.Center) {
        Icon(frogIcon(R.drawable.ic_fr_grip_vertical), null, Modifier.size(21.dp), tint = if (held) colors.primary else colors.onSurfaceVariant)
    }
}
