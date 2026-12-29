package com.example.frogreader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.ui.reader.selection.ReaderHighlights
import com.example.frogreader.ui.reader.selection.readerHighlights
import com.example.frogreader.ui.reader.selection.rememberTextFragment

/** Fixed-size figure column placed as the first child of [SideBoxComposite]. */
@Composable
internal fun PublisherFloatColumn(
    sideBox: SideBoxSpec,
    settings: ReaderSettings,
    fontSize: Float,
    bookFonts: Map<String, FontFamily>,
    language: String?,
    colors: ReaderColors,
    surroundingBackground: Color,
    invertImages: Boolean,
    highlights: ReaderHighlights?,
    footnotes: FootnoteHandler?,
    searchHighlight: String?,
) {
    val publisherFloat = sideBox.publisherFloat ?: return
    val slice = sideBox.slice
    val density = LocalDensity.current
    val fontSizePx = with(density) { fontSize.sp.toPx() }
    val frameGeometry = remember(publisherFloat, sideBox.boxWidthPx, fontSizePx) {
        publisherFloatFrameGeometry(publisherFloat, sideBox.boxWidthPx, fontSizePx)
    }
    val width = with(density) { sideBox.boxWidthPx.toDp() }
    val height = with(density) { sideBox.boxHeightPx.toDp() }
    val contentWidth = with(density) { frameGeometry.contentWidthPx.toDp() }
    val left = with(density) { frameGeometry.contentLeftPx.toDp() }
    val top = with(density) { frameGeometry.topInsetPx.toDp() }
    val frameBackground = publisherBoxEffectiveBackground(
        boxes = frameGeometry.boxes.map(PublisherDrawBox::source),
        surroundingBackground = surroundingBackground,
    )

    Box(
        modifier = Modifier
            .then(if (slice == null) Modifier else Modifier.drawWithContent {
                clipRect(
                    left = -size.width, right = size.width * 2,
                    top = (slice.passedPx - slice.abovePx).toFloat(),
                    bottom = (slice.passedPx + sideBox.compositeHeightPx + slice.belowPx).toFloat(),
                ) { this@drawWithContent.drawContent() }
            })
            // The paragraph where the figure begins has already named it.
            .then(if (slice?.continues == true) Modifier.clearAndSetSemantics { } else Modifier)
            .width(width)
            .height(height)
            .drawPublisherBoxes(frameGeometry, 0f, fontSizePx,
                readableReaderForeground(colors.text, frameBackground)),
    ) {
        Column(
            modifier = Modifier
                .absoluteOffset(x = left, y = top)
                .width(contentWidth),
        ) {
            publisherFloat.contents.forEachIndexed { index, content ->
                PublisherFloatLeaf(
                    content = content,
                    fixedHeightPx = sideBox.publisherFloatItemHeightsPx
                        .getOrElse(index) { 1 },
                    availableWidthPx = frameGeometry.contentWidthPx,
                    settings = settings,
                    fontSize = fontSize,
                    bookFonts = bookFonts,
                    language = language,
                    colors = colors,
                    surroundingBackground = frameBackground,
                    publisherFloatOwnsImageWidth =
                        publisherFloatOwnsDirectImageWidth(publisherFloat, content),
                    invertImages = invertImages,
                    highlights = highlights,
                    footnotes = footnotes,
                    searchHighlight = searchHighlight,
                )
            }
        }
    }
}

