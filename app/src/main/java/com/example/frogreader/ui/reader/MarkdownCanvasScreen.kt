package com.example.frogreader.ui.reader

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import coil3.compose.AsyncImage
import com.example.frogreader.R
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.parser.EpubArchiveImageRef
import com.example.frogreader.data.parser.MarkdownBundleArchive
import com.example.frogreader.data.parser.MarkdownBundleFileKind
import com.example.frogreader.data.parser.encodeMarkdownBundleAttachment
import com.example.frogreader.data.parser.markdownBundleLinkSource
import com.example.frogreader.data.parser.readBytesBounded
import com.example.frogreader.ui.library.formatFileSize
import com.example.frogreader.ui.library.openMarkdownBundleExternalEntry
import com.example.frogreader.ui.theme.MarkdownCanvasPalette
import com.example.frogreader.ui.theme.floatingSurface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val CANVAS_DOUBLE_TAP_MS = 250L
private const val CANVAS_CULL_THRESHOLD = 80

private data class LoadedMarkdownCanvas(
    val board: MarkdownCanvas,
    val resources: MarkdownCanvasResources,
)

@Stable
private class CanvasCameraState {
    var zoom by mutableFloatStateOf(1f)
    var panX by mutableFloatStateOf(0f)
    var panY by mutableFloatStateOf(0f)
    var minZoom by mutableFloatStateOf(0.08f)
    var maxZoom by mutableFloatStateOf(2.5f)
    var initialized by mutableStateOf(false)
    private var animationJob: Job? = null

    fun cancelAnimation() {
        animationJob?.cancel()
        animationJob = null
    }

    fun snapTo(targetZoom: Float, targetPanX: Float, targetPanY: Float) {
        cancelAnimation()
        zoom = targetZoom.coerceIn(minZoom, maxZoom)
        panX = targetPanX
        panY = targetPanY
        initialized = true
    }

    fun animateTo(
        scope: kotlinx.coroutines.CoroutineScope,
        targetZoom: Float,
        targetPanX: Float,
        targetPanY: Float,
    ) {
        cancelAnimation()
        val startZoom = zoom
        val startPanX = panX
        val startPanY = panY
        val clampedZoom = targetZoom.coerceIn(minZoom, maxZoom)
        animationJob = scope.launch {
            val anim = Animatable(0f)
            anim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            ) {
                val t = value
                zoom = startZoom + (clampedZoom - startZoom) * t
                panX = startPanX + (targetPanX - startPanX) * t
                panY = startPanY + (targetPanY - startPanY) * t
            }
            initialized = true
        }
    }

    fun zoomAround(factor: Float, pivot: Offset) {
        cancelAnimation()
        val oldZoom = zoom
        val newZoom = (oldZoom * factor).coerceIn(minZoom, maxZoom)
        val ratio = newZoom / oldZoom
        panX = pivot.x - (pivot.x - panX) * ratio
        panY = pivot.y - (pivot.y - panY) * ratio
        zoom = newZoom
    }

    fun animateZoomAround(scope: kotlinx.coroutines.CoroutineScope, factor: Float, pivot: Offset) {
        val oldZoom = zoom
        val newZoom = (oldZoom * factor).coerceIn(minZoom, maxZoom)
        val ratio = newZoom / oldZoom
        val targetPanX = pivot.x - (pivot.x - panX) * ratio
        val targetPanY = pivot.y - (pivot.y - panY) * ratio
        animateTo(scope, newZoom, targetPanX, targetPanY)
    }

    fun panBy(delta: Offset) {
        cancelAnimation()
        panX += delta.x
        panY += delta.y
    }
}

private data class CanvasWorldBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(1f)
    val height: Float get() = (bottom - top).coerceAtLeast(1f)
}

private fun computeCanvasWorldBounds(board: MarkdownCanvas): CanvasWorldBounds {
    val left = board.nodes.minOf { it.x.toFloat() }
    val top = board.nodes.minOf { node ->
        if (node.type == MarkdownCanvasNodeType.GROUP && node.label.isNotBlank()) node.y - 44f else node.y.toFloat()
    }
    val right = board.nodes.maxOf { (it.x + it.width).toFloat() }
    val bottom = board.nodes.maxOf { (it.y + it.height).toFloat() }
    return CanvasWorldBounds(left, top, right, bottom)
}

