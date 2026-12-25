package com.example.frogreader.ui.stats

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.library.BookCover
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.motion.rememberLast
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import java.io.File
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

internal enum class TimelineRange { DAY, WEEK, MONTH }

internal fun TimelineRange.start(date: LocalDate): LocalDate = when (this) {
    TimelineRange.DAY -> date
    TimelineRange.WEEK -> date.minusDays(date.dayOfWeek.value - 1L)
    TimelineRange.MONTH -> date.withDayOfMonth(1)
}

internal fun TimelineRange.end(date: LocalDate): LocalDate = when (this) {
    TimelineRange.DAY -> date
    TimelineRange.WEEK -> start(date).plusDays(6)
    TimelineRange.MONTH -> date.withDayOfMonth(date.lengthOfMonth())
}

internal fun TimelineRange.shift(date: LocalDate, offset: Long): LocalDate = when (this) {
    TimelineRange.DAY -> date.plusDays(offset)
    TimelineRange.WEEK -> date.plusWeeks(offset)
    TimelineRange.MONTH -> date.plusMonths(offset)
}

@Composable
internal fun TimelineMiniCover(
    bookId: String,
    book: Book?,
    coverFile: File?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val frog = LocalFrogColors.current
    val shape = RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = 6.dp, bottomEnd = 6.dp)
    if (book != null && coverFile != null) {
        Box(modifier.size(width = 30.dp, height = 50.dp).clip(shape)) {
            BookCover(book = book, coverFile = coverFile, titleSize = 0.sp, padding = 0.dp, mini = true)
        }
    } else {
        val tone = bookId.hashCode().mod(3)
        val (bg, fg) = when (tone) {
            0 -> colors.highlightSurface to colors.onHighlightSurface
            1 -> colors.cardInsetSurface to colors.onSurfaceVariant
            else -> frog.completionFill to frog.completionInk
        }
        val isDoc = book?.format == BookFormat.PDF || book?.format == BookFormat.MD || book?.format == BookFormat.TXT
        Box(
            modifier
                .size(width = 30.dp, height = 50.dp)
                .clip(shape)
                .background(bg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                frogIcon(if (isDoc) R.drawable.ic_fr_file_text else R.drawable.ic_fr_book_open),
                null,
                Modifier.size(18.dp),
                tint = fg,
            )
        }
    }
}

private data class TimelineDisplayRow(
    val key: String,
    val bookId: String,
    val readingId: String?,
    val title: String,
    val subtitle: String,
    val seconds: Long,
    val meta: String,
    val hasSavedPassages: Boolean,
    val session: Session?,
)

