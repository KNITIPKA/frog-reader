package com.example.frogreader.ui.reader

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.PublisherStyle
import com.example.frogreader.ui.motion.FrogMotion

/** Scrollable settings. While more follows below, the last line fades away instead of being cut. */
@Composable
fun ReaderSettingsPanel(
    settings: ReaderSettings,
    appSettings: AppSettings,
    colors: ReaderColors,
    brightness: Float?,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onUpdateApp: ((AppSettings) -> AppSettings) -> Unit,
    onBrightnessChange: (Float?) -> Unit,
    onPeekStops: ((List<Int>) -> Unit)? = null,
    publisherStyle: PublisherStyle? = null,
    bookParagraphs: Int? = null,
    pageCounterInfo: PageCounterInfo? = null,
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    preserveScrollEnd: Boolean = false,
    isMarkdown: Boolean = false,
) {
    val scrollAnchor = if (preserveScrollEnd) Modifier.layout { measurable, constraints ->
        val (previousEnd, distanceToEnd) = Snapshot.withoutReadObservation {
            val end = scrollState.maxValue
            end to end - scrollState.value
        }
        val placeable = measurable.measure(constraints)
        Snapshot.withoutReadObservation {
            val end = scrollState.maxValue
            // Preserve the visible bottom rows as the drawer's viewport changes.
            if (end != previousEnd && distanceToEnd <= 32.dp.roundToPx() && !scrollState.isScrollInProgress) {
                val anchoredOffset = (end - distanceToEnd).coerceAtLeast(0)
                scrollState.dispatchRawDelta((anchoredOffset - scrollState.value).toFloat())
            }
        }
        layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    } else Modifier
    Box(modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().fadeWhileMoreFollows(scrollState).then(scrollAnchor).verticalScroll(scrollState)
                .padding(horizontal = 16.dp),
        ) {
            ReaderSettingsControls(
                settings = settings,
                appSettings = appSettings,
                colors = colors,
                brightness = brightness,
                onUpdate = onUpdate,
                onUpdateApp = onUpdateApp,
                onBrightnessChange = onBrightnessChange,
                onPeekStops = onPeekStops,
                publisherStyle = publisherStyle,
                bookParagraphs = bookParagraphs,
                isMarkdown = isMarkdown,
                pageCounterInfo = pageCounterInfo,
            )
        }
        ReaderSettingsScrollbar(scrollState, colors, Modifier.align(Alignment.CenterEnd).padding(end = 6.dp))
    }
}

/** The end of the list is not cut by the bar under it: its last lines grow faint while there is more to come. */
internal fun Modifier.fadeWhileMoreFollows(scrollState: ScrollState): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        // At rest on the first group nothing is cut, so nothing fades.
        val more = scrollState.maxValue - scrollState.value
        if (scrollState.value <= 0 || more <= 0) return@drawWithContent
        val depth = 18.dp.toPx()
        drawRect(
            Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - depth, size.height),
            Offset(0f, size.height - depth), Size(size.width, depth), alpha = 1f, blendMode = BlendMode.DstIn,
        )
    }

/** A thin mark of the place, there only while the list moves. */
@Composable
internal fun ReaderSettingsScrollbar(
    scrollState: ScrollState,
    colors: ReaderColors,
    modifier: Modifier = Modifier,
) {
    val alpha = animateFloatAsState(
        targetValue = if (scrollState.isScrollInProgress) 0.6f else 0f,
        animationSpec = if (scrollState.isScrollInProgress) FrogMotion.fade() else FrogMotion.fill(.01f),
        label = "Reader settings scrollbar",
    )
    Canvas(
        modifier
            .fillMaxHeight()
            .padding(vertical = 8.dp)
            .width(3.dp),
    ) {
        if (alpha.value <= 0f) return@Canvas
        val viewport = scrollState.viewportSize.toFloat()
        val range = scrollState.maxValue
        if (viewport <= 0f || range <= 0 || range == Int.MAX_VALUE || size.height <= 0f) {
            return@Canvas
        }
        val thumbHeight = (size.height * viewport / (viewport + range))
            .coerceAtLeast(28.dp.toPx())
            .coerceAtMost(size.height)
        val offset = (size.height - thumbHeight) * scrollState.value / range
        drawRoundRect(
            color = colors.onChromeVariant.copy(alpha = alpha.value),
            topLeft = Offset(0f, offset),
            size = Size(size.width, thumbHeight),
            cornerRadius = CornerRadius(size.width / 2f),
        )
    }
}
