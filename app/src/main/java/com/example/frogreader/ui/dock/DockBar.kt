package com.example.frogreader.ui.dock

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp as lerpFloat
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.theme.dockSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import kotlin.math.roundToInt

internal val DockCorner = 22.dp
private val DockSeamCorner = 6.dp
private val DockMinHeight = 54.dp
private val TextLine = 20.sp
private val SmallTextLine = 16.sp

/** What each tone looks like in the current theme. */
internal class DockColors(private val scheme: ColorScheme) {
    fun container(item: DockItem): Color = when (item.tone) {
        DockTone.TAB, DockTone.ADD -> lerp(scheme.dockSurface, scheme.highlightSurface, item.selection())
        DockTone.QUIET -> scheme.dockSurface
        DockTone.ACTION -> if (item.enabled) scheme.highlightSurface else scheme.surfaceContainerHigh
        DockTone.SAVE -> if (item.enabled) scheme.primary else item.idle ?: scheme.surfaceContainerHigh
        DockTone.DANGER -> if (item.enabled) scheme.errorContainer else scheme.surfaceContainerHigh
    }

    fun ink(item: DockItem): Color = when (item.tone) {
        DockTone.TAB, DockTone.ADD -> lerp(scheme.onSurfaceVariant, scheme.onHighlightSurface, item.selection())
        DockTone.QUIET -> scheme.onSurface
        DockTone.ACTION -> if (item.enabled) scheme.onHighlightSurface else scheme.onSurfaceVariant
        DockTone.SAVE -> if (item.enabled) scheme.onPrimary else scheme.onSurfaceVariant
        DockTone.DANGER -> if (item.enabled) scheme.onErrorContainer else scheme.onSurfaceVariant
    }

    private fun DockItem.selection() = (selection?.invoke() ?: if (selected) 1f else 0f).coerceIn(0f, 1f)
}

/** The same for every set of tiles, so reshaping never changes the height. */
@Composable
internal fun dockBarHeight(): Dp = with(LocalDensity.current) {
    maxOf(DockMinHeight, TextLine.toDp() + 14.dp, 20.dp + SmallTextLine.toDp() + 12.dp)
}

/** A row of tiles that melts into the next row when [items] change. */
@Composable
internal fun DockBar(items: List<DockItem>, modifier: Modifier = Modifier, enabled: Boolean = true, animate: () -> Boolean = { true }) {
    val scheme = MaterialTheme.colorScheme
    val colors = remember(scheme) { DockColors(scheme) }
    val scope = rememberCoroutineScope()
    val stage = remember { DockStage(items) }
    SideEffect { stage.show(items, colors, scope, animate()) }
    val height = dockBarHeight()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val barWidth = constraints.maxWidth
        val crowded = stage.tiles.count { !it.leaving && it.item.label != null } > 2
        val stacked = crowded && (LocalDensity.current.fontScale > 1.25f || maxWidth < 308.dp)
        Layout(content = {
            stage.tiles.forEach { tile ->
                key(tile.id) { DockTileView(tile, colors, barWidth, enabled && !tile.leaving, crowded, stacked) }
            }
        }) { tiles, _ ->
            val tall = height.roundToPx()
            layout(barWidth, tall) {
                tiles.forEach { tile ->
                    // The stage may already hold the next row: each view is placed by its own tile.
                    val span = (tile.layoutId as DockTile).span.value
                    val start = span.start.px(barWidth.toFloat(), density).roundToInt()
                    val end = span.end.px(barWidth.toFloat(), density).roundToInt()
                    tile.measure(Constraints.fixed((end - start).coerceAtLeast(0), tall)).placeRelative(start, 0)
                }
            }
        }
    }
}

