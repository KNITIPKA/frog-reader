package com.example.frogreader.ui.reader

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.ui.theme.texturedBackground
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** A missing reference stays scoped to its source note and does not move library items. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MarkdownBundleLinkSheet(
    bundle: Book,
    sourceNotePath: String,
    target: String,
    colors: ReaderColors,
    onDismiss: () -> Unit,
    onAttached: (String) -> Unit,
    onLinkedBook: (Book) -> Unit,
) {
    val repository = (LocalContext.current.applicationContext as FrogReaderApp).bookRepository
    val books by repository.books.collectAsStateWithLifecycle()
    val candidates = remember(books, bundle.id) {
        books.filter { it.id != bundle.id && it.format == BookFormat.MD && !it.isMarkdownBundle && it.fileName != null }
    }
    val scope = rememberCoroutineScope()
    var showLibrary by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            failed = false
            try {
                val path = repository.attachMarkdownBundleNote(bundle, sourceNotePath, target, uri)
                onAttached(path)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
            } finally {
                busy = false
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetGesturesEnabled = !busy,
        containerColor = colors.chrome,
        contentColor = colors.onChrome,
        tonalElevation = 0.dp,
        dragHandle = null,
        // Padded below instead, so the grain reaches the bottom of the screen.
        contentWindowInsets = { WindowInsets(0) },
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !busy, shouldDismissOnClickOutside = !busy),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = sheetMaxContentHeight()).texturedBackground(colors.chrome)
                .windowInsetsPadding(BottomSheetDefaults.windowInsets),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { BottomSheetDefaults.DragHandle() }
            }
            item {
                Text(
                    stringResource(R.string.markdown_link_missing_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
            }
            item {
                Text(
                    target.removePrefix("md:").removePrefix("wiki:"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onChromeVariant,
                )
            }
            item {
                Text(
                    stringResource(R.string.markdown_link_missing_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onChromeVariant,
                )
            }
            if (failed) item { Text(stringResource(R.string.markdown_link_attach_failed), color = MaterialTheme.colorScheme.error) }
            if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.accent, trackColor = colors.track) }
            item {
                TextButton(
                    enabled = !busy,
                    onClick = { picker.launch(arrayOf("*/*")) },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.accent),
                ) {
                    Icon(Icons.Rounded.FolderOpen, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.markdown_link_choose_file))
                }
            }
            if (candidates.isNotEmpty()) item {
                TextButton(
                    enabled = !busy,
                    onClick = { showLibrary = !showLibrary },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.accent),
                ) {
                    Icon(Icons.Rounded.Description, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.markdown_link_choose_library))
                }
            }
            if (showLibrary) {
                items(candidates, key = { it.id }) { note ->
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            scope.launch {
                                busy = true
                                failed = false
                                try {
                                    repository.linkMarkdownBundleNote(bundle, sourceNotePath, target, note)
                                    onLinkedBook(note)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    failed = true
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.onChrome),
                    ) { Text(note.title, modifier = Modifier.fillMaxWidth()) }
                }
            }
        }
    }
}