@Composable
internal fun Timeline(
    history: StatsHistory?,
    days: Map<String, Long>,
    today: LocalDate = LocalDate.now(),
    range: TimelineRange = TimelineRange.DAY,
    anchorDate: LocalDate = today,
    grouped: Boolean = false,
    onGroupedChange: (Boolean) -> Unit = {},
    onJumpToDate: (LocalDate) -> Unit = {},
    modifier: Modifier = Modifier,
    onOpenBookReading: ((bookId: String, readingId: String?) -> Unit)? = null,
) {
    val snapshot = history ?: remember { StatsHistory() }
    val colors = MaterialTheme.colorScheme
    val locale = Locale.ENGLISH
    var opened by remember { mutableStateOf<Session?>(null) }

    val rangeStart = remember(range, anchorDate) { range.start(anchorDate) }
    val rangeEnd = remember(range, anchorDate, today) { minOf(range.end(anchorDate), today) }
    val startIso = remember(rangeStart) { rangeStart.toString() }
    val endIso = remember(rangeEnd) { rangeEnd.toString() }

    val periodSessions = remember(snapshot.sessions, startIso, endIso) {
        snapshot.sessions.filter { it.day in startIso..endIso }
    }
    val legacyEntries = remember(days, startIso, endIso) {
        days.entries
            .filter { (k, v) -> v > 0L && k in startIso..endIso }
            .sortedByDescending { it.key }
    }
    val trackedSeconds = remember(periodSessions) { periodSessions.sumOf { it.seconds } }
    val legacyTotalSeconds = remember(legacyEntries) { legacyEntries.sumOf { it.value } }
    val totalSeconds = maxOf(trackedSeconds, legacyTotalSeconds)
    val distinctBookCount = remember(periodSessions) { periodSessions.mapTo(hashSetOf()) { it.bookId }.size }

    val heading = remember(range, rangeStart, rangeEnd, today, locale) {
        val yearSuffix = if (rangeEnd.year != today.year) ", ${rangeEnd.year}" else ""
        when (range) {
            TimelineRange.DAY -> rangeStart.format(DateTimeFormatter.ofPattern("EEE, MMM d", locale)) + yearSuffix
            TimelineRange.MONTH -> rangeStart.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
            TimelineRange.WEEK -> {
                if (rangeStart == rangeEnd) {
                    rangeStart.format(DateTimeFormatter.ofPattern("MMMM d", locale)) + yearSuffix
                } else if (rangeStart.month == rangeEnd.month) {
                    rangeStart.format(DateTimeFormatter.ofPattern("MMMM d", locale)) + "–${rangeEnd.dayOfMonth}" + yearSuffix
                } else {
                    rangeStart.format(shortMonthDay) + " – " + rangeEnd.format(shortMonthDay) + yearSuffix
                }
            }
        }
    }

    val previousActiveDate = remember(days, snapshot.sessions, startIso) {
        val bestLegacy = days.asSequence().filter { (k, v) -> v > 0L && k < startIso }.maxByOrNull { it.key }?.key
        val bestSession = snapshot.sessions.asSequence().filter { it.day < startIso && it.seconds > 0L }.maxByOrNull { it.day }?.day
        val targetIso = listOfNotNull(bestLegacy, bestSession).maxOrNull()
        targetIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    }

    val subtitle = when {
        history == null -> if (legacyTotalSeconds > 0L) readingTime(legacyTotalSeconds) else ""
        periodSessions.isNotEmpty() -> {
            val booksLabel = "$distinctBookCount " + if (distinctBookCount == 1) "book" else "books"
            val sessionsLabel = pluralStringResource(R.plurals.stats_sessions_count, periodSessions.size, periodSessions.size)
            "${readingTime(totalSeconds)} · $booksLabel · $sessionsLabel"
        }
        legacyTotalSeconds > 0L -> "${readingTime(legacyTotalSeconds)} · ${stringResource(R.string.fr_daily_only)}"
        else -> stringResource(R.string.stats_no_reading_recorded)
    }

    val displayRows = remember(periodSessions, grouped, range, snapshot.books) {
        if (periodSessions.isEmpty()) {
            emptyList()
        } else if (!grouped) {
            periodSessions.asReversed().map { s ->
                val book = snapshot.books[s.bookId]
                val meta = if (range == TimelineRange.DAY) {
                    s.range()
                } else {
                    val datePart = runCatching { LocalDate.parse(s.day).format(shortMonthDay) }.getOrDefault(s.day)
                    "$datePart · ${s.range()}"
                }
                TimelineDisplayRow(
                    key = "s:${s.key}",
                    bookId = s.bookId,
                    readingId = s.readingId,
                    title = s.title.ifBlank { book?.title.orEmpty() },
                    subtitle = s.author.ifBlank { book?.format?.name.orEmpty() },
                    seconds = s.seconds,
                    meta = meta,
                    hasSavedPassages = s.passages.isNotEmpty(),
                    session = s,
                )
            }
        } else {
            periodSessions
                .groupBy { it.bookId }
                .entries
                .sortedWith(
                    compareByDescending<Map.Entry<String, List<Session>>> { (_, list) -> list.sumOf { it.seconds } }
                        .thenByDescending { (_, list) -> list.maxOf { it.end } },
                )
                .map { (bookId, list) ->
                    val latest = list.last()
                    val book = snapshot.books[bookId]
                    TimelineDisplayRow(
                        key = "b:$bookId",
                        bookId = bookId,
                        readingId = latest.readingId ?: book?.activeReadingLogId,
                        title = latest.title.ifBlank { book?.title.orEmpty() },
                        subtitle = latest.author.ifBlank { book?.format?.name.orEmpty() },
                        seconds = list.sumOf { it.seconds },
                        meta = "${list.size} " + if (list.size == 1) "session" else "sessions",
                        hasSavedPassages = list.any { it.passages.isNotEmpty() },
                        session = null,
                    )
                }
        }
    }

    val page = remember(history != null, range, rangeStart, grouped, displayRows, legacyEntries, snapshot) {
        TimelinePage(
            range = range,
            start = rangeStart,
            grouped = grouped,
            rows = displayRows,
            // Until the sessions are known the days alone would be taken for all there is.
            days = legacyEntries.takeIf { history != null }.orEmpty(),
            untracked = legacyTotalSeconds - trackedSeconds,
            books = snapshot.books,
            covers = snapshot.covers,
        )
    }
    val hasRows = page.rows.isNotEmpty() || page.days.isNotEmpty()

    Box(
        modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = colors.cardSurface,
            tonalElevation = 0.dp,
        ) {
            Column(Modifier.fillMaxWidth()) {
                val step = FrogMotion.rememberStep()
                AnimatedContent(
                    targetState = TimelineHeading(range, rangeStart, heading, subtitle),
                    contentKey = { it.range to it.start },
                    transitionSpec = { timelineMove(step, initialState.range, initialState.start, targetState.range, targetState.start) },
                    label = "timelineHeading",
                ) { shown ->
                    Column(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            shown.title,
                            fontSize = 19.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                        Swap(shown.subtitle, alignment = Alignment.TopStart) { line ->
                            Text(
                                line,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                    }
                }
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Unfolding(periodSessions.isNotEmpty(), gap = 10.dp) {
                        TimelineModeSwitch(grouped = grouped, onGroupedChange = onGroupedChange)
                    }
                    val jump = rememberLast(previousActiveDate)
                    Unfolding(history != null && !hasRows && previousActiveDate != null, gap = 10.dp) {
                        if (jump != null) Surface(
                            onClick = { onJumpToDate(jump) },
                            shape = CircleShape,
                            color = colors.highlightSurface,
                            contentColor = colors.onHighlightSurface,
                            tonalElevation = 0.dp,
                        ) {
                            Text(
                                stringResource(R.string.stats_go_to_date, jump.format(shortMonthDay)),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            )
                        }
                    }
                }
                // The card grows down to the end of the screen for a list, and closes around the heading without one.
                AnimatedContent(
                    targetState = page,
                    modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                    contentKey = { Triple(it.range, it.start, it.grouped) to (it.rows.isEmpty() && it.days.isEmpty()) },
                    transitionSpec = { timelineMove(step, initialState.range, initialState.start, targetState.range, targetState.start) },
                    contentAlignment = Alignment.TopStart,
                    label = "timelineRows",
                ) { shown -> TimelineRows(shown, onOpenBookReading) { opened = it } }
            }
        }
    }

    opened?.let { session ->
        SessionDetails(
            item = session,
            onOpenBookReading = onOpenBookReading?.let { open ->
                { open(session.bookId, session.readingId) }
            },
            dismiss = { opened = null },
        )
    }
}

