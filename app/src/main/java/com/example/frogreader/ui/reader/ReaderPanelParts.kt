package com.example.frogreader.ui.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.components.FrogSegmentedControl
import com.example.frogreader.ui.motion.FrogMotion

/*
 * One set of parts for every reading panel. Things that belong together are joined into a group: its outside corners are
 * round, the corners at a seam are small, and a fill inside a tile follows the corner it lies in.
 */
internal val PanelCorner = 18.dp
internal val PanelSeamCorner = 6.dp
internal val PanelFillCorner = 14.dp
internal val PanelFillSeamCorner = 8.dp
internal val PanelSeamGap = 3.dp

/** The group cuts its own outside corners, so a tile does not have to know where it stands. */
@Composable
internal fun SettingsGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(PanelCorner)), content = content)
}

/** The gap between two tiles of a [SettingsGroup]. */
@Composable
internal fun PanelSeam() = Spacer(Modifier.size(PanelSeamGap))

@Composable
internal fun PanelSectionLabel(text: String, colors: ReaderColors) {
    Text(
        text,
        style = PanelText.copy(fontSize = 13.5.sp, lineHeight = 18.sp),
        color = colors.accent,
        modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp).semantics { heading() },
    )
}

internal val PanelText: TextStyle
    @Composable get() = MaterialTheme.typography.bodyMedium.copy(
        fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp,
    )

internal val PanelHint: TextStyle
    @Composable get() = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 16.sp, letterSpacing = 0.sp)

/** A row of a group: a colored mark, words, and whatever stands at the end. */
@Composable
internal fun PanelRow(
    colors: ReaderColors,
    modifier: Modifier = Modifier,
    fill: Color = colors.tile,
    mark: @Composable (tint: Color) -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(PanelSeamCorner)).background(fill)
            .heightIn(min = 48.dp).padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(32.dp).background(colors.chip, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) { mark(colors.onChip) }
        content()
    }
}

@Composable
internal fun SettingToggleRow(
    glyph: ReaderGlyph,
    title: String,
    colors: ReaderColors,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true,
    fromBook: Boolean = false,
) = SettingToggleRow(title, colors, checked, onCheckedChange, subtitle, enabled, fromBook) { tint, on ->
    ReaderGlyphIcon(glyph, tint, 18.dp, on = on)
}

/**
 * The whole row is the switch. It keeps its size under the finger, or the group would come apart: it darkens, and the
 * icon shows what the setting does.
 *
 * [fromBook]: the book decides this one (publisher's formatting). The switch shows the book's answer and says so, but
 * stays usable: changing it steps out of publisher's formatting.
 */
@Composable
internal fun SettingToggleRow(
    title: String,
    colors: ReaderColors,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true,
    fromBook: Boolean = false,
    mark: @Composable (tint: Color, on: () -> Float) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val fill by animateColorAsState(if (pressed) lerp(colors.tile, colors.accent, .14f) else colors.tile, FrogMotion.fade(), label = "panelRow")
    val on = animateFloatAsState(if (checked) 1f else 0f, FrogMotion.move(.002f), label = "panelRowOn")
    PanelRow(
        colors, fill = fill, mark = { mark(it) { on.value } },
        modifier = Modifier.graphicsLayer { alpha = if (enabled) 1f else .55f }.toggleable(
            value = checked, interactionSource = source, indication = null, enabled = enabled, role = Role.Switch,
            onValueChange = { value ->
                haptics.performHapticFeedback(if (value) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                onCheckedChange(value)
            },
        ),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = PanelText, color = colors.onChrome)
            (if (fromBook) stringResource(R.string.reader_set_by_book) else subtitle)?.let {
                Text(it, style = PanelHint, color = if (fromBook) colors.accent else colors.onChromeVariant)
            }
        }
        PanelSwitch({ on.value }, colors, Modifier.padding(end = 8.dp))
    }
}

/** Only the picture of a switch: the row around it is the control. */
@Composable
private fun PanelSwitch(on: () -> Float, colors: ReaderColors, modifier: Modifier = Modifier) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.size(48.dp, 29.dp)) {
        val t = on()
        val edge = 2.dp.toPx()
        val frame = lerp(colors.outline, colors.accent, t.coerceIn(0f, 1f))
        val corner = CornerRadius(size.height / 2)
        drawRoundRect(frame, cornerRadius = corner)
        if (t < 1f) drawRoundRect(
            lerp(colors.tile, colors.accent, t.coerceIn(0f, 1f)), Offset(edge, edge),
            Size(size.width - 2 * edge, size.height - 2 * edge), CornerRadius(size.height / 2 - edge),
        )
        val x = (14.dp + 19.dp * t).toPx()
        drawCircle(
            lerp(colors.outline, colors.onAccent, t.coerceIn(0f, 1f)), (7.dp + 3.5.dp * t).toPx(),
            Offset(if (rtl) size.width - x else x, size.height / 2),
        )
    }
}

