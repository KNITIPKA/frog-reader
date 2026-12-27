package com.example.frogreader.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.model.Bookmark
import com.example.frogreader.data.model.ReaderChromeStyle
import com.example.frogreader.ui.reader.BookmarksTab
import com.example.frogreader.ui.reader.ReaderBarSurface
import com.example.frogreader.ui.reader.ReaderBookChapters
import com.example.frogreader.ui.reader.ReaderBookmarks
import com.example.frogreader.ui.reader.ReaderChapterFooter
import com.example.frogreader.ui.reader.ReaderPanelTab
import com.example.frogreader.ui.reader.ReaderPanelTabs
import com.example.frogreader.ui.reader.SettingsGroup
import com.example.frogreader.ui.reader.readerColors
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.ui.theme.MaterialTypography
import com.example.frogreader.ui.theme.texturedBackground
import kotlinx.coroutines.runBlocking
import org.robolectric.RuntimeEnvironment

/** The sections of the panel changing, and bookmarks put in, listed, taken out and brought back. */
internal fun AppDriver.readerBookmarks(app: FrogReaderApp) {
    numberedBooks(app, chapters = 60)
    restart()
    openWithBars()
    settle(4_000)
    click("Contents")
    settle(1_000)
    shot("41_marks_a_contents", 0)
    click("Bookmarks", settleMillis = 0)
    film("41_marks_b_tab", frames = 16, stepMillis = 16)
    settle(1_500)
    shot("41_marks_c_empty", 0)
    click("Quotes", settleMillis = 0)
    film("41_marks_d_quotes", frames = 16, stepMillis = 16)
    click("Bookmarks")
    click("Bookmark this page", settleMillis = 0)
    film("41_marks_e_put", frames = 20, stepMillis = 16)
    runBlocking {
        listOf(30 to 1, 75 to 3, 214 to 9).forEachIndexed { index, (item, chapter) ->
            app.bookRepository.toggleBookmark("piranesi", Bookmark("m$index", item, chapter,
                "The sand kept its own time, and every step across it had to be learned again before the w", 1_000L * index))
            app.bookRepository.toggleBookmark("dune", Bookmark("m$index", item, chapter,
                "The sand kept its own time, and every step across it had to be learned again before the w", 1_000L * index))
        }
    }
    settle(2_000)
    shot("41_marks_f_list", 0)
    click("Remove bookmark", index = 1, settleMillis = 0)
    film("41_marks_g_removed", frames = 20, stepMillis = 16)
    settle(1_000)
    shot("41_marks_h_undo", 0)
    click("Undo")
    settle(1_500)
    shot("41_marks_i_back", 0)
}

/** The way back after a jump: it comes, leaves over still text, returns with the bars, is forgotten after reading, and is used in Scroll. */
internal fun AppDriver.readerReturn(app: FrogReaderApp) {
    fun showBars() {
        if (!has("Reading settings")) touchAndLift(.5f, .5f)
        settle(1_500)
    }
    for (mode in ReadingMode.entries.reversed()) {
        numberedBooks(app, chapters = 60)
        runBlocking { listOf("piranesi", "dune").forEach { app.bookRepository.saveReaderSettings(it, ReaderSettings(readingMode = mode)) } }
        restart()
        openWithBars()
        settle(4_000)
        val name = "43_return_${mode.name.lowercase()}"
        click("Next chapter", settleMillis = 0)
        film("${name}_a_comes", frames = 20, stepMillis = 16)
        settle(1_500)
        shot("${name}_b_full", 0)
        if (mode == ReadingMode.SCROLL) {
            click("Back to 8%", settleMillis = 0)
            film("${name}_c_used", frames = 20, stepMillis = 16)
            settle(2_000)
            shot("${name}_d_there", 0)
            continue
        }
        repeat(3) { click("Next chapter", settleMillis = 1_500) }
        shot("${name}_c_looked", 0)
        settle(6_000)
        shot("${name}_d_waits", 0)
        settle(2_600)
        film("${name}_e_leaves", frames = 60, stepMillis = 32)
        settle(3_000)
        shot("${name}_e_left", 0)
        touchAndLift(.5f, .5f)
        settle(1_500)
        showBars()
        shot("${name}_f_recalled", 0)
        repeat(3) {
            touchAndLift(.5f, .5f)
            settle(20_000)
            swipe(.85f, .12f, .4f)
            settle(1_500)
            showBars()
        }
        shot("${name}_g_forgotten", 0)
    }
    runBlocking { listOf("piranesi", "dune").forEach { app.bookRepository.saveReaderSettings(it, ReaderSettings()) } }
}

