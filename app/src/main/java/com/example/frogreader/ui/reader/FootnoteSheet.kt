package com.example.frogreader.ui.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.ui.components.FrogSheet
import com.example.frogreader.ui.components.SheetClose
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface

private const val SideMargin = 20
private val EdgeFade = 22.dp

/**
 * A footnote over the page it was tapped on. Null slides the card away, so following a link out of
 * a note closes it in the same way as a swipe. A note opened from a note takes its place inside the
 * same card and the arrow in the heading leads back.
 */
@Composable
internal fun FootnoteSheet(
    note: VisibleNote?,
    settings: ReaderSettings,
    appSettings: AppSettings,
    fontSize: Float,
    colors: ReaderColors,
    bookFonts: Map<String, FontFamily>,
    language: String?,
    footnotes: FootnoteHandler?,
    returnsToPreviousNote: Boolean,
    onReturn: () -> Unit,
    onDismiss: () -> Unit,
) {
    var mounted by remember { mutableStateOf(note) }
    if (note != null && mounted != note) mounted = note
    val shown = mounted ?: return
    var goingBack by remember { mutableStateOf(false) }
    LaunchedEffect(shown.key) { goingBack = false }
    val back = {
        goingBack = true
        onReturn()
    }
    val canReturn = note != null && returnsToPreviousNote
    FrogSheet(
        onDismiss = {
            mounted = null
            onDismiss()
        },
        onBack = if (canReturn) back else null,
        open = note != null,
        lazy = true,
    ) { close ->
        val face = remember(shown.document) { noteFace(shown.document.elements) }
        FootnoteHeading(
            mark = face.mark,
            onBack = if (canReturn) back else null,
            onShowInBook = footnotes?.takeIf { it.hasPlace(shown.key) }?.let { links -> { links.goTo(shown.key) } },
            onClose = {
                close {
                    mounted = null
                    onDismiss()
                }
            },
        )
        // Side by side, like two cards: the texts are too long to fade through each other.
        val deeper = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
        AnimatedContent(
            targetState = shown,
            transitionSpec = {
                val side = if (goingBack) -deeper else deeper
                ContentTransform(
                    targetContentEnter = slideInHorizontally(FrogMotion.moveOffset) { side * it },
                    initialContentExit = slideOutHorizontally(FrogMotion.moveOffset) { -side * it },
                    sizeTransform = SizeTransform(clip = false) { _, _ -> FrogMotion.moveSize },
                )
            },
            contentKey = { it.key },
            label = "footnote",
        ) { visible ->
            FootnoteText(visible, settings, appSettings, fontSize, colors, bookFonts, language, footnotes)
        }
    }
}

