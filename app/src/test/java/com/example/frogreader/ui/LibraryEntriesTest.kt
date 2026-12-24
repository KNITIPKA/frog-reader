package com.example.frogreader.ui

import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.Shelf
import com.example.frogreader.data.model.ShelfSortMode
import com.example.frogreader.data.model.sortTs
import com.example.frogreader.ui.library.LibraryEntry
import com.example.frogreader.ui.library.buildEntries
import com.example.frogreader.ui.library.heroDismissKey
import com.example.frogreader.ui.library.promoteDismissedHeroFirst
import com.example.frogreader.ui.library.sortShelfBooks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** The grid stream: shelves take their target's slot, and no book ever vanishes. */
class LibraryEntriesTest {

    private fun book(id: String, addedAt: Long) = Book(
        id = id,
        title = "Title $id",
        format = BookFormat.EPUB,
        fileName = "$id.epub",
        addedAtMillis = addedAt,
    )

    private fun sorted(books: List<Book>) = books.sortedByDescending { it.sortTs }

    @Test
    fun testShelfBookSortModes() {
        val alpha = book("alpha", 10).copy(title = "alpha", author = "Zane", lastOpenedAtMillis = 100)
        val sameTitle = book("same", 20).copy(title = "Alpha", author = "Zane", lastOpenedAtMillis = 100)
        val beta = book("beta", 30).copy(title = "Beta", author = "   ")
        val cyrillic = listOf(
            book("ya", 50).copy(title = "Яблуко"),
            book("a", 40).copy(title = "Абетка", author = ""),
        )
        val books = listOf(beta, sameTitle, alpha) + cyrillic

        fun ordered(mode: ShelfSortMode) = sortShelfBooks(books, mode, Locale.ENGLISH).map { it.id }

        assertEquals(listOf("same", "alpha", "beta", "ya", "a"), ordered(ShelfSortMode.LAST_READ))
        assertEquals(listOf("ya", "a", "beta", "same", "alpha"), ordered(ShelfSortMode.DATE_ADDED))
        assertEquals(listOf("same", "alpha", "beta", "a", "ya"), ordered(ShelfSortMode.TITLE))
        assertEquals(listOf("beta", "same", "alpha", "a", "ya"), ordered(ShelfSortMode.AUTHOR))
    }

    @Test
    fun testBooksOnlyKeepRepositoryOrder() {
        val books = sorted(listOf(book("a", 100), book("b", 300), book("c", 200)))

        val entries = buildEntries(books, emptyList())

        assertEquals(listOf("b:b", "b:c", "b:a"), entries.map { it.id })
    }

    @Test
    fun testShelfSitsWhereItsTargetBookWas() {
        val target = book("target", 200)
        val dragged = book("dragged", 400)
        val other = book("other", 300)
        val books = sorted(listOf(target, dragged, other))
        // sortKey seeded from the target, exactly as createShelf does.
        val shelf = Shelf(
            id = "s1",
            bookIds = listOf("target", "dragged"),
            createdAtMillis = 9_999,
            sortKey = target.sortTs,
        )

        val entries = buildEntries(books, listOf(shelf))

        // Was: dragged(400), other(300), target(200). Now the shelf holds
        // target's slot and both members left the top level.
        assertEquals(listOf("b:other", "s:s1"), entries.map { it.id })
        val shelfEntry = entries.last() as LibraryEntry.ShelfEntry
        assertEquals(listOf("target", "dragged"), shelfEntry.books.map { it.id })
    }

    @Test
    fun testAMemberThatResolvesToNothingIsDroppedNotFaked() {
        val books = sorted(listOf(book("a", 100), book("b", 200)))
        // Only "a" resolves; "ghost" must not become a blank tile in the folder.
        val shelf = Shelf(id = "s1", bookIds = listOf("a", "ghost"), createdAtMillis = 50)

        val entries = buildEntries(books, listOf(shelf))

        assertEquals(listOf("b:b", "s:s1"), entries.map { it.id })
        assertEquals(listOf("a"), (entries.last() as LibraryEntry.ShelfEntry).books.map { it.id })
    }

