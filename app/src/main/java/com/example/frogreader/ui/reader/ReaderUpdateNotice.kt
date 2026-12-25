package com.example.frogreader.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.frogreader.R
import com.example.frogreader.data.model.ReaderChromeStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val READER_UPDATE_AUTO_DISMISS_MS = 5500L

internal data class ReaderUpdateNotice(
    val title: String,
    val onAction: () -> Unit,
    val onDismiss: () -> Unit,
    val ready: Boolean = false,
    val onAutoDismiss: () -> Unit = onDismiss,
    val key: Any = title to ready,
    val downloadProgress: Float? = null,
    val isBusy: Boolean = false,
    val statusText: String? = null,
    val actionLabel: String? = null,
    val autoDismiss: Boolean = true,
)

/**
 * Overlays an optional update pill over the full-bleed reader viewport without shifting
 * or resizing the reading surface underneath.
 */
@Composable
internal fun ReaderUpdateLayout(
    notice: ReaderUpdateNotice?,
    colors: ReaderColors,
    style: ReaderChromeStyle,
    floatingGutter: Dp = 16.dp,
    cameraBand: CameraBand = CameraBand(),
    content: @Composable BoxScope.() -> Unit,
) {
    val floating = style == ReaderChromeStyle.FLOATING
    val horizontalPadding by animateDpAsState(
        targetValue = if (floating) floatingGutter else 12.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "readerNoticeHorizontalPadding",
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (floating) 28.dp else 18.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "readerNoticeCornerRadius",
    )
    val safeInsets = WindowInsets.statusBarsIgnoringVisibility
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

    var lastNotice by remember { mutableStateOf(notice) }
    if (notice != null) lastNotice = notice

    var isInteracting by remember(notice?.key) { mutableStateOf(false) }
    var isFlyingOut by remember(notice?.key) { mutableStateOf(false) }
    var pillHeightPx by remember { mutableIntStateOf(0) }
    val dragOffsetY = remember(notice?.key) { Animatable(0f) }
    val latestNotice by rememberUpdatedState(notice)
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(notice?.key, notice?.autoDismiss, isInteracting, isFlyingOut) {
        val current = latestNotice
        if (current != null && current.autoDismiss && !isInteracting && !isFlyingOut) {
            delay(READER_UPDATE_AUTO_DISMISS_MS)
            latestNotice?.onAutoDismiss?.invoke()
        }
    }

    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 28.dp.toPx() }
    val dismissVelocityPxPerSec = with(density) { 450.dp.toPx() }
    val maxDownRubberBandPx = with(density) { 8.dp.toPx() }
    val minFlyOutPx = with(density) { 120.dp.toPx() }
    val flyOutExtraPx = with(density) { 40.dp.toPx() }
    val fadeRangePx = with(density) { 96.dp.toPx() }

    Box(Modifier.fillMaxSize().drawCameraBand(cameraBand).background(colors.background)) {
        Box(Modifier.fillMaxSize().besideCameraBand(cameraBand), content = content)

        AnimatedVisibility(
            visible = notice != null,
            enter = slideInVertically(
                animationSpec = spring(
                    stiffness = Spring.StiffnessMediumLow,
                    dampingRatio = Spring.DampingRatioNoBouncy,
                ),
                initialOffsetY = { -it },
            ) + fadeIn(animationSpec = tween(200)),
            exit = slideOutVertically(
                animationSpec = spring(
                    stiffness = Spring.StiffnessMedium,
                    dampingRatio = Spring.DampingRatioNoBouncy,
                ),
                targetOffsetY = { -it },
            ) + fadeOut(animationSpec = tween(140)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(10f)
                .windowInsetsPadding(safeInsets)
                .padding(horizontal = horizontalPadding, vertical = 8.dp),
        ) {
            val activeNotice = lastNotice ?: return@AnimatedVisibility
            Surface(
                onClick = { if (!isFlyingOut) activeNotice.onAction() },
                shape = RoundedCornerShape(cornerRadius),
                color = colors.chrome,
                contentColor = colors.onChrome,
                shadowElevation = 6.dp,
                tonalElevation = 0.dp,
                border = BorderStroke(1.dp, colors.onChromeVariant.copy(alpha = 0.14f)),
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .onSizeChanged { pillHeightPx = it.height }
                    .graphicsLayer {
                        val currentDragY = dragOffsetY.value
                        translationY = currentDragY
                        alpha = if (currentDragY < 0f) {
                            (1f + currentDragY / fadeRangePx).coerceIn(0f, 1f)
                        } else {
                            1f
                        }
                    }
                    .pointerInput(activeNotice.key) {
                        val velocityTracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = {
                                if (!isFlyingOut) {
                                    isInteracting = true
                                    velocityTracker.resetTracking()
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                if (isFlyingOut) return@detectVerticalDragGestures
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                coroutineScope.launch {
                                    dragOffsetY.snapTo(
                                        (dragOffsetY.value + dragAmount).coerceAtMost(maxDownRubberBandPx),
                                    )
                                }
                            },
                            onDragEnd = {
                                if (isFlyingOut) return@detectVerticalDragGestures
                                val velocityY = velocityTracker.calculateVelocity().y
                                if (dragOffsetY.value < -dismissThresholdPx || velocityY < -dismissVelocityPxPerSec) {
                                    isFlyingOut = true
                                    val targetY = -(pillHeightPx.toFloat() + flyOutExtraPx).coerceAtLeast(minFlyOutPx)
                                    coroutineScope.launch {
                                        dragOffsetY.animateTo(
                                            targetValue = targetY,
                                            initialVelocity = velocityY.coerceAtMost(0f),
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMedium,
                                            ),
                                        )
                                        latestNotice?.onDismiss?.invoke()
                                    }
                                } else {
                                    coroutineScope.launch {
                                        dragOffsetY.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMediumLow,
                                            ),
                                        )
                                        isInteracting = false
                                    }
                                }
                            },
                            onDragCancel = {
                                if (isFlyingOut) return@detectVerticalDragGestures
                                coroutineScope.launch {
                                    dragOffsetY.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow,
                                        ),
                                    )
                                    isInteracting = false
                                }
                            },
                        )
                    },
            ) {
                Row(
                    modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        val animatedProgress by animateFloatAsState(
                            targetValue = (activeNotice.downloadProgress ?: 0f).coerceIn(0f, 1f),
                            animationSpec = tween(durationMillis = 250, easing = LinearEasing),
                            label = "readerNoticeRingProgress",
                        )
                        when {
                            activeNotice.downloadProgress != null -> {
                                CircularProgressIndicator(
                                    progress = { animatedProgress },
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.5.dp,
                                    color = colors.accent,
                                    trackColor = colors.accent.copy(alpha = 0.22f),
                                )
                            }
                            activeNotice.isBusy -> {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.2.dp,
                                    color = colors.accent,
                                    trackColor = colors.accent.copy(alpha = 0.22f),
                                )
                            }
                            else -> {
                                Icon(
                                    imageVector = if (activeNotice.ready) {
                                        Icons.Rounded.CheckCircle
                                    } else {
                                        Icons.Rounded.SystemUpdate
                                    },
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .semantics(mergeDescendants = true) {
                                liveRegion = LiveRegionMode.Polite
                            },
                    ) {
                        Text(
                            text = activeNotice.statusText ?: stringResource(
                                if (activeNotice.ready) R.string.updates_ready else R.string.updates_available,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onChromeVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = activeNotice.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onChrome,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (activeNotice.downloadProgress != null || activeNotice.isBusy) {
                            val barModifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .height(3.dp)
                                .clip(CircleShape)
                            if (activeNotice.downloadProgress != null) {
                                val animatedBar by animateFloatAsState(
                                    targetValue = activeNotice.downloadProgress.coerceIn(0f, 1f),
                                    animationSpec = tween(durationMillis = 250, easing = LinearEasing),
                                    label = "readerNoticeBarProgress",
                                )
                                LinearProgressIndicator(
                                    progress = { animatedBar },
                                    modifier = barModifier,
                                    color = colors.accent,
                                    trackColor = colors.accent.copy(alpha = 0.18f),
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = barModifier,
                                    color = colors.accent,
                                    trackColor = colors.accent.copy(alpha = 0.18f),
                                )
                            }
                        }
                    }
                    Surface(
                        onClick = { activeNotice.onAction() },
                        shape = CircleShape,
                        color = colors.accent,
                        contentColor = colors.onAccent,
                        tonalElevation = 0.dp,
                    ) {
                        Text(
                            text = activeNotice.actionLabel ?: stringResource(
                                if (activeNotice.ready) R.string.updates_install else R.string.updates_view,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                    IconButton(
                        onClick = { activeNotice.onDismiss() },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.updates_close_notice),
                            tint = colors.onChromeVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
