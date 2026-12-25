package com.example.frogreader.ui.stats

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.library.rememberGrowingCount
import com.example.frogreader.ui.motion.turnedWhen
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import java.time.*
import kotlin.math.abs
import kotlin.math.roundToInt

/** Loads the sessions of a book by itself, and unfolds once there are any. */
@Composable
internal fun SessionGraph(bookId: String, readingId: String?) {
    val all = sessionHistory(bookId)
    val items = remember(all, readingId) { sessionsOf(all.orEmpty(), readingId) }
    Column { Unfolding(items.isNotEmpty()) { SessionGraph(items, readingId) } }
}

/** Two sessions nobody sees: they hold the place of a graph on its way, so the page below it never moves. */
private val ComingSessions = List(2) {
    Session("coming:$it", "", null, "", "2026-01-0${it + 1}", 0L, 60_000L, 60L, 0f, 0f, emptyList(), "")
}

/** With null for [sessions] still being read, the cards stand in place and their content fades in when it is known. */
@Composable
internal fun SessionGraph(sessions: List<Session>?, readingId: String?, hasTopNeighbor: Boolean = false) {
    val items = sessions ?: ComingSessions
    if (items.isEmpty()) return
    val known = animateFloatAsState(if (sessions != null) 1f else 0f, FrogMotion.fadeAlpha, label = "sessionsKnown")
    val coming = if (sessions == null) Modifier.clearAndSetSemantics {} else Modifier
    val reveal = coming.graphicsLayer { alpha = known.value }
    var cursor by rememberSaveable(readingId, items.size) { mutableIntStateOf(items.lastIndex) }
    val safeCursor = cursor.coerceIn(0, items.lastIndex)
    val current = items[safeCursor]
    var openLine by rememberSaveable(readingId) { mutableStateOf<String?>(null) }
    var expand by rememberSaveable(readingId) { mutableStateOf(false) }
    val haptics = LocalFrogHaptics.current
    val step: (Int) -> Unit = { next -> if (next != safeCursor) { haptics.detent(); cursor = next } }
    val colors = MaterialTheme.colorScheme
    val totalSeconds = remember(items) { items.sumOf { it.seconds } }
    val anySaved = remember(items) { items.any { it.passages.isNotEmpty() } }

    val topRadius = if (hasTopNeighbor) 6.dp else 24.dp
    val mainBottomRadius = if (items.size > 1) 6.dp else 24.dp

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(
                topStart = topRadius,
                topEnd = topRadius,
                bottomStart = mainBottomRadius,
                bottomEnd = mainBottomRadius,
            ),
            color = colors.cardSurface,
            tonalElevation = 0.dp,
        ) {
            Column(
                reveal.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.book_info_book_progress),
                        fontSize = 17.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                    )
                    Text(
                        pluralStringResource(R.plurals.stats_sessions_count, items.size, items.size) +
                            " · " + readingTime(totalSeconds),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    )
                }

                if (items.size >= 2) {
                    val singleDay = items.first().day == items.last().day
                    val labels = remember(items) {
                        listOf(items.first(), items[items.size / 2], items.last()).map { s ->
                            if (singleDay) clock24Formatter.withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(s.start))
                            else s.dayLabel()
                        }
                    }

                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().height(132.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                Modifier.width(38.dp).fillMaxHeight().padding(vertical = 2.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                                horizontalAlignment = Alignment.End,
                            ) {
                                for (pct in listOf("100%", "50%", "0%")) {
                                    Text(
                                        pct,
                                        fontSize = 11.sp,
                                        color = colors.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            SessionCurve(items, safeCursor, step, Modifier.weight(1f).fillMaxHeight())
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(start = 46.dp, top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                labels[0],
                                fontSize = 11.sp,
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            )
                            if (items.size >= 5 && !singleDay) {
                                Text(
                                    labels[1],
                                    fontSize = 11.sp,
                                    color = colors.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                )
                            }
                            Text(
                                labels[2],
                                fontSize = 11.sp,
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                        Unfolding(anySaved, gap = 4.dp) {
                            Row(
                                Modifier.padding(start = 46.dp, top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Canvas(Modifier.size(9.dp)) {
                                    drawCircle(
                                        color = colors.primary,
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.8.dp.toPx()),
                                    )
                                }
                                Text(
                                    stringResource(R.string.book_info_sessions_saved_key),
                                    fontSize = 12.sp,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (items.size > 1) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            stringResource(R.string.book_info_session_of, safeCursor + 1, items.size),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            val canPrev = safeCursor > 0
                            val canNext = safeCursor < items.lastIndex
                            SessionStep(false, canPrev) { step(safeCursor - 1) }
                            SessionStep(true, canNext) { step(safeCursor + 1) }
                        }
                    }
                }

                // Everything about the session is already on this card, so there is nothing behind it to open.
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.cardInsetSurface,
                    tonalElevation = 0.dp,
                ) {
                    Swap(current, contentKey = { it.key }) { shown ->
                        Column {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        "${shown.dayLabel()} · ${shown.duration()}",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSurface,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                    )
                                    if (shown.passages.isNotEmpty()) {
                                        Icon(
                                            frogIcon(R.drawable.ic_fr_bookmark),
                                            stringResource(R.string.fr_saved),
                                            Modifier.size(14.dp),
                                            tint = colors.primary,
                                        )
                                    }
                                }
                                Text(
                                    shown.range(),
                                    fontSize = 13.sp,
                                    color = colors.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                )
                            }
                            Text(
                                shown.progress(),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.primary,
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                        SessionPassages(shown.passages, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp))
                        }
                    }
                }
            }
        }

        if (items.size > 1) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 24.dp, bottomEnd = 24.dp),
                color = colors.cardSurface,
                tonalElevation = 0.dp,
            ) {
                Column(reveal.fillMaxWidth()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable(role = Role.Button) { expand = !expand }
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.fr_all_sessions),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                items.size.toString(),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primary,
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            )
                            Icon(
                                frogIcon(R.drawable.ic_fr_chevron_down),
                                null,
                                Modifier.size(18.dp).turnedWhen(expand),
                                tint = colors.primary,
                            )
                        }
                    }
                    val shown = rememberGrowingCount(items.size, expand)
                    Unfolding(expand) {
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant.copy(alpha = 0.45f))
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for (idx in items.lastIndex downTo items.size - shown) {
                                val item = items[idx]
                                key(item.key) {
                                    SessionLine(item, selected = idx == safeCursor, open = openLine == item.key) {
                                        step(idx)
                                        openLine = item.key.takeUnless { it == openLine }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Session.dayLabel(): String = runCatching { LocalDate.parse(day).format(shortMonthDay) }.getOrDefault(day)

/** How far the book went with every session. The marker slides along the line; a finger can lead it. */
@Composable
private fun SessionCurve(items: List<Session>, cursor: Int, onCursor: (Int) -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val lineColor = colors.primary
    val gridColor = colors.outlineVariant.copy(alpha = 0.5f)
    val cardBg = colors.cardSurface
    val activeDotColor = LocalFrogColors.current.completionInk
    val marker = animateFloatAsState(cursor.toFloat(), FrogMotion.quick(.002f), label = "sessionMarker")
    val currentCursor by rememberUpdatedState(cursor)
    val currentOnCursor by rememberUpdatedState(onCursor)
    Box(
        modifier
            // The marker itself answers the touch.
            .clickable(interactionSource = null, indication = null) { currentOnCursor((currentCursor + 1) % items.size) }
            .pointerInput(items.size, rtl) {
                val inset = 4.dp.toPx()
                fun under(x: Float) = (((if (rtl) size.width - x else x) - inset) / (size.width - inset * 2) * items.lastIndex).roundToInt().coerceIn(0, items.lastIndex)
                detectHorizontalDragGestures(onDragStart = { currentOnCursor(under(it.x)) }) { change, _ ->
                    change.consume()
                    currentOnCursor(under(change.position.x))
                }
            },
    ) {
        Spacer(
            Modifier.fillMaxSize().padding(vertical = 7.dp, horizontal = 4.dp)
                // Time goes the way reading does, like the dates under it.
                .graphicsLayer { scaleX = if (rtl) -1f else 1f }.drawWithCache {
                val h = size.height
                val w = size.width
                val points = items.mapIndexed { idx, s -> Offset(w * idx / items.lastIndex.coerceAtLeast(1), h * (1f - s.to.coerceIn(0f, 1f))) }
                val linePath = Path().apply {
                    moveTo(0f, h * (1f - items.first().from.coerceIn(0f, 1f)))
                    points.forEach { lineTo(it.x, it.y) }
                }
                val areaPath = Path().apply {
                    addPath(linePath)
                    lineTo(points.last().x, h)
                    lineTo(0f, h)
                    close()
                }
                val area = Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.20f), lineColor.copy(alpha = 0.02f)), startY = 0f, endY = h)
                val line = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val ring = Stroke(width = 1.8.dp.toPx())
                val hair = 1.dp.toPx()
                val gridDash = PathEffect.dashPathEffect(floatArrayOf(9f, 9f))
                val markerDash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                onDrawBehind {
                    drawLine(gridColor, Offset(0f, 0f), Offset(w, 0f), strokeWidth = hair)
                    drawLine(gridColor, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), strokeWidth = hair, pathEffect = gridDash)
                    drawLine(gridColor, Offset(0f, h), Offset(w, h), strokeWidth = hair)
                    drawPath(areaPath, area)
                    drawPath(linePath, lineColor, style = line)

                    val at = marker.value.coerceIn(0f, points.lastIndex.toFloat())
                    val from = at.toInt()
                    val active = lerp(points[from], points[minOf(from + 1, points.lastIndex)], at - from)
                    drawLine(lineColor.copy(alpha = 0.65f), active, Offset(active.x, h), strokeWidth = 1.2.dp.toPx(), pathEffect = markerDash)
                    points.forEachIndexed { idx, pt ->
                        if (items[idx].passages.isNotEmpty() && abs(at - idx) > .5f) {
                            drawCircle(cardBg, radius = 3.5.dp.toPx(), center = pt)
                            drawCircle(lineColor, radius = 3.5.dp.toPx(), center = pt, style = ring)
                        }
                    }
                    drawCircle(lineColor.copy(alpha = 0.22f), radius = 9.dp.toPx(), center = active)
                    drawCircle(cardBg, radius = 6.dp.toPx(), center = active)
                    drawCircle(activeDotColor, radius = 4.6.dp.toPx(), center = active)
                }
            },
        )
    }
}

