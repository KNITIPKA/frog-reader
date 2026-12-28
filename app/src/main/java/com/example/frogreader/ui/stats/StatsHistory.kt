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
import com.example.frogreader.ui.stats.insights.Insight
import com.example.frogreader.ui.stats.insights.Phrase
import com.example.frogreader.ui.stats.insights.ReaderFacts
import com.example.frogreader.ui.stats.insights.findInsights
import java.io.File
import java.lang.ref.SoftReference
import java.time.LocalDate
import java.time.ZoneId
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
    val app = LocalContext.current.applicationContext as? FrogReaderApp
    val repo = app?.bookRepository
    val history = remember(repo) { mutableStateOf(if (repo == null) StatsHistory() else latest.get()) }
    LaunchedEffect(repo, today, stats) {
        if (app != null && repo != null) history.value = historyQuery {
            withContext(Dispatchers.Default) {
                repo.awaitLoaded()
                val books = repo.booksIncludingArchived.value.associateBy { it.id }
                val rows = repo.readingIntervals()
                val past = rows.filter { it.day <= today.toString() }
                val facts = ReaderFacts(past, app.readingTraces.history(), books, repo.readingLog.value, today, ZoneId.systemDefault())
                StatsHistory(
                    sessions = sessions(rows, books, byDay = true, repo.sessionMarks()),
                    books = books,
                    covers = books.mapValues { (_, book) -> repo.coverFileFor(book) },
                    overview = overviewInsights(past, repo.mostRead(today), facts),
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
    val savedPassagesTotal: Int = 0,
    /** The facts chosen for today, the most telling one first. */
    val insights: List<Insight> = emptyList(),
)

private fun overviewInsights(rows: List<ReadingInterval>, top: List<BookReadingTime>, facts: ReaderFacts): OverviewInsightsData {
    val topSittings = top.firstOrNull()?.let { book -> facts.sittings.filter { it.bookId == book.bookId } }.orEmpty()
    return OverviewInsightsData(
        rhythm = readingRhythm(rows, facts.zone),
        daySplit = computeDaySplitRhythm(rows, facts.zone),
        topBooks = top,
        topBookSessionCount = topSittings.size,
        topBookLongestSession = topSittings.maxOfOrNull { it.seconds } ?: 0L,
        savedPassagesTotal = facts.books.values.sumOf { it.quotes.size + it.bookmarks.size },
        insights = facts.findInsights(),
    )
}
