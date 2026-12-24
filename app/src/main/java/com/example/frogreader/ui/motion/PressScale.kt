package com.example.frogreader.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Gives way under the finger. Every edge moves in by the same [depth], so a small button and a wide card
 * feel equally firm. Put it before the shape and the background, and pass the same [source] to the click.
 * It works alongside the ripple and redraws nothing: only the layer is scaled.
 */
internal fun Modifier.pressScale(source: InteractionSource, depth: Dp = 3.dp): Modifier = this then PressScaleElement(source, depth)

private data class PressScaleElement(val source: InteractionSource, val depth: Dp) : ModifierNodeElement<PressScaleNode>() {
    override fun create() = PressScaleNode(source, depth)
    override fun update(node: PressScaleNode) = node.update(source, depth)
    override fun InspectorInfo.inspectableProperties() {
        name = "pressScale"
    }
}

private class PressScaleNode(private var source: InteractionSource, private var depth: Dp) : Modifier.Node(), LayoutModifierNode {
    private val pressed = Animatable(0f, visibilityThreshold = .002f)
    private var watching: Job? = null

    override fun onAttach() = watch()

    fun update(source: InteractionSource, depth: Dp) {
        this.depth = depth
        if (source === this.source) return
        this.source = source
        if (isAttached) watch()
    }

    private fun watch() {
        watching?.cancel()
        watching = coroutineScope.launch {
            var fingers = 0
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> if (fingers++ == 0) launch { pressed.animateTo(1f, FrogMotion.fade(.002f)) }
                    is PressInteraction.Release -> if (--fingers <= 0) { fingers = 0; launch { letGo(tapped = true) } }
                    is PressInteraction.Cancel -> if (--fingers <= 0) { fingers = 0; launch { letGo(tapped = false) } }
                }
            }
        }
    }

    /** In a list a quick tap is pressed and released at once: it still has to be felt. */
    private suspend fun letGo(tapped: Boolean) {
        if (tapped && pressed.value < .7f) pressed.animateTo(.8f, FrogMotion.fade(.05f))
        pressed.animateTo(0f, FrogMotion.move(.002f))
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val content = measurable.measure(constraints)
        return layout(content.width, content.height) {
            content.placeWithLayer(0, 0) {
                val longest = maxOf(size.width, size.height)
                if (longest > 0f) {
                    val least = (1f - 2 * depth.toPx() / longest).coerceIn(.93f, 1f)
                    val scale = 1f + (least - 1f) * pressed.value
                    scaleX = scale
                    scaleY = scale
                }
            }
        }
    }
}