@Composable
private fun DockTileView(tile: DockTile, colors: DockColors, barWidth: Int, enabled: Boolean, crowded: Boolean, stacked: Boolean) {
    val item = tile.item
    // Read together with the words it is for: layout alone would squeeze the old ones into the new width for a frame.
    val rest = tile.rest
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val haptics = LocalFrogHaptics.current
    // Quick to give way, softer on the way back.
    val press = animateFloatAsState(if (pressed) 1f else 0f, if (pressed) FrogMotion.fade(.002f) else FrogMotion.move(.002f), label = "dockPress")
    val onClick = {
        // Tabs and the Add menu answer to the finger; buttons that open a page answer with the page.
        if ((item.tone == DockTone.TAB && !item.selected) || item.tone == DockTone.ADD) haptics.tick()
        item.onClick()
    }
    val usable = enabled && item.enabled
    val action = when {
        !enabled -> Modifier.clearAndSetSemantics {}
        item.tone == DockTone.TAB -> Modifier.selectable(item.selected, touch, null, usable, Role.Tab, onClick)
        else -> Modifier.clickable(touch, null, usable, role = Role.Button, onClick = onClick)
    }
    Layout(
        modifier = Modifier
            .layoutId(tile)
            .graphicsLayer {
                val scale = 1f - .045f * press.value
                scaleX = scale
                scaleY = scale
                // The outline follows from the place: round at the ends of the dock, tight at a seam.
                val span = tile.span.value
                fun corner(distance: Float) = lerpFloat(DockCorner.toPx(), DockSeamCorner.toPx(), (distance / 28.dp.toPx()).coerceIn(0f, 1f))
                val start = corner(span.start.px(barWidth.toFloat(), density))
                val end = corner(barWidth - span.end.px(barWidth.toFloat(), density))
                shape = RoundedCornerShape(start, end, end, start)
                clip = true
                // Gone before it is too narrow to be a button, so no slivers are left at the ends.
                alpha = ((size.width - 10.dp.toPx()) / 26.dp.toPx()).coerceIn(0f, 1f)
            }
            .drawBehind {
                drawRect(tile.container(colors))
                item.ring?.let { drawRing(it, tile.ink(colors)) }
            }
            .then(action)
            .semantics {
                (item.description ?: item.label)?.let { contentDescription = it }
                item.state?.let { stateDescription = it }
            },
        content = { DockFaces(tile, colors, crowded, stacked) },
    ) { parts, constraints ->
        val inset = 8.dp.roundToPx()
        val gap = 7.dp.roundToPx()
        val settled = ((rest.end.px(barWidth.toFloat(), density) - rest.start.px(barWidth.toFloat(), density)).roundToInt()
            - 2 * inset).coerceAtLeast(0)
        fun part(id: DockPart): Measurable? = parts.firstOrNull { it.layoutId == id }
        val icon = checkNotNull(part(DockPart.ICON)).measure(Constraints())
        val oldIcon = part(DockPart.OLD_ICON)?.measure(Constraints())
        val room = if (stacked) settled else (settled - icon.width - gap).coerceAtLeast(0)
        val label = part(DockPart.LABEL)?.measure(Constraints(maxWidth = room))
        val oldLabel = part(DockPart.OLD_LABEL)?.measure(Constraints(maxWidth = barWidth))
        val beside = when {
            label == null -> Offset.Zero
            stacked -> Offset(0f, -label.height / 2f)
            else -> Offset(-(gap + label.width) / 2f, 0f)
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            // Words only show while there is room for them; without them the icon takes the middle.
            fun room(text: Placeable?): Float {
                val needed = 2 * inset + if (text == null) 0 else if (stacked) text.width else icon.width + gap + text.width
                val full = minOf(1.25f, (settled + 2 * inset).toFloat() / needed)
                return ((constraints.maxWidth.toFloat() / needed - full + .3f) / .3f).coerceIn(0f, 1f)
            }
            val fits = room(label)
            val oldFits = room(oldLabel)
            // The icon travels; both texts ride next to it, so the tile reads as one thing changing its words.
            val amount = tile.unfolding() ?: tile.blend.value.coerceIn(0f, 1f)
            val at = if (amount == 1f) beside * fits else lerp(tile.fromIcon, beside * fits, amount)
            tile.placedIcon = at
            val x = constraints.maxWidth / 2f + at.x
            val y = constraints.maxHeight / 2f + at.y
            fun Placeable.centre() = placeRelative((x - width / 2f).roundToInt(), (y - height / 2f).roundToInt())
            // Squared: the words brighten only after the icon has made way, never while an edge cuts them.
            fun Placeable.beside(show: Float) = if (stacked) {
                placeRelativeWithLayer((x - width / 2f).roundToInt(), (y + icon.height / 2f).roundToInt()) { alpha = show * show }
            } else {
                placeRelativeWithLayer((x + icon.width / 2f + gap).roundToInt(), (y - height / 2f).roundToInt()) { alpha = show * show }
            }
            oldIcon?.centre()
            oldLabel?.beside(oldFits)
            icon.centre()
            label?.beside(fits)
        }
    }
}