private data class TimelineHeading(val range: TimelineRange, val start: LocalDate, val title: String, val subtitle: String)

/** One stretch of days with all it shows, so a page on its way out keeps its own rows. */
private data class TimelinePage(
    val range: TimelineRange,
    val start: LocalDate,
    val grouped: Boolean,
    val rows: List<TimelineDisplayRow>,
    val days: List<Map.Entry<String, Long>>,
    val untracked: Long,
    val books: Map<String, Book>,
    val covers: Map<String, File?>,
)

/** Later days come from the right. Another length or order of the same days changes in place. */
private fun AnimatedContentTransitionScope<*>.timelineMove(step: (Boolean) -> ContentTransform, fromRange: TimelineRange, from: LocalDate, toRange: TimelineRange, to: LocalDate): ContentTransform =
    if (fromRange == toRange && from != to) step(to > from)
    else FrogMotion.swap() using SizeTransform { _, _ -> FrogMotion.moveSize }

@Composable
private fun TimelineRows(
    page: TimelinePage,
    onOpenBookReading: ((bookId: String, readingId: String?) -> Unit)?,
    open: (Session) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    if (page.rows.isEmpty() && page.days.isEmpty()) {
        Spacer(Modifier.fillMaxWidth().height(16.dp))
        return
    }
    Column(Modifier.fillMaxSize().padding(top = 12.dp)) {
    HorizontalDivider(
        Modifier.padding(horizontal = 16.dp),
        color = colors.outlineVariant.copy(alpha = 0.45f),
    )
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 148.dp),
    ) {
        if (page.rows.isNotEmpty()) {
            itemsIndexed(page.rows, key = { _, row -> row.key }, contentType = { _, _ -> "timelineRow" }) { index, row ->
                val book = page.books[row.bookId]
                val coverFile = page.covers[row.bookId]
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 66.dp)
                        .clickable(role = Role.Button) {
                            if (page.grouped && onOpenBookReading != null && row.bookId.isNotBlank()) {
                                onOpenBookReading(row.bookId, row.readingId)
                            } else if (row.session != null) {
                                open(row.session)
                            } else if (onOpenBookReading != null && row.bookId.isNotBlank()) {
                                onOpenBookReading(row.bookId, row.readingId)
                            }
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TimelineMiniCover(
                        bookId = row.bookId,
                        book = book,
                        coverFile = coverFile,
                    )
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            row.title,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (row.subtitle.isNotBlank()) {
                                Text(
                                    row.subtitle,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                            if (row.hasSavedPassages) {
                                Icon(
                                    frogIcon(R.drawable.ic_fr_bookmark),
                                    stringResource(R.string.fr_saved),
                                    Modifier.size(13.dp),
                                    tint = colors.primary,
                                )
                            }
                        }
                    }
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            readingTime(row.seconds),
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary,
                            maxLines = 1,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        )
                        Text(
                            row.meta,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        )
                    }
                }
                if (index < page.rows.lastIndex) {
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))
                }
            }
            if (page.untracked >= 60L) {
                item(key = "legacy_delta") {
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))
                    Text(
                        stringResource(R.string.fr_day_part, readingTime(page.untracked)),
                        fontSize = 12.5.sp,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            }
        } else {
            itemsIndexed(page.days, key = { _, e -> "legacy:${e.key}" }) { index, (dayIso, sec) ->
                val label = runCatching { LocalDate.parse(dayIso).format(sessionDate) }.getOrDefault(dayIso)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                    Text(
                        readingTime(sec),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    )
                }
                if (index < page.days.lastIndex) {
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))
                }
            }
        }
    }
    }
}

@Composable
private fun TimelineModeSwitch(
    grouped: Boolean,
    onGroupedChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(colors.cardInsetSurface, CircleShape)
            .padding(3.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val options = listOf(
            Triple(false, R.drawable.ic_fr_clock, R.string.fr_chronology),
            Triple(true, R.drawable.ic_fr_library, R.string.stats_by_book),
        )
        options.forEach { (isGrouped, iconRes, labelRes) ->
            val selected = grouped == isGrouped
            val bg by animateColorAsState(colors.primary.copy(alpha = if (selected) 1f else 0f), FrogMotion.fade())
            val fg by animateColorAsState(if (selected) colors.onPrimary else colors.onSurface, FrogMotion.fade())
            val iconTint by animateColorAsState(if (selected) colors.onPrimary else colors.onSurfaceVariant, FrogMotion.fade())
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = 42.dp)
                    .clip(CircleShape)
                    .background(bg)
                    .selectable(selected, role = Role.Tab) {
                        if (!selected) onGroupedChange(isGrouped)
                    }
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(frogIcon(iconRes), null, Modifier.size(17.dp), tint = iconTint)
                Text(
                    stringResource(labelRes),
                    color = fg,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
