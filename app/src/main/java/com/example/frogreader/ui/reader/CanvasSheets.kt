package com.example.frogreader.ui.reader

import android.content.ClipData
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.frogreader.R
import com.example.frogreader.data.parser.MarkdownBundleArchive
import com.example.frogreader.data.parser.MarkdownBundleFileKind
import com.example.frogreader.data.parser.encodeMarkdownBundleAttachment
import com.example.frogreader.ui.components.FrogSheet
import com.example.frogreader.ui.components.SheetButton
import com.example.frogreader.ui.components.SheetHeading
import com.example.frogreader.ui.components.SheetQuestion
import com.example.frogreader.ui.components.SheetRow
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.library.FrogSearchField
import com.example.frogreader.ui.library.fileKindIconRes
import com.example.frogreader.ui.library.formatFileSize
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.sheetControl
import kotlinx.coroutines.launch

/** What can be done with a card. Every action runs once its panel is gone. */
internal class CanvasCardActions(
    val onFocus: (MarkdownCanvasNode) -> Unit,
    /** Null where notes cannot be opened from. */
    val onOpenNote: ((path: String) -> Unit)?,
    val onOpenAttachment: (MarkdownBundleAttachment) -> Unit,
    val onOpenFile: (path: String, kind: MarkdownBundleFileKind) -> Unit,
    val onOpenLink: (url: String) -> Unit,
)

