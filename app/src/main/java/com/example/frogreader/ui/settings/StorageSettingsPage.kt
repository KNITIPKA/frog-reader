package com.example.frogreader.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.frogreader.R
import com.example.frogreader.data.StorageBreakdown
import com.example.frogreader.data.StorageOptimizationOpportunity
import com.example.frogreader.data.StorageSnapshot
import com.example.frogreader.ui.theme.LocalFrogColors
import java.text.NumberFormat
import kotlin.math.max

internal enum class StorageCategory {
    BOOKS,
    COVERS,
    FONTS,
    CACHE,
    DATA,
}

internal data class StorageCategoryUsage(
    val category: StorageCategory,
    val bytes: Long,
)

internal data class StorageSegmentFraction(
    val category: StorageCategory,
    val bytes: Long,
    val fraction: Float,
)

private const val MIN_VISIBLE_SEGMENT_FRACTION = 0.04f

internal fun StorageBreakdown.bytesFor(category: StorageCategory): Long = when (category) {
    StorageCategory.BOOKS -> booksBytes
    StorageCategory.COVERS -> coversBytes
    StorageCategory.FONTS -> fontsBytes
    StorageCategory.CACHE -> readerCacheBytes
    StorageCategory.DATA -> databaseBytes
}.coerceAtLeast(0L)

/**
 * Returns storage categories ordered from largest to smallest byte size so the
 * segmented bar, legend, accessibility summary, and breakdown rows share one
 * descending visual hierarchy.
 */
internal fun orderedStorageCategoryUsage(
    breakdown: StorageBreakdown,
): List<StorageCategoryUsage> = StorageCategory.entries
    .map { category -> StorageCategoryUsage(category, breakdown.bytesFor(category)) }
    .sortedByDescending { it.bytes }

/**
 * Computes normalized display fractions (`0f..1f`) for the segmented storage bar,
 * ordered from largest to smallest category. Non-zero categories receive at least
 * [MIN_VISIBLE_SEGMENT_FRACTION] so small items remain legible alongside large book
 * files, and fractions sum to `1f` whenever total bytes are positive.
 */
internal fun computeStorageSegmentFractions(
    breakdown: StorageBreakdown,
): List<StorageSegmentFraction> {
    val entries = orderedStorageCategoryUsage(breakdown)
    val total = entries.sumOf { it.bytes }
    if (total <= 0L) {
        return entries.map { (category, bytes) -> StorageSegmentFraction(category, bytes, 0f) }
    }
    val raw = entries.map { (category, bytes) ->
        val fraction = if (bytes > 0L) {
            max(bytes.toDouble() / total.toDouble(), MIN_VISIBLE_SEGMENT_FRACTION.toDouble()).toFloat()
        } else {
            0f
        }
        Triple(category, bytes, fraction)
    }
    val sum = raw.sumOf { it.third.toDouble() }.toFloat().coerceAtLeast(1f)
    return raw.map { (category, bytes, weight) ->
        StorageSegmentFraction(
            category = category,
            bytes = bytes,
            fraction = if (bytes > 0L) weight / sum else 0f,
        )
    }
}

@Composable
internal fun StorageSettingsPage(
    viewModel: StorageViewModel,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    onSnapshotMeasured: (StorageSnapshot) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val currentOnShowMessage by rememberUpdatedState(onShowMessage)
    val currentOnSnapshotMeasured by rememberUpdatedState(onSnapshotMeasured)

    LaunchedEffect(viewModel) {
        viewModel.refresh()
    }

    LaunchedEffect(state.snapshot) {
        state.snapshot?.let { currentOnSnapshotMeasured(it) }
    }

    LaunchedEffect(viewModel, resources) {
        viewModel.events.collect { event ->
            val message = when (event) {
                is StorageEvent.CacheCleared -> if (event.freedBytes > 0L) {
                    resources.getString(R.string.storage_snackbar_cache_cleared, formatBytes(event.freedBytes))
                } else {
                    resources.getString(R.string.storage_snackbar_cache_already_clear)
                }

                is StorageEvent.LibraryOptimized -> if (event.freedBytes > 0L) {
                    resources.getString(R.string.storage_snackbar_optimized_freed, formatBytes(event.freedBytes))
                } else {
                    resources.getString(R.string.storage_snackbar_optimized_no_savings)
                }

                is StorageEvent.OperationFailed -> when (event.action) {
                    StorageFailureAction.CLEAR_CACHE -> resources.getString(R.string.storage_snackbar_clear_failed)
                    StorageFailureAction.OPTIMIZE -> resources.getString(R.string.storage_snackbar_optimize_failed)
                }
            }
            currentOnShowMessage(message)
        }
    }

    StorageSettingsContent(
        state = state,
        onBack = onBack,
        onClearCache = viewModel::clearReaderCache,
        onOptimize = viewModel::optimizeExistingLibrary,
        onRetry = viewModel::refresh,
    )
}

