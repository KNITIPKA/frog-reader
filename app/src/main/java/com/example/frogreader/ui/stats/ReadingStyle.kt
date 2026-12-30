package com.example.frogreader.ui.stats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.ReadingStats
import com.example.frogreader.data.db.ReadingInterval
import com.example.frogreader.ui.stats.insights.Phrase
import com.example.frogreader.ui.stats.insights.Sitting
import com.example.frogreader.ui.stats.insights.median
import com.example.frogreader.ui.stats.insights.shortTitle
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What a reader is called in Profile and Statistics. Every name is earned by one number, which stands under it. */
internal enum class ReadingStyle(val title: Int) {
    FIRST_PAGES(R.string.style_first_pages),
    NIGHT_OWL(R.string.style_night_owl),
    EARLY_BIRD(R.string.style_early_bird),
    WEEKEND_VOYAGER(R.string.profile_style_weekend),
    DEEP_DIVER(R.string.style_deep_diver),
    STEADY_FLAME(R.string.style_steady_flame),
    MANY_WORLDS(R.string.style_many_worlds),
    SPRINT_READER(R.string.profile_style_sprint),
    ONE_AT_A_TIME(R.string.style_one_at_a_time),
    ONE_MORE_CHAPTER(R.string.profile_style_chapter),
    ANYTIME_READER(R.string.style_anytime),
}

internal data class StyleOfReader(val style: ReadingStyle, val note: Phrase)

/** Days a style is judged by. They end with the last day of reading, so a holiday from books changes nothing. */
internal const val StyleDays = 28

/**
 * The rarer way of reading wins, so that nobody gets a name that would suit everybody.
 * [rows] are the last [StyleDays] days, [daysRead] is how many days were read on altogether, also before sessions were kept.
 */
internal fun styleOf(rows: List<ReadingInterval>, daysRead: Int, zone: ZoneId, title: (bookId: String) -> String?): StyleOfReader {
    val sittings = rows.groupBy { it.session }.values.map { Sitting(it.first().bookId, it.sortedBy(ReadingInterval::started), zone) }
        .filter { it.seconds >= 60 }
    val total = sittings.sumOf { it.seconds }.toDouble()
    val days = sittings.flatMapTo(HashSet()) { sitting -> sitting.parts.map { it.day } }.sorted()
    if (days.size < 3 || sittings.size < 4) return when {
        daysRead >= 3 -> StyleOfReader(ReadingStyle.ANYTIME_READER, Phrase.count(R.plurals.style_days_note, daysRead))
        sittings.isNotEmpty() -> StyleOfReader(ReadingStyle.FIRST_PAGES, Phrase.count(R.plurals.style_first_note, sittings.size))
        else -> StyleOfReader(ReadingStyle.FIRST_PAGES, Phrase(R.string.style_new_note))
    }
    val hours = readingRhythm(rows, zone).hours
    fun during(vararg range: Int) = range.sumOf { hours[it] } / hours.sum().coerceAtLeast(1).toDouble()
    fun within(length: (Long) -> Boolean) = sittings.filter { length(it.seconds) }.sumOf { it.seconds } / total
    fun part(style: ReadingStyle, note: Int, share: Double) = StyleOfReader(style, Phrase(note, (share * 100).roundToInt()))

    val night = during(23, 0, 1, 2, 3)
    val early = during(4, 5, 6, 7, 8)
    val evening = during(18, 19, 20, 21, 22)
    val weekend = rows.filter { LocalDate.parse(it.day).dayOfWeek.value >= 6 }.sumOf { it.seconds } / rows.sumOf { it.seconds }.toDouble()
    val long = within { it >= 60 * 60 }
    val short = within { it < 15 * 60 }
    val books = sittings.groupBy { it.bookId }.mapValues { (_, all) -> all.sumOf { it.seconds } / total }
    val favourite = books.maxBy { it.value }
    val shared = books.values.count { it >= .15 }
    // A few days in a row may all fall on a weekend or on one book.
    val knownForLong = ChronoUnit.DAYS.between(LocalDate.parse(days.first()), LocalDate.parse(days.last())) >= 13
    return when {
        night >= .5 -> part(ReadingStyle.NIGHT_OWL, R.string.style_night_note, night)
        early >= .5 -> part(ReadingStyle.EARLY_BIRD, R.string.style_early_note, early)
        knownForLong && weekend > .5 -> part(ReadingStyle.WEEKEND_VOYAGER, R.string.style_weekend_note, weekend)
        long >= .5 -> part(ReadingStyle.DEEP_DIVER, R.string.style_deep_note, long)
        days.size >= 25 -> StyleOfReader(ReadingStyle.STEADY_FLAME, Phrase(R.string.style_steady_note, days.size, StyleDays))
        knownForLong && shared >= 3 && favourite.value <= .5 -> StyleOfReader(ReadingStyle.MANY_WORLDS, Phrase(R.string.style_many_note, shared))
        short >= .5 -> part(ReadingStyle.SPRINT_READER, R.string.style_sprint_note, short)
        knownForLong && days.size >= 8 && favourite.value >= .9 -> title(favourite.key)?.let {
            StyleOfReader(ReadingStyle.ONE_AT_A_TIME, Phrase(R.string.style_one_note, (favourite.value * 100).roundToInt(), shortTitle(it)))
        }
        else -> null
    } ?: if (evening >= .5) part(ReadingStyle.ONE_MORE_CHAPTER, R.string.style_evening_note, evening)
    else StyleOfReader(ReadingStyle.ANYTIME_READER, Phrase(R.string.style_anytime_note, Phrase.Time(sittings.map { it.seconds.toDouble() }.median()!!.toLong())))
}

/** The name found last, so that it is there from the first frame wherever it is shown next. */
@Volatile private var latest: StyleOfReader? = null

/**
 * Null until it is known. Only days that are over count: a few minutes today cannot change
 * the name, and reading does not start the count anew.
 */
@Composable
internal fun rememberReadingStyle(stats: ReadingStats, today: LocalDate): StyleOfReader? {
    val repo = (LocalContext.current.applicationContext as? FrogReaderApp)?.bookRepository
    val past = remember(stats, today) { stats.dailySeconds.filter { (day, seconds) -> seconds > 0 && day < today.toString() } }
    var style by remember(repo) { mutableStateOf(latest) }
    LaunchedEffect(repo, past) {
        if (repo == null) return@LaunchedEffect
        val found = historyQuery {
            withContext(Dispatchers.Default) {
                val last = past.keys.maxOrNull()?.let(LocalDate::parse) ?: today
                repo.awaitLoaded()
                val rows = repo.readingIntervals(last.minusDays(StyleDays - 1L), last)
                styleOf(rows, past.size, ZoneId.systemDefault()) { id -> repo.booksIncludingArchived.value.firstOrNull { it.id == id }?.title }
            }
        }
        latest = found
        style = found
    }
    return style
}