private fun fitTargetForBounds(
    bounds: CanvasWorldBounds,
    viewport: IntSize,
    density: Float,
    paddingHorizontalPx: Float,
    paddingTopPx: Float,
    paddingBottomPx: Float,
    maxFitZoom: Float = 1.15f,
): Triple<Float, Float, Float> {
    val availW = (viewport.width - paddingHorizontalPx * 2f).coerceAtLeast(64f)
    val availH = (viewport.height - paddingTopPx - paddingBottomPx).coerceAtLeast(64f)
    val contentW = bounds.width * density
    val contentH = bounds.height * density
    val targetZoom = minOf(availW / contentW, availH / contentH).coerceIn(0.05f, maxFitZoom)
    val scaledW = contentW * targetZoom
    val scaledH = contentH * targetZoom
    val panX = paddingHorizontalPx + (availW - scaledW) / 2f - bounds.left * density * targetZoom
    val panY = paddingTopPx + (availH - scaledH) / 2f - bounds.top * density * targetZoom
    return Triple(targetZoom, panX, panY)
}

/**
 * Full-screen read-only Obsidian JSON Canvas 1.0 viewer (mirrors [MarkdownBundlePdfScreen]).
 */
@Composable
internal fun MarkdownCanvasScreen(
    target: String,
    book: Book,
    repository: BookRepository,
    colors: ReaderColors,
    onBack: () -> Unit,
    onOpenNote: ((notePath: String, canvasTarget: String) -> Unit)? = null,
) {
    Dialog(
        onDismissRequest = onBack,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        MarkdownCanvasScreenContent(
            target = target,
            book = book,
            repository = repository,
            colors = colors,
            onBack = onBack,
            onOpenNote = onOpenNote,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MarkdownCanvasScreenContent(
    target: String,
    book: Book,
    repository: BookRepository,
    colors: ReaderColors,
    onBack: () -> Unit,
    onOpenNote: ((notePath: String, canvasTarget: String) -> Unit)?,
) {
    val activityContext = LocalContext.current
    val (canvasPath) = remember(target) { markdownBundleLinkSource(target, "") }
    val title = remember(canvasPath) {
        canvasPath.substringAfterLast('/')
            .removeSuffix(".canvas")
            .ifBlank { canvasPath.substringAfterLast('/') }
    }

    var loaded by remember(book.id, target) { mutableStateOf<LoadedMarkdownCanvas?>(null) }
    var failed by remember(book.id, target) { mutableStateOf(false) }

    LaunchedEffect(book.id, target) {
        loaded = null
        failed = false
        try {
            val board = repository.withMarkdownBundleAttachment(book, target) { file ->
                withContext(Dispatchers.IO) {
                    val raw = file.inputStream().use {
                        it.readBytesBounded(MAX_CANVAS_BYTES.toLong(), "Markdown canvas")
                    }.decodeToString(throwOnInvalidSequence = true)
                    parseMarkdownCanvas(raw)
                }
            }
            val resources = loadMarkdownCanvasResources(book, target, board, repository)
            loaded = LoadedMarkdownCanvas(board, resources)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }

    val view = LocalView.current
    val palette = colors.canvasPalette
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = colors.chrome.luminance() > colors.onChrome.luminance()
            isAppearanceLightNavigationBars = palette.boardBackground.luminance() > colors.text.luminance()
        }
    }

    val scope = rememberCoroutineScope()
    val camera = remember(book.id, target) { CanvasCameraState() }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var selectedNodeId by remember(book.id, target) { mutableStateOf<String?>(null) }
    var inspectedNode by remember(book.id, target) { mutableStateOf<MarkdownCanvasNode?>(null) }
    var searchOpen by remember(book.id, target) { mutableStateOf(false) }
    var nestedAttachment by remember(book.id, target) { mutableStateOf<MarkdownBundleAttachment?>(null) }

    val density = LocalDensity.current.density
    val padH = with(LocalDensity.current) { 24.dp.toPx() }
    val padTop = with(LocalDensity.current) { 28.dp.toPx() }
    val padBottom = with(LocalDensity.current) { 84.dp.toPx() }

    val board = loaded?.board
    val resources = loaded?.resources
    val worldBounds = remember(board) {
        if (board != null && board.nodes.isNotEmpty()) computeCanvasWorldBounds(board) else null
    }

    fun fitAll(animate: Boolean) {
        val bounds = worldBounds ?: return
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return
        val (fitZ, fitX, fitY) = fitTargetForBounds(bounds, viewportSize, density, padH, padTop, padBottom)
        camera.minZoom = minOf(fitZ * 0.55f, 0.08f)
        camera.maxZoom = maxOf(2.5f, fitZ * 4f)
        if (animate) {
            camera.animateTo(scope, fitZ, fitX, fitY)
        } else {
            camera.snapTo(fitZ, fitX, fitY)
        }
    }

    fun focusNode(node: MarkdownCanvasNode) {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return
        val topExtra = if (node.type == MarkdownCanvasNodeType.GROUP && node.label.isNotBlank()) 44f else 0f
        val nodeBounds = CanvasWorldBounds(
            left = node.x.toFloat(),
            top = node.y - topExtra,
            right = (node.x + node.width).toFloat(),
            bottom = (node.y + node.height).toFloat(),
        )
        val (targetZ, targetX, targetY) = fitTargetForBounds(
            bounds = nodeBounds,
            viewport = viewportSize,
            density = density,
            paddingHorizontalPx = padH,
            paddingTopPx = padTop,
            paddingBottomPx = padBottom,
            maxFitZoom = 1.35f,
        )
        selectedNodeId = node.id
        camera.animateTo(scope, targetZ, targetX, targetY)
    }

    LaunchedEffect(worldBounds, viewportSize) {
        if (worldBounds != null && viewportSize.width > 0 && viewportSize.height > 0 && !camera.initialized) {
            fitAll(animate = false)
        }
    }

    BackHandler(enabled = inspectedNode != null || searchOpen) {
        when {
            inspectedNode != null -> inspectedNode = null
            searchOpen -> searchOpen = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.boardBackground),
    ) {
        // Top App Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.chrome)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 6.dp),
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.reader_back),
                        tint = colors.onChrome,
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 8.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onChrome,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (board != null && board.nodes.isNotEmpty()) {
                        val cardCount = board.nodes.count { it.type != MarkdownCanvasNodeType.GROUP }
                        val cardsText = pluralStringResource(R.plurals.reader_bundle_canvas_card_count, cardCount, cardCount)
                        val subtitle = if (board.edges.isNotEmpty()) {
                            val edgesText = pluralStringResource(
                                R.plurals.reader_bundle_canvas_edge_count,
                                board.edges.size,
                                board.edges.size,
                            )
                            "$cardsText · $edgesText"
                        } else {
                            cardsText
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onChromeVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (board != null && board.nodes.isNotEmpty()) {
                    IconButton(onClick = { searchOpen = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = stringResource(R.string.reader_bundle_canvas_search),
                            tint = colors.onChrome,
                        )
                    }
                    IconButton(onClick = { fitAll(animate = true) }) {
                        Icon(
                            imageVector = Icons.Rounded.FitScreen,
                            contentDescription = stringResource(R.string.reader_bundle_canvas_fit),
                            tint = colors.onChrome,
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 0.75.dp, color = palette.cardBorder.copy(alpha = 0.65f))
        }

        // Main infinite canvas area
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clipToBounds()
                .onSizeChanged { viewportSize = it },
        ) {
            when {
                failed -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.reader_bundle_attachment_error),
                            color = colors.text,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                board == null || resources == null -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.accent)
                    }
                }

                board.nodes.isEmpty() -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.reader_bundle_canvas_empty),
                            color = colors.secondaryText,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                else -> {
                    CanvasBoardViewport(
                        board = board,
                        resources = resources,
                        colors = colors,
                        camera = camera,
                        viewportSize = viewportSize,
                        selectedNodeId = selectedNodeId,
                        onSingleTapNode = { node ->
                            selectedNodeId = node?.id
                            if (node != null) inspectedNode = node
                        },
                        onDoubleTapNode = { node ->
                            if (node == null) {
                                fitAll(animate = true)
                            } else {
                                val targetCheckZoom = minOf(
                                    (viewportSize.width - padH * 2f) / (node.width * density),
                                    (viewportSize.height - padTop - padBottom) / (node.height * density),
                                ).coerceIn(0.05f, 1.35f)
                                if (abs(camera.zoom - targetCheckZoom) < 0.14f && selectedNodeId == node.id) {
                                    fitAll(animate = true)
                                } else {
                                    focusNode(node)
                                }
                            }
                        },
                    )

                    // Floating zoom & fit pill at bottom-end
                    CanvasZoomControls(
                        zoomPercent = (camera.zoom * 100f).roundToInt().coerceAtLeast(1),
                        canZoomOut = camera.zoom > camera.minZoom * 1.02f,
                        canZoomIn = camera.zoom < camera.maxZoom * 0.98f,
                        colors = colors,
                        onZoomOut = {
                            val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                            camera.animateZoomAround(scope, 1f / 1.4f, center)
                        },
                        onZoomIn = {
                            val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                            camera.animateZoomAround(scope, 1.4f, center)
                        },
                        onResetFit = { fitAll(animate = true) },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(end = 14.dp, bottom = 14.dp),
                    )
                }
            }
        }
    }

    // Card / node detail reader bottom sheet
    val currentInspected = inspectedNode
    if (currentInspected != null && resources != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { inspectedNode = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.floatingSurface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
        ) {
            CanvasNodeDetailSheet(
                node = currentInspected,
                resources = resources,
                colors = colors,
                canOpenNoteInReader = onOpenNote != null,
                onFocusOnBoard = {
                    inspectedNode = null
                    focusNode(currentInspected)
                },
                onOpenNoteInReader = { notePath ->
                    inspectedNode = null
                    onOpenNote?.invoke(notePath, target)
                },
                onOpenNativeAttachment = { attachment ->
                    inspectedNode = null
                    nestedAttachment = attachment
                },
                onOpenExternalFile = { path, kind ->
                    scope.launch {
                        openMarkdownBundleExternalEntry(
                            context = activityContext,
                            repository = repository,
                            book = book,
                            path = path,
                            kind = kind,
                        )
                    }
                },
                onOpenExternalUrl = { url ->
                    runCatching {
                        activityContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }.onFailure { err ->
                        if (err is ActivityNotFoundException) {
                            Toast.makeText(activityContext, R.string.markdown_bundle_no_app_for_file, Toast.LENGTH_SHORT).show()
                        }
                    }
                },
            )
        }
    }

    // Search / outline bottom sheet for jumping to cards on large canvases
    if (searchOpen && board != null && resources != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { searchOpen = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.floatingSurface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
        ) {
            CanvasSearchSheet(
                board = board,
                resources = resources,
                colors = colors,
                onSelectNode = { node ->
                    searchOpen = false
                    focusNode(node)
                },
            )
        }
    }

    // Nested native PDF / Canvas / Base attachment opened from a file node inside this canvas
    nestedAttachment?.let { nested ->
        MarkdownBundleAttachmentDialog(
            attachment = nested,
            book = book,
            repository = repository,
            colors = colors,
            onDismiss = { nestedAttachment = null },
            onOpenNote = onOpenNote?.let { opener ->
                { path, nestedCanvasTarget ->
                    nestedAttachment = null
                    opener(path, nestedCanvasTarget)
                }
            },
        )
    }
}

