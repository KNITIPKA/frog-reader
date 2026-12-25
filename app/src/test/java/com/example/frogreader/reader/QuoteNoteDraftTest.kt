package com.example.frogreader.reader

import androidx.compose.runtime.saveable.SaverScope
import com.example.frogreader.data.model.PdfTextBounds
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.reader.QuoteNoteDraft
import com.example.frogreader.ui.reader.selection.BookAnchor
import com.example.frogreader.ui.reader.selection.BookSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuoteNoteDraftTest {
    private val bundleValues = object : SaverScope {
        override fun canBeSaved(value: Any) = value is String || value is Int || value is Float
    }

    @Test fun `new note restores selected pages typed text and stable retry identity`() {
        val draft = QuoteNoteDraft(
            text = "A passage spanning\ntwo PDF pages.",
            bounds = listOf(
                PdfTextBounds(75, 20.5f, 600.25f, 310f, 615.75f),
                PdfTextBounds(76, 20.5f, 30.25f, 170f, 45.75f),
            ),
            note = "Проверить перевод\nKeep this for the introduction.",
            saveId = "stable-in-flight-note", color = QuoteColor.VIOLET,
        )
        assertEquals(draft, restore(draft))
    }

    @Test fun `editing a note restores its existing quote identity`() {
        val draft = QuoteNoteDraft(
            text = "Selected text", bounds = listOf(PdfTextBounds(4, 1f, 2f, 3f, 4f)),
            quoteId = "existing-note", note = "Edited thought", saveId = "edit-session",
        )
        assertEquals(draft, restore(draft))
    }

    @Test fun `a note on the words of a book restores their exact place`() {
        val draft = QuoteNoteDraft("Verse", note = "Mine", chapterIndex = 7, range = BookSelection.of(BookAnchor(40, 3), BookAnchor(42, 0)))
        assertEquals(draft, restore(draft))
        val removable = QuoteNoteDraft.of(Quote("q", "Verse", 7, 0L, note = "Mine"))
        assertEquals(removable, restore(removable))
        assertEquals(true, removable.hadNote)
    }

    @Test fun `a note on a saved highlight joins it and keeps its color`() {
        val quote = Quote("violet", "Selected text", -1, 0L, color = QuoteColor.VIOLET, pdfSelection = listOf(PdfTextBounds(4, 1f, 2f, 3f, 4f)))
        val draft = QuoteNoteDraft.of(quote)
        assertEquals("violet", draft.quoteId)
        assertEquals(QuoteColor.VIOLET, draft.color)
        assertEquals("", draft.note)
        assertEquals("Already here", QuoteNoteDraft.of(quote.copy(note = "Already here")).note)
    }

    @Test fun `no open note contributes no saved draft`() {
        val saved = with(QuoteNoteDraft.Saver) { bundleValues.save(null) }
        assertNull(saved)
    }

    private fun restore(draft: QuoteNoteDraft): QuoteNoteDraft? {
        val saved = with(QuoteNoteDraft.Saver) { bundleValues.save(draft) }
            ?: error("A nonempty note draft must be saveable")
        return QuoteNoteDraft.Saver.restore(saved)
    }
}
