@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.example.frogreader.data.parser

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.StringAnnotation
import com.example.frogreader.data.model.BlockStyle
import com.example.frogreader.data.model.BookContent
import com.example.frogreader.data.model.BookMetadata
import com.example.frogreader.data.model.BookNavigationEntry
import com.example.frogreader.data.model.BookNavigationTarget
import com.example.frogreader.data.model.Chapter
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.FOOTNOTE_TAG
import com.example.frogreader.data.model.LINK_TAG
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_NOTE_COUNT_KEY
import com.example.frogreader.data.model.MARKDOWN_UNRESOLVED_LINK_TAG
import com.example.frogreader.data.model.NoteDocument
import com.example.frogreader.data.model.PublisherBoxSpan
import com.example.frogreader.data.model.TableCell
import com.example.frogreader.data.model.TableRow
import java.io.File
import java.io.IOException

internal object MarkdownBundleParser {
    private const val IMAGE_PREFIX = "frog-bundle-image:"
    private const val MAX_EMBED_DEPTH = 4
    private const val MAX_EMBED_ELEMENTS = 6_000
    private const val MAX_EMBED_CHARS = 1_000_000
    private const val MAX_SOURCE_ELEMENTS = 50_000
    private const val MAX_SOURCE_CHARS = 16_000_000L
    private const val BLOCK_END_PREFIX = "frog-bundle-block-end:"

    // Keep the picked archive name as the collection title in the import screen.
    fun metadata(file: File): BookMetadata = MarkdownBundleArchive(file).use {
        BookMetadata(title = null, author = null, coverBytes = null,
            additionalMetadata = mapOf(MARKDOWN_BUNDLE_NOTE_COUNT_KEY to it.notes.size.toString()))
    }

    fun parse(file: File): BookContent = MarkdownBundleArchive(file).use { archive ->
        val notes = LinkedHashMap<String, ParsedNote>()
        var sourceElements = 0
        var sourceCharacters = 0L
        for (path in archive.notes) {
            val bytes = archive.readNote(path)
            val content = try {
                TextBookParser.parseBundleNote(bytes)
            } catch (_: IOException) {
                // A damaged note should not hide other readable files in the collection.
                BookContent(listOf(Chapter(null, listOf(ContentElement.Paragraph(AnnotatedString("Unable to read this note."))))))
            }
            val title = path.substringAfterLast('/').substringBeforeLast('.')
            val chapter = content.chapters.firstOrNull() ?: Chapter(title, listOf(ContentElement.Paragraph(AnnotatedString(title))))
            val blocks = sequenceOf(chapter.elements) + content.notes.values.asSequence().map { it.elements }
            for (elements in blocks) {
                sourceElements += elements.size
                sourceCharacters += elements.sumOf(::elementTextLength)
            }
            if (sourceElements > MAX_SOURCE_ELEMENTS || sourceCharacters > MAX_SOURCE_CHARS) {
                throw IOException("The Markdown collection has too much rendered content.")
            }
            val anchors = content.linkTargets.filterKeys { it.startsWith('#') }.mapValues { it.value.second }
            val blockEnds = content.linkTargets.filterKeys { it.startsWith(BLOCK_END_PREFIX) }
                .mapKeys { it.key.removePrefix(BLOCK_END_PREFIX) }.mapValues { it.value.second }
            notes[path] = ParsedNote(chapter, content.notes, anchors, blockEnds)
        }
        Assembler(archive, notes).assemble()
    }

    private data class ParsedNote(
        val chapter: Chapter,
        val footnotes: Map<String, NoteDocument>,
        val anchors: Map<String, Int>,
        val blockEnds: Map<String, Int>,
    ) {
        fun anchor(fragment: String): Int? {
            if (fragment.isEmpty()) return 0
            val key = "#$fragment"
            return anchors[key]
                ?: if (fragment.startsWith('^')) null else anchors.entries.firstOrNull {
                    it.key.equals(key, ignoreCase = true)
                }?.value ?: chapter.elements.indexOfFirst { it is ContentElement.Heading && it.text.equals(fragment, ignoreCase = true) }
                    .takeIf { it >= 0 }
        }
    }

