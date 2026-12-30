package com.example.frogreader.ui.reader

import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WarmupMarksTest {
    @get:Rule val temporary = TemporaryFolder()
    private val folder by lazy { File(temporary.root, "warmup/18") }

    /** The process ends inside the work, so nothing after it runs. */
    private fun fallWhilePreparing(bookId: String) {
        val mark = runBlocking {
            var found: File? = null
            WarmupMarks(folder).guard(bookId) { found = folder.listFiles()!!.single(); found!!.copyTo(File(temporary.root, "kept"), true) }
            found
        }
        if (mark != null) File(temporary.root, "kept").copyTo(mark)
    }

    private fun prepares(bookId: String): Boolean {
        var ran = false
        runBlocking { WarmupMarks(folder).guard(bookId) { ran = true } }
        return ran
    }

    @Test fun `a book that ended the app twice is no longer prepared, others are`() {
        fallWhilePreparing("bad/book")
        assertTrue(runBlocking { WarmupMarks(folder).allows("bad/book") })
        fallWhilePreparing("bad/book")
        assertFalse(prepares("bad/book"))
        assertFalse(runBlocking { WarmupMarks(folder).allows("bad/book") })
        assertTrue(prepares("good"))
    }

    @Test fun `one fall is forgotten once the book is prepared`() {
        fallWhilePreparing("book")
        assertTrue(prepares("book"))
        assertEquals(0, folder.listFiles()!!.size)
    }

    @Test fun `running out of memory or stack does not leave the work, a stop does`() = runBlocking {
        WarmupMarks(folder).guard("a") { throw OutOfMemoryError() }
        WarmupMarks(folder).guard("a") { throw StackOverflowError() }
        assertTrue(prepares("a"))
        val stopped = runCatching { WarmupMarks(folder).guard("a") { throw CancellationException() } }
        assertTrue(stopped.exceptionOrNull() is CancellationException)
        assertEquals(0, folder.listFiles()!!.size)
    }

    @Test fun `the next version of the app tries again`() {
        repeat(2) { fallWhilePreparing("book") }
        assertFalse(prepares("book"))
        val next = File(temporary.root, "warmup/19")
        var ran = false
        runBlocking { WarmupMarks(next).guard("book") { ran = true } }
        assertTrue(ran)
        assertFalse(folder.exists())
    }

    @Test fun `opening the book clears its name, and one process counts once`() = runBlocking {
        repeat(2) { fallWhilePreparing("book") }
        WarmupMarks(folder).forgive("book")
        assertTrue(prepares("book"))
        val marks = WarmupMarks(folder)
        marks.guard("book") {
            marks.guard("book") {}
            marks.forgive("book")
            assertEquals("1", folder.listFiles()!!.single().readText())
        }
        assertEquals(0, folder.listFiles()!!.size)
    }
}
