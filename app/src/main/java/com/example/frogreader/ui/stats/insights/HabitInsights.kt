package com.example.frogreader.ui.stats.insights

import com.example.frogreader.R
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.db.ReadingInterval
import com.example.frogreader.data.db.TraceKind
import java.time.Instant
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/** When and for how long the reader reads. */
internal val habitInsights: List<ReaderFacts.() -> Insight?> = listOf(
    ReaderFacts::usualHour, ReaderFacts::pastMidnight, ReaderFacts::dayAndNightBooks,
    ReaderFacts::dayAndNightThemes, ReaderFacts::usualSitting, ReaderFacts::sittingsChange, ReaderFacts::longestSitting,
    ReaderFacts::chaptersInRow, ReaderFacts::hourShift, ReaderFacts::newRecord, ReaderFacts::lastSitting,
)

internal fun clock(minuteOfDay: Int): String = minuteOfDay.mod(DayMinutes).let { "%02d:%02d".format(Locale.ENGLISH, it / 60, it % 60) }

internal const val DayMinutes = 24 * 60

/** The hour in which most sittings begin, with how many of them do. */
internal fun ReaderFacts.busiestHour(among: List<Sitting> = recentSittings(90)): Pair<Int, Int>? {
    val starts = among.map { it.startMinute }
    // Of equally good hours the last one, which begins right where the reading does.
    val from = (DayMinutes - 10 downTo 0 step 10).maxByOrNull { from -> starts.count { (it - from).mod(DayMinutes) < 60 } } ?: return null
    val inside = starts.count { (it - from).mod(DayMinutes) < 60 }
    return (from to inside).takeIf { inside > 0 }
}

private fun ReaderFacts.usualHour(): Insight? {
    // The mean of an old hour and a new one would be neither.
    if (hourShift() != null) return null
    val recent = recentSittings(90)
    val (from, inside) = busiestHour() ?: return null
    val share = inside.toDouble() / recent.size
    // Of sixteen waking hours any one would get a sixteenth.
    if (inside < 5 || share < .3 || recent.mapTo(HashSet()) { it.day }.size < 5) return null
    return Insight(
        InsightKind.USUAL_HOUR, surprise(share * 16, 12.0) * confidence(recent.size, 8), R.string.insight_hour_eyebrow,
        Phrase(R.string.insight_hour_title),
        Phrase(R.string.insight_hour_note, inside, recent.size, clock(from), clock(from + 60)),
        Figure.Sky(listOf(Figure.Sky.View(from + 30, Phrase(R.string.insight_value, clock(from + 30))))),
    )
}

private fun ReaderFacts.pastMidnight(): Insight? {
    val late = sittings.filter { it.end.hour < 4 || it.start.hour < 4 }
    // A night belongs to the evening it began with.
    val nights = late.mapTo(HashSet()) { it.start.minusHours(4).toLocalDate() }.size
    if (nights < 3) return null
    val latest = late.maxBy { if (it.end.hour < 12) it.end.hour * 60 + it.end.minute else 0 }
    val name = title(latest.bookId)
    val time = clock(latest.end.hour * 60 + latest.end.minute)
    return Insight(
        InsightKind.PAST_MIDNIGHT, surprise(1 + late.size.toDouble() / sittings.size * 6, 3.0) * confidence(nights, 3), R.string.insight_midnight_eyebrow,
        Phrase.count(R.plurals.insight_midnight_title, nights),
        if (name != null) Phrase(R.string.insight_midnight_note_book, time, name) else Phrase(R.string.insight_midnight_note, time),
        Figure.Nights(nights),
    )
}

private fun ReaderFacts.dayAndNightBooks(): Insight? {
    val recent = recentSittings(120)
    val (byDay, late) = recent.partition { it.start.hour in 6..17 }
    fun favourite(part: List<Sitting>) = part.groupBy { it.bookId }.mapValues { (_, all) -> all.sumOf { it.seconds } }.maxByOrNull { it.value }
    val day = favourite(byDay) ?: return null
    val night = favourite(late) ?: return null
    if (day.key == night.key || day.value < 30 * 60 || night.value < 30 * 60 || day.key !in books || night.key !in books) return null
    // Each belongs to its part of the day, rather than being read a little more in it.
    fun faithful(bookId: String, seconds: Long) = seconds.toDouble() / recent.filter { it.bookId == bookId }.sumOf { it.seconds }
    val faith = minOf(faithful(day.key, day.value), faithful(night.key, night.value))
    if (faith < .65) return null
    return Insight(
        InsightKind.DAY_AND_NIGHT_BOOKS, faith * confidence(minOf(day.value, night.value) / 60, 45), R.string.insight_moods_eyebrow,
        Phrase(R.string.insight_moods_title), null,
        Figure.DayAndNight(day.key, night.key),
    )
}

