package com.example.frogreader.ui.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.db.ReadingInterval
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.ReadingLogDate
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.data.model.ReadingStatus
import com.example.frogreader.ui.components.OnePhrase
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.pluralText
import com.example.frogreader.ui.profile.formatReadingLogDate
import com.example.frogreader.ui.profile.readingLogDateFormatter
import com.example.frogreader.ui.profile.readingLogUiLocale
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CancellationException

/** The first and the last day of a reading, as exactly as they are remembered. */
internal data class CompletionDates(val start: ReadingLogDate?, val end: ReadingLogDate?) {
    /** Both days count. Unknown while either date is not an exact day. */
    val days: Int? = if (start?.day == null || end?.day == null) null
        else (ChronoUnit.DAYS.between(start.toLocalDate(), end.toLocalDate()) + 1).coerceAtLeast(1).toInt()
}

internal fun completionDates(book: Book, entry: ReadingLogEntry?, today: LocalDate, zone: ZoneId): CompletionDates {
    val start = if (entry != null) entry.startedOn else book.startedAtMillis?.let { ReadingLogDate.fromMillis(it, zone) }
    val end = entry?.finishedOn ?: when {
        // Somebody finished it on a day nobody remembers, or never did.
        entry?.status == ReadingLogStatus.FINISHED || book.status == ReadingStatus.ABANDONED -> null
        else -> book.finishedAtMillis?.let { ReadingLogDate.fromMillis(it, zone) }
            ?: ReadingLogDate(today.year, today.monthValue, today.dayOfMonth)
    }
    return CompletionDates(start, end)
}

/** The year is told only when one of the two dates lies in another one. */
internal fun completionDateText(date: ReadingLogDate, dates: CompletionDates, today: LocalDate): String {
    val thisYear = listOfNotNull(dates.start, dates.end).all { it.year == today.year }
    return if (thisYear && date.day != null) date.toLocalDate().format(readingLogDateFormatter("d LLL", readingLogUiLocale()))
        else formatReadingLogDate(date) ?: date.year.toString()
}

/**
 * Seconds read on every day of a reading, or on a few days together when there are too many for one row. Null when there
 * is no honest picture: an end is unknown, the reading was too short, or most of it was not counted by days.
 */
internal fun completionRhythm(intervals: List<ReadingInterval>, dates: CompletionDates, readingId: String?, totalSeconds: Long): List<Long>? {
    val days = dates.days?.takeIf { it >= LeastDays } ?: return null
    val first = dates.start!!.toLocalDate()
    val together = (days + MostBars - 1) / MostBars
    // Shared out evenly: a short last column would look like less reading.
    val bars = LongArray((days + together - 1) / together)
    for (interval in intervals) {
        if (interval.readingId != readingId) continue
        val day = runCatching { ChronoUnit.DAYS.between(first, LocalDate.parse(interval.day)) }.getOrNull() ?: continue
        if (day in 0 until days) bars[(day * bars.size / days).toInt()] += interval.seconds
    }
    return bars.toList().takeIf { it.count { seconds -> seconds > 0 } > 1 && it.sum() >= totalSeconds * .6 }
}

private const val LeastDays = 3
private const val MostBars = 36

/** Keeps what it has while time is added, so nothing on the page jumps. */
@Composable
internal fun rememberReadingIntervals(book: Book): List<ReadingInterval> {
    val repository = (LocalContext.current.applicationContext as? FrogReaderApp)?.bookRepository
    val intervals = remember(book.id) { mutableStateOf(emptyList<ReadingInterval>()) }
    LaunchedEffect(repository, book.id, book.readingSeconds) {
        try {
            if (repository != null) intervals.value = repository.readingIntervals(book.id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The page is complete without the picture.
        }
    }
    return intervals.value
}

/** When the book was read, day by day, and what it took. */
@Composable
internal fun CompletionJourney(info: CompletionInfo, actions: CompletionActions, colors: ReaderColors, drawn: () -> Float) {
    val book = info.book
    val readingId = info.entry?.id ?: book.activeReadingLogId
    val toReading = actions.onReading?.let { open -> readingId?.let { id -> { open(id) } } }
    val today = remember { LocalDate.now() }
    val dates = remember(book, info.entry, today) { completionDates(book, info.entry, today, ZoneId.systemDefault()) }
    val rhythm = remember(info.intervals, dates, book) {
        completionRhythm(info.intervals, dates, readingId, book.readingSeconds)
    }
    val start = dates.start?.let { completionDateText(it, dates, today) }
    val end = dates.end?.let { completionDateText(it, dates, today) }
    val started = stringResource(R.string.reading_log_reader_started)
    val finished = stringResource(R.string.reading_log_reader_finished)
    SettingsGroup {
        if (rhythm != null && start != null && end != null) {
            RhythmTile(rhythm, start, end, "$started: $start. $finished: $end", colors, toReading, drawn)
            PanelSeam()
        } else if (start != null || end != null) {
            // A date nobody remembers has no tile: "unknown" would only take up the place.
            Figures {
                if (start != null && start != end) Figure(start, started, colors, Modifier.weight(1f), toReading)
                if (end != null) Figure(end, finished, colors, Modifier.weight(1f), toReading)
            }
            PanelSeam()
        }
        Figures {
            dates.days?.let { Figure(it.toString(), pluralText(R.plurals.completion_days, it), colors, Modifier.weight(1f), toReading) }
            Figure(readingTime(book.readingSeconds), stringResource(R.string.completion_reading), colors, Modifier.weight(1.2f), toReading)
            val quotes = book.quotes.size
            if (quotes > 0) Figure(quotes.toString(), pluralText(R.plurals.completion_quotes, quotes), colors, Modifier.weight(1f), actions.onQuotes)
        }
    }
}

@Composable
private fun Figures(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp), content = content)

