package com.example.frogreader.ui.nav

import androidx.compose.runtime.BroadcastFrameClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PageStageTest {
    private val clock = BroadcastFrameClock()
    private var now = 0L

    private fun frames(count: Int) = repeat(count) { now += 8_000_000; clock.sendFrame(now) }

    private fun stage(test: TestScope) = PageStage<String>(
        CoroutineScope(test.backgroundScope.coroutineContext + UnconfinedTestDispatcher(test.testScheduler) + clock),
        keyOf = { it }, isReader = { it.startsWith("book") },
    ).also { it.show(listOf("home")) }

    private fun PageStage<String>.page(name: String) = pages.first { it.entry == name }
    private fun PageStage<String>.names() = pages.map { it.entry }

    @Test fun `a new page comes over the old one and the old one goes away under it`() = runTest {
        val stage = stage(this)
        stage.show(listOf("home", "log"))
        frames(10)
        assertEquals(listOf("home", "log"), stage.names())
        assertTrue(stage.page("log").covers in .05f..1f)
        assertEquals(stage.page("log").covers, stage.covered(stage.page("home")), 0f)
        assertFalse(stage.settled)
        frames(200)
        assertEquals(listOf("log"), stage.names())
        assertTrue(stage.settled)
    }

    @Test fun `back in the middle of the way in turns the same page around`() = runTest {
        val stage = stage(this)
        stage.show(listOf("home", "log"))
        frames(12)
        val seen = stage.page("log").covers
        stage.show(listOf("home"))
        assertEquals(listOf("home", "log"), stage.names())
        assertEquals(seen, stage.page("log").covers, 0f)
        assertTrue(stage.page("log").leaving)
        frames(200)
        assertEquals(listOf("home"), stage.names())
        assertTrue(stage.settled)
    }

    @Test fun `a gesture let go at once does not move anything the wrong way`() = runTest {
        val stage = stage(this)
        stage.show(listOf("home", "log"))
        frames(200)
        repeat(3) {
            stage.hold("home")
            stage.release()
            stage.hold("home")
            val seen = stage.page("log").covers
            stage.drag(.3f, 16)
            assertEquals(listOf("home", "log"), stage.names())
            assertEquals(seen * .7f, stage.page("log").covers, .001f)
            stage.release()
            frames(2)
        }
        frames(200)
        assertEquals(listOf("log"), stage.names())
        assertEquals(1f, stage.page("log").covers, 0f)
    }

    @Test fun `letting go far enough carries the page on from the finger`() = runTest {
        val stage = stage(this)
        stage.show(listOf("home", "log"))
        frames(200)
        stage.hold("home")
        stage.drag(.4f, 16)
        stage.show(listOf("home"))
        assertEquals(.6f, stage.page("log").covers, .001f)
        frames(200)
        assertEquals(listOf("home"), stage.names())
    }

    @Test fun `a push during a way out goes on top and the leaving page still leaves`() = runTest {
        val stage = stage(this)
        stage.show(listOf("home", "log"))
        frames(200)
        stage.show(listOf("home"))
        frames(4)
        stage.show(listOf("home", "queue"))
        assertEquals(listOf("home", "log", "queue"), stage.names())
        frames(300)
        assertEquals(listOf("queue"), stage.names())
    }

    @Test fun `several pages closed at once reveal the right one`() = runTest {
        val stage = stage(this)
        stage.show(listOf("home", "log", "info"))
        frames(200)
        stage.show(listOf("home"))
        assertEquals(listOf("home", "info"), stage.names())
        frames(200)
        assertEquals(listOf("home"), stage.names())
    }

    @Test fun `the library opened from a startup book is the way back`() = runTest {
        val stage = PageStage<String>(CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler) + clock),
            keyOf = { it }, isReader = { it.startsWith("book") })
        stage.show(listOf("book"))
        stage.show(listOf("home"))
        assertEquals(listOf("home", "book"), stage.names())
        assertTrue(stage.page("book").leaving)
        frames(200)
        assertEquals(listOf("home"), stage.names())
    }
}
