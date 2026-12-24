package com.example.frogreader.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.db.ReadingInterval
import com.example.frogreader.data.model.Book
import com.example.frogreader.ui.components.FrogSheet
import com.example.frogreader.ui.components.SheetQuestion
import com.example.frogreader.ui.components.SheetRow
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.components.sheetRowShape
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.sheetControl
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val sessionDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.ENGLISH)

internal val clock24Formatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

internal val shortMonthDay = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)

internal suspend fun <T> historyQuery(query: suspend () -> T): T? = try {
    query()
} catch (cancel: kotlinx.coroutines.CancellationException) {
    throw cancel
} catch (error: Exception) {
    android.util.Log.w("SessionHistory", "History unavailable: " + error.javaClass.simpleName)
    null
}

internal data class Session(
    val key: String, val bookId: String, val readingId: String?, val title: String, val day: String,
    val start: Long, val end: Long, val seconds: Long, val from: Float, val to: Float,
    val passages: List<String>, val sessionId: String, val author: String = "",
)

internal fun sessions(
    rows: List<ReadingInterval>,
    books: Map<String, Book>,
    byDay: Boolean,
    links: List<com.example.frogreader.data.db.SessionMark> = emptyList(),
): List<Session> {
    val groups = rows.groupBy { if (byDay) it.session + ":" + it.day else it.session }
    // A mark at the boundary of two slices belongs to the new day.
    val nextDayStarts = mutableMapOf<String, Long>()
    if (byDay && links.isNotEmpty()) {
        val lastBySession = mutableMapOf<String, ReadingInterval>()
        rows.forEach { row ->
            val previous = lastBySession.put(row.session, row)
            if (previous != null && previous.day != row.day) {
                nextDayStarts[row.session + ":" + previous.day] = row.started
            }
        }
    }
    val marks = links.groupBy { it.session }
    val textsById = buildMap {
        books.values.forEach { book ->
            book.quotes.forEach { put("Quote" to it.id, it.text) }
            book.bookmarks.forEach { put("Bookmark" to it.id, it.preview) }
        }
    }
    return groups.map { (key, parts) ->
        val first = parts.first()
        val last = parts.last()
        val texts = marks[first.session].orEmpty().asSequence()
            .filter {
                !byDay || (it.created in (first.started - 999)..last.ended &&
                    it.created < (nextDayStarts[key] ?: Long.MAX_VALUE))
            }
            .sortedBy { it.created }
            .mapNotNull { textsById[it.kind to it.passage] }.toList()
        Session(
            key, first.bookId, first.readingId, books[first.bookId]?.title.orEmpty(), first.day,
            first.started, last.ended, parts.sumOf { it.seconds }, first.initial, last.final, texts,
            first.session, books[first.bookId]?.author.orEmpty(),
        )
    }
}

/** The book looked at last, so coming back to it does not start from an empty page. Always read again underneath. */
@Volatile private var latestHistory: Pair<String?, List<Session>>? = null

/** Null until it is read for the first time: that is not yet an answer that there were no sessions. */
@Composable
internal fun sessionHistory(bookId: String? = null): List<Session>? {
    val repo = (LocalContext.current.applicationContext as? FrogReaderApp)?.bookRepository
    val history = remember(repo, bookId) {
        mutableStateOf(latestHistory?.takeIf { repo != null && it.first == bookId }?.second)
    }
    LaunchedEffect(repo, bookId) {
        if (repo != null) history.value = historyQuery {
            withContext(Dispatchers.Default) {
                repo.awaitLoaded()
                val books = repo.booksIncludingArchived.value.filter { bookId == null || it.id == bookId }.associateBy { it.id }
                sessions(repo.readingIntervals(bookId), books, bookId == null, repo.sessionMarks(bookId))
            }
        }.orEmpty().also { latestHistory = bookId to it }
    }
    return history.value
}

/** The sessions of one reading. Those from before readings were kept apart belong to the book as a whole. */
internal fun sessionsOf(all: List<Session>, readingId: String?): List<Session> {
    val exact = all.filter { it.readingId == readingId }
    return if (exact.isEmpty() && all.all { it.readingId == null }) all else exact
}

internal fun Session.range(): String {
    val formatter = clock24Formatter.withZone(ZoneId.systemDefault())
    return formatter.format(Instant.ofEpochMilli(start)) + "–" + formatter.format(Instant.ofEpochMilli(end))
}

internal fun Session.progress() = "${(from * 100).roundToInt()}% → ${(to * 100).roundToInt()}%"

@Composable internal fun Session.duration() = readingTime(seconds)

@Composable
internal fun SessionRow(item: Session, book: Boolean, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = open, color = colors.cardInsetSurface, shape = RoundedCornerShape(16.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (book) item.title else LocalDate.parse(item.day).format(sessionDate),
                    fontWeight = FontWeight.SemiBold,
                )
                if (book && item.author.isNotBlank()) {
                    Text(item.author, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                Text(item.range(), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (item.passages.isNotEmpty()) {
                Icon(
                    frogIcon(R.drawable.ic_fr_bookmark),
                    stringResource(R.string.fr_saved),
                    Modifier.size(16.dp),
                    tint = colors.primary,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(item.duration(), fontWeight = FontWeight.SemiBold, color = colors.primary)
                Text(item.progress(), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun SessionDetails(
    item: Session,
    onOpenBookReading: (() -> Unit)? = null,
    dismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val reading = onOpenBookReading.takeIf { item.bookId.isNotBlank() }
    FrogSheet(dismiss) { close ->
        SheetQuestion(item.title.ifBlank { stringResource(R.string.fr_sessions) }, item.author.takeIf { it.isNotBlank() }) { close(dismiss) }
        val date = runCatching { LocalDate.parse(item.day).format(sessionDate) }.getOrDefault(item.day)
        Row(
            Modifier.fillMaxWidth().background(colors.sheetControl, sheetRowShape(first = true, last = reading == null))
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(date, fontSize = 15.sp, lineHeight = 19.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
                Text(item.range(), fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.sp, color = colors.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.duration(), fontSize = 15.sp, lineHeight = 19.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Bold, color = colors.primary)
                Text(item.progress(), fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.sp, color = colors.onSurfaceVariant)
            }
        }
        if (reading != null) {
            Spacer(Modifier.height(3.dp))
            SheetRow(R.drawable.ic_fr_chart_column, stringResource(R.string.stats_open_my_reading), { close { dismiss(); reading() } }, last = true)
        }
        for (passage in item.passages) Text(passage, Modifier.padding(top = 14.dp), fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp)
    }
}
