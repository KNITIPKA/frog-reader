package com.example.frogreader.ui.stats.insights

import com.example.frogreader.data.db.InsightView
import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal val everyDetector: List<ReaderFacts.() -> Insight?> = habitInsights + paceInsights + textInsights + bookInsights

/** Asks every detector and keeps the few facts most worth telling today. */
internal fun ReaderFacts.findInsights(limit: Int = 6): List<Insight> {
    val found = everyDetector.mapNotNull { detect ->
        // One detector that trips over odd data must not take the whole page with it.
        runCatching { detect() }.getOrNull()
    }
    return chooseInsights(found, history.views, today, limit)
}

/**
 * Greedy, because the worth of a card depends on those already chosen: a second card about the same thing or the same
 * book tells less, a third tells nothing. The order is the same all day; what was seen for days gives way to the rest.
 */
internal fun chooseInsights(found: List<Insight>, views: Map<String, InsightView>, today: LocalDate, limit: Int): List<Insight> {
    val liked = InsightTopic.entries.associateWith { topic ->
        InsightKind.entries.filter { it.topic == topic }.sumOf { views[it.name]?.opened ?: 0 }
    }
    val worth = found.filter { it.strength >= Faintest }.associateWith { insight ->
        insight.strength * insight.kind.charm * (if (insight.kind.news) 1.0 else freshness(views[insight.kind.name], today)) *
            (1 + .08 * (liked[insight.kind.topic] ?: 0).coerceAtMost(3))
    }
    val left = worth.keys.toMutableList()
    val chosen = mutableListOf<Insight>()
    while (left.isNotEmpty() && chosen.size < limit) {
        val next = left.maxBy { insight ->
            val sameTopic = chosen.count { it.kind.topic == insight.kind.topic }
            val sameBook = insight.bookId != null && chosen.any { it.bookId == insight.bookId }
            // Two alike pictures look like one card shown twice.
            val alike = chosen.any { it.figure::class == insight.figure::class }
            worth.getValue(insight) * (if (sameTopic == 1) .7 else 1.0) * (if (sameBook) .8 else 1.0) * (if (alike) .5 else 1.0)
        }
        left -= next
        chosen += next
        left.removeAll { insight -> chosen.count { it.kind.topic == insight.kind.topic } >= MostOfTopic }
    }
    return chosen
}

/**
 * Rows of the page, from the chosen order. The first card is the one to be seen, so it is never a small one; a small
 * card is joined by the next small one, wherever that stood.
 */
internal fun insightRows(chosen: List<Insight>): List<List<Insight>> {
    val left = chosen.toMutableList()
    val rows = mutableListOf<List<Insight>>()
    left.firstOrNull { it.figure.frame != Frame.SMALL }?.let { rows += listOf(it); left -= it }
    while (left.isNotEmpty()) {
        val card = left.removeAt(0)
        val mate = if (card.figure.frame == Frame.SMALL) left.firstOrNull { it.figure.frame == Frame.SMALL } else null
        if (mate != null) left -= mate
        rows += listOfNotNull(card, mate)
    }
    return rows
}

/** 1 for a card not seen lately. Today does not count, so the page does not change while it is looked at. */
internal fun freshness(view: InsightView?, today: LocalDate): Double {
    val last = view?.let { runCatching { LocalDate.parse(it.lastDay) }.getOrNull() } ?: return 1.0
    val ago = ChronoUnit.DAYS.between(last, today)
    if (ago >= ForgottenAfter) return 1.0
    val days = view.days - if (ago <= 0L) 1 else 0
    return Math.pow(FadePerDay, days.coerceIn(0, 6).toDouble())
}

private const val Faintest = .12
private const val MostOfTopic = 2
private const val ForgottenAfter = 14L
private const val FadePerDay = .84
