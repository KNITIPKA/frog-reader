package com.example.frogreader.screens

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.db.ReadingInterval
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.ReadingProgress
import com.example.frogreader.ui.reader.CompletionActions
import com.example.frogreader.ui.reader.CompletionContent
import com.example.frogreader.ui.reader.CompletionInfo
import com.example.frogreader.ui.reader.CompletionPage
import com.example.frogreader.ui.reader.ReaderCompletionReviewState
import com.example.frogreader.ui.reader.ReaderReviewDraft
import com.example.frogreader.ui.reader.belowOf
import com.example.frogreader.ui.reader.readerColors
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.ui.theme.MaterialTypography
import com.example.frogreader.ui.theme.texturedBackground
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.robolectric.RuntimeEnvironment

private const val Chapters = 6

/** From the last words of a book onto its last page and back, with the menus open, in both reading modes. */
internal fun AppDriver.bookEnd(app: FrogReaderApp) {
    val books = listOf("piranesi", "dune")
    for (mode in ReadingMode.entries) {
        numberedBooks(app, Chapters)
        runBlocking {
            books.forEach {
                app.bookRepository.saveReaderSettings(it, ReaderSettings(readingMode = mode))
                // Finished in the other mode already: it is read once more, and the message about that has been seen.
                if (app.bookRepository.bookById(it)!!.hasFinishedReading) app.bookRepository.beginReadingAgain(it)
                app.bookRepository.takeReadingRestart(it)
                app.bookRepository.saveProgress(it, ReadingProgress(chapterIndex = Chapters - 1, elementIndex = 1 + Chapters * 41 - 7, fraction = .98f, totalPages = 90))
            }
        }
        restart()
        openWithBars()
        settle(3_000)
        val name = "47_end_${mode.name.lowercase()}"
        shot("${name}_a_before", 0)
        if (mode == ReadingMode.SCROLL) {
            // Slowly, under the finger: the menus leave, the cover comes into its place.
            repeat(3) { pull ->
                drag(.5f, .85f, .85f, steps = 1, lift = false)
                repeat(6) { step ->
                    repeat(3) { moveFinger(.5f, .85f - .013f * (step * 3 + it + 1)) }
                    shot("${name}_b_pull_${pull}_$step", 0)
                }
                settle(200)
                lift(.5f, .616f, 500)
            }
            repeat(3) { drag(.5f, .85f, .35f) }
        } else {
            swipe(.85f, .12f, .5f)
            settle(1_500)
            shot("${name}_b_last_words", 0)
            forgetVibration()
            swipe(.85f, .12f, .5f)
            film("${name}_b_turn", frames = 7)
            settle(300)
            check(vibrated() == HapticFeedbackConstants.CONFIRM) { "The end of the book is not felt: ${vibrated()}" }
            film("${name}_c_line", frames = 6)
        }
        settle(1_500)
        shot("${name}_d_there", 0)
        touchAndLift(.62f, heights("Your rating").first())
        settle(800)
        type("Your review", "The house is the world, and I would go back at once.")
        keyboard(800)
        shot("${name}_e_keyboard", 0)
        keyboard(0)
        settle(1_000)
        shot("${name}_f_written", 0)
        // To the statistics and the quotes, and back onto the same page with everything written on it.
        for ((index, way) in listOf("of reading", "quotes").withIndex()) {
            click(way, settleMillis = 0)
            film("${name}_h_way_$index", frames = 6, stepMillis = 96)
            settle(2_000)
            shot("${name}_h_way_${index}_there", 0)
            forgetVibration()
            back(0)
            film("${name}_h_way_${index}_back", frames = 5, stepMillis = 96)
            settle(1_500)
            shot("${name}_h_way_${index}_returned", 0)
            check(vibrated() == null) { "Coming back after $way in $mode is answered with a vibration: ${vibrated()}" }
            check(has("Back to library") && "The house is the world" in typed("Your review")) { "The last page is lost after $way in $mode" }
        }
        if (mode == ReadingMode.SCROLL) drag(.5f, .3f, .75f) else swipe(.15f, .85f, .2f)
        settle(1_500)
        shot("${name}_g_back_in_text", 0)
        if (mode == ReadingMode.PAGES) {
            // Reading again from there leaves one reader, and Back from it is the library.
            swipe(.85f, .12f, .5f)
            settle(1_500)
            click("of reading", settleMillis = 1_500)
            click("Book info", settleMillis = 1_500)
            shot("${name}_i_about", 0)
            click("Read again", settleMillis = 3_000)
            shot("${name}_i_again", 0)
            back(1_500)
            shot("${name}_i_after", 0)
        }
        back(0)
        settle(2_000)
    }
    runBlocking { books.forEach { app.bookRepository.saveReaderSettings(it, ReaderSettings()) } }
}