    /**
     * An empty folder is a real folder — the FAB makes one to fill later — so
     * it takes a slot in the grid instead of quietly disappearing.
     */
    @Test
    fun testAnEmptyShelfStillGetsASlot() {
        val books = sorted(listOf(book("a", 100)))
        val shelf = Shelf(id = "s1", bookIds = emptyList(), createdAtMillis = 500)

        val entries = buildEntries(books, listOf(shelf))

        assertEquals(listOf("s:s1", "b:a"), entries.map { it.id })
        assertTrue((entries.first() as LibraryEntry.ShelfEntry).books.isEmpty())
    }

    @Test
    fun testABookIsNeverClaimedByTwoShelves() {
        val books = sorted(listOf(book("a", 100), book("b", 200), book("c", 300)))
        val first = Shelf(id = "s1", bookIds = listOf("a", "b"), createdAtMillis = 10, sortKey = 100)
        // "a" is already taken, so s2 is left holding "c" and nothing else.
        val second = Shelf(id = "s2", bookIds = listOf("a", "c"), createdAtMillis = 20, sortKey = 300)

        val entries = buildEntries(books, listOf(first, second))

        assertEquals(listOf("s:s2", "s:s1"), entries.map { it.id })
        assertEquals(listOf("c"), (entries.first() as LibraryEntry.ShelfEntry).books.map { it.id })
    }

    @Test
    fun testEveryBookAppearsExactlyOnce() {
        val books = sorted(List(9) { book("b$it", (it + 1) * 100L) })
        val shelf = Shelf(
            id = "s1",
            bookIds = listOf("b0", "b1", "b2"),
            createdAtMillis = 1,
            sortKey = 100,
        )

        val entries = buildEntries(books, listOf(shelf))

        val seen = entries.flatMap { entry ->
            when (entry) {
                is LibraryEntry.BookEntry -> listOf(entry.book.id)
                is LibraryEntry.ShelfEntry -> entry.books.map { it.id }
            }
        }
        assertEquals(9, seen.size)
        assertEquals(9, seen.toSet().size)
        assertTrue(seen.containsAll(books.map { it.id }))
    }

    @Test
    fun testPromoteDismissedHeroMovesBookToFirstSlot() {
        val newestAdded = book("new", 500)
        val lastRead = book("dune", 100).copy(lastOpenedAtMillis = 300)
        val older = book("old", 200)
        val entries = buildEntries(sorted(listOf(newestAdded, lastRead, older)), emptyList())

        // Naturally "new" (addedAt=500) sits ahead of "dune" (lastOpenedAt=300).
        assertEquals(listOf("b:new", "b:dune", "b:old"), entries.map { it.id })

        val promoted = promoteDismissedHeroFirst(entries, dismissedHeroBookId = "dune")
        assertEquals(listOf("b:dune", "b:new", "b:old"), promoted.map { it.id })
    }

    @Test
    fun testPromoteDismissedHeroDoesNotDuplicateShelvedBook() {
        val shelved = book("dune", 100).copy(lastOpenedAtMillis = 300)
        val loose = book("other", 200)
        val shelf = Shelf(id = "s1", bookIds = listOf("dune"), createdAtMillis = 50, sortKey = 300)
        val entries = buildEntries(sorted(listOf(shelved, loose)), listOf(shelf))

        val promoted = promoteDismissedHeroFirst(entries, dismissedHeroBookId = "dune")
        assertEquals(listOf("s:s1", "b:other"), promoted.map { it.id })
    }

    @Test
    fun testHeroDismissKeyChangesWhenBookIsReopened() {
        val initial = book("dune", 100).copy(lastOpenedAtMillis = 300)
        val reopened = initial.copy(lastOpenedAtMillis = 900)
        val other = book("piranesi", 100).copy(lastOpenedAtMillis = 300)

        assertNotEquals(heroDismissKey(initial), heroDismissKey(reopened))
        assertNotEquals(heroDismissKey(initial), heroDismissKey(other))
    }
}
