package com.example.frogreader.ui.reader

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.frogreader.data.parser.EpubArchiveImageRef
import com.example.frogreader.ui.theme.MarkdownCanvasPalette
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val CANVAS_DOUBLE_TAP_MS = 250L
private const val CANVAS_CULL_THRESHOLD = 80

@Composable
internal fun CanvasBoardViewport(
    board: MarkdownCanvas,
    resources: MarkdownCanvasResources,
    colors: ReaderColors,
    camera: CanvasCameraState,
    viewportSize: IntSize,
    selectedNodeId: String?,
    onSingleTapNode: (MarkdownCanvasNode?) -> Unit,
    onDoubleTapNode: (MarkdownCanvasNode?) -> Unit,
) {
    val palette = colors.canvasPalette
    val density = LocalDensity.current.density
    val doubleTapSlopPx = with(LocalDensity.current) { 48.dp.toPx() }
    val scope = rememberCoroutineScope()

    val groupNodes = remember(board) { board.nodes.filter { it.type == MarkdownCanvasNodeType.GROUP } }
    val cardNodes = remember(board) { board.nodes.filter { it.type != MarkdownCanvasNodeType.GROUP } }
    val curves = remember(board) { board.edges.map { it to computeCanvasEdgeCurve(it) } }
    val shouldCull = board.nodes.size > CANVAS_CULL_THRESHOLD

    fun hitTest(screenPos: Offset): MarkdownCanvasNode? {
        val wx = (screenPos.x - camera.panX) / (density * camera.zoom)
        val wy = (screenPos.y - camera.panY) / (density * camera.zoom)
        // Top-most non-group cards first
        for (i in cardNodes.indices.reversed()) {
            val n = cardNodes[i]
            if (wx >= n.x && wx <= n.right && wy >= n.y && wy <= n.bottom) return n
        }
        // Then groups (including their floating header pill area just above top-left)
        for (i in groupNodes.indices.reversed()) {
            val g = groupNodes[i]
            val headerTop = if (g.label.isNotBlank()) g.y - (36f / camera.zoom.coerceIn(0.68f, 1.35f)) else g.y.toFloat()
            if (wx >= g.x && wx <= g.right && wy >= headerTop && wy <= g.bottom) return g
        }
        return null
    }

    var lastTapTime by remember { mutableStateOf(0L) }
    var lastTapPos by remember { mutableStateOf(Offset.Zero) }
    var pendingSingleTap by remember { mutableStateOf<Job?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(board, density) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    val downPosition = firstDown.position
                    var moved = false
                    var multiTouch = false
                    var totalDrag = 0f

                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount >= 2) {
                            multiTouch = true
                            moved = true
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = false)
                            if (centroid != Offset.Unspecified) {
                                if (zoomChange != 1f) {
                                    camera.zoomAround(zoomChange, centroid)
                                }
                                if (panChange != Offset.Zero) {
                                    camera.panBy(panChange)
                                }
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        } else if (pressedCount == 1 && !multiTouch) {
                            val panChange = event.calculatePan()
                            if (panChange != Offset.Zero) {
                                totalDrag += panChange.getDistance()
                                if (moved || totalDrag > touchSlop) {
                                    moved = true
                                    camera.panBy(panChange)
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (!moved && !multiTouch) {
                        val now = System.currentTimeMillis()
                        val isDouble = (now - lastTapTime) <= CANVAS_DOUBLE_TAP_MS &&
                            (downPosition - lastTapPos).getDistance() <= doubleTapSlopPx
                        if (isDouble) {
                            pendingSingleTap?.cancel()
                            pendingSingleTap = null
                            lastTapTime = 0L
                            onDoubleTapNode(hitTest(downPosition))
                        } else {
                            lastTapTime = now
                            lastTapPos = downPosition
                            val hit = hitTest(downPosition)
                            pendingSingleTap?.cancel()
                            pendingSingleTap = scope.launch {
                                delay(CANVAS_DOUBLE_TAP_MS)
                                onSingleTapNode(hit)
                            }
                        }
                    }
                }
            },
    ) {
        // Layer 1: Infinite adaptive dot grid
        Canvas(Modifier.fillMaxSize()) {
            drawAdaptiveDotGrid(
                zoom = camera.zoom,
                panX = camera.panX,
                panY = camera.panY,
                dotColor = palette.dot,
            )
        }

        // Layer 2: Group container boxes (in z-order)
        val visibleGroups = if (!shouldCull || viewportSize.width <= 0) {
            groupNodes
        } else {
            cullNodes(groupNodes, camera, viewportSize, density, extraTop = 64f)
        }
        visibleGroups.forEach { group ->
            CanvasWorldNodeSlot(
                node = group,
                camera = camera,
                density = density,
            ) {
                CanvasGroupBox(
                    node = group,
                    backgroundRef = resources.groupBackgroundsByNodeId[group.id],
                    palette = palette,
                    selected = selectedNodeId == group.id,
                    selectionAccent = colors.accent,
                )
            }
        }

        // Layer 3: Smooth cubic Bézier edges + filled arrowheads
        Canvas(Modifier.fillMaxSize()) {
            val z = camera.zoom
            val px = camera.panX
            val py = camera.panY
            val strokePx = (2.2f * density * z).coerceIn(1.3.dp.toPx(), 4.5.dp.toPx())
            val arrowLen = (11f * density * z).coerceIn(7.dp.toPx(), 18.dp.toPx())
            val arrowHalfW = arrowLen * 0.44f

            fun toScreen(world: Offset) = Offset(world.x * density * z + px, world.y * density * z + py)

            curves.forEach { (edge, curve) ->
                val edgeColor = resolveCanvasAccent(edge.color, palette) ?: palette.edge
                val s0 = toScreen(curve.start)
                val c1 = toScreen(curve.control1)
                val c2 = toScreen(curve.control2)
                val s3 = toScreen(curve.end)

                // Shorten endpoints slightly so thick stroke ends cleanly inside filled arrowhead
                val startDir = normalizedDirection(c1 - s0, curve.startSide.outwardNormal())
                val endDir = normalizedDirection(s3 - c2, -curve.endSide.outwardNormal())
                val drawStart = if (edge.fromArrow) s0 + startDir * (arrowLen * 0.72f) else s0
                val drawEnd = if (edge.toArrow) s3 - endDir * (arrowLen * 0.72f) else s3

                val path = Path().apply {
                    moveTo(drawStart.x, drawStart.y)
                    cubicTo(c1.x, c1.y, c2.x, c2.y, drawEnd.x, drawEnd.y)
                }
                drawPath(
                    path = path,
                    color = edgeColor,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                if (edge.toArrow) {
                    drawFilledArrowhead(tip = s3, direction = endDir, length = arrowLen, halfWidth = arrowHalfW, color = edgeColor)
                }
                if (edge.fromArrow) {
                    drawFilledArrowhead(tip = s0, direction = -startDir, length = arrowLen, halfWidth = arrowHalfW, color = edgeColor)
                }
            }
        }

        // Layer 4: Non-group cards (text, file, link) in z-order
        val visibleCards = if (!shouldCull || viewportSize.width <= 0) {
            cardNodes
        } else {
            cullNodes(cardNodes, camera, viewportSize, density, extraTop = 0f)
        }
        visibleCards.forEach { node ->
            CanvasWorldNodeSlot(
                node = node,
                camera = camera,
                density = density,
            ) {
                CanvasCardBox(
                    node = node,
                    resources = resources,
                    colors = colors,
                    selected = selectedNodeId == node.id,
                )
            }
        }

        // Layer 5: Floating Group header pills (strictly ABOVE group top borders, never covered by children)
        visibleGroups.forEach { group ->
            if (group.label.isNotBlank()) {
                CanvasGroupLabelSlot(
                    group = group,
                    camera = camera,
                    density = density,
                    palette = palette,
                )
            }
        }

        // Layer 6: Centered Edge label pills
        curves.forEach { (edge, curve) ->
            val label = edge.label ?: return@forEach
            CanvasEdgeLabelSlot(
                label = label,
                edgeColor = resolveCanvasAccent(edge.color, palette),
                midpoint = curve.midpoint,
                camera = camera,
                density = density,
                palette = palette,
            )
        }
    }
}

private fun cullNodes(
    nodes: List<MarkdownCanvasNode>,
    camera: CanvasCameraState,
    viewportSize: IntSize,
    density: Float,
    extraTop: Float,
): List<MarkdownCanvasNode> {
    val scale = density * camera.zoom
    if (scale <= 0f) return nodes
    val pad = 160f / scale
    val minX = (-camera.panX / scale) - pad
    val minY = (-camera.panY / scale) - pad
    val maxX = ((viewportSize.width - camera.panX) / scale) + pad
    val maxY = ((viewportSize.height - camera.panY) / scale) + pad
    return nodes.filter { n ->
        n.right >= minX && n.x <= maxX && n.bottom >= minY && (n.y - extraTop) <= maxY
    }
}

private fun DrawScope.drawAdaptiveDotGrid(
    zoom: Float,
    panX: Float,
    panY: Float,
    dotColor: Color,
) {
    var step = 24f * density * zoom
    if (step <= 0.1f) return
    val minStep = 16.dp.toPx()
    while (step < minStep) step *= 2f
    val maxStep = 64.dp.toPx()
    while (step > maxStep) step /= 2f

    val radius = (1.35.dp.toPx() * zoom.coerceIn(0.75f, 1.35f)).coerceIn(1.dp.toPx(), 2.2.dp.toPx())
    val startX = ((panX % step) + step) % step
    val startY = ((panY % step) + step) % step
    val cols = ceil((size.width - startX) / step).toInt().coerceAtMost(200)
    val rows = ceil((size.height - startY) / step).toInt().coerceAtMost(200)
    if (cols <= 0 || rows <= 0) return

    val points = ArrayList<Offset>(cols * rows)
    for (r in 0..rows) {
        val y = startY + r * step
        if (y > size.height + radius) break
        for (c in 0..cols) {
            val x = startX + c * step
            if (x > size.width + radius) break
            points += Offset(x, y)
        }
    }
    if (points.isNotEmpty()) {
        drawPoints(
            points = points,
            pointMode = PointMode.Points,
            color = dotColor,
            strokeWidth = radius * 2f,
            cap = StrokeCap.Round,
        )
    }
}

private fun normalizedDirection(vector: Offset, fallback: Offset): Offset {
    val len = hypot(vector.x.toDouble(), vector.y.toDouble()).toFloat()
    return if (len > 0.001f) Offset(vector.x / len, vector.y / len) else fallback
}

private fun DrawScope.drawFilledArrowhead(
    tip: Offset,
    direction: Offset,
    length: Float,
    halfWidth: Float,
    color: Color,
) {
    val perp = Offset(-direction.y, direction.x)
    val base = tip - direction * length
    val notch = tip - direction * (length * 0.78f)
    val left = base + perp * halfWidth
    val right = base - perp * halfWidth
    val arrowPath = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(left.x, left.y)
        lineTo(notch.x, notch.y)
        lineTo(right.x, right.y)
        close()
    }
    drawPath(arrowPath, color = color)
}