/** The same page by itself: a book just finished, large text on a narrow phone, mirrored, and with nothing known. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun AppDriver.bookEndWhole(app: FrogReaderApp, theme: AppTheme) {
    val usual = RuntimeEnvironment.getQualifiers()
    val book = app.bookRepository.bookById("piranesi")!!
    // Fifteen days with pauses, and then two months that do not fit day by day.
    fun read(days: Int, minutes: (Int) -> Int) = (0 until days).filter { minutes(it) > 0 }.map { day ->
        val date = LocalDate.now().minusDays(days - 1L - day)
        ReadingInterval("$day", "$day", book.id, book.activeReadingLogId, 0, 0, date.toString(), minutes(day) * 60L, 0f, 0f)
    }
    val usualDays = read(15) { listOf(12, 0, 25, 31, 0, 0, 8, 14, 22, 0, 40, 18, 5, 27, 46)[it] }
    fun started(days: Long) = book.copy(startedAtMillis = System.currentTimeMillis() - days * 86_400_000, readingSeconds = 281 * 60)
    fun page(name: String, shown: Book = started(14), screen: String? = null, scrolled: Boolean = false, fontScale: Float = 1f, rtl: Boolean = false, review: ReaderReviewDraft = ReaderReviewDraft(), intervals: List<ReadingInterval> = usualDays, again: Boolean = false) {
        if (screen != null) RuntimeEnvironment.setQualifiers("+$screen")
        RuntimeEnvironment.setFontScale(fontScale)
        restart()
        show {
            FrogReaderTheme(theme, backgroundTexture = true) {
                MaterialExpressiveTheme(typography = MaterialTypography) {
                    val colors = readerColors(theme, MaterialTheme.colorScheme)
                    CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                        val list = rememberLazyListState()
                        if (scrolled) BoxWithConstraints(Modifier.fillMaxSize().texturedBackground(colors.background)) {
                            val height = maxHeight
                            LazyColumn(Modifier.fillMaxSize(), list) {
                                item { Text("The last words of the book. ".repeat(60), Modifier.padding(20.dp), color = colors.text) }
                                item {
                                    CompletionContent(
                                        CompletionInfo(shown, app.bookRepository.coverFileFor(shown), review = ReaderCompletionReviewState(review, ReaderReviewDraft()), intervals = intervals),
                                        CompletionActions({}, {}, {}, onReading = {}, onQuotes = {}, onAgain = if (again) ({}) else null), colors, height, below = { list.belowOf(1) },
                                    )
                                }
                            }
                        } else CompletionPage(
                            CompletionInfo(shown, app.bookRepository.coverFileFor(shown), review = ReaderCompletionReviewState(review, ReaderReviewDraft()), intervals = intervals),
                            CompletionActions({}, {}, {}, onReading = {}, onQuotes = {}, onAgain = if (again) ({}) else null), colors, Modifier.fillMaxSize().texturedBackground(colors.background),
                        )
                    }
                }
            }
        }
        settle(1_500)
        if (scrolled) repeat(5) { drag(.5f, .8f, .4f, holdMillis = 100); shot("48_end_${name}_$it", 0) }
        else shot("48_end_$name")
        if (screen != null && !scrolled) { repeat(3) { drag(.5f, .7f, .2f) }; shot("48_end_${name}_end") }
        RuntimeEnvironment.setFontScale(1f)
        RuntimeEnvironment.setQualifiers(usual)
    }
    val rated = ReaderReviewDraft(9, "Quiet, luminous, and hypnotic. The House feels as alive as any character.")
    page("whole", review = rated)
    val long = ReaderReviewDraft(9, List(6) { rated.review }.joinToString(" "))
    page("large", screen = "w320dp-h640dp", fontScale = 1.5f, review = rated)
    page("small", screen = "w360dp-h640dp", review = rated)
    page("middle", screen = "w392dp-h760dp", review = rated)
    page("long", screen = "w392dp-h760dp", review = long)
    page("long_scroll", screen = "w392dp-h760dp", scrolled = true, review = long)
    page("wide", screen = "w760dp-h392dp-land", review = rated)
    page("rtl", rtl = true, review = ReaderReviewDraft(7))
    page("again_large", screen = "w320dp-h640dp", fontScale = 1.5f, review = rated, again = true)
    page("again_small", screen = "w360dp-h640dp", review = rated, again = true)
    page("again_rtl", rtl = true, review = rated, again = true)
    page("months", started(61), review = rated, intervals = read(62) { if (it % 7 < 2) 0 else 6 + it * 37 % 50 })
    page("year", started(365), review = rated, intervals = read(366) { if (it % 5 == 0 || it in 150..185) 0 else 4 + it * 37 % 40 })
    page("year-pause", started(365), review = rated, intervals = read(366) { if (it < 9 || it > 350) 10 + it * 37 % 40 else 0 })
    page("dates", review = rated, intervals = emptyList())
    page("bare", book.copy(title = "The Strange and Very Long Journal of a Traveller Who Never Once Left the House", startedAtMillis = null, readingSeconds = 20, quotes = emptyList(), coverFileName = null))
    restart()
}