@Composable
internal fun StorageSettingsContent(
    state: StorageUiState,
    onBack: () -> Unit,
    onClearCache: () -> Unit,
    onOptimize: () -> Unit,
    onRetry: () -> Unit,
) {
    val snapshot = state.snapshot

    SettingsPageScaffold(
        title = stringResource(R.string.settings_storage_title),
        onBack = onBack,
    ) {
        StorageHeroCard(
            state = state,
            onClearCache = onClearCache,
            onRetry = onRetry,
        )

        if (snapshot != null) {
            Spacer(Modifier.height(24.dp))
            SettingsSectionLabel(stringResource(R.string.storage_breakdown_section))
            StorageBreakdownCard(breakdown = snapshot.breakdown)

            Spacer(Modifier.height(24.dp))
            SettingsSectionLabel(stringResource(R.string.storage_optimize_section))
            StorageOptimizeCard(
                opportunity = snapshot.optimization,
                activeOperation = state.activeOperation,
                isBusy = state.isBusy,
                onOptimize = onOptimize,
            )

            SettingsHelper(stringResource(R.string.storage_footer_reassurance))
        }
    }
}

@Composable
private fun StorageHeroCard(
    state: StorageUiState,
    onClearCache: () -> Unit,
    onRetry: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val snapshot = state.snapshot

    SettingsCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when {
                snapshot == null && state.loadError != null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.storage_load_error),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                            color = colors.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.storage_load_error_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    FilledTonalButton(
                        onClick = onRetry,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.storage_retry))
                    }
                }

                snapshot == null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.storage_hero_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(R.string.storage_measuring),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface,
                        )
                    }
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape),
                        trackColor = colors.surfaceContainerHigh,
                    )
                }

                else -> {
                    val breakdown = snapshot.breakdown
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.storage_hero_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurfaceVariant,
                        )
                        AnimatedContent(
                            targetState = formatBytes(breakdown.totalBytes),
                            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                            label = "storageTotalSize",
                        ) { formattedTotal ->
                            Text(
                                text = formattedTotal,
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    fontSize = 32.sp,
                                    lineHeight = 38.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = colors.onSurface,
                            )
                        }
                        Text(
                            text = heroSummaryText(breakdown),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = colors.onSurfaceVariant,
                        )
                    }

                    StorageSegmentedBar(breakdown = breakdown)

                    if (breakdown.totalBytes > 0L) {
                        StorageLegend(breakdown = breakdown)
                    }

                    ClearCacheActionButton(
                        cacheBytes = breakdown.readerCacheBytes,
                        activeOperation = state.activeOperation,
                        isBusy = state.isBusy,
                        onClearCache = onClearCache,
                    )
                }
            }
        }
    }
}

@Composable
private fun heroSummaryText(breakdown: StorageBreakdown): String {
    val booksLabel = pluralStringResource(
        R.plurals.storage_books_count,
        breakdown.booksCount,
        breakdown.booksCount,
    )
    return when {
        breakdown.booksCount == 0 && breakdown.readerCacheBytes > 0L -> stringResource(
            R.string.storage_summary_cache_only,
            formatBytes(breakdown.readerCacheBytes),
        )
        breakdown.booksCount == 0 && breakdown.totalBytes == 0L -> stringResource(
            R.string.storage_empty_summary,
        )
        breakdown.readerCacheBytes > 0L -> stringResource(
            R.string.storage_summary_books_and_cache,
            booksLabel,
            formatBytes(breakdown.readerCacheBytes),
        )
        else -> stringResource(
            R.string.storage_summary_books_clean_cache,
            booksLabel,
        )
    }
}

