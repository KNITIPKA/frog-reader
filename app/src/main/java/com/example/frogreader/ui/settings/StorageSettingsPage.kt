package com.example.frogreader.ui.settings

import com.example.frogreader.ui.components.ButtonTone
import com.example.frogreader.ui.components.FrogButton
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.components.MessageTone
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.example.frogreader.ui.library.GlidingChips
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.rememberLast
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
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
    onShowMessage: (String, MessageTone) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val currentOnShowMessage by rememberUpdatedState(onShowMessage)

    LaunchedEffect(viewModel) {
        viewModel.refresh()
    }

    val haptics = LocalFrogHaptics.current
    LaunchedEffect(viewModel, resources) {
        viewModel.events.collect { event ->
            if (event is StorageEvent.OperationFailed) haptics.reject() else haptics.confirm()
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
            currentOnShowMessage(message, when (event) {
                is StorageEvent.OperationFailed -> MessageTone.PROBLEM
                is StorageEvent.LibraryOptimized -> if (event.freedBytes > 0L) MessageTone.DONE else MessageTone.NOTE
                is StorageEvent.CacheCleared -> if (event.freedBytes > 0L) MessageTone.DONE else MessageTone.NOTE
            })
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

        // The last thing on the page: it only has to fade in, nothing below it moves.
        AnimatedVisibility(snapshot != null, enter = fadeIn(FrogMotion.fadeAlpha), exit = ExitTransition.None) { Column {
            if (snapshot == null) return@Column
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
            // Room for the message about the result, so it does not lie on the text.
            Spacer(Modifier.height(56.dp))
        } }
    }
}

