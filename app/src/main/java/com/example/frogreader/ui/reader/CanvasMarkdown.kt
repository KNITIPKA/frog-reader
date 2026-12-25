package com.example.frogreader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.parser.MarkdownBundleArchive
import com.example.frogreader.data.parser.MarkdownBundleFileEntry
import com.example.frogreader.data.parser.MarkdownBundleFileKind
import com.example.frogreader.data.parser.markdownBundleLinkSource
import java.text.Normalizer
import java.util.Locale

internal sealed interface CanvasResolvedFile {
    data class Note(
        val archivePath: String,
        val displayTitle: String,
        val folderHint: String?,
        val subpath: String?,
        val markdown: String,
        val blocks: List<CanvasMarkdownBlock>,
    ) : CanvasResolvedFile

    data class Image(
        val archivePath: String,
        val displayName: String,
        val imageRef: String,
    ) : CanvasResolvedFile

    data class Attachment(
        val archivePath: String,
        val displayName: String,
        val folderHint: String?,
        val kind: MarkdownBundleFileKind,
        val sizeBytes: Long,
    ) : CanvasResolvedFile

    data class Missing(
        val rawPath: String,
        val displayName: String,
        val subpath: String?,
    ) : CanvasResolvedFile
}

internal data class MarkdownCanvasResources(
    val canvasPath: String,
    val filesByNodeId: Map<String, CanvasResolvedFile>,
    val groupBackgroundsByNodeId: Map<String, String>,
    val inlineImageRefs: Map<String, String>,
    val textBlocksByNodeId: Map<String, List<CanvasMarkdownBlock>>,
)

private const val CANVAS_NOTE_PREVIEW_MAX_BYTES = 48 * 1024
private const val MAX_CANVAS_INLINE_IMAGES = 64

internal suspend fun loadMarkdownCanvasResources(
    book: Book,
    target: String,
    board: MarkdownCanvas,
    repository: BookRepository,
): MarkdownCanvasResources {
    val (canvasPath) = markdownBundleLinkSource(target, "")
    return repository.withMarkdownBundleArchive(book) { archive ->
        resolveCanvasResources(archive, canvasPath, board)
    }
}

