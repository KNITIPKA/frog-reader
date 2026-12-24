package com.example.frogreader.ui.library

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.parser.MarkdownBundleFileEntry
import com.example.frogreader.data.parser.MarkdownBundleFileKind
import com.example.frogreader.data.parser.MarkdownBundleInventory
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException

internal val BundleSummaryCache = ConcurrentHashMap<String, MarkdownBundleSummary>()

internal data class MarkdownBundleSummary(
    val noteCount: Int,
    val otherFileCount: Int,
    val previewTitles: List<String> = emptyList(),
)

internal data class MarkdownBundleFolderItem(
    val path: String,
    val folder: Boolean,
    val file: MarkdownBundleFileEntry? = null,
    val nestedNoteCount: Int = 0,
    val nestedOtherFileCount: Int = 0,
) {
    val fileName: String get() = path.substringAfterLast('/')
    val displayName: String
        get() = if (folder || file?.kind != MarkdownBundleFileKind.NOTE) fileName else fileName.substringBeforeLast('.')
    val isNote: Boolean get() = !folder && file?.kind == MarkdownBundleFileKind.NOTE

    /** Folders, notes and other files are shown apart. */
    val group: Int get() = if (folder) 0 else if (isNote) 1 else 2
}

internal data class MarkdownBundleChild(val path: String, val folder: Boolean) {
    val fileName: String get() = path.substringAfterLast('/')
    val displayName: String get() = if (folder) fileName else fileName.substringBeforeLast('.')
}

/** Suppress a display-only wrapper while preserving the canonical entry paths. */
internal fun markdownBundlePresentationRoot(notes: List<String>, title: String): String {
    val wrapper = notes.firstOrNull()?.substringBefore('/', "").orEmpty()
    val normalizedTitle = Normalizer.normalize(title.trim(), Normalizer.Form.NFC)
    return wrapper.takeIf {
        it.isNotEmpty() && it.equals(normalizedTitle, ignoreCase = true) && notes.all { path -> path.startsWith("$it/") }
    }.orEmpty()
}

internal fun markdownBundleVisibleFolder(notes: List<String>, root: String, requested: String?): String {
    var folder = requested?.takeIf { root.isEmpty() || it.startsWith("$root/") } ?: root
    while (folder != root && notes.none { it.startsWith("$folder/") }) {
        folder = folder.substringBeforeLast('/', root)
    }
    return folder
}

internal fun markdownBundleChildren(notes: List<String>, folder: String): List<MarkdownBundleChild> {
    val prefix = if (folder.isEmpty()) "" else "$folder/"
    return notes.asSequence().filter { it.startsWith(prefix) }.mapNotNull { path ->
        val relative = path.removePrefix(prefix)
        if (relative.isEmpty()) null else MarkdownBundleChild(prefix + relative.substringBefore('/'), '/' in relative)
    }.distinct().sortedWith(compareBy<MarkdownBundleChild>({ !it.folder }, { it.path.lowercase() }, { it.path })).toList()
}

internal fun markdownBundleAllPresentationRoot(files: List<MarkdownBundleFileEntry>, title: String): String =
    markdownBundlePresentationRoot(files.map { it.path }, title)

internal fun markdownBundleAllVisibleFolder(
    files: List<MarkdownBundleFileEntry>,
    root: String,
    requested: String?,
): String = markdownBundleVisibleFolder(files.map { it.path }, root, requested)

internal fun markdownBundleAllChildren(
    files: List<MarkdownBundleFileEntry>,
    folder: String,
): List<MarkdownBundleFolderItem> {
    val prefix = if (folder.isEmpty()) "" else "$folder/"
    val folderStats = LinkedHashMap<String, Pair<Int, Int>>()
    val directFiles = ArrayList<MarkdownBundleFolderItem>()

    for (entry in files) {
        if (!entry.path.startsWith(prefix)) continue
        val relative = entry.path.removePrefix(prefix)
        if (relative.isEmpty()) continue
        val slash = relative.indexOf('/')
        if (slash >= 0) {
            val childFolder = prefix + relative.substring(0, slash)
            val current = folderStats[childFolder] ?: (0 to 0)
            folderStats[childFolder] = if (entry.kind == MarkdownBundleFileKind.NOTE) {
                (current.first + 1) to current.second
            } else {
                current.first to (current.second + 1)
            }
        } else {
            directFiles += MarkdownBundleFolderItem(
                path = entry.path,
                folder = false,
                file = entry,
            )
        }
    }

    val folders = folderStats.map { (path, counts) ->
        MarkdownBundleFolderItem(
            path = path,
            folder = true,
            nestedNoteCount = counts.first,
            nestedOtherFileCount = counts.second,
        )
    }

    return (folders + directFiles).sortedWith(
        compareBy<MarkdownBundleFolderItem>(
            { !it.folder },
            { !it.isNote },
            { it.displayName.lowercase(Locale.ROOT) },
            { it.path },
        ),
    )
}

