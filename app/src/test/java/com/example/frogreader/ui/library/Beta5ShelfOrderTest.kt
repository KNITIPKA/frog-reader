package com.example.frogreader.ui.library

import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.ShelfSortMode
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class Beta5ShelfOrderTest {
    @Test fun seriesCaptionKeepsFractionalVolumesAndOmitsMissingData() {
        val book = Book("a", "a", format = BookFormat.EPUB, addedAtMillis = 0, series = " Dune ")
        assertEquals("Dune", book.folderSeriesLabel())
        assertEquals("#2 · Dune", book.copy(seriesNumber = 2f).folderSeriesLabel())
        assertEquals("#2.5 · Dune", book.copy(seriesNumber = 2.5f).folderSeriesLabel())
        assertEquals(null, book.copy(series = " ").folderSeriesLabel())
    }

    @Test fun numericVolumeOrderThenUnnumberedThenStandalone() {
        fun volume(id: String, n: Float?, series: String? = "Dune") =
            Book(id, id, format = BookFormat.EPUB, addedAtMillis = 0, series = series, seriesNumber = n)
        val input = listOf(volume("c", 10f), volume("a", null), volume("z", 1f, " dune "),
            volume("b", 2f), volume("s", null, null), volume("t", 1f, "Earthsea"))
        assertEquals(listOf("z","b","c","a","t","s"), sortShelfBooks(input, ShelfSortMode.SERIES, Locale.ROOT).map { it.id })
    }
}