private fun ReaderFacts.dayAndNightThemes(): Insight? {
    val looks = traces.filter { it.kind == TraceKind.LOOK.name && it.detail != null }
    val (day, night) = looks.partition { Instant.ofEpochMilli(it.at).atZone(zone).hour in 6..17 }
    if (day.size < 5 || night.size < 5) return null
    fun usual(part: List<com.example.frogreader.data.db.ReadingTrace>) = part.groupingBy { it.detail }.eachCount().maxBy { it.value }
    val (byDay, days) = usual(day)
    val (byNight, nights) = usual(night)
    val steady = minOf(days.toDouble() / day.size, nights.toDouble() / night.size)
    val dayName = themeName(byDay) ?: return null
    val nightName = themeName(byNight) ?: return null
    if (byDay == byNight || steady < .7) return null
    return Insight(
        InsightKind.DAY_AND_NIGHT_THEMES, steady * confidence(looks.size, 15), R.string.insight_themes_eyebrow,
        Phrase(R.string.insight_themes_title, Phrase(dayName), Phrase(nightName)),
        (steady * 100).roundToInt().let { if (it == 100) Phrase(R.string.insight_themes_always) else Phrase(R.string.insight_themes_note, it) },
        Figure.TwoPages(AppTheme.valueOf(byDay!!), AppTheme.valueOf(byNight!!)),
    )
}

private fun themeName(stored: String?): Int? = when (stored) {
    "WHITE" -> R.string.theme_light
    "SEPIA" -> R.string.theme_beige
    "DUSK" -> R.string.theme_dusk
    "OLED" -> R.string.theme_midnight
    else -> null
}

private fun ReaderFacts.usualSitting(): Insight? {
    val recent = recentSittings(60).filter { it.seconds >= 180 }
    val usual = recent.map { it.seconds.toDouble() }.median() ?: return null
    if (recent.size < 8) return null
    val near = recent.count { it.seconds in (usual * .7).toLong()..(usual * 1.3).toLong() }
    val share = near.toDouble() / recent.size
    if (share < .45) return null
    return Insight(
        InsightKind.USUAL_SITTING, share * confidence(recent.size, 12), R.string.insight_sitting_eyebrow,
        Phrase(R.string.insight_sitting_title, Phrase.Time(usual.toLong())), Phrase(R.string.insight_sitting_note, near, recent.size),
        Figure.Watch(usual.toLong()),
    )
}

private fun ReaderFacts.sittingsChange(): Insight? {
    val (recent, before) = recentSittings(120).filter { it.seconds >= 180 }.partition { daysAgo(it.day) < 30 }
    if (recent.size < 8 || before.size < 8) return null
    val now = recent.map { it.seconds.toDouble() }.median() ?: return null
    val then = before.map { it.seconds.toDouble() }.median() ?: return null
    val ratio = now / then
    if (ratio in .8..1.25) return null
    clearDifference(recent.map { kotlin.math.ln(it.seconds.toDouble()) }, before.map { kotlin.math.ln(it.seconds.toDouble()) }) ?: return null
    return Insight(
        InsightKind.SITTINGS_CHANGE, surprise(ratio, 2.0) * confidence(minOf(recent.size, before.size), 8), R.string.insight_change_eyebrow,
        Phrase(if (ratio > 1) R.string.insight_change_longer else R.string.insight_change_shorter), null,
        Figure.Watches(
            Figure.Amount(Phrase(R.string.insight_change_before), Phrase(R.string.insight_value, Phrase.Time(then.toLong())), then),
            Figure.Amount(Phrase(R.string.insight_change_now), Phrase(R.string.insight_value, Phrase.Time(now.toLong())), now),
        ),
    )
}

private fun ReaderFacts.longestSitting(): Insight? {
    val longest = sittings.maxByOrNull { it.seconds } ?: return null
    val usual = sittings.map { it.seconds.toDouble() }.median() ?: return null
    if (sittings.size < 6 || longest.seconds < 40 * 60 || longest.seconds < usual * 2) return null
    val name = title(longest.bookId) ?: return null
    return Insight(
        InsightKind.LONGEST_SITTING, surprise(longest.seconds / usual, 6.0) * confidence(sittings.size, 8), R.string.insight_longest_eyebrow,
        Phrase(R.string.insight_longest_title, Phrase.Time(longest.seconds), name),
        Phrase(R.string.insight_longest_note, longest.day.format(longDay)),
        Figure.OneGo(longest.startMinute, (longest.end.hour * 60 + longest.end.minute - longest.startMinute).mod(24 * 60)), longest.bookId,
    )
}