@Composable
private fun StorageSegmentedBar(breakdown: StorageBreakdown) {
    val colors = MaterialTheme.colorScheme
    val targets = computeStorageSegmentFractions(breakdown)
    val animSpec = tween<Float>(durationMillis = 380, easing = FastOutSlowInEasing)

    val booksFraction by animateFloatAsState(
        targetValue = targets.first { it.category == StorageCategory.BOOKS }.fraction,
        animationSpec = animSpec,
        label = "booksSegment",
    )
    val coversFraction by animateFloatAsState(
        targetValue = targets.first { it.category == StorageCategory.COVERS }.fraction,
        animationSpec = animSpec,
        label = "coversSegment",
    )
    val fontsFraction by animateFloatAsState(
        targetValue = targets.first { it.category == StorageCategory.FONTS }.fraction,
        animationSpec = animSpec,
        label = "fontsSegment",
    )
    val cacheFraction by animateFloatAsState(
        targetValue = targets.first { it.category == StorageCategory.CACHE }.fraction,
        animationSpec = animSpec,
        label = "cacheSegment",
    )
    val dataFraction by animateFloatAsState(
        targetValue = targets.first { it.category == StorageCategory.DATA }.fraction,
        animationSpec = animSpec,
        label = "dataSegment",
    )

    val animatedFractions = mapOf(
        StorageCategory.BOOKS to booksFraction,
        StorageCategory.COVERS to coversFraction,
        StorageCategory.FONTS to fontsFraction,
        StorageCategory.CACHE to cacheFraction,
        StorageCategory.DATA to dataFraction,
    )
    val animatedSegments = targets.map { it.category to animatedFractions.getValue(it.category) }
    val segmentColors = mapOf(
        StorageCategory.BOOKS to categoryColor(StorageCategory.BOOKS),
        StorageCategory.COVERS to categoryColor(StorageCategory.COVERS),
        StorageCategory.FONTS to categoryColor(StorageCategory.FONTS),
        StorageCategory.CACHE to categoryColor(StorageCategory.CACHE),
        StorageCategory.DATA to categoryColor(StorageCategory.DATA),
    )
    val emptyTrackColor = colors.surfaceContainerHigh
    val accessibilitySummary = storageBarAccessibilityDescription(breakdown)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(12.dp)
            .semantics { contentDescription = accessibilitySummary },
    ) {
        val corner = CornerRadius(size.height / 2f, size.height / 2f)
        val visible = animatedSegments.filter { it.second > 0.002f }
        if (visible.isEmpty()) {
            drawRoundRect(
                color = emptyTrackColor,
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = corner,
            )
            return@Canvas
        }

        val gapPx = 2.dp.toPx()
        val totalGap = gapPx * (visible.size - 1)
        val availableWidth = (size.width - totalGap).coerceAtLeast(0f)
        val totalWeight = visible.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(0.0001f)
        val minWidthPx = 4.dp.toPx().coerceAtMost(availableWidth / visible.size)

        val rawWidths = visible.map { (_, weight) -> (weight / totalWeight) * availableWidth }
        val adjustedWidths = rawWidths.map { max(it, minWidthPx) }
        val widthSum = adjustedWidths.sum().coerceAtLeast(1f)
        val scale = availableWidth / widthSum

        var currentX = 0f
        visible.forEachIndexed { index, (category, _) ->
            val segmentWidth = adjustedWidths[index] * scale
            if (segmentWidth > 0f) {
                drawRoundRect(
                    color = segmentColors.getValue(category),
                    topLeft = Offset(currentX, 0f),
                    size = Size(segmentWidth, size.height),
                    cornerRadius = corner,
                )
            }
            currentX += segmentWidth + gapPx
        }
    }
}

