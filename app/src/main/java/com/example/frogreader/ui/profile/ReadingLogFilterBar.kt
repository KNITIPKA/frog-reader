package com.example.frogreader.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.ui.components.DirectPages
import com.example.frogreader.ui.theme.dockSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.sheetControl

internal fun readingLogFilterLabel(filter: ReadingLogFilter): Int = when (filter) {
    ReadingLogFilter.ALL -> R.string.reading_log_filter_all
    ReadingLogFilter.READING -> R.string.reading_log_filter_reading
    ReadingLogFilter.FINISHED -> R.string.reading_log_finished
    ReadingLogFilter.ABANDONED -> R.string.reading_log_abandoned
}

/** Connected tiles, like the tabs of a book's quotes. Each lights up by as much as its page is in view. */
@Composable
internal fun ReadingLogFilterBar(
    entries: List<ReadingLogEntry>,
    pages: DirectPages,
    enabled: Boolean,
    onFilter: (ReadingLogFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val filters = ReadingLogFilter.entries
    val counts = remember(entries) { filters.map { filter -> entries.count(filter::includes) } }
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxWidth().selectableGroup()) {
        val columns = if (maxWidth < 340.dp && fontScale > 1.25f) 2 else filters.size
        val oneLine = columns == filters.size && maxWidth >= 360.dp && fontScale <= 1.1f && counts.all { it < 100 }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            filters.chunked(columns).forEachIndexed { row, inRow ->
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    inRow.forEachIndexed { column, filter ->
                        val top = row == 0
                        val bottom = (row + 1) * columns >= filters.size
                        val first = column == 0
                        val last = column == columns - 1
                        fun corner(round: Boolean) = if (round) 18.dp else 6.dp
                        FilterTile(
                            label = stringResource(readingLogFilterLabel(filter)), count = counts[filter.ordinal], oneLine = oneLine,
                            shown = { pages.shown(filter.ordinal) },
                            modifier = Modifier
                                .weight(if (oneLine) listOf(.74f, 1.02f, 1.04f, 1.2f)[column] else 1f)
                                .clip(RoundedCornerShape(corner(top && first), corner(top && last), corner(bottom && last), corner(bottom && first)))
                                .selectable(selected = pages.settled == filter.ordinal, enabled = enabled, role = Role.Tab) { onFilter(filter) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterTile(label: String, count: Int, oneLine: Boolean, shown: () -> Float, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val style = LocalTextStyle.current.copy(letterSpacing = 0.sp, fontFeatureSettings = "tnum")
    val rest = colors.dockSurface
    val lit = colors.highlightSurface
    val ink = colors.onSurfaceVariant
    val litInk = colors.onHighlightSurface
    val badge = colors.sheetControl
    val name: @Composable (Modifier) -> Unit = {
        BasicText(label, it, style = style.copy(fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
            maxLines = 1, overflow = TextOverflow.Ellipsis, color = { lerp(ink, litInk, shown()) })
    }
    val spoken = "$label, $count"
    Box(
        modifier.heightIn(min = 46.dp).drawBehind { drawRect(lerp(rest, lit, shown())) }.semantics { contentDescription = spoken },
        contentAlignment = Alignment.Center,
    ) {
        if (oneLine) Row(Modifier.padding(horizontal = 4.dp).clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            name(Modifier.weight(1f, fill = false))
            Box(Modifier.defaultMinSize(20.dp, 20.dp).clip(CircleShape)
                .drawBehind { drawRect(lerp(badge, litInk.copy(alpha = .14f), shown())) }.padding(horizontal = 5.dp), Alignment.Center) {
                BasicText(count.toString(), style = style.copy(fontSize = 11.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1, color = { lerp(ink, litInk, shown()) })
            }
        } else Column(Modifier.padding(horizontal = 3.dp, vertical = 6.dp).clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(count.toString(), style = style.copy(fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold),
                maxLines = 1, color = { lerp(ink, litInk, shown()) })
            name(Modifier)
        }
    }
}
