package com.example.frogreader.ui.reader

import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.ReaderChromeStyle
import com.example.frogreader.ui.theme.farEdge
import com.example.frogreader.ui.theme.textureOver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/** Fade the whole bar with room for its shadow, without changing its measured bounds. */
@Composable
internal fun AnimatedVisibilityScope.readerBarFade(): Modifier {
    val opacity = transition.animateFloat(
        transitionSpec = { spring(stiffness = Spring.StiffnessMediumLow) },
        label = "readerBarAlpha",
    ) { state -> if (state == EnterExitState.Visible) 1f else 0f }
    val shadowOutsets = remember { LayerOutsets(horizontal = 12.dp, vertical = 12.dp) }
    return Modifier.graphicsLayer {
        alpha = opacity.value
        // A default fade clips drawing to the bar's bounds while alpha < 1,
        // hiding the classic edge shadow until the animation finishes.
        outsets = shadowOutsets
    }
}

private val ReaderChromeMorph = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 550f,
    visibilityThreshold = 0.002f,
)

/** Continuous morph fraction: `0f` = Classic ([ReaderChromeStyle.REGULAR]), `1f` = Floating. */
@Composable
internal fun rememberReaderChromeFloatingProgress(chromeStyle: ReaderChromeStyle): State<Float> =
    animateFloatAsState(
        targetValue = if (chromeStyle == ReaderChromeStyle.FLOATING) 1f else 0f,
        animationSpec = ReaderChromeMorph,
        label = "readerChromeFloatingProgress",
    )

/** Shared bar geometry for the live reader and its debug fixtures. */
@Composable
internal fun ReaderBarSurface(
    colors: ReaderColors,
    chromeStyle: ReaderChromeStyle,
    topBar: Boolean,
    modifier: Modifier = Modifier,
    containerColor: Color = colors.chrome,
    showContainer: Boolean = true,
    floatingProgress: Float? = null,
    content: @Composable () -> Unit,
) {
    val progress = (floatingProgress ?: rememberReaderChromeFloatingProgress(chromeStyle).value).coerceIn(0f, 1f)
    val classicWeight = 1f - progress
    val radius = lerp(0.dp, 28.dp, progress)
    val translucent = containerColor.alpha < 1f
    val light = colors.background.luminance() > 0.5f
    // Full-width bars only need separation at the edge facing the page.
    // A single soft falloff avoids the dark seam of a divider plus elevation.
    val edgeShadow = if (showContainer && light && classicWeight > 0f) Modifier.drawBehind {
        val depth = 6.dp.toPx()
        val inset = radius.toPx().coerceAtMost(size.width / 2f)
        val start = if (topBar) size.height else -depth
        val ink = colors.shadow.copy(alpha = 0.055f * classicWeight)
        val clear = colors.shadow.copy(alpha = 0f)
        drawRect(
            brush = Brush.verticalGradient(
                colors = if (topBar) listOf(ink, clear) else listOf(clear, ink),
                startY = start,
                endY = start + depth,
            ),
            topLeft = Offset(inset, start),
            size = Size(size.width - inset * 2f, depth),
        )
    } else Modifier
    val darkEdgeDivider = if (showContainer && !light && classicWeight > 0f) Modifier.drawWithContent {
        drawContent()
        val thickness = 0.5.dp.toPx()
        val dividerColor = colors.track.copy(alpha = colors.track.alpha * classicWeight)
        val y = if (topBar) size.height - thickness else 0f
        drawRect(
            color = dividerColor,
            topLeft = Offset(0f, y),
            size = Size(size.width, thickness),
        )
    } else Modifier
    Surface(
        color = if (showContainer) containerColor else Color.Transparent,
        contentColor = colors.onChrome,
        shape = RoundedCornerShape(radius),
        // HWUI can draw the elevation shadow through a translucent panel, with cutouts
        // at the bounds of child layers such as scrollable content and animated controls.
        shadowElevation = if (showContainer && !translucent) lerp(0.dp, 2.dp, progress) else 0.dp,
        border = if (showContainer && translucent && progress > 0f) {
            BorderStroke(1.dp, colors.onChromeVariant.copy(alpha = 0.28f * progress))
        } else null,
        tonalElevation = 0.dp,
        modifier = modifier.then(edgeShadow),
    ) {
        val grain = if (showContainer) Modifier.textureOver(containerColor) else Modifier
        Column(modifier = grain.then(darkEdgeDivider)) {
            content()
        }
    }
}

