@file:Suppress("RestrictedApi")
@file:OptIn(androidx.pdf.ExperimentalPdfApi::class)

package com.example.frogreader.ui.reader.pdf

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.pdf.view.PdfInitialViewport
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.parser.MarkdownBundleFileKind
import com.example.frogreader.data.parser.markdownBundleLinkSource
import com.example.frogreader.ui.library.openMarkdownBundleExternalEntry
import com.example.frogreader.ui.reader.ReaderColors
import com.example.frogreader.ui.reader.bundlePdfPageIndex
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.texturedBackground
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** A private attachment session. The note stays composed underneath this full-screen window. */
@Composable
internal fun MarkdownBundlePdfScreen(
    target: String,
    book: Book,
    repository: BookRepository,
    colors: ReaderColors,
    onBack: () -> Unit,
) {
    Dialog(
        onDismissRequest = onBack,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        MarkdownBundlePdfContent(target, book, repository, colors, onBack)
    }
}

@Composable
private fun MarkdownBundlePdfContent(
    target: String,
    book: Book,
    repository: BookRepository,
    colors: ReaderColors,
    onBack: () -> Unit,
) {
    val activityContext = LocalContext.current
    val context = activityContext.applicationContext
    val appSettings by remember(context) {
        (context as? FrogReaderApp)?.settingsRepository?.appSettings ?: flowOf(AppSettings())
    }.collectAsStateWithLifecycle(initialValue = AppSettings())
    val pageColorStyle = remember(colors, appSettings.autoInvertPdf) {
        pdfPageColorStyle(colors, invert = appSettings.autoInvertPdf && colors.background.luminance() < 0.5f)
    }
    val (path, fragment) = remember(target) { markdownBundleLinkSource(target, "") }
    var viewport by remember(book.id, target) { mutableStateOf<PdfPageViewport?>(null) }
    var failed by remember(book.id, target) { mutableStateOf(false) }
    LaunchedEffect(repository, book.id, target) {
        try {
            repository.withMarkdownBundleAttachment(book, target) { file ->
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.bookfiles", file)
                var opened: CachedPdfDocument? = null
                try {
                    val document = withTimeout(15_000) {
                        CachedPdfDocument(openSandboxedPdfDocument(context, uri, null)).also { opened = it }
                    }
                    require(document.pageCount > 0)
                    val initialPage = bundlePdfPageIndex(fragment).coerceAtMost(document.pageCount - 1)
                    document.priorityPage = initialPage
                    val initialTarget = PdfInitialViewport(pageIndex = initialPage)
                    withContext(Dispatchers.Main.immediate) {
                        viewport = PdfPageViewport(document, initialTarget)
                        // Keep the private copy available for the entire viewer session, including
                        // native page requests and sandbox reconnects.
                        awaitCancellation()
                    }
                } finally {
                    opened?.close()
                }
            }
        } catch (_: TimeoutCancellationException) {
            failed = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }

    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = colors.chrome.luminance() > colors.onChrome.luminance()
            isAppearanceLightNavigationBars = colors.background.luminance() > colors.text.luminance()
        }
    }

    val active = viewport
    val scope = rememberCoroutineScope()
    var size by remember { mutableStateOf(IntSize.Zero) }
    var jumpOpen by remember { mutableStateOf(false) }
    var renderSlow by remember(active) { mutableStateOf(false) }
    val isReady = active?.ready == true
    LaunchedEffect(active, isReady) {
        renderSlow = false
        if (active != null && !isReady) {
            delay(20_000)
            renderSlow = true
        }
    }
    val pageCount = active?.document?.pageCount ?: 0
    val page = if (active == null) 0 else if (isReady) {
        active.viewer.pageAtCenter(size, pageCount, active.nativeView != null, null)
    } else {
        active.initialTarget?.pageIndex ?: 0
    }
    if (active != null) SideEffect { setPdfPriorityPage(active.document, page) }

    Column(Modifier.fillMaxSize().background(colors.background)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .texturedBackground(colors.chrome)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(end = 8.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.reader_back),
                    tint = colors.onChrome,
                )
            }
            Text(
                text = path.substringAfterLast('/'),
                style = MaterialTheme.typography.titleMedium,
                color = colors.onChrome,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (isReady && pageCount > 1) {
                TextButton(
                    onClick = { jumpOpen = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.onChrome),
                ) { Text(stringResource(R.string.pdf_panel_page_of, page + 1, pageCount)) }
            }
            IconButton(
                onClick = {
                    scope.launch {
                        openMarkdownBundleExternalEntry(
                            context = activityContext,
                            repository = repository,
                            book = book,
                            path = path,
                            kind = MarkdownBundleFileKind.PDF,
                        )
                    }
                },
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = stringResource(R.string.markdown_bundle_open_with),
                    tint = colors.onChrome,
                )
            }
        }
        Box(
            Modifier.fillMaxWidth().weight(1f).onSizeChanged { size = it },
            contentAlignment = Alignment.Center,
        ) {
            if (active != null) {
                // A continuous native viewport owns pinch/double-tap zoom, tile rendering,
                // scrolling, PDF-local links and the document's fast-scroll thumb.
                PdfPageViewer(active, colors, size, Modifier.fillMaxSize(), pageColorStyle, appSettings.pdfSidewaysLock) { true }
            }
            when {
                failed || renderSlow -> Text(
                    text = stringResource(if (failed) R.string.reader_bundle_attachment_error else R.string.pdf_page_render_error),
                    color = colors.text,
                    modifier = Modifier.background(colors.background).padding(16.dp),
                )
                !isReady -> CircularProgressIndicator(color = colors.accent)
            }
        }
    }
    if (jumpOpen && active != null) {
        PdfAttachmentPageJump(page + 1, pageCount, onDismiss = { jumpOpen = false }) { destination ->
            jumpOpen = false
            scope.launch { active.viewer.scrollToPage(destination) }
        }
    }
}

@Composable
private fun PdfAttachmentPageJump(
    currentPage: Int,
    pageCount: Int,
    onDismiss: () -> Unit,
    onGo: (Int) -> Unit,
) {
    var input by remember { mutableStateOf(currentPage.toString()) }
    val page = input.toIntOrNull()?.takeIf { it in 1..pageCount }
    val go: () -> Unit = { if (page != null) onGo(page - 1) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pdf_panel_go_to_page)) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { if (it.length <= 10 && it.all { char -> char in '0'..'9' }) input = it },
                singleLine = true,
                supportingText = { Text(stringResource(R.string.pdf_panel_page_range, pageCount)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { go() }),
            )
        },
        confirmButton = { TextButton(onClick = go, enabled = page != null) { Text(stringResource(R.string.pdf_panel_go)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.library_delete_cancel)) } },
        containerColor = MaterialTheme.colorScheme.floatingSurface,
        tonalElevation = 0.dp,
    )
}
