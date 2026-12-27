package com.example.frogreader.ui.reader

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every item is a paragraph of 500 characters, and a page begins with every item. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderNavigationSessionTest {
    private fun TestScope.session(habits: ReaderReturnHabits = ReaderReturnHabits()) =
        ReaderNavigationSession(this, { testScheduler.currentTime }, habits) { a, b -> textBetween(a, b) { 500 } }
    private fun main(item: Int) = ReaderReturnLocation.Main(item, charOffset = 0)

    private fun TestScope.wait(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    /** The page [item] comes and is looked at for [millis]. */
    private fun TestScope.page(session: ReaderNavigationSession, item: Int, millis: Long) {
        session.observe(item, 0)
        wait(millis)
    }

    @Test fun `the way back leaves after two pages read in a row and does not come again`() = runTest {
        val session = session()
        session.remember(main(28), temporary = true, target = main(300))
        page(session, 300, 20_000)
        page(session, 301, 20_000)
        assertEquals(main(28), session.returnLocation.value)
        page(session, 302, 1_000)
        assertNull(session.returnLocation.value)
        assertNull(session.take())
    }

    @Test fun `it waits for as long as one page is looked at`() = runTest {
        val session = session()
        session.remember(main(28), temporary = true)
        page(session, 300, 3_600_000)
        assertEquals(main(28), session.take())
    }

    @Test fun `flipping through pages and going back are not reading`() = runTest {
        val session = session()
        session.remember(main(28), temporary = true)
        for (item in 300..330) page(session, item, 1_200)
        for (item in 329 downTo 310) page(session, item, 20_000)
        assertEquals(main(28), session.returnLocation.value)
    }

    @Test fun `pages flown over after one that was read start the count again`() = runTest {
        val session = session()
        session.remember(main(28), temporary = true)
        page(session, 300, 20_000)
        page(session, 301, 1_000)
        page(session, 302, 1_000)
        page(session, 303, 20_000)
        page(session, 304, 1_000)
        assertEquals(main(28), session.returnLocation.value)
    }

    @Test fun `a fling through many places counts by where it stops`() = runTest {
        val session = session()
        session.remember(main(28), temporary = true)
        page(session, 300, 20_000)
        repeat(40) { page(session, 301 + it, 30) }
        wait(20_000)
        assertEquals(main(28), session.returnLocation.value)
    }

    @Test fun `scrolling by a few lines at a time adds up to reading`() = runTest {
        val session = session()
        session.remember(main(28), temporary = true)
        for (step in 0..3) {
            session.observe(300, step * 280 % 500)
            wait(9_000)
        }
        // Backwards within the paragraph, so nothing has been proved yet.
        assertEquals(main(28), session.returnLocation.value)
        listOf(301 to 0, 301 to 290, 302 to 80, 302 to 370, 303 to 160).forEach { (item, char) ->
            session.observe(item, char)
            wait(9_000)
        }
        assertNull(session.returnLocation.value)
    }

    @Test fun `looking through chapters keeps one way back to where reading was`() = runTest {
        val session = session()
        session.remember(main(28), temporary = true)
        page(session, 100, 2_000)
        session.remember(main(100), temporary = true)
        page(session, 200, 3_000)
        session.remember(main(200), temporary = true)
        page(session, 300, 2_000)
        assertEquals(main(28), session.take())
        assertNull(session.take())
    }

    @Test fun `a place that was read or looked at for long is worth coming back to`() = runTest {
        val session = session()
        session.remember(main(28), temporary = true)
        page(session, 100, 16_000)
        session.remember(main(100), temporary = true)
        page(session, 200, 2_000)
        assertEquals(main(100), session.take())
        assertEquals(main(28), session.take())
    }

    @Test fun `a link always leads back to its own place`() = runTest {
        val session = session()
        session.remember(main(28), temporary = true)
        page(session, 100, 2_000)
        session.remember(main(100), temporary = true, followed = true)
        page(session, 200, 2_000)
        assertEquals(main(100), session.take())
        assertEquals(main(28), session.take())
    }

    @Test fun `coming back without the button makes it leave`() = runTest {
        val session = session()
        session.remember(main(28), temporary = true)
        // The old page is still there while the new one is prepared.
        page(session, 28, 2_000)
        assertEquals(main(28), session.returnLocation.value)
        page(session, 31, 2_000)
        page(session, 29, 2_000)
        assertEquals(main(28), session.returnLocation.value)
        page(session, 28, 2_000)
        assertNull(session.returnLocation.value)
    }

    @Test fun `a jump within the same lines offers nothing`() = runTest {
        val session = session()
        session.remember(main(28), temporary = true, target = ReaderReturnLocation.Main(28, charOffset = 120))
        assertNull(session.returnLocation.value)
    }

    @Test fun `with hiding switched off only coming back forgets it`() = runTest {
        val session = session()
        session.forgetAfterReading(false)
        session.remember(main(28), temporary = true)
        for (item in 300..310) page(session, item, 20_000)
        assertEquals(main(28), session.returnLocation.value)
        // Switched on again, it leaves at once: the reader has long settled.
        session.forgetAfterReading(true)
        assertNull(session.returnLocation.value)
    }

    @Test fun `ways back out of documents and notes stay whatever is read under them`() = runTest {
        val session = session()
        session.remember(main(3), temporary = false)
        val linked = ReaderReturnLocation.Linked("appendix", 5)
        session.remember(linked, temporary = false)
        for (item in 300..310) page(session, item, 20_000)
        assertEquals(linked, session.take())
        assertEquals(main(3), session.take())
        assertNull(session.take())
    }

    @Test fun `the button leaves over text that stands still and comes back with the controls`() = runTest {
        val session = session()
        session.showBars(true)
        session.remember(main(28), temporary = true)
        for (item in 300..310) page(session, item, 1_500)
        assertTrue("still flipping", session.offered.value)
        wait(10_000)
        assertFalse(session.offered.value)
        assertEquals("the way back itself is not forgotten", main(28), session.returnLocation.value)
        page(session, 311, 2_000)
        assertFalse("reading on under open controls does not bring it back", session.offered.value)
        session.showBars(false)
        session.showBars(true)
        assertTrue(session.offered.value)
        wait(10_000)
        assertFalse(session.offered.value)
        session.remember(main(311), temporary = true)
        assertTrue("a new jump offers anew", session.offered.value)
    }

    @Test fun `its time does not run while nobody sees it`() = runTest {
        val session = session()
        session.remember(main(28), temporary = true)
        page(session, 300, 60_000)
        session.showBars(true)
        assertTrue(session.offered.value)
        wait(9_000)
        assertTrue(session.offered.value)
        wait(1_500)
        assertFalse(session.offered.value)
    }

    @Test fun `it waits when hiding is off, when Android asks for time, and out of documents`() = runTest {
        val off = session().apply { showBars(true); forgetAfterReading(false); remember(main(28), temporary = true) }
        val slow = session().apply { showBars(true); waitAtLeast(30_000); remember(main(28), temporary = true) }
        val document = session().apply { showBars(true); remember(main(28), temporary = false) }
        wait(29_000)
        assertTrue(slow.offered.value)
        wait(60_000)
        assertFalse(slow.offered.value)
        assertTrue(off.offered.value)
        assertTrue(document.offered.value)
    }

    @Test fun `patience follows the reader within limits`() = runTest {
        assertEquals(10_000L, ReaderReturnHabits(listOf(500, 500)).patience)
        assertEquals(6_000L, ReaderReturnHabits(List(20) { 1_000L }).patience)
        assertEquals("one odd pause", 6_000L, ReaderReturnHabits(List(19) { 1_000L } + 19_000L).patience)
        assertEquals(12_000L, ReaderReturnHabits(List(20) { 8_000L }).patience)
        assertEquals(20_000L, ReaderReturnHabits(List(20) { 20_000L }).patience)
        var saved = emptyList<Long>()
        val habits = ReaderReturnHabits(List(20) { 1_000L }) { saved = it }
        val session = session(habits)
        session.showBars(true)
        repeat(3) {
            session.remember(main(28), temporary = true)
            page(session, 300, 7_000)
            assertFalse(session.offered.value)
            session.showBars(false)
            session.showBars(true)
            session.take()
        }
        assertEquals(20, saved.size)
        assertEquals("brought back again and again: it left too early", 9_000L, habits.patience)
    }

    @Test fun `clear forgets everything and stops watching`() = runTest {
        val session = session()
        session.remember(main(28), temporary = true)
        session.observe(300, 0)
        session.clear()
        wait(60_000)
        assertNull(session.returnLocation.value)
    }

    @Test fun `text between places is counted both ways`() {
        assertEquals(1_120, textBetween(ReaderPlace(3, 80), ReaderPlace(5, 200)) { 500 })
        assertEquals(-1_120, textBetween(ReaderPlace(5, 200), ReaderPlace(3, 80)) { 500 })
        assertEquals(40, textBetween(ReaderPlace(3, 80), ReaderPlace(3, 120)) { 500 })
        assertEquals(Int.MAX_VALUE, textBetween(ReaderPlace(3), ReaderPlace(5_000)) { 500 })
    }
}
