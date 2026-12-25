package com.example.frogreader.ui.reader

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ManageSearch
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.MARKDOWN_SYNTAX_TAG
import com.example.frogreader.data.model.MarkdownBoxKind
import com.example.frogreader.data.model.MarkdownBoxMeta
import com.example.frogreader.data.model.MarkdownPropertyEntry
import com.example.frogreader.data.parser.markdownBundleLinkSource
import com.example.frogreader.ui.reader.selection.ReaderHighlights
import com.example.frogreader.ui.reader.selection.readerHighlights
import com.example.frogreader.ui.reader.selection.rememberTextFragment
import com.example.frogreader.ui.theme.canonicalMarkdownCalloutType
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** True when [target] is a safe HTTP/HTTPS URL that an embed card can open externally. */
internal fun isWebEmbedUrl(target: String?): Boolean {
    val trimmed = target?.trim() ?: return false
    return trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.startsWith("http://", ignoreCase = true)
}

internal fun markdownEmbedKindLabel(kind: String?): String = when (kind?.trim()?.lowercase()) {
    "note" -> "Note"
    "pdf", "bundle-pdf" -> "PDF"
    "audio" -> "Audio"
    "video" -> "Video"
    "canvas", "bundle-canvas" -> "Canvas"
    "base", "bundle-base" -> "Base"
    "query" -> "Query"
    "web" -> "Web"
    else -> "Attachment"
}

private fun markdownEmbedKindIcon(kind: String?): ImageVector = when (kind?.trim()?.lowercase()) {
    "note" -> Icons.Rounded.Description
    "pdf", "bundle-pdf" -> Icons.Rounded.PictureAsPdf
    "audio" -> Icons.Rounded.AudioFile
    "video" -> Icons.Rounded.VideoFile
    "canvas", "bundle-canvas" -> Icons.Rounded.Dashboard
    "base", "bundle-base" -> Icons.Rounded.TableChart
    "query" -> Icons.AutoMirrored.Rounded.ManageSearch
    "web" -> Icons.Rounded.Language
    else -> Icons.Rounded.AttachFile
}

