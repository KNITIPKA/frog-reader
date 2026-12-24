package com.example.frogreader.ui.library

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import java.util.Locale

internal fun formatSeriesBadge(series: String?, number: Float?): String? {
    val name = series?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val num = number?.let { it.toString().removeSuffix(".0") }?.takeIf { it.isNotBlank() }
    return if (num != null) "$name · #$num" else name
}

internal fun formatLanguageDisplay(code: String, includeCode: Boolean = true): String {
    val trimmed = code.trim()
    if (trimmed.isEmpty()) return ""
    val normalized = if (trimmed.equals("ua", ignoreCase = true)) "uk" else trimmed
    val display = runCatching {
        Locale.forLanguageTag(normalized).getDisplayLanguage(Locale.getDefault())
    }.getOrNull()?.trim().orEmpty()
    return if (display.isNotBlank() && !display.equals(normalized, ignoreCase = true)) {
        val titled = display.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
        }
        if (includeCode) "$titled (${normalized.lowercase(Locale.ROOT)})" else titled
    } else {
        normalized.uppercase(Locale.ROOT)
    }
}

internal fun formatGenreDisplay(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val mapped = Fb2GenreLabels[trimmed.lowercase(Locale.ROOT)]
    if (mapped != null) return mapped
    if ('_' in trimmed && trimmed.all { it.isLowerCase() || it.isDigit() || it == '_' }) {
        val cleaned = trimmed
            .removePrefix("sf_")
            .removePrefix("det_")
            .removePrefix("prose_")
            .removePrefix("love_")
            .removePrefix("adv_")
            .removePrefix("child_")
            .removePrefix("sci_")
            .removePrefix("nonf_")
            .replace('_', ' ')
            .trim()
        if (cleaned.isNotEmpty()) {
            return cleaned.replaceFirstChar { it.titlecase(Locale.ROOT) }
        }
    }
    return trimmed
}

private val Fb2GenreLabels = mapOf(
    "sf" to "Sci-Fi",
    "sf_fantasy" to "Fantasy",
    "sf_heroic" to "Heroic Fantasy",
    "sf_epic" to "Epic Fantasy",
    "sf_urban" to "Urban Fantasy",
    "sf_history" to "Alternative History",
    "sf_action" to "Sci-Fi Action",
    "sf_cyberpunk" to "Cyberpunk",
    "sf_space" to "Space Opera",
    "sf_social" to "Social Sci-Fi",
    "sf_horror" to "Horror",
    "sf_detective" to "Sci-Fi Detective",
    "sf_humor" to "Humorous Sci-Fi",
    "sf_mystic" to "Mystery & Supernatural",
    "sf_postapocalyptic" to "Post-Apocalyptic",
    "detective" to "Detective",
    "det_classic" to "Classic Detective",
    "det_police" to "Police Procedural",
    "det_action" to "Action",
    "det_irony" to "Ironic Detective",
    "det_history" to "Historical Detective",
    "det_espionage" to "Espionage",
    "det_crime" to "Crime",
    "det_political" to "Political Thriller",
    "det_maniac" to "Thriller",
    "det_hard" to "Hardboiled",
    "thriller" to "Thriller",
    "prose_classic" to "Classics",
    "prose_history" to "Historical Fiction",
    "prose_contemporary" to "Contemporary Fiction",
    "prose_counter" to "Counterculture",
    "prose_rus_classic" to "Classic Prose",
    "prose_su_classics" to "20th-Century Prose",
    "love_contemporary" to "Contemporary Romance",
    "love_history" to "Historical Romance",
    "love_detective" to "Romantic Suspense",
    "love_short" to "Short Romance",
    "love_sf" to "Sci-Fi Romance",
    "adventure" to "Adventure",
    "adv_history" to "Historical Adventure",
    "adv_western" to "Western",
    "adv_maritime" to "Maritime Adventure",
    "adv_geo" to "Travel & Exploration",
    "children" to "Children's",
    "child_tale" to "Fairy Tales",
    "child_sf" to "Young Adult Fantasy",
    "child_adv" to "Children's Adventure",
    "poetry" to "Poetry",
    "dramaturgy" to "Drama",
    "humor" to "Humor",
    "humor_prose" to "Humorous Prose",
    "nonf_biography" to "Biography & Memoir",
    "nonf_publicism" to "Essays & Journalism",
    "nonf_criticism" to "Criticism",
    "sci_history" to "History",
    "sci_psychology" to "Psychology",
    "sci_philosophy" to "Philosophy",
    "sci_business" to "Business",
    "sci_popular" to "Popular Science",
    "sci_phys" to "Physics",
    "sci_biology" to "Biology",
    "sci_tech" to "Technology",
    "computers" to "Computers",
    "comp_programming" to "Programming",
    "economics" to "Economics",
)