/** A card in full: what it says and where it leads. */
@Composable
internal fun CanvasCardSheet(node: MarkdownCanvasNode, resources: MarkdownCanvasResources, colors: ReaderColors, actions: CanvasCardActions, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val palette = colors.canvasPalette
    val accent = resolveCanvasAccent(node.color, palette)
    val file = resources.filesByNodeId[node.id].takeIf { node.type == MarkdownCanvasNodeType.FILE }
    val link = (node.url ?: node.label).takeIf { node.type == MarkdownCanvasNodeType.LINK }
    val missing = stringResource(R.string.reader_bundle_canvas_missing_file)
    val (title, detail) = when (node.type) {
        MarkdownCanvasNodeType.TEXT -> ((resources.textBlocksByNodeId[node.id]?.firstOrNull { it is CanvasMarkdownBlock.Heading } as? CanvasMarkdownBlock.Heading)
            ?.text ?: stringResource(R.string.reader_bundle_canvas_text_badge)) to null
        MarkdownCanvasNodeType.GROUP -> stringResource(R.string.reader_bundle_canvas_group_badge).let { group ->
            node.label.ifBlank { group } to group.takeIf { node.label.isNotBlank() }
        }
        MarkdownCanvasNodeType.LINK -> (canvasLinkHost(link.orEmpty()) ?: stringResource(R.string.reader_bundle_canvas_link_badge)) to link
        MarkdownCanvasNodeType.FILE -> when (file) {
            is CanvasResolvedFile.Note -> file.displayTitle to listOfNotNull(file.folderHint, file.subpath).joinToString(" · ")
            is CanvasResolvedFile.Image -> file.displayName to file.archivePath.substringBeforeLast('/', "")
            is CanvasResolvedFile.Attachment -> file.displayName to listOfNotNull(file.folderHint, formatFileSize(file.sizeBytes)).joinToString(" · ")
            is CanvasResolvedFile.Missing, null -> (node.file?.substringAfterLast('/') ?: node.label) to missing
        }
    }

    FrogSheet(onDismiss) { close ->
        fun leave(action: () -> Unit) = close { onDismiss(); action() }
        Spacer(Modifier.height(12.dp))
        SheetHeading(title, detail, null, { close(onDismiss) }) {
            Box(Modifier.size(44.dp).background(if (accent == null) scheme.highlightSurface else palette.tinted(palette.card, accent),
                RoundedCornerShape(14.dp)), Alignment.Center) {
                Icon(frogIcon(canvasNodeIcon(node, resources)), null, Modifier.size(20.dp), tint = accent ?: scheme.onHighlightSurface)
            }
        }
        val blocks = (file as? CanvasResolvedFile.Note)?.blocks ?: resources.textBlocksByNodeId[node.id].orEmpty()
        val plain = (file as? CanvasResolvedFile.Note)?.markdown ?: node.text
        if (file is CanvasResolvedFile.Image) AsyncImage(rememberReaderImageRequest(file.imageRef, 1600, 1600), file.displayName,
            Modifier.padding(top = 14.dp).fillMaxWidth().heightIn(min = 120.dp, max = 380.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Fit)
        // The buttons under a long note stay in sight.
        else if (blocks.isNotEmpty() || plain.isNotBlank()) Column(
            Modifier.padding(top = 14.dp).fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
        ) {
            if (blocks.isNotEmpty()) CanvasMarkdownContent(blocks, colors, resources.inlineImageRefs, compact = false)
            else Text(plain, fontSize = 14.5.sp, lineHeight = 21.sp, letterSpacing = 0.sp)
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            @Composable fun action(label: Int, @DrawableRes icon: Int?, main: Boolean = false, onClick: () -> Unit) = SheetButton(
                stringResource(label), onClick, Modifier.weight(1f), icon = icon,
                color = if (main) scheme.highlightSurface else scheme.sheetControl, contentColor = if (main) scheme.onHighlightSurface else scheme.onSurface)
            val native = (file as? CanvasResolvedFile.Attachment)?.let { nativeAttachment(it, node) }
            // A link and a file with a viewer of its own already have two ways to go.
            if (link == null && native == null) action(R.string.reader_bundle_canvas_focus, R.drawable.ic_fr_focus) { leave { actions.onFocus(node) } }
            when (file) {
                is CanvasResolvedFile.Note -> actions.onOpenNote?.let { open ->
                    action(R.string.reader_bundle_canvas_open_note, null, main = true) { leave { open(file.archivePath) } }
                }
                is CanvasResolvedFile.Image -> action(R.string.markdown_bundle_open_with, R.drawable.ic_fr_external_link) {
                    actions.onOpenFile(file.archivePath, MarkdownBundleFileKind.IMAGE)
                }
                is CanvasResolvedFile.Attachment -> {
                    action(R.string.markdown_bundle_open_with, R.drawable.ic_fr_external_link) { actions.onOpenFile(file.archivePath, file.kind) }
                    if (native != null) action(R.string.reader_bundle_canvas_open_file, null, main = true) { leave { actions.onOpenAttachment(native) } }
                }
                else -> if (link != null) {
                    action(R.string.reader_bundle_canvas_copy_link, R.drawable.ic_fr_copy) {
                        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Canvas link", link))) }
                    }
                    action(R.string.reader_bundle_canvas_open_link, R.drawable.ic_fr_external_link, main = true) { actions.onOpenLink(link) }
                }
            }
        }
    }
}

private fun nativeAttachment(file: CanvasResolvedFile.Attachment, node: MarkdownCanvasNode): MarkdownBundleAttachment? {
    val kind = when (file.kind) {
        MarkdownBundleFileKind.PDF -> MarkdownBundleAttachmentKind.PDF
        MarkdownBundleFileKind.CANVAS -> MarkdownBundleAttachmentKind.CANVAS
        MarkdownBundleFileKind.BASE -> MarkdownBundleAttachmentKind.BASE
        else -> return null
    }
    return MarkdownBundleAttachment(kind, encodeMarkdownBundleAttachment(
        MarkdownBundleArchive.Destination(file.archivePath, node.subpath?.removePrefix("#").orEmpty())))
}

/** Every card and group of the board by name. Choosing one brings the board to it. */
@Composable
internal fun CanvasSearchSheet(board: MarkdownCanvas, resources: MarkdownCanvasResources, onChoose: (MarkdownCanvasNode) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val entries = remember(board, resources) {
        board.nodes.map { node ->
            val title = canvasNodeDisplayTitle(node, resources)
            Triple(node, title, canvasNodeSearchSubtitle(node, resources).takeIf { it.isNotBlank() })
        }
    }
    val words = query.trim()
    val found = remember(entries, words) {
        if (words.isEmpty()) entries else entries.filter { (node, title, detail) ->
            title.contains(words, ignoreCase = true) || detail.orEmpty().contains(words, ignoreCase = true) || node.text.contains(words, ignoreCase = true)
        }
    }
    FrogSheet(onDismiss, typing = true) { close ->
        val scheme = MaterialTheme.colorScheme
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        SheetQuestion(stringResource(R.string.reader_bundle_canvas_search), null) { close(onDismiss) }
        FrogSearchField(query, { query = it }, stringResource(R.string.reader_bundle_canvas_search_placeholder), Modifier.fillMaxWidth(),
            containerColor = scheme.sheetControl, focusRequester = focus)
        Spacer(Modifier.height(12.dp))
        // One height for every search, so the panel does not jump with each letter.
        Box(Modifier.fillMaxWidth().height(320.dp)) {
            if (found.isEmpty()) Text(stringResource(R.string.reader_bundle_canvas_search_empty), Modifier.fillMaxWidth().padding(vertical = 28.dp),
                color = scheme.onSurfaceVariant, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp, textAlign = TextAlign.Center)
            else LazyColumn(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                itemsIndexed(found, key = { _, entry -> entry.first.id }) { index, (node, title, detail) ->
                    SheetRow(canvasNodeIcon(node, resources), title, { close { onDismiss(); onChoose(node) } },
                        first = index == 0, last = index == found.lastIndex, detail = detail)
                }
            }
        }
    }
}

@DrawableRes
private fun canvasNodeIcon(node: MarkdownCanvasNode, resources: MarkdownCanvasResources): Int = when (node.type) {
    MarkdownCanvasNodeType.GROUP -> R.drawable.ic_fr_folder
    MarkdownCanvasNodeType.TEXT -> R.drawable.ic_fr_sticky_note
    MarkdownCanvasNodeType.LINK -> R.drawable.ic_fr_globe
    MarkdownCanvasNodeType.FILE -> when (val file = resources.filesByNodeId[node.id]) {
        is CanvasResolvedFile.Note -> R.drawable.ic_fr_file_text
        is CanvasResolvedFile.Image -> R.drawable.ic_fr_image
        is CanvasResolvedFile.Attachment -> fileKindIconRes(file.kind)
        is CanvasResolvedFile.Missing, null -> R.drawable.ic_fr_circle_alert
    }
}

/** The name of the site, or null when the address has none. */
internal fun canvasLinkHost(url: String): String? = runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull()?.takeIf { it.isNotBlank() }

/** The words of a card without the marks of Markdown. */
internal fun plainCardLines(text: String): List<String> = stripMarkdownFrontmatter(text).lineSequence()
    .map { line -> line.trim().replace(LineMark, "").replace(InlineMark, "").trim() }.filter { it.any(Char::isLetterOrDigit) }.toList()

private val LineMark = Regex("""^(?:#{1,6}\s+|>\s*|[-*+]\s+)+(?:\[[ xX]]\s+)?""")
private val InlineMark = Regex("""\*\*|[*`~|]|==|(?<!\w)_|_(?!\w)""")

private fun canvasNodeDisplayTitle(node: MarkdownCanvasNode, resources: MarkdownCanvasResources): String =
    when (node.type) {
        MarkdownCanvasNodeType.GROUP -> node.label.ifBlank { "Group" }
        MarkdownCanvasNodeType.LINK -> {
            val url = node.url ?: node.label
            canvasLinkHost(url) ?: url
        }

        MarkdownCanvasNodeType.TEXT -> {
            val firstLine = plainCardLines(node.text).firstOrNull()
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
        MarkdownCanvasNodeType.TEXT -> plainCardLines(node.text).drop(1).joinToString(" ").take(100)

        MarkdownCanvasNodeType.FILE -> when (val resolved = resources.filesByNodeId[node.id]) {
            is CanvasResolvedFile.Note -> listOfNotNull(resolved.folderHint, resolved.subpath).joinToString(" · ")
            is CanvasResolvedFile.Image -> resolved.archivePath
            is CanvasResolvedFile.Attachment -> resolved.folderHint.orEmpty()
            is CanvasResolvedFile.Missing -> resolved.rawPath
            null -> node.file.orEmpty()
        }
    }
