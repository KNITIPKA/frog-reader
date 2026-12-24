package com.example.frogreader.ui.stats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.ReadingStats
import com.example.frogreader.data.db.BookReadingTime
import com.example.frogreader.data.db.ReadingInterval
import com.example.frogreader.data.model.Book
import java.io.File
import java.lang.ref.SoftReference
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Everything Statistics takes from the session history, read once for all three tabs. */
internal data class StatsHistory(
    val sessions: List<Session> = emptyList(),
    val books: Map<String, Book> = emptyMap(),
    val covers: Map<String, File?> = emptyMap(),
    val overview: OverviewInsightsData = OverviewInsightsData(),
    /** Off in previews, which have no library behind them. */
    val recorded: Boolean = false,
)

/** What was read last, so opening Statistics again starts with its cards in place. Always read again underneath. */
@Volatile private var latest = SoftReference<StatsHistory>(null)

/** Null until the history is read for the first time. */
@Composable
internal fun rememberStatsHistory(stats: ReadingStats, today: LocalDate): StatsHistory? {
    val repo = (LocalContext.current.applicationContext as? FrogReaderApp)?.bookRepository
    val history = remember(repo) { mutableStateOf(if (repo == null) StatsHistory() else latest.get()) }
    LaunchedEffect(repo, today, stats) {
        if (repo != null) history.value = historyQuery {
            withContext(Dispatchers.Default) {
                repo.awaitLoaded()
                val books = repo.booksIncludingArchived.value.associateBy { it.id }
                val rows = repo.readingIntervals()
                StatsHistory(
                    sessions = sessions(rows, books, byDay = true, repo.sessionMarks()),
                    books = books,
                    covers = books.mapValues { (_, book) -> repo.coverFileFor(book) },
                    overview = overviewInsights(rows.filter { it.day <= today.toString() }, repo.mostRead(today), books),
                    recorded = true,
                )
            }
        }?.also { latest = SoftReference(it) } ?: history.value ?: StatsHistory(recorded = true)
    }
    return history.value
}

internal data class OverviewInsightsData(
    val rhythm: Rhythm? = null,
    val daySplit: DaySplitRhythm? = null,
    val topBooks: List<BookReadingTime> = emptyList(),
    val topBookSessionCount: Int = 0,
    val topBookLongestSession: Long = 0L,
    val pastMidnightCount: Int = 0,
    val lateNightCount: Int = 0,
    val latestNightClock: String? = null,
    val latestNightTopic: String? = null,
    val dayMoodBook: Book? = null,
    val nightMoodBook: Book? = null,
    val savedPassagesTotal: Int = 0,
)

private fun overviewInsights(rows: List<ReadingInterval>, top: List<BookReadingTime>, books: Map<String, Book>): OverviewInsightsData {
    val zone = ZoneId.systemDefault()
    val rhythm = readingRhythm(rows, zone)
    val daySplit = computeDaySplitRhythm(rows, zone)

    val topBookId = top.firstOrNull()?.bookId
    val topBookSessions = if (topBookId != null) {
        rows.asSequence()
            .filter { it.bookId == topBookId }
            .groupBy { it.session }
            .values
            .map { parts -> parts.sumOf { it.seconds } }
    } else emptyList()

    // Compute late-night pull from real sessions
    val bySession = rows.groupBy { it.session }
    var pastMidnight = 0
    var lateCount = 0
    var latestNightScore = -1
    var latestClock: String? = null
    val lateSecondsByBook = mutableMapOf<String, Long>()
    val clockFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).withZone(zone)

    for ((_, parts) in bySession) {
        val lastEnd = Instant.ofEpochMilli(parts.maxOf { it.ended }).atZone(zone)
        val startZ = Instant.ofEpochMilli(parts.minOf { it.started }).atZone(zone)
        val hEnd = lastEnd.hour
        val hStart = startZ.hour
        val isAfterMidnight = hEnd in 0..3 || hStart in 0..3
        val isLateEvening = hEnd >= 22 || hStart >= 22
        if (isAfterMidnight || isLateEvening) {
            lateCount++
            if (isAfterMidnight) pastMidnight++
            val score = (if (hEnd < 5) hEnd + 24 else hEnd) * 60 + lastEnd.minute
            if (score > latestNightScore) {
                latestNightScore = score
                latestClock = clockFmt.format(lastEnd)
            }
            val bId = parts.first().bookId
            lateSecondsByBook[bId] = lateSecondsByBook.getOrDefault(bId, 0L) + parts.sumOf { it.seconds }
        }
    }
    val topLateBook = lateSecondsByBook.maxByOrNull { it.value }?.key?.let { books[it] }
    val lateTopic = topLateBook?.genres?.firstOrNull()?.takeIf { it.isNotBlank() }
        ?: topLateBook?.title

    // Compute daytime (06..17) vs evening/night (18..05) top books
    val dayBookSec = mutableMapOf<String, Long>()
    val nightBookSec = mutableMapOf<String, Long>()
    for (row in rows) {
        val h = Instant.ofEpochMilli(row.started).atZone(zone).hour
        val targetMap = if (h in 6..17) dayBookSec else nightBookSec
        targetMap[row.bookId] = targetMap.getOrDefault(row.bookId, 0L) + row.seconds
    }
    val bestDayId = dayBookSec.maxByOrNull { it.value }?.takeIf { it.value >= 120L }?.key
    val bestNightId = nightBookSec.maxByOrNull { it.value }?.takeIf { it.value >= 120L }?.key
    val dayMood = if (bestDayId != null && bestNightId != null && bestDayId != bestNightId) books[bestDayId] else null
    val nightMood = if (dayMood != null) books[bestNightId] else null

    val savedTotal = books.values.sumOf { it.quotes.size + it.bookmarks.size }

    return OverviewInsightsData(
        rhythm = rhythm,
        daySplit = daySplit,
        topBooks = top,
        topBookSessionCount = topBookSessions.size,
        topBookLongestSession = topBookSessions.maxOrNull() ?: 0L,
        pastMidnightCount = pastMidnight,
        lateNightCount = lateCount,
        latestNightClock = latestClock,
        latestNightTopic = lateTopic,
        dayMoodBook = dayMood,
        nightMoodBook = nightMood,
        savedPassagesTotal = savedTotal,
    )
}