internal fun resolveCanvasResources(
    archive: MarkdownBundleArchive,
    canvasPath: String,
    board: MarkdownCanvas,
): MarkdownCanvasResources {
    val inventory = archive.inventory(includeAllImageRefs = false)
    val entriesByPath = inventory.files.associateBy { it.path }
    val entriesByLower = inventory.files.associateBy { it.path.lowercase(Locale.ROOT) }
    val entriesByName = inventory.files.groupBy { it.fileName.lowercase(Locale.ROOT) }
    val rootFolder = detectCanvasBundleRoot(inventory.files, canvasPath)

    fun resolvePath(sourcePath: String, raw: String): MarkdownBundleFileEntry? {
        val cleaned = Normalizer.normalize(raw.trim().removePrefix("/"), Normalizer.Form.NFC)
        if (cleaned.isEmpty()) return null
        val candidates = buildList {
            add(cleaned)
            if (rootFolder.isNotEmpty() && !cleaned.startsWith("$rootFolder/")) {
                add("$rootFolder/$cleaned")
            }
            archive.resolve(sourcePath, "wiki:$cleaned")?.path?.let { add(it) }
            archive.resolve("", "wiki:$cleaned")?.path?.let { add(it) }
            if (rootFolder.isNotEmpty()) {
                archive.resolve("$rootFolder/", "wiki:$cleaned")?.path?.let { add(it) }
            }
        }
        for (candidate in candidates) {
            entriesByPath[candidate]?.let { return it }
            entriesByLower[candidate.lowercase(Locale.ROOT)]?.let { return it }
        }
        if ('/' !in cleaned) {
            val lower = cleaned.lowercase(Locale.ROOT)
            val exact = entriesByName[lower].orEmpty()
            if (exact.size == 1) return exact.single()
            if (!lower.endsWith(".md") && !lower.endsWith(".markdown")) {
                val mdMatches = entriesByName["$lower.md"].orEmpty() + entriesByName["$lower.markdown"].orEmpty()
                if (mdMatches.size == 1) return mdMatches.single()
            }
        }
        return null
    }

    val filesByNodeId = LinkedHashMap<String, CanvasResolvedFile>()
    val groupBackgroundsByNodeId = LinkedHashMap<String, String>()
    val inlineImageRefs = LinkedHashMap<String, String>()
    val textBlocksByNodeId = LinkedHashMap<String, List<CanvasMarkdownBlock>>()

    fun collectInlineImages(sourcePath: String, markdown: String) {
        if (inlineImageRefs.size >= MAX_CANVAS_INLINE_IMAGES) return
        for (target in extractCanvasMarkdownImageTargets(markdown)) {
            if (target in inlineImageRefs || inlineImageRefs.size >= MAX_CANVAS_INLINE_IMAGES) continue
            val entry = resolvePath(sourcePath, target) ?: continue
            if (entry.kind == MarkdownBundleFileKind.IMAGE) {
                archive.imageReference(entry.path)?.let { ref ->
                    inlineImageRefs[target] = ref
                }
            }
        }
    }

    fun stripRootFolder(path: String): String =
        if (rootFolder.isNotEmpty() && path.startsWith("$rootFolder/")) path.removePrefix("$rootFolder/") else path

    for (node in board.nodes) {
        when (node.type) {
            MarkdownCanvasNodeType.TEXT -> {
                val blocks = parseCanvasMarkdownBlocks(node.text)
                textBlocksByNodeId[node.id] = blocks
                collectInlineImages(canvasPath, node.text)
            }

            MarkdownCanvasNodeType.GROUP -> {
                val bg = node.background ?: continue
                val entry = resolvePath(canvasPath, bg) ?: continue
                if (entry.kind == MarkdownBundleFileKind.IMAGE) {
                    archive.imageReference(entry.path)?.let { ref ->
                        groupBackgroundsByNodeId[node.id] = ref
                    }
                }
            }

            MarkdownCanvasNodeType.FILE -> {
                val rawPath = node.file ?: continue
                val entry = resolvePath(canvasPath, rawPath)
                if (entry == null) {
                    val fileName = rawPath.substringAfterLast('/')
                    filesByNodeId[node.id] = CanvasResolvedFile.Missing(
                        rawPath = rawPath,
                        displayName = fileName.removeSuffix(".md").removeSuffix(".markdown"),
                        subpath = node.subpath,
                    )
                    continue
                }
                val relative = stripRootFolder(entry.path)
                val folderHint = relative.substringBeforeLast('/', "").takeIf { it.isNotEmpty() }
                when (entry.kind) {
                    MarkdownBundleFileKind.NOTE -> {
                        val rawBytes = runCatching {
                            archive.readNotePrefix(entry.path, CANVAS_NOTE_PREVIEW_MAX_BYTES)
                        }.getOrNull()
                        val fullText = rawBytes?.decodeToString(throwOnInvalidSequence = false).orEmpty()
                        val sectionMarkdown = extractMarkdownSubpath(fullText, node.subpath)
                        val blocks = parseCanvasMarkdownBlocks(sectionMarkdown)
                        collectInlineImages(entry.path, sectionMarkdown)
                        val displayTitle = entry.fileName
                            .removeSuffix(".md")
                            .removeSuffix(".markdown")
                            .ifBlank { entry.fileName }
                        filesByNodeId[node.id] = CanvasResolvedFile.Note(
                            archivePath = entry.path,
                            displayTitle = displayTitle,
                            folderHint = folderHint,
                            subpath = node.subpath,
                            markdown = sectionMarkdown,
                            blocks = blocks,
                        )
                    }

                    MarkdownBundleFileKind.IMAGE -> {
                        val ref = archive.imageReference(entry.path)
                        if (ref != null) {
                            filesByNodeId[node.id] = CanvasResolvedFile.Image(
                                archivePath = entry.path,
                                displayName = entry.fileName,
                                imageRef = ref,
                            )
                        } else {
                            filesByNodeId[node.id] = CanvasResolvedFile.Attachment(
                                archivePath = entry.path,
                                displayName = entry.fileName,
                                folderHint = folderHint,
                                kind = entry.kind,
                                sizeBytes = entry.sizeBytes,
                            )
                        }
                    }

                    else -> {
                        filesByNodeId[node.id] = CanvasResolvedFile.Attachment(
                            archivePath = entry.path,
                            displayName = entry.fileName,
                            folderHint = folderHint,
                            kind = entry.kind,
                            sizeBytes = entry.sizeBytes,
                        )
                    }
                }
            }

            MarkdownCanvasNodeType.LINK -> Unit
        }
    }

    return MarkdownCanvasResources(
        canvasPath = canvasPath,
        filesByNodeId = filesByNodeId,
        groupBackgroundsByNodeId = groupBackgroundsByNodeId,
        inlineImageRefs = inlineImageRefs,
        textBlocksByNodeId = textBlocksByNodeId,
    )
}

