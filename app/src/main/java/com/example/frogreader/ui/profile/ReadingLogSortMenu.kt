package com.example.frogreader.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.ui.components.FrogMenuItem
import com.example.frogreader.ui.components.SortPill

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

/** The order of the log, in its title bar. */
@Composable
internal fun ReadingLogSortChoice(sort: ReadingLogSort, enabled: Boolean, onSelect: (ReadingLogSort) -> Unit, modifier: Modifier = Modifier) =
    SortPill(sortIcon(sort), stringResource(sortShortLabel(sort)), "${stringResource(R.string.reading_log_sort)}: ${stringResource(sortLabel(sort))}",
        modifier, enabled) { close -> ReadingLogSortOptions(sort) { close(); onSelect(it) } }

@Composable
internal fun ReadingLogSortOptions(sort: ReadingLogSort, select: (ReadingLogSort) -> Unit) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ReadingLogSort.entries.forEach { option ->
            FrogMenuItem(sortIcon(option), stringResource(sortLabel(option)), { select(option) }, selected = option == sort)
        }
    }
}