@Composable
private fun SessionStep(next: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val outer = 24.dp
    val inner = 7.dp
    val fill = animateColorAsState(if (enabled) colors.highlightSurface else colors.cardInsetSurface, FrogMotion.fade(), label = "sessionStep")
    val tint = animateColorAsState(if (enabled) colors.onHighlightSurface else colors.onSurfaceVariant, FrogMotion.fade(), label = "sessionStepIcon")
    Box(
        Modifier
            .size(width = 50.dp, height = 46.dp)
            .clip(
                if (next) RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = outer, bottomEnd = outer)
                else RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = inner, bottomEnd = inner),
            )
            .drawBehind { drawRect(fill.value) }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            frogIcon(if (next) R.drawable.ic_fr_chevron_right else R.drawable.ic_fr_chevron_left),
            stringResource(if (next) R.string.stats_next else R.string.stats_previous),
            Modifier.size(20.dp),
            tint = tint.value,
        )
    }
}

@Composable
private fun SessionLine(item: Session, selected: Boolean, open: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (selected) colors.highlightSurface else colors.cardInsetSurface, FrogMotion.fade(), label = "sessionLine")
    val press = remember { MutableInteractionSource() }
    val tabular = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
    Surface(
        onClick = onClick,
        modifier = Modifier.pressScale(press),
        interactionSource = press,
        shape = RoundedCornerShape(14.dp),
        color = fill,
        tonalElevation = 0.dp,
    ) {
        Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        remember(item.day) { item.dayLabel() },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) colors.onHighlightSurface else colors.onSurface,
                    )
                    if (item.passages.isNotEmpty()) {
                        Icon(
                            frogIcon(R.drawable.ic_fr_bookmark),
                            null,
                            Modifier.size(13.dp),
                            tint = if (selected) colors.onHighlightSurface else colors.primary,
                        )
                    }
                }
                Text(
                    remember(item) { item.range() },
                    fontSize = 12.5.sp,
                    color = if (selected) colors.onHighlightSurface else colors.onSurfaceVariant,
                    style = tabular,
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    item.duration(),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) colors.onHighlightSurface else colors.primary,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                )
                Text(
                    item.progress(),
                    fontSize = 12.5.sp,
                    color = if (selected) colors.onHighlightSurface else colors.onSurfaceVariant,
                    style = tabular,
                )
            }
        }
        Unfolding(open && item.passages.isNotEmpty()) {
            SessionPassages(item.passages, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
        }
        }
    }
}

/** What was saved while reading, in the reader's own words or the book's. */
@Composable
private fun SessionPassages(passages: List<String>, modifier: Modifier) {
    if (passages.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (passage in passages) Text(passage, fontSize = 13.5.sp, lineHeight = 19.sp, letterSpacing = 0.sp,
            maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}
