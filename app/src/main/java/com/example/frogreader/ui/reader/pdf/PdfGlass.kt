package com.example.frogreader.ui.reader.pdf

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.model.PdfToolbarAppearance
import com.example.frogreader.ui.reader.ReaderColors
import com.example.frogreader.ui.reader.contrastRatio
import com.example.frogreader.ui.reader.readableReaderForeground
import com.example.frogreader.ui.theme.texturedBackground
import kotlin.math.ceil

private const val MinimumContrast = 4.6f
private const val DenseOpacity = 0.90f

/** Holds the displayed PDF draw commands shared by the reader overlays. */
internal class PdfChromeBackdrop(val page: GraphicsLayer) {
    var coordinates by mutableStateOf<LayoutCoordinates?>(null)
}

@Composable
internal fun rememberPdfChromeBackdrop(appearance: PdfToolbarAppearance, enabled: Boolean): PdfChromeBackdrop? {
    val supported = appearance == PdfToolbarAppearance.CLEAR && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    if (!enabled || !supported) return null
    val page = rememberGraphicsLayer()
    return remember(page) { PdfChromeBackdrop(page) }
}

internal fun Modifier.pdfChromeSource(backdrop: PdfChromeBackdrop?, background: Color): Modifier {
    if (backdrop == null) return this
    return onGloballyPositioned { backdrop.coordinates = it }.graphicsLayer().drawWithContent {
        if (!drawContext.canvas.nativeCanvas.isHardwareAccelerated || size.width < 1f || size.height < 1f) {
            drawContent()
            return@drawWithContent
        }
        backdrop.page.record {
            drawRect(background)
            this@drawWithContent.drawContent()
        }
        drawLayer(backdrop.page)
    }
}

internal class PdfToolbarColors(colors: ReaderColors, val appearance: PdfToolbarAppearance) {
    val ink = colors.onChrome.copy(alpha = 1f)
    val lightInk = ink.luminance() > colors.chrome.luminance()
    val minimumContrastLuminance = if (lightInk) {
        (ink.luminance() + 0.05f) / MinimumContrast - 0.05f
    } else {
        (ink.luminance() + 0.05f) * MinimumContrast - 0.05f
    }
    // Extra tonal separation keeps dense document text from competing with the chrome.
    val clearLuminanceLimit = minimumContrastLuminance +
        (colors.chrome.luminance() - minimumContrastLuminance) * 0.28f
    private val worstPaper = if (lightInk) Color.White else Color.Black
    private fun behindInk(tint: Color) = tint.compositeOver(worstPaper)

    val tint = run {
        val opacity = when (appearance) {
            PdfToolbarAppearance.SOLID -> 1f
            PdfToolbarAppearance.CLEAR -> 0.15f
        }
        // Choose a readable surface tint for devices without an adaptive backdrop.
        val preferred = colors.chrome.copy(alpha = opacity)
        if (contrastRatio(ink, behindInk(preferred)) >= MinimumContrast) preferred else {
            var lower = opacity
            var upper = 1f
            repeat(9) {
                val middle = (lower + upper) / 2f
                if (contrastRatio(ink, behindInk(colors.chrome.copy(alpha = middle))) >= MinimumContrast) {
                    upper = middle
                } else {
                    lower = middle
                }
            }
            colors.chrome.copy(alpha = upper)
        }
    }
    /** The ground of an open panel and of search: the page barely shows through it. */
    val dense = tint.copy(alpha = maxOf(tint.alpha, DenseOpacity))

    // Accents and quiet text of the bottom bar stand on that ground only: nothing is selected there without its panel.
    private fun supportsInk(foreground: Color) = contrastRatio(foreground, behindInk(dense)) >= 4.5f

    val selectedInk = listOf(colors.accent, lerp(ink, colors.accent, 0.5f)).firstOrNull(::supportsInk) ?: ink
    val edge = ink.copy(alpha = 0.18f)
    val shadow = colors.shadow
    val panelColors = colors.copy(
        onChrome = ink,
        onChromeVariant = colors.onChromeVariant.takeIf(::supportsInk) ?: ink,
        accent = colors.accent.takeIf(::supportsInk) ?: ink,
    )
    /** The header never gets a dense ground: where the page shows through, everything on it is in full ink. */
    val headerColors = if (appearance == PdfToolbarAppearance.SOLID) panelColors else panelColors.copy(accent = ink, onChromeVariant = ink)
    val counterTint = lerp(colors.controlStrong.compositeOver(colors.chrome), colors.accent, 0.18f)
        .copy(alpha = if (appearance == PdfToolbarAppearance.SOLID) 1f else 0.85f)
    private val counterBacking = behindInk(tint)
    val counterInk = readableReaderForeground(ink, counterTint.compositeOver(counterBacking))
}