private fun detectCanvasBundleRoot(files: List<MarkdownBundleFileEntry>, canvasPath: String): String {
    if (files.isEmpty()) return ""
    val firstSegment = files.first().path.substringBefore('/', "")
    if (firstSegment.isNotEmpty() && files.all { it.path.startsWith("$firstSegment/") }) {
        return firstSegment
    }
    return canvasPath.substringBefore('/', "").takeIf { seg ->
        seg.isNotEmpty() && files.all { it.path.startsWith("$seg/") }
    }.orEmpty()
}

internal sealed interface CanvasMarkdownBlock {
    data class Heading(val level: Int, val text: String) : CanvasMarkdownBlock
    data class Paragraph(val text: String) : CanvasMarkdownBlock
    data class ListItem(
        val text: String,
        val indent: Int,
        val orderedNumber: String? = null,
        val checked: Boolean? = null,
    ) : CanvasMarkdownBlock

    data class Quote(val lines: List<String>) : CanvasMarkdownBlock
    data class Callout(val calloutType: String, val title: String, val body: List<String>) : CanvasMarkdownBlock
    data class CodeBlock(val language: String?, val code: String) : CanvasMarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : CanvasMarkdownBlock
    data class EmbedImage(val target: String, val alt: String?) : CanvasMarkdownBlock
    data object HorizontalRule : CanvasMarkdownBlock
}

private val FRONTMATTER_REGEX = Regex("""\A---\r?\n.*?\r?\n---(?:\r?\n|\z)""", setOf(RegexOption.DOT_MATCHES_ALL))
private val HEADING_REGEX = Regex("""^\s{0,3}(#{1,6})\s+(.+?)\s*#*\s*$""")
private val HR_REGEX = Regex("""^\s{0,3}(?:(\*\s*){3,}|(-\s*){3,}|(_\s*){3,})$""")
private val FENCE_REGEX = Regex("""^\s{0,3}(`{3,}|~{3,})(.*)$""")
private val TASK_LIST_REGEX = Regex("""^(\s*)(?:[-*+]|\d+[.)])\s+\[([ xX])\]\s+(.*)$""")
private val UNORDERED_LIST_REGEX = Regex("""^(\s*)[-*+]\s+(.*)$""")
private val ORDERED_LIST_REGEX = Regex("""^(\s*)(\d+[.)])\s+(.*)$""")
private val CALLOUT_HEADER_REGEX = Regex("""^>\s*\[!([^\]]+)\][+-]?\s*(.*)$""")
private val WIKI_IMAGE_LINE_REGEX = Regex("""^\s*!\[\[([^\]|]+)(?:\|([^\]]*))?\]\]\s*$""")
private val MD_IMAGE_LINE_REGEX = Regex("""^\s*!\[([^\]]*)\]\(([^)\s]+)(?:\s+"[^"]*")?\)\s*$""")
private val TABLE_SEP_REGEX = Regex("""^\s*\|?(?:\s*:?-{3,}:?\s*\|)+\s*:?-{3,}:?\s*\|?\s*$""")
private val COMMENT_REGEX = Regex("""%%.*?%%""", setOf(RegexOption.DOT_MATCHES_ALL))
private val BLOCK_ID_SUFFIX_REGEX = Regex("""\s+\^([A-Za-z0-9-]+)\s*$""")

internal fun stripMarkdownFrontmatter(source: String): String =
    source.replace("\r\n", "\n").replaceFirst(FRONTMATTER_REGEX, "").trimStart('\n')

/** Extracts a `#Heading` or `#^block-id` subpath from Markdown text, or returns full text if not found. */
internal fun extractMarkdownSubpath(markdown: String, subpath: String?): String {
    val clean = stripMarkdownFrontmatter(markdown)
    val raw = subpath?.trim()?.removePrefix("#")?.trim().orEmpty()
    if (raw.isEmpty()) return clean
    val lines = clean.lines()

    if (raw.startsWith("^")) {
        val blockId = raw.removePrefix("^").trim()
        if (blockId.isEmpty()) return clean
        val matchIndex = lines.indexOfFirst { line ->
            val match = BLOCK_ID_SUFFIX_REGEX.find(line)
            match != null && match.groupValues[1].equals(blockId, ignoreCase = true)
        }
        if (matchIndex >= 0) {
            var start = matchIndex
            while (start > 0 && lines[start - 1].isNotBlank() && !HEADING_REGEX.matches(lines[start - 1])) {
                start--
            }
            return lines.subList(start, matchIndex + 1)
                .joinToString("\n")
                .replace(BLOCK_ID_SUFFIX_REGEX, "")
                .trim()
        }
        return clean
    }

    val targetHeading = normalizeHeadingForMatch(raw.substringAfterLast('#'))
    var startIndex = -1
    var startLevel = 0
    for ((idx, line) in lines.withIndex()) {
        val match = HEADING_REGEX.matchEntire(line) ?: continue
        val level = match.groupValues[1].length
        val headingText = normalizeHeadingForMatch(match.groupValues[2])
        if (headingText == targetHeading) {
            startIndex = idx
            startLevel = level
            break
        }
    }
    if (startIndex < 0) return clean

    var endIndex = lines.size
    for (idx in (startIndex + 1) until lines.size) {
        val match = HEADING_REGEX.matchEntire(lines[idx]) ?: continue
        if (match.groupValues[1].length <= startLevel) {
            endIndex = idx
            break
        }
    }
    return lines.subList(startIndex, endIndex).joinToString("\n").trim()
}