/**
 * Measures a node at its exact Obsidian world dimensions (`width.dp × height.dp`) regardless of
 * screen size and positions/scales it in the placement layer without recomposing card content.
 */
@Composable
private fun CanvasWorldNodeSlot(
    node: MarkdownCanvasNode,
    camera: CanvasCameraState,
    density: Float,
    content: @Composable () -> Unit,
) {
    val widthPx = (node.width * density).roundToInt().coerceAtLeast(1)
    val heightPx = (node.height * density).roundToInt().coerceAtLeast(1)
    Layout(content = content) { measurables, _ ->
        val placeable = measurables.first().measure(Constraints.fixed(widthPx, heightPx))
        layout(0, 0) {
            placeable.placeWithLayer(0, 0) {
                val z = camera.zoom
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = z
                scaleY = z
                translationX = node.x * density * z + camera.panX
                translationY = node.y * density * z + camera.panY
            }
        }
    }
}

@Composable
private fun CanvasGroupLabelSlot(
    group: MarkdownCanvasNode,
    camera: CanvasCameraState,
    density: Float,
    palette: MarkdownCanvasPalette,
) {
    val accent = resolveCanvasAccent(group.color, palette)
    val fill = palette.tinted(palette.group, accent)
    val gapPx = with(LocalDensity.current) { 6.dp.toPx() }
    val maxPillWidthPx = (maxOf(group.width * density, 180f * density)).roundToInt()

    Layout(
        content = {
            Box(
                modifier = Modifier
                    .background(fill, RoundedCornerShape(10.dp))
                    .padding(horizontal = 11.dp, vertical = 5.dp),
            ) {
                Text(
                    text = group.label,
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(textDirection = TextDirection.ContentOrLtr,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
            }
        },
    ) { measurables, _ ->
        val placeable = measurables.first().measure(
            Constraints(minWidth = 0, maxWidth = maxPillWidthPx, minHeight = 0, maxHeight = Constraints.Infinity),
        )
        layout(0, 0) {
            placeable.placeWithLayer(0, 0) {
                val z = camera.zoom
                val labelScale = z.coerceIn(0.68f, 1.35f)
                transformOrigin = TransformOrigin(0f, 1f)
                scaleX = labelScale
                scaleY = labelScale
                translationX = group.x * density * z + camera.panX
                translationY = group.y * density * z + camera.panY - placeable.height - gapPx
            }
        }
    }
}

@Composable
private fun CanvasEdgeLabelSlot(
    label: String,
    edgeColor: Color?,
    midpoint: Offset,
    camera: CanvasCameraState,
    density: Float,
    palette: MarkdownCanvasPalette,
) {
    val fill = palette.tinted(palette.card, edgeColor)
    val maxPillWidthPx = (220f * density).roundToInt()

    Layout(
        content = {
            Box(
                modifier = Modifier
                    .background(fill, RoundedCornerShape(8.dp))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = label,
                    color = palette.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(textDirection = TextDirection.ContentOrLtr,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
            }
        },
    ) { measurables, _ ->
        val placeable = measurables.first().measure(
            Constraints(minWidth = 0, maxWidth = maxPillWidthPx, minHeight = 0, maxHeight = Constraints.Infinity),
        )
        layout(0, 0) {
            placeable.placeWithLayer(0, 0) {
                val z = camera.zoom
                val labelScale = z.coerceIn(0.62f, 1.2f)
                transformOrigin = TransformOrigin(0.5f, 0.5f)
                scaleX = labelScale
                scaleY = labelScale
                translationX = midpoint.x * density * z + camera.panX - placeable.width / 2f
                translationY = midpoint.y * density * z + camera.panY - placeable.height / 2f
            }
        }
    }
}

@Composable
private fun CanvasGroupBox(
    node: MarkdownCanvasNode,
    backgroundRef: String?,
    palette: MarkdownCanvasPalette,
    selected: Boolean,
    selectionAccent: Color,
) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(palette.groupFill(resolveCanvasAccent(node.color, palette)))
            .chosenOutline(selected, selectionAccent, shape),
    ) {
        if (backgroundRef != null) {
            if (node.backgroundStyle == MarkdownCanvasBackgroundStyle.REPEAT) {
                RepeatedArchiveImage(backgroundRef, Modifier.fillMaxSize())
            } else {
                val scale = if (node.backgroundStyle == MarkdownCanvasBackgroundStyle.RATIO) {
                    ContentScale.Fit
                } else {
                    ContentScale.Crop
                }
                AsyncImage(
                    model = rememberReaderImageRequest(backgroundRef, 1200, 1200),
                    contentDescription = null,
                    contentScale = scale,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun RepeatedArchiveImage(imageRef: String, modifier: Modifier) {
    var bitmap by remember(imageRef) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(imageRef) {
        bitmap = withContext(Dispatchers.IO) {
            val parsed = EpubArchiveImageRef.parse(imageRef) ?: return@withContext null
            runCatching {
                val bytes = EpubArchiveImageRef.readBytes(parsed) ?: return@runCatching null
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }
    val tile = bitmap
    if (tile != null) {
        val brush = remember(tile) { ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated)) }
        Canvas(modifier) { drawRect(brush) }
    } else {
        AsyncImage(
            model = rememberReaderImageRequest(imageRef, 800, 800),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    }
}

/** Only the card in hand has an outline. */
internal fun Modifier.chosenOutline(chosen: Boolean, color: Color, shape: Shape): Modifier = if (chosen) border(2.5.dp, color, shape) else this

internal fun resolveCanvasAccent(color: MarkdownCanvasColor?, palette: MarkdownCanvasPalette): Color? = when (color) {
    is MarkdownCanvasColor.Preset -> palette.presetColors[color.index]
    is MarkdownCanvasColor.Hex -> Color(color.argb)
    null -> null
}
