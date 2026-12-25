package com.example.frogreader.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.ui.components.FrogMenuItem
import com.example.frogreader.ui.components.SortPill
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.theme.dockSurface

private fun orderIcon(newestFirst: Boolean) = if (newestFirst) R.drawable.ic_fr_clock_arrow_down else R.drawable.ic_fr_book_open
private fun orderLabel(newestFirst: Boolean) = if (newestFirst) R.string.quotes_bookmarks_newest_first else R.string.quotes_bookmarks_book_order

/** The order of quotes or bookmarks. Beside the color dots of an open book there is room only for the icon. */
@Composable
internal fun PassageOrder(
    newestFirst: Boolean, onNewestFirst: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    labelled: Boolean = true, color: Color = MaterialTheme.colorScheme.dockSurface,
) {
    val haptics = LocalFrogHaptics.current
    val label = stringResource(orderLabel(newestFirst))
    SortPill(orderIcon(newestFirst), label.takeIf { labelled }, "${stringResource(R.string.quotes_bookmarks_order)}: $label", modifier, enabled, color) { close ->
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            listOf(true, false).forEach { newest ->
                FrogMenuItem(orderIcon(newest), stringResource(orderLabel(newest)), {
                    close()
                    if (newest != newestFirst) { haptics.tick(); onNewestFirst(newest) }
                }, selected = newest == newestFirst)
            }
        }
    }
}