    private class Assembler(
        private val archive: MarkdownBundleArchive,
        private val notes: Map<String, ParsedNote>,
    ) {
        private val pathIndices = notes.keys.withIndex().associate { (index, path) -> path to index }
        private val imageRefs = HashMap<String, String?>()
        private val usedTargets = linkedMapOf<String, MarkdownBundleArchive.Destination>()
        private var embeddedElements = 0
        private var embeddedCharacters = 0
        private var occurrences = 0

        fun assemble(): BookContent {
            val chapters = ArrayList<Chapter>(notes.size)
            val offsets = ArrayList<IntArray>(notes.size)
            val footnotes = linkedMapOf<String, NoteDocument>()
            for ((path, note) in notes) {
                val elements = ArrayList<ContentElement>()
                val boxes = ArrayList<PublisherBoxSpan>()
                val title = note.chapter.title ?: path.substringAfterLast('/').substringBeforeLast('.')
                val root = MarkdownBundleArchive.Destination(path, "")
                val positions = append(root, note.chapter.elements.indices, setOf(root), elements, boxes)
                if (elements.isEmpty()) elements += ContentElement.Paragraph(AnnotatedString(title))
                chapters += Chapter(title, elements, publisherBoxes = boxes)
                offsets += positions
                for ((id, document) in note.footnotes) {
                    footnotes[scoped(path, id)] = document.copy(elements = document.elements.map { transform(path, it) })
                }
            }
            for ((path, note) in notes) {
                targetKey(MarkdownBundleArchive.Destination(path, ""))
                for (anchor in note.anchors.keys) targetKey(MarkdownBundleArchive.Destination(path, anchor.removePrefix("#")))
            }
            val targets = usedTargets.mapNotNull { (key, destination) ->
                val chapter = pathIndices[destination.path] ?: return@mapNotNull null
                val item = notes[destination.path]?.anchor(destination.fragment) ?: return@mapNotNull null
                val offset = offsets[chapter].getOrNull(item)?.coerceAtMost(chapters[chapter].elements.lastIndex) ?: 0
                key to (chapter to offset)
            }.toMap()
            return BookContent(
                chapters = chapters,
                notes = footnotes,
                linkTargets = targets,
                language = LanguageTag.detectFromChapters(chapters),
                navigation = chapters.mapIndexed { index, chapter ->
                    BookNavigationEntry(chapter.title.orEmpty(), 0, BookNavigationTarget.ReadingOrder(index, 0))
                },
            )
        }

        private fun append(
            destination: MarkdownBundleArchive.Destination,
            range: IntRange,
            active: Set<MarkdownBundleArchive.Destination>,
            elements: MutableList<ContentElement>,
            boxes: MutableList<PublisherBoxSpan>,
            parent: String? = null,
        ): IntArray {
            val path = destination.path
            val chapter = notes.getValue(path).chapter
            val prefix = "md-${occurrences++}-"
            val positions = IntArray(range.count() + 1)
            val visibleBoxes = chapter.publisherBoxes.filter { it.startElement in range && it.endElementExclusive <= range.last + 1 }
            val visibleIds = visibleBoxes.mapTo(hashSetOf()) { it.id }
            val embedBoxes = visibleBoxes.filter { it.boxMeta?.embedKind == "bundle-embed" &&
                it.endElementExclusive == it.startElement + 1 }.associateBy { it.startElement }
            val replaced = hashSetOf<String>()
            for ((index, at) in range.withIndex()) {
                positions[index] = elements.size
                val element = chapter.elements[at]
                val embedBox = embedBoxes[at]
                val target = embedBox?.boxMeta?.embedTarget?.let { archive.resolve(path, it) }
                val targetNote = target?.let { notes[it.path] }
                if (embedBox != null && target != null && targetNote != null) {
                    val nextRange = embedRange(target, targetNote)
                    val isActive = target in active || active.any {
                        it.path == target.path && it.fragment.isEmpty() && it != destination
                    }
                    if (nextRange != null && !isActive && active.size <= MAX_EMBED_DEPTH && reserveEmbed(targetNote, nextRange)) {
                        val owner = embedBox.parentId?.takeIf { it in visibleIds }?.let { prefix + it } ?: parent
                        append(target, nextRange, active + target, elements, boxes, owner)
                        replaced += embedBox.id
                        continue
                    }
                    val label = (element as? ContentElement.Paragraph)?.text?.text ?: target.path
                    val link = target.takeIf { targetNote.anchor(it.fragment) != null }?.let(::targetKey)
                    elements += ContentElement.Paragraph(link?.let { labelledLink(label, it) } ?: AnnotatedString(label))
                    replaced += embedBox.id
                    continue
                }
                val fallback = embedBox?.boxMeta?.embedTarget
                if (fallback != null && element is ContentElement.Paragraph) {
                    elements += element.copy(text = labelledLink(element.text.text, scoped(path, fallback), MARKDOWN_UNRESOLVED_LINK_TAG))
                    replaced += embedBox.id
                } else {
                    elements += transform(path, element)
                }
            }
            positions[positions.lastIndex] = elements.size
            for (box in visibleBoxes) {
                if (box.id in replaced) continue
                val owner = box.parentId?.takeIf { it in visibleIds && it !in replaced }?.let { prefix + it } ?: parent
                val meta = box.boxMeta?.let { original ->
                    val attachment = original.embedTarget?.takeIf { original.embedKind in setOf("pdf", "canvas", "base") }
                        ?.let { archive.resolve(path, "wiki:$it") }
                        ?.takeIf { archive.contains(it.path) }
                    if (attachment != null) original.copy(embedTarget = encodeMarkdownBundleAttachment(attachment),
                        embedKind = MarkdownBundleArchive.attachmentKind(attachment.path))
                    else original
                }
                boxes += box.copy(
                    id = prefix + box.id,
                    parentId = owner,
                    startElement = positions[box.startElement - range.first],
                    endElementExclusive = positions[box.endElementExclusive - range.first],
                    boxMeta = meta?.copy(title = meta.title?.let { rebase(path, it) }),
                )
            }
            return positions
        }

        private fun embedRange(target: MarkdownBundleArchive.Destination, note: ParsedNote): IntRange? {
            val elements = note.chapter.elements
            val start = note.anchor(target.fragment)?.takeIf { it in elements.indices } ?: return null
            if (target.fragment.isEmpty()) return elements.indices
            if (target.fragment.startsWith('^')) {
                val end = note.blockEnds[target.fragment]?.coerceIn(start + 1, elements.size) ?: (start + 1)
                return start until end
            }
            val heading = elements[start] as? ContentElement.Heading ?: return start..start
            val end = ((start + 1) until elements.size).firstOrNull {
                (elements[it] as? ContentElement.Heading)?.let { next -> next.level <= heading.level } == true
            } ?: elements.size
            return start until end
        }

        private fun reserveEmbed(note: ParsedNote, range: IntRange): Boolean {
            val count = range.count()
            if (count > MAX_EMBED_ELEMENTS - embeddedElements) return false
            val chars = range.sumOf { index -> elementTextLength(note.chapter.elements[index]) }
            if (chars > MAX_EMBED_CHARS - embeddedCharacters) return false
            embeddedElements += count
            embeddedCharacters += chars.toInt()
            return true
        }

        private fun targetKey(destination: MarkdownBundleArchive.Destination): String =
            scoped(destination.path, destination.fragment).also { usedTargets[it] = destination }

        private fun resolveImage(path: String, value: String): String? {
            if (!value.startsWith(IMAGE_PREFIX)) return value
            val entry = archive.resolve(path, value.removePrefix(IMAGE_PREFIX))?.path ?: return null
            if (entry !in imageRefs) imageRefs[entry] = runCatching { archive.imageReference(entry) }.getOrNull()
            return imageRefs[entry]
        }

        private fun rebase(path: String, text: AnnotatedString): AnnotatedString = text.flatMapAnnotations { range ->
            val value = (range.item as? StringAnnotation)?.value ?: return@flatMapAnnotations listOf(range)
            fun updated(target: String, tag: String = range.tag) =
                listOf(AnnotatedString.Range(StringAnnotation(target), range.start, range.end, tag))
            when {
                value.startsWith(IMAGE_PREFIX) -> resolveImage(path, value)?.let { updated(it) }.orEmpty()
                range.tag == FOOTNOTE_TAG -> updated(scoped(path, value))
                range.tag == LINK_TAG && value.startsWith('#') -> {
                    val fragment = value.drop(1)
                    if (notes[path]?.anchor(fragment) != null) {
                        updated(targetKey(MarkdownBundleArchive.Destination(path, fragment)))
                    } else emptyList()
                }
                range.tag == MARKDOWN_UNRESOLVED_LINK_TAG && (value.startsWith("wiki:") || value.startsWith("md:")) -> {
                    val target = archive.resolve(path, value)
                    val kind = target?.path?.takeIf(archive::contains)?.let(MarkdownBundleArchive::attachmentKind)
                    when {
                        target != null && target.path in notes -> if (notes[target.path]?.anchor(target.fragment) != null) {
                            updated(targetKey(target), LINK_TAG)
                        } else emptyList()
                        target != null && kind != null -> updated("$MARKDOWN_BUNDLE_ATTACHMENT_LINK_PREFIX$kind:${encodeMarkdownBundleAttachment(target)}")
                        else -> updated(scoped(path, value))
                    }
                }
                else -> listOf(range)
            }
        }

        private fun block(path: String, block: BlockStyle?): BlockStyle? {
            val image = block?.floatImage ?: return block
            return block.copy(floatImage = resolveImage(path, image.path)?.let { image.copy(path = it) })
        }

        private fun transform(path: String, element: ContentElement): ContentElement = when (element) {
            is ContentElement.Paragraph -> element.copy(text = rebase(path, element.text), block = block(path, element.block))
            is ContentElement.Heading -> element.copy(styledText = rebase(path, element.styledText), block = block(path, element.block))
            is ContentElement.Image -> resolveImage(path, element.path)?.let { element.copy(path = it) }
                ?: ContentElement.Paragraph(AnnotatedString(element.altText?.takeIf(String::isNotBlank) ?: "Image unavailable"))
            is ContentElement.Table -> element.copy(block = block(path, element.block), rows = element.rows.map { row ->
                TableRow(row.cells.map { cell ->
                    TableCell(rebase(path, cell.text), cell.colSpan, cell.rowSpan, cell.align, cell.header,
                        block(path, cell.block), cell.publisherBox, cell.publisherPaddingSpecified, cell.publisherBorderSpecified,
                        cell.narrowStyle?.copy(block = block(path, cell.narrowStyle.block)))
                }, row.isHeader)
            })
            else -> element
        }
    }
}

