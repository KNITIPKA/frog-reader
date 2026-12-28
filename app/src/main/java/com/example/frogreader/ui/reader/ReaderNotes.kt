package com.example.frogreader.ui.reader

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.EXTERNAL_LINK_TAG
import com.example.frogreader.data.model.FOOTNOTE_TAG
import com.example.frogreader.data.model.LINK_TAG
import com.example.frogreader.data.model.LinkedDocumentTarget
import com.example.frogreader.data.model.MARKDOWN_ABBR_TAG
import com.example.frogreader.data.model.MARKDOWN_TAG_PILL_TAG
import com.example.frogreader.data.model.MARKDOWN_UNRESOLVED_LINK_TAG
import com.example.frogreader.data.model.NoteDocument
import com.example.frogreader.ui.theme.LocalPageTexture
import com.example.frogreader.ui.theme.textureOver
import com.example.frogreader.ui.theme.texturedBackground

internal data class VisibleNote(
    val key: String,
    val document: NoteDocument,
    val itemIndex: Int = 0,
    val scrollOffset: Int = 0,
    /** Main/linked surface that remains underneath this transient sheet. */
    val underlay: ReaderReturnLocation,
    val contextualReturn: Boolean = false,
)

/** Lazy index 0 is the sheet title; the N rich elements occupy indices 1..N. */
internal fun noteInitialLazyIndex(savedIndex: Int, elementCount: Int): Int =
    savedIndex.coerceIn(0, elementCount.coerceAtLeast(0))

/** Only a nested note owns Back; an ordinary note should retain sheet-dismiss semantics. */
internal fun shouldReturnToPreviousNote(
    contextualReturn: Boolean,
    navigationBackAvailable: Boolean,
): Boolean = contextualReturn && navigationBackAvailable

