package com.example.frogreader.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.update.UpdateFailure
import com.example.frogreader.data.update.UpdateTransfer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

private const val COLLAPSED_BULLET_LIMIT = 4

internal val ExpressiveChevronSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
)

internal fun expressiveExpandEnter(): EnterTransition =
    expandVertically(
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        expandFrom = Alignment.Top,
    ) + fadeIn(animationSpec = tween(durationMillis = 180))

internal fun expressiveExpandExit(): ExitTransition =
    shrinkVertically(
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        shrinkTowards = Alignment.Top,
    ) + fadeOut(animationSpec = tween(durationMillis = 120))

internal data class TimelineReleaseItem(
    val key: String,
    val title: String,
    val notes: String,
    val publishedAt: String? = null,
    val isLatest: Boolean = false,
    val isPrerelease: Boolean = false,
    val isInstalled: Boolean = false,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VersionTransitionCard(
    fromVersion: String,
    toVersion: String,
    releaseCount: Int,
    categoryCounts: Map<ReleaseCategory, Int>,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val transitionDescription = stringResource(R.string.updates_version_transition_cd, fromVersion, toVersion)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SettingsCardShape,
        color = colors.surfaceContainerLowest,
        contentColor = colors.onSurface,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FlowRow(
                modifier = Modifier.semantics(mergeDescendants = true) {
                    contentDescription = transitionDescription
                },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (fromVersion.isNotBlank()) {
                    VersionPill(
                        label = fromVersion,
                        containerColor = colors.surfaceContainer,
                        contentColor = colors.onSurfaceVariant,
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                VersionPill(
                    label = toVersion,
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                    bold = true,
                )
            }

            if (releaseCount > 0) {
                Text(
                    text = pluralStringResource(R.plurals.updates_releases_count, releaseCount, releaseCount),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                )
            }

            val summaryCategories = listOf(
                ReleaseCategory.NEW,
                ReleaseCategory.FIXES,
                ReleaseCategory.PERFORMANCE,
                ReleaseCategory.IMPROVEMENTS,
                ReleaseCategory.OTHER,
            ).mapNotNull { category ->
                val count = categoryCounts[category] ?: 0
                if (count > 0) category to count else null
            }

            if (summaryCategories.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    summaryCategories.forEach { (category, count) ->
                        CategorySummaryChip(category = category, count = count)
                    }
                }
            }
        }
    }
}

