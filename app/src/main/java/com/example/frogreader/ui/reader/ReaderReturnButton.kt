package com.example.frogreader.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.example.frogreader.ui.motion.FrogMotion

internal enum class ReaderReturnLook { BACK, REVIEW, AGAIN }

/** What the button over the bar offers: the way back after a jump, a review on the last page, or another reading. */
@Immutable
internal data class ReaderReturnOffer(
    /** What a screen reader says. */
    val label: String,
    /** What stands on the button: beside the arrow a number is enough. */
    val shown: String = label,
    val look: ReaderReturnLook = ReaderReturnLook.BACK,
)

private object ReturnGlyphs {
    val Back = ReaderGlyph(
        GlyphPart("M9 14 4 9l5-5M4 9h10.5a5.5 5.5 0 0 1 5.5 5.5a5.5 5.5 0 0 1-5.5 5.5H11", push = Offset(-4f, 0f)),
        mirrored = true,
    )
    val Review = ReaderGlyph(
        GlyphPart("M11.525 2.295a.53.53 0 0 1 .95 0l2.31 4.679a2.123 2.123 0 0 0 1.595 1.16l5.166.756a.53.53 0 0 1 .294.904l-3.736 3.638a2.123 2.123 0 0 0-.611 1.878l.882 5.14a.53.53 0 0 1-.771.56l-4.618-2.428a2.122 2.122 0 0 0-1.973 0L6.396 21.01a.53.53 0 0 1-.77-.56l.881-5.139a2.122 2.122 0 0 0-.611-1.879L2.16 9.795a.53.53 0 0 1 .294-.906l5.165-.755a2.122 2.122 0 0 0 1.597-1.16z",
            push = Offset(0f, -2f), pushTurn = -18f),
    )
    val Again = ReaderGlyph(GlyphPart("M3 12a9 9 0 1 0 9-9a9.75 9.75 0 0 0-6.74 2.74L3 8M3 3v5h5", pushTurn = -50f))
}

private val ReaderReturnLook.glyph: ReaderGlyph get() = when (this) {
    ReaderReturnLook.BACK -> ReturnGlyphs.Back
    ReaderReturnLook.REVIEW -> ReturnGlyphs.Review
    ReaderReturnLook.AGAIN -> ReturnGlyphs.Again
}

/** Explicit in-book return; visually distinct from the reader's exit arrow. */
@Composable
internal fun ReaderReturnButton(
    visible: Boolean,
    offer: ReaderReturnOffer,
    colors: ReaderColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = colors.chrome,
    /** A panel is coming in its place. */
    makesWay: Boolean = false,
) {
    var used by remember { mutableStateOf(false) }
    if (visible) used = false
    val transition = remember { MutableTransitionState(false) }
    transition.targetState = visible
    AnimatedVisibility(
        visibleState = transition,
        modifier = modifier,
        enter = scaleIn(FrogMotion.quick(.001f), .86f) + fadeIn(FrogMotion.fade()),
        // Leaving on its own it melts slowly enough to be seen going. Pressed, it is out of the way at once.
        exit = if (used || makesWay) scaleOut(FrogMotion.quick(.001f), .9f) + fadeOut(FrogMotion.fade())
            else scaleOut(FrogMotion.fill(.001f), .86f) + fadeOut(FrogMotion.fill(.004f)),
    ) {
        // 12dp of space keeps the explicit blur and its offset
        // entirely inside the animated layer instead of cutting off a
        // platform elevation shadow whose extent depends on screen position.
        Box(Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.padding(12.dp)) {
            val light = colors.background.luminance() > .5f
            val nudge = remember { Animatable(0f, .005f) }
            // The arrow points the way once, as the button comes.
            LaunchedEffect(offer.look) {
                nudge.animateTo(1f, FrogMotion.quick())
                nudge.animateTo(0f, FrogMotion.pop())
            }
            // Even a non-clickable Material Surface installs a pointer-input barrier.
            // Use a drawing-only Row so the exit animation cannot intercept bar taps.
            Row(
                Modifier
                    .dropShadow(Shape, Shadow(
                        radius = if (light) 5.dp else 6.dp, offset = DpOffset(0.dp, if (light) 1.dp else 2.dp),
                        color = colors.shadow.copy(alpha = if (light) .10f else .16f),
                    ))
                    .background(containerColor, Shape).clip(Shape)
                    .then(
                        if (visible) Modifier.semantics { contentDescription = offer.label }.clickable(role = Role.Button) {
                            used = true
                            onClick()
                        }
                        else Modifier.clearAndSetSemantics {},
                    )
                    .heightIn(min = 48.dp).padding(start = 8.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.size(32.dp).background(colors.chip, RoundedCornerShape(11.dp)), Alignment.Center) {
                    ReaderGlyphIcon(offer.look.glyph, colors.onChip, 18.dp, push = { nudge.value })
                }
                Text(offer.shown, Modifier.clearAndSetSemantics {}, color = colors.onChrome, style = PanelText.copy(fontFeatureSettings = "tnum"), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private val Shape = RoundedCornerShape(PanelCorner)