/** [density] is read while drawing: 0 lets the page through, 1 is the nearly solid ground of an open panel. */
@Composable
internal fun Modifier.pdfChromeSurface(
    colors: PdfToolbarColors,
    backdrop: PdfChromeBackdrop?,
    density: () -> Float = { 0f },
    shape: Shape = RectangleShape,
    topEdge: Boolean = false,
    bottomEdge: Boolean = false,
): Modifier {
    val surface = when (colors.appearance) {
        PdfToolbarAppearance.CLEAR -> {
            val effect = if (backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                remember(colors) { pdfClearContrastEffect(colors) }
            } else null
            pdfBackdropFill(backdrop.takeIf { effect != null }, colors.tint, colors.dense, density, shape = shape, contrastEffect = effect)
        }
        PdfToolbarAppearance.SOLID -> clip(shape).texturedBackground(colors.tint)
    }
    // Full-width docked bars separate cleanly along the page-facing edge(s) only.
    val lightSolid = colors.appearance == PdfToolbarAppearance.SOLID && !colors.lightInk
    val edgeShadow = if (lightSolid && (topEdge || bottomEdge)) {
        Modifier.drawBehind {
            val depth = 6.dp.toPx()
            val ink = colors.shadow.copy(alpha = 0.055f)
            val clear = colors.shadow.copy(alpha = 0f)
            if (bottomEdge) {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(ink, clear),
                        startY = size.height,
                        endY = size.height + depth,
                    ),
                    topLeft = Offset(0f, size.height),
                    size = Size(size.width, depth),
                )
            }
            if (topEdge) {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(clear, ink),
                        startY = -depth,
                        endY = 0f,
                    ),
                    topLeft = Offset(0f, -depth),
                    size = Size(size.width, depth),
                )
            }
        }
    } else Modifier
    val edgeHairline = if (topEdge || bottomEdge) {
        val hairlineColor = if (lightSolid) colors.edge.copy(alpha = colors.edge.alpha * 0.5f) else colors.edge
        Modifier.drawWithContent {
            drawContent()
            val thickness = 0.5.dp.toPx()
            if (topEdge) {
                drawRect(
                    color = hairlineColor,
                    topLeft = Offset(0f, 0f),
                    size = Size(size.width, thickness),
                )
            }
            if (bottomEdge) {
                drawRect(
                    color = hairlineColor,
                    topLeft = Offset(0f, size.height - thickness),
                    size = Size(size.width, thickness),
                )
            }
        }
    } else Modifier
    return edgeShadow.then(surface).then(edgeHairline)
}

@Composable
private fun Modifier.pdfBackdropFill(
    backdrop: PdfChromeBackdrop?,
    tint: Color,
    dense: Color,
    density: () -> Float,
    shape: Shape = RectangleShape,
    contrastEffect: RenderEffect? = null,
): Modifier {
    if (backdrop == null) return clip(shape).drawBehind { drawRect(lerp(tint, dense, density().coerceIn(0f, 1f))) }

    val cropLayer = rememberGraphicsLayer()
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var layoutPosition by remember { mutableStateOf<IntOffset?>(null) }
    return clip(shape).onGloballyPositioned { coordinates = it }
        // Also invalidate the sample when the chrome slides or the IME moves it.
        .onLayoutRectChanged(debounceMillis = 0) { layoutPosition = it.positionInRoot }
        .drawWithCache {
            cropLayer.renderEffect = contrastEffect
            cropLayer.blendMode = BlendMode.SrcOver
            val outline = shape.createOutline(size, layoutDirection, this)
            val crop = IntSize(
                ceil(size.width).toInt(),
                ceil(size.height).toInt(),
            )
            onDrawBehind {
                val covered = density().coerceIn(0f, 1f)
                val source = backdrop.coordinates
                val target = coordinates
                if (layoutPosition == null || source?.isAttached != true || target?.isAttached != true ||
                    backdrop.page.isReleased || backdrop.page.size == IntSize.Zero ||
                    !drawContext.canvas.nativeCanvas.isHardwareAccelerated
                ) {
                    drawOutline(outline, lerp(tint, dense, covered))
                    return@onDrawBehind
                }
                // The clear look fades over the dense one: the bar follows its panel instead of switching after it.
                if (covered > 0f) drawOutline(outline, dense)
                if (covered >= 1f) return@onDrawBehind
                val origin = target.localPositionOf(source, Offset.Zero)
                cropLayer.record(crop) {
                    translate(origin.x, origin.y) { drawLayer(backdrop.page) }
                }
                cropLayer.alpha = 1f - covered
                drawLayer(cropLayer)
            }
        }
}

/**
 * Compress only the backdrop tones that would obscure the foreground. The soft
 * knee retains a sharp page and avoids a visible seam where the tint increases.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun pdfClearContrastEffect(colors: PdfToolbarColors): RenderEffect? = runCatching {
    val shader = RuntimeShader(
        """
        uniform shader page;
        layout(color) uniform half4 tint;
        uniform float limit;
        uniform float direction;

        half4 main(float2 position) {
            half4 pdf = page.eval(position);
            float3 weights = float3(0.2126, 0.7152, 0.0722);
            float3 panel = toLinearSrgb(tint.rgb);
            float3 paper = toLinearSrgb(pdf.rgb + tint.rgb * (1.0 - pdf.a));
            float3 base = mix(paper, panel, 0.12);
            float luminance = dot(base, weights);
            float panelLuminance = dot(panel, weights);
            float knee = min(0.055, max(abs(limit - panelLuminance) * 0.75, 0.001));
            float excess = max(direction * (luminance - limit) + knee, 0.0);
            float shift = excess * excess / (excess + knee);
            float span = max(direction * (luminance - panelLuminance), 0.0001);
            float3 adjusted = mix(base, panel, clamp(shift / span, 0.0, 1.0));
            return half4(fromLinearSrgb(adjusted), 1.0);
        }
        """.trimIndent(),
    )
    shader.setColorUniform("tint", colors.tint.copy(alpha = 1f).toArgb())
    shader.setFloatUniform("limit", colors.clearLuminanceLimit)
    shader.setFloatUniform("direction", if (colors.lightInk) 1f else -1f)
    android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "page").asComposeRenderEffect()
}.getOrNull()

