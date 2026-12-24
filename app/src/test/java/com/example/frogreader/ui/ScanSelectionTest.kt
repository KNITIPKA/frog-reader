package com.example.frogreader.ui

import com.example.frogreader.testfixtures.testWorkspace
import android.net.Uri
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.DuplicateMatch
import com.example.frogreader.data.DuplicateOf
import com.example.frogreader.data.ImportShelfDestination
import com.example.frogreader.data.StagedImport
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.BookMetadata
import com.example.frogreader.ui.library.ScanFolderState
import com.example.frogreader.ui.library.ScanRow
import com.example.frogreader.ui.library.ScanRowState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.mock
import java.io.File

/**
 * "Select all" on the folder-scan screen.
 *
 * It used to skip books already in the library, which cost twice over: it
 * quietly did less than it said, and since the header checkbox could then never
 * reach a fully ticked state it never flipped to checked — so it could not
 * untick either, and the control was simply stuck.
 */
class ScanSelectionTest {

    @get:Rule
    val temporary = TemporaryFolder()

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
    fun `select all ticks books already in the library too`() {
        val scan = state()
        scan.rows += listOf(
            row(title = "New one"),
            row(title = "Already have", state = ScanRowState.IN_LIBRARY, match = DuplicateMatch.SAME_FILE),
        )

        scan.setAllSelected(true)

        assertEquals(2, scan.selectedCount)
        assertTrue(scan.rows.all { it.selected })
    }

    @Test
    fun `select all can be undone`() {
        val scan = state()
        scan.rows += listOf(row(), row(state = ScanRowState.IN_LIBRARY, match = DuplicateMatch.SAME_BOOK))

        scan.setAllSelected(true)
        assertEquals(2, scan.selectedCount)

        scan.setAllSelected(false)
        assertEquals(0, scan.selectedCount)
    }

    @Test
    fun `a file that could not be read is never ticked`() {
        val scan = state()
        scan.rows += listOf(row(title = "Fine"), row(title = "Broken", state = ScanRowState.FAILED))

        scan.setAllSelected(true)

        assertEquals(1, scan.selectedCount)
        assertFalse(scan.rows.single { it.title == "Broken" }.selected)
    }

    @Test
    fun `rows the search is hiding are left alone`() {
        val scan = state()
        scan.rows += listOf(row(title = "Dune"), row(title = "Neuromancer"))
        scan.query = "dune"

        scan.setAllSelected(true)

        assertEquals("only what is on screen", 1, scan.selectedCount)
        assertTrue(scan.rows.single { it.title == "Dune" }.selected)
        assertFalse(scan.rows.single { it.title == "Neuromancer" }.selected)
    }

    @Test
    fun `books still being read are selectable before they resolve`() {
        val scan = state()
        scan.rows += listOf(row(state = ScanRowState.PENDING), row(state = ScanRowState.PENDING))

        scan.setAllSelected(true)

        assertEquals(2, scan.selectedCount)
    }

    @Test
    fun `everything selectable ticked is what the header checkbox reads`() {
        val scan = state()
        scan.rows += listOf(
            row(title = "New one"),
            row(title = "Already have", state = ScanRowState.IN_LIBRARY, match = DuplicateMatch.SAME_FILE),
            row(title = "Broken", state = ScanRowState.FAILED),
        )

        scan.setAllSelected(true)

        // The screen's own rule for the header tick. It has to be reachable,
        // or the checkbox never shows as checked and cannot be used to undo.
        val allTicked = scan.visibleRows.all { !it.selectable || it.selected }
        assertTrue(allTicked)
    }

    @Test
    fun `closing a scan during a conflict discards the staged file and stops the batch`() = runTest {
        val stagedFile = temporary.newFile("duplicate.epub")
        val duplicate = row(state = ScanRowState.IN_LIBRARY, match = DuplicateMatch.SAME_BOOK)
        val staged = StagedImport(
            file = stagedFile,
            metadata = BookMetadata(duplicate.title, author = null, coverBytes = null),
            format = duplicate.format,
            title = duplicate.title,
            author = null,
            contentHash = "new-version",
            sizeBytes = 0L,
            coverBytes = null,
            duplicateOf = DuplicateOf(
                Book(id = "known", title = duplicate.title, format = duplicate.format, addedAtMillis = 0L),
                DuplicateMatch.SAME_BOOK,
            ),
        )
        val discarded = CompletableDeferred<Unit>()
        val repository = object : BookRepository(filesRootOverride = testWorkspace("test_files")) {
            override suspend fun stageImport(uri: Uri) = staged

            override suspend fun discardImport(staged: StagedImport) {
                super.discardImport(staged)
                discarded.complete(Unit)
            }
        }
        val scan = ScanFolderState(repository, this, temporary.root)
        try {
            assertNull(scan.shelfDestination)
            scan.chooseShelf(ImportShelfDestination.New("Batch"))
            scan.rows += duplicate.copy(selected = true)
            val finished = CompletableDeferred<Unit>()
            scan.addSelected { _, _ -> finished.complete(Unit) }
            scan.conflicts.current.first { it != null }

            scan.dispose()
            discarded.await()

            assertFalse(stagedFile.exists())
            assertFalse(finished.isCompleted)
        } finally {
            scan.dispose()
        }
    }
}