private fun normalizeHeadingForMatch(text: String): String = text
    .replace(Regex("""[*_`~\[\]]"""), "")
    .replace('-', ' ')
    .replace(Regex("""\s+"""), " ")
    .trim()
    .lowercase(Locale.ROOT)

internal fun extractCanvasMarkdownImageTargets(markdown: String): List<String> {
    val results = LinkedHashSet<String>()
    for (line in stripMarkdownFrontmatter(markdown).lines()) {
        WIKI_IMAGE_LINE_REGEX.matchEntire(line)?.let { match ->
            val target = match.groupValues[1].trim()
            if (isImageExtension(target)) results += target
        }
        MD_IMAGE_LINE_REGEX.matchEntire(line)?.let { match ->
            val target = match.groupValues[2].trim().removeSurrounding("<", ">")
            if (isImageExtension(target)) results += target
        }
    }
    return results.toList()
}

private fun isImageExtension(path: String): Boolean {
    val ext = path.substringBefore('#').substringBefore('?').substringAfterLast('.', "").lowercase(Locale.ROOT)
    return ext in setOf("png", "jpg", "jpeg", "jpe", "gif", "webp", "bmp", "avif", "heic", "heif", "svg")
}

internal fun parseCanvasMarkdownBlocks(source: String, maxBlocks: Int = 120): List<CanvasMarkdownBlock> {
    val cleaned = stripMarkdownFrontmatter(source).replace(COMMENT_REGEX, "")
    if (cleaned.isBlank()) return emptyList()
    val lines = cleaned.lines()
    val blocks = ArrayList<CanvasMarkdownBlock>()
    var i = 0

    while (i < lines.size && blocks.size < maxBlocks) {
        val line = lines[i]
        if (line.isBlank()) {
            i++
            continue
        }

        // Fenced code block
        val fenceMatch = FENCE_REGEX.matchEntire(line)
        if (fenceMatch != null) {
            val fenceChars = fenceMatch.groupValues[1]
            val fenceChar = fenceChars.first()
            val language = fenceMatch.groupValues[2].trim().takeIf { it.isNotEmpty() }
            val codeLines = ArrayList<String>()
            i++
            while (i < lines.size) {
                val close = lines[i].trim()
                if (close.length >= fenceChars.length && close.all { it == fenceChar }) {
                    i++
                    break
                }
                codeLines += lines[i]
                i++
            }
            blocks += CanvasMarkdownBlock.CodeBlock(language, codeLines.joinToString("\n"))
            continue
        }

        // Horizontal rule
        if (HR_REGEX.matches(line)) {
            blocks += CanvasMarkdownBlock.HorizontalRule
            i++
            continue
        }

        // Heading
        val headingMatch = HEADING_REGEX.matchEntire(line)
        if (headingMatch != null) {
            blocks += CanvasMarkdownBlock.Heading(
                level = headingMatch.groupValues[1].length,
                text = headingMatch.groupValues[2].replace(BLOCK_ID_SUFFIX_REGEX, "").trim(),
            )
            i++
            continue
        }

        // Standalone image embed
        WIKI_IMAGE_LINE_REGEX.matchEntire(line)?.let { match ->
            val target = match.groupValues[1].trim()
            if (isImageExtension(target)) {
                blocks += CanvasMarkdownBlock.EmbedImage(target, match.groupValues[2].trim().takeIf { it.isNotEmpty() })
                i++
                continue
            }
        }
        MD_IMAGE_LINE_REGEX.matchEntire(line)?.let { match ->
            val target = match.groupValues[2].trim().removeSurrounding("<", ">")
            if (isImageExtension(target)) {
                blocks += CanvasMarkdownBlock.EmbedImage(target, match.groupValues[1].trim().takeIf { it.isNotEmpty() })
                i++
                continue
            }
        }

        // Callout or blockquote
        if (line.trimStart().startsWith(">")) {
            val calloutHeader = CALLOUT_HEADER_REGEX.matchEntire(line.trimStart())
            if (calloutHeader != null) {
                val calloutType = calloutHeader.groupValues[1].trim()
                val explicitTitle = calloutHeader.groupValues[2].trim()
                val title = explicitTitle.ifEmpty {
                    calloutType.replaceFirstChar { it.titlecase(Locale.getDefault()) }
                }
                val body = ArrayList<String>()
                i++
                while (i < lines.size && lines[i].trimStart().startsWith(">")) {
                    body += lines[i].trimStart().removePrefix(">").removePrefix(" ")
                    i++
                }
                blocks += CanvasMarkdownBlock.Callout(calloutType, title, body)
                continue
            }
            val quoteLines = ArrayList<String>()
            while (i < lines.size && lines[i].trimStart().startsWith(">")) {
                quoteLines += lines[i].trimStart().removePrefix(">").removePrefix(" ")
                i++
            }
            blocks += CanvasMarkdownBlock.Quote(quoteLines)
            continue
        }

        // Table (header + separator)
        if ('|' in line && i + 1 < lines.size && TABLE_SEP_REGEX.matches(lines[i + 1])) {
            val headers = splitMarkdownTableRow(line)
            val rows = ArrayList<List<String>>()
            i += 2
            while (i < lines.size && lines[i].isNotBlank() && '|' in lines[i]) {
                rows += splitMarkdownTableRow(lines[i])
                i++
            }
            blocks += CanvasMarkdownBlock.Table(headers, rows)
            continue
        }

        // Task list item
        TASK_LIST_REGEX.matchEntire(line)?.let { match ->
            val indent = (match.groupValues[1].replace("\t", "  ").length / 2).coerceIn(0, 4)
            val checked = match.groupValues[2].equals("x", ignoreCase = true)
            blocks += CanvasMarkdownBlock.ListItem(
                text = match.groupValues[3].replace(BLOCK_ID_SUFFIX_REGEX, "").trim(),
                indent = indent,
                checked = checked,
            )
            i++
            continue
        }

        // Unordered list item
        UNORDERED_LIST_REGEX.matchEntire(line)?.let { match ->
            val indent = (match.groupValues[1].replace("\t", "  ").length / 2).coerceIn(0, 4)
            blocks += CanvasMarkdownBlock.ListItem(
                text = match.groupValues[2].replace(BLOCK_ID_SUFFIX_REGEX, "").trim(),
                indent = indent,
            )
            i++
            continue
        }

        // Ordered list item
        ORDERED_LIST_REGEX.matchEntire(line)?.let { match ->
            val indent = (match.groupValues[1].replace("\t", "  ").length / 2).coerceIn(0, 4)
            blocks += CanvasMarkdownBlock.ListItem(
                text = match.groupValues[3].replace(BLOCK_ID_SUFFIX_REGEX, "").trim(),
                indent = indent,
                orderedNumber = match.groupValues[2],
            )
            i++
            continue
        }

        // Paragraph (accumulate contiguous plain lines)
        val paraLines = ArrayList<String>()
        while (i < lines.size) {
            val candidate = lines[i]
            if (candidate.isBlank() ||
                HEADING_REGEX.matches(candidate) ||
                HR_REGEX.matches(candidate) ||
                FENCE_REGEX.matches(candidate) ||
                candidate.trimStart().startsWith(">") ||
                TASK_LIST_REGEX.matches(candidate) ||
                UNORDERED_LIST_REGEX.matches(candidate) ||
                ORDERED_LIST_REGEX.matches(candidate) ||
                WIKI_IMAGE_LINE_REGEX.matches(candidate) ||
                MD_IMAGE_LINE_REGEX.matches(candidate) ||
                ('|' in candidate && i + 1 < lines.size && TABLE_SEP_REGEX.matches(lines[i + 1]))
            ) {
                break
            }
            paraLines += candidate.replace(BLOCK_ID_SUFFIX_REGEX, "").trimEnd()
            i++
        }
        val text = paraLines.joinToString("\n").trim()
        if (text.isNotEmpty()) {
            blocks += CanvasMarkdownBlock.Paragraph(text)
        }
    }
    return blocks
}

