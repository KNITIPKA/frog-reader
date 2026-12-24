package com.example.frogreader.ui.profile

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.components.FrogMenu
import com.example.frogreader.ui.components.FrogMenuItem
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.motion.turnedWhen
import com.example.frogreader.ui.theme.dockSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface

private fun sortShortLabel(sort: ReadingLogSort): Int = when (sort) {
    ReadingLogSort.FINISHED_NEWEST -> R.string.reading_log_sort_short_finished_newest
    ReadingLogSort.FINISHED_OLDEST -> R.string.reading_log_sort_short_finished_oldest
    ReadingLogSort.STARTED_NEWEST -> R.string.reading_log_sort_short_started_newest
    ReadingLogSort.STARTED_OLDEST -> R.string.reading_log_sort_short_started_oldest
    ReadingLogSort.MANUAL -> R.string.reading_log_sort_short_manual
}

private fun sortIcon(sort: ReadingLogSort): Int = when (sort) {
    ReadingLogSort.FINISHED_NEWEST -> R.drawable.ic_fr_calendar_arrow_down
    ReadingLogSort.FINISHED_OLDEST -> R.drawable.ic_fr_calendar_arrow_up
    ReadingLogSort.STARTED_NEWEST -> R.drawable.ic_fr_clock_arrow_down
    ReadingLogSort.STARTED_OLDEST -> R.drawable.ic_fr_clock_arrow_up
    ReadingLogSort.MANUAL -> R.drawable.ic_fr_grip_vertical
}

/** The order of the log: a pill in the title bar that lights up while its menu hangs under it. */
@Composable
internal fun ReadingLogSortChoice(sort: ReadingLogSort, enabled: Boolean, onSelect: (ReadingLogSort) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    val fill = animateColorAsState(if (open) colors.highlightSurface else colors.dockSurface, FrogMotion.fade(), label = "sort fill")
    val ink by animateColorAsState(if (open) colors.onHighlightSurface else colors.onSurface, FrogMotion.fade(), label = "sort ink")
    val accent by animateColorAsState(if (open) colors.onHighlightSurface else colors.primary, FrogMotion.fade(), label = "sort accent")
    val quiet by animateColorAsState(if (open) colors.onHighlightSurface else colors.onSurfaceVariant, FrogMotion.fade(), label = "sort arrow")
    val spoken = "${stringResource(R.string.reading_log_sort)}: ${stringResource(sortLabel(sort))}"
    val press = remember { MutableInteractionSource() }
    Box(modifier) {
        // The finger gets 48 dp, the pill stays 40.
        Box(
            Modifier.heightIn(min = 48.dp).clickable(press, null, enabled, role = Role.Button) { open = true }
                .semantics(mergeDescendants = true) { contentDescription = spoken },
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier.pressScale(press).heightIn(min = 40.dp).clip(CircleShape).drawBehind { drawRect(fill.value) }
                    .indication(press, ripple()).padding(horizontal = 14.dp).clearAndSetSemantics {},
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Swap(sortIcon(sort)) { Icon(frogIcon(it), null, Modifier.size(16.dp), tint = accent) }
                Swapping(stringResource(sortShortLabel(sort))) {
                    Text(it, fontSize = 13.5.sp, lineHeight = 18.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
                }
                Icon(frogIcon(R.drawable.ic_fr_chevron_down), null, Modifier.size(16.dp).turnedWhen(open), tint = quiet)
            }
        }
        FrogMenu(open, { open = false }) { ReadingLogSortOptions(sort) { open = false; onSelect(it) } }
    }
}

@Composable
internal fun ReadingLogSortOptions(sort: ReadingLogSort, select: (ReadingLogSort) -> Unit) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ReadingLogSort.entries.forEach { option ->
            FrogMenuItem(sortIcon(option), stringResource(sortLabel(option)), { select(option) }, selected = option == sort)
        }
    }
}