internal fun markdownBundleSearchItems(
    files: List<MarkdownBundleFileEntry>,
    root: String,
    query: String,
): List<MarkdownBundleFolderItem> {
    val tokens = query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return emptyList()
    val rootPrefix = if (root.isEmpty()) "" else "$root/"
    return files
        .asSequence()
        .filter { entry ->
            val relative = entry.path.removePrefix(rootPrefix).lowercase(Locale.ROOT)
            tokens.all { token -> token in relative }
        }
        .map { entry -> MarkdownBundleFolderItem(path = entry.path, folder = false, file = entry) }
        .sortedWith(
            compareBy<MarkdownBundleFolderItem>(
                { !it.isNote },
                { it.displayName.lowercase(Locale.ROOT) },
                { it.path },
            ),
        )
        .toList()
}

internal fun MarkdownBundleInventory.toSummary(): MarkdownBundleSummary = MarkdownBundleSummary(
    noteCount = noteCount,
    otherFileCount = otherFileCount,
    previewTitles = notes.take(2).map { it.substringAfterLast('/').substringBeforeLast('.') },
)

@Composable
internal fun rememberMarkdownBundleSummary(book: Book): MarkdownBundleSummary? {
    val cacheKey = remember(book.id, book.fileName) { "${book.id}|${book.fileName.orEmpty()}" }
    val cached = remember(cacheKey) { BundleSummaryCache[cacheKey] }
    val repository = (LocalContext.current.applicationContext as? FrogReaderApp)?.bookRepository
    val loaded by produceState(initialValue = cached, key1 = cacheKey, key2 = repository) {
        if (value != null || repository == null || book.fileName == null) return@produceState
        try {
            val summary = repository.markdownBundleInventory(book, includeAllImageRefs = false).toSummary()
            BundleSummaryCache[cacheKey] = summary
            value = summary
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Keep book.markdownBundleNoteCount fallback.
        }
    }
    return loaded ?: book.markdownBundleNoteCount?.let { MarkdownBundleSummary(noteCount = it, otherFileCount = 0) }
}

@Composable
internal fun markdownBundleSummaryLabel(noteCount: Int?, otherFileCount: Int): String {
    if (noteCount == null) return stringResource(R.string.markdown_bundle_label)
    val notesLabel = pluralStringResource(R.plurals.markdown_bundle_note_count, noteCount, noteCount)
    if (otherFileCount <= 0) return notesLabel
    val filesLabel = pluralStringResource(R.plurals.markdown_bundle_file_count, otherFileCount, otherFileCount)
    return stringResource(R.string.markdown_bundle_counts_combined, notesLabel, filesLabel)
}

@Composable
internal fun markdownBundleSubfolderSubtitle(noteCount: Int, otherFileCount: Int): String = when {
    noteCount > 0 && otherFileCount > 0 -> stringResource(
        R.string.markdown_bundle_counts_combined,
        pluralStringResource(R.plurals.markdown_bundle_note_count, noteCount, noteCount),
        pluralStringResource(R.plurals.markdown_bundle_file_count, otherFileCount, otherFileCount),
    )
    noteCount > 0 -> pluralStringResource(R.plurals.markdown_bundle_note_count, noteCount, noteCount)
    otherFileCount > 0 -> pluralStringResource(R.plurals.markdown_bundle_file_count, otherFileCount, otherFileCount)
    else -> pluralStringResource(R.plurals.markdown_bundle_item_count, 0, 0)
}