/** Both styles keep a 48 dp hit target; floating controls have a circular face. */
@Composable
internal fun ReaderChromeButton(
    icon: ImageVector,
    contentDescription: String,
    colors: ReaderColors,
    onClick: () -> Unit,
    selected: Boolean = false,
    chromeStyle: ReaderChromeStyle = ReaderChromeStyle.FLOATING,
    enabled: Boolean = true,
    floatingProgress: Float? = null,
    floatingIcon: ImageVector? = null,
) {
    val progress = (floatingProgress ?: rememberReaderChromeFloatingProgress(chromeStyle).value).coerceIn(0f, 1f)
    val fillBase = if (selected) colors.selectedControl else colors.control
    val fillColor = fillBase.copy(alpha = fillBase.alpha * progress)
    val borderColor = if (selected) {
        colors.selectedControlBorder.copy(alpha = colors.selectedControlBorder.alpha * progress)
    } else Color.Transparent
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp).semantics {
            this.contentDescription = contentDescription
            this.selected = selected
        },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(lerp(30.dp, 36.dp, progress))
                .background(fillColor, CircleShape)
                .border(1.dp, borderColor, CircleShape),
        ) {
            val tint = if (selected) lerpColor(colors.accent, colors.onSelectedControl, progress)
                else colors.onChrome
            val iconSize = Modifier.size(lerp(24.dp, 22.dp, progress))
            if (floatingIcon == null || progress < 1f) {
                val opacity = if (floatingIcon == null) 1f else 1f - progress
                Icon(icon, null, tint = tint.copy(alpha = tint.alpha * opacity), modifier = iconSize)
            }
            if (floatingIcon != null && progress > 0f) {
                Icon(floatingIcon, null, tint = tint.copy(alpha = tint.alpha * progress), modifier = iconSize)
            }
        }
    }
}

