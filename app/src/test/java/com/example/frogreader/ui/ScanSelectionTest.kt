package com.example.frogreader.ui

import com.example.frogreader.testfixtures.testWorkspace
import android.net.Uri
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.DuplicateMatch
import com.example.frogreader.data.InspectedFile
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.ui.library.ScanFolderState
import com.example.frogreader.ui.library.ScanRow
import com.example.frogreader.ui.library.ScanRowState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock

/**
 * "Select all" on the folder-scan screen.
 *
 * It is about new books: the ones the library has lie folded away below and are
 * ticked one by one. The button counts the same rows it ticks, so it always
 * turns into Clear and can take them back.
 */
class ScanSelectionTest {

    private fun state() = ScanFolderState(
        repository = BookRepository(filesRootOverride = testWorkspace("test_files")),
        scope = CoroutineScope(Dispatchers.Unconfined),
        cacheDir = testWorkspace("scan_selection_test"),
    )

    private var nextId = 0

    private fun row(
        title: String = "Book",
        state: ScanRowState = ScanRowState.READY,
        match: DuplicateMatch? = null,
    ) = ScanRow(
        id = "row-${nextId++}",
        uri = mock(Uri::class.java),
        name = "$title.epub",
        format = BookFormat.EPUB,
        sizeBytes = 1024L,
        lastModifiedMillis = 0L,
        title = title,
        state = state,
        match = match,
    )

    @Test
    fun `select all ticks only what the library does not have`() {
        val scan = state()
        scan.append(listOf(
            row(title = "New one"),
            row(title = "Already have", state = ScanRowState.IN_LIBRARY, match = DuplicateMatch.SAME_FILE),
        ))

        scan.setAllSelected(true)

        assertEquals(listOf("New one"), scan.rows.filter { it.selected }.map { it.title })
        assertTrue("the button turns into Clear", scan.allNewSelected)
    }

    @Test
    fun `a familiar book can still be ticked by hand`() {
        val scan = state()
        scan.append(listOf(row(), row(state = ScanRowState.IN_LIBRARY, match = DuplicateMatch.SAME_BOOK)))

        scan.toggleSelected(scan.knownRows.single().id)

        assertEquals(1, scan.selectedCount)
    }

    @Test
    fun `select all can be undone`() {
        val scan = state()
        scan.append(listOf(row(), row()))

        scan.setAllSelected(true)
        assertEquals(2, scan.selectedCount)

        scan.setAllSelected(false)
        assertEquals(0, scan.selectedCount)
    }

    @Test
    fun `familiar books lie below the new ones`() {
        val scan = state()
        scan.append(listOf(
            row(title = "Already have", state = ScanRowState.IN_LIBRARY, match = DuplicateMatch.SAME_FILE),
            row(title = "New one"),
        ))

        assertEquals(listOf("New one"), scan.newRows.map { it.title })
        assertEquals(listOf("Already have"), scan.knownRows.map { it.title })
    }

    @Test
    fun `the same document listed twice makes one row`() {
        val scan = state()
        val one = row()
        scan.append(listOf(one, one))
        scan.append(listOf(one))

        assertEquals(1, scan.rows.size)
    }

    @Test
    fun `a file that could not be read is never ticked`() {
        val scan = state()
        scan.append(listOf(row(title = "Fine"), row(title = "Broken", state = ScanRowState.FAILED)))

        scan.setAllSelected(true)

        assertEquals(1, scan.selectedCount)
        assertFalse(scan.rows.single { it.title == "Broken" }.selected)
    }

    @Test
    fun `rows the search is hiding are left alone`() {
        val scan = state()
        scan.append(listOf(row(title = "Dune"), row(title = "Neuromancer")))
        scan.query = "dune"

        scan.setAllSelected(true)

        assertEquals("only what is on screen", 1, scan.selectedCount)
        assertTrue(scan.rows.single { it.title == "Dune" }.selected)
        assertFalse(scan.rows.single { it.title == "Neuromancer" }.selected)
    }

    @Test
    fun `books still being read are selectable before they resolve`() {
        // Pending rows are read at once on another thread. Hold the answer back, or they resolve during the test.
        val repository = object : BookRepository(filesRootOverride = testWorkspace("test_files")) {
            override suspend fun inspectFile(uri: Uri): InspectedFile = awaitCancellation()
        }
        val scan = ScanFolderState(repository, CoroutineScope(Dispatchers.Unconfined), testWorkspace("scan_selection_test"))
        try {
            scan.append(listOf(row(state = ScanRowState.PENDING), row(state = ScanRowState.PENDING)))

            scan.setAllSelected(true)

            assertEquals(2, scan.selectedCount)
        } finally {
            scan.dispose()
        }
    }

    @Test
    fun `what was ticked in bulk before it was read is added only if it is new`() = runTest {
        val answer = CompletableDeferred<InspectedFile>()
        val repository = object : BookRepository(filesRootOverride = testWorkspace("test_files")) {
            override suspend fun inspectFile(uri: Uri): InspectedFile = answer.await()
        }
        val scan = ScanFolderState(repository, CoroutineScope(Dispatchers.Unconfined), testWorkspace("scan_selection_test"))
        try {
            scan.append(listOf(row(title = "Bulk", state = ScanRowState.PENDING), row(title = "By hand", state = ScanRowState.PENDING)))
            scan.toggleSelected(scan.rows[1].id)
            scan.setAllSelected(true)

            assertEquals(listOf(true, false), scan.chosen().map { it.onlyIfNew })
        } finally {
            scan.dispose()
        }
    }
}