@Composable
private fun StorageHeroCard(
    state: StorageUiState,
    onClearCache: () -> Unit,
    onRetry: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme

    SettingsCard {
        Swap(
            state, Modifier.fillMaxWidth().padding(20.dp), Alignment.TopStart,
            contentKey = { if (it.snapshot != null) 0 else if (it.loadError != null) 1 else 2 },
        ) { state -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val snapshot = state.snapshot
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
                    FrogButton(
                        onClick = onRetry,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        tone = ButtonTone.QUIET,
                    ) {
                        Icon(frogIcon(R.drawable.ic_fr_refresh_cw), contentDescription = null, modifier = Modifier.size(18.dp))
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
                        Swap(formatBytes(breakdown.totalBytes), alignment = Alignment.TopStart) { formattedTotal ->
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
                        Swap(heroSummaryText(breakdown), Modifier.fillMaxWidth(), Alignment.TopStart) { summary ->
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 14.sp,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = colors.onSurfaceVariant,
                            )
                        }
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
        } }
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

/** The order the page opened with: when a part shrinks, it does so in its place instead of running to the end. */
@Composable
private fun rememberCategoryOrder(breakdown: StorageBreakdown): List<StorageCategory> =
    remember { orderedStorageCategoryUsage(breakdown).map { it.category } }

@Composable
private fun StorageSegmentedBar(breakdown: StorageBreakdown) {
    val targets = remember(breakdown) { computeStorageSegmentFractions(breakdown).associate { it.category to it.fraction } }
    val segments = rememberCategoryOrder(breakdown).map { category ->
        categoryColor(category) to
            animateFloatAsState(targets.getValue(category), FrogMotion.fill(.001f), label = "storageSegment")
    }
    val emptyTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val accessibilitySummary = storageBarAccessibilityDescription(breakdown)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(12.dp)
            .semantics { contentDescription = accessibilitySummary },
    ) {
        val corner = CornerRadius(size.height / 2f, size.height / 2f)
        val visible = segments.filter { (_, fraction) -> fraction.value > 0.001f }
        if (visible.isEmpty()) {
            drawRoundRect(color = emptyTrackColor, cornerRadius = corner)
            return@Canvas
        }
        // A part on its way out takes its smallest width and its gap along with it.
        val presence = visible.map { (_, fraction) -> (fraction.value / MIN_VISIBLE_SEGMENT_FRACTION).coerceAtMost(1f) }
        val gap = 2.dp.toPx()
        val available = (size.width - gap * (presence.sum() - 1f).coerceAtLeast(0f)).coerceAtLeast(0f)
        val least = 4.dp.toPx().coerceAtMost(available / visible.size)
        val widths = visible.mapIndexed { index, (_, fraction) -> max(fraction.value * available, least * presence[index]) }
        val scale = available / widths.sum().coerceAtLeast(1f)

        var x = 0f
        visible.forEachIndexed { index, (color, _) ->
            val width = widths[index] * scale
            drawRoundRect(color, Offset(x, 0f), Size(width, size.height), corner)
            x += width + gap * presence[index]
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

@Composable
private fun StorageLegend(breakdown: StorageBreakdown) {
    val names = rememberCategoryOrder(breakdown).filter { breakdown.bytesFor(it) > 0L }.map { it.name }
    Box(Modifier.fillMaxWidth()) {
        GlidingChips(names, gap = 14.dp, lineGap = 8.dp) { name ->
            val category = StorageCategory.valueOf(name)
            // Its last size, not a zero, while it leaves.
            val bytes = rememberLast(breakdown.bytesFor(category).takeIf { it > 0L }) ?: 0L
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
                Swap(formatBytes(bytes)) { size ->
                    Text(
                        text = size,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
    val step = when {
        activeOperation is StorageOperation.ClearingCache -> ClearStep.CLEARING
        cacheBytes > 0L -> ClearStep.OFFER
        else -> ClearStep.CLEAN
    }
    val offered = rememberLast(cacheBytes.takeIf { it > 0L }) ?: 0L
    Swap(step, Modifier.fillMaxWidth()) { shown -> when (shown) {
        ClearStep.CLEARING -> {
            FrogButton(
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

        ClearStep.OFFER -> {
            FrogButton(
                onClick = onClearCache,
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
            ) {
                Icon(
                    imageVector = frogIcon(R.drawable.ic_fr_brush_cleaning),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.storage_clear_cache_action, formatBytes(offered)),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
        }

        ClearStep.CLEAN -> {
            FrogButton(
                onClick = {},
                enabled = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
                tone = ButtonTone.QUIET,
            ) {
                Icon(
                    imageVector = frogIcon(R.drawable.ic_fr_circle_check),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.storage_clear_cache_clean))
            }
        }
    } }
}

private enum class ClearStep { OFFER, CLEARING, CLEAN }

@Composable
private fun StorageBreakdownCard(breakdown: StorageBreakdown) {
    SettingsCard {
        rememberCategoryOrder(breakdown).forEachIndexed { index, category ->
            if (index > 0) SettingsDivider()
            StorageBreakdownRow(
                icon = categoryIcon(category),
                dotColor = categoryColor(category),
                title = categoryTitle(category),
                subtitle = categorySubtitle(category, breakdown),
                bytes = breakdown.bytesFor(category),
            )
        }
    }
}

@Composable
private fun categoryIcon(category: StorageCategory): ImageVector = when (category) {
    StorageCategory.BOOKS -> frogIcon(R.drawable.ic_fr_book_open)
    StorageCategory.COVERS -> frogIcon(R.drawable.ic_fr_image)
    StorageCategory.FONTS -> frogIcon(R.drawable.ic_fr_type)
    StorageCategory.CACHE -> frogIcon(R.drawable.ic_fr_refresh_cw)
    StorageCategory.DATA -> frogIcon(R.drawable.ic_fr_hard_drive)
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
            containerColor = colors.highlightSurface,
            tint = colors.onHighlightSurface,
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
        Swap(formatBytes(bytes), alignment = Alignment.CenterEnd) { size ->
            Text(
                text = size,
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
}

@Composable
private fun StorageOptimizeCard(
    opportunity: StorageOptimizationOpportunity,
    activeOperation: StorageOperation,
    isBusy: Boolean,
    onOptimize: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val card = OptimizeCard(activeOperation as? StorageOperation.Optimizing, opportunity)

    SettingsCard {
        Swap(card, Modifier.fillMaxWidth(), Alignment.TopStart, contentKey = OptimizeCard::key) { (optimizing, opportunity) -> when {
            optimizing != null -> {
                val progress = if (optimizing.total > 0) {
                    (optimizing.done.toFloat() / optimizing.total.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val percentFormat = remember { NumberFormat.getPercentInstance(appUiLocale()) }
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
                                text = percentFormat.format(progress.toDouble()),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }

                    val shown = animateFloatAsState(progress, FrogMotion.fill(.001f), label = "optimizeProgress")
                    Swap(optimizing.total > 0) { known -> if (known) {
                        LinearProgressIndicator(
                            progress = { shown.value },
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
                    } }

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
                            icon = frogIcon(R.drawable.ic_fr_shrink),
                            containerColor = colors.highlightSurface,
                            tint = colors.onHighlightSurface,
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

                    FrogButton(
                        onClick = onOptimize,
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        tone = ButtonTone.QUIET,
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
                        icon = frogIcon(R.drawable.ic_fr_circle_check),
                        containerColor = colors.highlightSurface,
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
        } }
    }
}

private data class OptimizeCard(val running: StorageOperation.Optimizing?, val opportunity: StorageOptimizationOpportunity) {
    val key get() = if (running != null) 0 else if (opportunity.hasWork) 1 else 2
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