/** Which corners of a strip lie on the outside of its group. */
internal enum class StripEdge(val top: Boolean, val bottom: Boolean) { SEAMS(false, false), TOP(true, false), BOTTOM(false, true), WHOLE(true, true) }

/** Choices of equal width in one tile. The fill slides to the next one and takes its corners on the way. */
@Composable
internal fun ReaderStrip(
    count: Int,
    selectedIndex: Int,
    colors: ReaderColors,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    edge: StripEdge = StripEdge.SEAMS,
    itemHeight: Dp = 40.dp,
    padding: Dp = 4.dp,
    container: Color = colors.tile,
    content: @Composable (index: Int, selected: Boolean, color: Color) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    FrogSegmentedControl(
        count = count,
        selectedIndex = selectedIndex,
        onSelect = { index ->
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onSelect(index)
        },
        containerColor = container,
        indicatorColor = colors.selectedControl,
        contentColor = colors.onChrome,
        selectedContentColor = colors.onSelectedControl,
        modifier = modifier,
        gap = if (padding > 0.dp) 4.dp else 0.dp,
        padding = padding,
        containerRadius = if (padding > 0.dp) PanelSeamCorner else PanelFillSeamCorner,
        indicatorRadius = PanelFillSeamCorner,
        indicatorShape = { pill, area -> pill.following(edge, area, this) },
        minItemHeight = itemHeight,
        content = content,
    )
}

private fun Rect.following(edge: StripEdge, area: Size, density: Density): RoundRect = with(density) {
    fun corner(outside: Boolean, distance: Float): CornerRadius {
        val near = if (outside) 1f - (distance / 24.dp.toPx()).coerceIn(0f, 1f) else 0f
        return CornerRadius((PanelFillSeamCorner + (PanelFillCorner - PanelFillSeamCorner) * near).toPx())
    }
    RoundRect(
        this@following, corner(edge.top, left), corner(edge.top, area.width - right),
        corner(edge.bottom, area.width - right), corner(edge.bottom, left),
    )
}

@Composable
internal fun ReaderTextStrip(
    options: List<String>,
    selectedIndex: Int,
    colors: ReaderColors,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    edge: StripEdge = StripEdge.SEAMS,
    padding: Dp = 4.dp,
    container: Color = colors.tile,
) = ReaderStrip(options.size, selectedIndex, colors, onSelect, modifier, edge, padding = padding, container = container) { index, _, color ->
    PanelChoiceText(options[index], color)
}

/** Shrinks before it is cut: a long name of a font or a larger system text still has to fit its share. */
@Composable
internal fun PanelChoiceText(text: String, color: Color, modifier: Modifier = Modifier, style: TextStyle = PanelText, smallest: Float = 11f) {
    // The larger the system text, the further a word may shrink: it is better whole than large.
    val least = smallest / LocalDensity.current.fontScale.coerceAtLeast(1f)
    Text(
        text, modifier.padding(horizontal = 4.dp), color = color, style = style, textAlign = TextAlign.Center, maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = least.sp, maxFontSize = style.fontSize, stepSize = .5.sp),
    )
}

/** Full-width slider with the same line and knob as the way through the book; reports values in 0..1. */
@Composable
internal fun SettingSlider(
    value: Float,
    onChange: (Float) -> Unit,
    colors: ReaderColors,
    label: String,
    modifier: Modifier = Modifier,
) {
    val currentOnChange by rememberUpdatedState(onChange)
    val shown = value.coerceIn(0f, 1f)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun Density.at(x: Float, width: Int): Float {
        val knob = SliderKnob.toPx()
        val place = ((x - knob) / (width - 2 * knob).coerceAtLeast(1f)).coerceIn(0f, 1f)
        return if (rtl) 1f - place else place
    }
    Canvas(
        modifier.height(40.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
                setProgress { currentOnChange(it.coerceIn(0f, 1f)); true }
            }
            .pointerInput(rtl) { detectTapGestures { currentOnChange(at(it.x, size.width)) } }
            .pointerInput(rtl) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    currentOnChange(at(change.position.x, size.width))
                }
            }
            .graphicsLayer { scaleX = if (rtl) -1f else 1f },
    ) {
        val line = 7.dp.toPx()
        val knob = SliderKnob.toPx()
        val x = knob + shown * (size.width - 2 * knob)
        val top = (size.height - line) / 2
        val round = CornerRadius(line / 2)
        drawRoundRect(colors.track, Offset(0f, top), Size(size.width, line), round)
        drawRoundRect(colors.progress, Offset(0f, top), Size(x, line), round)
        drawCircle(colors.tile, knob, Offset(x, size.height / 2))
        drawCircle(colors.progress, knob - 3.dp.toPx(), Offset(x, size.height / 2))
    }
}

private val SliderKnob = 13.dp