@Composable
private fun storageBarAccessibilityDescription(breakdown: StorageBreakdown): String {
    val parts = orderedStorageCategoryUsage(breakdown)
        .filter { it.bytes > 0L }
        .map { (category, bytes) ->
            stringResource(
                R.string.storage_bar_a11y_item,
                categoryTitle(category),
                formatBytes(bytes),
            )
        }
    return if (parts.isEmpty()) {
        stringResource(R.string.storage_bar_a11y_empty)
    } else {
        stringResource(R.string.storage_bar_a11y_summary, parts.joinToString(", "))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StorageLegend(breakdown: StorageBreakdown) {
    val items = orderedStorageCategoryUsage(breakdown)
        .filter { it.bytes > 0L }
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { (category, bytes) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(categoryColor(category)),
                )
                Text(
                    text = categoryTitle(category),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = formatBytes(bytes),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ClearCacheActionButton(
    cacheBytes: Long,
    activeOperation: StorageOperation,
    isBusy: Boolean,
    onClearCache: () -> Unit,
) {
    when {
        activeOperation is StorageOperation.ClearingCache -> {
            Button(
                onClick = {},
                enabled = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.storage_clearing_cache))
            }
        }

        cacheBytes > 0L -> {
            Button(
                onClick = onClearCache,
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CleaningServices,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.storage_clear_cache_action, formatBytes(cacheBytes)),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
        }

        else -> {
            FilledTonalButton(
                onClick = {},
                enabled = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.storage_clear_cache_clean))
            }
        }
    }
}

@Composable
private fun StorageBreakdownCard(breakdown: StorageBreakdown) {
    val items = orderedStorageCategoryUsage(breakdown)
    SettingsCard {
        items.forEachIndexed { index, (category, bytes) ->
            if (index > 0) SettingsDivider()
            StorageBreakdownRow(
                icon = categoryIcon(category),
                dotColor = categoryColor(category),
                title = categoryTitle(category),
                subtitle = categorySubtitle(category, breakdown),
                bytes = bytes,
            )
        }
    }
}

private fun categoryIcon(category: StorageCategory): ImageVector = when (category) {
    StorageCategory.BOOKS -> Icons.AutoMirrored.Rounded.MenuBook
    StorageCategory.COVERS -> Icons.Rounded.Image
    StorageCategory.FONTS -> Icons.Rounded.FontDownload
    StorageCategory.CACHE -> Icons.Rounded.Cached
    StorageCategory.DATA -> Icons.Rounded.Storage
}

@Composable
private fun categoryTitle(category: StorageCategory): String = when (category) {
    StorageCategory.BOOKS -> stringResource(R.string.storage_category_books)
    StorageCategory.COVERS -> stringResource(R.string.storage_category_covers)
    StorageCategory.FONTS -> stringResource(R.string.storage_category_fonts)
    StorageCategory.CACHE -> stringResource(R.string.storage_category_cache)
    StorageCategory.DATA -> stringResource(R.string.storage_category_data)
}

@Composable
private fun categorySubtitle(
    category: StorageCategory,
    breakdown: StorageBreakdown,
): String = when (category) {
    StorageCategory.BOOKS -> if (breakdown.booksCount > 0) {
        stringResource(
            R.string.storage_books_subtitle,
            pluralStringResource(R.plurals.storage_books_count, breakdown.booksCount, breakdown.booksCount),
        )
    } else {
        stringResource(R.string.storage_books_subtitle_empty)
    }

    StorageCategory.COVERS -> if (breakdown.coversCount > 0) {
        stringResource(
            R.string.storage_covers_subtitle,
            pluralStringResource(R.plurals.storage_covers_count, breakdown.coversCount, breakdown.coversCount),
        )
    } else {
        stringResource(R.string.storage_covers_subtitle_empty)
    }

    StorageCategory.FONTS -> if (breakdown.fontsCount > 0) {
        stringResource(
            R.string.storage_fonts_subtitle,
            pluralStringResource(R.plurals.storage_fonts_count, breakdown.fontsCount, breakdown.fontsCount),
        )
    } else {
        stringResource(R.string.storage_fonts_subtitle_empty)
    }

    StorageCategory.CACHE -> stringResource(R.string.storage_cache_subtitle)
    StorageCategory.DATA -> stringResource(R.string.storage_data_subtitle)
}