@Composable
private fun CanvasBoardViewport(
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
                dotColor = palette.dotColor,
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
                val edgeColor = resolveCanvasAccent(edge.color, palette) ?: palette.edgeDefault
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
    val pillBg = if (accent != null) {
        accent.copy(alpha = 0.16f).compositeOver(palette.groupLabelBackground)
    } else {
        palette.groupLabelBackground
    }
    val pillBorder = accent?.copy(alpha = 0.55f) ?: palette.groupBorder
    val gapPx = with(LocalDensity.current) { 6.dp.toPx() }
    val maxPillWidthPx = (maxOf(group.width * density, 180f * density)).roundToInt()

    Layout(
        content = {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(pillBg)
                    .border(1.dp, pillBorder, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = group.label,
                    color = palette.groupLabelText,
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
    val border = edgeColor?.copy(alpha = 0.55f) ?: palette.edgeLabelBorder
    val maxPillWidthPx = (220f * density).roundToInt()

    Layout(
        content = {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.edgeLabelBackground)
                    .border(1.dp, border, RoundedCornerShape(6.dp))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Text(
                    text = label,
                    color = palette.edgeLabelText,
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
    val shape = RoundedCornerShape(14.dp)
    val accent = resolveCanvasAccent(node.color, palette)
    val fill = if (accent != null) {
        accent.copy(alpha = 0.08f).compositeOver(palette.groupBackground)
    } else {
        palette.groupBackground
    }
    val borderColor = when {
        selected -> selectionAccent
        accent != null -> accent.copy(alpha = 0.55f)
        else -> palette.groupBorder
    }
    val borderWidth = if (selected) 2.5.dp else 1.5.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(fill)
            .border(borderWidth, borderColor, shape),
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

@Composable
private fun CanvasCardBox(
    node: MarkdownCanvasNode,
    resources: MarkdownCanvasResources,
    colors: ReaderColors,
    selected: Boolean,
) {
    val palette = colors.canvasPalette
    val shape = RoundedCornerShape(10.dp)
    val accent = resolveCanvasAccent(node.color, palette)
    val cardFill = if (accent != null) {
        accent.copy(alpha = 0.08f).compositeOver(palette.cardBackground)
    } else {
        palette.cardBackground
    }
    val headerFill = if (accent != null) {
        accent.copy(alpha = 0.14f).compositeOver(palette.cardHeaderBackground)
    } else {
        palette.cardHeaderBackground
    }
    val borderColor = when {
        selected -> colors.accent
        accent != null -> accent.copy(alpha = 0.72f)
        else -> palette.cardBorder
    }
    val borderWidth = if (selected) 2.5.dp else 1.5.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(cardFill)
            .border(borderWidth, borderColor, shape),
    ) {
        when (node.type) {
            MarkdownCanvasNodeType.TEXT -> {
                val blocks = resources.textBlocksByNodeId[node.id].orEmpty()
                Box(Modifier.fillMaxSize()) {
                    if (blocks.isNotEmpty()) {
                        CanvasMarkdownContent(
                            blocks = blocks,
                            colors = colors,
                            inlineImageRefs = resources.inlineImageRefs,
                            compact = true,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(14.dp),
                        )
                    } else if (node.text.isNotBlank()) {
                        Text(
                            text = node.text,
                            color = colors.text,
                            style = TextStyle(textDirection = TextDirection.ContentOrLtr, fontSize = 13.5.sp, lineHeight = 19.sp),
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                    // Subtle bottom fade when card height is limited
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(18.dp)
                            .background(Brush.verticalGradient(listOf(Color.Transparent, cardFill))),
                    )
                }
            }

            MarkdownCanvasNodeType.FILE -> {
                when (val resolved = resources.filesByNodeId[node.id]) {
                    is CanvasResolvedFile.Note -> {
                        Column(Modifier.fillMaxSize()) {
                            // Subtle Obsidian-style note title bar
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(headerFill)
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = accent ?: colors.secondaryText,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = resolved.displayTitle,
                                    color = colors.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(textDirection = TextDirection.ContentOrLtr,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                if (!resolved.subpath.isNullOrBlank()) {
                                    Text(
                                        text = resolved.subpath,
                                        color = colors.secondaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(textDirection = TextDirection.ContentOrLtr, fontSize = 11.sp),
                                        modifier = Modifier.widthIn(max = 96.dp),
                                    )
                                }
                            }
                            HorizontalDivider(thickness = 0.75.dp, color = palette.cardBorder.copy(alpha = 0.7f))
                            Box(Modifier.fillMaxWidth().weight(1f)) {
                                if (resolved.blocks.isNotEmpty()) {
                                    CanvasMarkdownContent(
                                        blocks = resolved.blocks,
                                        colors = colors,
                                        inlineImageRefs = resources.inlineImageRefs,
                                        compact = true,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                    )
                                } else {
                                    Text(
                                        text = resolved.displayTitle,
                                        color = colors.secondaryText,
                                        style = TextStyle(textDirection = TextDirection.ContentOrLtr, fontSize = 13.sp),
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                                Box(
                                    Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(20.dp)
                                        .background(Brush.verticalGradient(listOf(Color.Transparent, cardFill))),
                                )
                            }
                        }
                    }

                    is CanvasResolvedFile.Image -> {
                        AsyncImage(
                            model = rememberReaderImageRequest(resolved.imageRef, 1200, 1200),
                            contentDescription = resolved.displayName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    is CanvasResolvedFile.Attachment -> {
                        CanvasAttachmentFileCard(
                            name = resolved.displayName,
                            subtitle = buildString {
                                resolved.folderHint?.let { append(it).append(" · ") }
                                append(formatFileSize(resolved.sizeBytes))
                            },
                            icon = canvasFileKindIcon(resolved.kind),
                            tint = accent ?: colors.accent,
                            colors = colors,
                        )
                    }

                    is CanvasResolvedFile.Missing, null -> {
                        val name = (resolved as? CanvasResolvedFile.Missing)?.displayName
                            ?: node.file?.substringAfterLast('/')?.removeSuffix(".md")
                            ?: node.label
                        CanvasAttachmentFileCard(
                            name = name,
                            subtitle = stringResource(R.string.reader_bundle_canvas_missing_file),
                            icon = Icons.Rounded.BrokenImage,
                            tint = colors.secondaryText,
                            colors = colors,
                        )
                    }
                }
            }

            MarkdownCanvasNodeType.LINK -> {
                val url = node.url ?: node.label
                val host = remember(url) {
                    runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull().orEmpty()
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background((accent ?: colors.accent).copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = null,
                                tint = accent ?: colors.accent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = host.ifBlank { stringResource(R.string.reader_bundle_canvas_link_badge) },
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(textDirection = TextDirection.ContentOrLtr, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                            )
                            Text(
                                text = stringResource(R.string.reader_bundle_canvas_link_badge),
                                color = colors.secondaryText,
                                maxLines = 1,
                                style = TextStyle(textDirection = TextDirection.ContentOrLtr, fontSize = 11.sp),
                            )
                        }
                    }
                    Text(
                        text = url,
                        color = colors.accent,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(textDirection = TextDirection.ContentOrLtr, fontSize = 12.sp, lineHeight = 16.sp),
                    )
                }
            }

            MarkdownCanvasNodeType.GROUP -> Unit
        }
    }
}

@Composable
private fun CanvasAttachmentFileCard(
    name: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    colors: ReaderColors,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = name,
            color = colors.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(textDirection = TextDirection.ContentOrLtr, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
        )
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = subtitle,
                color = colors.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(textDirection = TextDirection.ContentOrLtr, fontSize = 11.5.sp),
            )
        }
    }
}

@Composable
private fun CanvasZoomControls(
    zoomPercent: Int,
    canZoomOut: Boolean,
    canZoomIn: Boolean,
    colors: ReaderColors,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onResetFit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = colors.canvasPalette
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = colors.chrome,
        contentColor = colors.onChrome,
        tonalElevation = 0.dp,
        shadowElevation = 4.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, palette.cardBorder),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            IconButton(
                onClick = onZoomOut,
                enabled = canZoomOut,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = stringResource(R.string.reader_bundle_canvas_zoom_out),
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = "$zoomPercent%",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onChrome,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onResetFit)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
            IconButton(
                onClick = onZoomIn,
                enabled = canZoomIn,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.reader_bundle_canvas_zoom_in),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun CanvasNodeDetailSheet(
    node: MarkdownCanvasNode,
    resources: MarkdownCanvasResources,
    colors: ReaderColors,
    canOpenNoteInReader: Boolean,
    onFocusOnBoard: () -> Unit,
    onOpenNoteInReader: (String) -> Unit,
    onOpenNativeAttachment: (MarkdownBundleAttachment) -> Unit,
    onOpenExternalFile: (String, MarkdownBundleFileKind) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val palette = colors.canvasPalette
    val accent = resolveCanvasAccent(node.color, palette)
    val resolvedFile = if (node.type == MarkdownCanvasNodeType.FILE) resources.filesByNodeId[node.id] else null

    val (sheetTitle, sheetSubtitle, headerIcon) = when (node.type) {
        MarkdownCanvasNodeType.TEXT -> {
            val firstHeading = resources.textBlocksByNodeId[node.id]
                ?.firstOrNull { it is CanvasMarkdownBlock.Heading } as? CanvasMarkdownBlock.Heading
            Triple(
                firstHeading?.text ?: stringResource(R.string.reader_bundle_canvas_text_badge),
                null,
                Icons.Rounded.TextSnippet,
            )
        }

        MarkdownCanvasNodeType.GROUP -> Triple(
            node.label.ifBlank { stringResource(R.string.reader_bundle_canvas_group_badge) },
            stringResource(R.string.reader_bundle_canvas_group_badge),
            Icons.Rounded.FolderOpen,
        )

        MarkdownCanvasNodeType.LINK -> {
            val url = node.url ?: node.label
            val host = runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull().orEmpty()
            Triple(
                host.ifBlank { stringResource(R.string.reader_bundle_canvas_link_badge) },
                url,
                Icons.Rounded.Language,
            )
        }

        MarkdownCanvasNodeType.FILE -> when (resolvedFile) {
            is CanvasResolvedFile.Note -> Triple(
                resolvedFile.displayTitle,
                listOfNotNull(resolvedFile.folderHint, resolvedFile.subpath).joinToString(" · ").takeIf { it.isNotEmpty() },
                Icons.Rounded.Description,
            )

            is CanvasResolvedFile.Image -> Triple(
                resolvedFile.displayName,
                resolvedFile.archivePath.substringBeforeLast('/', "").takeIf { it.isNotEmpty() },
                Icons.Rounded.Image,
            )

            is CanvasResolvedFile.Attachment -> Triple(
                resolvedFile.displayName,
                listOfNotNull(resolvedFile.folderHint, formatFileSize(resolvedFile.sizeBytes)).joinToString(" · "),
                canvasFileKindIcon(resolvedFile.kind),
            )

            is CanvasResolvedFile.Missing, null -> Triple(
                node.file?.substringAfterLast('/') ?: node.label,
                stringResource(R.string.reader_bundle_canvas_missing_file),
                Icons.Rounded.BrokenImage,
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background((accent ?: colors.accent).copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = headerIcon,
                    contentDescription = null,
                    tint = accent ?: colors.accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = sheetTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!sheetSubtitle.isNullOrBlank()) {
                    Text(
                        text = sheetSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onFocusOnBoard) {
                Icon(
                    imageVector = Icons.Rounded.CenterFocusStrong,
                    contentDescription = stringResource(R.string.reader_bundle_canvas_focus),
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = palette.cardBorder.copy(alpha = 0.65f))
        Spacer(Modifier.height(12.dp))

        when (node.type) {
            MarkdownCanvasNodeType.TEXT -> {
                val blocks = resources.textBlocksByNodeId[node.id].orEmpty()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (blocks.isNotEmpty()) {
                        CanvasMarkdownContent(
                            blocks = blocks,
                            colors = colors,
                            inlineImageRefs = resources.inlineImageRefs,
                            compact = false,
                        )
                    } else {
                        Text(node.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            MarkdownCanvasNodeType.FILE -> when (resolvedFile) {
                is CanvasResolvedFile.Note -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        if (resolvedFile.blocks.isNotEmpty()) {
                            CanvasMarkdownContent(
                                blocks = resolvedFile.blocks,
                                colors = colors,
                                inlineImageRefs = resources.inlineImageRefs,
                                compact = false,
                            )
                        } else {
                            Text(
                                text = resolvedFile.markdown.ifBlank { resolvedFile.displayTitle },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    if (canOpenNoteInReader) {
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = { onOpenNoteInReader(resolvedFile.archivePath) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Text(stringResource(R.string.reader_bundle_canvas_open_note))
                        }
                    }
                }

                is CanvasResolvedFile.Image -> {
                    AsyncImage(
                        model = rememberReaderImageRequest(resolvedFile.imageRef, 1600, 1600),
                        contentDescription = resolvedFile.displayName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 380.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                    Spacer(Modifier.height(14.dp))
                    OutlinedButton(
                        onClick = { onOpenExternalFile(resolvedFile.archivePath, MarkdownBundleFileKind.IMAGE) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.markdown_bundle_open_with))
                    }
                }

                is CanvasResolvedFile.Attachment -> {
                    val nativeKind = when (resolvedFile.kind) {
                        MarkdownBundleFileKind.PDF -> MarkdownBundleAttachmentKind.PDF
                        MarkdownBundleFileKind.CANVAS -> MarkdownBundleAttachmentKind.CANVAS
                        MarkdownBundleFileKind.BASE -> MarkdownBundleAttachmentKind.BASE
                        else -> null
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (nativeKind != null) {
                            Button(
                                onClick = {
                                    val encoded = encodeMarkdownBundleAttachment(
                                        MarkdownBundleArchive.Destination(
                                            resolvedFile.archivePath,
                                            node.subpath?.removePrefix("#").orEmpty(),
                                        ),
                                    )
                                    onOpenNativeAttachment(MarkdownBundleAttachment(nativeKind, encoded))
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(R.string.reader_bundle_canvas_open_file))
                            }
                        }
                        OutlinedButton(
                            onClick = { onOpenExternalFile(resolvedFile.archivePath, resolvedFile.kind) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.markdown_bundle_open_with))
                        }
                    }
                }

                is CanvasResolvedFile.Missing, null -> {
                    Text(
                        text = node.file ?: node.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            MarkdownCanvasNodeType.LINK -> {
                val url = node.url ?: node.label
                Text(
                    text = url,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.accent,
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { onOpenExternalUrl(url) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.reader_bundle_canvas_open_link))
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Canvas link", url)))
                            }
                        },
                    ) {
                        Icon(Icons.Rounded.ContentCopy, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.reader_bundle_canvas_copy_link))
                    }
                }
            }

            MarkdownCanvasNodeType.GROUP -> {
                Button(
                    onClick = onFocusOnBoard,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.CenterFocusStrong, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.reader_bundle_canvas_focus))
                }
            }
        }
    }
}

@Composable
private fun CanvasSearchSheet(
    board: MarkdownCanvas,
    resources: MarkdownCanvasResources,
    colors: ReaderColors,
    onSelectNode: (MarkdownCanvasNode) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val palette = colors.canvasPalette

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
        keyboard?.show()
    }

    val entries = remember(board, resources) {
        board.nodes.map { node ->
            val title = canvasNodeDisplayTitle(node, resources)
            val subtitle = canvasNodeSearchSubtitle(node, resources)
            Triple(node, title, subtitle)
        }
    }
    val trimmed = query.trim()
    val filtered = remember(entries, trimmed) {
        if (trimmed.isEmpty()) {
            entries
        } else {
            entries.filter { (node, title, subtitle) ->
                title.contains(trimmed, ignoreCase = true) ||
                    subtitle.contains(trimmed, ignoreCase = true) ||
                    node.text.contains(trimmed, ignoreCase = true)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable {
                    runCatching { focusRequester.requestFocus() }
                    keyboard?.show()
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.reader_bundle_canvas_search_placeholder),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.metadata_close),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { query = "" },
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.reader_bundle_canvas_search_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(filtered, key = { it.first.id }) { (node, title, subtitle) ->
                    val accent = resolveCanvasAccent(node.color, palette)
                    val icon = when (node.type) {
                        MarkdownCanvasNodeType.GROUP -> Icons.Rounded.FolderOpen
                        MarkdownCanvasNodeType.TEXT -> Icons.Rounded.TextSnippet
                        MarkdownCanvasNodeType.LINK -> Icons.Rounded.Language
                        MarkdownCanvasNodeType.FILE -> when (val f = resources.filesByNodeId[node.id]) {
                            is CanvasResolvedFile.Note -> Icons.Rounded.Description
                            is CanvasResolvedFile.Image -> Icons.Rounded.Image
                            is CanvasResolvedFile.Attachment -> canvasFileKindIcon(f.kind)
                            else -> Icons.Rounded.InsertDriveFile
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .clickable { onSelectNode(node) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accent ?: colors.accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (subtitle.isNotBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun canvasNodeDisplayTitle(node: MarkdownCanvasNode, resources: MarkdownCanvasResources): String =
    when (node.type) {
        MarkdownCanvasNodeType.GROUP -> node.label.ifBlank { "Group" }
        MarkdownCanvasNodeType.LINK -> {
            val url = node.url ?: node.label
            runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull()?.takeIf { it.isNotBlank() } ?: url
        }

        MarkdownCanvasNodeType.TEXT -> {
            val firstLine = stripMarkdownFrontmatter(node.text)
                .lineSequence()
                .map { it.trim().trimStart('#', '>', '-', '*', ' ').replace(Regex("""[*_`~]"""), "") }
                .firstOrNull { it.isNotEmpty() }
            firstLine?.take(80) ?: "Card"
        }

        MarkdownCanvasNodeType.FILE -> when (val resolved = resources.filesByNodeId[node.id]) {
            is CanvasResolvedFile.Note -> resolved.displayTitle
            is CanvasResolvedFile.Image -> resolved.displayName
            is CanvasResolvedFile.Attachment -> resolved.displayName
            is CanvasResolvedFile.Missing -> resolved.displayName
            null -> node.file?.substringAfterLast('/')?.removeSuffix(".md") ?: node.label
        }
    }

private fun canvasNodeSearchSubtitle(node: MarkdownCanvasNode, resources: MarkdownCanvasResources): String =
    when (node.type) {
        MarkdownCanvasNodeType.GROUP -> "Group"
        MarkdownCanvasNodeType.LINK -> node.url.orEmpty()
        MarkdownCanvasNodeType.TEXT -> stripMarkdownFrontmatter(node.text)
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(100)

        MarkdownCanvasNodeType.FILE -> when (val resolved = resources.filesByNodeId[node.id]) {
            is CanvasResolvedFile.Note -> listOfNotNull(resolved.folderHint, resolved.subpath).joinToString(" · ")
            is CanvasResolvedFile.Image -> resolved.archivePath
            is CanvasResolvedFile.Attachment -> resolved.folderHint.orEmpty()
            is CanvasResolvedFile.Missing -> resolved.rawPath
            null -> node.file.orEmpty()
        }
    }

internal fun resolveCanvasAccent(color: MarkdownCanvasColor?, palette: MarkdownCanvasPalette): Color? = when (color) {
    is MarkdownCanvasColor.Preset -> palette.presetColors[color.index]
    is MarkdownCanvasColor.Hex -> Color(color.argb)
    null -> null
}

private fun canvasFileKindIcon(kind: MarkdownBundleFileKind): ImageVector = when (kind) {
    MarkdownBundleFileKind.NOTE -> Icons.Rounded.Description
    MarkdownBundleFileKind.IMAGE -> Icons.Rounded.Image
    MarkdownBundleFileKind.PDF -> Icons.Rounded.PictureAsPdf
    MarkdownBundleFileKind.AUDIO -> Icons.Rounded.AudioFile
    MarkdownBundleFileKind.VIDEO -> Icons.Rounded.VideoFile
    MarkdownBundleFileKind.CANVAS -> Icons.Rounded.Dashboard
    MarkdownBundleFileKind.BASE -> Icons.Rounded.TableChart
    MarkdownBundleFileKind.OTHER -> Icons.Rounded.InsertDriveFile
}
