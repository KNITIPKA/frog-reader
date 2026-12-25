package com.example.frogreader.ui.nav

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.withFrameNanos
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

    private fun stageWithCover(test: TestScope, origin: BookOrigin) = PageStage<String>(
        CoroutineScope(test.backgroundScope.coroutineContext + UnconfinedTestDispatcher(test.testScheduler) + clock),
        keyOf = { it }, isReader = { it.startsWith("book") }, originOf = { origin },
    ).also { it.show(listOf("home")) }

    @Test fun `a book under a finger stays where the finger is and can be put back`() = runTest {
        val origin = BookOrigin("dune").apply { held = true }
        val stage = stageWithCover(this, origin)
        stage.show(listOf("home", "book"))
        frames(50)
        assertEquals(0f, stage.page("book").covers, 0f)
        stage.lift(.15f)
        frames(50)
        assertEquals(.15f, stage.page("book").covers, 0f)
        assertEquals(listOf("home", "book"), stage.names())
        origin.held = false
        stage.show(listOf("home"))
        frames(200)
        assertEquals(listOf("home"), stage.names())
        assertTrue(stage.settled)
    }

    @Test fun `a book waits in its cover for its text and takes off with it`() = runTest {
        val stage = stageWithCover(this, BookOrigin("dune"))
        stage.show(listOf("home", "book"))
        frames(8)
        val book = stage.page("book")
        assertEquals("there is no text yet", 0f, book.covers, 0f)
        stage.ink(book)
        frames(5)
        assertTrue(book.covers > 0f)
        frames(200)
        assertEquals(null, book.origin)
        assertEquals(listOf("book"), stage.names())
        assertTrue(stage.settled)
    }

    @Test fun `a book that takes too long sets off without its text`() = runTest {
        val stage = stageWithCover(this, BookOrigin("dune"))
        stage.show(listOf("home", "book"))
        frames(19)
        assertEquals(0f, stage.page("book").covers, 0f)
        frames(200)
        assertEquals(listOf("book"), stage.names())
        assertTrue(stage.settled)
    }

    /** The place to go back to is there after three frames, as a card in a page that has yet to be built. */
    private fun stageWithCard(test: TestScope, card: BookOrigin, seen: MutableList<String> = mutableListOf()) = PageStage<String>(
        CoroutineScope(test.backgroundScope.coroutineContext + UnconfinedTestDispatcher(test.testScheduler) + clock),
        keyOf = { it }, isReader = { it.startsWith("book") },
        aimOf = { _, _ -> BookOrigin("dune") },
        landingOf = { book, below ->
            seen += "$book to $below"
            repeat(3) { withFrameNanos { } }
            card.also { it.expect() }
        },
    ).also { it.show(listOf("home")) }

    private fun PageStage<String>.openBook() {
        show(listOf("home", "book"))
        frames(300)
        assertEquals(listOf("book"), names())
    }

    @Test fun `a closing book sets off at once and bends to its card when that is found`() = runTest {
        val card = BookOrigin("dune")
        val stage = stageWithCard(this, card)
        stage.openBook()
        stage.show(listOf("home"))
        frames(3)
        assertTrue("it does not wait for the place", stage.page("book").covers < 1f)
        frames(9)
        assertTrue(stage.page("book").origin === card)
        assertTrue(card.lent)
        assertTrue(stage.page("book").covers < 1f)
        frames(200)
        assertEquals(listOf("home"), stage.names())
        assertFalse("the card is there again", card.lent)
    }

    @Test fun `a back gesture on a book only shows the way and may be taken back`() = runTest {
        val card = BookOrigin("dune")
        val stage = stageWithCard(this, card)
        stage.openBook()
        stage.ink(stage.page("book"))
        stage.hold("home")
        stage.drag(.1f, 16)
        assertEquals("it follows from the first moment", .96f, stage.page("book").covers, .001f)
        frames(30)
        assertTrue(stage.page("book").origin === card)
        assertEquals(.96f, stage.page("book").covers, .001f)
        stage.drag(1f, 32)
        assertTrue("the text stays readable under the finger", stage.page("book").covers > .5f)
        stage.release()
        frames(300)
        assertEquals(listOf("book"), stage.names())
        assertEquals(1f, stage.page("book").covers, 0f)
        assertEquals(null, stage.page("book").origin)
        assertFalse(card.lent)
        assertTrue(stage.settled)
    }

    @Test fun `letting go before the card is found changes nothing`() = runTest {
        val stage = stageWithCard(this, BookOrigin("dune"))
        stage.openBook()
        stage.hold("home")
        stage.drag(.3f, 16)
        stage.release()
        frames(300)
        assertEquals(listOf("book"), stage.names())
        assertEquals(1f, stage.page("book").covers, 0f)
        assertTrue(stage.settled)
    }

    @Test fun `a pulled book follows the finger all the way and goes on at its speed`() = runTest {
        val stage = stageWithCard(this, BookOrigin("dune"))
        stage.openBook()
        stage.hold("home")
        frames(60)
        // The place is at the very top here. All the way down the book is still a page, not a cover far from its place.
        stage.pull(1400f, 2000f)
        assertEquals(.6f, stage.page("book").covers, .001f)
        assertEquals("the top edge is where the finger is", 1400f, stage.page("book").drop, .1f)
        stage.pulled(3000f, 2000f)
        stage.show(listOf("home"))
        var before = 1400f
        while (stage.names().size > 1) {
            val book = stage.page("book")
            assertTrue("it only ever goes up", book.drop <= before)
            assertTrue("a cover is never far from its place", book.covers > .1f || book.drop < 500f)
            before = book.drop
            frames(1)
        }
        assertTrue("it does not jump at the end", before < 20f)
        assertEquals(listOf("home"), stage.names())
    }

    @Test fun `the page below a book can be built ahead`() = runTest {
        val stage = stageWithCard(this, BookOrigin("dune"))
        stage.openBook()
        stage.prepare("home")
        assertEquals(listOf("home", "book"), stage.names())
        assertTrue("nothing has moved", stage.settled)
        val home = stage.page("home")
        stage.hold("home")
        stage.drag(.2f, 16)
        stage.release()
        frames(300)
        assertTrue("it is still there for the next time", stage.settled && stage.page("home") === home)
        stage.forget()
        assertEquals(listOf("book"), stage.names())
        stage.prepare("home")
        stage.show(listOf("home"))
        frames(300)
        assertEquals(listOf("home"), stage.names())
        assertTrue(stage.settled)
    }

    @Test fun `a finger resting on the threshold passes it once`() {
        assertFalse(passes(.19f, passed = false))
        assertTrue(passes(.2f, passed = false))
        assertTrue(passes(.18f, passed = true))
        assertFalse(passes(.1f, passed = true))
    }

    @Test fun `a book opened from another book does not look for a card`() = runTest {
        val seen = mutableListOf<String>()
        val stage = stageWithCard(this, BookOrigin("dune"), seen)
        stage.show(listOf("home", "book", "book2"))
        frames(300)
        stage.show(listOf("home", "book"))
        frames(300)
        assertEquals(listOf("book"), stage.names())
        assertEquals(emptyList<String>(), seen)
    }
}
