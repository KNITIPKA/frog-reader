package com.example.frogreader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.frogreader.R
import com.example.frogreader.data.parser.MarkdownBundleFileKind
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.library.fileKindIcon
import com.example.frogreader.ui.library.formatFileSize

/** One card of the board: a text, a note, a picture, another file or a link. Its author's color fills it. */
@Composable
internal fun CanvasCardBox(node: MarkdownCanvasNode, resources: MarkdownCanvasResources, colors: ReaderColors, selected: Boolean) {
    val palette = colors.canvasPalette
    val shape = RoundedCornerShape(16.dp)
    val accent = resolveCanvasAccent(node.color, palette)
    val fill = palette.tinted(palette.card, accent)
    val mark = accent ?: colors.accent

    Box(Modifier.fillMaxSize().clip(shape).background(fill).chosenOutline(selected, colors.accent, shape)) {
        when (node.type) {
            MarkdownCanvasNodeType.TEXT -> {
                val blocks = resources.textBlocksByNodeId[node.id].orEmpty()
                if (blocks.isNotEmpty()) CanvasMarkdownContent(blocks, colors, resources.inlineImageRefs, compact = true,
                    modifier = Modifier.fillMaxSize().padding(14.dp))
                else if (node.text.isNotBlank()) CardText(node.text, colors.text, 13.5.sp, Modifier.padding(14.dp), lines = Int.MAX_VALUE)
                CutText(fill)
            }

            MarkdownCanvasNodeType.FILE -> when (val file = resources.filesByNodeId[node.id]) {
                is CanvasResolvedFile.Note -> Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(fileKindIcon(MarkdownBundleFileKind.NOTE), null, Modifier.size(15.dp), tint = mark)
                        CardText(file.displayTitle, colors.text, 13.5.sp, Modifier.weight(1f), FontWeight.Bold)
                        file.subpath?.takeIf { it.isNotBlank() }?.let { CardText(it, colors.secondaryText, 11.5.sp, Modifier.widthIn(max = 96.dp)) }
                    }
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        if (file.blocks.isNotEmpty()) CanvasMarkdownContent(file.blocks, colors, resources.inlineImageRefs, compact = true,
                            modifier = Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 10.dp))
                        CutText(fill)
                    }
                }

                is CanvasResolvedFile.Image -> AsyncImage(rememberReaderImageRequest(file.imageRef, 1200, 1200), file.displayName,
                    Modifier.fillMaxSize(), contentScale = ContentScale.Fit)

                is CanvasResolvedFile.Attachment -> FileCard(file.displayName,
                    listOfNotNull(file.folderHint, formatFileSize(file.sizeBytes)).joinToString(" · "), fileKindIcon(file.kind), mark, colors)

                is CanvasResolvedFile.Missing, null -> FileCard(
                    (file as? CanvasResolvedFile.Missing)?.displayName ?: node.file?.substringAfterLast('/')?.removeSuffix(".md") ?: node.label,
                    stringResource(R.string.reader_bundle_canvas_missing_file), frogIcon(R.drawable.ic_fr_circle_alert), colors.secondaryText, colors)
            }

            MarkdownCanvasNodeType.LINK -> {
                val url = node.url ?: node.label
                val host = remember(url) { canvasLinkHost(url) }
                Column(Modifier.fillMaxSize().padding(14.dp), Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(frogIcon(R.drawable.ic_fr_globe), null, Modifier.size(18.dp), tint = mark)
                        CardText(host ?: stringResource(R.string.reader_bundle_canvas_link_badge), colors.text, 14.sp, Modifier.weight(1f), FontWeight.Bold)
                    }
                    CardText(url, colors.secondaryText, 12.sp, lines = 4)
                }
            }

            MarkdownCanvasNodeType.GROUP -> Unit
        }
    }
}

/** Text that does not fit melts into the card instead of ending mid-letter. */
@Composable
private fun BoxScope.CutText(fill: Color) = Box(
    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(14.dp).background(Brush.verticalGradient(listOf(fill.copy(alpha = 0f), fill))),
)

@Composable
private fun FileCard(name: String, detail: String, icon: ImageVector, tint: Color, colors: ReaderColors) {
    Column(Modifier.fillMaxSize().padding(14.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(26.dp), tint = tint)
        Spacer(Modifier.height(8.dp))
        CardText(name, colors.text, 13.5.sp, weight = FontWeight.Bold, lines = 2, align = TextAlign.Center)
        if (detail.isNotBlank()) CardText(detail, colors.secondaryText, 11.5.sp, Modifier.padding(top = 3.dp), align = TextAlign.Center)
    }
}

@Composable
private fun CardText(text: String, color: Color, size: TextUnit, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Normal,
    lines: Int = 1, align: TextAlign = TextAlign.Unspecified) = Text(
    text, modifier, color = color, maxLines = lines, overflow = TextOverflow.Ellipsis,
    style = TextStyle(fontSize = size, lineHeight = size * 1.38f, fontWeight = weight, textAlign = align, textDirection = TextDirection.ContentOrLtr),
)
