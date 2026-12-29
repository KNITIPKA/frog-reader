package com.example.frogreader.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.ReaderChromeStyle
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.ui.reader.ReaderBarSurface
import com.example.frogreader.ui.reader.ReaderBookChapters
import com.example.frogreader.ui.reader.ReaderChapterFooter
import com.example.frogreader.ui.reader.ReaderLineHint
import com.example.frogreader.ui.reader.readerColors
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.ui.theme.MaterialTypography
import kotlinx.coroutines.runBlocking
import org.robolectric.RuntimeEnvironment

private const val WholeBook = "Progress through the whole book"

/** Chapters on the line of the whole book: the way they come and go, and follow the pages when those are counted anew. */
internal fun AppDriver.chapterMarks(app: FrogReaderApp) {
    fun mode(mode: ReadingMode) = runBlocking {
        listOf("piranesi", "dune").forEach { app.bookRepository.saveReaderSettings(it, ReaderSettings(readingMode = mode)) }
    }
    for (mode in ReadingMode.entries) {
        val name = "50_marks_${mode.name.lowercase()}"
        numberedBooks(app, chapters = 24)
        mode(mode)
        restart()
        openWithBars()
        settle(4_000)
        click(WholeBook)
        settle(1_000)
        click(WholeBook, settleMillis = 0)
        film("${name}_a_book", frames = 10, stepMillis = 48)
        settle(1_500)
        shot("${name}_a_there", 0)
        click("Next chapter")
        settle(1_500)
        shot("${name}_b_next", 0)
        click(WholeBook, settleMillis = 0)
        film("${name}_c_chapter", frames = 6, stepMillis = 48)
        settle(1_000)
        shot("${name}_c_there", 0)
        // The choice stays, so the next kind of pages begins with the book again.
        click(WholeBook)
        if (mode == ReadingMode.PAGES) {
            click("Reading settings")
            settle(1_000)
            shot("${name}_d_before", 0)
            repeat(4) { click("Increase font size", settleMillis = 96) }
            film("${name}_d_recount", frames = 24, stepMillis = 48)
            settle(4_000)
            shot("${name}_d_there", 0)
        }
    }
    runBlocking { listOf("piranesi", "dune").forEach { app.bookRepository.saveReaderSettings(it, ReaderSettings()) } }
}

internal fun readerHintSeen(app: FrogReaderApp, seen: Boolean) =
    ReaderLineHint.prefs(app).edit(commit = true) { if (seen) putBoolean("line_switch", true) else clear() }

/** The first bars of a new reader, and what stays of the hint afterwards. */
internal fun AppDriver.lineHint(app: FrogReaderApp) {
    fun middle() = drag(.5f, .4f, .4f, holdMillis = 48, steps = 0)
    for (style in ReaderChromeStyle.entries) {
        val name = "50_hint_${style.name.lowercase()}"
        readerHintSeen(app, false)
        runBlocking { app.settingsRepository.updateApp { it.copy(readerChromeStyle = style, readerLineShowsBook = true) } }
        numberedBooks(app, chapters = 24)
        restart()
        openWithBars()
        settle(4_000)
        shot("${name}_a_first")
        click(WholeBook, settleMillis = 0)
        film("${name}_b_pressed", frames = 5, stepMillis = 48)
        settle(1_000)
        middle()
        settle(1_000)
        middle()
        settle(4_000)
        shot("${name}_c_again")
    }
    runBlocking { app.settingsRepository.updateApp { it.copy(readerChromeStyle = ReaderChromeStyle.FLOATING, readerLineShowsBook = true) } }
    for (rtl in listOf(false, true)) {
        val usual = "w411dp-h923dp-420dpi"
        RuntimeEnvironment.setQualifiers(if (rtl) "+ar-ldrtl" else "+w320dp-h700dp")
        RuntimeEnvironment.setFontScale(if (rtl) 1f else 1.5f)
        readerHintSeen(app, false)
        restart()
        openWithBars()
        settle(4_000)
        shot("50_hint_${if (rtl) "rtl" else "large"}")
        RuntimeEnvironment.setFontScale(1f)
        RuntimeEnvironment.setQualifiers(if (rtl) "+en-ldltr" else "+$usual")
    }
    readerHintSeen(app, true)
    restart()
}

/** The same line in books of every kind, from three chapters to thousands. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun AppDriver.chapterMarksWhole(theme: AppTheme) {
    fun even(count: Int, levelOf: (Int) -> Int = { 0 }) = ReaderBookChapters.ofPages((0 until count).toList(), count * 10, levelOf) { it * 10 }
    val books = listOf(
        "Few chapters" to ReaderBookChapters.ofPages(listOf(0, 12, 36, 69, 93, 138, 156, 204, 222, 270), 320) { it },
        "38 chapters" to even(38),
        "53 chapters" to even(53),
        "70 chapters" to even(70),
        "300 in parts" to even(300) { if (it % 60 == 0) 0 else 1 },
        "2334 chapters" to even(2_334),
    )
    for (rtl in listOf(false, true)) {
        restart()
        show {
            FrogReaderTheme(theme, backgroundTexture = true) {
                MaterialExpressiveTheme(typography = MaterialTypography) {
                    val colors = readerColors(theme, MaterialTheme.colorScheme)
                    CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                        Column(Modifier.fillMaxSize().background(colors.background).padding(8.dp), Arrangement.spacedBy(8.dp)) {
                            books.forEach { (title, chapters) ->
                                ReaderBarSurface(colors, ReaderChromeStyle.FLOATING, topBar = false) {
                                    Column(Modifier.padding(top = 4.dp, bottom = 6.dp)) {
                                        ReaderChapterFooter(
                                            title, emptyList(), bookFraction = .4f, chapters = chapters, chapterIndex = chapters.indexAt(.4f),
                                            progressValuesReady = true, colors = colors, contentsSelected = false, settingsSelected = false,
                                            onContents = {}, onSettings = {}, onSeekBook = { false }, onOpenChapter = {},
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        settle(1_000)
        settle(1_500)
        shot("50_marks_whole_${if (rtl) "rtl" else "ltr"}")
    }
    restart()
}
