package com.example.frogreader.ui.reader

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.example.frogreader.R
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.parser.markdownBundleLinkSource
import com.example.frogreader.data.parser.readBytesBounded
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.library.openMarkdownBundleExternalEntry
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.texturedBackground
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class LoadedMarkdownCanvas(
    val board: MarkdownCanvas,
    val resources: MarkdownCanvasResources,
)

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
            pageColors = colors,
            onBack = onBack,
            onOpenNote = onOpenNote,
        )
    }
}

@Composable
private fun MarkdownCanvasScreenContent(
    target: String,
    book: Book,
    repository: BookRepository,
    pageColors: ReaderColors,
    onBack: () -> Unit,
    onOpenNote: ((notePath: String, canvasTarget: String) -> Unit)?,
) {
    // The words stand on the app's cards here, not on the reading page.
    val colors = remember(pageColors) { pageColors.copy(text = pageColors.canvasPalette.ink, secondaryText = pageColors.canvasPalette.quietInk) }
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
            isAppearanceLightStatusBars = palette.board.luminance() > .5f
            isAppearanceLightNavigationBars = palette.board.luminance() > .5f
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

    Column(Modifier.fillMaxSize().texturedBackground(palette.board)) {
        CanvasHeader(title, board, colors, onBack, onSearch = { searchOpen = true }, onFit = { fitAll(animate = true) })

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

                    // The board slips under the header instead of being cut by it.
                    Box(Modifier.fillMaxWidth().height(14.dp).background(Brush.verticalGradient(listOf(palette.board, palette.board.copy(alpha = 0f)))))
                    CanvasZoomControls(
                        camera = camera,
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
                            .padding(end = 16.dp, bottom = 16.dp),
                    )
                }
            }
        }
    }

    val inspected = inspectedNode
    if (inspected != null && resources != null) CanvasCardSheet(inspected, resources, colors, CanvasCardActions(
        onFocus = ::focusNode,
        onOpenNote = onOpenNote?.let { open -> { path -> open(path, target) } },
        onOpenAttachment = { nestedAttachment = it },
        onOpenFile = { path, kind ->
            scope.launch { openMarkdownBundleExternalEntry(context = activityContext, repository = repository, book = book, path = path, kind = kind) }
        },
        onOpenLink = { url ->
            runCatching { activityContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.onFailure { problem ->
                if (problem is ActivityNotFoundException) Toast.makeText(activityContext, R.string.markdown_bundle_no_app_for_file, Toast.LENGTH_SHORT).show()
            }
        },
    )) { inspectedNode = null }
    if (searchOpen && board != null && resources != null) CanvasSearchSheet(board, resources, ::focusNode) { searchOpen = false }

    // Nested native PDF / Canvas / Base attachment opened from a file node inside this canvas
    nestedAttachment?.let { nested ->
        MarkdownBundleAttachmentDialog(
            attachment = nested,
            book = book,
            repository = repository,
            colors = pageColors,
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

/** The same row as on the other pages: back, a name with what is inside, and what can be done here. */
@Composable
private fun CanvasHeader(title: String, board: MarkdownCanvas?, colors: ReaderColors, onBack: () -> Unit, onSearch: () -> Unit, onFit: () -> Unit) {
    val palette = colors.canvasPalette
    val filled = board != null && board.nodes.isNotEmpty()
    Row(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .heightIn(min = 56.dp).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HeaderButton(R.drawable.ic_fr_arrow_left, R.string.reader_back, palette.ink, onBack)
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(title, color = palette.ink, fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-.2).sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (board != null && filled) {
                val cards = board.nodes.count { it.type != MarkdownCanvasNodeType.GROUP }
                val facts = listOfNotNull(
                    pluralStringResource(R.plurals.reader_bundle_canvas_card_count, cards, cards),
                    if (board.edges.isEmpty()) null else pluralStringResource(R.plurals.reader_bundle_canvas_edge_count, board.edges.size, board.edges.size),
                )
                Text(facts.joinToString(" · "), color = palette.quietInk, fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (filled) {
            HeaderButton(R.drawable.ic_fr_search, R.string.reader_bundle_canvas_search, palette.ink, onSearch)
            HeaderButton(R.drawable.ic_fr_scan, R.string.reader_bundle_canvas_fit, palette.ink, onFit)
        }
    }
}

@Composable
private fun HeaderButton(@DrawableRes icon: Int, @StringRes label: Int, ink: Color, onClick: () -> Unit) =
    IconButton(onClick) { Icon(frogIcon(icon), stringResource(label), Modifier.size(21.dp), tint = ink) }

/** Reads the camera itself, so a pinch redraws these numbers and not the whole screen. */
@Composable
private fun CanvasZoomControls(camera: CanvasCameraState, onZoomOut: () -> Unit, onZoomIn: () -> Unit, onResetFit: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val percent by remember(camera) { derivedStateOf { (camera.zoom * 100f).roundToInt().coerceAtLeast(1) } }
    val smaller by remember(camera) { derivedStateOf { camera.zoom > camera.minZoom * 1.02f } }
    val larger by remember(camera) { derivedStateOf { camera.zoom < camera.maxZoom * .98f } }
    Surface(modifier, shape = CircleShape, color = scheme.floatingSurface, contentColor = scheme.onSurface, shadowElevation = 6.dp) {
        Row(Modifier.padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onZoomOut, Modifier.size(48.dp), enabled = smaller) {
                Icon(frogIcon(R.drawable.ic_fr_minus), stringResource(R.string.reader_bundle_canvas_zoom_out), Modifier.size(19.dp))
            }
            val fit = stringResource(R.string.reader_bundle_canvas_fit)
            Box(Modifier.clip(CircleShape).clickable(onClickLabel = fit, onClick = onResetFit).height(48.dp).widthIn(min = 52.dp), Alignment.Center) {
                Text("$percent%", fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = "tnum"))
            }
            IconButton(onZoomIn, Modifier.size(48.dp), enabled = larger) {
                Icon(frogIcon(R.drawable.ic_fr_plus), stringResource(R.string.reader_bundle_canvas_zoom_in), Modifier.size(19.dp))
            }
        }
    }
}
