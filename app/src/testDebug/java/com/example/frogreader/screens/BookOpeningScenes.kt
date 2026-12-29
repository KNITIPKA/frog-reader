package com.example.frogreader.screens

import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.PageTurnAnimation
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.model.ReaderChromeStyle
import com.example.frogreader.data.model.ReadingProgress
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking

private const val Chapters = 9
private const val Paragraphs = 40

/** Dune and Piranesi become real books left in the middle of the fifth chapter. Every paragraph says where it is. */
internal fun AppDriver.numberedBooks(app: FrogReaderApp, chapters: Int = Chapters, name: (Int) -> String = { "Chapter $it" }) {
    // The place is counted through the whole book: the cover, then a heading and its paragraphs in every chapter.
    val place = ReadingProgress(chapterIndex = 4, elementIndex = 1 + 4 * (Paragraphs + 1) + 20, fraction = .51f, totalPages = 90, pagesLeftInChapter = 4)
    listOf("piranesi", "dune").forEach { id ->
        writeNumberedBook(File(app.filesDir, "books/sample-$id.epub"), chapters, name)
        runBlocking { app.bookRepository.saveProgress(id, place) }
    }
    restart()
    settle(4_000)
}

/** The way of a book out of its card or cover and onto the whole screen. */
internal fun AppDriver.bookOpening(app: FrogReaderApp) {
    numberedBooks(app)
    shot("19_open_0_library")

    // The card in the bar: a tap, then back.
    touchAndLift(HeroX, HeroY)
    film("19_open_a_tap", 12)
    settle()
    shot("19_open_a_there")
    back(0)
    film("19_open_a_back", 8)
    settle(2_000)

    // Up under the finger, not far enough, and let go: the card takes its book back.
    drag(HeroX, HeroY, HeroY - .06f, steps = 6, lift = false)
    settle(120)
    shot("19_open_b_little", 0)
    lift(HeroX, HeroY - .06f, 0)
    film("19_open_b_return", 8)
    settle(1_500)
    shot("19_open_b_library")

    // Far enough.
    drag(HeroX, HeroY, HeroY - .16f, steps = 8, lift = false)
    shot("19_open_c_under_finger", 0)
    repeat(8) { moveFinger(HeroX, HeroY - .16f - .03f * it) }
    shot("19_open_c_further", 0)
    lift(HeroX, HeroY - .4f, 0)
    film("19_open_c_let_go", 8)
    settle()
    shot("19_open_c_there")
    back()
    settle(1_500)

    // From a cover in the grid, never opened on this phone before.
    touchAndLift(.18f, .24f)
    film("19_open_d_cover", 10)
    settle()
    shot("19_open_d_there")
}

/** The black band over the camera: on the page, with the menus, and while the book flies. */
internal fun AppDriver.cameraBand(app: FrogReaderApp) {
    numberedBooks(app)
    settings { it.copy(hideCamera = true) }
    cameraInScreen(CameraTop)
    touchAndLift(HeroX, HeroY)
    film("36_band_open", 8)
    settle(2_500)
    cameraInScreen(CameraTop)
    shot("36_band_page")
    fun openWithMenus(name: String) {
        touchAndLift(.5f, .5f)
        settle(1_500)
        // The bars that come with the menus reset what the window was told.
        cameraInScreen(CameraTop)
        shot("36_band_$name")
    }
    openWithMenus("menus")
    fun reopen(change: (AppSettings) -> AppSettings) {
        settings(change)
        cameraInScreen(CameraTop)
        touchAndLift(HeroX, HeroY)
        settle(2_500)
    }
    reopen { it.copy(readerChromeStyle = ReaderChromeStyle.REGULAR) }
    openWithMenus("menus_classic")
    reopen { it.copy(hideCamera = false) }
    cameraInScreen(CameraTop)
    shot("36_band_off")
    settings { it.copy(readerChromeStyle = ReaderChromeStyle.FLOATING) }
}

