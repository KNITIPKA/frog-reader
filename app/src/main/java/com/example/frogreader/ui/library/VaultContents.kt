package com.example.frogreader.ui.library

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.MarkdownBundleOrigin
import com.example.frogreader.data.parser.MarkdownBundleFileKind
import com.example.frogreader.data.parser.MarkdownBundleInventory
import com.example.frogreader.ui.components.sheetRowShape
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.cardSurface

internal fun countBundleFolders(inventory: MarkdownBundleInventory, title: String): Int {
    val root = markdownBundleAllPresentationRoot(inventory.files, title)
    val prefix = if (root.isEmpty()) "" else "$root/"
    val folders = HashSet<String>()
    for (entry in inventory.files) {
        val relative = entry.path.removePrefix(prefix)
        val parts = relative.split('/')
        var current = ""
        for (index in 0 until parts.lastIndex) {
            current = if (current.isEmpty()) parts[index] else "$current/${parts[index]}"
            folders += current
        }
    }
    return folders.size
}

/** The note the user stopped at, if the vault was opened at all. */
internal fun currentNote(inventory: MarkdownBundleInventory, book: Book): String? =
    if (book.lastOpenedAtMillis == null) null else inventory.notes.getOrNull(book.progress.chapterIndex)

/** What lies in a vault, on its page. */
@Composable
internal fun VaultContents(book: Book, inventory: MarkdownBundleInventory, onOpenNote: ((String) -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    var showAll by rememberSaveable(book.id) { mutableStateOf(false) }
    val root = remember(inventory.files, book.title) { markdownBundleAllPresentationRoot(inventory.files, book.title) }
    val notes = remember(inventory.files) {
        inventory.files.filter { it.kind == MarkdownBundleFileKind.NOTE }.map { MarkdownBundleFolderItem(it.path, folder = false, file = it) }
    }
    val current = remember(inventory, book.progress.chapterIndex, book.lastOpenedAtMillis) { currentNote(inventory, book) }
    val counts = remember(inventory, book.title) {
        val kinds = inventory.files.groupingBy { it.kind }.eachCount()
        listOf(
            R.plurals.markdown_bundle_note_count to kinds[MarkdownBundleFileKind.NOTE],
            R.plurals.markdown_bundle_folder_count to countBundleFolders(inventory, book.title),
            R.plurals.markdown_bundle_image_count to kinds[MarkdownBundleFileKind.IMAGE],
            R.plurals.markdown_bundle_pdf_count to kinds[MarkdownBundleFileKind.PDF],
            R.plurals.markdown_bundle_audio_count to kinds[MarkdownBundleFileKind.AUDIO],
            R.plurals.markdown_bundle_video_count to kinds[MarkdownBundleFileKind.VIDEO],
            R.plurals.markdown_bundle_canvas_count to kinds[MarkdownBundleFileKind.CANVAS],
            R.plurals.markdown_bundle_base_count to kinds[MarkdownBundleFileKind.BASE],
            R.plurals.markdown_bundle_other_count to kinds[MarkdownBundleFileKind.OTHER],
        ).mapNotNull { (label, count) -> count?.takeIf { it > 0 }?.let { label to it } }
    }
    val shown = rememberGrowingCount(notes.size, showAll)
    val more = notes.size > ShortContents

    Column {
        Text(stringResource(markdownOriginInfoContentsTitleRes(book.markdownBundleOrigin ?: MarkdownBundleOrigin.MDZIP)),
            Modifier.padding(horizontal = 3.dp).padding(top = 8.dp), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = colors.onSurface)
        Text(counts.map { (label, count) -> pluralStringResource(label, count, count) }.joinToString(" · "),
            Modifier.padding(horizontal = 3.dp).padding(top = 3.dp, bottom = 10.dp), fontSize = 13.5.sp, lineHeight = 18.sp,
            color = colors.onSurfaceVariant)
        Revealing(showAll) { all ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val rows = notes.take(if (all) shown else ShortContents)
                rows.forEachIndexed { index, note ->
                    BundleRow(
                        item = note, first = index == 0, last = index == rows.lastIndex && !more, color = colors.cardSurface,
                        reading = current == note.path,
                        parent = note.path.removePrefix("$root/").substringBeforeLast('/', "").ifEmpty { null },
                        onClick = onOpenNote?.let { open -> { open(note.path) } },
                    )
                }
            }
        }
        if (more) {
            val press = remember { MutableInteractionSource() }
            Surface({ showAll = !showAll }, Modifier.padding(top = 3.dp).fillMaxWidth().pressScale(press, 2.dp),
                shape = sheetRowShape(first = false, last = true), color = colors.cardSurface, contentColor = colors.primary, interactionSource = press) {
                Box(Modifier.heightIn(min = 48.dp), Alignment.Center) {
                    Swap(showAll) {
                        Text(if (it) stringResource(R.string.markdown_bundle_info_show_less)
                            else stringResource(R.string.markdown_bundle_info_show_all, notes.size), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

private const val ShortContents = 4