private fun elementTextLength(item: ContentElement): Long = when (item) {
    is ContentElement.Paragraph -> item.text.length.toLong()
    is ContentElement.Heading -> item.text.length.toLong()
    is ContentElement.Table -> item.rows.sumOf { row -> row.cells.sumOf { it.text.length.toLong() } }
    is ContentElement.Image -> (item.mermaidSource?.length ?: 0).toLong() + (item.altText?.length ?: 0)
    else -> 0L
}

private fun labelledLink(label: String, key: String, tag: String = LINK_TAG) = AnnotatedString.Builder(label).apply {
    if (label.isNotEmpty()) addStringAnnotation(tag, key, 0, label.length)
}.toAnnotatedString()

private fun scoped(path: String, target: String): String = "bundle:${path.length}:$path$target"

internal fun markdownBundleLinkSource(payload: String, defaultSource: String): Pair<String, String> {
    val parts = payload.takeIf { it.startsWith("bundle:") }?.removePrefix("bundle:") ?: return defaultSource to payload
    val size = parts.substringBefore(':').toIntOrNull() ?: return defaultSource to payload
    val content = parts.substringAfter(':', "")
    if (size !in 1..content.length) return defaultSource to payload
    return content.take(size) to content.drop(size)
}

internal fun encodeMarkdownBundleAttachment(target: MarkdownBundleArchive.Destination): String =
    scoped(target.path, target.fragment)

internal const val MARKDOWN_BUNDLE_ATTACHMENT_LINK_PREFIX = "bundle-attachment:"