/** Pages of a real book turned with Curl: dragged slowly by the side and by a corner, flicked, let go halfway and turned back. */
internal fun AppDriver.pageCurl(app: FrogReaderApp) {
    runBlocking { app.bookRepository.saveReaderSettings("piranesi", ReaderSettings(pageTurnAnimation = PageTurnAnimation.PAGE_CURL)) }
    runBlocking { app.bookRepository.saveReaderSettings("dune", ReaderSettings(pageTurnAnimation = PageTurnAnimation.PAGE_CURL)) }
    numberedBooks(app)
    touchAndLift(HeroX, HeroY)
    settle(3_000)
    fun pull(name: String, from: Pair<Float, Float>, to: Pair<Float, Float>, steps: Int = 24) {
        drag(from.first, from.second, from.second, steps = 0, lift = false)
        repeat(steps) { step ->
            val part = (step + 1f) / steps
            moveFinger(from.first + (to.first - from.first) * part, from.second + (to.second - from.second) * part)
            if (step % 3 == 2) shot("37_curl_${name}_${(step / 3)}", 0)
        }
    }
    pull("a_side", .8f to .55f, .2f to .5f)
    lift(.2f, .5f, 0)
    film("37_curl_a_go", 8, stepMillis = 40)
    settle(1_500)
    pull("b_corner", .95f to .93f, .3f to .6f)
    settle(200)
    lift(.3f, .6f, 0)
    film("37_curl_b_go", 8, stepMillis = 40)
    settle(1_500)
    pull("c_middle", .5f to .5f, .25f to .5f, steps = 12)
    settle(200)
    lift(.25f, .5f, 0)
    film("37_curl_c_cancel", 8, stepMillis = 40)
    settle(1_500)
    pull("d_back", .15f to .5f, .8f to .5f)
    lift(.8f, .5f, 0)
    film("37_curl_d_go", 8, stepMillis = 40)
    settle(1_500)
    touchAndLift(.95f, .5f)
    film("37_curl_e_tap", 10, stepMillis = 40)
    settle(1_500)
}

/** Grain on the menus of the reader, and on the page once its own switch is on. */
internal fun AppDriver.readerTexture(app: FrogReaderApp) {
    runBlocking { app.bookRepository.saveReaderSettings("piranesi", ReaderSettings(pageTurnAnimation = PageTurnAnimation.PAGE_CURL)) }
    numberedBooks(app)
    touchAndLift(HeroX, HeroY)
    settle(3_000)
    shot("38_grain_a_page")
    touchAndLift(.5f, .5f)
    settle(1_500)
    shot("38_grain_b_menus")
    click("Contents")
    settle(1_500)
    shot("38_grain_c_contents")
    click("Quotes")
    shot("38_grain_d_quotes")
    click("Reading settings")
    settle(1_500)
    shot("38_grain_e_settings")
    settings { it.copy(pageTexture = true) }
    touchAndLift(HeroX, HeroY)
    settle(3_000)
    shot("38_grain_f_page_on")
    touchAndLift(.5f, .5f)
    settle(1_500)
    click("Search")
    shot("38_grain_g_search")
    back()
    click("Reading settings")
    settle(1_500)
    // The switch of the page is the last one, so the panel is opened in full and scrolled to its end.
    drag(.5f, .45f, .02f)
    settle(1_000)
    repeat(6) { drag(.5f, .7f, .2f) }
    settle()
    shot("38_grain_h_settings_on")
    back()
    touchAndLift(.5f, .4f)
    settle(1_500)
    drag(.9f, .8f, .8f, steps = 0, lift = false)
    repeat(12) { moveFinger(.9f - .05f * it, .8f - .01f * it) }
    shot("38_grain_i_curl", 0)
    touchCancel()
}

/** Both kinds of reader bars, closed and with the settings pulled out of them. */
internal fun AppDriver.readerBars(app: FrogReaderApp) {
    numberedBooks(app)
    for (style in ReaderChromeStyle.entries) {
        settings { it.copy(readerChromeStyle = style) }
        restart()
        openWithBars()
        shot("39_bars_${style.name.lowercase()}")
        click("Reading settings", settleMillis = 0)
        film("39_bars_${style.name.lowercase()}_opening", frames = 6)
        settle(1_500)
        shot("39_bars_${style.name.lowercase()}_settings")
        click("Contents")
        settle(1_500)
        shot("39_bars_${style.name.lowercase()}_contents")
    }
    settings { it.copy(readerChromeStyle = ReaderChromeStyle.FLOATING) }
    // From the line of the chapter to that of the book.
    settings { it.copy(readerLineShowsBook = false) }
    chapterLine(app)
    settings { it.copy(readerLineShowsBook = true) }
    recounting(app)
    restart()
}

