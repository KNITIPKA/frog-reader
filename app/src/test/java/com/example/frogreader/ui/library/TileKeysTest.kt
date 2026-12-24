package com.example.frogreader.ui.library

import org.junit.Assert.assertEquals
import org.junit.Test

class TileKeysTest {
    private val books = ('a'..'g').map(Char::toString)

    @Test fun addedTilePushesRowEndsToTheNextRow() {
        assertEquals(listOf(3, 6), changedRow(books, listOf("new") + books, 3))
        assertEquals(listOf(6), changedRow(books, books.take(4) + "new" + books.drop(4), 3))
        assertEquals(emptyList<Int>(), changedRow(books, books + "new", 3))
    }

    @Test fun removedTilePullsRowStartsToTheRowAbove() {
        assertEquals(listOf(2, 5), changedRow(books, books.drop(1), 3))
        assertEquals(listOf(5), changedRow(books, books - "e", 3))
        assertEquals(emptyList<Int>(), changedRow(books, books.dropLast(1), 3))
    }

    @Test fun otherChangesKeepEveryTile() {
        assertEquals(emptyList<Int>(), changedRow(books, books.reversed(), 3))
        assertEquals(emptyList<Int>(), changedRow(books, books.drop(2), 3))
        assertEquals(emptyList<Int>(), changedRow(books, listOf("new") + books.reversed(), 3))
        assertEquals(emptyList<Int>(), changedRow(books, listOf("new") + books, 1))
        assertEquals(emptyList<Int>(), changedRow(emptyList(), listOf("new"), 3))
    }
}
