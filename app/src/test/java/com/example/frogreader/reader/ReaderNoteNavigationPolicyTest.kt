package com.example.frogreader.reader

import com.example.frogreader.ui.reader.noteInitialLazyIndex
import com.example.frogreader.ui.reader.shouldReturnToPreviousNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderNoteNavigationPolicyTest {

    @Test
    fun `saved note position stays inside the note`() {
        assertEquals(0, noteInitialLazyIndex(savedIndex = 0, elementCount = 1))
        assertEquals(3, noteInitialLazyIndex(savedIndex = 3, elementCount = 4))
        assertEquals(0, noteInitialLazyIndex(savedIndex = -7, elementCount = 3))
        assertEquals(2, noteInitialLazyIndex(savedIndex = 20, elementCount = 3))
        assertEquals(0, noteInitialLazyIndex(savedIndex = 4, elementCount = 0))
    }

    @Test
    fun `system Back returns only from a contextual note with live history`() {
        assertTrue(
            shouldReturnToPreviousNote(
                contextualReturn = true,
                navigationBackAvailable = true,
            ),
        )
        assertFalse(
            shouldReturnToPreviousNote(
                contextualReturn = false,
                navigationBackAvailable = true,
            ),
        )
        assertFalse(
            shouldReturnToPreviousNote(
                contextualReturn = true,
                navigationBackAvailable = false,
            ),
        )
    }
}