@Composable
internal fun ReaderBookHeader(
    title: String,
    author: String?,
    colors: ReaderColors,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    chromeStyle: ReaderChromeStyle = ReaderChromeStyle.FLOATING,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** The trailing action; search by default, the PDF reader puts its page bookmark here. */
    actionIcon: ImageVector = Icons.Rounded.Search,
    actionDescription: String? = null,
    actionSelected: Boolean = false,
    floatingProgress: Float? = null,
    largestTitleSp: Int = if (chromeStyle == ReaderChromeStyle.REGULAR) 16 else 15,
) {
    val progress = (floatingProgress ?: rememberReaderChromeFloatingProgress(chromeStyle).value).coerceIn(0f, 1f)
    val maxMetadataHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() * 0.28f }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().pullsBookAway(enabled, onBack)
            .padding(horizontal = lerp(12.dp, 6.dp, progress), vertical = 6.dp),
    ) {
        ReaderChromeButton(
            Icons.AutoMirrored.Rounded.ArrowBack,
            stringResource(R.string.reader_back), colors, onBack,
            chromeStyle = chromeStyle,
            enabled = enabled,
            floatingProgress = progress,
        )
        // Exceptionally verbose metadata remains scrollable instead of growing
        // over the entire reading surface. Ordinary titles show in full at rest.
        val metadataScroll = key(title, author) { rememberScrollState() }
        Column(
            modifier = Modifier.weight(1f)
                .heightIn(max = maxMetadataHeight)
                // A title that fits leaves the finger to the header.
                .verticalScroll(metadataScroll, enabled = enabled && metadataScroll.maxValue > 0)
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            ReaderChromeText(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Medium, lineBreak = LineBreak.Heading,
                ),
                color = colors.onChrome,
                preferredLines = 2,
                largestSp = largestTitleSp,
                smallestSp = 14,
                floatingProgress = progress,
            )
            if (!author.isNullOrBlank()) {
                ReaderChromeText(
                    text = author,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onChromeVariant,
                    preferredLines = 1,
                    largestSp = 12,
                    smallestSp = 12,
                    floatingProgress = progress,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        ReaderChromeButton(
            actionIcon,
            actionDescription ?: stringResource(R.string.reader_search), colors, onSearch,
            selected = actionSelected,
            chromeStyle = chromeStyle,
            enabled = enabled,
            floatingProgress = progress,
        )
    }
}

/** Chapter identity and navigation, followed by a stable full-width seek track. */
@Composable
internal fun ReaderChapterFooter(
    chapterLabel: String,
    chapterParents: List<String>,
    bookFraction: Float,
    bookPageCount: Int?,
    chapterStops: List<Float>,
    progressValuesReady: Boolean,
    colors: ReaderColors,
    contentsSelected: Boolean,
    settingsSelected: Boolean,
    onContents: () -> Unit,
    onSettings: () -> Unit,
    onSeekBook: (Float) -> Boolean,
    modifier: Modifier = Modifier,
    chapterStartPages: List<Int>? = null,
    paged: Boolean = bookPageCount != null,
    pagesLeftInChapter: Int? = null,
    pagesLeftAtFraction: ((Float) -> Int?)? = null,
    itemCount: Int? = null,
    chapterAtFraction: ((Float) -> ReaderChapterPreview)? = null,
    chromeStyle: ReaderChromeStyle = ReaderChromeStyle.FLOATING,
    floatingProgress: Float? = null,
    approximateProgress: Boolean = false,
    seekPending: Boolean = false,
    externalSeekActive: Boolean = false,
    userScrollActive: Boolean = false,
    floatingTrackWidthDifference: Dp = 0.dp,
    panelContent: @Composable () -> Unit = {},
) {
    val chromeProgress = (floatingProgress ?: rememberReaderChromeFloatingProgress(chromeStyle).value).coerceIn(0f, 1f)
    ReaderBookProgress(
        fraction = bookFraction,
        pageCount = bookPageCount,
        chapterStops = chapterStops,
        chapterStartPages = chapterStartPages,
        paged = paged,
        pagesLeftInChapter = pagesLeftInChapter,
        pagesLeftAtFraction = pagesLeftAtFraction,
        itemCount = itemCount,
        chapterAtFraction = chapterAtFraction,
        defaultChapterLabel = chapterLabel,
        defaultChapterParents = chapterParents,
        enabled = progressValuesReady,
        approximateProgress = approximateProgress,
        seekPending = seekPending,
        externalSeekActive = externalSeekActive,
        userScrollActive = userScrollActive,
        colors = colors,
        onSeek = onSeekBook,
        floatingProgress = chromeProgress,
        floatingTrackWidthDifference = floatingTrackWidthDifference,
    ) { activeLabel, activeParents ->
        panelContent()
        val heading = remember(activeLabel, activeParents) {
            resolveReaderBottomBarHeading(activeLabel, activeParents)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ReaderChromeButton(
                Icons.AutoMirrored.Rounded.FormatListBulleted,
                stringResource(R.string.reader_contents), colors, onContents, contentsSelected,
                chromeStyle = chromeStyle,
                floatingProgress = chromeProgress,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 40.dp)
                    .then(modifier)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onContents)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                if (heading.context.isNotEmpty()) {
                    Text(
                        text = heading.context,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onChromeVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(
                            minFontSize = 8.sp,
                            maxFontSize = 11.sp,
                            stepSize = 0.5.sp,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 1.dp)
                            .clearAndSetSemantics {
                                contentDescription = heading.context
                            },
                    )
                }
                Text(
                    text = heading.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Medium,
                        lineBreak = LineBreak.Heading,
                    ),
                    color = colors.onChrome,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = 8.5.sp,
                        maxFontSize = 14.sp,
                        stepSize = 0.5.sp,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clearAndSetSemantics {
                            contentDescription = heading.title
                        },
                )
            }
            ReaderChromeButton(
                Icons.Outlined.Settings,
                stringResource(R.string.reader_settings), colors, onSettings, settingsSelected,
                chromeStyle = chromeStyle,
                floatingProgress = chromeProgress,
                floatingIcon = Icons.Rounded.Settings,
            )
        }
    }
}

