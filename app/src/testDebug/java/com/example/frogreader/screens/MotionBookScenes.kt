package com.example.frogreader.screens

import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.model.ReadingLogDate
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogSource
import com.example.frogreader.data.model.ReadingLogStatus
import kotlinx.coroutines.runBlocking
import org.robolectric.RuntimeEnvironment

/** Movement of the book screens and Statistics, frame by frame. */
internal fun AppDriver.motionBook() {
    fun step(label: String, name: String, frames: Int = 8, millis: Long = 33) {
        click(label, settleMillis = 0)
        film(name, frames, millis)
        settle()
    }

    click("Profile")
    click("Reading Log")
    step("Dune", "book_open", 9)
    shot("book_reading")
    step("Previous period", "book_session_step", 5)
    scroll(700f)
    shot("book_reading_scrolled")
    step("All sessions", "book_sessions_open")
    step("Book info", "book_tab_info_scrolled")
    step("My reading", "book_tab_back")
    scroll(-5000f)
    step("Book info", "book_tab_info")
    step("Read more", "book_text_open")
    step("Edit book", "book_editor_open", 9)
    shot("book_editor")
    scroll(700f)
    shot("book_editor_scrolled")
    back(0)
    film("book_editor_close", 8, 33)
    settle()
    home()
    click("Profile")
    step("Statistics", "stats_open", 9)
    shot("stats_overview")
    step("Activity", "stats_tab_activity", 9)
    step("Previous period", "stats_week_back", 9, 50)
    step("Month", "stats_month", 9)
    step("Previous period", "stats_month_back", 9)
    step("Year", "stats_year", 9)
    step("Timeline", "stats_tab_timeline", 9)
    step("Previous period", "stats_day_back", 9)
    step("Month", "stats_timeline_month", 9)
    step("By book", "stats_timeline_grouped", 9)
    step("Overview", "stats_tab_overview", 9)
}

internal fun AppDriver.myReading() {
    val repository = (RuntimeEnvironment.getApplication() as FrogReaderApp).bookRepository
    fun gone(id: String, month: Int, status: ReadingLogStatus) = ReadingLogEntry(id, "The Adventures of Tom Sawyer, Complete", "Mark Twain",
        source = ReadingLogSource.FROGREADER, status = status, startedOn = ReadingLogDate(2026, month, 3),
        finishedOn = ReadingLogDate(2026, month, 14).takeIf { status == ReadingLogStatus.FINISHED }, linkedBookId = "deleted",
        readingSeconds = 5_400, ratingHalfStars = 7, review = "Breezy late-summer nostalgia.", progressFraction = .4f,
        createdAtMillis = month.toLong(), lastOpenedAtMillis = System.currentTimeMillis())
    runBlocking {
        repository.saveReadingLogEntry(gone("gone-1", 9, ReadingLogStatus.FINISHED))
        repository.saveReadingLogEntry(gone("gone-2", 11, ReadingLogStatus.IN_PROGRESS))
    }
    click("Profile")
    click("Reading Log")
    click("Finished, 6")
    repeat(6) { if (!has("The Adventures of Tom Sawyer, Complete")) scroll(500f) }
    click("The Adventures of Tom Sawyer, Complete")
    check(!has("Book info")) { "a reading without a book must not offer one" }
    shot("40_gone")
    click("More book actions")
    shot("40_gone_menu")
    // Over the menu, which is a window of its own, Back is already that of the page.
    back()
    click("Abandoned, 1")
    click("Infinite Jest")
    shot("40_paper")
    back()
    back()
    click("Library")
    for (title in listOf("1984", "Atomic Habits")) {
        longClick(title)
        shot("40_${title.substringBefore(' ')}_menu")
        click("My reading")
        shot("40_${title.substringBefore(' ')}")
        back()
    }
}

internal fun AppDriver.logPages() {
    fun expect(page: String, total: String, percent: String) = listOf("Page", "Total pages", "Percent").map { typed(it).removeSuffix("%") }.let {
        check(it == listOf(page, total, percent)) { "expected $page of $total, $percent%, but the fields say $it" }
    }
    click("Profile")
    click("Reading Log")
    click("Abandoned, 1")
    longClick("Infinite Jest")
    click("Edit reading")
    shot("41_a_percent")
    expect("", "", "22")
    type("Page", "237")
    shot("41_b_page")
    type("Total pages", "1079")
    shot("41_c_pages")
    expect("237", "1079", "22")
    // The digits stay where they were when a tap selects them.
    type("Percent", "")
    shot("41_c_selected")
    type("Total pages", "")
    shot("41_c_selected_total")
    type("Percent", "50")
    expect("540", "1079", "50")
    // No such page: the last digit is not taken.
    type("Page", "2000")
    expect("200", "1079", "19")
    type("Percent", "0")
    expect("0", "1079", "0")
    type("Page", "237")
    expect("237", "1079", "22")
    click("Save changes")
    click("Infinite Jest")
    shot("41_d_reading")
    back()
    click("Add a book")
    click("Abandoned", index = 0)
    shot("41_e_new")
}
