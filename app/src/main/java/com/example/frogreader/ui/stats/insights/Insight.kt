package com.example.frogreader.ui.stats.insights

import androidx.compose.runtime.Immutable
import com.example.frogreader.R
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.FolderColor
import java.time.LocalDate

/** What a card is about. Two cards of one topic rarely say twice as much. */
internal enum class InsightTopic(val color: FolderColor) {
    HOURS(FolderColor.BLUE), SITTINGS(FolderColor.SAGE), PACE(FolderColor.AMBER), BOOKS(FolderColor.VIOLET),
    FOCUS(FolderColor.SAGE), MARKS(FolderColor.ROSE), MEMORY(FolderColor.ROSE),
}

/**
 * Every fact the app knows how to find. Names are stored with the days a card was seen, so they stay as they are.
 * [charm] is how much a reader enjoys learning it, before anything is known about this one.
 */
internal enum class InsightKind(
    val topic: InsightTopic,
    val charm: Double,
    /** News of a day or two rather than a habit: it goes first and does not wear out, since it is a different one each time. */
    val news: Boolean = false,
) {
    NEW_RECORD(InsightTopic.MEMORY, 1.5, news = true),
    HOUR_SHIFT(InsightTopic.HOURS, 1.0),
    USUAL_HOUR(InsightTopic.HOURS, .9),
    PAST_MIDNIGHT(InsightTopic.HOURS, .85),
    DAY_AND_NIGHT_BOOKS(InsightTopic.HOURS, .85),
    DAY_AND_NIGHT_THEMES(InsightTopic.HOURS, .55),
    USUAL_SITTING(InsightTopic.SITTINGS, .6),
    SITTINGS_CHANGE(InsightTopic.SITTINGS, .85),
    LONGEST_SITTING(InsightTopic.SITTINGS, .8),
    CHAPTERS_IN_ROW(InsightTopic.SITTINGS, .85),
    LAST_SITTING(InsightTopic.SITTINGS, .6),
    SPEED(InsightTopic.PACE, .85),
    SPEED_BY_BOOK(InsightTopic.PACE, .95),
    SPEED_BY_HOUR(InsightTopic.PACE, 1.0),
    WARM_UP(InsightTopic.PACE, 1.0),
    LAST_FIFTH(InsightTopic.PACE, 1.0),
    HELD_CHAPTER(InsightTopic.PACE, .95),
    WORDS_READ(InsightTopic.PACE, .7),
    DIALOGUE_SPEED(InsightTopic.PACE, 1.0),
    LANGUAGES(InsightTopic.PACE, .85),
    BEST_DAY_WITH_BOOK(InsightTopic.BOOKS, .85),
    BOOKS_AT_ONCE(InsightTopic.BOOKS, .7),
    QUICKEST_OR_LONGEST(InsightTopic.BOOKS, .8),
    BETWEEN_BOOKS(InsightTopic.BOOKS, .75),
    WHERE_DROPPED(InsightTopic.BOOKS, .85),
    MOST_READ_AUTHOR(InsightTopic.BOOKS, .6),
    MOST_TALKATIVE(InsightTopic.BOOKS, .85),
    BOOK_TOOK_OFF(InsightTopic.BOOKS, 1.0),
    CHAPTER_EDGE(InsightTopic.FOCUS, 1.0),
    UNBROKEN(InsightTopic.FOCUS, .8),
    TURNING_BACK(InsightTopic.FOCUS, .95),
    LOOKED_UP(InsightTopic.MARKS, .8),
    MARKING_HOURS(InsightTopic.MARKS, .9),
    MOST_MARKED(InsightTopic.MARKS, .7),
    ON_THIS_DAY(InsightTopic.MEMORY, 1.4, news = true),
    COMEBACK(InsightTopic.MEMORY, .9),
    NEARLY_THERE(InsightTopic.MEMORY, .85),
    SITTINGS_LEFT(InsightTopic.MEMORY, .85),
}

/** Words of a card before they become a string: a resource and what goes into it. */
internal data class Phrase(val res: Int, val args: List<Any> = emptyList(), val quantity: Int? = null) {
    constructor(res: Int, vararg args: Any) : this(res, args.toList())

    /** Reading time in the words of the rest of Statistics. */
    data class Time(val seconds: Long)

    companion object {
        fun count(res: Int, quantity: Int, vararg args: Any): Phrase = Phrase(res = res, args = listOf<Any>(quantity) + args, quantity = quantity)
    }
}

/** How much room a picture takes. */
internal enum class Frame {
    /** Under the words, over the whole width. */
    WIDE,
    /** Beside the words. */
    SIDE,
    /** Beside the words, or above them when two such cards share a row. */
    SMALL,
}

/** The picture of a card. Each shows its own thing, so that a card is recognised before it is read. */
@Immutable
internal sealed class Figure(val frame: Frame) {
    val hasScene: Boolean
        get() = this is Sky || this is DayAndNight || this is OneGo || this is Peaks ||
            this is Race || this is LeftAt || this is Return

