package com.example.frogreader.ui.stats.insights

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.FolderColor
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.pluralText
import com.example.frogreader.ui.stats.readingTime
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.folderAccent
import com.example.frogreader.ui.theme.folderSurface
import java.io.File

@Composable
internal fun Phrase.text(): String {
    val words = args.map { arg ->
        when (arg) {
            is Phrase -> arg.text()
            is Phrase.Time -> readingTime(arg.seconds)
            else -> arg
        }
    }.toTypedArray()
    if (quantity == null) return stringResource(res, *words)
    return pluralText(res, quantity, *words)
}

/** Colors of one card, all made of the hue of its topic and the card of the theme. */
@Immutable
internal class InsightInk(scheme: ColorScheme, color: FolderColor) {
    val card: Color = lerp(scheme.cardSurface, scheme.folderSurface(color, scheme.cardSurface), .76f)
    val accent: Color = scheme.folderAccent(color)
    /** The accent, strong enough for small letters. */
    val label: Color = lerp(accent, scheme.onSurface, .4f)
    /** The accent under small letters of the color of the card. */
    val fill: Color = lerp(accent, scheme.onSurface, .32f)
    val isDark: Boolean = scheme.surface.luminance() < .5f
    /** Pale enough for words on it, in either kind of theme. */
    val soft: Color = lerp(card, accent, if (isDark) .4f else .45f)
    val faint: Color = lerp(card, accent, .18f)
    val text: Color = scheme.onSurface
    val quiet: Color = lerp(scheme.onSurfaceVariant, scheme.onSurface, .25f)
}

/** Facts about the reader, the first of them the largest. */
@Composable
internal fun InsightGroup(
    insights: List<Insight>,
    books: Map<String, Book>,
    covers: Map<String, File?>,
    onSeen: (InsightKind) -> Unit,
    onOpen: ((Insight, bookId: String) -> Unit)?,
) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    // Half a card is too narrow for large letters.
    val large = LocalDensity.current.fontScale > 1.15f || maxWidth < 340.dp
    val rows = remember(insights, large) { insightRows(insights).let { rows -> if (large) rows.flatten().map(::listOf) else rows } }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        rows.forEachIndexed { index, row ->
            key(row.first().kind) {
                val top = if (index == 0) 24.dp else 8.dp
                val bottom = if (index == rows.lastIndex) 24.dp else 8.dp
                val pair = row.size > 1
                // Only small cards stand in pairs, and only they can be measured beforehand.
                Row(Modifier.fillMaxWidth().then(if (pair) Modifier.height(IntrinsicSize.Min) else Modifier), Arrangement.spacedBy(4.dp)) {
                    row.forEachIndexed { place, insight ->
                        val first = place == 0
                        val last = place == row.lastIndex
                        InsightCard(
                            insight, books, covers,
                            RoundedCornerShape(if (first) top else 8.dp, if (last) top else 8.dp, if (last) bottom else 8.dp, if (first) bottom else 8.dp),
                            leading = index == 0, half = pair,
                            // Long enough to have been read, not only scrolled past.
                            Modifier.weight(1f).then(if (pair) Modifier.fillMaxHeight() else Modifier)
                                .onVisibilityChanged(minDurationMs = 900, minFractionVisible = .7f) { if (it) onSeen(insight.kind) },
                            onOpen?.let { open -> { bookId -> open(insight, bookId) } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InsightCard(
    insight: Insight,
    books: Map<String, Book>,
    covers: Map<String, File?>,
    shape: RoundedCornerShape,
    leading: Boolean,
    half: Boolean,
    modifier: Modifier,
    onOpen: ((String) -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    val ink = remember(scheme, insight.kind) { InsightInk(scheme, insight.kind.topic.color) }
    val press = remember { MutableInteractionSource() }
    val target = insight.bookId?.takeIf { it in books }
    val leads = target != null && onOpen != null
    val figure = insight.figure
    val scene = InsightScene(ink, target, books, covers, onOpen)
    // Words inside a picture have only so much room; the ones beside it grow as far as they are asked to.
    val density = LocalDensity.current
    val pictureDensity = Density(density.density, density.fontScale.coerceAtMost(1.15f))
    Box(
        modifier
            .then(if (leads) Modifier.pressScale(press) else Modifier)
            .clip(shape).background(ink.card)
            .then(
                if (leads) Modifier.clickable(press, LocalIndication.current, role = Role.Button) { onOpen(target) }
                // Two books of one card are two buttons.
                else Modifier.semantics(mergeDescendants = figure !is Figure.DayAndNight && figure !is Figure.Covers) {},
            ),
    ) {
        when {
            figure is Figure.Finish -> CompositionLocalProvider(LocalDensity provides pictureDensity) {
                scene.Finish(figure) {
                    CompositionLocalProvider(LocalDensity provides density) { InsightWords(insight, ink, leading) }
                }
            }
            figure.frame == Frame.WIDE -> Column {
                InsightWords(insight, ink, leading, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 14.dp))
                CompositionLocalProvider(LocalDensity provides pictureDensity) {
                    if (figure.hasScene) {
                        Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp).clip(RoundedCornerShape(14.dp))) {
                            scene.Wide(figure)
                        }
                    } else scene.Wide(figure)
                }
            }
            half -> Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Eyebrow(insight, ink, Modifier.weight(1f))
                    Box(Modifier.size(52.dp)) {
                        CompositionLocalProvider(LocalDensity provides pictureDensity) { scene.Small(figure) }
                    }
                }
                InsightWords(insight, ink, leading, eyebrow = false)
            }
            else -> Row(Modifier.padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                InsightWords(insight, ink, leading, Modifier.weight(1f))
                Box(if (figure.frame == Frame.SMALL) Modifier.size(68.dp) else Modifier.size(100.dp, 96.dp)) {
                    CompositionLocalProvider(LocalDensity provides pictureDensity) { scene.Small(figure) }
                }
            }
        }
    }
}

@Composable
private fun Eyebrow(insight: Insight, ink: InsightInk, modifier: Modifier = Modifier) = Text(
    stringResource(insight.eyebrow), modifier, fontSize = 11.sp, lineHeight = 15.sp, letterSpacing = .9.sp,
    fontWeight = FontWeight.Bold, color = ink.label,
)

@Composable
private fun InsightWords(insight: Insight, ink: InsightInk, leading: Boolean, modifier: Modifier = Modifier, eyebrow: Boolean = true) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (eyebrow) Eyebrow(insight, ink)
        Text(
            insight.title.text(), fontSize = if (leading) 21.sp else 18.sp, lineHeight = if (leading) 26.sp else 23.sp,
            fontWeight = if (leading) FontWeight.Bold else FontWeight.SemiBold, color = ink.text, maxLines = 6, overflow = TextOverflow.Ellipsis,
            style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading),
        )
        insight.note?.let {
            Text(it.text(), fontSize = 13.sp, lineHeight = 18.sp, color = ink.quiet, maxLines = 5, overflow = TextOverflow.Ellipsis)
        }
    }
}