/** Restrained YAML frontmatter Properties card styled purely from [ReaderColors]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MarkdownPropertiesCard(
    boxId: String,
    meta: MarkdownBoxMeta,
    colors: ReaderColors,
    horizontalPadding: Dp,
    onTagClick: ((String) -> Unit)?,
    expanded: Boolean = !meta.defaultFolded,
    onToggle: (() -> Unit)? = null,
) {
    var localExpanded by remember(boxId, meta.defaultFolded) { mutableStateOf(!meta.defaultFolded) }
    val isExpanded = if (onToggle != null) expanded else localExpanded
    val handleToggle: () -> Unit = {
        if (onToggle != null) {
            onToggle()
        } else {
            localExpanded = !localExpanded
        }
    }
    val shape = RoundedCornerShape(12.dp)
    Surface(
        color = colors.propertiesBackground,
        contentColor = colors.text,
        shape = shape,
        border = BorderStroke(1.dp, colors.propertiesBorder),
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 6.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (meta.collapsible) {
                            Modifier
                                .semantics {
                                    stateDescription = if (isExpanded) "Expanded" else "Collapsed"
                                }
                                .clickable(role = Role.Button, onClick = handleToggle)
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = colors.propertiesKeyText,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = meta.title?.text?.takeIf { it.isNotBlank() } ?: "Properties",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.propertiesKeyText,
                    modifier = Modifier.weight(1f),
                )
                if (meta.collapsible) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = colors.propertiesKeyText,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (isExpanded) {
                HorizontalDivider(color = colors.propertiesBorder, thickness = 1.dp)
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    meta.properties.forEach { entry ->
                        MarkdownPropertyRow(
                            entry = entry,
                            colors = colors,
                            onTagClick = onTagClick,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarkdownPropertyRow(
    entry: MarkdownPropertyEntry,
    colors: ReaderColors,
    onTagClick: ((String) -> Unit)?,
) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = entry.key,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = colors.propertiesKeyText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .width(104.dp)
                .padding(end = 10.dp, top = 2.dp),
        )
        val kind = entry.valueType.trim().lowercase()
        when (kind) {
            "tags" -> {
                val tokens = entry.value.split(',', '\n')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                if (tokens.isEmpty()) {
                    Text(
                        text = entry.value,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.text,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        tokens.forEach { rawTag ->
                            val displayTag = if (rawTag.startsWith("#")) rawTag else "#$rawTag"
                            Surface(
                                color = colors.tagPillBackground,
                                contentColor = colors.tagPillText,
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, colors.tagPillBorder),
                                tonalElevation = 0.dp,
                                modifier = Modifier.then(
                                    if (onTagClick != null) {
                                        Modifier.clickable(role = Role.Button) { onTagClick(rawTag) }
                                    } else {
                                        Modifier
                                    },
                                ),
                            ) {
                                Text(
                                    text = displayTag,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.tagPillText,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }

            "list" -> {
                val items = entry.value.split(',', '\n')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                if (items.isEmpty()) {
                    Text(
                        text = entry.value,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.text,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        items.forEach { chip ->
                            Surface(
                                color = colors.control,
                                contentColor = colors.text,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, colors.propertiesBorder),
                                tonalElevation = 0.dp,
                            ) {
                                Text(
                                    text = chip,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.text,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }

            else -> {
                Text(
                    text = entry.value,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (kind == "link") colors.unresolvedLinkText else colors.text,
                    modifier = Modifier.weight(1f).padding(top = 2.dp),
                )
            }
        }
    }
}

/** Compact card for local bundle attachments, external embeds, and unavailable targets. */
@Composable
internal fun MarkdownEmbedCard(
    meta: MarkdownBoxMeta,
    fallbackLabel: String?,
    colors: ReaderColors,
    horizontalPadding: Dp,
    onOpenWebUrl: (String) -> Unit,
) {
    val attachmentKind = MarkdownBundleAttachmentKind.fromEmbedKind(meta.embedKind)
    val target = if (attachmentKind != null) meta.embedTarget.orEmpty() else meta.embedTarget?.trim().orEmpty()
    val openAttachment = LocalOpenMarkdownBundleAttachment.current
    val isWeb = attachmentKind == null && isWebEmbedUrl(target)
    val onOpen: (() -> Unit)? = when {
        attachmentKind != null && target.isNotEmpty() && openAttachment != null ->
            ({ openAttachment(MarkdownBundleAttachment(attachmentKind, target)) })
        isWeb -> ({ onOpenWebUrl(target) })
        else -> null
    }
    val kindLabel = markdownEmbedKindLabel(meta.embedKind)
    val displayTarget = if (attachmentKind == null) target else {
        val (path, fragment) = markdownBundleLinkSource(target, "")
        if (fragment.isEmpty()) path else "$path#$fragment"
    }
    val primaryLabel = displayTarget.ifEmpty {
        meta.title?.text?.takeIf { it.isNotBlank() } ?: fallbackLabel ?: kindLabel
    }
    val secondaryLabel = fallbackLabel
        ?.takeIf { it.isNotBlank() && !it.equals(primaryLabel, ignoreCase = true) }
    val shape = RoundedCornerShape(12.dp)
    Surface(
        color = colors.embedCardBackground,
        contentColor = colors.text,
        shape = shape,
        border = BorderStroke(1.dp, colors.embedCardBorder),
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 6.dp)
            .clip(shape)
            .then(
                if (onOpen != null) {
                    Modifier.clickable(role = Role.Button, onClick = onOpen)
                } else {
                    Modifier
                },
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Surface(
                color = colors.control,
                contentColor = if (onOpen != null) colors.accent else colors.secondaryText,
                shape = RoundedCornerShape(8.dp),
                tonalElevation = 0.dp,
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = markdownEmbedKindIcon(meta.embedKind),
                        contentDescription = kindLabel,
                        tint = if (onOpen != null) colors.accent else colors.secondaryText,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = kindLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = colors.propertiesKeyText,
                )
                Text(
                    text = primaryLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (secondaryLabel != null) {
                    Text(
                        text = secondaryLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.secondaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (isWeb) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = "Open link",
                    tint = colors.accent,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

internal val MARKDOWN_FRAME_OUTER_GAP_DP = 6.dp

internal val MARKDOWN_NESTED_TOP_GAP_DP = 4.dp

internal val MARKDOWN_FRAME_BOTTOM_CONTENT_PAD_DP = 6.dp

private val MARKDOWN_CALLOUT_ACCENT_BAR_DP = 3.5.dp

/** Distinct Material Rounded icon for all 13 canonical Obsidian callout types. */
internal fun markdownCalloutIcon(type: String?): ImageVector = when (canonicalMarkdownCalloutType(type)) {
    "abstract" -> Icons.Rounded.Description
    "info" -> Icons.Rounded.Info
    "todo" -> Icons.Rounded.CheckCircleOutline
    "tip" -> Icons.Rounded.Lightbulb
    "success" -> Icons.Rounded.Check
    "question" -> Icons.AutoMirrored.Rounded.HelpOutline
    "warning" -> Icons.Rounded.WarningAmber
    "failure" -> Icons.Rounded.Cancel
    "danger" -> Icons.Rounded.Bolt
    "bug" -> Icons.Rounded.BugReport
    "example" -> Icons.AutoMirrored.Rounded.FormatListBulleted
    "quote" -> Icons.Rounded.FormatQuote
    else -> Icons.Rounded.Edit
}

/** Default capitalized label when a callout omits an explicit title. */
internal fun markdownCalloutDefaultTitle(type: String?): String {
    val raw = type?.trim()?.takeIf { it.isNotEmpty() } ?: canonicalMarkdownCalloutType(type)
    return raw.replaceFirstChar { ch ->
        if (ch.isLowerCase()) ch.titlecase() else ch.toString()
    }
}

/** Normalized uppercase header label for fenced code blocks (`KOTLIN`, `PYTHON`, `DIFF`, or `CODE`). */
internal fun normalizeCodeBlockLanguageLabel(language: String?): String =
    language?.trim()?.takeIf { it.isNotEmpty() }?.uppercase() ?: "CODE"

internal fun resolveMarkdownBoxHeaderTitle(
    meta: MarkdownBoxMeta,
    element: ContentElement,
): AnnotatedString {
    meta.title?.takeIf { it.text.isNotBlank() }?.let { return it }
    (element as? ContentElement.Paragraph)?.text?.takeIf { it.text.isNotBlank() }?.let { return it }
    return AnnotatedString(
        when (meta.kind) {
            MarkdownBoxKind.CALLOUT -> markdownCalloutDefaultTitle(meta.calloutType)
            MarkdownBoxKind.DETAILS -> "Details"
            else -> ""
        },
    )
}

/**
 * Draws all enclosing Markdown `CALLOUT` and `DETAILS` frames in outer-to-inner
 * order, supporting 3+ levels of nesting with distinct left accent bars, tinted
 * backgrounds, nested hairline borders, and clean top/bottom closure (including
 * when a collapsible header is currently folded).
 */
internal fun Modifier.drawMarkdownSemanticFrames(
    frames: List<ReaderPublisherBox>,
    colors: ReaderColors,
    columnLeftPx: Float,
    columnWidthPx: Float,
    partStartsElement: Boolean,
    partEndsElement: Boolean,
    collapsedHeaderBoxId: String?,
    rtl: Boolean,
): Modifier {
    if (frames.isEmpty()) return this
    return drawBehind {
        // Nothing here has a side of its own but the frame, so a right-to-left one is the same drawing mirrored.
        scale(if (rtl) -1f else 1f, 1f, Offset((columnLeftPx + columnWidthPx / 2f).coerceIn(0f, size.width), 0f)) {
        val baseLeft = columnLeftPx.coerceIn(0f, size.width)
        val baseRight = (columnLeftPx + columnWidthPx).coerceIn(baseLeft, size.width)
        val stepLeftPx = MARKDOWN_NESTED_STEP_LEFT_DP.toPx()
        val stepRightPx = MARKDOWN_NESTED_STEP_RIGHT_DP.toPx()
        val outerGapPx = MARKDOWN_FRAME_OUTER_GAP_DP.toPx()
        val nestedTopGapPx = MARKDOWN_NESTED_TOP_GAP_DP.toPx()
        val accentWidthPx = MARKDOWN_CALLOUT_ACCENT_BAR_DP.toPx()
        val borderPx = 1.dp.toPx()
        val minFrameWidthPx = 48.dp.toPx()

        for ((index, box) in frames.withIndex()) {
            val meta = box.boxMeta ?: continue
            val depth = index.coerceAtMost(MAX_MARKDOWN_NESTED_INSET_DEPTH)
            val left = (baseLeft + stepLeftPx * depth).coerceAtMost(baseRight - minFrameWidthPx).coerceAtLeast(baseLeft)
            val right = (baseRight - stepRightPx * depth).coerceAtLeast(left + 2f).coerceAtMost(baseRight)
            val boxWidth = right - left
            if (boxWidth <= 1f || size.height <= 0f) continue

            val drawTop = partStartsElement && box.startsAtElement
            val drawBottom = (partEndsElement && box.endsAtElement) || box.id == collapsedHeaderBoxId
            val topY = if (drawTop) {
                if (depth == 0) outerGapPx else nestedTopGapPx
            } else {
                0f
            }
            val bottomInset = if (drawBottom) {
                if (depth == 0) outerGapPx else outerGapPx + (depth * 2).dp.toPx().coerceAtMost(6.dp.toPx())
            } else {
                0f
            }
            val bottomY = (size.height - bottomInset).coerceAtLeast(topY + 1f)
            val boxHeight = bottomY - topY

            when (meta.kind) {
                MarkdownBoxKind.CALLOUT -> {
                    val palette = colors.markdownCallout(meta.calloutType)
                    drawRect(
                        color = palette.background,
                        topLeft = Offset(left, topY),
                        size = Size(boxWidth, boxHeight),
                    )
                    drawRect(
                        color = palette.accent,
                        topLeft = Offset(left, topY),
                        size = Size(accentWidthPx.coerceAtMost(boxWidth), boxHeight),
                    )
                    val frameBorderColor = if (depth > 0) {
                        palette.accent.copy(alpha = 0.28f)
                    } else {
                        palette.accent.copy(alpha = 0.16f)
                    }
                    drawLine(frameBorderColor, Offset(right, topY), Offset(right, bottomY), borderPx)
                    if (drawTop) {
                        drawLine(frameBorderColor, Offset(left, topY), Offset(right, topY), borderPx)
                    }
                    if (drawBottom) {
                        drawLine(frameBorderColor, Offset(left, bottomY), Offset(right, bottomY), borderPx)
                    }
                }

                MarkdownBoxKind.DETAILS -> {
                    drawRect(
                        color = colors.embedCardBackground,
                        topLeft = Offset(left, topY),
                        size = Size(boxWidth, boxHeight),
                    )
                    drawLine(colors.embedCardBorder, Offset(left, topY), Offset(left, bottomY), borderPx)
                    drawLine(colors.embedCardBorder, Offset(right, topY), Offset(right, bottomY), borderPx)
                    if (drawTop) {
                        drawLine(colors.embedCardBorder, Offset(left, topY), Offset(right, topY), borderPx)
                    }
                    if (drawBottom) {
                        drawLine(colors.embedCardBorder, Offset(left, bottomY), Offset(right, bottomY), borderPx)
                    }
                }

                MarkdownBoxKind.CODE_BLOCK,
                MarkdownBoxKind.PROPERTIES,
                MarkdownBoxKind.EMBED_CARD,
                -> Unit
            }
        }
        }
    }
}

/** A heading stays by its icon whichever way its own words run. */
@Composable
private fun besideIcon(): TextAlign =
    if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left

@Composable
internal fun MarkdownCalloutHeader(
    meta: MarkdownBoxMeta,
    title: AnnotatedString,
    colors: ReaderColors,
    startPadding: Dp,
    endPadding: Dp,
    topOuterGap: Dp,
    bottomOuterGap: Dp,
    isCollapsed: Boolean,
    onToggle: (() -> Unit)?,
    footnotes: FootnoteHandler?,
    searchHighlight: String?,
    highlights: ReaderHighlights?,
    itemIndex: Int,
    charStart: Int,
    invertImages: Boolean,
    bookFonts: Map<String, FontFamily>,
    publisherStyles: Boolean,
) {
    val palette = colors.markdownCallout(meta.calloutType)
    val linkColor = readableReaderForeground(colors.accent, palette.background)
    val decoratedTitle = remember(title, linkColor, footnotes, searchHighlight, colors.accent) {
        title.withFootnoteLinks(linkColor, footnotes)
            .withSearchHighlight(searchHighlight, colors.accent.copy(alpha = 0.3f))
    }
    val bidiTitle = remember(decoratedTitle) { BidiLayoutText.of(decoratedTitle) }
    val fragment = rememberTextFragment(
        highlights = highlights,
        itemIndex = itemIndex,
        charStart = charStart,
        length = title.length,
        bidi = bidiTitle,
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (isCollapsed) -90f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "calloutChevronRotation",
    )
    val rowModifier = Modifier
        .fillMaxWidth()
        .padding(
            start = startPadding,
            end = endPadding,
            top = topOuterGap,
            bottom = bottomOuterGap,
        )
        .then(
            if (meta.collapsible && onToggle != null) {
                Modifier
                    .semantics {
                        stateDescription = if (isCollapsed) "Collapsed" else "Expanded"
                    }
                    .clickable(role = Role.Button, onClick = onToggle)
            } else {
                Modifier
            },
        )
        .padding(start = MARKDOWN_FRAME_CONTENT_LEFT_DP, end = MARKDOWN_FRAME_CONTENT_RIGHT_DP, top = 10.dp, bottom = 10.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = rowModifier,
    ) {
        Icon(
            imageVector = markdownCalloutIcon(meta.calloutType),
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(MARKDOWN_CALLOUT_ICON_DP),
        )
        Spacer(Modifier.width(MARKDOWN_CALLOUT_ICON_GAP_DP))
        ReaderText(
            text = bidiTitle.display,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.SemiBold,
                color = palette.titleColor,
                textAlign = besideIcon(),
            ),
            onTextLayout = { fragment?.layout = it },
            invertImages = invertImages,
            bookFonts = bookFonts,
            publisherStyles = publisherStyles,
            modifier = Modifier
                .weight(1f)
                .readerHighlights(fragment, highlights),
        )
        if (meta.collapsible) {
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (isCollapsed) "Expand" else "Collapse",
                tint = palette.titleColor,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = chevronRotation },
            )
        }
    }
}

@Composable
internal fun MarkdownDetailsHeader(
    meta: MarkdownBoxMeta,
    title: AnnotatedString,
    colors: ReaderColors,
    startPadding: Dp,
    endPadding: Dp,
    topOuterGap: Dp,
    bottomOuterGap: Dp,
    isCollapsed: Boolean,
    onToggle: (() -> Unit)?,
    footnotes: FootnoteHandler?,
    searchHighlight: String?,
    highlights: ReaderHighlights?,
    itemIndex: Int,
    charStart: Int,
    invertImages: Boolean,
    bookFonts: Map<String, FontFamily>,
    publisherStyles: Boolean,
) {
    val linkColor = readableReaderForeground(colors.accent, colors.embedCardBackground)
    val decoratedTitle = remember(title, linkColor, footnotes, searchHighlight, colors.accent) {
        title.withFootnoteLinks(linkColor, footnotes)
            .withSearchHighlight(searchHighlight, colors.accent.copy(alpha = 0.3f))
    }
    val bidiTitle = remember(decoratedTitle) { BidiLayoutText.of(decoratedTitle) }
    val fragment = rememberTextFragment(
        highlights = highlights,
        itemIndex = itemIndex,
        charStart = charStart,
        length = title.length,
        bidi = bidiTitle,
    )
    val chevronRotation by animateFloatAsState(
        targetValue = when {
            isCollapsed -> 0f
            LocalLayoutDirection.current == LayoutDirection.Rtl -> -90f
            else -> 90f
        },
        animationSpec = tween(durationMillis = 160),
        label = "detailsDisclosureRotation",
    )
    val rowModifier = Modifier
        .fillMaxWidth()
        .padding(
            start = startPadding,
            end = endPadding,
            top = topOuterGap,
            bottom = bottomOuterGap,
        )
        .then(
            if (meta.collapsible && onToggle != null) {
                Modifier
                    .semantics {
                        stateDescription = if (isCollapsed) "Collapsed" else "Expanded"
                    }
                    .clickable(role = Role.Button, onClick = onToggle)
            } else {
                Modifier
            },
        )
        .padding(start = 10.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = rowModifier,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = if (isCollapsed) "Expand" else "Collapse",
            tint = colors.propertiesKeyText,
            modifier = Modifier
                .size(20.dp)
                .graphicsLayer { rotationZ = chevronRotation },
        )
        Spacer(Modifier.width(6.dp))
        ReaderText(
            text = bidiTitle.display,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.Medium,
                color = colors.text,
                textAlign = besideIcon(),
            ),
            onTextLayout = { fragment?.layout = it },
            invertImages = invertImages,
            bookFonts = bookFonts,
            publisherStyles = publisherStyles,
            modifier = Modifier
                .weight(1f)
                .readerHighlights(fragment, highlights),
        )
    }
}

