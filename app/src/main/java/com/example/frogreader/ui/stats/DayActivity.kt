package com.example.frogreader.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.db.ReadingInterval
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.theme.cardSurface
import java.time.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class HourSlice(val session: String, val hour: Int, val seconds: Long)

/** One active second belongs to one hour, even when an interval spans an offset change. */
internal fun hourSlices(rows: List<ReadingInterval>, zone: ZoneId): List<HourSlice> = buildList {
    for (row in rows) {
        var time = Instant.ofEpochMilli(row.started).atZone(zone)
        var remaining = row.seconds
        while (remaining > 0) {
            val amount = minOf(remaining, 3600L - time.minute * 60 - time.second)
            add(HourSlice(row.session, time.hour, amount))
            remaining -= amount
            time = time.plusSeconds(amount)
        }
    }
}

internal fun sessionsAtHour(sessions: List<Session>, slices: List<HourSlice>, hour: Int): List<Session> {
    val ids = slices.asSequence().filter { it.hour == hour }.mapTo(hashSetOf()) { it.session }
    return sessions.filter { it.sessionId in ids }
}

@Composable
internal fun DayActivity(day: LocalDate, total: Long) {
    if (total <= 0L) return
    val repo = (LocalContext.current.applicationContext as? FrogReaderApp)?.bookRepository ?: return
    val data by key(day, total) {
        produceState<Pair<List<Session>, List<HourSlice>>?>(null, repo) {
            value = historyQuery {
                withContext(Dispatchers.Default) {
                    repo.awaitLoaded()
                    val rows = repo.intervalsOn(day)
                    val ids = rows.mapTo(hashSetOf()) { it.bookId }
                    val books = repo.booksIncludingArchived.value.filter { it.id in ids }.associateBy { it.id }
                    sessions(rows, books, true, repo.sessionMarksOn(day)) to hourSlices(rows, ZoneId.systemDefault())
                }
            }
        }
    }
    val (sessions, slices) = data ?: return
    val hours = remember(slices) { slices.groupBy { it.hour }.mapValues { (_, rows) -> rows.sumOf { it.seconds } }.toSortedMap() }
    var selected by rememberSaveable(day.toString()) { mutableStateOf<Int?>(null) }
    var opened by remember { mutableStateOf<Session?>(null) }
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().background(colors.cardSurface, RoundedCornerShape(22.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(day.format(sessionDate), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(readingTime(total), color = colors.primary, fontWeight = FontWeight.Bold)
        }
        if (hours.isEmpty()) Text(stringResource(R.string.fr_daily_only), color = colors.onSurfaceVariant)
        else {
            Text(stringResource(R.string.fr_hour), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            val peak = hours.values.max()
            hours.forEach { (hour, seconds) ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { selected = hour.takeUnless { it == selected } },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(LocalTime.of(hour, 0).toString(), style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator({ seconds.toFloat() / peak }, Modifier.weight(1f).height(6.dp))
                    Text(readingTime(seconds), style = MaterialTheme.typography.labelLarge)
                    Icon(if (selected == hour) frogIcon(R.drawable.ic_fr_chevron_up) else frogIcon(R.drawable.ic_fr_chevron_down), null, Modifier.size(18.dp))
                }
                if (selected == hour) {
                    sessionsAtHour(sessions, slices, hour).forEach { row ->
                        SessionRow(row, true) { opened = row }
                    }
                }
            }
            val previous = total - hours.values.sum()
            if (previous > 0L) Text(stringResource(R.string.fr_day_part, readingTime(previous)), style = MaterialTheme.typography.bodySmall)
        }
    }
    opened?.let { SessionDetails(it) { opened = null } }
}