/** Its surface, and the way on where there is one: such a tile gives under the finger like every button. */
@Composable
private fun Modifier.tile(colors: ReaderColors, onClick: (() -> Unit)?): Modifier {
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(PanelSeamCorner)
    return if (onClick == null) clip(shape).background(colors.tile)
    else pressScale(source).clip(shape).background(colors.tile)
        .clickable(source, ripple(color = colors.onChrome), role = Role.Button, onClick = onClick)
}

/** A column for every day: how long the book was read. Days without it keep a low mark, so the pauses are seen too. */
@Composable
private fun RhythmTile(
    bars: List<Long>, start: String, end: String, spoken: String, colors: ReaderColors, onClick: (() -> Unit)?, drawn: () -> Float,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(
        Modifier.fillMaxWidth().tile(colors, onClick).semantics(mergeDescendants = true) { contentDescription = spoken }
            .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 12.dp),
    ) {
        Canvas(Modifier.fillMaxWidth().height(56.dp)) {
            val most = bars.max().toFloat()
            val gap = (if (bars.size > 20) 2.dp else 4.dp).toPx()
            val width = (size.width - gap * (bars.size - 1)) / bars.size
            val low = 4.dp.toPx()
            val corner = CornerRadius(minOf(width / 2, 5.dp.toPx()))
            scale(if (rtl) -1f else 1f, 1f) {
                bars.forEachIndexed { index, seconds ->
                    val x = index * (width + gap)
                    drawRoundRect(colors.track, Offset(x, size.height - low), Size(width, low), CornerRadius(minOf(width, low) / 2))
                    // They rise one after another, from the first day to the last.
                    val from = .6f * index / bars.size
                    val risen = smoothPart(drawn(), from, from + .4f)
                    if (seconds > 0 && risen > 0f) {
                        val height = low + (size.height - low) * (.12f + .88f * seconds / most) * risen
                        drawRoundRect(colors.accent, Offset(x, size.height - height), Size(width, height), corner)
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 9.dp).clearAndSetSemantics {},
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        ) {
            val style = PanelHint.copy(textDirection = TextDirection.Ltr)
            Text(start, style = style, color = colors.onChromeVariant)
            // Between two dates in very large letters there is no room for it; the tile itself still leads there.
            if (onClick != null && LocalDensity.current.fontScale <= 1.3f) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.fr_my_reading), style = PanelHint.copy(fontWeight = FontWeight.SemiBold), color = colors.accent, maxLines = 1)
                Icon(frogIcon(R.drawable.ic_fr_chevron_right), null, Modifier.padding(start = 2.dp).size(14.dp), tint = colors.accent)
            }
            Text(end, style = style, color = colors.onChromeVariant)
        }
    }
}

@Composable
private fun Figure(value: String, label: String, colors: ReaderColors, modifier: Modifier, onClick: (() -> Unit)?) {
    Column(
        modifier.tile(colors, onClick).semantics(mergeDescendants = true) {}.padding(horizontal = 8.dp, vertical = 11.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The words keep their lines when one of them has to get smaller, so the tiles of a row stay equal.
        FigureLine(24.sp) { Text(
            value, color = colors.onChrome, maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
            style = PanelText.copy(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
            autoSize = TextAutoSize.StepBased(11.sp, 19.sp, .5.sp),
        ) }
        FigureLine(16.sp) { Text(label, color = colors.onChromeVariant, style = PanelHint, maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
            autoSize = TextAutoSize.StepBased(8.sp, 12.5.sp, .5.sp)) }
    }
}

@Composable
private fun FigureLine(height: TextUnit, content: @Composable () -> Unit) {
    Box(Modifier.height(with(LocalDensity.current) { height.toDp() }), contentAlignment = Alignment.Center) { OnePhrase(content) }
}

@Composable
private fun readingTime(seconds: Long): String = when {
    seconds >= 3600 -> stringResource(R.string.duration_h_m, seconds / 3600, seconds / 60 % 60)
    seconds >= 60 -> stringResource(R.string.duration_m, seconds / 60)
    else -> stringResource(R.string.completion_under_minute)
}
