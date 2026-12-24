package com.example.frogreader.ui.components

import android.view.WindowManager
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.example.frogreader.R
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.librarySurface
import com.example.frogreader.ui.theme.onHighlightSurface

/**
 * The small menu that hangs under the button that opened it, for a few plain choices.
 * Rows like those of the bottom panels on one plain surface, only as wide as their words.
 *
 * Its own window rather than Material's DropdownMenu, which adds a tray around the rows and jumps to
 * the other side of the button when its content grows.
 */
@Composable
internal fun FrogMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val shown = remember { MutableTransitionState(false) }
    shown.targetState = expanded
    if (!shown.currentState && !shown.targetState) return
    val density = LocalDensity.current
    val place = remember(density) { with(density) { MenuPlace(ShadowRoom.roundToPx(), 4.dp.roundToPx(), 8.dp.roundToPx(), 24.dp.roundToPx()) } }
    val tallest = with(density) { LocalWindowInfo.current.containerSize.height.toDp() } - 160.dp
    Popup(place, onDismiss, PopupProperties(focusable = true)) {
        DimBehind(expanded)
        val transition = rememberTransition(shown, "menu")
        val scale = transition.animateFloat({ FrogMotion.quick(.001f) }, "size") { if (it) 1f else .88f }
        val fade = transition.animateFloat({ FrogMotion.fadeAlpha }, "fade") { if (it) 1f else 0f }
        val colors = MaterialTheme.colorScheme
        Box(Modifier.padding(ShadowRoom).graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
            alpha = fade.value.coerceIn(0f, 1f)
            transformOrigin = place.origin
            shadowElevation = 10.dp.toPx()
            shape = MenuShape
            clip = true
        }) {
            Column(
                // One piece: the rows have no lines or page color between them.
                Modifier.widthIn(min = 168.dp, max = 296.dp).width(IntrinsicSize.Max).heightIn(max = tallest.coerceAtLeast(160.dp))
                    .background(colors.librarySurface).verticalScroll(rememberScrollState()).padding(5.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp), content = content,
            )
        }
    }
}

/** The screen under the menu goes a little darker, so the menu needs no outline on a card of its own color. */
@Composable
private fun DimBehind(on: Boolean) {
    val view = LocalView.current
    // A light page shows the difference sooner.
    val depth = if (MaterialTheme.colorScheme.background.luminance() > .5f) .2f else .3f
    LaunchedEffect(view, on, depth) {
        val window = view.rootView
        val params = window.layoutParams as? WindowManager.LayoutParams ?: return@LaunchedEffect
        if (!window.isAttachedToWindow) return@LaunchedEffect
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND
        params.dimAmount = if (on) depth else 0f
        view.context.getSystemService(WindowManager::class.java)?.updateViewLayout(window, params)
    }
}

private val MenuShape = RoundedCornerShape(20.dp)

/** Space inside the window for the shadow, which would otherwise be cut off at its edge. */
private val ShadowRoom = 16.dp

/** Under the button, or above it when there is no room; the side is chosen once, when the menu opens. */
internal class MenuPlace(private val room: Int, private val gap: Int, private val side: Int, private val end: Int) : PopupPositionProvider {
    private var above: Boolean? = null
    var origin by mutableStateOf(TransformOrigin(.5f, 0f))
        private set

    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val width = popupContentSize.width - 2 * room
        val height = popupContentSize.height - 2 * room
        val fromLeft = anchorBounds.left
        val fromRight = anchorBounds.right - width
        val fits = { x: Int -> x >= side && x + width <= windowSize.width - side }
        val choices = if (layoutDirection == LayoutDirection.Ltr) listOf(fromLeft, fromRight) else listOf(fromRight, fromLeft)
        val x = choices.firstOrNull(fits) ?: choices.last().coerceIn(side, (windowSize.width - side - width).coerceAtLeast(side))
        val under = anchorBounds.bottom + gap
        val over = anchorBounds.top - gap - height
        val lowest = windowSize.height - end - height
        val up = above ?: (under > lowest && over >= end).also { above = it }
        val y = (if (up) over else under).coerceIn(end, lowest.coerceAtLeast(end))
        val center = if (width == 0) .5f else ((anchorBounds.left + anchorBounds.right) / 2f - x) / width
        origin = TransformOrigin(center.coerceIn(0f, 1f), if (up) 1f else 0f)
        return IntOffset(x - room, y - room)
    }
}

/** [selected] is null for an action; otherwise the row is one choice of several. */
@Composable
internal fun FrogMenuItem(
    @DrawableRes icon: Int, label: String, onClick: () -> Unit, selected: Boolean? = null,
    danger: Boolean = false, enabled: Boolean = true, detail: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val active = selected == true
    val ink = when {
        !enabled -> colors.onSurfaceVariant.copy(alpha = .6f)
        danger -> colors.error
        active -> colors.onHighlightSurface
        else -> colors.onSurface
    }
    val tile = when {
        active -> colors.highlightSurface
        else -> colors.librarySurface
    }
    val chip = when {
        danger -> lerp(colors.librarySurface, colors.error, .16f)
        !enabled -> colors.onSurface.copy(alpha = .06f)
        active -> colors.floatingSurface.copy(alpha = .32f)
        else -> colors.highlightSurface
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(15.dp)).background(tile)
            .then(if (selected == null) Modifier.clickable(enabled, role = Role.Button, onClick = onClick)
                else Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick))
            .padding(start = 7.dp, end = 13.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(Modifier.size(32.dp).background(chip, RoundedCornerShape(10.dp)), Alignment.Center) {
            Icon(frogIcon(icon), null, Modifier.size(17.dp), tint = if (danger || !enabled) ink else colors.onHighlightSurface)
        }
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 15.sp, lineHeight = 19.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, color = ink)
            detail?.let {
                Text(it, fontSize = 12.5.sp, lineHeight = 16.sp, letterSpacing = 0.sp, color = if (active) ink else colors.onSurfaceVariant)
            }
        }
        if (active) Icon(frogIcon(R.drawable.ic_fr_check), null, Modifier.size(18.dp), tint = ink)
        // Every choice keeps room for the mark, so the menu is as wide whichever one is on.
        else if (selected != null) Spacer(Modifier.size(18.dp))
    }
}
