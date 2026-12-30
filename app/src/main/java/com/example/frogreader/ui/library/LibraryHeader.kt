package com.example.frogreader.ui.library

import com.example.frogreader.ui.components.FrogMenu
import com.example.frogreader.ui.components.FrogMenuItem
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.rememberLast
import com.example.frogreader.ui.motion.turnedWhen
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.LibraryViewMode
import com.example.frogreader.ui.components.FrogSegmentedControl
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.pluralText
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.librarySurface
import com.example.frogreader.ui.theme.onHighlightSurface

private val LibraryViewModes = listOf(LibraryViewMode.GRID, LibraryViewMode.LIST)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibraryHeader(
    corner: Dp,
    query: String,
    onQueryChange: (String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    settingsHasBadge: Boolean = false,
    updateBanner: (@Composable () -> Unit)? = null,
    controls: @Composable () -> Unit = {},
) {
    var lastBanner by remember { mutableStateOf(updateBanner) }
    if (updateBanner != null) lastBanner = updateBanner

    FrogHeaderContent(
        query = query,
        onQueryChange = onQueryChange,
        searchHint = stringResource(R.string.library_search_hint),
        searchShape = RoundedCornerShape(corner),
        contentPadding = PaddingValues(0.dp),
        onOpenSettings = onOpenSettings,
        settingsHasBadge = settingsHasBadge,
        modifier = modifier,
        controlColor = MaterialTheme.colorScheme.librarySurface,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            AnimatedVisibility(
                visible = updateBanner != null,
                enter = FrogMotion.unfold(),
                exit = FrogMotion.fold(),
            ) {
                Box(
                    // The gap the header keeps between its own rows, so the notice stands evenly between them.
                    modifier = Modifier.padding(bottom = 12.dp),
                ) {
                    lastBanner?.invoke()
                }
            }
            controls()
        }
    }
}

private val LibraryFilterMenuLabels = listOf(
    R.string.library_filter_all,
    R.string.markdown_bundle_reading,
    R.string.library_filter_shelves,
    R.string.library_filter_vaults,
    R.string.stats_books_finished,
)

private val LibraryFilterMenuIcons = listOf(
    R.drawable.ic_fr_library,
    R.drawable.ic_fr_book_marked,
    R.drawable.ic_fr_folder,
    R.drawable.ic_fr_notebook,
    R.drawable.ic_fr_circle_check,
)

private val LibrarySortChipLabels = listOf(
    R.string.library_recent,
    R.string.library_title_short,
    R.string.stats_progress,
)

private val LibrarySortMenuLabels = listOf(
    R.string.library_recent,
    R.string.library_sort_title_az,
    R.string.stats_progress,
)

private val LibrarySortIcons = listOf(
    R.drawable.ic_fr_history,
    R.drawable.ic_fr_arrow_down_a_z,
    R.drawable.ic_fr_arrow_down_wide_narrow,
)

@Composable
internal fun SectionRow(
    corner: Dp,
    columns: Int,
    category: Int,
    onCategory: (Int) -> Unit,
    count: Int,
    searching: Boolean,
    sort: Int,
    onSort: (Int) -> Unit,
    viewMode: LibraryViewMode,
    onViewMode: (LibraryViewMode) -> Unit,
    selection: LibrarySelection?,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val mode = when {
        selection != null -> SectionMode.SELECT
        searching -> SectionMode.SEARCH
        else -> SectionMode.BROWSE
    }
    val picked = rememberLast(selection?.count)
    // One row gives way to another in the same place. All of them are equally tall, so the books stay put.
    AnimatedContent(mode, modifier.fillMaxWidth(), { FrogMotion.swap() }, label = "sectionRow") { shown ->
        SectionControls(corner, columns, category, onCategory, count, shown == SectionMode.SEARCH, sort, onSort, viewMode, onViewMode,
            picked.takeIf { shown == SectionMode.SELECT }, onSelectAll, onClearSelection)
    }
}

private enum class SectionMode { BROWSE, SEARCH, SELECT }