@Composable
private fun PublisherFloatLeaf(
    content: ReaderPublisherFloatContent,
    fixedHeightPx: Int,
    availableWidthPx: Int,
    settings: ReaderSettings,
    fontSize: Float,
    bookFonts: Map<String, FontFamily>,
    language: String?,
    colors: ReaderColors,
    surroundingBackground: Color,
    publisherFloatOwnsImageWidth: Boolean,
    invertImages: Boolean,
    highlights: ReaderHighlights?,
    footnotes: FootnoteHandler?,
    searchHighlight: String?,
) {
    val density = LocalDensity.current
    val fontSizePx = with(density) { fontSize.sp.toPx() }
    val geometry = remember(content.publisherBoxes, availableWidthPx, fontSizePx) {
        publisherBoxGeometry(
            boxes = content.publisherBoxes,
            columnWidthPx = availableWidthPx,
            fontSizePx = fontSizePx,
            partStartsElement = true,
            partEndsElement = true,
            enabled = true,
        )
    }
    val element = content.element
    val (vTop, vBottom) = ReaderMetrics.verticalPaddings(
        element,
        fontSize,
        settings,
    )
    val top = vTop + with(density) { geometry.topInsetPx.toDp() }
    val bottom = vBottom + with(density) { geometry.bottomInsetPx.toDp() }
    val contentWidthDp = with(density) { geometry.contentWidthPx.toDp() }
    val (startInset, endInset) = ReaderMetrics.horizontalInsets(
        element,
        contentWidthDp,
        fontSize,
    )
    val (leftInset, _) = ReaderMetrics.physicalHorizontalInsets(
        element,
        contentWidthDp,
        fontSize,
    )
    val left = with(density) { geometry.contentLeftPx.toDp() } + leftInset
    val exactWidth = with(density) {
        (geometry.contentWidthPx - startInset.roundToPx() - endInset.roundToPx())
            .coerceAtLeast(1)
            .toDp()
    }
    val leafBackground = publisherBoxEffectiveBackground(
        boxes = content.publisherBoxes,
        surroundingBackground = surroundingBackground,
    )
    val leafInk = publisherColorPair(
        block = when (element) {
            is ContentElement.Paragraph -> element.block
            is ContentElement.Heading -> element.block
            is ContentElement.Table -> element.block
            else -> null
        },
        enabled = settings.bookStyles,
        defaultForeground = colors.text,
        surroundingBackground = leafBackground,
        backgroundAlreadyApplied = hasPublisherBoxBackground(content.publisherBoxes),
    ).foreground

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(with(density) { fixedHeightPx.coerceAtLeast(1).toDp() })
            .drawPublisherBoxes(geometry, 0f, fontSizePx, leafInk),
    ) {
        when (element) {
            is ContentElement.Paragraph, is ContentElement.Heading -> {
                val raw = when (element) {
                    is ContentElement.Paragraph -> element.text
                    is ContentElement.Heading -> element.styledText
                }
                val block = when (element) {
                    is ContentElement.Paragraph -> element.block
                    is ContentElement.Heading -> element.block
                }
                val defaultColor = if ((element as? ContentElement.Paragraph)?.style ==
                    com.example.frogreader.data.model.ParagraphStyle.QUOTE
                ) {
                    colors.secondaryText
                } else {
                    colors.text
                }
                val pair = publisherColorPair(
                    block,
                    settings.bookStyles,
                    defaultColor,
                    leafBackground,
                    backgroundAlreadyApplied = settings.bookStyles &&
                        hasPublisherBoxBackground(content.publisherBoxes),
                )
                val linkColor = readableReaderForeground(colors.accent, pair.effectiveBackground)
                val decorated = remember(
                    raw, settings.bookStyles, pair, linkColor,
                    footnotes, searchHighlight, colors.accent,
                ) {
                    raw.withPublisherColors(settings.bookStyles, pair)
                        .withFootnoteLinks(linkColor, footnotes)
                        .withSearchHighlight(searchHighlight, colors.accent.copy(alpha = 0.3f))
                }
                val bidi = remember(decorated) { BidiLayoutText.of(decorated) }
                val fragment = rememberTextFragment(
                    highlights,
                    content.sourceItemIndex,
                    charStart = 0,
                    length = raw.length,
                    bidi = bidi,
                )
                ReaderText(
                    text = bidi.display,
                    style = ReaderMetrics.textStyle(
                        element,
                        settings,
                        fontSize,
                        bookFonts = bookFonts,
                        language = language,
                    ).copy(color = pair.foreground),
                    invertImages = invertImages, bookFonts = bookFonts,
                    publisherStyles = settings.bookStyles, maxWidthPx = with(density) { exactWidth.roundToPx() },
                    onTextLayout = { fragment?.layout = it },
                    modifier = Modifier
                        .absoluteOffset(x = left, y = top)
                        .width(exactWidth)
                        .readerHighlights(fragment, highlights),
                )
            }

            is ContentElement.Image -> {
                val imageAppearance = publisherImageAppearance(
                    element, settings.bookStyles, leafBackground, leafInk, invertImages,
                )
                val imageHeightPx = (fixedHeightPx - with(density) {
                    (top + bottom).roundToPx()
                }).coerceAtLeast(1)
                val displayImageWidthPx = imageWidthPx(
                    element = element,
                    contentWidthPx = with(density) { exactWidth.roundToPx() },
                    fontSizePx = fontSizePx,
                    publisherOwnsWidth = publisherBoxesOwnImageWidth(
                        content.publisherBoxes,
                        enabled = true,
                    ) || publisherFloatOwnsImageWidth,
                )
                Box(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier
                        .absoluteOffset(x = left, y = top)
                        .width(exactWidth)
                        .height(with(density) { imageHeightPx.toDp() }),
                ) {
                    AsyncImage(
                        model = rememberReaderImageRequest(element.path, displayImageWidthPx, imageHeightPx),
                        contentDescription = element.altText,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .width(with(density) { displayImageWidthPx.toDp() })
                            .height(with(density) { imageHeightPx.toDp() })
                            .then(imageAppearance.background?.let { Modifier.background(it) } ?: Modifier)
                            .imageInvertFilter(imageAppearance.invert),
                    )
                }
            }

            ContentElement.Divider -> HorizontalDivider(
                color = colors.secondaryText.copy(alpha = 0.4f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(exactWidth),
            )

            is ContentElement.Spacer -> Unit
            is ContentElement.Table -> Unit
        }
    }
}