private fun ReaderFacts.chaptersInRow(): Insight? {
    val best = visits.maxByOrNull { it.chapters } ?: return null
    val usual = visits.filter { it.chapters > 0 }.map { it.chapters.toDouble() }.median() ?: return null
    if (best.chapters < 4 || visits.size < 5 || best.chapters < usual * 2) return null
    val name = title(best.bookId) ?: return null
    val day = Instant.ofEpochMilli(best.traces.first().at).atZone(zone).toLocalDate()
    return Insight(
        InsightKind.CHAPTERS_IN_ROW, surprise(best.chapters / usual, 5.0) * confidence(visits.size, 6), R.string.insight_row_eyebrow,
        Phrase.count(R.plurals.insight_row_title, best.chapters), Phrase(R.string.insight_book_and_day, name, day.format(longDay)),
        Figure.Chapters(best.chapters), best.bookId,
    )
}

private fun ReaderFacts.hourShift(): Insight? {
    val (recent, before) = recentSittings(120).partition { daysAgo(it.day) < 30 }
    if (recent.size < 10 || before.size < 10) return null
    val (now, nowInside) = busiestHour(recent) ?: return null
    val (then, thenInside) = busiestHour(before) ?: return null
    if (nowInside < recent.size * .4 || thenInside < before.size * .4) return null
    val apart = (now - then).mod(DayMinutes).let { minOf(it, DayMinutes - it) }
    if (apart < 60) return null
    return Insight(
        InsightKind.HOUR_SHIFT, (.5 + apart / 360.0).coerceAtMost(1.0) * confidence(minOf(recent.size, before.size), 6), R.string.insight_shift_eyebrow,
        Phrase(R.string.insight_shift_title), null,
        Figure.Sky(
            listOf(then, now).zip(listOf(R.string.insight_change_before, R.string.insight_change_now)) { minute, label ->
                Figure.Sky.View(minute, Phrase(R.string.insight_value, clock(minute)), Phrase(label))
            }, moved = true,
        ),
    )
}

/** The longest day of reading so far, told while it is still news. */
private fun ReaderFacts.newRecord(): Insight? {
    val days = sittings.groupBy { it.day }.mapValues { (_, all) -> all.sumOf { it.seconds } }
    val (day, seconds) = days.maxByOrNull { it.value } ?: return null
    val before = days.filterKeys { it < day }
    val best = before.maxByOrNull { it.value } ?: return null
    if (before.size < 7 || daysAgo(day) !in 0..2 || seconds < 30 * 60 || seconds < best.value * 1.1) return null
    fun day(day: LocalDate, seconds: Long) =
        Figure.Amount(Phrase(R.string.insight_value, day.format(longDay)), Phrase(R.string.insight_value, Phrase.Time(seconds)), seconds.toDouble())
    return Insight(
        InsightKind.NEW_RECORD, .9, R.string.insight_record_eyebrow, Phrase(R.string.insight_record_title), null, Figure.Peaks(day(best.key, best.value), day(day, seconds)),
    )
}

/** Quiet, but true from the very first evening, when there are no habits to speak of. */
private fun ReaderFacts.lastSitting(): Insight? {
    val last = visits.maxByOrNull { it.traces.last().at } ?: return null
    val read = pages.filter { it.trace.bookId == last.bookId && it.trace.at in last.traces.first().at..last.traces.last().at }
    val words = read.sumOf { it.trace.words.toLong() }
    if (words < 500) return null
    val seconds = (read.sumOf { it.minutes } * 60).toLong().coerceAtLeast(60)
    return Insight(
        InsightKind.LAST_SITTING, .3, R.string.insight_last_eyebrow,
        Phrase(R.string.insight_last_title, grouped(roundedWords(words)), Phrase.Time(seconds)),
        Phrase(R.string.insight_last_note, title(last.bookId) ?: return null), Figure.CoverWatch(seconds), last.bookId.takeIf { it in books } ?: return null,
    )
}

internal fun List<ReadingInterval>.progressMade(): Double = sumOf { (it.final - it.initial).toDouble() }
