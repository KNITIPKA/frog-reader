package com.example.frogreader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.MarkdownBoxKind
import com.example.frogreader.data.model.MarkdownBoxMeta
import com.example.frogreader.data.model.ParagraphStyle
import com.example.frogreader.data.parser.LanguageTag
import com.example.frogreader.ui.reader.selection.ReaderHighlights
import com.example.frogreader.ui.reader.selection.readerHighlights
import com.example.frogreader.ui.reader.selection.rememberTextFragment
import com.example.frogreader.ui.theme.isDark
import kotlinx.coroutines.flow.first

/** The pause before [element]. Boxes that hold it together with what stands above are drawn through it. */
@Composable
internal fun BlankLinesBefore(
    element: ContentElement,
    publisherBoxes: List<ReaderPublisherBox>,
    settings: ReaderSettings,
    appSettings: AppSettings,
    fontSize: Float,
    colors: ReaderColors,
    contentWidth: androidx.compose.ui.unit.Dp,
) {
    val pause = ReaderMetrics.blankLinesBefore(element, settings) ?: return
    RenderPart(
        element = pause,
        textOverride = null,
        isParagraphStart = false,
        imageHeightPx = null,
        settings = settings,
        appSettings = appSettings,
        fontSize = fontSize,
        colors = colors,
        contentWidth = contentWidth,
        publisherBoxes = publisherBoxes.filterNot { it.startsAtElement },
        publisherStartsElement = false,
        publisherEndsElement = false,
    )
}

