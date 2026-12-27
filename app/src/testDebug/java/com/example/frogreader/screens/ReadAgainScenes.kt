package com.example.frogreader.screens

import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.data.model.ReadingProgress
import com.example.frogreader.data.model.ReadingStatus
import kotlinx.coroutines.runBlocking

private const val Chapters = 6
private const val Title = "Piranesi"
private const val Id = "piranesi"

/** A book that is finished already: opened, read once more, taken back, looked through; and an abandoned one. */
internal fun AppDriver.readAgain(app: FrogReaderApp) {
    val repo = app.bookRepository
    fun status() = repo.bookById(Id)!!.status
    fun readings() = repo.readingLog.value.count { it.linkedBookId == Id }
    for (mode in ReadingMode.entries) {
        val name = "49_again_${mode.name.lowercase()}"
        numberedBooks(app, Chapters)
        runBlocking {
            repo.saveReaderSettings(Id, ReaderSettings(readingMode = mode))
            repo.saveProgress(Id, ReadingProgress(chapterIndex = Chapters - 1, elementIndex = Chapters * 41, fraction = 1f, totalPages = 90))
            repo.markFinished(Id)
        }
        restart()
        settle(2_000)
        val before = readings()
        longClick(Title)
        shot("${name}_a_sheet")
        forgetVibration()
        click("Open book", settleMillis = 0)
        film("${name}_b_opening", frames = 10, stepMillis = 96)
        settle(3_000)
        shot("${name}_b_open", 0)
        check(vibrated() == null) { "Opening a finished book is answered with a vibration in $mode" }
        check(has("Read again") && has("Back to library")) { "A finished book does not open on its last page in $mode" }
        check(status() == ReadingStatus.FINISHED && readings() == before)
        click("Read again", settleMillis = 0)
        film("${name}_c_turn", frames = 12, stepMillis = 48)
        settle(1_000)
        shot("${name}_c_first_page", 0)
        check(status() == ReadingStatus.READING && readings() == before + 1) { "Read again begins nothing in $mode" }
        click("Undo", settleMillis = 0)
        film("${name}_d_undo", frames = 8, stepMillis = 96)
        settle(3_000)
        shot("${name}_d_back", 0)
        check(status() == ReadingStatus.FINISHED && readings() == before && has("Read again")) { "The reading is not taken back in $mode" }
        // Back into the text, where the same is offered with the menus only.
        if (mode == ReadingMode.SCROLL) repeat(2) { drag(.5f, .3f, .8f) } else repeat(3) { swipe(.15f, .85f, .5f); settle(700) }
        settle(1_500)
        shot("${name}_e_text", 0)
        touchAndLift(.5f, .5f)
        settle(1_500)
        shot("${name}_e_bars", 0)
        check(has("Read again")) { "No way to another reading with the menus in $mode" }
        back(2_500)
        // Left in the text, it opens on its last page all the same, and the place in the text is one tap away.
        longClick(Title)
        click("Open book", settleMillis = 3_500)
        shot("${name}_e_next_time", 0)
        check(has("Read again") && has("Back to library")) { "A finished book left in the text does not open on its last page in $mode" }
        if (mode == ReadingMode.SCROLL) drag(.5f, .3f, .7f) else swipe(.15f, .85f, .5f)
        settle(1_500)
        touchAndLift(.5f, .5f)
        settle(1_500)
        shot("${name}_e_way_back", 0)
        back(2_500)
        // From the library straight onto page 1, with nothing asked on the way.
        longClick(Title)
        click("Read again", settleMillis = 0)
        film("${name}_f_from_library", frames = 10, stepMillis = 96)
        settle(3_000)
        shot("${name}_f_there", 0)
        check(status() == ReadingStatus.READING && readings() == before + 1 && has("Undo")) { "The library asks again in $mode" }
        back(2_500)
        // Put aside, it opens in its place.
        runBlocking {
            repo.saveProgress(Id, ReadingProgress(chapterIndex = 3, elementIndex = 145, fraction = .6f, totalPages = 90))
            val entry = repo.readingLog.value.last { it.linkedBookId == Id }
            repo.saveReadingLogEntry(entry.copy(status = ReadingLogStatus.ABANDONED))
        }
        longClick(Title)
        shot("${name}_g_abandoned_sheet")
        click("Continue reading", settleMillis = 3_000)
        shot("${name}_g_abandoned", 0)
        touchAndLift(.5f, .5f)
        settle(1_500)
        shot("${name}_g_bars", 0)
        check(has("Start over") && status() == ReadingStatus.ABANDONED) { "An abandoned book has no way to its beginning in $mode" }
        back(2_500)
    }
    // The book is left as an ordinary one that is being read.
    runBlocking {
        repo.saveReaderSettings(Id, ReaderSettings())
        repo.saveReadingLogEntry(repo.readingLog.value.last { it.linkedBookId == Id }.copy(status = ReadingLogStatus.IN_PROGRESS))
    }
}
