package com.example.frogreader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.AppTheme
import com.example.frogreader.ui.theme.readingPageBackground
import java.io.File

@Composable
internal fun ReaderMermaidImage(
    source: String,
    altText: String?,
    widthPx: Int,
    heightPx: Int,
    colors: ReaderColors,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit,
) {
    val application = LocalContext.current.applicationContext as? FrogReaderApp
    val theme = when {
        colors.background == AppTheme.SEPIA.readingPageBackground -> MermaidTheme.BEIGE
        colors.background.luminance() < 0.4f -> MermaidTheme.DARK
        else -> MermaidTheme.LIGHT
    }
    var loading by remember(source, theme) { mutableStateOf(true) }
    var svg by remember(source, theme) { mutableStateOf<File?>(null) }
    var imageReady by remember(source, theme, widthPx, heightPx) { mutableStateOf(false) }
    var zoomOpened by remember(source) { mutableStateOf(false) }
    LaunchedEffect(application, source, theme) {
        svg = application?.mermaidSvgRenderer?.render(source, theme)
        loading = false
    }
    val description = altText ?: stringResource(R.string.reader_mermaid_diagram)

    val rendered = svg
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            rendered != null -> AsyncImage(
                model = rememberReaderImageRequest(rendered.absolutePath, widthPx, heightPx),
                contentDescription = description,
                contentScale = ContentScale.Fit,
                onSuccess = { imageReady = true },
                onError = { svg = null },
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        enabled = imageReady,
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.reader_mermaid_enlarge),
                    ) { zoomOpened = true },
            )

            loading -> CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                color = colors.accent,
                strokeWidth = 2.dp,
            )

            else -> Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) { fallback() }
        }
    }

    if (zoomOpened && rendered != null) {
        MermaidZoomDialog(rendered.absolutePath, description, colors, onDismiss = { zoomOpened = false })
    }
}

@Composable
private fun MermaidZoomDialog(
    svgPath: String,
    description: String,
    colors: ReaderColors,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(colors.background)) {
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End).padding(4.dp)) {
                Icon(Icons.Rounded.Close, stringResource(R.string.settings_close), tint = colors.text)
            }
            BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
                val viewport = IntSize(constraints.maxWidth, constraints.maxHeight)
                var zoom by remember { mutableFloatStateOf(1f) }
                var pan by remember { mutableStateOf(Offset.Zero) }
                AsyncImage(
                    model = rememberReaderImageRequest(
                        svgPath,
                        widthPx = viewport.width * 2,
                        heightPx = viewport.height * 2,
                        maxDimensionPx = 2560,
                    ),
                    contentDescription = description,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(viewport) {
                            detectTransformGestures { centroid, delta, scale, _ ->
                                val nextZoom = (zoom * scale).coerceIn(1f, 5f)
                                val focus = centroid - Offset(viewport.width / 2f, viewport.height / 2f)
                                pan = constrainMermaidPan(focus + (pan - focus) * (nextZoom / zoom) + delta, nextZoom, viewport)
                                zoom = nextZoom
                            }
                        }
                        .pointerInput(viewport) {
                            detectTapGestures(onDoubleTap = { touch ->
                                zoom = if (zoom > 1f) 1f else 2.5f
                                val focus = touch - Offset(viewport.width / 2f, viewport.height / 2f)
                                pan = constrainMermaidPan(focus * (1f - zoom), zoom, viewport)
                            })
                        }
                        .graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = pan.x
                            translationY = pan.y
                        },
                )
            }
        }
    }
}

private fun constrainMermaidPan(pan: Offset, zoom: Float, viewport: IntSize): Offset {
    val maxX = viewport.width * (zoom - 1f) / 2f
    val maxY = viewport.height * (zoom - 1f) / 2f
    return Offset(pan.x.coerceIn(-maxX, maxX), pan.y.coerceIn(-maxY, maxY))
}
