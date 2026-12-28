package com.example.frogreader.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One themed presentation for transient messages, including Undo, throughout the app. */
@Composable
fun FrogSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    val current = hostState.currentSnackbarData
    val accessibility = LocalAccessibilityManager.current
    val title = stringResource(R.string.notification_pane_title)
    val lift = with(LocalDensity.current) { 24.dp.roundToPx() }
    // Keep Material's queue/result contract and accessible reading time. Animation uses
    // Compose's duration scale, so disabling system animations also disables this motion.
    LaunchedEffect(current, accessibility) {
        if (current != null) {
            val duration = frogSnackbarDurationMillis(current.visuals.duration)
            val timeout = accessibility?.calculateRecommendedTimeoutMillis(
                originalTimeoutMillis = duration,
                containsIcons = true,
                containsText = true,
                containsControls = current.visuals.actionLabel != null,
            ) ?: duration
            delay(timeout)
            current.dismiss()
        }
    }
    AnimatedContent(
        targetState = current,
        modifier = modifier.widthIn(max = 560.dp).fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter,
        transitionSpec = {
            // A following message takes the place of the old one; the first one comes up from the dock.
            if (initialState != null && targetState != null) FrogMotion.swap().using(null)
            else ((slideInVertically(FrogMotion.moveOffset) { lift } + scaleIn(FrogMotion.move(.0005f), .96f) + fadeIn(FrogMotion.fadeAlpha))
                togetherWith (slideOutVertically(FrogMotion.moveOffset) { lift } + scaleOut(FrogMotion.move(.0005f), .96f) +
                    fadeOut(FrogMotion.fadeAlpha))).using(null)
        },
        label = "frogSnackbar",
    ) { data ->
        if (data != null) {
            val active = data == current
            FrogSnackbar(
                data = data,
                enabled = active,
                modifier = if (active) Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                    paneTitle = title
                    dismiss { data.dismiss(); true }
                } else Modifier.clearAndSetSemantics { },
            )
        }
    }
}

internal fun frogSnackbarDurationMillis(duration: SnackbarDuration): Long = when (duration) {
    SnackbarDuration.Short -> 4_000L
    SnackbarDuration.Long -> 10_000L
    SnackbarDuration.Indefinite -> Long.MAX_VALUE
}

/** What a message is about. It picks the icon, so the meaning is clear before the text is read. */
internal enum class MessageTone(@DrawableRes val icon: Int) {
    /** Not for a message with an action: a check beside a button reads as "confirm". */
    DONE(R.drawable.ic_fr_check),
    READING(R.drawable.ic_fr_book_open),
    REMOVED(R.drawable.ic_fr_trash_2),
    NOTE(R.drawable.ic_fr_info),
    PROBLEM(R.drawable.ic_fr_circle_alert),
}

internal class FrogMessage(
    override val message: String,
    val tone: MessageTone,
    override val actionLabel: String?,
    override val duration: SnackbarDuration,
) : SnackbarVisuals {
    override val withDismissAction = false
}

/** Shows [message] and waits until it is gone. True when its [action] was pressed. */
internal suspend fun SnackbarHostState.showMessage(
    message: String, tone: MessageTone, action: String? = null,
    duration: SnackbarDuration = if (action == null) SnackbarDuration.Short else SnackbarDuration.Long,
): Boolean = showSnackbar(FrogMessage(message, tone, action, duration)) == SnackbarResult.ActionPerformed

/** A small card as wide as its text. A swipe to either side sends it away. */
@Composable
internal fun FrogSnackbar(data: SnackbarData, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    val problem = (data.visuals as? FrogMessage)?.tone == MessageTone.PROBLEM
    val icon = ((data.visuals as? FrogMessage)?.tone ?: MessageTone.NOTE).icon
    val action = data.visuals.actionLabel
    val scope = rememberCoroutineScope()
    val fling = with(LocalDensity.current) { 900.dp.toPx() }
    val shift = remember(data) { Animatable(0f) }
    var width by remember { mutableIntStateOf(0) }
    val swipe = rememberDraggableState { delta -> scope.launch { shift.snapTo(shift.value + delta) } }
    Surface(
        modifier = modifier.wrapContentWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .onSizeChanged { width = it.width }
            .graphicsLayer {
                translationX = shift.value
                alpha = (1f - abs(shift.value) / (width.coerceAtLeast(1) * .9f)).coerceIn(0f, 1f)
            }
            .draggable(swipe, Orientation.Horizontal, enabled = enabled, onDragStopped = { velocity ->
                if (abs(shift.value) > width * .35f || (abs(velocity) > fling && velocity * shift.value > 0f)) {
                    shift.animateTo(if (shift.value < 0f) -width.toFloat() else width.toFloat(), FrogMotion.move(1f), velocity)
                    data.dismiss()
                } else shift.animateTo(0f, FrogMotion.move(1f), velocity)
            })
            .dropShadow(shape) {
                radius = 18.dp.toPx()
                offset = Offset(0f, 5.dp.toPx())
                color = colors.scrim
                alpha = if (colors.surface.luminance() > .5f) .16f else .5f
            },
        shape = shape,
        color = colors.floatingSurface,
        contentColor = colors.onSurface,
    ) {
        Row(Modifier.padding(start = 9.dp, top = 9.dp, bottom = 9.dp, end = if (action == null) 18.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).background(if (problem) colors.error.copy(alpha = .16f) else colors.highlightSurface,
                RoundedCornerShape(11.dp)), Alignment.Center) {
                Icon(frogIcon(icon), null, Modifier.size(18.dp), tint = if (problem) colors.error else colors.onHighlightSurface)
            }
            Text(data.visuals.message, Modifier.weight(1f, fill = false).padding(start = 12.dp), fontSize = 14.5.sp, lineHeight = 19.sp,
                letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
            if (action != null) {
                val touch = remember { MutableInteractionSource() }
                Surface(data::performAction, Modifier.padding(start = 12.dp).pressScale(touch), enabled = enabled, interactionSource = touch,
                    shape = RoundedCornerShape(12.dp), color = colors.highlightSurface, contentColor = colors.onHighlightSurface) {
                    Box(Modifier.heightIn(min = 40.dp).padding(horizontal = 15.dp), Alignment.Center) {
                        Text(action, fontSize = 14.5.sp, lineHeight = 19.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}