@Composable
internal fun MarkdownCodeBlock(
    element: ContentElement,
    textOverride: AnnotatedString?,
    meta: MarkdownBoxMeta,
    drawTop: Boolean,
    drawBottom: Boolean,
    settings: ReaderSettings,
    fontSize: Float,
    colors: ReaderColors,
    bookFonts: Map<String, FontFamily>,
    language: String?,
    searchHighlight: String?,
    highlights: ReaderHighlights?,
    itemIndex: Int,
    charStart: Int,
    invertImages: Boolean,
) {
    val clipboard = LocalClipboard.current
    val clipboardScope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val langLabel = remember(meta.codeLanguage) { normalizeCodeBlockLanguageLabel(meta.codeLanguage) }
    val rawParagraph = element as? ContentElement.Paragraph
    val rawCodeText = textOverride ?: rawParagraph?.text ?: AnnotatedString(meta.rawCopyText.orEmpty())
    val copyPayload = meta.rawCopyText?.takeIf { it.isNotEmpty() } ?: rawCodeText.text
    var copiedNonce by remember { mutableIntStateOf(0) }
    var recentlyCopied by remember { mutableStateOf(false) }
    LaunchedEffect(copiedNonce) {
        if (copiedNonce > 0) {
            recentlyCopied = true
            delay(1800.milliseconds)
            recentlyCopied = false
        }
    }

    val shape = RoundedCornerShape(
        topStart = if (drawTop) 8.dp else 0.dp,
        topEnd = if (drawTop) 8.dp else 0.dp,
        bottomEnd = if (drawBottom) 8.dp else 0.dp,
        bottomStart = if (drawBottom) 8.dp else 0.dp,
    )
    Surface(
        color = colors.codeBlockBackground,
        contentColor = colors.text,
        shape = shape,
        border = BorderStroke(1.dp, colors.codeBlockBorder),
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (drawTop) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.codeHeaderBackground)
                        .padding(start = 12.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                ) {
                    Text(
                        text = langLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.codeHeaderText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (copyPayload.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        val copyTint = if (recentlyCopied) colors.accent else colors.codeHeaderText
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(role = Role.Button) {
                                    clipboardScope.launch {
                                        clipboard.setClipEntry(
                                            ClipEntry(android.content.ClipData.newPlainText(langLabel, copyPayload)),
                                        )
                                    }
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    copiedNonce++
                                }
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                        ) {
                            Icon(
                                imageVector = if (recentlyCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = if (recentlyCopied) "Copied" else "Copy code",
                                tint = copyTint,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (recentlyCopied) "Copied" else "Copy",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = copyTint,
                            )
                        }
                    }
                }
                HorizontalDivider(color = colors.codeBlockBorder, thickness = 1.dp)
            }

            val codeStyle = remember(rawParagraph, settings, fontSize, bookFonts, language, colors.text) {
                val base = if (rawParagraph != null) {
                    ReaderMetrics.textStyle(
                        element = rawParagraph,
                        settings = settings,
                        fontSize = fontSize,
                        isParagraphStart = false,
                        bookFonts = bookFonts,
                        language = language,
                    )
                } else {
                    androidx.compose.ui.text.TextStyle(
                        fontSize = (fontSize * 0.88f).sp,
                        lineHeight = (fontSize * 0.88f * 1.45f).sp,
                    )
                }
                base.copy(
                    fontFamily = FontFamily.Monospace,
                    color = colors.text,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                )
            }
            val decoratedCode = remember(rawCodeText, searchHighlight, colors.accent) {
                rawCodeText.withSearchHighlight(searchHighlight, colors.accent.copy(alpha = 0.3f))
            }
            val bidiCode = remember(decoratedCode) { BidiLayoutText.of(decoratedCode) }
            val fragment = rememberTextFragment(
                highlights = highlights,
                itemIndex = itemIndex,
                charStart = charStart,
                length = rawCodeText.length,
                bidi = bidiCode,
            )
            val codeLayoutState = remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
            val hasDiffTokens = remember(bidiCode.display) {
                bidiCode.display.getStringAnnotations(MARKDOWN_SYNTAX_TAG, 0, bidiCode.display.length)
                    .any { it.item == "add" || it.item == "del" }
            }
            val codeMeasurer = rememberTextMeasurer()
            val density = LocalDensity.current
            val naturalWidthPx = remember(bidiCode.display, codeStyle, codeMeasurer, density) {
                if (bidiCode.display.isEmpty()) 0 else {
                    codeMeasurer.measure(
                        text = bidiCode.display,
                        style = codeStyle,
                        softWrap = false,
                        constraints = Constraints(),
                    ).size.width
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = MARKDOWN_CODE_BODY_PADDING_DP),
            ) {
                val availablePx = constraints.maxWidth.coerceAtLeast(1)
                val needsHorizontalScroll = naturalWidthPx > availablePx
                val diffBgModifier = if (hasDiffTokens) {
                    Modifier.drawBehind {
                        val layout = codeLayoutState.value ?: return@drawBehind
                        val text = bidiCode.display
                        val addedBg = colors.markdownSyntax.diffAddedBg
                        val deletedBg = colors.markdownSyntax.diffDeletedBg
                        for (ann in text.getStringAnnotations(MARKDOWN_SYNTAX_TAG, 0, text.length)) {
                            val bg = when (ann.item) {
                                "add" -> addedBg
                                "del" -> deletedBg
                                else -> null
                            } ?: continue
                            if (ann.start >= text.length) continue
                            val startLine = layout.getLineForOffset(ann.start.coerceIn(0, text.length - 1))
                            val endOffset = (ann.end - 1).coerceIn(ann.start, text.length - 1)
                            val endLine = layout.getLineForOffset(endOffset)
                            val top = layout.getLineTop(startLine)
                            val bottom = layout.getLineBottom(endLine)
                            if (bottom > top) {
                                drawRect(
                                    color = bg,
                                    topLeft = Offset(0f, top),
                                    size = Size(size.width, bottom - top),
                                )
                            }
                        }
                    }
                } else {
                    Modifier
                }

                if (needsHorizontalScroll) {
                    val scrollState = rememberScrollState()
                    val fadeColor = colors.codeBlockBackground
                    val trackColor = colors.track
                    val thumbColor = colors.secondaryText
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clipToBounds()
                            .drawWithContent {
                                drawContent()
                                val textHeight = (size.height - MARKDOWN_CODE_BODY_PADDING_DP.roundToPx()).coerceAtLeast(0f)
                                val fadePx = 16.dp.toPx().coerceAtMost(size.width * 0.2f)
                                if (scrollState.canScrollForward && fadePx > 1f) {
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(Color.Transparent, fadeColor),
                                            startX = size.width - fadePx,
                                            endX = size.width,
                                        ),
                                        topLeft = Offset(size.width - fadePx, 0f),
                                        size = Size(fadePx, textHeight),
                                    )
                                }
                                if (scrollState.canScrollBackward && fadePx > 1f) {
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(fadeColor, Color.Transparent),
                                            startX = 0f,
                                            endX = fadePx,
                                        ),
                                        topLeft = Offset(0f, 0f),
                                        size = Size(fadePx, textHeight),
                                    )
                                }
                                val maxScroll = scrollState.maxValue
                                if (maxScroll > 0 && maxScroll < Int.MAX_VALUE && textHeight > 0f) {
                                    val barHeight = MARKDOWN_CODE_SCROLLBAR_HEIGHT_DP.toPx()
                                    val barTop = textHeight + MARKDOWN_CODE_SCROLLBAR_GAP_DP.toPx()
                                    val corner = CornerRadius(barHeight / 2f, barHeight / 2f)
                                    drawRoundRect(
                                        color = trackColor,
                                        topLeft = Offset(0f, barTop),
                                        size = Size(size.width, barHeight),
                                        cornerRadius = corner,
                                    )
                                    val totalSpan = (size.width + maxScroll.toFloat()).coerceAtLeast(size.width)
                                    val thumbWidth = (size.width * (size.width / totalSpan))
                                        .coerceIn(24.dp.toPx().coerceAtMost(size.width), size.width)
                                    val progress = (scrollState.value.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f)
                                    drawRoundRect(
                                        color = thumbColor,
                                        topLeft = Offset((size.width - thumbWidth) * progress, barTop),
                                        size = Size(thumbWidth, barHeight),
                                        cornerRadius = corner,
                                    )
                                }
                            },
                    ) {
                        ReaderText(
                            text = bidiCode.display,
                            style = codeStyle,
                            softWrap = false,
                            onTextLayout = { layout ->
                                codeLayoutState.value = layout
                                fragment?.layout = layout
                            },
                            invertImages = invertImages,
                            bookFonts = bookFonts,
                            publisherStyles = settings.bookStyles,
                            maxWidthPx = null,
                            modifier = Modifier
                                .padding(bottom = MARKDOWN_CODE_BODY_PADDING_DP)
                                .horizontalScroll(
                                    state = scrollState,
                                    enabled = scrollState.maxValue > 0,
                                )
                                .then(diffBgModifier)
                                .readerHighlights(fragment, highlights),
                        )
                    }
                } else {
                    ReaderText(
                        text = bidiCode.display,
                        style = codeStyle,
                        softWrap = true,
                        onTextLayout = { layout ->
                            codeLayoutState.value = layout
                            fragment?.layout = layout
                        },
                        invertImages = invertImages,
                        bookFonts = bookFonts,
                        publisherStyles = settings.bookStyles,
                        maxWidthPx = availablePx,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = MARKDOWN_CODE_BODY_PADDING_DP)
                            .then(diffBgModifier)
                            .readerHighlights(fragment, highlights),
                    )
                }
            }
        }
    }
}
