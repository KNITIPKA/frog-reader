package com.example.frogreader.ui.reader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Rows are tiles of the panel; the one being read and the headings of sections are tinted on top of that. */
internal fun contentsRowBackground(colors: ReaderColors, current: Boolean, group: Boolean): Color =
    when {
        current -> lerp(colors.tile, colors.accent, 0.2f)
        group -> lerp(colors.tile, colors.accent, 0.05f)
        else -> colors.tile
    }

/** Split an explicit section prefix, retaining the author's spelling and acronyms. */
internal fun contentsGroupTitle(title: String): Pair<String?, String> {
    val cleaned = title.replace('\n', ' ').trim()
    val match = contentsSectionPrefix.matchEntire(cleaned) ?: return null to cleaned
    return match.groupValues[1].trim() to match.groupValues[2].trim()
}

private val contentsSectionPrefix = Regex(
    """^((?:part|book|volume|частина|часть|книга|том|розділ|раздел)\s+[\dIVXLCDM]+)\s*[:.：]\s*(\S.*)$""",
    RegexOption.IGNORE_CASE,
)
