package com.example.frogreader.ui.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.effectiveTheme
import com.example.frogreader.data.model.ReaderChromeStyle
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.reader.ProgressKnobGap
import com.example.frogreader.ui.reader.ProgressKnobWidth
import com.example.frogreader.ui.reader.ReaderColors
import com.example.frogreader.ui.reader.readerColors
import com.example.frogreader.ui.theme.nearEdge
import kotlin.math.ceil
import kotlin.math.floor

@Composable
internal fun ReaderChromeStyleSettingsRow(
    settings: AppSettings,
    onSelected: (ReaderChromeStyle) -> Unit,
) {
    val theme = settings.effectiveTheme(isSystemInDarkTheme())
    val scheme = MaterialTheme.colorScheme
    val colors = remember(theme, scheme) { readerColors(theme, scheme) }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SettingsControlHeader(
            icon = frogIcon(R.drawable.ic_fr_rows_2),
            title = stringResource(R.string.settings_reader_chrome_title),
            subtitle = stringResource(R.string.settings_reader_chrome_subtitle),
        )
        ReaderChromeStylePicker(
            selected = settings.readerChromeStyle,
            colors = colors,
            onSelected = onSelected,
            handle = settings.showCollapsedReaderHandle,
        )
    }
}

/** How the page in the chosen picture moves when Scroll or Pages is picked. Counts whole turns: after each the page looks as it did before. */
@Stable
internal class ReaderPageDemo {
    internal val scrolled = Animatable(0f)
    internal val turned = Animatable(0f)

    /** Another tap goes one turn further from wherever the last one has got to. */
    suspend fun play(mode: ReadingMode) {
        val way = if (mode == ReadingMode.SCROLL) scrolled else turned
        way.animateTo(ceil(way.value) + 1f, FrogMotion.fill(.001f))
    }
}