/** Loading happens in real time, so on a busy computer the page may come later than usual. */
internal fun AppDriver.openWithBars() {
    touchAndLift(HeroX, HeroY)
    settle(3_000)
    repeat(4) {
        if (has("Reading settings")) return
        touchAndLift(.5f, .5f)
        settle(1_500)
    }
}

/** The line of the chapter: under the finger, through the arrows, as the line of the whole book, and in Scroll. */
private fun AppDriver.chapterLine(app: FrogReaderApp) {
    for (mode in ReadingMode.entries) {
        val name = "39_line_${mode.name.lowercase()}"
        runBlocking { listOf("piranesi", "dune").forEach { app.bookRepository.saveReaderSettings(it, ReaderSettings(readingMode = mode)) } }
        restart()
        openWithBars()
        shot("${name}_a_opened")
        if (mode == ReadingMode.PAGES) {
            // Pages 27 to 31, then into the next chapter: the knob goes along with the page.
            for (page in 1..6) {
                swipe(.8f, .2f, .5f)
                if (page == 1) film("${name}_a_turned", frames = 8)
                if (page == 6) film("${name}_a_next", frames = 12, stepMillis = 32)
                settle(1_500)
            }
        }
        click("Next chapter", settleMillis = 0)
        film("${name}_b_next", frames = 6)
        settle(2_000)
        shot("${name}_b_next_there")
        val line = LineY
        drag(.2f, line, line, steps = 1, lift = false)
        for (step in 1..10) { moveFinger(.2f + .063f * step, line); frames(1) }
        shot("${name}_c_held", 0)
        lift(.83f, line, 2_000)
        shot("${name}_c_let_go")
        click("Progress through the whole book", settleMillis = 0)
        film("${name}_d_book", frames = 4)
        settle(1_500)
        shot("${name}_d_book_there")
        click("Previous chapter")
        settle(2_000)
        shot("${name}_e_previous")
        settings { it.copy(readerLineShowsBook = false) }
    }
    runBlocking { listOf("piranesi", "dune").forEach { app.bookRepository.saveReaderSettings(it, ReaderSettings()) } }
}

/** The pages of a long book are counted again after every press: the numbers stay until the new ones are there. */
private fun AppDriver.recounting(app: FrogReaderApp) {
    numberedBooks(app, chapters = 60)
    openWithBars()
    swipe(.8f, .2f, .5f)
    settle(4_000)
    click("Reading settings")
    settle(1_000)
    for ((name, button) in listOf("paragraphs" to "Increase paragraph spacing", "text" to "Increase font size")) {
        shot("39_recount_${name}_before")
        repeat(3) { press ->
            click(button, settleMillis = 0)
            film("39_recount_${name}_$press", frames = if (press < 2) 4 else 20, stepMillis = 48)
        }
        settle(6_000)
        shot("39_recount_${name}_there")
    }
    runBlocking { listOf("piranesi", "dune").forEach { app.bookRepository.saveReaderSettings(it, ReaderSettings()) } }
    numberedBooks(app)
}

/** Another chapter: the next one, one far away, and several quick presses in a row. */
internal fun AppDriver.chapterJumps(app: FrogReaderApp) {
    for (mode in ReadingMode.entries.reversed()) {
        numberedBooks(app, chapters = 60)
        runBlocking { listOf("piranesi", "dune").forEach { app.bookRepository.saveReaderSettings(it, ReaderSettings(readingMode = mode)) } }
        restart()
        openWithBars()
        settle(4_000)
        val name = "40_jump_${mode.name.lowercase()}"
        fun jump(step: String, action: () -> Unit) {
            shot("${name}_${step}_before", 0)
            action()
            film("${name}_$step", frames = 24, stepMillis = 16)
            settle(2_500)
            shot("${name}_${step}_there", 0)
        }
        jump("a_next") { click("Next chapter", settleMillis = 0) }
        jump("b_previous") { click("Previous chapter", settleMillis = 0) }
        jump("c_quick") { repeat(4) { click("Next chapter", settleMillis = 96) } }
        click("Contents")
        settle(1_000)
        jump("d_near") { click("Chapter 11", settleMillis = 0) }
        repeat(8) { drag(.5f, .85f, .5f, steps = 4) }
        jump("e_far") { click("Chapter 57", settleMillis = 0) }
    }
    runBlocking { listOf("piranesi", "dune").forEach { app.bookRepository.saveReaderSettings(it, ReaderSettings()) } }
}

