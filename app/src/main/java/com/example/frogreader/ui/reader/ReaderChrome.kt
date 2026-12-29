package com.example.frogreader.ui.reader

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.ReaderChromeStyle
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.textureOver
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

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

/**
 * The page fades into its own clean color towards the edge of the screen, [depth] high and then [fade] more. The clock
 * and the gesture line of the system stand there, and words behind them make both unreadable.
 */
internal fun DrawScope.drawPageEdge(page: Color, top: Boolean, depth: Float, fade: Float) {
    if (depth <= 0f) return
    val height = depth + fade
    val colors = arrayOf(0f to page, depth / height to page, 1f to page.copy(alpha = 0f))
    val from = if (top) 0f else size.height
    drawRect(
        Brush.verticalGradient(*colors, startY = from, endY = if (top) height else from - height),
        Offset(0f, if (top) 0f else from - height), Size(size.width, height),
    )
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

/**
 * Shared bar geometry for the live reader and its debug fixtures. A floating bar has the corners of the library dock;
 * as [openness] brings its panel out, it grows into the bottom sheet every menu of the app opens in.
 */
@Composable
internal fun ReaderBarSurface(
    colors: ReaderColors,
    chromeStyle: ReaderChromeStyle,
    topBar: Boolean,
    modifier: Modifier = Modifier,
    floatingProgress: Float? = null,
    openness: () -> Float = { 0f },
    content: @Composable () -> Unit,
) {
    val progress = (floatingProgress ?: rememberReaderChromeFloatingProgress(chromeStyle).value).coerceIn(0f, 1f)
    val classicWeight = 1f - progress
    val light = colors.background.luminance() > 0.5f
    // Full-width bars only need separation at the edge facing the page.
    // A single soft falloff avoids the dark seam of a divider plus elevation.
    val edgeShadow = if (light && classicWeight > 0f) Modifier.drawBehind {
        val depth = 6.dp.toPx()
        val inset = (BarCorner * progress).toPx().coerceAtMost(size.width / 2f)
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
    // Under a floating bar lies the soft shadow of the library dock. It is laid in thin sheets instead of a blur,
    // which would have to be made anew for every frame of the growing panel.
    val shadowPath = remember { Path() }
    val floatingShadow = if (progress > 0f) Modifier.drawBehind {
        val (top, bottom) = barCorners(progress, openness())
        repeat(ShadowSheets) { sheet ->
            val out = (sheet + .5f) * 8.dp.toPx() / ShadowSheets
            val upper = CornerRadius(top.toPx() + out)
            val lower = CornerRadius(bottom.toPx() + out)
            shadowPath.rewind()
            shadowPath.addRoundRect(
                RoundRect(Rect(Offset.Zero, size).inflate(out).translate(0f, 1.5.dp.toPx()), upper, upper, lower, lower),
            )
            drawPath(shadowPath, colors.shadow, alpha = .017f * progress)
        }
    } else Modifier
    val darkEdgeDivider = if (!light && classicWeight > 0f) Modifier.drawWithContent {
        drawContent()
        val thickness = 0.5.dp.toPx()
        val y = if (topBar) size.height - thickness else 0f
        drawRect(
            color = colors.track.copy(alpha = colors.track.alpha * classicWeight),
            topLeft = Offset(0f, y),
            size = Size(size.width, thickness),
        )
    } else Modifier
    CompositionLocalProvider(LocalContentColor provides colors.onChrome) {
        Column(
            modifier.then(edgeShadow).then(floatingShadow)
                .graphicsLayer {
                    val (top, bottom) = barCorners(progress, openness())
                    shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
                    clip = true
                }
                .background(colors.chrome).textureOver(colors.chrome).then(darkEdgeDivider)
                // Touches between the buttons must not reach the page below.
                .pointerInput(Unit) {},
        ) { content() }
    }
}

private fun barCorners(floating: Float, openness: Float): Pair<Dp, Dp> {
    val open = openness.coerceIn(0f, 1f)
    return (BarCorner + (SheetCorner - BarCorner) * open) * floating to BarCorner * (floating * (1f - open))
}

private const val ShadowSheets = 6
internal val BarCorner = 22.dp
private val SheetCorner = 28.dp

/** A thin icon without a face of its own, as in the headers of the app; the open panel's button takes the accent. */
@Composable
internal fun ReaderChromeButton(
    icon: ImageVector,
    contentDescription: String,
    colors: ReaderColors,
    onClick: () -> Unit,
    selected: Boolean = false,
    enabled: Boolean = true,
    width: Dp = 48.dp,
    turn: () -> Float = { 0f },
) = ReaderChromeButton(contentDescription, colors, onClick, selected, enabled, width) { tint ->
    Icon(icon, null, Modifier.size(22.dp).graphicsLayer { rotationZ = turn() }, tint)
}

@Composable
internal fun ReaderChromeButton(
    contentDescription: String,
    colors: ReaderColors,
    onClick: () -> Unit,
    selected: Boolean = false,
    enabled: Boolean = true,
    width: Dp = 48.dp,
    height: Dp = 48.dp,
    icon: @Composable (tint: Color) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val tint by animateColorAsState(if (selected) colors.accent else colors.onChrome, FrogMotion.fade(), label = "readerBarButton")
    Box(
        Modifier.size(width, height).pressScale(source)
            .semantics {
                this.contentDescription = contentDescription
                this.selected = selected
            }
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { icon(tint) }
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
    actionIcon: ImageVector = frogIcon(R.drawable.ic_fr_search),
    actionDescription: String? = null,
    actionSelected: Boolean = false,
    /** Drawn instead of [actionIcon] by a header whose icon moves. */
    actionMark: (@Composable (tint: Color) -> Unit)? = null,
    floatingProgress: Float? = null,
    largestTitleSp: Int = if (chromeStyle == ReaderChromeStyle.REGULAR) 16 else 15,
) {
    val progress = (floatingProgress ?: rememberReaderChromeFloatingProgress(chromeStyle).value).coerceIn(0f, 1f)
    val maxMetadataHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() * 0.28f }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().pullsBookAway(enabled, onBack)
            .padding(2.dp),
    ) {
        ReaderChromeButton(
            frogIcon(R.drawable.ic_fr_arrow_left),
            stringResource(R.string.reader_back), colors, onBack,
            enabled = enabled,
        )
        // Exceptionally verbose metadata remains scrollable instead of growing
        // over the entire reading surface. Ordinary titles show in full at rest.
        val metadataScroll = key(title, author) { rememberScrollState() }
        Column(
            modifier = Modifier.weight(1f)
                .heightIn(max = maxMetadataHeight)
                // A title that fits leaves the finger to the header.
                .verticalScroll(metadataScroll, enabled = enabled && metadataScroll.maxValue > 0)
                .padding(horizontal = 4.dp, vertical = 2.dp),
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
            actionDescription ?: stringResource(R.string.reader_search), colors, onSearch,
            selected = actionSelected,
            enabled = enabled,
        ) { tint -> if (actionMark != null) actionMark(tint) else Icon(actionIcon, null, Modifier.size(22.dp), tint) }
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