@Composable
private fun StorageBreakdownRow(
    icon: ImageVector,
    dotColor: Color,
    title: String,
    subtitle: String,
    bytes: Long,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsIconCircle(
            icon = icon,
            containerColor = colors.secondaryContainer,
            tint = colors.onSecondaryContainer,
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.1.sp,
                    ),
                    color = colors.onSurface,
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                ),
                color = colors.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = formatBytes(bytes),
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
            color = colors.onSurface,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun StorageOptimizeCard(
    opportunity: StorageOptimizationOpportunity,
    activeOperation: StorageOperation,
    isBusy: Boolean,
    onOptimize: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val optimizing = activeOperation as? StorageOperation.Optimizing

    SettingsCard {
        when {
            optimizing != null -> {
                val progress = if (optimizing.total > 0) {
                    (optimizing.done.toFloat() / optimizing.total.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (optimizing.total > 0) {
                                stringResource(
                                    R.string.storage_optimizing_progress,
                                    optimizing.done,
                                    optimizing.total,
                                )
                            } else {
                                stringResource(R.string.storage_optimizing_preparing)
                            },
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum",
                            ),
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (optimizing.total > 0) {
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = NumberFormat.getPercentInstance().format(progress.toDouble()),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }

                    if (optimizing.total > 0) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape),
                            trackColor = colors.surfaceContainerHigh,
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape),
                            trackColor = colors.surfaceContainerHigh,
                        )
                    }

                    Text(
                        text = stringResource(R.string.storage_optimizing_reassurance),
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                        color = colors.onSurfaceVariant,
                    )
                }
            }

            opportunity.hasWork -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        SettingsIconCircle(
                            icon = Icons.Rounded.Compress,
                            containerColor = colors.secondaryContainer,
                            tint = colors.onSecondaryContainer,
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.storage_optimize_title),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 16.sp,
                                    lineHeight = 22.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = colors.onSurface,
                            )
                            Text(
                                text = optimizationDescription(opportunity),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = onOptimize,
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.storage_optimize_action))
                    }
                }
            }

            else -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {}
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SettingsIconCircle(
                        icon = Icons.Rounded.CheckCircle,
                        containerColor = colors.secondaryContainer,
                        tint = colors.primary,
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.storage_optimized_title),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                lineHeight = 22.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = colors.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.storage_optimized_subtitle),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            ),
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun optimizationDescription(opportunity: StorageOptimizationOpportunity): String {
    val hasFb2 = opportunity.plainFb2Count > 0
    val hasCovers = opportunity.oversizedCoverCount > 0
    val fb2Label = pluralStringResource(
        R.plurals.storage_plain_fb2_count,
        opportunity.plainFb2Count,
        opportunity.plainFb2Count,
    )
    val coversLabel = pluralStringResource(
        R.plurals.storage_oversized_covers_count,
        opportunity.oversizedCoverCount,
        opportunity.oversizedCoverCount,
    )
    return when {
        hasFb2 && hasCovers -> stringResource(
            R.string.storage_optimize_desc_both,
            fb2Label,
            formatBytes(opportunity.plainFb2Bytes),
            coversLabel,
            formatBytes(opportunity.oversizedCoverBytes),
        )
        hasFb2 -> stringResource(
            R.string.storage_optimize_desc_fb2_only,
            fb2Label,
            formatBytes(opportunity.plainFb2Bytes),
        )
        else -> stringResource(
            R.string.storage_optimize_desc_covers_only,
            coversLabel,
            formatBytes(opportunity.oversizedCoverBytes),
        )
    }
}

@Composable
private fun categoryColor(category: StorageCategory): Color {
    val segments = LocalFrogColors.current.storageSegments
    return when (category) {
        StorageCategory.BOOKS -> segments.books
        StorageCategory.COVERS -> segments.covers
        StorageCategory.FONTS -> segments.fonts
        StorageCategory.CACHE -> segments.cache
        StorageCategory.DATA -> segments.data
    }
}
