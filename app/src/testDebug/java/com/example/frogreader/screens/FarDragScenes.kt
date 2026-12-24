package com.example.frogreader.screens

import com.example.frogreader.FrogReaderApp
import kotlinx.coroutines.runBlocking
import org.robolectric.RuntimeEnvironment

/** Rows carried past the edge of the screen, with the finger resting there while the list runs. */
internal fun AppDriver.farDrag() {
    val repository = (RuntimeEnvironment.getApplication() as FrogReaderApp).bookRepository
    runBlocking {
        repeat(16) { repository.saveReadingQueueEntry(null, "Far book ${it + 1}", "Author ${it + 1}", "", null, detachAttachment = false) }
    }
    click("Profile")
    click("Reading Queue")
    val second = repository.readingQueue.value[2].title
    drag(.9f, .5f, .86f, steps = 10, lift = false)
    shot("33_queue_far_a")
    settle(700)
    shot("33_queue_far_b")
    settle(1_500)
    shot("33_queue_far_c")
    lift(.9f, .86f, settleMillis = 0)
    film("33_queue_far_drop", frames = 4, stepMillis = 60)
    settle()
    val landed = repository.readingQueue.value.map { it.title }.indexOf(second)
    check(landed > 10) { "$second was carried to the end of the list and landed at $landed" }

    home()
    click("Profile")
    click("Reading Log")
    click("Sort readings: Finished · newest first")
    click("Manual order")
    drag(.4f, .8f, .3f)
    settle()
    shot("33_log_far_rest")
    val before = repository.readingLog.value.map { it.title }
    // The highest whole card, by its handle: nothing may start running by itself.
    val grip = heights("Drag ").first { it > .16f }
    drag(.835f, grip, grip + .012f, steps = 3, lift = false)
    settle(500)
    shot("33_log_far_a")
    repeat(8) { moveFinger(.835f, grip + (it + 1) * (.84f - grip) / 8) }
    shot("33_log_far_b")
    settle(1_500)
    shot("33_log_far_c")
    lift(.835f, .84f, settleMillis = 0)
    film("33_log_far_drop", frames = 4, stepMillis = 60)
    settle()
    val after = repository.readingLog.value.map { it.title }
    check(after != before && after.sorted() == before.sorted()) { "nothing moved: $after" }
}