/** The middle of the line in the floating bar. */
private const val LineY = .955f

/** The way back into the card in the bar: with the button, the back gesture and the header pulled down. */
internal fun AppDriver.bookClosing(app: FrogReaderApp) {
    numberedBooks(app)
    fun openCard() {
        touchAndLift(HeroX, HeroY)
        settle(2_500)
    }

    openCard()
    back(0)
    film("19_close_a_button", 22, stepMillis = 24)
    settle(2_000)
    shot("19_close_a_library")

    // The gesture only shows where the book will go. First a change of mind, then for real.
    openCard()
    backStart()
    repeat(12) { backMove(it / 12f); frames(1) }
    shot("19_close_b_held", 0)
    backEnd(leave = false)
    film("19_close_b_stays", 10, stepMillis = 32)
    settle(1_500)
    shot("19_close_b_there")
    backStart()
    repeat(8) { backMove(it / 12f); frames(1) }
    backEnd(leave = true)
    film("19_close_c_gesture", 16, stepMillis = 32)
    settle(2_000)
    shot("19_close_c_library")

    // The header is the handle.
    openCard()
    touchAndLift(.5f, .5f)
    settle(1_500)
    shot("19_close_d_header")
    drag(.5f, HeaderY, HeaderY + .1f, steps = 8, lift = false)
    shot("19_close_d_little", 0)
    settle(120)
    lift(.5f, HeaderY + .1f, 0)
    film("19_close_d_return", 10, stepMillis = 32)
    settle(1_500)
    shot("19_close_d_there")
    drag(.5f, HeaderY, HeaderY + .1f, steps = 8, lift = false)
    repeat(20) {
        moveFinger(.5f, HeaderY + .1f + .02f * (it + 1))
        if (it % 5 == 4) shot("19_close_e_pull_${it / 5}", 0)
    }
    settle(120)
    lift(.5f, HeaderY + .5f, 0)
    film("19_close_e_let_go", 16, stepMillis = 32)
    settle(2_000)
    shot("19_close_e_library")

    // Opened from its cover, the book becomes the one in the bar and goes there.
    touchAndLift(.18f, .24f)
    settle(3_000)
    back(0)
    film("19_close_f_cover", 18, stepMillis = 32)
    settle(2_000)
    shot("19_close_f_library")

    // In a hurry: back while the book is still on its way in.
    touchAndLift(HeroX, HeroY)
    settle(120)
    back(0)
    film("19_close_g_hurry", 12, stepMillis = 32)
    settle(2_000)
    shot("19_close_g_library")
}