    /** The sky at these minutes of the day. With two of them the first came before, or lost. */
    data class Sky(val views: List<View>, val moved: Boolean = false) : Figure(Frame.WIDE) {
        data class View(val minute: Int, val value: Phrase, val label: Phrase? = null)
    }
    /** A star for each night while they fit. */
    data class Nights(val count: Int) : Figure(Frame.SMALL)
    data class DayAndNight(val dayBook: String, val nightBook: String) : Figure(Frame.WIDE)
    data class TwoPages(val day: AppTheme, val night: AppTheme) : Figure(Frame.SMALL)
    /** Elapsed minutes on a stopwatch. */
    data class Watch(val seconds: Long) : Figure(Frame.SMALL)
    data class Watches(val before: Amount, val now: Amount) : Figure(Frame.WIDE)
    /** The book under the sky of one sitting, from its first minute of the day. */
    data class OneGo(val from: Int, val minutes: Int) : Figure(Frame.WIDE)
    data class Peaks(val before: Amount, val now: Amount) : Figure(Frame.WIDE)
    data class Chapters(val count: Int) : Figure(Frame.SIDE)
    /** The book above a bar of how much of it was read. */
    data class CoverBar(val part: Float) : Figure(Frame.SIDE)
    /** The book beside a leaf of the calendar. */
    data class CoverDay(val day: LocalDate) : Figure(Frame.SIDE)
    /** The book beside a watch. */
    data class CoverWatch(val seconds: Long) : Figure(Frame.SIDE)
    data class Photo(val day: Phrase) : Figure(Frame.SIDE)
    data class Dial(val wordsPerMinute: Int) : Figure(Frame.SMALL)
    data class Race(val slow: Runner, val fast: Runner) : Figure(Frame.WIDE) {
        data class Runner(val bookId: String, val pace: Double)
    }
    data class SaidAndTold(val said: Amount, val told: Amount) : Figure(Frame.WIDE)
    data class Tongues(val first: Amount, val second: Amount) : Figure(Frame.WIDE)
    data class Paces(val first: Amount, val later: Amount) : Figure(Frame.WIDE)
    /** Relative reading speed measured separately for each fifth of the same books. */
    data class Fifths(val speeds: List<Double>, val faster: Boolean, val times: Phrase) : Figure(Frame.WIDE)
    data class ChapterPage(val title: String) : Figure(Frame.SIDE)
    /** A whole shelf, for more books than fit into a corner. */
    data class LongShelf(val books: Int) : Figure(Frame.WIDE)
    /** A page on which one chapter ends, a bookmark lies and the next one begins. */
    data object ChapterBreak : Figure(Frame.SIDE)
    data class Ring(val part: Float) : Figure(Frame.SMALL)
    data object TurnedBack : Figure(Frame.SIDE)
    data object Lens : Figure(Frame.SMALL)
    data class Tabs(val count: Int) : Figure(Frame.SIDE)
    data class LeftAt(val part: Float) : Figure(Frame.WIDE)
    data class Shelf(val books: Int) : Figure(Frame.SMALL)
    data class Covers(val bookIds: List<String>) : Figure(Frame.WIDE)
    data class Days(val days: Int, val usual: Int) : Figure(Frame.WIDE)
    data class Gap(val days: Int) : Figure(Frame.SMALL)
    data class Talk(val part: Float) : Figure(Frame.SIDE)
    data class Return(val days: Phrase) : Figure(Frame.WIDE)
    /** Two parts of one book and how long each took. */
    data class Stretches(val first: Amount, val rest: Amount) : Figure(Frame.WIDE)
    /** Actual progress and the estimated minutes in each remaining sitting. */
    data class Finish(val progress: Float, val minutes: List<Int>) : Figure(Frame.SIDE)

    /** A number with its name, and how large it is beside the other one. */
    data class Amount(val label: Phrase, val value: Phrase, val size: Double)
}

/**
 * One fact about the reader. It says what happened and never why.
 * [strength] is 0..1: how far it is from the ordinary and how much reading stands behind it.
 */
internal data class Insight(
    val kind: InsightKind,
    val strength: Double,
    val eyebrow: Int,
    val title: Phrase,
    val note: Phrase?,
    val figure: Figure,
    /** The card leads to this book. */
    val bookId: String? = null,
)

/** Parts of the day as Statistics has always divided it. */
internal enum class DayPart(val hours: Set<Int>, val middle: Int, val within: Int, val label: Int) {
    MORNING((5..11).toSet(), 8 * 60, R.string.insight_in_the_morning, R.string.stats_window_morning),
    AFTERNOON((12..16).toSet(), 14 * 60, R.string.insight_in_the_afternoon, R.string.stats_window_afternoon),
    EVENING((17..21).toSet(), 19 * 60 + 30, R.string.insight_in_the_evening, R.string.stats_window_evening),
    NIGHT(setOf(22, 23, 0, 1, 2, 3, 4), 23 * 60 + 59, R.string.insight_late_at_night, R.string.stats_window_late_night),
    ;

    companion object {
        fun of(hour: Int): DayPart = entries.first { hour in it.hours }
    }
}