@Composable
private fun FootnoteHeading(mark: String?, onBack: (() -> Unit)?, onShowInBook: (() -> Unit)?, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedVisibility(
            visible = onBack != null,
            enter = expandHorizontally(FrogMotion.moveSize) + fadeIn(FrogMotion.fadeAlpha),
            exit = shrinkHorizontally(FrogMotion.moveSize) + fadeOut(FrogMotion.fadeAlpha),
        ) {
            IconButton({ onBack?.invoke() }, Modifier.size(48.dp)) {
                Icon(frogIcon(R.drawable.ic_fr_arrow_left), stringResource(R.string.reader_note_previous), Modifier.size(21.dp),
                    tint = colors.onSurface)
            }
        }
        Row(
            Modifier.weight(1f).padding(start = 12.dp).semantics(mergeDescendants = true) { heading() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Swap(mark) { sign ->
                if (sign != null) {
                    Box(
                        Modifier.defaultMinSize(36.dp, 36.dp).background(colors.highlightSurface, RoundedCornerShape(12.dp))
                            .padding(horizontal = 9.dp),
                        Alignment.Center,
                    ) {
                        Text(sign, color = colors.onHighlightSurface, fontSize = 15.5.sp, lineHeight = 20.sp, letterSpacing = 0.sp,
                            fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
            Text(stringResource(R.string.reader_note_title), color = colors.onSurface, fontSize = 18.5.sp, lineHeight = 23.sp,
                letterSpacing = (-.35).sp, fontWeight = FontWeight.Bold)
        }
        if (onShowInBook != null) {
            IconButton(onShowInBook, Modifier.size(48.dp)) {
                Icon(frogIcon(R.drawable.ic_fr_book_open), stringResource(R.string.reader_note_in_book), Modifier.size(20.dp),
                    tint = colors.onSurfaceVariant)
            }
        }
        SheetClose(onClose)
    }
}

@Composable
private fun FootnoteText(
    note: VisibleNote,
    settings: ReaderSettings,
    appSettings: AppSettings,
    fontSize: Float,
    colors: ReaderColors,
    bookFonts: Map<String, FontFamily>,
    language: String?,
    footnotes: FootnoteHandler?,
) {
    val document = note.document
    val plan = remember(document) { planPublisherChapter(document.elements, document.publisherBoxes) }
    val face = remember(document) { noteFace(document.elements) }
    // In line with the heading, whatever margins the page has.
    val cardSettings = remember(settings) { settings.copy(pageMarginDp = SideMargin) }
    val surface = MaterialTheme.colorScheme.floatingSurface
    val cardColors = remember(colors, surface) { colors.copy(background = surface) }
    val list = rememberLazyListState(
        initialFirstVisibleItemIndex = noteInitialLazyIndex(note.position.itemIndex, document.elements.size),
        initialFirstVisibleItemScrollOffset = note.position.scrollOffset.coerceAtLeast(0),
    )
    LaunchedEffect(list, note.position) {
        snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.collect { (item, offset) ->
            note.position.itemIndex = item
            note.position.scrollOffset = offset
        }
    }
    var toggled by remember(document) { mutableStateOf(emptySet<String>()) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val contentWidth = maxWidth - ReaderMetrics.horizontalPadding(cardSettings) * 2
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxWidth().meltingEdges(list),
            contentPadding = PaddingValues(
                top = 4.dp,
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 22.dp,
            ),
        ) {
            items(document.elements.size, key = { it }) { index ->
                if (index in face.hidden || index in plan.suppressedElements && settings.bookStyles) return@items
                val boxes = plan.boxesByElement[index]
                if (boxes.isHiddenByMarkdownCollapsible(toggled, settings.showMarkdownProperties)) return@items
                val element = document.elements[index]
                val part = face.shown[index]
                RenderPart(
                    element = element,
                    textOverride = part?.let { range ->
                        when (element) {
                            is ContentElement.Paragraph -> element.text.subSequence(range.first, range.last + 1)
                            is ContentElement.Heading -> element.styledText.subSequence(range.first, range.last + 1)
                            else -> null
                        }
                    },
                    // The text begins flush under the heading, with or without a number of its own.
                    isParagraphStart = index != face.first,
                    imageHeightPx = null,
                    settings = cardSettings,
                    appSettings = appSettings,
                    fontSize = fontSize,
                    colors = cardColors,
                    contentWidth = contentWidth,
                    bookFonts = bookFonts,
                    language = language,
                    footnotes = footnotes,
                    itemIndex = index,
                    charStart = part?.first ?: 0,
                    publisherBoxes = boxes,
                    publisherFloat = plan.floatByTarget[index]?.let { float ->
                        ReaderPublisherFloat(
                            side = float.side,
                            style = float.style,
                            contents = float.contents.map { content ->
                                ReaderPublisherFloatContent(
                                    sourceItemIndex = content.sourceElementIndex,
                                    element = content.element,
                                    publisherBoxes = content.publisherBoxes,
                                )
                            },
                        )
                    },
                    toggledCollapsibleIds = toggled,
                    onToggleCollapsible = { boxId, _ -> toggled = if (boxId in toggled) toggled - boxId else toggled + boxId },
                )
            }
        }
    }
}

/** Text melts away at an edge of the card, but only while there is more of it behind that edge. */
private fun Modifier.meltingEdges(list: LazyListState): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val reach = EdgeFade.toPx()
        val info = list.layoutInfo
        val above = if (list.firstVisibleItemIndex > 0) reach else list.firstVisibleItemScrollOffset.toFloat().coerceIn(0f, reach)
        val last = info.visibleItemsInfo.lastOrNull()
        val below = when {
            last == null -> 0f
            last.index < info.totalItemsCount - 1 -> reach
            else -> (last.offset + last.size + info.afterContentPadding - info.viewportEndOffset).toFloat().coerceIn(0f, reach)
        }
        if (above > 0f) drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, above),
            size = Size(size.width, above), blendMode = BlendMode.DstIn,
        )
        if (below > 0f) drawRect(
            Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - below, size.height),
            topLeft = Offset(0f, size.height - below), size = Size(size.width, below), blendMode = BlendMode.DstIn,
        )
    }