private fun splitMarkdownTableRow(line: String): List<String> = line
    .trim()
    .removePrefix("|")
    .removeSuffix("|")
    .split('|')
    .map { it.trim() }

internal fun parseCanvasMarkdownInline(
    source: String,
    accentColor: Color,
    codeBgColor: Color,
    highlightBgColor: Color,
    tagColor: Color,
): AnnotatedString = buildAnnotatedString {
    val text = source.replace(COMMENT_REGEX, "")
    var i = 0
    val len = text.length

    while (i < len) {
        val ch = text[i]

        // Escaped markdown char
        if (ch == '\\' && i + 1 < len && text[i + 1] in "\\`*_{}[]()#+-.!~=|") {
            append(text[i + 1])
            i += 2
            continue
        }

        // Inline code `...`
        if (ch == '`') {
            val end = text.indexOf('`', i + 1)
            if (end > i + 1) {
                pushStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = codeBgColor,
                        fontSize = 12.5.sp,
                    ),
                )
                append(text.substring(i + 1, end))
                pop()
                i = end + 1
                continue
            }
        }

        // Wikilink [[target|alias]] or embed ![[target]]
        if ((ch == '[' && i + 1 < len && text[i + 1] == '[') ||
            (ch == '!' && i + 2 < len && text[i + 1] == '[' && text[i + 2] == '[')
        ) {
            val startBracket = if (ch == '!') i + 3 else i + 2
            val end = text.indexOf("]]", startBracket)
            if (end > startBracket) {
                val inner = text.substring(startBracket, end)
                val display = inner.substringAfter('|', inner)
                    .substringBefore('#')
                    .substringAfterLast('/')
                    .removeSuffix(".md")
                    .ifBlank { inner.substringBefore('|') }
                pushStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.Medium))
                append(display)
                pop()
                i = end + 2
                continue
            }
        }

        // Markdown link [label](url)
        if (ch == '[') {
            val closeBracket = text.indexOf(']', i + 1)
            if (closeBracket > i + 1 && closeBracket + 1 < len && text[closeBracket + 1] == '(') {
                val closeParen = text.indexOf(')', closeBracket + 2)
                if (closeParen > closeBracket + 2) {
                    val label = text.substring(i + 1, closeBracket)
                    pushStyle(SpanStyle(color = accentColor, textDecoration = TextDecoration.Underline))
                    append(label)
                    pop()
                    i = closeParen + 1
                    continue
                }
            }
        }

        // Highlight ==text==
        if (ch == '=' && i + 1 < len && text[i + 1] == '=') {
            val end = text.indexOf("==", i + 2)
            if (end > i + 2) {
                pushStyle(SpanStyle(background = highlightBgColor))
                append(parseCanvasMarkdownInline(text.substring(i + 2, end), accentColor, codeBgColor, highlightBgColor, tagColor))
                pop()
                i = end + 2
                continue
            }
        }

        // Strikethrough ~~text~~
        if (ch == '~' && i + 1 < len && text[i + 1] == '~') {
            val end = text.indexOf("~~", i + 2)
            if (end > i + 2) {
                pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                append(parseCanvasMarkdownInline(text.substring(i + 2, end), accentColor, codeBgColor, highlightBgColor, tagColor))
                pop()
                i = end + 2
                continue
            }
        }

        // Bold + italic ***text***
        if (ch == '*' && i + 2 < len && text[i + 1] == '*' && text[i + 2] == '*') {
            val end = text.indexOf("***", i + 3)
            if (end > i + 3) {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic))
                append(parseCanvasMarkdownInline(text.substring(i + 3, end), accentColor, codeBgColor, highlightBgColor, tagColor))
                pop()
                i = end + 3
                continue
            }
        }

        // Bold **text** or __text__
        if ((ch == '*' || ch == '_') && i + 1 < len && text[i + 1] == ch) {
            val delim = "$ch$ch"
            val end = text.indexOf(delim, i + 2)
            if (end > i + 2) {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                append(parseCanvasMarkdownInline(text.substring(i + 2, end), accentColor, codeBgColor, highlightBgColor, tagColor))
                pop()
                i = end + 2
                continue
            }
        }

        // Italic *text* or _text_ (avoid intraword underscore)
        if (ch == '*' || (ch == '_' && (i == 0 || !text[i - 1].isLetterOrDigit()))) {
            val end = text.indexOf(ch, i + 1)
            val validEnd = end > i + 1 &&
                text[i + 1] != ' ' &&
                text[end - 1] != ' ' &&
                (ch == '*' || end + 1 == len || !text[end + 1].isLetterOrDigit())
            if (validEnd) {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                append(parseCanvasMarkdownInline(text.substring(i + 1, end), accentColor, codeBgColor, highlightBgColor, tagColor))
                pop()
                i = end + 1
                continue
            }
        }

        // Inline math $...$
        if (ch == '$' && (i + 1 < len && text[i + 1] != ' ')) {
            val doubleDollar = i + 1 < len && text[i + 1] == '$'
            val delim = if (doubleDollar) "$$" else "$"
            val start = i + delim.length
            val end = text.indexOf(delim, start)
            if (end > start) {
                pushStyle(SpanStyle(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic))
                append(text.substring(start, end).trim())
                pop()
                i = end + delim.length
                continue
            }
        }

        // Obsidian inline #tag
        if (ch == '#' && (i == 0 || text[i - 1].isWhitespace()) && i + 1 < len && text[i + 1].isLetter()) {
            var end = i + 1
            while (end < len && (text[end].isLetterOrDigit() || text[end] in "-_/")) {
                end++
            }
            pushStyle(SpanStyle(color = tagColor, fontWeight = FontWeight.Medium))
            append(text.substring(i, end))
            pop()
            i = end
            continue
        }

        append(ch)
        i++
    }
}

