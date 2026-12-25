package com.example.frogreader.ui.dock

import androidx.compose.ui.graphics.Color
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.layout.onSizeChanged
import com.example.frogreader.ui.motion.FrogMotion
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val DockSidePadding = 16.dp
internal val DockEdgePadding = 6.dp
private val DockMaxWidth = 648.dp
private val FadeReach = 28.dp

/** Room a scrolling page leaves at its end so the last item clears the dock and the system bar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun dockClearance(): Dp = dockBarHeight() + DockEdgePadding * 2 +
    WindowInsets.systemBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()

/**
 * The end of a page melting away under the dock. It is part of the page, not of the dock: it leaves with the
 * page, and its rows never show through between the tiles while the dock is already turning into another.
 * [height] is that of the tiles with their accessory, in pixels.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BoxScope.DockFade(visible: Boolean, height: () -> Int) {
    val canvas = MaterialTheme.colorScheme.surface
    val shown = animateFloatAsState(if (visible) 1f else 0f, dockSpring(.002f), label = "dockFade")
    val stops = remember(canvas) {
        arrayOf(0f to canvas.copy(alpha = 0f), .30f to canvas.copy(alpha = .72f), .56f to canvas.copy(alpha = .98f), 1f to canvas)
    }
    val density = LocalDensity.current
    val keyboard = WindowInsets.ime
    val systemBar = WindowInsets.systemBarsIgnoringVisibility
    Spacer(Modifier.matchParentSize().drawBehind {
        val amount = shown.value.coerceIn(0f, 1f)
        if (amount <= 0f) return@drawBehind
        val bar = systemBar.getBottom(density)
        val end = size.height - (keyboard.getBottom(density) - bar).coerceAtLeast(0)
        val top = end - bar - height() - (DockEdgePadding * 2 + FadeReach).toPx()
        drawRect(Brush.verticalGradient(*stops, startY = top, endY = end), Offset(0f, top), Size(size.width, end - top), alpha = amount)
    })
}

/**
 * The dock with everything around it: the keyboard lifting it and the current screen's [DockSpec.accessory]
 * above the tiles. [home] marks the library dock, which casts a shadow and lets the keyboard cover it.
 * [onHeight] hears how tall the tiles are together with the accessory.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FrogDock(
    spec: DockSpec,
    modifier: Modifier = Modifier,
    barModifier: Modifier = Modifier,
    home: Boolean = false,
    enabled: Boolean = true,
    animate: () -> Boolean = { true },
    shadow: () -> Float = { 0f },
    onHeight: (Int) -> Unit = {},
    above: @Composable () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val light = scheme.surface.luminance() > .5f
    val away = animateFloatAsState(if (home) 0f else 1f, dockSpring(.002f), label = "dockAway")
    val density = LocalDensity.current
    val keyboard = WindowInsets.ime
    val systemBar = WindowInsets.systemBarsIgnoringVisibility
    var accessory by remember { mutableStateOf(spec.accessory) }
    if (spec.accessory != null) accessory = spec.accessory
    Box(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                val lift = (keyboard.getBottom(density) - systemBar.getBottom(density)).coerceAtLeast(0)
                translationY = -lift * away.value
            }
            .windowInsetsPadding(systemBar.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(horizontal = DockSidePadding, vertical = DockEdgePadding),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(Modifier.widthIn(max = DockMaxWidth).fillMaxWidth()) {
            above()
            Column(Modifier.onSizeChanged { onHeight(it.height) }) {
                AnimatedVisibility(
                    visible = spec.accessory != null,
                    enter = expandVertically(dockSpring(), Alignment.Bottom) + fadeIn(FrogMotion.fadeAlpha),
                    exit = shrinkVertically(dockSpring(), Alignment.Bottom) + fadeOut(FrogMotion.fadeAlpha),
                ) {
                    AnimatedContent(accessory, contentKey = { it?.key }, label = "dockAccessory",
                        transitionSpec = { fadeIn(FrogMotion.fadeAlpha) togetherWith fadeOut(FrogMotion.fadeAlpha) }) { shown ->
                        Box(Modifier.fillMaxWidth().padding(bottom = 8.dp)) { shown?.content() }
                    }
                }
                DockBar(
                    spec.items, enabled = enabled, animate = animate,
                    // One shadow under the row, so the seams do not get darker.
                    modifier = barModifier.dropShadow(RoundedCornerShape(DockCorner)) {
                        radius = 8.dp.toPx()
                        offset = Offset(0f, 2.dp.toPx())
                        color = scheme.scrim
                        alpha = shadow() * (1f - away.value) + (if (light) .05f else 0f) * away.value
                    },
                )
            }
        }
    }
}

/** One button in the shape of the dock, for panels that open in their own window above it. */
@Composable
internal fun DockButton(
    label: String, icon: ImageVector, onClick: () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false, idle: Color? = null,
) = DockBar(listOf(DockItem("action", icon, label, DockTone.SAVE, enabled = enabled && !busy, busy = busy, idle = idle, onClick = onClick)), modifier)