/** Bottom sheet with the complete rich block stream of a tapped footnote. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NoteSheet(
    noteKey: String,
    note: NoteDocument,
    initialItem: Int,
    initialScrollOffset: Int,
    settings: ReaderSettings,
    appSettings: AppSettings,
    fontSize: Float,
    colors: ReaderColors,
    bookFonts: Map<String, androidx.compose.ui.text.font.FontFamily>,
    language: String?,
    footnotes: FootnoteHandler?,
    systemBackReturnsToPreviousNote: Boolean,
    showReturnButton: Boolean,
    returnOffer: ReaderReturnOffer,
    onReturn: () -> Unit,
    onPositionChanged: (itemIndex: Int, scrollOffset: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.background,
        contentColor = colors.text,
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = !systemBackReturnsToPreviousNote,
            shouldDismissOnClickOutside = true,
        ),
    ) {
        // This handler is inside the dialog and replaces its dismiss handler
        // only for a note opened from another note. Back then mirrors the
        // contextual return chip and leaves the underlying note visible.
        BackHandler(enabled = systemBackReturnsToPreviousNote, onBack = onReturn)
        // Keep the already-visible modal surface while giving every note its
        // own list state. Re-keying the whole sheet would make nested notes
        // disappear and slide in again instead of replacing their content.
        key(noteKey) {
            val notePlan = remember(note) {
                planPublisherChapter(note.elements, note.publisherBoxes)
            }
            // Lazy index 0 is the synthetic title; note elements occupy 1..N.
            // The saved position is already a LazyColumn index, so N is valid.
            val initialIndex = noteInitialLazyIndex(initialItem, note.elements.size)
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = initialIndex,
                initialFirstVisibleItemScrollOffset = initialScrollOffset.coerceAtLeast(0),
            )
            LaunchedEffect(noteKey, listState) {
                snapshotFlow {
                    listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                }.collect { (item, offset) -> onPositionChanged(item, offset) }
            }
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    // Notes may be longer than whole chapters. Keep the sheet
                    // bounded and let the block surface scroll independently of
                    // the book underneath.
                    .heightIn(max = sheetMaxContentHeight()),
            ) {
                val returnRightPadding = WindowInsets.navigationBars.asPaddingValues()
                    .calculateRightPadding(LayoutDirection.Ltr) + 16.dp
                val contentWidth = maxWidth -
                    ReaderMetrics.horizontalPadding(settings) * 2
                var noteToggledIds by remember(noteKey) { mutableStateOf(emptySet<String>()) }
                val onToggleNoteCollapsible: (String, Int) -> Unit = { boxId, _ ->
                    noteToggledIds = if (boxId in noteToggledIds) noteToggledIds - boxId else noteToggledIds + boxId
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 84.dp),
                ) {
                    item(key = "note-title") {
                        Text(
                            text = stringResource(R.string.reader_note_title),
                            style = MaterialTheme.typography.titleLarge.copy(color = colors.text),
                            modifier = Modifier.padding(
                                start = 24.dp,
                                end = 24.dp,
                                bottom = 12.dp,
                            ),
                        )
                    }
                    items(note.elements.size, key = { it }) { index ->
                        if (index in notePlan.suppressedElements && settings.bookStyles) {
                            return@items
                        }
                        val itemBoxes = notePlan.boxesByElement[index]
                        if (itemBoxes.isHiddenByMarkdownCollapsible(noteToggledIds, settings.showMarkdownProperties)) {
                            return@items
                        }
                        val plannedFloat = notePlan.floatByTarget[index]
                        RenderPart(
                            element = note.elements[index],
                            textOverride = null,
                            isParagraphStart = true,
                            imageHeightPx = null,
                            settings = settings,
                            appSettings = appSettings,
                            fontSize = fontSize,
                            colors = colors,
                            contentWidth = contentWidth,
                            bookFonts = bookFonts,
                            language = language,
                            footnotes = footnotes,
                            itemIndex = index,
                            publisherBoxes = itemBoxes,
                            publisherFloat = plannedFloat?.let { float ->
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
                            toggledCollapsibleIds = noteToggledIds,
                            onToggleCollapsible = onToggleNoteCollapsible,
                        )
                    }
                }
                ReaderReturnButton(
                    visible = showReturnButton,
                    colors = colors,
                    onClick = onReturn,
                    offer = returnOffer,
                    modifier = Modifier
                        .align(AbsoluteAlignment.BottomRight)
                        .absolutePadding(right = returnRightPadding, bottom = 12.dp),
                )
            }
        }
    }
}

/**
 * Full-size transient reader for a linked document outside EPUB reading
 * order. It deliberately has no completion page, book progress, search or
 * bookmarks: closing it returns to the exact main page underneath. Rendering
 * still goes through [RenderPart], so CSS, tables, SVG/GIF images, embedded
 * fonts and internal links use the same engine as ordinary chapters.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LinkedDocumentOverlay(
    document: ReaderLinkedDocument,
    initialItem: Int,
    initialScrollOffset: Int,
    seek: ReaderReturnLocation.Linked?,
    onSeekConsumed: () -> Unit,
    settings: ReaderSettings,
    appSettings: AppSettings,
    fontSize: Float,
    colors: ReaderColors,
    bookFonts: Map<String, androidx.compose.ui.text.font.FontFamily>,
    language: String?,
    footnotes: FootnoteHandler?,
    showReturnButton: Boolean,
    returnOffer: ReaderReturnOffer,
    onReturn: () -> Unit,
    onBack: () -> Unit,
    onPositionChanged: (itemIndex: Int, scrollOffset: Int) -> Unit,
) {
    val initialIndex = if (document.items.isEmpty()) {
        0
    } else {
        resolvePublisherFloatTarget(document.items, initialItem)
    }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialIndex,
        initialFirstVisibleItemScrollOffset = initialScrollOffset.coerceAtLeast(0),
    )
    LaunchedEffect(document.id, seek) {
        val target = seek
        if (target != null && target.documentId == document.id && document.items.isNotEmpty()) {
            listState.scrollToItem(
                resolvePublisherFloatTarget(document.items, target.itemIndex),
                target.scrollOffset.coerceAtLeast(0),
            )
            onSeekConsumed()
        }
    }
    LaunchedEffect(document.id, listState) {
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { (item, offset) -> onPositionChanged(item, offset) }
    }
    val stableInsets = WindowInsets.systemBarsIgnoringVisibility.asPaddingValues()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .texturedBackground(colors.background, LocalPageTexture.current),
    ) {
        val returnRightPadding = stableInsets.calculateRightPadding(LayoutDirection.Ltr) + 16.dp
        val contentWidth = maxWidth - ReaderMetrics.horizontalPadding(settings) * 2
        val viewportHeight = maxHeight - stableInsets.calculateTopPadding() -
            stableInsets.calculateBottomPadding()
        ReaderScrollImagePrefetchEffect(
            items = document.items,
            listState = listState,
            settings = settings,
            fontSize = fontSize,
            contentWidth = contentWidth,
            viewportHeight = viewportHeight,
        )
        var linkedToggledIds by remember(document.id) { mutableStateOf(emptySet<String>()) }
        val onToggleLinkedCollapsible: (String, Int) -> Unit = { boxId, _ ->
            linkedToggledIds = if (boxId in linkedToggledIds) linkedToggledIds - boxId else linkedToggledIds + boxId
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = stableInsets.calculateTopPadding() + 76.dp,
                bottom = stableInsets.calculateBottomPadding() + 48.dp,
            ),
        ) {
            items(document.items.size, key = { it }) { index ->
                val readerItem = document.items[index]
                if (readerItem.suppressedByPublisherFloat && settings.bookStyles) {
                    return@items
                }
                if (readerItem.publisherBoxes.isHiddenByMarkdownCollapsible(linkedToggledIds, settings.showMarkdownProperties)) {
                    return@items
                }
                if (index > 0) {
                    BlankLinesBefore(readerItem.element, readerItem.publisherBoxes, settings, appSettings, fontSize, colors, contentWidth)
                }
                RenderPart(
                    element = readerItem.element,
                    textOverride = null,
                    isParagraphStart = true,
                    imageHeightPx = null,
                    settings = settings,
                    appSettings = appSettings,
                    fontSize = fontSize,
                    colors = colors,
                    contentWidth = contentWidth,
                    bookFonts = bookFonts,
                    viewportHeight = maxHeight - stableInsets.calculateTopPadding() -
                        stableInsets.calculateBottomPadding(),
                    language = language,
                    footnotes = footnotes,
                    itemIndex = index,
                    publisherBoxes = readerItem.publisherBoxes,
                    publisherFloat = readerItem.publisherFloat,
                    toggledCollapsibleIds = linkedToggledIds,
                    onToggleCollapsible = onToggleLinkedCollapsible,
                )
            }
        }

        Surface(
            color = colors.chrome,
            contentColor = colors.onChrome,
            shadowElevation = 4.dp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .textureOver(colors.chrome)
                    .padding(top = stableInsets.calculateTopPadding())
                    .height(64.dp)
                    .padding(horizontal = 8.dp),
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.reader_back),
                    )
                }
                Text(
                    text = document.title ?: stringResource(R.string.reader_contents),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }

        ReaderReturnButton(
            visible = showReturnButton,
            colors = colors,
            onClick = onReturn,
            offer = returnOffer,
            modifier = Modifier
                .align(AbsoluteAlignment.BottomRight)
                .absolutePadding(
                    right = returnRightPadding,
                    bottom = stableInsets.calculateBottomPadding() + 18.dp,
                ),
        )
    }
}

/**
 * Resolves link taps: a key with a note behind it opens the note popup,
 * anything else that names a place in the book jumps there (Contents
 * entries, cross-references).
 */
