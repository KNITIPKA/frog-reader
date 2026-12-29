package com.example.frogreader.ui.library

import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.Shelf
import org.junit.Assert.assertEquals
import org.junit.Test

/** The cover of a new book flies to its place before the library has it, so both must agree on that place. */
class NewBookSlotTest {
    private fun book(title: String) = LibraryEntry.BookEntry(Book(id = title, title = title, author = null, format = BookFormat.EPUB, addedAtMillis = 0))

    private val entries = listOf(book("Moby Dick"), LibraryEntry.ShelfEntry(Shelf(id = "s", name = "Random", createdAtMillis = 0), emptyList()), book("Dracula"))

    @Test
    fun `the latest book comes first, after the one put away from the dock`() {
        assertEquals(0, newBookIndex(entries, 0, "Ubik", lastReadDismissed = false))
        assertEquals(1, newBookIndex(entries, 0, "Ubik", lastReadDismissed = true))
    }

    @Test
    fun `by title it gets the place sorting gives it`() {
        val sorted = entries.sortedBy { it.sortTitle }
        for (title in listOf("Annihilation", "emma", "Dracula", "Neuromancer", "Ubik")) {
            val new = book(title).copy(book = book(title).book.copy(id = "new"))
            val after = (listOf(new) + entries).sortedBy { it.sortTitle }
            assertEquals(title, after.indexOf(new), newBookIndex(sorted, 1, title, lastReadDismissed = false))
        }
    }

    @Test
    fun `by progress it stands first among the unread`() {
        val new = book("Ubik")
        val after = (listOf(new) + entries).sortedByDescending { it.sortProgress }
        assertEquals(after.indexOf(new), newBookIndex(entries.sortedByDescending { it.sortProgress }, 2, "Ubik", lastReadDismissed = false))
    }
}