@Composable
internal fun CanvasMarkdownContent(
    blocks: List<CanvasMarkdownBlock>,
    colors: ReaderColors,
    inlineImageRefs: Map<String, String>,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val bodySize = if (compact) 13.5.sp else 15.sp
    val bodyLine = if (compact) 19.sp else 22.sp
    val spacing = if (compact) 6.dp else 10.dp
    val accent = colors.accent
    val codeBg = colors.codeBlockBackground
    val highlightBg = colors.markdownHighlight("default")
    val tagColor = colors.tagPillText

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        blocks.forEach { block ->
            when (block) {
                is CanvasMarkdownBlock.Heading -> {
                    val (size, line) = when (block.level) {
                        1 -> if (compact) 18.sp to 23.sp else 22.sp to 28.sp
                        2 -> if (compact) 16.sp to 21.sp else 19.sp to 25.sp
                        3 -> if (compact) 14.5.sp to 19.sp else 17.sp to 22.sp
                        else -> if (compact) 13.5.sp to 18.sp else 15.5.sp to 21.sp
                    }
                    val styled = remember(block.text, accent, codeBg, highlightBg, tagColor) {
                        parseCanvasMarkdownInline(block.text, accent, codeBg, highlightBg, tagColor)
                    }
                    Text(
                        text = styled,
                        color = colors.text,
                        style = TextStyle(textDirection = TextDirection.ContentOrLtr,
                            fontSize = size,
                            lineHeight = line,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }

                is CanvasMarkdownBlock.Paragraph -> {
                    val styled = remember(block.text, accent, codeBg, highlightBg, tagColor) {
                        parseCanvasMarkdownInline(block.text, accent, codeBg, highlightBg, tagColor)
                    }
                    Text(
                        text = styled,
                        color = colors.text,
                        style = TextStyle(textDirection = TextDirection.ContentOrLtr, fontSize = bodySize, lineHeight = bodyLine),
                    )
                }

                is CanvasMarkdownBlock.ListItem -> {
                    val styled = remember(block.text, accent, codeBg, highlightBg, tagColor) {
                        parseCanvasMarkdownInline(block.text, accent, codeBg, highlightBg, tagColor)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indent * 12).dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        when {
                            block.checked != null -> {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(15.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (block.checked) colors.accent else Color.Transparent)
                                        .border(
                                            width = 1.25.dp,
                                            color = if (block.checked) colors.accent else colors.secondaryText,
                                            shape = RoundedCornerShape(4.dp),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (block.checked) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = colors.onAccent,
                                            modifier = Modifier.size(11.dp),
                                        )
                                    }
                                }
                            }

                            block.orderedNumber != null -> {
                                Text(
                                    text = block.orderedNumber,
                                    color = colors.secondaryText,
                                    style = TextStyle(textDirection = TextDirection.ContentOrLtr,
                                        fontSize = bodySize,
                                        lineHeight = bodyLine,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                )
                            }

                            else -> {
                                Text(
                                    text = "•",
                                    color = colors.secondaryText,
                                    style = TextStyle(textDirection = TextDirection.ContentOrLtr,
                                        fontSize = bodySize,
                                        lineHeight = bodyLine,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                )
                            }
                        }
                        Text(
                            text = styled,
                            color = if (block.checked == true) colors.secondaryText else colors.text,
                            textDecoration = if (block.checked == true) TextDecoration.LineThrough else TextDecoration.None,
                            style = TextStyle(textDirection = TextDirection.ContentOrLtr, fontSize = bodySize, lineHeight = bodyLine),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is CanvasMarkdownBlock.Quote -> {
                    val joined = block.lines.joinToString("\n").trim()
                    if (joined.isNotEmpty()) {
                        val styled = remember(joined, accent, codeBg, highlightBg, tagColor) {
                            parseCanvasMarkdownInline(joined, accent, codeBg, highlightBg, tagColor)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(colors.accent.copy(alpha = 0.65f)),
                            )
                            Text(
                                text = styled,
                                color = colors.secondaryText,
                                style = TextStyle(textDirection = TextDirection.ContentOrLtr,
                                    fontSize = bodySize,
                                    lineHeight = bodyLine,
                                    fontStyle = FontStyle.Italic,
                                ),
                                modifier = Modifier.weight(1f).padding(vertical = 1.dp),
                            )
                        }
                    }
                }

                is CanvasMarkdownBlock.Callout -> {
                    val calloutPalette = colors.markdownCallout(block.calloutType)
                    val shape = RoundedCornerShape(8.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(calloutPalette.background)
                            .border(1.dp, calloutPalette.accent.copy(alpha = 0.35f), shape)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = block.title,
                            color = calloutPalette.titleColor,
                            style = TextStyle(textDirection = TextDirection.ContentOrLtr,
                                fontSize = if (compact) 13.sp else 14.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                        val bodyText = block.body.joinToString("\n").trim()
                        if (bodyText.isNotEmpty()) {
                            val styled = remember(bodyText, accent, codeBg, highlightBg, tagColor) {
                                parseCanvasMarkdownInline(bodyText, accent, codeBg, highlightBg, tagColor)
                            }
                            Text(
                                text = styled,
                                color = colors.text,
                                style = TextStyle(textDirection = TextDirection.ContentOrLtr, fontSize = bodySize, lineHeight = bodyLine),
                            )
                        }
                    }
                }

                is CanvasMarkdownBlock.CodeBlock -> {
                    val shape = RoundedCornerShape(8.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(colors.codeBlockBackground)
                            .border(1.dp, colors.codeBlockBorder.copy(alpha = 0.4f), shape)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        if (!block.language.isNullOrBlank()) {
                            Text(
                                text = block.language.uppercase(Locale.ROOT),
                                color = colors.codeHeaderText,
                                style = TextStyle(textDirection = TextDirection.ContentOrLtr,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.5.sp,
                                ),
                            )
                        }
                        Text(
                            text = block.code,
                            color = colors.text,
                            style = TextStyle(textDirection = TextDirection.ContentOrLtr,
                                fontFamily = FontFamily.Monospace,
                                fontSize = if (compact) 11.5.sp else 12.5.sp,
                                lineHeight = if (compact) 16.sp else 18.sp,
                            ),
                        )
                    }
                }

                is CanvasMarkdownBlock.Table -> {
                    val shape = RoundedCornerShape(6.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .border(1.dp, colors.canvasPalette.cardBorder, shape),
                    ) {
                        if (block.headers.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.canvasPalette.cardHeaderBackground)
                                    .padding(horizontal = 6.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                block.headers.forEach { cell ->
                                    Text(
                                        text = cell,
                                        color = colors.text,
                                        maxLines = if (compact) 2 else 4,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(textDirection = TextDirection.ContentOrLtr,
                                            fontSize = if (compact) 11.5.sp else 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                        block.rows.take(if (compact) 8 else 64).forEach { row ->
                            HorizontalDivider(thickness = 0.5.dp, color = colors.canvasPalette.cardBorder)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                val cols = maxOf(block.headers.size, row.size)
                                for (idx in 0 until cols) {
                                    val cell = row.getOrElse(idx) { "" }
                                    val styled = remember(cell, accent, codeBg, highlightBg, tagColor) {
                                        parseCanvasMarkdownInline(cell, accent, codeBg, highlightBg, tagColor)
                                    }
                                    Text(
                                        text = styled,
                                        color = colors.text,
                                        maxLines = if (compact) 2 else 6,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(textDirection = TextDirection.ContentOrLtr, fontSize = if (compact) 11.5.sp else 13.sp),
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                is CanvasMarkdownBlock.EmbedImage -> {
                    val ref = inlineImageRefs[block.target]
                    if (ref != null) {
                        AsyncImage(
                            model = rememberReaderImageRequest(ref, 900, 700),
                            contentDescription = block.alt ?: block.target.substringAfterLast('/'),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp, max = if (compact) 180.dp else 360.dp)
                                .clip(RoundedCornerShape(6.dp)),
                        )
                    } else {
                        Text(
                            text = block.alt ?: block.target.substringAfterLast('/'),
                            color = colors.secondaryText,
                            style = TextStyle(textDirection = TextDirection.ContentOrLtr, fontSize = 12.sp, fontStyle = FontStyle.Italic),
                        )
                    }
                }

                CanvasMarkdownBlock.HorizontalRule -> {
                    Spacer(Modifier.height(2.dp))
                    HorizontalDivider(thickness = 1.dp, color = colors.canvasPalette.cardBorder)
                    Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
}
