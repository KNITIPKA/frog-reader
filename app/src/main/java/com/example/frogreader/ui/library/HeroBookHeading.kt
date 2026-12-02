package com.example.frogreader.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs

/** Keeps normal type sizes, balancing short titles over two lines in compact cards. */
@Composable
internal fun HeroBookHeading(title: String, author: String?, modifier: Modifier = Modifier) {
    val shownAuthor = author?.takeIf { it.isNotBlank() }
    val baseStyle = LocalTextStyle.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val titleStyle = remember(baseStyle, onSurface) {
        baseStyle.copy(
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 1.16.em,
            letterSpacing = (-0.3).sp,
            // This heading sits on the hero's neutral card, below the colored header.
            color = onSurface,
        )
    }
    val authorStyle = remember(baseStyle, onSurfaceVariant) {
        baseStyle.copy(
            fontSize = 12.5.sp,
            lineHeight = 16.sp,
            color = onSurfaceVariant,
        )
    }
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val density = LocalDensity.current

    BoxWithConstraints(modifier) {
        val heading = remember(title, shownAuthor, titleStyle, authorStyle, constraints, measurer, density) {
            val widthConstraints = Constraints(maxWidth = constraints.maxWidth)
            val authorHeight = if (shownAuthor == null) 0 else with(density) { 3.dp.roundToPx() } +
                measurer.measure(
                    text = shownAuthor,
                    style = authorStyle,
                    maxLines = 1,
                    constraints = widthConstraints,
                ).size.height
            val titleConstraints = Constraints(
                maxWidth = constraints.maxWidth,
                maxHeight = (constraints.maxHeight - authorHeight).coerceAtLeast(0),
            )
            val naturalLayout = measurer.measure(
                text = title, style = titleStyle, maxLines = 2, constraints = widthConstraints,
            )

            // Only reflow a short, single-line title on compact screens.
            // Measure candidate lines rather than balancing character counts.
            var displayTitle = title
            var baseLayout = naturalLayout
            if (constraints.maxWidth <= with(density) { 360.dp.roundToPx() } &&
                naturalLayout.lineCount == 1 && !naturalLayout.hasVisualOverflow
            ) {
                var bestDiff = Float.MAX_VALUE
                for (candidate in heroTitleBreakCandidates(title)) {
                    val layout = measurer.measure(
                        text = candidate, style = titleStyle, maxLines = 2, constraints = widthConstraints,
                    )
                    if (layout.hasVisualOverflow || layout.lineCount != 2) continue
                    val first = layout.getLineRight(0) - layout.getLineLeft(0)
                    val second = layout.getLineRight(1) - layout.getLineLeft(1)
                    // Avoid a tiny orphan word opposite a much longer line.
                    if (minOf(first, second) < maxOf(first, second) * 0.35f) continue
                    val diff = abs(first - second)
                    if (diff < bestDiff) {
                        bestDiff = diff
                        displayTitle = candidate
                        baseLayout = layout
                    }
                }
            }

            // Reuse the 20sp layout we already measured; only binary-search smaller steps if it overflows.
            val titleSp = if (!baseLayout.hasVisualOverflow && baseLayout.size.height <= titleConstraints.maxHeight) {
                20f
            } else {
                var low = 0 // 14.0sp floor
                var high = 11 // 19.5sp (in 0.5sp steps)
                while (low < high) {
                    val mid = (low + high + 1) ushr 1
                    val candidateSp = 14f + mid * 0.5f
                    val overflows = measurer.measure(
                        text = displayTitle,
                        style = titleStyle.copy(fontSize = candidateSp.sp),
                        maxLines = 2,
                        constraints = titleConstraints,
                    ).hasVisualOverflow
                    if (overflows) {
                        high = mid - 1
                    } else {
                        low = mid
                    }
                }
                14f + low * 0.5f
            }
            displayTitle to if (titleSp == 20f) titleStyle else titleStyle.copy(fontSize = titleSp.sp)
        }

        // Any space left after wrapping belongs above the heading, keeping
        // the author close to the progress bar even on very wide screens.
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(3.dp, alignment = Alignment.Bottom),
        ) {
            Text(heading.first, style = heading.second, maxLines = 2, overflow = TextOverflow.Ellipsis)
            shownAuthor?.let {
                Text(it, style = authorStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private val HeroTitleConnectors = setOf(
    "a", "an", "the", "and", "or", "of", "in", "on", "to", "for", "at", "by", "from", "with",
    "и", "или", "а", "в", "во", "на", "с", "со", "к", "ко", "у", "о", "об", "от", "до",
    "по", "за", "из", "для", "без", "над", "под", "про", "і", "й", "та", "чи", "з", "зі", "із", "від",
)

/** Display-only breaks: preserve existing line breaks and non-breaking spaces. */
private fun heroTitleBreakCandidates(title: String): List<String> {
    if ('\n' in title || '\r' in title || ' ' !in title) return emptyList()
    val candidates = ArrayList<String>(4)
    val len = title.length
    var i = 0
    while (i < len) {
        if (title[i] != ' ') {
            i++
            continue
        }
        val runStart = i
        while (i < len && title[i] == ' ') i++
        val runEnd = i
        val first = title.substring(0, runStart).trim()
        val second = title.substring(runEnd).trim()
        if (first.isEmpty() || second.isEmpty() || second[0] in ",.;:!?—–-") continue
        val lastWord = first.substringAfterLast(' ').trim { !it.isLetter() }.lowercase(Locale.ROOT)
        if (lastWord.isNotEmpty() && lastWord !in HeroTitleConnectors) {
            candidates.add("$first\n$second")
        }
    }
    return candidates
}