@Composable
private fun VersionPill(
    label: String,
    containerColor: Color,
    contentColor: Color,
    bold: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 0.dp,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CategorySummaryChip(
    category: ReleaseCategory,
    count: Int,
) {
    val palette = categoryPalette(category)
    val label = when (category) {
        ReleaseCategory.NEW -> stringResource(R.string.updates_chip_new, count)
        ReleaseCategory.FIXES -> stringResource(R.string.updates_chip_fixes, count)
        ReleaseCategory.PERFORMANCE -> stringResource(R.string.updates_chip_perf, count)
        ReleaseCategory.IMPROVEMENTS -> stringResource(R.string.updates_chip_improvements, count)
        ReleaseCategory.OTHER -> stringResource(R.string.updates_chip_other, count)
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = palette.container,
        contentColor = palette.onContainer,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = palette.icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun ReleaseTimelineList(
    releases: List<TimelineReleaseItem>,
    modifier: Modifier = Modifier,
) {
    if (releases.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth()) {
        releases.forEachIndexed { index, release ->
            ReleaseTimelineNode(
                release = release,
                isFirst = index == 0,
                isLast = index == releases.lastIndex,
                defaultExpanded = index == 0,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReleaseTimelineNode(
    release: TimelineReleaseItem,
    isFirst: Boolean,
    isLast: Boolean,
    defaultExpanded: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable(release.key) { mutableStateOf(defaultExpanded) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = ExpressiveChevronSpring,
        label = "timelineChevronRotation",
    )
    val parsed = remember(release.notes) { UpdateChangelogParser.parse(release.notes) }
    val formattedDate = remember(release.publishedAt) { formatReleaseDate(release.publishedAt) }
    val expandStateText = stringResource(if (expanded) R.string.updates_expanded else R.string.updates_collapsed)

    val railLineColor = colors.outlineVariant
    val primaryColor = colors.primary
    val primaryContainerColor = colors.primaryContainer
    val surfaceColor = colors.surface
    val outlineColor = colors.outline

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val railX = 11.dp.toPx()
                val dotY = 26.dp.toPx()
                val lineStroke = 2.dp.toPx()
                val outerRadius = when {
                    release.isLatest && !release.isInstalled -> 8.dp.toPx()
                    release.isInstalled -> 7.dp.toPx()
                    else -> 5.dp.toPx()
                }
                val gap = 2.dp.toPx()

                if (!isFirst && dotY - outerRadius - gap > 0f) {
                    drawLine(
                        color = railLineColor,
                        start = Offset(railX, 0f),
                        end = Offset(railX, dotY - outerRadius - gap),
                        strokeWidth = lineStroke,
                    )
                }
                if (!isLast && dotY + outerRadius + gap < size.height) {
                    drawLine(
                        color = railLineColor,
                        start = Offset(railX, dotY + outerRadius + gap),
                        end = Offset(railX, size.height),
                        strokeWidth = lineStroke,
                    )
                }

                when {
                    release.isLatest && !release.isInstalled -> {
                        drawCircle(
                            color = primaryContainerColor,
                            radius = outerRadius,
                            center = Offset(railX, dotY),
                        )
                        drawCircle(
                            color = primaryColor,
                            radius = 5.dp.toPx(),
                            center = Offset(railX, dotY),
                        )
                    }
                    release.isInstalled -> {
                        drawCircle(
                            color = surfaceColor,
                            radius = outerRadius,
                            center = Offset(railX, dotY),
                        )
                        drawCircle(
                            color = primaryColor,
                            radius = outerRadius,
                            center = Offset(railX, dotY),
                            style = Stroke(width = 2.5.dp.toPx()),
                        )
                        drawCircle(
                            color = primaryColor,
                            radius = 3.dp.toPx(),
                            center = Offset(railX, dotY),
                        )
                    }
                    else -> {
                        drawCircle(
                            color = surfaceColor,
                            radius = outerRadius,
                            center = Offset(railX, dotY),
                        )
                        drawCircle(
                            color = outlineColor,
                            radius = outerRadius,
                            center = Offset(railX, dotY),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                }
            }
            .padding(start = 32.dp, bottom = if (isLast) 0.dp else 12.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerLowest,
            contentColor = colors.onSurface,
            tonalElevation = 0.dp,
            border = BorderStroke(
                width = if (release.isLatest) 1.5.dp else 1.dp,
                color = if (release.isLatest) colors.primary else colors.outlineVariant,
            ),
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { expanded = !expanded }
                        .semantics { stateDescription = expandStateText }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = release.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface,
                        )
                        if (release.isLatest || release.isPrerelease || release.isInstalled || formattedDate != null) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (release.isLatest) {
                                    TimelineBadge(
                                        label = stringResource(R.string.updates_badge_latest),
                                        containerColor = colors.primaryContainer,
                                        contentColor = colors.onPrimaryContainer,
                                    )
                                }
                                if (release.isPrerelease) {
                                    TimelineBadge(
                                        label = stringResource(R.string.updates_badge_prerelease),
                                        containerColor = colors.tertiaryContainer,
                                        contentColor = colors.onTertiaryContainer,
                                    )
                                }
                                if (release.isInstalled) {
                                    TimelineBadge(
                                        label = stringResource(R.string.updates_badge_installed),
                                        containerColor = colors.secondaryContainer,
                                        contentColor = colors.onSecondaryContainer,
                                    )
                                }
                                if (formattedDate != null) {
                                    Text(
                                        text = formattedDate,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.rotate(chevronRotation),
                    )
                }

                AnimatedVisibility(
                    visible = expanded,
                    enter = expressiveExpandEnter(),
                    exit = expressiveExpandExit(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (parsed.isEmpty) {
                            Text(
                                text = stringResource(R.string.updates_no_notes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                        } else {
                            parsed.sections.forEach { section ->
                                ReleaseCategoryCard(
                                    releaseKey = release.key,
                                    section = section,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineBadge(
    label: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 0.dp,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
        )
    }
}

@Composable
private fun ReleaseCategoryCard(
    releaseKey: String,
    section: ChangelogSection,
) {
    val colors = MaterialTheme.colorScheme
    val palette = categoryPalette(section.category)
    val categoryTitle = when (section.category) {
        ReleaseCategory.NEW -> stringResource(R.string.updates_category_new)
        ReleaseCategory.FIXES -> stringResource(R.string.updates_category_fixes)
        ReleaseCategory.PERFORMANCE -> stringResource(R.string.updates_category_performance)
        ReleaseCategory.IMPROVEMENTS -> stringResource(R.string.updates_category_improvements)
        ReleaseCategory.OTHER -> section.heading.ifBlank { stringResource(R.string.updates_category_other) }
    }
    var showAll by rememberSaveable(releaseKey, section.category.name) { mutableStateOf(false) }
    val showAllRotation by animateFloatAsState(
        targetValue = if (showAll) 180f else 0f,
        animationSpec = ExpressiveChevronSpring,
        label = "showAllChevronRotation",
    )
    val hasMore = section.items.size > COLLAPSED_BULLET_LIMIT
    val initialItems = remember(section.items) { section.items.take(COLLAPSED_BULLET_LIMIT) }
    val extraItems = remember(section.items) {
        if (section.items.size > COLLAPSED_BULLET_LIMIT) section.items.drop(COLLAPSED_BULLET_LIMIT) else emptyList()
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(palette.container),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = palette.icon,
                        contentDescription = null,
                        tint = palette.onContainer,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = categoryTitle,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = palette.container,
                    contentColor = palette.onContainer,
                    tonalElevation = 0.dp,
                ) {
                    Text(
                        text = section.items.size.toString(),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            }

            initialItems.forEach { item ->
                ChangelogBulletRow(item)
            }

            if (extraItems.isNotEmpty()) {
                AnimatedVisibility(
                    visible = showAll,
                    enter = expressiveExpandEnter(),
                    exit = expressiveExpandExit(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        extraItems.forEach { item ->
                            ChangelogBulletRow(item)
                        }
                    }
                }
            }

            if (hasMore) {
                TextButton(
                    onClick = { showAll = !showAll },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = if (showAll) {
                            stringResource(R.string.updates_show_less)
                        } else {
                            stringResource(R.string.updates_show_all, section.items.size)
                        },
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(showAllRotation),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChangelogBulletRow(item: String) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = "•",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.primary,
        )
        Text(
            text = item,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun UpdateTransferHero(
    transfer: UpdateTransfer,
    hasInstallPermission: Boolean,
    onMinimize: () -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    showActionButton: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val heroStroke = remember(density) {
        Stroke(width = with(density) { 8.dp.toPx() }, cap = StrokeCap.Round)
    }
    val heroTrackStroke = remember(density) {
        Stroke(width = with(density) { 8.dp.toPx() }, cap = StrokeCap.Round)
    }

    when (transfer) {
        is UpdateTransfer.Downloading -> {
            val rawProgress = if (transfer.update.size > 0L) {
                (transfer.bytes.toFloat() / transfer.update.size.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            val animatedProgress by animateFloatAsState(
                targetValue = rawProgress,
                animationSpec = tween(durationMillis = 300, easing = LinearEasing),
                label = "updateDownloadProgress",
            )
            val percent = (animatedProgress * 100f).roundToInt().coerceIn(0, 100)
            val downloaded = formatUpdateBytes(transfer.bytes)
            val total = formatUpdateBytes(transfer.update.size)
            val detail = transfer.bytesPerSecond?.takeIf { it > 0L }?.let { speed ->
                stringResource(R.string.updates_progress_speed, downloaded, total, formatUpdateBytes(speed))
            } ?: stringResource(R.string.updates_progress, downloaded, total)

            Surface(
                modifier = modifier.fillMaxWidth(),
                shape = SettingsCardShape,
                color = colors.surfaceContainerLowest,
                contentColor = colors.onSurface,
                tonalElevation = 0.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.updates_downloading),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.primary,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = transfer.update.title,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                        textAlign = TextAlign.Center,
                    )

                    Box(
                        modifier = Modifier.size(180.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularWavyProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier.size(180.dp),
                            color = colors.primary,
                            trackColor = colors.surfaceContainerHighest,
                            stroke = heroStroke,
                            trackStroke = heroTrackStroke,
                        )
                        Text(
                            text = stringResource(R.string.updates_download_percent, percent),
                            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }

                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.updates_cancel_short))
                        }
                        FilledTonalButton(
                            onClick = onMinimize,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.updates_minimize))
                        }
                    }
                }
            }
        }

        is UpdateTransfer.Verifying -> {
            IndeterminateTransferCard(
                title = stringResource(R.string.updates_verifying),
                subtitle = stringResource(R.string.updates_verifying_detail),
                versionTitle = transfer.update.title,
                stroke = heroStroke,
                trackStroke = heroTrackStroke,
                modifier = modifier,
            )
        }

        is UpdateTransfer.Installing -> {
            IndeterminateTransferCard(
                title = stringResource(R.string.updates_waiting_installer),
                subtitle = stringResource(R.string.updates_waiting_installer_detail),
                versionTitle = transfer.update.title,
                stroke = heroStroke,
                trackStroke = heroTrackStroke,
                modifier = modifier,
            )
        }

        is UpdateTransfer.Ready -> {
            val needsPermission = !hasInstallPermission || transfer.installError == UpdateFailure.PERMISSION
            val otherError = transfer.installError?.takeIf { it != UpdateFailure.PERMISSION }

            when {
                otherError != null -> {
                    FailedTransferCard(
                        title = transfer.update.title,
                        message = stringResource(updateFailureMessageRes(otherError)),
                        actionLabel = stringResource(R.string.updates_try_again),
                        onAction = onInstall,
                        showActionButton = showActionButton,
                        modifier = modifier,
                    )
                }
                needsPermission -> {
                    Surface(
                        modifier = modifier.fillMaxWidth(),
                        shape = SettingsCardShape,
                        color = colors.surfaceContainerLowest,
                        contentColor = colors.onSurface,
                        tonalElevation = 0.dp,
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                SettingsIconCircle(
                                    icon = Icons.Rounded.Security,
                                    containerColor = colors.primaryContainer,
                                    tint = colors.onPrimaryContainer,
                                )
                                Text(
                                    text = stringResource(R.string.updates_permission_title),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Text(
                                text = stringResource(R.string.updates_permission_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                            if (showActionButton) {
                                Button(
                                    onClick = onInstall,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text(stringResource(R.string.updates_allow_and_install))
                                }
                            }
                        }
                    }
                }
                else -> {
                    Surface(
                        modifier = modifier.fillMaxWidth(),
                        shape = SettingsCardShape,
                        color = colors.surfaceContainerLowest,
                        contentColor = colors.onSurface,
                        tonalElevation = 0.dp,
                        border = BorderStroke(1.dp, colors.primary),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                SettingsIconCircle(
                                    icon = Icons.Rounded.CheckCircle,
                                    containerColor = colors.primaryContainer,
                                    tint = colors.onPrimaryContainer,
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.updates_ready),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.primary,
                                    )
                                    Text(
                                        text = transfer.update.title,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.onSurface,
                                    )
                                }
                            }
                            if (showActionButton) {
                                Button(
                                    onClick = onInstall,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text(stringResource(R.string.updates_install_update))
                                }
                            }
                        }
                    }
                }
            }
        }

        is UpdateTransfer.Failed -> {
            FailedTransferCard(
                title = transfer.update.title,
                message = stringResource(updateFailureMessageRes(transfer.reason)),
                actionLabel = stringResource(R.string.updates_retry),
                onAction = onRetry,
                showActionButton = showActionButton,
                modifier = modifier,
            )
        }

        UpdateTransfer.Idle -> Unit
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun IndeterminateTransferCard(
    title: String,
    subtitle: String,
    versionTitle: String,
    stroke: Stroke,
    trackStroke: Stroke,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SettingsCardShape,
        color = colors.surfaceContainerLowest,
        contentColor = colors.onSurface,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = versionTitle,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
                textAlign = TextAlign.Center,
            )
            CircularWavyProgressIndicator(
                modifier = Modifier.size(140.dp),
                color = colors.primary,
                trackColor = colors.surfaceContainerHighest,
                stroke = stroke,
                trackStroke = trackStroke,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                },
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun FailedTransferCard(
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
    showActionButton: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SettingsCardShape,
        color = colors.errorContainer,
        contentColor = colors.onErrorContainer,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsIconCircle(
                    icon = Icons.Rounded.ErrorOutline,
                    containerColor = colors.error,
                    tint = colors.onError,
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onErrorContainer,
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onErrorContainer,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            if (showActionButton) {
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.error,
                        contentColor = colors.onError,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
internal fun LibraryUpdateBanner(
    offerTitle: String,
    statusLabel: String,
    isReady: Boolean,
    downloadProgress: Float?,
    isFailed: Boolean,
    onClick: () -> Unit,
    onDismiss: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "bannerPressScale",
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (pressed) 16.dp else 22.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "bannerPressCorner",
    )

    val containerColor = if (isFailed) colors.errorContainer else colors.surfaceContainerLowest
    val contentColor = if (isFailed) colors.onErrorContainer else colors.onSurface
    val accentColor = if (isFailed) colors.error else colors.primary
    val badgeBg = when {
        isFailed -> colors.error
        isReady -> colors.primary
        else -> colors.primaryContainer
    }
    val badgeFg = when {
        isFailed -> colors.onError
        isReady -> colors.onPrimary
        else -> colors.onPrimaryContainer
    }
    val chevronColor = if (isFailed) colors.onErrorContainer else colors.onSurfaceVariant

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, if (isFailed) colors.error else colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 14.dp,
                    top = 10.dp,
                    end = if (onDismiss != null) 4.dp else 14.dp,
                    bottom = 10.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(badgeBg),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        downloadProgress != null -> {
                            CircularProgressIndicator(
                                progress = { downloadProgress.coerceIn(0f, 1f) },
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.5.dp,
                                color = badgeFg,
                                trackColor = colors.surfaceContainerHighest,
                            )
                        }
                        else -> {
                            Icon(
                                imageVector = when {
                                    isFailed -> Icons.Rounded.ErrorOutline
                                    isReady -> Icons.Rounded.SystemUpdate
                                    else -> Icons.Rounded.Download
                                },
                                contentDescription = null,
                                tint = badgeFg,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isFailed) colors.onErrorContainer else accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = offerTitle,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = chevronColor,
                    modifier = Modifier.size(20.dp),
                )

                if (onDismiss != null) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(20.dp)
                            .background(if (isFailed) colors.error else colors.outlineVariant),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.updates_close_notice),
                            tint = chevronColor,
                        )
                    }
                }
            }

            if (downloadProgress != null) {
                LinearProgressIndicator(
                    progress = { downloadProgress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = if (onDismiss != null) 10.dp else 0.dp),
                    color = colors.primary,
                    trackColor = colors.surfaceContainerHighest,
                )
            }
        }
    }
}

private data class CategoryPalette(
    val icon: ImageVector,
    val container: Color,
    val onContainer: Color,
)

@Composable
private fun categoryPalette(category: ReleaseCategory): CategoryPalette {
    val colors = MaterialTheme.colorScheme
    return when (category) {
        ReleaseCategory.NEW -> CategoryPalette(
            icon = Icons.Rounded.AutoAwesome,
            container = colors.primaryContainer,
            onContainer = colors.onPrimaryContainer,
        )
        ReleaseCategory.PERFORMANCE -> CategoryPalette(
            icon = Icons.Rounded.Speed,
            container = colors.tertiaryContainer,
            onContainer = colors.onTertiaryContainer,
        )
        ReleaseCategory.FIXES -> CategoryPalette(
            icon = Icons.Rounded.BugReport,
            container = colors.secondaryContainer,
            onContainer = colors.onSecondaryContainer,
        )
        ReleaseCategory.IMPROVEMENTS -> CategoryPalette(
            icon = Icons.Rounded.Tune,
            container = colors.surfaceContainerHigh,
            onContainer = colors.onSurface,
        )
        ReleaseCategory.OTHER -> CategoryPalette(
            icon = Icons.AutoMirrored.Rounded.Notes,
            container = colors.surfaceContainer,
            onContainer = colors.onSurfaceVariant,
        )
    }
}

internal fun appUiLocale(): Locale = Locale.ENGLISH

internal fun formatReleaseDate(raw: String?, locale: Locale = appUiLocale()): String? {
    val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    return runCatching {
        Instant.parse(text).atZone(ZoneId.systemDefault()).toLocalDate().format(formatter)
    }.recoverCatching {
        LocalDate.parse(text.take(10)).format(formatter)
    }.getOrElse { text }
}

internal fun formatUpdateBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1000.0 && unit < units.lastIndex) {
        value /= 1000.0
        unit++
    }
    val pattern = if (value >= 100.0 || unit == 0) "%.0f %s" else "%.1f %s"
    return String.format(appUiLocale(), pattern, value, units[unit])
}

internal fun updateFailureMessageRes(failure: UpdateFailure): Int = when (failure) {
    UpdateFailure.NETWORK -> R.string.updates_download_network_error
    UpdateFailure.STORAGE -> R.string.updates_storage_error
    UpdateFailure.INVALID -> R.string.updates_invalid_error
    UpdateFailure.INTERRUPTED -> R.string.updates_interrupted
    UpdateFailure.PERMISSION -> R.string.updates_permission_error
    UpdateFailure.INSTALLATION -> R.string.updates_install_error
}