@Composable
private fun SectionControls(
    corner: Dp,
    columns: Int,
    category: Int,
    onCategory: (Int) -> Unit,
    count: Int,
    searching: Boolean,
    sort: Int,
    onSort: (Int) -> Unit,
    viewMode: LibraryViewMode,
    onViewMode: (LibraryViewMode) -> Unit,
    picked: Int?,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val selecting = picked != null
    val alignToBooks = !selecting && !searching && columns == 3

    // Fixed height, because this row swaps the view-mode toggle for two chips
    // when a selection starts and they do not measure the same. Left to itself
    // the row changed height, and the whole grid below it stepped a few pixels
    // up the moment anything was ticked.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(SectionRowHeight),
        horizontalArrangement = if (alignToBooks) Arrangement.spacedBy(libraryColumnGap(columns)) else Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (picked != null) {
            Text(pluralText(R.plurals.library_selected_count, picked, picked),
                fontSize = 12.sp, color = scheme.primary)
        } else {
            val compact = LocalDensity.current.fontScale > 1.16f || androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 370
            val choices: @Composable RowScope.() -> Unit = {
                if (!searching) {
                    LibraryChoice(
                        corner = corner,
                        chipLabels = LibraryFilterMenuLabels,
                        menuLabels = LibraryFilterMenuLabels,
                        menuIcons = LibraryFilterMenuIcons,
                        selected = category,
                        onSelect = onCategory,
                        count = count,
                        isFiltered = category != 0,
                        aligned = alignToBooks,
                        showLeadingIconOnChip = true,
                        modifier = if (alignToBooks) Modifier.weight(1f) else Modifier.weight(if (category == 0) 1f else if (compact) 2f else 1.16f, fill = false),
                    )
                }
                LibraryChoice(
                    corner = corner,
                    chipLabels = LibrarySortChipLabels,
                    menuLabels = LibrarySortMenuLabels,
                    menuIcons = LibrarySortIcons,
                    selected = sort,
                    onSelect = onSort,
                    showLeadingIconOnChip = true,
                    aligned = alignToBooks,
                    compact = compact && !searching,
                    dense = category != 0 && !searching,
                    modifier = Modifier.weight(1f, fill = alignToBooks),
                )
                if (searching) {
                    Text(
                        text = pluralText(R.plurals.profile_search_results_count, count, count),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Medium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
            if (alignToBooks) {
                choices()
            } else {
                Row(
                    Modifier.weight(1f).padding(end = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = choices,
                )
            }
        }

        Row(
            modifier = if (alignToBooks) Modifier.weight(1f) else Modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (selecting) {
                // The view-mode toggle steps aside: relaying out the whole grid
                // mid-selection is not something anyone reaches for, and the
                // two controls that matter now need the room.
                SelectionChip(
                    label = stringResource(R.string.library_select_all),
                    onClick = onSelectAll,
                )
                SelectionChip(
                    label = stringResource(R.string.library_clear_selection),
                    onClick = onClearSelection,
                )
            } else {
                FrogSegmentedControl(
                    count = LibraryViewModes.size,
                    selectedIndex = LibraryViewModes.indexOf(viewMode),
                    onSelect = { onViewMode(LibraryViewModes[it]) },
                    containerColor = scheme.librarySurface,
                    indicatorColor = scheme.highlightSurface,
                    contentColor = scheme.onSurfaceVariant,
                    selectedContentColor = scheme.onHighlightSurface,
                    modifier = if (alignToBooks) Modifier.fillMaxWidth() else Modifier.width(96.dp),
                    gap = 2.dp,
                    padding = 3.dp,
                    containerRadius = corner,
                    indicatorRadius = minOf(corner, SectionRowHeight / 2) - 3.dp,
                    minItemHeight = 36.dp,
                ) { index, _, foreground ->
                    Icon(
                        imageVector = frogIcon(if (index == 0) R.drawable.ic_fr_layout_grid else R.drawable.ic_fr_list),
                        contentDescription = stringResource(if (index == 0) R.string.view_mode_grid else R.string.view_mode_list),
                        tint = foreground,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryChoice(
    corner: Dp,
    chipLabels: List<Int>,
    menuLabels: List<Int>,
    menuIcons: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier,
    count: Int? = null,
    isFiltered: Boolean = false,
    showLeadingIconOnChip: Boolean = false,
    compact: Boolean = false,
    dense: Boolean = isFiltered || compact,
    aligned: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }
    val action = stringResource(if (count == null) R.string.library_sort_menu else R.string.library_filter_menu)
    val safeSelected = selected.coerceIn(0, chipLabels.lastIndex)
    val highlighted = expanded || isFiltered
    val chipBg = animateColorAsState(if (highlighted) scheme.highlightSurface else scheme.librarySurface, FrogMotion.fade(), label = "choice")
    val chipInk = if (highlighted) scheme.onHighlightSurface else scheme.onSurface
    val chipSecondaryInk = if (highlighted) scheme.onHighlightSurface else scheme.onSurfaceVariant
    val chipLeadingInk = if (highlighted) scheme.onHighlightSurface else scheme.primary

    val gap = when {
        aligned && isFiltered -> 3.dp
        aligned || dense -> 5.dp
        else -> 7.dp
    }
    Box(modifier) {
        Row(
            Modifier
                .then(if (aligned) Modifier.fillMaxWidth() else Modifier)
                .clip(RoundedCornerShape(corner))
                .drawBehind { drawRect(chipBg.value) }
                .clickable(onClickLabel = action) { expanded = true }
                .height(SectionRowHeight)
                .padding(horizontal = if (aligned) 6.dp else if (dense) 8.dp else 12.dp),
            horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Swap(safeSelected to count, Modifier.weight(1f, fill = false), contentKey = { it.first }) { (choice, count) ->
                val label = stringResource(chipLabels[choice])
                Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                    if (showLeadingIconOnChip) {
                        Icon(
                            imageVector = frogIcon(menuIcons[choice]),
                            contentDescription = if (compact) label else null,
                            modifier = Modifier.size(17.dp),
                            tint = chipLeadingInk,
                        )
                    }
                    if (!compact) {
                        Text(
                            text = label,
                            modifier = Modifier.weight(1f, fill = false),
                            fontSize = if (aligned && isFiltered) 13.sp else 14.sp,
                            letterSpacing = 0.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = chipInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (count != null && !(aligned && isFiltered)) {
                        Text(
                            text = count.toString(),
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Medium,
                            color = chipSecondaryInk,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        )
                    }
                }
            }
            Icon(
                imageVector = frogIcon(R.drawable.ic_fr_chevron_down),
                contentDescription = null,
                modifier = Modifier.size(16.dp).turnedWhen(expanded),
                tint = chipSecondaryInk,
            )
        }
        FrogMenu(expanded, { expanded = false }) {
            menuLabels.forEachIndexed { index, res ->
                FrogMenuItem(menuIcons[index], stringResource(res), { onSelect(index); expanded = false }, selected = safeSelected == index)
            }
        }
    }
}

/** How long a press has to be held before the item's menu appears. */
internal const val MenuHoldMillis = 260L

/** Height of the "ALL BOOKS" row, held constant across selection mode. */
private val SectionRowHeight = 42.dp
