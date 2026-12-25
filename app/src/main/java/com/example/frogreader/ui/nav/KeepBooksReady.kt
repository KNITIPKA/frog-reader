package com.example.frogreader.ui.nav

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.ui.reader.LocalReaderPageWorkerCount
import com.example.frogreader.ui.reader.ReaderViewport
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Holds the book in the bar, or the latest one when the bar shows none, and those in view ready to open and, when the library has been quiet for a while, prepares the others. */
@Composable
internal fun KeepBooksReady(app: FrogReaderApp, opening: BookOpening, heroBookId: String?, inLibrary: Boolean) {
    LaunchedEffect(heroBookId, inLibrary) {
        if (!inLibrary) return@LaunchedEffect
        launch {
            val bar = app.bookRepository.books
                .map { books -> books.firstOrNull { it.id == heroBookId } ?: books.firstOrNull { it.lastOpenedAtMillis != null } }
                .distinctUntilChangedBy { it?.let { book -> listOf(book.id, book.fileName, book.progress, book.readerSettings, book.activeReadingLogId) } }
            combine(bar, snapshotFlow { opening.changes }) { book, _ -> book?.id }.collectLatest { first ->
                // The last page of a book just closed is written a moment after it leaves the screen, and covers
                // that come and go are a library on the move.
                delay(SettleMillis)
                app.readerWarmup.hold(listOfNotNull(first) + opening.booksInView())
            }
        }
        app.bookRepository.isLoaded.first { it }
        delay(IdleMillis)
        app.readerWarmup.prepareRecent(app.bookRepository.books.value)
    }
}

/** The pages of a prepared book are cut for this screen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Modifier.reportsReaderScreen(app: FrogReaderApp): Modifier {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val insets = WindowInsets.systemBarsIgnoringVisibility.asPaddingValues()
    val top = insets.calculateTopPadding()
    val bottom = insets.calculateBottomPadding()
    val locales = LocalConfiguration.current.locales.toLanguageTags()
    val workers = LocalReaderPageWorkerCount.current
    return onSizeChanged { size ->
        app.readerWarmup.viewport = ReaderViewport(size.width, size.height, top, bottom, density, direction, locales, workers)
    }
}

private const val SettleMillis = 250L
private const val IdleMillis = 3_000L