/** Books that do not come from the card in the bar: from covers, rows, an open folder and the page of a book. */
internal fun AppDriver.bookPlaces(app: FrogReaderApp) {
    numberedBooks(app)
    // The card is swiped away. The next book comes from its cover and is the card again when it closes.
    swipe(.7f, .05f, HeroY)
    settle(2_000)
    shot("19_place_b_no_card")
    touchAndLift(.18f, .24f)
    film("19_place_b_in", 9, stepMillis = 32)
    settle(3_000)
    back(0)
    film("19_place_b_out", 14, stepMillis = 32)
    settle(1_500)
    shot("19_place_b_library")
    // Another book takes the place of the first one in the bar.
    touchAndLift(.18f, .24f)
    settle(3_000)
    backStart()
    repeat(12) { backMove(it / 12f); frames(1) }
    shot("19_place_c_held", 0)
    backEnd(leave = true)
    film("19_place_c_out", 10, stepMillis = 32)
    settle(1_500)
    touchAndLift(.18f, .24f)
    settle(3_000)
    touchAndLift(.5f, .5f)
    settle(1_500)
    shot("19_place_d_header")
    drag(.5f, HeaderY, HeaderY + .12f, steps = 8, lift = false)
    shot("19_place_d_pull", 0)
    repeat(12) { moveFinger(.5f, HeaderY + .12f + .015f * (it + 1)) }
    shot("19_place_d_further", 0)
    lift(.5f, HeaderY + .3f, 0)
    film("19_place_d_out", 10, stepMillis = 32)
    settle(1_500)

    // The page of a book has its cover too.
    longClick("Piranesi")
    settle(1_500)
    shot("19_place_e_menu")
    click("Book info")
    settle(2_000)
    shot("19_place_e_page")
    click("Continue reading")
    settle(3_000)
    back(0)
    film("19_place_e_out", 12, stepMillis = 32)
    settle(1_500)
    back()
    settle(1_500)

    // As a list.
    click("List view")
    settle(1_500)
    shot("19_place_f_list")
    touchAndLift(.4f, .2f)
    film("19_place_f_in", 9, stepMillis = 32)
    settle(3_000)
    back(0)
    film("19_place_f_out", 14, stepMillis = 32)
    settle(1_500)
    shot("19_place_f_list_again")
    click("Grid view")

    // From an open folder, which stays open.
    val shelf = runBlocking { app.bookRepository.createShelf(listOf("piranesi", "hailmary"), "Numbered") }
    settle(2_000)
    click("Numbered")
    settle(1_500)
    shot("19_place_a_folder")
    touchAndLift(.18f, .92f)
    film("19_place_a_in", 9, stepMillis = 32)
    settle(3_000)
    shot("19_place_a_there")
    back(0)
    film("19_place_a_out", 14, stepMillis = 32)
    settle(1_500)
    shot("19_place_a_folder_again")
    // Pulled almost to the bottom, far below its cover, and let go: one way to the cover.
    touchAndLift(.18f, .92f)
    settle(3_000)
    touchAndLift(.5f, .5f)
    settle(1_500)
    drag(.5f, HeaderY, HeaderY + .1f, steps = 6, lift = false)
    repeat(28) {
        moveFinger(.5f, HeaderY + .1f + .025f * (it + 1))
        if (it % 9 == 0) shot("19_place_g_pull_${it / 9}", 0)
    }
    lift(.5f, HeaderY + .8f, 0)
    film("19_place_g_out", 14, stepMillis = 32)
    settle(1_500)
    shot("19_place_g_folder")
    // The next scene finds the library as it was, with the card in the bar.
    back()
    runBlocking { app.bookRepository.deleteShelf(shelf.id) }
    restart()
    settle(2_000)
}

private const val HeaderY = .07f
private const val HeroX = .4f
private const val CameraTop = 130
private const val HeroY = .885f

internal fun AppDriver.touchAndLift(x: Float, y: Float) = drag(x, y, y, holdMillis = 64, steps = 0, lift = false).also { lift(x, y, 0) }

private fun writeNumberedBook(file: File, count: Int, name: (Int) -> String) = ZipOutputStream(file.outputStream()).use { zip ->
    fun entry(path: String, text: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(text.encodeToByteArray())
        zip.closeEntry()
    }
    val chapters = 1..count
    entry("META-INF/container.xml", """<container><rootfiles><rootfile full-path="OPS/book.opf"/></rootfiles></container>""")
    entry("OPS/book.opf", """<package xmlns="http://www.idpf.org/2007/opf" version="3.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
        <dc:title>Dune</dc:title><dc:language>en</dc:language></metadata><manifest>
        <item id="nav" href="nav.xhtml" properties="nav" media-type="application/xhtml+xml"/>
        ${chapters.joinToString("") { """<item id="c$it" href="c$it.xhtml" media-type="application/xhtml+xml"/>""" }}
        </manifest><spine>${chapters.joinToString("") { """<itemref idref="c$it"/>""" }}</spine></package>""")
    entry("OPS/nav.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><body><nav epub:type="toc"><ol>
        ${chapters.joinToString("") { """<li><a href="c$it.xhtml">${name(it)}</a></li>""" }}</ol></nav></body></html>""")
    chapters.forEach { chapter ->
        entry("OPS/c$chapter.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml"><body><h1>Chapter $chapter</h1>
            ${(1..Paragraphs).joinToString("") { "<p>Chapter $chapter, paragraph $it. The sand kept its own time, and every step across it had to be learned again before the wind took it away.</p>" }}
            </body></html>""")
    }
}
