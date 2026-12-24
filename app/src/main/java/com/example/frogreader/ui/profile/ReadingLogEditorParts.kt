package com.example.frogreader.ui.profile

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogSource
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.ui.components.EditorLabel
import com.example.frogreader.ui.components.FrogSegmentedControl
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import java.time.temporal.ChronoUnit

/** Tiles of one group touch over a thin seam, so only the group has round outer corners. */
@Composable
internal fun EditorTile(first: Boolean, last: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val top = if (first) 22.dp else 6.dp
    val bottom = if (last) 22.dp else 6.dp
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(top, top, bottom, bottom), MaterialTheme.colorScheme.cardSurface) {
        Column(Modifier.padding(horizontal = 15.dp, vertical = 16.dp), content = content)
    }
}

@Composable
internal fun EditorDivider() = HorizontalDivider(Modifier.padding(vertical = 14.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .55f))

/** A few choices in one track with a sliding mark. [accent] is the calendar's stronger mark. */
@Composable
internal fun ReadingLogChoice(
    labels: List<String>, selected: Int, enabled: Boolean, onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier, icons: List<Int> = emptyList(), track: Color = MaterialTheme.colorScheme.cardInsetSurface,
    accent: Boolean = false, stackBelow: Dp = 0.dp,
) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalFrogHaptics.current
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val withIcons = icons.isNotEmpty() && fontScale <= 1.15f && maxWidth / labels.size >= 98.dp
        FrogSegmentedControl(
            count = labels.size, selectedIndex = selected,
            onSelect = { if (it != selected) { haptics.tick(); onSelect(it) } },
            containerColor = track,
            indicatorColor = if (accent) colors.primary else colors.highlightSurface,
            contentColor = colors.onSurfaceVariant,
            selectedContentColor = if (accent) colors.onPrimary else colors.onHighlightSurface,
            enabled = enabled, padding = 3.dp, containerRadius = 18.dp, indicatorRadius = 15.dp, minItemHeight = 44.dp,
            vertical = maxWidth < stackBelow && fontScale > 1.25f, dragSelectionEnabled = false,
        ) { index, _, ink ->
            Row(Modifier.padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (withIcons) Icon(frogIcon(icons[index]), null, Modifier.size(15.dp), tint = ink)
                Text(labels[index], fontSize = 13.5.sp, lineHeight = 18.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold,
                    color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun StatusChoice(status: ReadingLogStatus, enabled: Boolean, onSelect: (ReadingLogStatus) -> Unit) {
    val options = ReadingLogStatus.entries
    EditorLabel(stringResource(R.string.reading_log_status_short), Modifier.padding(bottom = 10.dp))
    ReadingLogChoice(options.map { stringResource(it.shortLabel) }, status.ordinal, enabled, { onSelect(options[it]) },
        icons = options.map { it.icon }, stackBelow = 310.dp)
}

@Composable
internal fun SourceChoice(source: ReadingLogSource, enabled: Boolean, onSelect: (ReadingLogSource) -> Unit) {
    val options = listOf(ReadingLogSource.PAPER, ReadingLogSource.EXTERNAL)
    EditorLabel(stringResource(R.string.reading_log_source), Modifier.padding(bottom = 10.dp))
    ReadingLogChoice(options.map { stringResource(sourceLabel(it)) }, options.indexOf(source), enabled, { onSelect(options[it]) }, stackBelow = 260.dp)
}

/** Days from the first to the last one, both counted; only whole dates can say it. */
internal fun readingLogDays(entry: ReadingLogEntry): Int? {
    val start = entry.startedOn?.takeIf { it.day != null && it.isValid() } ?: return null
    val end = readingLogEndDate(entry)?.takeIf { it.day != null && it.isValid() } ?: return null
    return (ChronoUnit.DAYS.between(start.toLocalDate(), end.toLocalDate()) + 1).toInt().takeIf { it > 0 }
}

@Composable
internal fun DatesPart(draft: ReadingLogEntry, enabled: Boolean, endLabel: String, onStart: () -> Unit, onEnd: () -> Unit) {
    val opened = draft.lastOpenedAtMillis?.takeIf { draft.status == ReadingLogStatus.IN_PROGRESS }
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        EditorLabel(stringResource(R.string.reading_log_dates), Modifier.weight(1f))
        Swapping(readingLogDays(draft).takeIf { opened != null || draft.finishedOn != null }, alignment = Alignment.CenterEnd) { days ->
            EditorLabel(if (days == null) "" else pluralStringResource(R.plurals.reading_log_days, days, days))
        }
    }
    val start: @Composable (Modifier) -> Unit = {
        DateTile(stringResource(R.string.reading_log_started), formatReadingLogDate(draft.startedOn), it, enabled, onClick = onStart)
    }
    val end: @Composable (Modifier) -> Unit = {
        // The day a library book was last opened is a fact, not a field.
        DateTile(
            label = if (opened != null) stringResource(R.string.reading_log_last_opened) else endLabel,
            value = formatReadingLogDate(if (opened != null) readingLogEndDate(draft) else draft.finishedOn),
            modifier = it, enabled = enabled, onClick = onEnd.takeIf { opened == null },
            empty = stringResource(if (draft.status == ReadingLogStatus.IN_PROGRESS) R.string.reading_log_not_finished else R.string.reading_log_set_date),
        )
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 260.dp || LocalDensity.current.fontScale > 1.3f) Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            start(Modifier.fillMaxWidth()); end(Modifier.fillMaxWidth())
        } else Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { start(Modifier.weight(1f)); end(Modifier.weight(1f)) }
    }
    Unfolding(Unit.takeIf { !datesInOrder(draft.startedOn, draft.finishedOn) }) {
        Text(stringResource(R.string.reading_log_date_order), Modifier.padding(top = 10.dp), fontSize = 13.sp, lineHeight = 18.sp,
            letterSpacing = 0.sp, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun DateTile(
    label: String, value: String?, modifier: Modifier, enabled: Boolean, onClick: (() -> Unit)?,
    empty: String = stringResource(R.string.reading_log_set_date),
) {
    val colors = MaterialTheme.colorScheme
    val content: @Composable () -> Unit = {
        Column(Modifier.heightIn(min = 66.dp).padding(horizontal = 13.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Swapping(label, Modifier.weight(1f)) {
                    Text(it, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium,
                        color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Fading(onClick != null) { Icon(frogIcon(R.drawable.ic_fr_calendar_days), null, Modifier.size(15.dp), tint = colors.primary) }
            }
            Swapping(value) {
                Text(it ?: empty, fontSize = 14.5.sp, lineHeight = 19.sp, letterSpacing = 0.sp,
                    fontWeight = if (it == null) FontWeight.Medium else FontWeight.SemiBold,
                    color = if (it == null) colors.onSurfaceVariant else colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
            }
        }
    }
    val shape = RoundedCornerShape(15.dp)
    PressSurface(onClick ?: {}, modifier, enabled && onClick != null, shape, colors.cardInsetSurface, content = content)
}

@Composable
internal fun RemoveFromLogButton(enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val press = remember { MutableInteractionSource() }
    Surface(onClick, Modifier.fillMaxWidth().pressScale(press), enabled, RoundedCornerShape(18.dp),
        color = lerp(colors.cardSurface, colors.error, .10f), contentColor = colors.error, interactionSource = press) {
        Row(Modifier.heightIn(min = 50.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            Icon(frogIcon(R.drawable.ic_fr_trash_2), null, Modifier.size(17.dp))
            Text(stringResource(R.string.reading_log_remove_full), fontSize = 14.5.sp, lineHeight = 19.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