/** Uses the real reader palette; specimens never compose a book or a live slider. */
@Composable
internal fun ReaderChromeStylePicker(
    selected: ReaderChromeStyle,
    colors: ReaderColors,
    onSelected: (ReaderChromeStyle) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Width to height of the pictures: square among other settings, a whole screen where there is room. */
    shape: Float = 1f,
    demo: ReaderPageDemo? = null,
    /** Whether the closed menu keeps its handle, see AppSettings.showCollapsedReaderHandle. */
    handle: Boolean = false,
) {
    val handleShown = animateFloatAsState(if (handle) 1f else 0f, FrogMotion.move(.002f), label = "readerChromeHandle")
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val useRows = maxWidth < 260.dp || LocalDensity.current.fontScale >= 1.5f
        if (useRows) {
            Column(
                Modifier.widthIn(max = 440.dp).fillMaxWidth().selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ReaderChromeStyle.entries.forEach { style ->
                    ReaderChromeStyleOption(
                        style, selected == style, colors, shape = 1f, horizontal = true, demo = demo, handle = handleShown,
                        onSelected = onSelected, modifier = Modifier.fillMaxWidth(), enabled = enabled,
                    )
                }
            }
        } else {
            Row(
                Modifier.widthIn(max = 440.dp).fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ReaderChromeStyle.entries.forEach { style ->
                    ReaderChromeStyleOption(
                        style, selected == style, colors, shape = shape, horizontal = false, demo = demo, handle = handleShown,
                        onSelected = onSelected, modifier = Modifier.weight(1f), enabled = enabled,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderChromeStyleOption(
    style: ReaderChromeStyle,
    selected: Boolean,
    colors: ReaderColors,
    shape: Float,
    horizontal: Boolean,
    demo: ReaderPageDemo?,
    handle: State<Float>,
    onSelected: (ReaderChromeStyle) -> Unit,
    modifier: Modifier,
    enabled: Boolean,
) {
    val floating = style == ReaderChromeStyle.FLOATING
    val label = stringResource(if (floating) R.string.reader_chrome_floating else R.string.reader_chrome_classic)
    val description = stringResource(
        if (floating) R.string.reader_chrome_floating_description else R.string.reader_chrome_classic_description,
    )
    val selection = animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = FrogMotion.quick(.002f),
        label = "readerChromeStyleSelection",
    )
    val haptics = LocalFrogHaptics.current
    val source = remember { MutableInteractionSource() }
    val optionModifier = modifier
        .pressScale(source)
        .semantics(mergeDescendants = true) { contentDescription = "$label. $description" }
        .selectable(
            selected = selected,
            enabled = enabled,
            interactionSource = source,
            indication = null,
            role = Role.RadioButton,
            onClick = {
                if (!selected) {
                    haptics.tick()
                    onSelected(style)
                }
            },
        )
    val caption: @Composable (Modifier) -> Unit = { captionModifier ->
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = if (horizontal) nearEdge else TextAlign.Center,
            modifier = captionModifier.clearAndSetSemantics { },
        )
    }
    if (horizontal) {
        Row(optionModifier, verticalAlignment = Alignment.CenterVertically) {
            MiniReaderChrome(style, colors, selection, shape, demo.takeIf { selected }, handle, Modifier.width(104.dp))
            caption(Modifier.weight(1f).padding(start = 12.dp))
        }
    } else {
        Column(optionModifier, horizontalAlignment = Alignment.CenterHorizontally) {
            MiniReaderChrome(style, colors, selection, shape, demo.takeIf { selected }, handle, Modifier.fillMaxWidth())
            caption(Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }
}

/**
 * A reader with its bars out, after ReaderChrome and ReaderChapterFooter. Words are strokes: at this size letters
 * would only be noise. The bars are larger than life on a phone of [PhoneWidth] dp, and floating ones stand further
 * from the edges and cast more shadow: in true proportions the two choices could hardly be told apart.
 */
@Composable
private fun MiniReaderChrome(
    style: ReaderChromeStyle,
    colors: ReaderColors,
    selection: State<Float>,
    shape: Float,
    demo: ReaderPageDemo?,
    handle: State<Float>,
    modifier: Modifier,
) {
    val floating = style == ReaderChromeStyle.FLOATING
    val outline = MaterialTheme.colorScheme.outlineVariant
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(shape)
            .clearAndSetSemantics { }
            .drawWithCache {
                val radius = CornerRadius(SpecimenCorner.toPx())
                val thin = .75.dp.toPx()
                val thick = 2.dp.toPx()
                onDrawWithContent {
                    drawContent()
                    // Read animation state in draw, keeping layout and the static picture cached.
                    val fraction = selection.value
                    val stroke = thin + (thick - thin) * fraction
                    drawRoundRect(
                        color = lerp(outline, colors.accent, fraction),
                        topLeft = Offset(stroke / 2f, stroke / 2f),
                        size = Size(size.width - stroke, size.height - stroke),
                        cornerRadius = radius,
                        style = Stroke(stroke),
                    )
                }
            }
            .clip(RoundedCornerShape(SpecimenCorner))
            .background(colors.background),
    ) {
        val unit = maxWidth / PhoneWidth
        val bars = remember(floating, shape) { MiniBars(floating, PhoneWidth / shape) }
        // The page and the bars are layers of their own: while the page moves, the bars with their shadows stay as drawn.
        Spacer(Modifier.fillMaxSize().graphicsLayer().phoneCanvas(rtl) {
            drawMiniPage(bars, colors, handle.value, demo?.scrolled?.value ?: 0f, demo?.turned?.value ?: 0f)
        })
        Box(Modifier.fillMaxSize().graphicsLayer().phoneCanvas(rtl) { drawMiniBars(bars, colors, handle.value) }) {
            // Icon draws at its final pixel size. Painting a small vector inside
            // a scaled Canvas rasterizes it too early and blurs it on high-DPI screens.
            @Composable
            fun icon(asset: Int, tint: Color, x: Float, y: Float, side: Float = 22f) = Icon(
                frogIcon(asset), null, tint = tint,
                modifier = Modifier.offset(unit * (x - side / 2f), unit * (y - side / 2f)).size(unit * side),
            )
            icon(R.drawable.ic_fr_arrow_left, colors.onChrome, bars.start + 26f, bars.header)
            icon(R.drawable.ic_fr_search, colors.onChrome, bars.end - 26f, bars.header)
            icon(R.drawable.ic_fr_list, colors.onChrome, bars.start + 26f, bars.heading)
            icon(R.drawable.ic_fr_settings, colors.onChrome, bars.end - 24f, bars.heading)
            icon(R.drawable.ic_fr_chevron_left, colors.onChromeVariant, bars.start + 26f, bars.line)
            icon(R.drawable.ic_fr_chevron_right, colors.onChromeVariant, bars.end - 24f, bars.line)
        }
    }
}

/** Draws in dp of a phone [PhoneWidth] wide. */
private fun Modifier.phoneCanvas(rtl: Boolean, draw: DrawScope.() -> Unit) = drawBehind {
    val scale = size.width / PhoneWidth
    withTransform({
        scale(if (rtl) -scale else scale, scale, pivot = Offset.Zero)
        if (rtl) translate(-PhoneWidth, 0f)
    }, draw)
}

/** Where the bars and what is on them stand, in dp of the phone. */
private class MiniBars(val floating: Boolean, val height: Float) {
    val start = if (floating) MiniBarInset else 0f
    val end = PhoneWidth - start
    val top = if (floating) MiniBarInset else 0f
    val topHeight = 52f
    val bottomHeight = 98f
    val bottom = height - bottomHeight - top
    /** Middles of the rows. */
    val header = top + topHeight / 2f
    val heading = bottom + 27f
    val line = bottom + 73f

    /** The page between the bars: how many lines fit when the lower bar has grown by [grown], and the top of the first. */
    fun lines(grown: Float) = ((free(grown) - 2 * MiniTextMargin + MiniTextLine - MiniTextStroke) / MiniTextLine).toInt().coerceAtLeast(1)
    fun firstLine(grown: Float) = top + topHeight + (free(grown) - ((lines(grown) - 1) * MiniTextLine + MiniTextStroke)) / 2f
    private fun free(grown: Float) = bottom - grown - (top + topHeight)
}

private fun DrawScope.drawMiniPage(bars: MiniBars, colors: ReaderColors, handle: Float, scrolled: Float, turned: Float) {
    val scroll = scrolled - floor(scrolled)
    val turn = turned - floor(turned)
    // The next page lies a little aside until the one above it has gone.
    drawMiniText(bars, colors, handle, scroll, x = if (turn > 0f) (1f - turn) * 60f else 0f)
    if (turn > 0f) {
        val edge = PhoneWidth * (1f - turn)
        val shade = colors.shadow.copy(alpha = .22f * (1f - turn))
        drawRect(
            Brush.horizontalGradient(listOf(shade, colors.shadow.copy(alpha = 0f)), startX = edge, endX = edge + 22f),
            Offset(edge, 0f), Size(22f, bars.height),
        )
        drawRect(colors.background, Offset(edge - PhoneWidth, 0f), Size(PhoneWidth, bars.height))
        drawRect(colors.outline, Offset(edge - 1.2f, 0f), Size(1.2f, bars.height))
        drawMiniText(bars, colors, handle, scroll, x = edge - PhoneWidth)
    }
}

private fun DrawScope.drawMiniBars(bars: MiniBars, colors: ReaderColors, handle: Float) {
    val name = colors.onChrome.copy(alpha = .8f)
    val caption = colors.onChromeVariant.copy(alpha = .6f)

    drawMiniPanel(colors, bars, bars.top, bars.topHeight, topBar = true)
    // The handle has a strip of its own above the rows, and the bar grows by it, as in the reader.
    val grown = MiniHandleStrip * handle
    drawMiniPanel(colors, bars, bars.bottom - grown, bars.bottomHeight + grown, topBar = false)
    val grip = handle.coerceIn(0f, 1f)
    drawMiniPill(
        colors.onChromeVariant.copy(alpha = .8f * grip),
        (PhoneWidth - MiniHandleWidth) / 2f, bars.bottom - grown + MiniHandleTop, MiniHandleWidth, MiniHandleStroke,
    )

    // Floating bars have the name in the middle, Classic ones at the start.
    val titleX = { width: Float -> if (bars.floating) (PhoneWidth - width) / 2f else bars.start + 54f }
    drawMiniPill(name, titleX(150f), bars.header - 11f, 150f, 9f)
    drawMiniPill(caption, titleX(84f), bars.header + 6f, 84f, 7f)

    drawMiniPill(name, bars.start + 54f, bars.heading - 11f, 100f, 9f)
    drawMiniPill(caption, bars.start + 54f, bars.heading + 6f, 70f, 7f)
    // The number in the book, on its plate.
    drawRoundRect(colors.tile, Offset(bars.end - 104f, bars.heading - 15f), Size(56f, 30f), CornerRadius(10f))
    drawMiniPill(name, bars.end - 92f, bars.heading - 4.5f, 32f, 9f)

    // The line of the chapter: read, the knob with a gap on both sides, still ahead.
    val from = bars.start + 52f
    val to = bars.end - 50f
    val knob = from + (to - from) * .42f
    val clear = ProgressKnobWidth / 2f + ProgressKnobGap
    drawMiniPill(colors.progress, from, bars.line - 3f, knob - clear - from, 6f)
    drawMiniPill(colors.track, knob + clear, bars.line - 3f, to - knob - clear, 6f)
    drawRoundRect(
        colors.progress, Offset(knob - ProgressKnobWidth / 2f, bars.line - 10f), Size(ProgressKnobWidth, 20f), CornerRadius(ProgressKnobWidth / 2f),
    )
}

/**
 * Whole lines only, in the middle of what the bars leave free. While they scroll, lines fade in and out at the bars,
 * and the one the [handle] has no room for fades as it comes.
 */
private fun DrawScope.drawMiniText(bars: MiniBars, colors: ReaderColors, handle: Float, scroll: Float, x: Float) {
    val lines = lerp(bars.lines(0f).toFloat(), bars.lines(MiniHandleStrip).toFloat(), handle.coerceIn(0f, 1f))
    val first = lerp(bars.firstLine(0f), bars.firstLine(MiniHandleStrip), handle)
    val passed = scroll * MiniScrollLines
    for (line in floor(passed).toInt()..ceil(passed + lines).toInt() - 1) {
        val place = line - passed
        val shown = 1f + minOf(place, lines - 1 - place, 0f)
        if (shown <= 0f) continue
        // Paragraphs of four lines, the last one short.
        val width = if (line % 4 == 3) 130f else PhoneWidth - 2 * 26f
        drawMiniPill(colors.secondaryText.copy(alpha = .5f * shown), x + 26f, first + place * MiniTextLine, width, MiniTextStroke)
    }
}

/** The bar with the same edge as the real one: a soft shadow around a floating one, a thin edge on a full-width one. */
private fun DrawScope.drawMiniPanel(colors: ReaderColors, bars: MiniBars, y: Float, height: Float, topBar: Boolean) {
    val width = bars.end - bars.start
    if (bars.floating) {
        repeat(10) { sheet ->
            val out = sheet + .5f
            drawRoundRect(
                colors.shadow, Offset(bars.start - out, y - out + 3f), Size(width + 2 * out, height + 2 * out),
                CornerRadius(MiniBarCorner + out), alpha = .022f,
            )
        }
        drawRoundRect(colors.chrome, Offset(bars.start, y), Size(width, height), CornerRadius(MiniBarCorner))
        drawRoundRect(colors.outline, Offset(bars.start, y), Size(width, height), CornerRadius(MiniBarCorner), alpha = .55f, style = Stroke(1.2f))
        return
    }
    drawRect(colors.chrome, Offset(bars.start, y), Size(width, height))
    val edge = if (topBar) y + height else y
    if (colors.background.luminance() > .5f) {
        val ink = colors.shadow.copy(alpha = .12f)
        val clear = colors.shadow.copy(alpha = 0f)
        val from = if (topBar) edge else edge - 6f
        drawRect(
            Brush.verticalGradient(if (topBar) listOf(ink, clear) else listOf(clear, ink), startY = from, endY = from + 6f),
            Offset(bars.start, from), Size(width, 6f),
        )
    } else {
        drawRect(colors.outline, Offset(bars.start, if (topBar) edge - 1.2f else edge), Size(width, 1.2f))
    }
}

private fun DrawScope.drawMiniPill(color: Color, x: Float, y: Float, width: Float, height: Float) {
    drawRoundRect(color, Offset(x, y), Size(width, height), CornerRadius(height / 2f))
}

/** The width in dp of the phone the picture is of. */
private const val PhoneWidth = 300f
private const val MiniBarInset = 14f
private const val MiniBarCorner = 24f
/** Larger than life like the bars: 20 dp of strip with a grip of 36 by 4 in the reader. */
private const val MiniHandleStrip = 18f
private const val MiniHandleTop = 9f
private const val MiniHandleWidth = 48f
private const val MiniHandleStroke = 6f
private const val MiniTextLine = 21f
private const val MiniTextStroke = 9f
private const val MiniTextMargin = 16f
/** One turn of the scroll. Whole paragraphs, so it ends on the picture it began with. */
private const val MiniScrollLines = 12
private val SpecimenCorner = 14.dp