/** Renders one element (or a paginated fragment of it). */
@Composable
internal fun RenderPart(
    element: ContentElement,
    textOverride: androidx.compose.ui.text.AnnotatedString?,
    isParagraphStart: Boolean,
    imageHeightPx: Int?,
    settings: ReaderSettings,
    appSettings: AppSettings,
    fontSize: Float,
    colors: ReaderColors,
    contentWidth: androidx.compose.ui.unit.Dp,
    bookFonts: Map<String, androidx.compose.ui.text.font.FontFamily> = emptyMap(),
    language: String? = null,
    footnotes: FootnoteHandler? = null,
    searchHighlight: String? = null,
    /** Selection/quote painting — null outside the reader (previews). */
    highlights: ReaderHighlights? = null,
    /** Flat element index this part belongs to, for selection anchors. */
    itemIndex: Int = -1,
    /** Where this part's text starts inside the element (paged splits). */
    charStart: Int = 0,
    tableLayout: TableLayout? = null,
    tableRowStart: Int = -1,
    tableRowEnd: Int = -1,
    tableHeaderRepeated: Boolean = false,
    /** Set while scrolling, where a long table is one item of the list. */
    longTables: LongTables? = null,
    sideBox: SideBoxSpec? = null,
    floatImagePath: String? = null,
    publisherBoxes: List<ReaderPublisherBox> = emptyList(),
    publisherFloat: ReaderPublisherFloat? = null,
    floatRun: ReaderFloatRun? = null,
    publisherStartsElement: Boolean = true,
    publisherEndsElement: Boolean = true,
    /** The rest of a paragraph right under its drop cap or figure, on the same page. */
    belowSideBox: Boolean = false,
    /** Reading viewport for publisher vh image limits in scrolling mode. */
    viewportHeight: androidx.compose.ui.unit.Dp? = null,
    /** Shared collapsible fold-toggle state (`CALLOUT`, `DETAILS`, `PROPERTIES`). */
    toggledCollapsibleIds: Set<String> = emptySet(),
    /** Shared collapsible toggle callback (anchorItemIndex preserves paged reading position). */
    onToggleCollapsible: ((boxId: String, anchorItemIndex: Int) -> Unit)? = null,
    /** Optional explicit collapsed header id supplied by paginated `PagePart`. */
    collapsedBoxId: String? = null,
) {
    val density = LocalDensity.current
    val viewportHeightPx = with(density) { viewportHeight?.roundToPx() }
    val columnWidthPx = with(density) { contentWidth.roundToPx() }
    val inlineMeasurer = rememberTextMeasurer()
    val fittingWidths = remember(inlineMeasurer, density, settings, fontSize, bookFonts, language) {
        PublisherInlineWidthResolver(inlineMeasurer, density, settings, fontSize, bookFonts, language)
    }
    val fontSize = remember(publisherBoxes, columnWidthPx, fittingWidths) {
        fittingWidths.fittedFontSize(publisherBoxes, columnWidthPx)
    }
    val inlineWidths = remember(fittingWidths, fontSize) { fittingWidths.atFontSize(fontSize) }
    val fontSizePx = with(density) { fontSize.sp.toPx() }
    val (vTop, vBottom) = ReaderMetrics.verticalPaddings(element, fontSize, settings)
    val boxGeometry = remember(
        publisherBoxes,
        columnWidthPx,
        fontSizePx,
        publisherStartsElement,
        publisherEndsElement,
        settings,
        inlineWidths,
        viewportHeightPx,
    ) {
        publisherBoxGeometry(
            boxes = ReaderMetrics.publisherBoxes(publisherBoxes, element, settings),
            columnWidthPx = columnWidthPx,
            fontSizePx = fontSizePx,
            partStartsElement = publisherStartsElement,
            partEndsElement = publisherEndsElement,
            enabled = settings.bookStyles,
            inlineWidths = inlineWidths,
            viewportHeightPx = viewportHeightPx,
        )
    }
    val semanticFrameBoxes = remember(publisherBoxes) { publisherBoxes.markdownSemanticFrameBoxes() }
    val codeBlockBox = remember(publisherBoxes) { publisherBoxes.markdownCodeBlockBox() }
    val startingHeaderBox = remember(publisherBoxes, publisherStartsElement) {
        publisherBoxes.startingMarkdownHeaderBox(publisherStartsElement)
    }
    val semanticContentInsets = remember(semanticFrameBoxes, density, language) {
        with(density) { markdownFrameContentInsets(semanticFrameBoxes, language) }
    }
    val contentGeometry = boxGeometry.withMarkdownFrameInsets(semanticContentInsets, columnWidthPx)
    val effectiveBoxContentWidthPx = contentGeometry.contentWidthPx
    val boxContentWidth = with(density) { effectiveBoxContentWidthPx.toDp() }
    val (startInset, endInset) =
        ReaderMetrics.horizontalInsets(element, boxContentWidth, fontSize)
    val (leftInset, _) =
        ReaderMetrics.physicalHorizontalInsets(element, boxContentWidth, fontSize)
    val basePadding = ReaderMetrics.horizontalPadding(settings)
    val publisherLeftInset = with(density) { contentGeometry.contentLeftPx.toDp() }
    val publisherTopInset = with(density) { boxGeometry.topInsetPx.toDp() }
    val publisherBottomInset = with(density) { boxGeometry.bottomInsetPx.toDp() }
    val leftPadding = basePadding + publisherLeftInset + leftInset
    val semanticBottomPadding = if (semanticFrameBoxes.isNotEmpty() &&
        publisherEndsElement &&
        semanticFrameBoxes.any { it.endsAtElement }
    ) {
        MARKDOWN_FRAME_BOTTOM_CONTENT_PAD_DP + MARKDOWN_FRAME_OUTER_GAP_DP
    } else {
        0.dp
    }
    val effectiveVTop = (if (belowSideBox) 0.dp else vTop) + publisherTopInset
    val effectiveVBottom = (if (sideBox != null && !publisherEndsElement) 0.dp else vBottom) + publisherBottomInset + semanticBottomPadding
    val publisherOwnsBackground = settings.bookStyles &&
        hasPublisherBoxBackground(publisherBoxes)
    val innermostSemanticBackground = semanticFrameBoxes.lastOrNull()?.boxMeta?.let { meta ->
        when (meta.kind) {
            MarkdownBoxKind.CALLOUT -> colors.markdownCallout(meta.calloutType).background
            MarkdownBoxKind.DETAILS -> colors.embedCardBackground
            else -> null
        }
    }
    val surroundingBackground = innermostSemanticBackground ?: if (settings.bookStyles) {
        publisherBoxEffectiveBackground(publisherBoxes, colors.background)
    } else {
        colors.background
    }

    val actuallyInvert = appSettings.autoInvertImages && appSettings.theme.isDark()
    val publisherInk = publisherColorPair(
        block = when (element) {
            is ContentElement.Paragraph -> element.block
            is ContentElement.Heading -> element.block
            is ContentElement.Table -> element.block
            else -> null
        },
        enabled = settings.bookStyles,
        defaultForeground = colors.text,
        surroundingBackground = surroundingBackground,
        backgroundAlreadyApplied = publisherOwnsBackground,
    ).foreground

    // The text gets the EXACT pixel width pagination measured with. Sizing
    // it with fillMaxWidth + paddings rounds every inset separately and can
    // end up 1px narrower — a word then wraps to an extra line only on
    // screen and the page bottom gets clipped.
    val exactTextWidth = with(density) {
        (effectiveBoxContentWidthPx - startInset.roundToPx() - endInset.roundToPx())
            .coerceAtLeast(1)
            .toDp()
    }

    // The book surface owns a deterministic physical coordinate system even
    // when Android's UI locale is RTL. The direct child remains full-width,
    // so an ambient RTL LazyColumn cannot cross-axis-align a narrow paragraph
    // to the opposite edge; paragraph TextDirection still comes from the book.
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr,
        LocalReaderColors provides colors,
    ) {
        val propertiesBox = publisherBoxes.firstOrNull { it.boxMeta?.kind == MarkdownBoxKind.PROPERTIES }
        if (propertiesBox != null) {
            if (!settings.showMarkdownProperties) return@CompositionLocalProvider
            val meta = propertiesBox.boxMeta
            if (meta != null && meta.properties.isNotEmpty()) {
                if (propertiesBox.startsAtElement && publisherStartsElement) {
                    val isPropertiesCollapsed = propertiesBox.id == collapsedBoxId ||
                        propertiesBox.isMarkdownCollapsed(toggledCollapsibleIds)
                    MarkdownPropertiesCard(
                        boxId = propertiesBox.id,
                        meta = meta,
                        colors = colors,
                        horizontalPadding = basePadding,
                        onTagClick = footnotes?.onMarkdownTag,
                        expanded = !isPropertiesCollapsed,
                        onToggle = if (onToggleCollapsible != null) {
                            { onToggleCollapsible(propertiesBox.id, itemIndex) }
                        } else {
                            null
                        },
                    )
                }
                return@CompositionLocalProvider
            }
        }

        val embedBox = publisherBoxes.firstOrNull { it.boxMeta?.kind == MarkdownBoxKind.EMBED_CARD }
        if (embedBox != null) {
            val meta = embedBox.boxMeta
            if (meta != null) {
                if (embedBox.startsAtElement && publisherStartsElement) {
                    val uriHandler = LocalUriHandler.current
                    val fallbackLabel = (element as? ContentElement.Paragraph)?.text?.text?.takeIf { it.isNotBlank() }
                    MarkdownEmbedCard(
                        meta = meta,
                        fallbackLabel = fallbackLabel,
                        colors = colors,
                        horizontalPadding = basePadding,
                        onOpenWebUrl = { url -> runCatching { uriHandler.openUri(url) } },
                    )
                }
                return@CompositionLocalProvider
            }
        }

        val columnLeftPx = with(density) { basePadding.toPx() }
        val framesRtl = LanguageTag.isRtl(language)
        if (startingHeaderBox != null) {
            val headerMeta = startingHeaderBox.boxMeta
            if (headerMeta != null) {
                val isCollapsed = startingHeaderBox.id == collapsedBoxId ||
                    startingHeaderBox.isMarkdownCollapsed(toggledCollapsibleIds)
                val headerDepth = (semanticFrameBoxes.size - 1).coerceIn(0, MAX_MARKDOWN_NESTED_INSET_DEPTH)
                val headerStartPad = basePadding + with(density) {
                    (MARKDOWN_NESTED_STEP_LEFT_DP * headerDepth).roundToPx().toDp()
                }
                val headerEndPad = basePadding + with(density) {
                    (MARKDOWN_NESTED_STEP_RIGHT_DP * headerDepth).roundToPx().toDp()
                }
                val toggleHandler: (() -> Unit)? = if (headerMeta.collapsible && onToggleCollapsible != null) {
                    { onToggleCollapsible(startingHeaderBox.id, itemIndex) }
                } else {
                    null
                }
                val resolvedTitle = remember(headerMeta, element) {
                    resolveMarkdownBoxHeaderTitle(headerMeta, element)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawMarkdownSemanticFrames(
                            frames = semanticFrameBoxes,
                            colors = colors,
                            columnLeftPx = columnLeftPx,
                            columnWidthPx = columnWidthPx.toFloat(),
                            partStartsElement = publisherStartsElement,
                            partEndsElement = publisherEndsElement,
                            collapsedHeaderBoxId = if (isCollapsed) startingHeaderBox.id else null,
                            rtl = framesRtl,
                        ),
                ) {
                    CompositionLocalProvider(
                        LocalLayoutDirection provides if (framesRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    ) { when (headerMeta.kind) {
                        MarkdownBoxKind.CALLOUT -> MarkdownCalloutHeader(
                            meta = headerMeta,
                            title = resolvedTitle,
                            colors = colors,
                            startPadding = headerStartPad,
                            endPadding = headerEndPad,
                            topOuterGap = if (headerDepth == 0) MARKDOWN_FRAME_OUTER_GAP_DP else MARKDOWN_NESTED_TOP_GAP_DP,
                            bottomOuterGap = if ((startingHeaderBox.endsAtElement && publisherEndsElement) || isCollapsed) {
                                MARKDOWN_FRAME_OUTER_GAP_DP
                            } else {
                                0.dp
                            },
                            isCollapsed = isCollapsed,
                            onToggle = toggleHandler,
                            footnotes = footnotes,
                            searchHighlight = searchHighlight,
                            highlights = highlights,
                            itemIndex = itemIndex,
                            charStart = charStart,
                            invertImages = actuallyInvert,
                            bookFonts = bookFonts,
                            publisherStyles = settings.bookStyles,
                        )

                        MarkdownBoxKind.DETAILS -> MarkdownDetailsHeader(
                            meta = headerMeta,
                            title = resolvedTitle,
                            colors = colors,
                            startPadding = headerStartPad,
                            endPadding = headerEndPad,
                            topOuterGap = if (headerDepth == 0) MARKDOWN_FRAME_OUTER_GAP_DP else MARKDOWN_NESTED_TOP_GAP_DP,
                            bottomOuterGap = if ((startingHeaderBox.endsAtElement && publisherEndsElement) || isCollapsed) {
                                MARKDOWN_FRAME_OUTER_GAP_DP
                            } else {
                                0.dp
                            },
                            isCollapsed = isCollapsed,
                            onToggle = toggleHandler,
                            footnotes = footnotes,
                            searchHighlight = searchHighlight,
                            highlights = highlights,
                            itemIndex = itemIndex,
                            charStart = charStart,
                            invertImages = actuallyInvert,
                            bookFonts = bookFonts,
                            publisherStyles = settings.bookStyles,
                        )

                        else -> Unit
                    } }
                }
                return@CompositionLocalProvider
            }
        }

        if (codeBlockBox != null) {
            val codeMeta = codeBlockBox.boxMeta
            if (codeMeta != null) {
                val frameModifier = if (semanticFrameBoxes.isNotEmpty()) {
                    Modifier.drawMarkdownSemanticFrames(
                        frames = semanticFrameBoxes,
                        colors = colors,
                        columnLeftPx = columnLeftPx,
                        columnWidthPx = columnWidthPx.toFloat(),
                        partStartsElement = publisherStartsElement,
                        partEndsElement = publisherEndsElement,
                        collapsedHeaderBoxId = null,
                        rtl = framesRtl,
                    )
                } else {
                    Modifier
                }
                val codeStartPad = if (semanticFrameBoxes.isNotEmpty()) {
                    basePadding + with(density) { semanticContentInsets.first.toDp() }
                } else {
                    basePadding
                }
                val codeEndPad = if (semanticFrameBoxes.isNotEmpty()) {
                    basePadding + with(density) { semanticContentInsets.second.toDp() }
                } else {
                    basePadding
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(frameModifier)
                        .padding(
                            start = codeStartPad,
                            end = codeEndPad,
                            top = if (codeBlockBox.startsAtElement && publisherStartsElement) MARKDOWN_CODE_FRAME_GAP_DP else 0.dp,
                            bottom = (if (codeBlockBox.endsAtElement && publisherEndsElement) MARKDOWN_CODE_FRAME_GAP_DP else 0.dp) +
                                semanticBottomPadding,
                        ),
                ) {
                    MarkdownCodeBlock(
                        element = element,
                        textOverride = textOverride,
                        meta = codeMeta,
                        drawTop = codeBlockBox.startsAtElement && publisherStartsElement,
                        drawBottom = codeBlockBox.endsAtElement && publisherEndsElement,
                        settings = settings,
                        fontSize = fontSize,
                        colors = colors,
                        bookFonts = bookFonts,
                        language = language,
                        searchHighlight = searchHighlight,
                        highlights = highlights,
                        itemIndex = itemIndex,
                        charStart = charStart,
                        invertImages = actuallyInvert,
                    )
                }
                return@CompositionLocalProvider
            }
        }

        val renderElementBox: @Composable () -> Unit = {
        Box(
            Modifier
                .fillMaxWidth()
                .drawPublisherBoxes(boxGeometry, columnLeftPx, fontSizePx, publisherInk),
        ) {
            when (element) {
        is ContentElement.Paragraph -> {
            // A float rendered as a plain block image above its paragraph
            // (publisher formatting off) — its own synthesized page part.
            if (floatImagePath != null) {
                val maxImageHeightPx = with(density) { ReaderMetrics.maxImageHeight.roundToPx() }
                val resolvedFloatHeightPx = imageHeightPx ?: remember(
                    floatImagePath, columnWidthPx, maxImageHeightPx,
                ) {
                    plainFloatImageHeightPx(
                        path = floatImagePath,
                        contentWidthPx = columnWidthPx,
                        maxHeightPx = maxImageHeightPx,
                    )
                }
                AsyncImage(
                    model = rememberReaderImageRequest(floatImagePath, columnWidthPx, resolvedFloatHeightPx),
                    contentDescription = element.block?.floatImage?.altText,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = basePadding, vertical = 12.dp)
                        .height(with(density) { resolvedFloatHeightPx.toDp() })
                        .imageInvertFilter(actuallyInvert),
                )
                return@Box
            }

            val defaultTextColor = when (element.style) {
                ParagraphStyle.QUOTE -> colors.secondaryText
                else -> colors.text
            }
            val colorPair = publisherColorPair(
                element.block,
                settings.bookStyles,
                defaultTextColor,
                surroundingBackground,
                backgroundAlreadyApplied = publisherOwnsBackground,
            )
            val linkColor = readableReaderForeground(colors.accent, colorPair.effectiveBackground)
            fun decorated(raw: androidx.compose.ui.text.AnnotatedString) =
                raw.withPublisherColors(settings.bookStyles, colorPair)
                    .withFootnoteLinks(linkColor, footnotes)
                    .withSearchHighlight(searchHighlight, colors.accent.copy(alpha = 0.3f))

            // Paged mode: a stored side-box composite part (drop cap/float).
            if (sideBox != null && textOverride != null) {
                val besideDisplay = remember(
                    textOverride, settings.bookStyles, colorPair,
                    colors, footnotes, searchHighlight,
                ) { decorated(textOverride) }
                SideBoxComposite(
                    element = element,
                    sideBox = sideBox,
                    besideText = besideDisplay,
                    settings = settings,
                    fontSize = fontSize,
                    bookFonts = bookFonts,
                    language = language,
                    colors = colors,
                    surroundingBackground = surroundingBackground,
                    publisherBackgroundAlreadyApplied = publisherOwnsBackground,
                    totalWidthPx = with(LocalDensity.current) { exactTextWidth.roundToPx() },
                    invertImages = actuallyInvert,
                    highlights = highlights,
                    itemIndex = itemIndex,
                    footnotes = footnotes,
                    searchHighlight = searchHighlight,
                    textColor = defaultTextColor,
                    modifier = Modifier.absolutePadding(
                        left = leftPadding,
                        top = effectiveVTop,
                        bottom = effectiveVBottom,
                    ).then(
                        colorPair.background
                            ?.takeUnless { publisherOwnsBackground }
                            ?.let { Modifier.background(it) }
                            ?: Modifier,
                    ),
                )
                return@Box
            }

            // Scroll mode: plan the composite locally (whole paragraph in
            // one item — composite plus the full-width remainder below it).
            val isScrollMode = textOverride == null
            if (isScrollMode) {
                val scrollMeasurer = rememberTextMeasurer(cacheSize = 0)
                val density = LocalDensity.current
                val widthPx = with(density) { exactTextWidth.roundToPx() }
                val plan = remember(
                    element,
                    publisherFloat,
                    floatRun,
                    columnWidthPx,
                    widthPx,
                    viewportHeightPx,
                    density.density,
                    density.fontScale,
                    settings,
                    fontSize,
                    language,
                    bookFonts,
                ) {
                    if (floatRun != null && settings.bookStyles) floatRun.plan(
                        scrollMeasurer, density, settings, fontSize, bookFonts, language, columnWidthPx, viewportHeightPx,
                    )?.boxes?.get(itemIndex)
                    else planSideBox(
                        element, scrollMeasurer, density, settings, fontSize,
                        bookFonts, language, widthPx,
                        publisherFloat = publisherFloat,
                        viewportHeightPx = viewportHeightPx,
                    )
                }
                val floatBlock = element.block?.floatImage
                    ?.takeIf { !settings.bookStyles }
                if (plan != null || floatBlock != null) {
                    Column(
                        Modifier
                            .absolutePadding(
                                left = leftPadding,
                                top = effectiveVTop,
                                bottom = effectiveVBottom,
                            )
                            .width(exactTextWidth)
                            .then(
                                colorPair.background
                                    ?.takeUnless { publisherOwnsBackground }
                                    ?.let { Modifier.background(it) }
                                    ?: Modifier,
                            ),
                    ) {
                        if (floatBlock != null) {
                            val maxImageHeightPx = with(density) { ReaderMetrics.maxImageHeight.roundToPx() }
                            val floatHeightPx = remember(
                                floatBlock.path, widthPx, maxImageHeightPx,
                            ) {
                                plainFloatImageHeightPx(
                                    path = floatBlock.path,
                                    contentWidthPx = widthPx,
                                    maxHeightPx = maxImageHeightPx,
                                )
                            }
                            AsyncImage(
                                model = rememberReaderImageRequest(floatBlock.path, widthPx, floatHeightPx),
                                contentDescription = floatBlock.altText,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .width(exactTextWidth)
                                    .padding(bottom = 12.dp)
                                    .height(with(density) { floatHeightPx.toDp() })
                                    .imageInvertFilter(actuallyInvert),
                            )
                        }
                        if (plan != null) {
                            val capLen = plan.capText?.length ?: 0
                            val beside = remember(
                                element, plan, settings.bookStyles, colorPair,
                                colors, footnotes, searchHighlight,
                            ) {
                                decorated(element.text.subSequence(capLen, plan.besideEndChar))
                            }
                            SideBoxComposite(
                                element = element,
                                sideBox = plan,
                                besideText = beside,
                                settings = settings,
                                fontSize = fontSize,
                                bookFonts = bookFonts,
                                language = language,
                                colors = colors,
                                surroundingBackground = surroundingBackground,
                                publisherBackgroundAlreadyApplied = publisherOwnsBackground,
                                totalWidthPx = widthPx,
                                invertImages = actuallyInvert,
                                highlights = highlights,
                                itemIndex = itemIndex,
                                footnotes = footnotes,
                                searchHighlight = searchHighlight,
                                textColor = defaultTextColor,
                            )
                            if (plan.besideEndChar < element.text.length) {
                                val remainder = remember(
                                    element, plan, settings.bookStyles, colorPair,
                                    colors, footnotes, searchHighlight,
                                ) {
                                    decorated(
                                        element.text.subSequence(
                                            plan.besideEndChar, element.text.length,
                                        ),
                                    )
                                }
                                val remainderBidi = remember(remainder) {
                                    BidiLayoutText.of(remainder)
                                }
                                val tail = rememberTextFragment(
                                    highlights, itemIndex,
                                    charStart = plan.besideEndChar,
                                    length = element.text.length - plan.besideEndChar,
                                    bidi = remainderBidi,
                                )
                                ReaderText(
                                    text = remainderBidi.display,
                                    style = ReaderMetrics
                                        .textStyle(
                                            element, settings, fontSize,
                                            isParagraphStart = false,
                                            bookFonts = bookFonts,
                                            language = language,
                                        )
                                        .copy(color = colorPair.foreground),
                                    onTextLayout = { tail?.layout = it },
                                    modifier = Modifier
                                        .width(exactTextWidth)
                                        .readerHighlights(tail, highlights),
                                    invertImages = actuallyInvert, bookFonts = bookFonts,
                    publisherStyles = settings.bookStyles, maxWidthPx = with(density) { exactTextWidth.roundToPx() }, viewportHeightPx = viewportHeightPx,
                                )
                            }
                        } else {
                            val whole = remember(
                                element, settings.bookStyles, colorPair,
                                colors, footnotes, searchHighlight,
                            ) {
                                decorated(element.text)
                            }
                            val wholeBidi = remember(whole) { BidiLayoutText.of(whole) }
                            val fragment = rememberTextFragment(
                                highlights, itemIndex, charStart = 0, length = element.text.length,
                                bidi = wholeBidi,
                            )
                            ReaderText(
                                text = wholeBidi.display,
                                style = ReaderMetrics
                                    .textStyle(
                                        element, settings, fontSize,
                                        isParagraphStart, bookFonts, language,
                                    )
                                    .copy(color = colorPair.foreground),
                                onTextLayout = { fragment?.layout = it },
                                modifier = Modifier
                                    .width(exactTextWidth)
                                    .readerHighlights(fragment, highlights),
                                invertImages = actuallyInvert, bookFonts = bookFonts,
                    publisherStyles = settings.bookStyles, maxWidthPx = with(density) { exactTextWidth.roundToPx() }, viewportHeightPx = viewportHeightPx,
                            )
                        }
                    }
                    return@Box
                }
            }

            val raw = textOverride ?: element.text
            val decoratedDisplay = remember(
                raw, settings.bookStyles, colorPair, colors, footnotes, searchHighlight,
            ) {
                decorated(raw)
            }
            val bidiDisplay = remember(decoratedDisplay) {
                BidiLayoutText.of(decoratedDisplay)
            }
            val display = bidiDisplay.display
            val fragment = rememberTextFragment(
                highlights, itemIndex, charStart, raw.length, bidiDisplay,
            )
            ReaderText(
                text = display,
                style = ReaderMetrics
                    .textStyle(element, settings, fontSize, isParagraphStart, bookFonts, language)
                    .withMarkdownCalloutBodyIndent(element, semanticFrameBoxes)
                    .withPublisherHangingIndent(boxGeometry, density, isParagraphStart)
                    .fittingTitle(element, with(density) { exactTextWidth.roundToPx() }, inlineMeasurer, density, bookFonts, settings.bookStyles)
                    .copy(color = colorPair.foreground),
                onTextLayout = { fragment?.layout = it },
                modifier = Modifier
                    .absolutePadding(
                        left = leftPadding,
                        top = effectiveVTop,
                        bottom = effectiveVBottom,
                    )
                    .width(exactTextWidth)
                    .then(
                        colorPair.background
                            ?.takeUnless { publisherOwnsBackground }
                            ?.let { Modifier.background(it) }
                            ?: Modifier,
                    )
                    .readerHighlights(fragment, highlights),
                invertImages = actuallyInvert, bookFonts = bookFonts,
                    publisherStyles = settings.bookStyles, maxWidthPx = with(density) { exactTextWidth.roundToPx() }, viewportHeightPx = viewportHeightPx,
                rest = remember(element, charStart, raw) { element.text.continuation(charStart, charStart + raw.length) },
            )
        }

        is ContentElement.Heading -> {
            val raw = textOverride ?: element.styledText
            val colorPair = publisherColorPair(
                element.block,
                settings.bookStyles,
                colors.text,
                surroundingBackground,
                backgroundAlreadyApplied = publisherOwnsBackground,
            )
            val linkColor = readableReaderForeground(colors.accent, colorPair.effectiveBackground)
            val decoratedDisplay = remember(
                raw, settings.bookStyles, colorPair, linkColor, footnotes, searchHighlight, colors.accent,
            ) {
                raw.withPublisherColors(settings.bookStyles, colorPair)
                    .withFootnoteLinks(linkColor, footnotes)
                    .withSearchHighlight(searchHighlight, colors.accent.copy(alpha = 0.3f))
            }
            val bidiDisplay = remember(decoratedDisplay) {
                BidiLayoutText.of(decoratedDisplay)
            }
            val display = bidiDisplay.display
            val fragment = rememberTextFragment(
                highlights, itemIndex, charStart, raw.length, bidiDisplay,
            )
            ReaderText(
                text = display,
                style = ReaderMetrics
                    .textStyle(element, settings, fontSize, isParagraphStart, bookFonts, language)
                    .withPublisherHangingIndent(boxGeometry, density, isParagraphStart)
                    .fittingTitle(element, with(density) { exactTextWidth.roundToPx() }, inlineMeasurer, density, bookFonts, settings.bookStyles)
                    .copy(color = colorPair.foreground),
                onTextLayout = { fragment?.layout = it },
                modifier = Modifier
                    .absolutePadding(
                        left = leftPadding,
                        top = effectiveVTop,
                        bottom = effectiveVBottom,
                    )
                    .width(exactTextWidth)
                    .then(
                        colorPair.background
                            ?.takeUnless { publisherOwnsBackground }
                            ?.let { Modifier.background(it) }
                            ?: Modifier,
                    )
                    .readerHighlights(fragment, highlights),
                invertImages = actuallyInvert, bookFonts = bookFonts,
                    publisherStyles = settings.bookStyles, maxWidthPx = with(density) { exactTextWidth.roundToPx() }, viewportHeightPx = viewportHeightPx,
                rest = remember(element, charStart, raw) { element.styledText.continuation(charStart, charStart + raw.length) },
            )
        }

        is ContentElement.Image -> {
            val availableImageWidthPx = with(density) { exactTextWidth.roundToPx() }
            val publisherOwnsImageWidth = publisherBoxesOwnImageWidth(
                publisherBoxes,
                settings.bookStyles,
            )
            val maxImageHeightPx = with(density) { ReaderMetrics.maxImageHeight.roundToPx() }
            val effectiveViewportHeightPx = viewportHeightPx.takeIf { settings.bookStyles }
            val (displayImageWidthPx, displayImageHeightPx) = remember(
                element,
                availableImageWidthPx,
                fontSizePx,
                maxImageHeightPx,
                publisherOwnsImageWidth,
                effectiveViewportHeightPx,
                imageHeightPx,
            ) {
                val w = imageWidthPx(
                    element = element,
                    contentWidthPx = availableImageWidthPx,
                    fontSizePx = fontSizePx,
                    publisherOwnsWidth = publisherOwnsImageWidth,
                )
                val h = imageHeightPx ?: com.example.frogreader.ui.reader.imageHeightPx(
                    element = element,
                    contentWidthPx = availableImageWidthPx,
                    fontSizePx = fontSizePx,
                    maxHeightPx = maxImageHeightPx,
                    publisherOwnsWidth = publisherOwnsImageWidth,
                    viewportHeightPx = effectiveViewportHeightPx,
                )
                w to h
            }
            // Percentage-width block images are centered in their containing
            // publisher box. Full-width artwork is unchanged.
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .absolutePadding(
                        left = leftPadding,
                        top = effectiveVTop,
                        bottom = effectiveVBottom,
                    )
                    .width(exactTextWidth),
            ) {
                val imageModifier = Modifier
                    .width(with(density) { displayImageWidthPx.toDp() })
                    .height(with(density) { displayImageHeightPx.coerceAtLeast(1).toDp() })
                val diagramSource = element.mermaidSource
                if (diagramSource != null) {
                    ReaderMermaidImage(
                        source = diagramSource,
                        altText = element.altText,
                        widthPx = displayImageWidthPx,
                        heightPx = displayImageHeightPx,
                        colors = colors,
                        modifier = imageModifier,
                    ) {
                        val meta = remember(diagramSource) {
                            MarkdownBoxMeta(
                                kind = MarkdownBoxKind.CODE_BLOCK,
                                codeLanguage = "mermaid",
                                rawCopyText = diagramSource,
                            )
                        }
                        MarkdownCodeBlock(
                            element = element,
                            textOverride = null,
                            meta = meta,
                            drawTop = true,
                            drawBottom = true,
                            settings = settings,
                            fontSize = fontSize,
                            colors = colors,
                            bookFonts = bookFonts,
                            language = language,
                            searchHighlight = searchHighlight,
                            highlights = null,
                            itemIndex = itemIndex,
                            charStart = charStart,
                            invertImages = false,
                        )
                    }
                } else {
                    val imageAppearance = publisherImageAppearance(
                        element, settings.bookStyles, surroundingBackground, publisherInk, actuallyInvert,
                    )
                    AsyncImage(
                        model = rememberReaderImageRequest(
                            path = element.path,
                            widthPx = displayImageWidthPx,
                            heightPx = displayImageHeightPx,
                        ),
                        contentDescription = element.altText,
                        contentScale = ContentScale.Fit,
                        modifier = imageModifier
                            .then(imageAppearance.background?.let { Modifier.background(it) } ?: Modifier)
                            .imageInvertFilter(imageAppearance.invert),
                    )
                }
            }
        }

        ContentElement.Divider -> Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = effectiveVTop, bottom = effectiveVBottom),
            contentAlignment = Alignment.Center,
        ) {
            HorizontalDivider(
                color = colors.secondaryText.copy(alpha = 0.4f),
                modifier = Modifier.width(96.dp),
            )
        }

        is ContentElement.Spacer -> Spacer(
            Modifier.height(
                ReaderMetrics.spacerHeight(element, fontSize) +
                    effectiveVTop + effectiveVBottom,
            ),
        )

        is ContentElement.Table -> {
            // Paged mode delivers the measured layout with the part.
            val density = LocalDensity.current
            val widthPx = effectiveBoxContentWidthPx
            val layout = tableLayout ?: rememberTableLayout(
                element, widthPx, settings, fontSize, language, bookFonts, longTables, itemIndex,
            )
            if (layout == null) {
                // The list itself does not know its height yet when a book opens inside a table.
                val screenPx = LocalResources.current.displayMetrics.heightPixels
                val room = remember(element, widthPx, settings, fontSize) { longTables?.roomPx(itemIndex, screenPx) }
                Spacer(Modifier.fillMaxWidth().height(room?.let { with(density) { it.toDp() } } ?: viewportHeight ?: 320.dp))
            } else {
            val spareWidth = with(density) { (widthPx - layout.tableWidthPx).coerceAtLeast(0).toDp() }
            val tableInset = when {
                settings.bookStyles && publisherBoxes.lastOrNull()?.style?.horizontalAlign ==
                    com.example.frogreader.data.model.PublisherBoxAlign.CENTER -> spareWidth / 2
                ReaderMetrics.isRtl(element) -> spareWidth
                else -> 0.dp
            }
            val tableModifier = Modifier.absolutePadding(
                left = basePadding + publisherLeftInset + tableInset,
                top = effectiveVTop,
                bottom = effectiveVBottom,
            ).then(
                publisherColorPair(
                    element.block,
                    settings.bookStyles,
                    colors.text,
                    surroundingBackground,
                    backgroundAlreadyApplied = publisherOwnsBackground,
                ).background
                    ?.takeUnless { publisherOwnsBackground }
                    ?.let { Modifier.background(it) }
                    ?: Modifier,
            )
            val rowsOf: @Composable (IntRange, Modifier, Boolean) -> Unit = { rows, rowsModifier, sideScroll ->
                TableBlock(
                    table = element,
                    layout = layout,
                    rowStart = rows.first,
                    rowEnd = rows.last + 1,
                    headerRepeated = tableHeaderRepeated,
                    settings = settings,
                    fontSize = fontSize,
                    language = language,
                    bookFonts = bookFonts,
                    invertImages = actuallyInvert,
                    footnotes = footnotes,
                    searchHighlight = searchHighlight,
                    colors = colors,
                    surroundingBackground = surroundingBackground,
                    publisherBackgroundAlreadyApplied = publisherOwnsBackground,
                    highlights = highlights,
                    itemIndex = itemIndex,
                    viewportWidthPx = widthPx,
                    sideScroll = sideScroll,
                    modifier = rowsModifier,
                )
            }
            if (longTables != null && tableLayout == null && element.rows.size > LONG_TABLE_ROWS) {
                val pieces: @Composable (Modifier) -> Unit = { piecesModifier ->
                    LongTableRows(layout, longTables, itemIndex, piecesModifier) { rows -> rowsOf(rows, Modifier, false) }
                }
                if (needsTableSideScroll(element, layout, widthPx)) {
                    TableSideScroll(widthPx, colors, surroundingBackground, tableModifier, pieces)
                } else pieces(tableModifier)
            } else {
                val first = if (tableRowStart >= 0) tableRowStart else 0
                val end = if (tableRowEnd >= 0) tableRowEnd else element.rows.size
                rowsOf(first until end, tableModifier, true)
            }
            }
            }
        }
    }
        }
        if (semanticFrameBoxes.isNotEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .drawMarkdownSemanticFrames(
                        frames = semanticFrameBoxes,
                        colors = colors,
                        columnLeftPx = columnLeftPx,
                        columnWidthPx = columnWidthPx.toFloat(),
                        partStartsElement = publisherStartsElement,
                        partEndsElement = publisherEndsElement,
                        collapsedHeaderBoxId = null,
                        rtl = framesRtl,
                    ),
            ) {
                renderElementBox()
            }
        } else {
            renderElementBox()
        }
}
}
