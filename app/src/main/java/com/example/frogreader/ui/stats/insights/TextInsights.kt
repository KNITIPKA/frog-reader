package com.example.frogreader.ui.stats.insights

import com.example.frogreader.R
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/** How the text itself changes the way it is read. */
internal val textInsights: List<ReaderFacts.() -> Insight?> = listOf(
    ReaderFacts::dialogueSpeed, ReaderFacts::languages, ReaderFacts::mostTalkative,
)

private val ReadPage.spokenShare get() = trace.spoken.toDouble() / trace.words

/** Pages whose text could be looked into, with their pace against the rest of the same book. */
private val ReaderFacts.knownPages get() = relativePace.filter { it.first.trace.sentences > 0 && it.first.trace.words >= 60 }

private fun ReaderFacts.dialogueSpeed(): Insight? {
    // Books with both, so that a talkative easy book is not set against a silent hard one.
    val mixed = knownPages.groupBy { it.first.trace.bookId }.values.mapNotNull { pages ->
        val said = pages.filter { it.first.spokenShare >= .5 }
        val told = pages.filter { it.first.spokenShare <= .1 }
        (said to told).takeIf { said.size >= 8 && told.size >= 8 }
    }
    val one = mixed.flatMap { it.first }
    val other = mixed.flatMap { it.second }
    if (one.size < 25 || other.size < 25) return null
    val difference = clearDifference(one.map { it.second }, other.map { it.second }) ?: return null
    val percent = (abs(exp(difference) - 1) * 100).roundToInt()
    if (percent < 8) return null
    val usual = (one + other).map { it.first.trace.bookId }.distinct().map(paceByBook::getValue).average()
    fun pace(label: Int, pages: List<Pair<ReadPage, Double>>) =
        (usual * exp(pages.map { it.second }.average())).let { Figure.Amount(Phrase(label), wordsPerMinute(it), it) }
    return Insight(
        InsightKind.DIALOGUE_SPEED, surprise(exp(difference), 1.35) * confidence(minOf(one.size, other.size), 25), R.string.insight_dialogue_eyebrow,
        Phrase(if (difference > 0) R.string.insight_dialogue_faster else R.string.insight_dialogue_slower, percent), Phrase(R.string.insight_hour_speed_note),
        Figure.SaidAndTold(pace(R.string.insight_dialogue_said, one), pace(R.string.insight_dialogue_told, other)),
    )
}

private fun ReaderFacts.languages(): Insight? {
    val known = pages.groupBy { page -> books[page.trace.bookId]?.language?.let(Locale::forLanguageTag)?.language.orEmpty() }
        .filterKeys { it.isNotEmpty() && it !in Unspaced }
        .filterValues { read -> read.sumOf { it.trace.words } >= 3_000 }
        .entries.sortedByDescending { (_, read) -> read.sumOf { it.trace.words } }.take(2)
    if (known.size < 2) return null
    fun name(tag: String) = Locale.forLanguageTag(tag).getDisplayLanguage(Locale.ENGLISH)
    // Each under the name it has for itself.
    fun own(tag: String) = Locale.forLanguageTag(tag).let { it.getDisplayLanguage(it).replaceFirstChar { first -> first.titlecase(it) } }
    fun pace(part: Map.Entry<String, List<ReadPage>>) = (part.value.sumOf { it.trace.words } / part.value.sumOf { it.minutes })
        .let { Figure.Amount(Phrase(R.string.insight_value, own(part.key)), wordsPerMinute(it), it) }
    return Insight(
        InsightKind.LANGUAGES, .9 * confidence(known.last().value.sumOf { it.trace.words }, 4_000), R.string.insight_languages_eyebrow,
        Phrase(R.string.insight_languages_title, name(known[0].key), name(known[1].key)), null,
        Figure.Tongues(pace(known[0]), pace(known[1])),
    )
}

private fun ReaderFacts.mostTalkative(): Insight? {
    val shares = pages.filter { it.trace.sentences > 0 && it.trace.bookId in books }.groupBy { it.trace.bookId }
        .mapValues { (_, read) -> read.sumOf { it.trace.spoken } to read.sumOf { it.trace.words } }
        .filterValues { (_, words) -> words >= 4_000 }
    val (bookId, most) = shares.maxByOrNull { (_, count) -> count.first.toDouble() / count.second } ?: return null
    val others = shares.filterKeys { it != bookId }.values
    if (others.isEmpty()) return null
    val share = most.first.toDouble() / most.second
    val usual = others.sumOf { it.first }.toDouble() / others.sumOf { it.second }
    if (share < .2 || share < usual * 1.4) return null
    return Insight(
        InsightKind.MOST_TALKATIVE, surprise(share / usual.coerceAtLeast(.05), 4.0) * confidence(most.second, 4_000), R.string.insight_talk_eyebrow,
        Phrase(R.string.insight_talk_title, title(bookId).orEmpty(), (share * 100).roundToInt()), Phrase(R.string.insight_talk_note, (usual * 100).roundToInt()),
        Figure.Talk(share.toFloat()), bookId,
    )
}

/** Written without spaces, so their words are not counted the way others are. */
private val Unspaced = setOf("ja", "zh", "th", "lo", "km", "my")
