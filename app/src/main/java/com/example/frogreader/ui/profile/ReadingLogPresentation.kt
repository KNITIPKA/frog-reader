package com.example.frogreader.ui.profile

import com.example.frogreader.data.model.ReadingLogDate
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.ReadingStatus
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/** Current progress is observed separately so page turns never rewrite history. */
internal fun readingLogActiveProgress(books: List<Book>): Map<String, Float> = buildMap {
    books.forEach { book ->
        val id = book.activeReadingLogId
        if (id != null && !book.suppressReadingLog && !book.hasFinishedReading && book.status == ReadingStatus.READING) {
            book.progress.fraction.takeIf { it.isFinite() }?.let { put(id, it.coerceIn(0f, 1f)) }
        }
    }
}

/** Historical and abandoned readings never borrow the position of a later reread. */
internal fun readingLogProgressPercent(entry: ReadingLogEntry, activeProgressFraction: Float? = null): Int? {
    if (entry.status == ReadingLogStatus.FINISHED) return null
    val fraction = if (entry.status == ReadingLogStatus.IN_PROGRESS) activeProgressFraction ?: entry.progressFraction
        else entry.progressFraction
    return fraction?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)?.let { (it * 100).roundToInt() }
}

internal enum class ReadingLogRatingVerdict { MASTERPIECE, RECOMMENDED, GOOD_READ, MIXED, NOT_FOR_ME }

internal fun readingLogRatingVerdict(ratingHalfStars: Int): ReadingLogRatingVerdict = when {
    ratingHalfStars >= 10 -> ReadingLogRatingVerdict.MASTERPIECE
    ratingHalfStars >= 8 -> ReadingLogRatingVerdict.RECOMMENDED
    ratingHalfStars >= 6 -> ReadingLogRatingVerdict.GOOD_READ
    ratingHalfStars >= 4 -> ReadingLogRatingVerdict.MIXED
    else -> ReadingLogRatingVerdict.NOT_FOR_ME
}

internal enum class ReadingLogFilter(val status: ReadingLogStatus?) {
    ALL(null), READING(ReadingLogStatus.IN_PROGRESS), FINISHED(ReadingLogStatus.FINISHED), ABANDONED(ReadingLogStatus.ABANDONED);

    fun includes(entry: ReadingLogEntry) = status == null || entry.status == status
}

/** Drag positions belong to the filtered list; repository moves use the complete sorted list. */
internal fun readingLogMoveTarget(
    all: List<ReadingLogEntry>, visible: List<ReadingLogEntry>, sort: ReadingLogSort,
    id: String, visibleTarget: Int,
): Int? {
    if (!readingLogCanMove(visible, sort, id, visibleTarget)) return null
    return all.indexOfFirst { it.id == visible[visibleTarget].id }.takeIf {
        readingLogCanMove(all, sort, id, it)
    }
}

/** Shorten only exact dates: a remembered month or year must keep its real precision. */
/** Dates for a log card. The year is left out while it is the current one. */
internal fun compactReadingLogPeriod(
    entry: ReadingLogEntry,
    locale: Locale = readingLogUiLocale(),
    currentYear: Int = LocalDate.now().year,
): String? {
    val start = entry.startedOn?.takeIf { it.isValid() }
    val end = readingLogEndDate(entry)?.takeIf { it.isValid() }
    val summary = readingLogDateSummary(entry, locale)
    fun ReadingLogDate.short(full: String?) =
        if (day != null && year == currentYear) toLocalDate().format(readingLogDateFormatter("d LLL", locale)) else full
    if (start == null) return end?.short(summary.end)
    if (end == null || start == end) return start.short(summary.start)
    if (start.day != null && end.day != null && start.year == end.year) {
        val first = if (start.month == end.month) start.day.toString()
            else start.toLocalDate().format(readingLogDateFormatter("d LLL", locale))
        val separator = if (start.month == end.month) "–" else " – "
        return "$first$separator${end.short(summary.end)}"
    }
    return "${summary.start} – ${summary.end}"
}