class FootnoteHandler(
    val notes: Map<String, NoteDocument>,
    val onNote: (key: String, note: NoteDocument) -> Unit,
    val linkTargets: Map<String, Int> = emptyMap(),
    val onNavigate: (Int) -> Unit = {},
    val linkedDocumentTargets: Map<String, LinkedDocumentTarget> = emptyMap(),
    val onNavigateLinked: (LinkedDocumentTarget) -> Unit = {},
    internal val onMissingNote: ((String) -> Unit)? = null,
    val onMarkdownTag: ((String) -> Unit)? = null,
    val onMarkdownAbbr: ((String) -> Unit)? = null,
    val onMarkdownUnresolvedLink: ((String) -> Unit)? = null,
) {
    // One listener per book, shared by all links and recompositions. New
    // lambdas per reference make otherwise identical AnnotatedStrings unequal
    // and force Compose to rebuild link layout during scrolling.
    internal val linkInteractionListener = LinkInteractionListener { link ->
        (link as? LinkAnnotation.Clickable)?.let { open(it.tag) }
    }
    internal val markdownTagListener = LinkInteractionListener { link ->
        (link as? LinkAnnotation.Clickable)?.let { onMarkdownTag?.invoke(it.tag) }
    }
    internal val markdownAbbrListener = LinkInteractionListener { link ->
        (link as? LinkAnnotation.Clickable)?.let { onMarkdownAbbr?.invoke(it.tag) }
    }
    internal val markdownUnresolvedLinkListener = LinkInteractionListener { link ->
        (link as? LinkAnnotation.Clickable)?.let { onMarkdownUnresolvedLink?.invoke(it.tag) }
    }

    /** True when tapping [key] does something. */
    fun handles(key: String): Boolean =
        key in notes || key in linkTargets || key in linkedDocumentTargets

    fun open(key: String) {
        val note = notes[key]
        if (note != null) {
            onNote(key, note)
            return
        }
        linkTargets[key]?.let {
            onNavigate(it)
            return
        }
        val linked = linkedDocumentTargets[key]
        if (linked != null) onNavigateLinked(linked) else onMissingNote?.invoke(key)
    }
}

/**
 * Highlights footnote references with the accent color and makes them
 * tappable. Adding color/links does not change text metrics, so paginated
 * text still fits its measured page.
 */
