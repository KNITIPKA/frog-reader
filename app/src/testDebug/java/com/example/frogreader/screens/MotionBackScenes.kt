package com.example.frogreader.screens

import com.example.frogreader.FrogReaderApp
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.robolectric.RuntimeEnvironment

/**
 * Hurried fingers on the way back from Reading Log: gestures begun, dropped and begun again, taps in
 * between. Whatever happens, the log lives on the right and Profile gives way to the left.
 */
internal fun AppDriver.backGesture() {
    click("Profile")
    val profileRest = checkNotNull(left("Reading Queue")) { "no queue row" }
    click("Reading Log")
    settle()
    val filter = "Abandoned"
    val logRest = checkNotNull(left(filter)) { "no filter" }
    val wrong = mutableListOf<String>()
    repeat(40) { round ->
        val random = Random(round)
        val did = mutableListOf<String>()
        var where = "log"
        fun watch(frames: Int) = repeat(frames) {
            frames(1)
            val log = left(filter)
            val profile = left("Reading Queue")
            if (log != null && log < logRest - 1f) wrong += "$round $did: log at ${log - logRest}"
            if (profile != null && profile > profileRest + 1f) wrong += "$round $did: profile at ${profile - profileRest}"
        }
        repeat(6) {
            if (where == "log") {
                val leave = random.nextInt(3) == 0
                did += if (leave) "leave" else "drop"
                backStart()
                watch(random.nextInt(3))
                repeat(random.nextInt(4)) { step -> backMove((step + 1) * .2f); watch(random.nextInt(2)) }
                backEnd(leave)
                if (leave) where = "profile"
            } else {
                did += "open"
                if (has("Reading Log")) { click("Reading Log", settleMillis = 0); where = "log" }
            }
            // Three frames after a tap is already faster than any finger.
            watch(3 + random.nextInt(12))
        }
        settle()
        if (left(filter) == null ) { if (has("Reading Log")) click("Reading Log") }
        settle(300)
    }
    check(wrong.isEmpty()) { "${wrong.size}: " + wrong.distinctBy { it.substringBefore(":") }.take(12).joinToString("\n") }
}

/** Half a gesture must move the page [label] is on by about half the screen, and dropping it must bring it back. */
private fun AppDriver.checkFollows(name: String, label: String) {
    val rest = checkNotNull(left(label)) { "$name: no '$label'" }
    backStart()
    repeat(5) { backMove((it + 1) * .1f); frames(1) }
    frames(1)
    val held = checkNotNull(left(label)) { "$name: '$label' is gone" }
    shot("39_${name}_held", settleMillis = 0)
    check(held - rest in 400f..700f) { "$name moved by ${held - rest}" }
    backEnd(leave = false)
    settle()
    check(left(label) == rest) { "$name did not come back: ${left(label)}, was $rest" }
    backStart()
    repeat(3) { backMove((it + 1) * .1f); frames(1) }
    backEnd(leave = true)
    film("39_${name}_out", frames = 4, stepMillis = 64)
    settle()
}

internal fun AppDriver.backFollows() {
    click("Profile")
    checkFollows("tabs", "Quotes & Bookmarks")
    check(has("Settings")) { "not in the library" }
    click("Profile")
    click("Quotes & Bookmarks")
    checkFollows("quotes", "Dune")
    click("Quotes & Bookmarks")
    click("Dune")
    shot("39_book")
    checkFollows("quotes_book", "Chapter 1")
    shot("39_shelf")
    click("Search collection")
    shot("39_shelf_search")
    back()
    shot("39_shelf_again")
    back()
    click("Library")
    click("Settings")
    click("Theme")
    checkFollows("settings", "Midnight")
    shot("39_settings_root")
}

internal fun AppDriver.backDock() {
    val repository = (RuntimeEnvironment.getApplication() as FrogReaderApp).bookRepository
    runBlocking {
        repeat(16) { repository.saveReadingQueueEntry(null, "Far book ${it + 1}", "Author ${it + 1}", "", null, detachAttachment = false) }
    }
    click("Profile")
    for (row in listOf("Reading Queue", "Reading Log")) {
        val name = row.substringAfter(' ').lowercase()
        click(row)
        backStart()
        repeat(3) { backMove((it + 1) * .1f); frames(1) }
        shot("36_${name}_held", settleMillis = 0)
        backEnd(leave = true)
        film("36_$name", frames = 14, stepMillis = 16)
        settle()
    }
}
