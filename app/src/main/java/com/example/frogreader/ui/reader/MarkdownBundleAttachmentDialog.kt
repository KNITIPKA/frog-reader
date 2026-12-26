package com.example.frogreader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.frogreader.R
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.parser.markdownBundleLinkSource
import com.example.frogreader.data.parser.readBytesBounded
import com.example.frogreader.ui.reader.pdf.MarkdownBundlePdfScreen
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.textureOver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal val LocalOpenMarkdownBundleAttachment =
    staticCompositionLocalOf<((MarkdownBundleAttachment) -> Unit)?> { null }

@Composable
internal fun MarkdownBundleAttachmentDialog(
    attachment: MarkdownBundleAttachment,
    book: Book,
    repository: BookRepository,
    colors: ReaderColors,
    onDismiss: () -> Unit,
    onOpenNote: ((notePath: String, canvasTarget: String) -> Unit)? = null,
) {
    when (attachment.kind) {
        MarkdownBundleAttachmentKind.PDF -> {
            MarkdownBundlePdfScreen(attachment.target, book, repository, colors, onDismiss)
            return
        }

        MarkdownBundleAttachmentKind.CANVAS -> {
            MarkdownCanvasScreen(
                target = attachment.target,
                book = book,
                repository = repository,
                colors = colors,
                onBack = onDismiss,
                onOpenNote = onOpenNote,
            )
            return
        }

        MarkdownBundleAttachmentKind.BASE -> Unit
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(.94f).fillMaxHeight(.88f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.floatingSurface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(Modifier.fillMaxSize().textureOver(MaterialTheme.colorScheme.floatingSurface).padding(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = markdownBundleLinkSource(attachment.target, "").first.substringAfterLast('/'),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.metadata_close)) }
                }
                key(book.id, attachment) {
                    MarkdownBundleBaseDocumentPreview(book, repository, attachment, colors)
                }
            }
        }
    }
}

@Composable
private fun MarkdownBundleBaseDocumentPreview(
    book: Book,
    repository: BookRepository,
    attachment: MarkdownBundleAttachment,
    colors: ReaderColors,
) {
    var tables by remember { mutableStateOf<List<MarkdownBaseTable>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(book.id, attachment) {
        try {
            val text = repository.withMarkdownBundleAttachment(book, attachment.target) { file ->
                withContext(Dispatchers.IO) { file.attachmentText(128 * 1024) }
            }
            val notes = repository.markdownBundleBaseNotes(book)
            tables = withContext(Dispatchers.Default) { parseMarkdownBase(text, notes) }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    val views = tables
    if (views != null) {
        MarkdownBasePreview(views, colors)
    } else {
        AttachmentStatus(failed)
    }
}

private fun File.attachmentText(limit: Long): String =
    inputStream().use { it.readBytesBounded(limit, "Markdown attachment") }
        .decodeToString(throwOnInvalidSequence = true)

@Composable
private fun AttachmentStatus(failed: Boolean) {
    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        if (failed) Text(stringResource(R.string.reader_bundle_attachment_error))
        else CircularProgressIndicator()
    }
}

@Composable
private fun MarkdownBasePreview(tables: List<MarkdownBaseTable>, colors: ReaderColors) {
    var selected by remember { mutableIntStateOf(0) }
    val table = tables[selected]
    Column(Modifier.fillMaxSize()) {
        if (tables.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tables.forEachIndexed { index, view ->
                    FilterChip(selected = selected == index, onClick = { selected = index }, label = { Text(view.name) })
                }
            }
        } else {
            Text(table.name, style = MaterialTheme.typography.titleSmall)
        }
        if (table.rows.isEmpty()) {
            Text(stringResource(R.string.reader_bundle_base_empty), Modifier.padding(8.dp))
            return
        }
        if (table.totalRows > table.rows.size) {
            Text(stringResource(R.string.reader_bundle_base_rows, table.rows.size, table.totalRows))
        }
        Row(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
            LazyColumn(Modifier.width((table.headers.size * 144).dp)) {
                item {
                    Row(Modifier.fillMaxWidth().background(colors.control)) {
                        table.headers.forEach { header -> BaseCell(header, colors, true) }
                    }
                }
                items(table.rows) { row ->
                    Row(Modifier.fillMaxWidth().background(colors.embedCardBackground)) {
                        row.forEach { value -> BaseCell(value, colors, false) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BaseCell(text: String, colors: ReaderColors, header: Boolean) {
    Text(
        text = text,
        color = colors.text,
        fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.width(144.dp).border(1.dp, colors.embedCardBorder).padding(8.dp),
    )
}