/**
 * Try a compact, readable size first, then allow extra lines. No maxLines or
 * ellipsis: long names keep every word, including at the user's font scale.
 */
@Composable
private fun ReaderChromeText(
    text: String,
    style: TextStyle,
    color: Color,
    preferredLines: Int,
    largestSp: Int,
    smallestSp: Int,
    floatingProgress: Float,
    modifier: Modifier = Modifier,
) {
    val normalized = remember(text) { text.trim().replace(Regex("\\s+"), " ") }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val sizedStyle = remember(
            normalized, style, width, density, direction, measurer, preferredLines, largestSp, smallestSp,
        ) {
            (largestSp downTo smallestSp).firstOrNull { size ->
                val measurement = measurer.measure(
                    text = normalized,
                    style = style.copy(fontSize = size.sp, lineHeight = (size + 4).sp),
                    constraints = Constraints(maxWidth = width),
                    maxLines = preferredLines + 1,
                    density = density,
                    layoutDirection = direction,
                )
                measurement.lineCount <= preferredLines && !measurement.hasVisualOverflow
            }.let { size ->
                val chosen = size ?: smallestSp
                style.copy(fontSize = chosen.sp, lineHeight = (chosen + 4).sp)
            }
        }
        Text(
            text = normalized,
            style = sizedStyle,
            color = color,
            textAlign = sizedStyle.textAlign,
            modifier = Modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minWidth = 0))
                layout(constraints.maxWidth, placeable.height) {
                    val offset = (constraints.maxWidth - placeable.width) * floatingProgress / 2f
                    placeable.placeRelative(offset.roundToInt(), 0)
                }
            },
        )
    }
}

private data class ReaderProgressDraft(val fraction: Float, val preview: ReaderChapterPreview?)

internal enum class ReaderProgressDraftAction { HOLD, CLEAR_IMMEDIATELY, CLEAR_AFTER_GRACE }

internal fun readerProgressDraftAction(
    adjusting: Boolean,
    hasDraft: Boolean,
    seekPending: Boolean,
    externalSeekActive: Boolean,
    seekReached: Boolean,
    userScrollActive: Boolean = false,
): ReaderProgressDraftAction = when {
    adjusting || !hasDraft -> ReaderProgressDraftAction.HOLD
    externalSeekActive || userScrollActive -> ReaderProgressDraftAction.CLEAR_IMMEDIATELY
    seekReached -> ReaderProgressDraftAction.CLEAR_IMMEDIATELY
    seekPending -> ReaderProgressDraftAction.HOLD
    else -> ReaderProgressDraftAction.CLEAR_AFTER_GRACE
}