/** The same screen by itself: as usual, with large text on a narrow phone, mirrored, and with the four sections of a vault. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun AppDriver.readerBookmarksWhole(theme: AppTheme) {
    val usual = RuntimeEnvironment.getQualifiers()
    val saved = listOf(
        Bookmark("a", 4, 0, "I found the house at the end of the lane, where the hedges leaned together and the light we", 4),
        Bookmark("b", 40, 1, "“You will not like it,” said the ferryman.", 3),
        Bookmark("c", 90, 2, "Nobody had wound the clock since spring.", 2),
        Bookmark("d", 120, 4, "A place that was in another edition of this book, and is not in this one any more, sadly.", 1, orphaned = true),
    )
    fun panel(name: String, narrow: Boolean = false, fontScale: Float = 1f, rtl: Boolean = false, vault: Boolean = false) {
        RuntimeEnvironment.setQualifiers(if (narrow) "+w320dp-h1100dp" else "+h800dp")
        RuntimeEnvironment.setFontScale(fontScale)
        restart()
        show {
            FrogReaderTheme(theme, backgroundTexture = true) {
                MaterialExpressiveTheme(typography = MaterialTypography) {
                    val colors = readerColors(theme, MaterialTheme.colorScheme)
                    CompositionLocalProvider(
                        LocalContentColor provides colors.onChrome,
                        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    ) {
                        Column(Modifier.fillMaxSize().texturedBackground(colors.chrome).padding(16.dp), Arrangement.Top) {
                            val tabs = ReaderPanelTab.entries.filter { vault || it != ReaderPanelTab.VAULT }
                            SettingsGroup { ReaderPanelTabs(tabs, tabs.indexOf(ReaderPanelTab.BOOKMARKS), colors) {} }
                            Box(Modifier.weight(1f)) {
                                BookmarksTab(saved, colors, ReaderBookmarks(
                                    here = saved[1], numberOf = { "${it.flatIndex + 1}" },
                                    chapterOf = { listOf("The House", "Chapter 2: The ferryman, his daughter and the very long way across the lake", "Three")[it.chapterIndex] },
                                ))
                            }
                        }
                    }
                }
            }
        }
        settle(1_500)
        shot("42_bookmarks_$name")
        RuntimeEnvironment.setFontScale(1f)
        RuntimeEnvironment.setQualifiers(usual)
    }
    panel("whole")
    panel("large", narrow = true, fontScale = 1.5f)
    panel("rtl", rtl = true)
    panel("vault", vault = true)
    restart()
}

/** From a short name to long ones and back in a real book under a status bar, in both kinds of bars. */
internal fun AppDriver.readerLongNames(app: FrogReaderApp) {
    for (style in ReaderChromeStyle.entries) {
        settings { it.copy(readerChromeStyle = style) }
        numberedBooks(app) {
            when (it) {
                6 -> "CHAPTER 6. Stubb and Flask Kill a Right Whale; and Then Have a Talk over Him."
                7 -> "Chapter 7: In Which a House Is Built at Pooh Corner for Eeyore, and Everybody Agrees That It Is Much Warmer There"
                else -> "Chapter $it"
            }
        }
        restart()
        openWithBars()
        cameraInScreen(132)
        settle(3_000)
        val name = "45_names_${style.name.lowercase()}"
        shot("${name}_a_short", 0)
        click("Next chapter", settleMillis = 0)
        film("${name}_b_grows", frames = 20, stepMillis = 16)
        settle(1_500)
        shot("${name}_c_long", 0)
        click("Next chapter", settleMillis = 1_500)
        shot("${name}_d_endless", 0)
        click("Next chapter", settleMillis = 0)
        film("${name}_e_short", frames = 20, stepMillis = 16)
        settle(1_500)
        shot("${name}_f_short", 0)
        click("Reading settings", settleMillis = 1_500)
        shot("${name}_g_settings", 0)
        restart()
    }
}

/** The bottom bar with names of chapters from short to endless, as usual, in large text and mirrored. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun AppDriver.readerTitles(theme: AppTheme) {
    val usual = RuntimeEnvironment.getQualifiers()
    val names = listOf(
        "Chapter 5" to emptyList(),
        "Chapter 12: The Rabbit Sends in a Little Bill" to emptyList(),
        "Розділ 1. Довгоочікувана гостина, на якій сталося чимало несподіваного" to listOf("Книга перша"),
        "Глава 134. О том, как ворон Карл поссорился с хозяином постоялого двора и что из этого в конце концов вышло" to listOf("Часть 3"),
        "In Which a House Is Built at Pooh Corner for Eeyore, and Everybody Agrees That It Is Much Warmer There Than Anywhere Else in the Forest" to emptyList<String>(),
        "第一百二十三章 他在雨中等待了很久很久却始终没有看见那个熟悉的身影出现在桥的另一端" to emptyList(),
    )
    val chapters = ReaderBookChapters.ofPages(listOf(0, 12, 36, 69, 93, 138, 156, 204, 222, 270), 1289) { it }
    fun bars(name: String, narrow: Boolean = false, fontScale: Float = 1f, rtl: Boolean = false) {
        RuntimeEnvironment.setQualifiers(if (narrow) "+w320dp-h1100dp" else "+h800dp")
        RuntimeEnvironment.setFontScale(fontScale)
        restart()
        show {
            FrogReaderTheme(theme, backgroundTexture = true) {
                MaterialExpressiveTheme(typography = MaterialTypography) {
                    val colors = readerColors(theme, MaterialTheme.colorScheme)
                    CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                        Column(Modifier.fillMaxSize().background(colors.background).padding(8.dp), Arrangement.spacedBy(8.dp)) {
                            names.forEachIndexed { index, (title, parents) ->
                                ReaderBarSurface(colors, if (index == 1) ReaderChromeStyle.REGULAR else ReaderChromeStyle.FLOATING, topBar = false) {
                                    Column(Modifier.padding(top = 4.dp, bottom = 6.dp)) {
                                        ReaderChapterFooter(
                                            title, parents, bookFraction = .1f, chapters = chapters, chapterIndex = 4, progressValuesReady = true,
                                            colors = colors, contentsSelected = false, settingsSelected = false, onContents = {}, onSettings = {},
                                            onSeekBook = { false }, onOpenChapter = {},
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        settle(1_500)
        shot("44_titles_$name")
        RuntimeEnvironment.setFontScale(1f)
        RuntimeEnvironment.setQualifiers(usual)
    }
    bars("whole")
    bars("large", narrow = true, fontScale = 1.5f)
    bars("rtl", rtl = true)
    restart()
}
