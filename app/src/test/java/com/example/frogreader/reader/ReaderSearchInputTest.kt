package com.example.frogreader.reader

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.example.frogreader.ui.reader.selectEntireSearchQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderSearchInputTest {
    @Test
    fun `reopening retains the exact query and selects every character`() {
        val query = " слово 📖 "
        val editing = TextFieldValue(query, selection = TextRange(query.length), composition = TextRange(1, 6))

        val reopened = editing.selectEntireSearchQuery()

        assertEquals(query, reopened.text)
        assertEquals(TextRange(0, query.length), reopened.selection)
        assertNull(reopened.composition)
    }

    @Test
    fun `reopening after clearing retains an empty editable field`() {
        val reopened = TextFieldValue().selectEntireSearchQuery()

        assertEquals("", reopened.text)
        assertEquals(TextRange.Zero, reopened.selection)
    }
}