internal fun AnnotatedString.withFootnoteLinks(
    accent: Color,
    handler: FootnoteHandler?,
): AnnotatedString {
    val internalRefs = if (handler == null) {
        emptyList()
    } else {
        getStringAnnotations(FOOTNOTE_TAG, 0, length).filter {
            handler.handles(it.item) || handler.onMissingNote != null
        } + getStringAnnotations(LINK_TAG, 0, length).filter { handler.handles(it.item) }
    }
    val externalRefs = getStringAnnotations(EXTERNAL_LINK_TAG, 0, length)
    val tagRefs = if (handler?.onMarkdownTag != null) {
        getStringAnnotations(MARKDOWN_TAG_PILL_TAG, 0, length)
    } else {
        emptyList()
    }
    val abbrRefs = if (handler?.onMarkdownAbbr != null) {
        getStringAnnotations(MARKDOWN_ABBR_TAG, 0, length)
    } else {
        emptyList()
    }
    val unresolvedRefs = if (handler?.onMarkdownUnresolvedLink != null) {
        getStringAnnotations(MARKDOWN_UNRESOLVED_LINK_TAG, 0, length)
    } else {
        emptyList()
    }
    if (internalRefs.isEmpty() && externalRefs.isEmpty() &&
        tagRefs.isEmpty() && abbrRefs.isEmpty() && unresolvedRefs.isEmpty()
    ) return this

    val builder = AnnotatedString.Builder(this)
    val styles = TextLinkStyles(
        style = SpanStyle(
            color = accent,
            textDecoration = TextDecoration.None,
        ),
        pressedStyle = SpanStyle(
            color = accent,
            textDecoration = TextDecoration.None,
            background = accent.copy(alpha = 0.18f),
        ),
    )
    for (ref in internalRefs) {
        builder.addLink(
            LinkAnnotation.Clickable(
                tag = ref.item,
                styles = styles,
                linkInteractionListener = handler?.linkInteractionListener,
            ),
            ref.start,
            ref.end,
        )
    }
    for (ref in externalRefs) {
        builder.addLink(
            LinkAnnotation.Url(url = ref.item, styles = styles),
            ref.start,
            ref.end,
        )
    }
    if (tagRefs.isNotEmpty() || abbrRefs.isNotEmpty() || unresolvedRefs.isNotEmpty()) {
        val markdownTapStyles = TextLinkStyles(
            style = null,
            pressedStyle = SpanStyle(background = accent.copy(alpha = 0.14f)),
        )
        for (ref in tagRefs) {
            if (ref.start in 0 until length && ref.end in (ref.start + 1)..length) {
                builder.addLink(
                    LinkAnnotation.Clickable(
                        tag = ref.item,
                        styles = markdownTapStyles,
                        linkInteractionListener = handler?.markdownTagListener,
                    ),
                    ref.start,
                    ref.end,
                )
            }
        }
        for (ref in abbrRefs) {
            if (ref.start in 0 until length && ref.end in (ref.start + 1)..length) {
                builder.addLink(
                    LinkAnnotation.Clickable(
                        tag = ref.item,
                        styles = markdownTapStyles,
                        linkInteractionListener = handler?.markdownAbbrListener,
                    ),
                    ref.start,
                    ref.end,
                )
            }
        }
        for (ref in unresolvedRefs) {
            if (ref.start in 0 until length && ref.end in (ref.start + 1)..length) {
                val targetLabel = ref.item.ifBlank { text.substring(ref.start, ref.end) }
                builder.addLink(
                    LinkAnnotation.Clickable(
                        tag = targetLabel,
                        styles = markdownTapStyles,
                        linkInteractionListener = handler?.markdownUnresolvedLinkListener,
                    ),
                    ref.start,
                    ref.end,
                )
            }
        }
    }
    return builder.toAnnotatedString()
}

/**
 * Paints every occurrence of the search term (case-insensitively) after a
 * jump from search results. Background-only, so page metrics don't change.
 * Cleared when the reader taps the page.
 */
internal fun AnnotatedString.withSearchHighlight(
    term: String?,
    highlight: Color,
): AnnotatedString {
    if (term.isNullOrBlank()) return this
    var builder: AnnotatedString.Builder? = null
    var index = text.indexOf(term, ignoreCase = true)
    while (index >= 0) {
        val target = builder ?: AnnotatedString.Builder(this).also { builder = it }
        target.addStyle(SpanStyle(background = highlight), index, index + term.length)
        index = text.indexOf(term, index + term.length, ignoreCase = true)
    }
    return builder?.toAnnotatedString() ?: this
}

// -------------------------------------------------------------------- scroll