private fun DrawScope.drawRing(ring: DockRing, ink: Color) {
    val strength = ring.strength().coerceIn(0f, 1f)
    if (strength <= 0f) return
    val line = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
    val side = 40.dp.toPx() * (.86f + .14f * strength)
    val corner = Offset((size.width - side) / 2f, (size.height - side) / 2f)
    drawArc(ink, 0f, 360f, false, corner, Size(side, side), .2f * strength, line)
    drawArc(ink, -90f, 360f * ring.amount().coerceIn(.02f, 1f), false, corner, Size(side, side), strength, line)
}

private enum class DockPart { ICON, LABEL, OLD_ICON, OLD_LABEL }

@Composable
private fun DockFaces(tile: DockTile, colors: DockColors, crowded: Boolean, stacked: Boolean) {
    val item = tile.item
    val old = tile.previous
    val newIcon = old != null && (old.icon != item.icon || old.busy != item.busy)
    val newLabel = old != null && old.label != item.label
    DockGlyph(item, tile, colors, crowded, Modifier.layoutId(DockPart.ICON).graphicsLayer {
        val show = if (newIcon) DockTile.appearing(tile.blend.value) else 1f
        alpha = show
        // A kept icon also changes size smoothly.
        val from = if (newIcon || old == null) 1f else old.glyphSize(crowded) / item.glyphSize(crowded)
        val scale = if (newIcon) .7f + .3f * show else lerpFloat(from, 1f, tile.blend.value.coerceIn(0f, 1f))
        scaleX = scale
        scaleY = scale
        rotationZ = tile.turn()
    })
    item.label?.let { text ->
        DockLabel(text, item.selected, tile, colors, crowded, stacked, Modifier.layoutId(DockPart.LABEL)
            .graphicsLayer { alpha = if (newLabel) tile.unfolding()?.let { it * it } ?: DockTile.appearing(tile.blend.value) else 1f })
    }
    if (old == null) return
    if (newIcon) DockGlyph(old, tile, colors, crowded, Modifier.layoutId(DockPart.OLD_ICON).graphicsLayer {
        val show = DockTile.vanishing(tile.blend.value)
        alpha = show * tile.previousStrength
        scaleX = .7f + .3f * show
        scaleY = scaleX
        rotationZ = tile.turn()
    })
    if (newLabel) old.label?.let { text ->
        DockLabel(text, old.selected, tile, colors, crowded, stacked, Modifier.layoutId(DockPart.OLD_LABEL)
            .graphicsLayer {
                alpha = (tile.unfolding()?.let { 1f - it } ?: DockTile.vanishing(tile.blend.value)) * tile.previousStrength
            })
    }
}

private fun DockItem.glyphSize(crowded: Boolean): Float = when {
    label == null -> 25f
    tone == DockTone.TAB && !crowded -> 22f
    else -> 20f
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DockGlyph(item: DockItem, tile: DockTile, colors: DockColors, crowded: Boolean, modifier: Modifier) {
    if (item.busy) LoadingIndicator(modifier.size(22.dp), color = colors.ink(item))
    else Icon(rememberVectorPainter(item.icon), { tile.ink(colors) }, null, modifier.size(item.glyphSize(crowded).dp))
}

@Composable
private fun DockLabel(
    text: String, strong: Boolean, tile: DockTile, colors: DockColors, crowded: Boolean, stacked: Boolean, modifier: Modifier,
) {
    val bold = strong || tile.item.tone != DockTone.TAB
    BasicText(
        text, modifier.clearAndSetSemantics {},
        style = MaterialTheme.typography.labelLarge.copy(
            fontSize = if (stacked) 12.sp else if (crowded) 14.5.sp else 15.sp,
            lineHeight = if (stacked) SmallTextLine else TextLine,
            letterSpacing = (-.2).sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
        ),
        color = { tile.ink(colors) },
        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
    )
}