@Composable
private fun ReaderBookProgress(
    fraction: Float,
    pageCount: Int?,
    chapterStops: List<Float>,
    enabled: Boolean,
    colors: ReaderColors,
    onSeek: (Float) -> Boolean,
    chapterStartPages: List<Int>? = null,
    paged: Boolean,
    pagesLeftInChapter: Int?,
    pagesLeftAtFraction: ((Float) -> Int?)?,
    itemCount: Int? = null,
    chapterAtFraction: ((Float) -> ReaderChapterPreview)? = null,
    defaultChapterLabel: String = "",
    defaultChapterParents: List<String> = emptyList(),
    floatingProgress: Float,
    floatingTrackWidthDifference: Dp,
    approximateProgress: Boolean = false,
    seekPending: Boolean = false,
    externalSeekActive: Boolean = false,
    userScrollActive: Boolean = false,
    chapterHeader: @Composable (
        activeLabel: String,
        activeParents: List<String>,
    ) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var draft by remember { mutableStateOf<ReaderProgressDraft?>(null) }
    var adjusting by remember { mutableStateOf(false) }
    var lastScrubbedChapterId by remember { mutableStateOf<Any?>(null) }
    val scope = rememberCoroutineScope()
    val captionMotion = remember(chapterStops, pageCount, itemCount) {
        ReaderProgressCaptionMotion(scope, SystemClock::uptimeMillis)
    }
    DisposableEffect(captionMotion) {
        onDispose { captionMotion.reset() }
    }
    val interaction = remember(captionMotion) {
        ReaderSeekInteractionSource(onCancel = {
            captionMotion.reset()
            adjusting = false
            draft = null
            lastScrubbedChapterId = null
        }, onStop = captionMotion::reset)
    }
    LaunchedEffect(enabled) {
        if (!enabled) {
            captionMotion.reset()
            adjusting = false
            draft = null
            lastScrubbedChapterId = null
        }
    }
    val shown = draft?.fraction ?: readerProgressVisualFraction(fraction)
    val seekPositionCount = if (paged) (pageCount ?: itemCount) else null
    val latestFraction = rememberUpdatedState(fraction)
    val latestSeekPositionCount = rememberUpdatedState(seekPositionCount)
    // Hold a committed position while navigation catches up, without restarting a grace
    // timer on every live scroll frame or letting a stale draft fight active user scrolling.
    LaunchedEffect(adjusting, draft, seekPending, externalSeekActive, userScrollActive) {
        val pending = draft ?: return@LaunchedEffect
        val action = readerProgressDraftAction(
            adjusting = adjusting,
            hasDraft = true,
            seekPending = seekPending,
            externalSeekActive = externalSeekActive,
            seekReached = readerProgressSeekReached(latestFraction.value, pending.fraction, latestSeekPositionCount.value),
            userScrollActive = userScrollActive,
        )
        when (action) {
            ReaderProgressDraftAction.HOLD -> {
                if (!adjusting && seekPending) {
                    snapshotFlow { latestFraction.value }.first { live ->
                        readerProgressSeekReached(live, pending.fraction, latestSeekPositionCount.value)
                    }
                    draft = null
                }
            }
            ReaderProgressDraftAction.CLEAR_IMMEDIATELY -> draft = null
            ReaderProgressDraftAction.CLEAR_AFTER_GRACE -> {
                withTimeoutOrNull(350L) {
                    snapshotFlow { latestFraction.value }.first { live ->
                        readerProgressSeekReached(live, pending.fraction, latestSeekPositionCount.value)
                    }
                }
                draft = null
            }
        }
    }

    LaunchedEffect(adjusting) {
        if (!adjusting) {
            lastScrubbedChapterId = null
        }
    }

    val pagePreview = remember(shown, draft != null, pageCount, chapterAtFraction) {
        if (pageCount != null && draft == null) chapterAtFraction?.invoke(shown) else null
    }
    val currentPreview = draft?.preview ?: pagePreview
    val activeLabel = currentPreview?.label ?: defaultChapterLabel
    val activeParents = currentPreview?.parents ?: defaultChapterParents

    val draftFraction = draft?.fraction
    val pagesLeft = if (draftFraction == null) {
        pagesLeftInChapter ?: readerChapterPagesLeft(chapterStartPages, pageCount, shown)
    } else remember(draftFraction, pagesLeftAtFraction, chapterStartPages, pageCount) {
        pagesLeftAtFraction?.invoke(draftFraction)
            ?: readerChapterPagesLeft(chapterStartPages, pageCount, draftFraction)
    }
    val remaining = when {
        !enabled -> "…"
        pagesLeft != null -> {
            if (pagesLeft == 0) {
                stringResource(R.string.reader_chapter_last_page)
            } else {
                pluralStringResource(R.plurals.library_pages_left_in_chapter, pagesLeft, pagesLeft)
            }
        }
        paged -> "…"
        else -> {
            val remainingChapters = readerChaptersRemaining(chapterStops, shown)
            if (remainingChapters <= 0) {
                stringResource(R.string.reader_last_chapter)
            } else {
                pluralStringResource(R.plurals.reader_chapters_remaining, remainingChapters, remainingChapters)
            }
        }
    }
    val page = pageCount?.takeIf { it > 0 }?.let {
        ReaderNavigationPolicy.progressTargetIndex(shown, 0, it - 1) + 1
    }
    val position = when {
        !enabled -> "…/…"
        page != null -> stringResource(R.string.reader_book_page_position, page, pageCount)
        approximateProgress -> stringResource(R.string.reader_book_estimated_percent_position, (shown * 100).roundToInt())
        else -> stringResource(R.string.reader_book_percent_position, (shown * 100).roundToInt())
    }
    // Keep the last complete labels throughout the exit. A pending layout must
    // never replace them with chapter-only counts or an ellipsis mid-animation.
    var lastReadyCaptions by remember { mutableStateOf<Pair<String, String>?>(null) }
    if (enabled) lastReadyCaptions = remaining to position
    val label = stringResource(R.string.reader_track_book)
    Column {
        chapterHeader(activeLabel, activeParents)
        Spacer(Modifier.height(2.dp))
        ReaderSegmentedProgressSlider(
            fraction = shown,
            chapterStops = chapterStops,
            positionCount = seekPositionCount,
            adjusting = adjusting,
            onValueChange = { newVal ->
                if (!adjusting || draft?.fraction != newVal) {
                    adjusting = true
                    // Resolve once per new position and reuse it for both the
                    // title and haptics. Repeated moves within a page do no work.
                    val preview = chapterAtFraction?.invoke(newVal)
                    draft = ReaderProgressDraft(newVal, preview)
                    val currentId = preview?.chapterId ?: if (chapterStops.isNotEmpty()) {
                        chapterStops.indexOfLast { it <= newVal }.coerceAtLeast(0)
                    } else null

                    if (currentId != null) {
                        val lastId = lastScrubbedChapterId
                        if (lastId == null) {
                            lastScrubbedChapterId = currentId
                        } else if (lastId != currentId) {
                            lastScrubbedChapterId = currentId
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                    }
                }
            },
            onValueChangeFinished = {
                captionMotion.reset()
                adjusting = false
                lastScrubbedChapterId = null
                if (draft?.fraction?.let(onSeek) == true) {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                } else {
                    draft = null
                }
            },
            onScrubMotion = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                { book, track, chapter ->
                    if (interaction.isDragging) captionMotion.update(book, track, chapter)
                }
            } else null,
            enabled = enabled,
            interactionSource = interaction,
            colors = colors,
            label = label,
            progressDescription = position,
            floatingProgress = floatingProgress,
            floatingWidthDifference = floatingTrackWidthDifference,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .height(26.dp),
        )
        val captionHeight = with(LocalDensity.current) {
            MaterialTheme.typography.labelSmall.lineHeight.toDp()
        } + 1.dp
        Box(Modifier.fillMaxWidth().height(captionHeight)) {
            androidx.compose.animation.AnimatedVisibility(
                visible = enabled,
                enter = fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 3 },
                exit = fadeOut(tween(120)) + slideOutVertically(tween(120)) { it / 3 },
            ) {
                val captions = lastReadyCaptions ?: return@AnimatedVisibility
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .padding(top = 1.dp)
                        .then(if (enabled) Modifier else Modifier.clearAndSetSemantics {}),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ReaderProgressCaptionLayer(
                        text = captions.first,
                        description = captions.first,
                        blurAmount = { if (adjusting && enabled) captionMotion.blurAmount else 0f },
                        colors = colors,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = captions.second,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.onChromeVariant,
                        textAlign = farEdge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clearAndSetSemantics { contentDescription = captions.second },
                    )
                }
            }
        }
    }
}

/**
 * Material Slider finishes even a cancelled drag. Clear its draft synchronously
 * before that callback; collecting interactions later can race with navigation.
 */
internal class ReaderSeekInteractionSource(
    private val onStop: () -> Unit = {},
    private val onCancel: () -> Unit,
) : MutableInteractionSource {
    private val delegate = MutableInteractionSource()
    override val interactions = delegate.interactions
    var isDragging = false
        private set

    override suspend fun emit(interaction: Interaction) {
        handleDrag(interaction)
        delegate.emit(interaction)
    }

    override fun tryEmit(interaction: Interaction): Boolean {
        handleDrag(interaction)
        return delegate.tryEmit(interaction)
    }

    private fun handleDrag(interaction: Interaction) {
        when (interaction) {
            is DragInteraction.Start -> isDragging = true
            is DragInteraction.Stop -> {
                isDragging = false
                onStop()
            }
            is DragInteraction.Cancel -> {
                isDragging = false
                onCancel()
            }
        }
    }
}
