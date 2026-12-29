package com.example.frogreader.screens

import org.robolectric.RuntimeEnvironment
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.Bookmark
import com.example.frogreader.data.model.DocumentLocation
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.reader.QuoteNoteDraft
import com.example.frogreader.ui.reader.QuoteNoteEditor
import com.example.frogreader.ui.reader.QuoteNoteViewer
import com.example.frogreader.ui.reader.ReaderSettingsDrawerPreview
import com.example.frogreader.ui.reader.pdf.PdfPanelTab
import com.example.frogreader.ui.reader.pdf.PdfSavedPanel
import com.example.frogreader.ui.reader.readerColors
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.ui.theme.MaterialTypography

private const val Day = 86_400_000L
private const val Start = 1_798_000_000_000L

private fun saved(id: String, text: String, chapter: Int, color: QuoteColor = QuoteColor.DEFAULT, note: String? = null, item: Int = chapter * 10) =
    Quote(id, text, chapter, Start - chapter * Day, startItem = item, startChar = 0, endItem = item, endChar = text.length, color = color, note = note)

private val Verse = saved("verse", listOf("“You are old, Father William,” the young man said,", "“And your hair has become very white;",
    "And yet you incessantly stand on your head—", "Do you think, at your age, it is right?”").joinToString("\n\n"), 4, QuoteColor.AMBER)
private val Noted = saved("noted", "It’s no use going back to yesterday, because I was a different person then.", 9, QuoteColor.ROSE,
    "This is what I liked: she changes several times a day and is not ashamed of it.")
private val Long = saved("long", "Alice was beginning to get very tired of sitting by her sister on the bank, and of having nothing to do. ".repeat(7).trim(), 0, QuoteColor.BLUE)
private val Lost = saved("lost", "Curiouser and curiouser!", 1, QuoteColor.VIOLET, item = -1)
private val One = saved("one", "We’re all mad here. I’m mad. You’re mad.", 5)
private val All = listOf(One, Noted, Long, Verse, Lost)

/** The Quotes tab of an open book inside its real panel, the note windows and the PDF list that share its cards. */
internal fun AppDriver.bookQuotes(theme: AppTheme) {
    fun tab(name: String, quotes: List<Quote>, fontScale: Float = 1f, direction: LayoutDirection = LayoutDirection.Ltr, full: Boolean = true) {
        // Keyed, or the panel would keep the quotes it was first shown with.
        show { key(name) { Reading(theme, fontScale, direction) { ReaderSettingsDrawerPreview(theme, full = full, contents = true, quotes = quotes) } } }
        click("Quotes")
        shot("52_book_quotes_$name")
    }
    tab("one", listOf(One))
    tab("empty", emptyList())
    tab("verse", listOf(Verse, Noted))
    tab("half", All, full = false)
    tab("one_color", listOf(One, One.copy(id = "two", createdAtMillis = Start)))
    tab("large", All, fontScale = 1.6f)
    tab("rtl", listOf(saved("arabic", "لا فائدة من العودة إلى الأمس، لأنني كنت شخصًا مختلفًا حينها.", 2, QuoteColor.VIOLET, "أعجبتني هذه الجملة"), Verse),
        direction = LayoutDirection.Rtl)
    tab("all", All)
    scroll(700f)
    shot("52_book_quotes_all_middle")
    scroll(5_000f)
    shot("52_book_quotes_all_end")
    scroll(-9_000f)
    click("Order: In book order")
    shot("52_book_quotes_order")
    click("Newest first")
    click("Quote in blue")
    shot("52_book_quotes_filtered")
    click("Show more")
    shot("52_book_quotes_unfolded")
    click("More actions")
    shot("52_book_quotes_more")
    // The last blue quote turns green: the filter has nothing to show and lets go.
    click("Quote in green", index = 1)
    shot("52_book_quotes_recolored")
    click("Remove quote")
    shot("52_book_quotes_remove")
    fun note(name: String, draft: QuoteNoteDraft, fontScale: Float = 1f, direction: LayoutDirection = LayoutDirection.Ltr, failed: Boolean = false) {
        // The panel is a window of its own and takes the text size from the system.
        RuntimeEnvironment.setFontScale(fontScale)
        show { key(name) { Reading(theme, direction = direction) {
            ReaderSettingsDrawerPreview(theme, full = true, contents = true, quotes = All)
            QuoteNoteEditor(draft, false, {}, {}, {}, failed)
        } } }
        awaitTypingPanel()
        shot("52_book_note_$name")
        RuntimeEnvironment.setFontScale(1f)
    }
    val new = QuoteNoteDraft("New words")
    note("saved_quote", QuoteNoteDraft.of(One))
    note("existing", QuoteNoteDraft.of(Noted))
    note("new", new)
    note("long", new.copy(note = Long.text))
    note("error", QuoteNoteDraft.of(Noted), failed = true)
    note("large", new.copy(note = "Reads well aloud"), fontScale = 1.6f)
    note("rtl", new.copy(note = "أعجبتني هذه الجملة"), direction = LayoutDirection.Rtl)
    val usual = RuntimeEnvironment.getQualifiers()
    RuntimeEnvironment.setQualifiers("+w320dp-h640dp")
    restart()
    note("narrow", new)
    note("narrow_large", new.copy(note = "Reads well aloud"), fontScale = 1.6f)
    RuntimeEnvironment.setQualifiers(usual)
    restart()
    show { key("viewer") { Reading(theme) {
        ReaderSettingsDrawerPreview(theme, full = true, contents = true, quotes = All)
        QuoteNoteViewer(Noted, {}, {})
    } } }
    shot("52_book_note_viewer")
    val pdf = Book("pdf", "Paper", format = BookFormat.PDF, addedAtMillis = 0, fileName = "a.pdf", quotes = All.mapIndexed { page, quote ->
        quote.copy(chapterIndex = -1, startItem = -1, documentLocation = DocumentLocation.Pdf(page, 0f, 0f, 1f)) },
        bookmarks = listOf(0, 4, 17).map { Bookmark("b$it", -1, -1, "", 1, documentLocation = DocumentLocation.Pdf(it, 0f, 0f, 1f)) })
    for ((name, tab) in listOf("highlights" to PdfPanelTab.HIGHLIGHTS, "notes" to PdfPanelTab.NOTES, "bookmarks" to PdfPanelTab.BOOKMARKS)) {
        show {
            key(name) { Reading(theme) {
                val colors = readerColors(theme, MaterialTheme.colorScheme)
                Surface(Modifier.fillMaxSize(), color = colors.chrome, contentColor = colors.onChrome) {
                    Box(Modifier.padding(top = 40.dp)) { PdfSavedPanel(pdf, 20, 0, colors, {}, {}, {}, {}, {}, initialTab = tab) }
                }
            } }
        }
        shot("52_pdf_saved_$name")
    }
    restart()
}

@Composable
private fun Reading(theme: AppTheme, fontScale: Float = 1f, direction: LayoutDirection = LayoutDirection.Ltr, content: @Composable () -> Unit) =
    FrogReaderTheme(theme) {
        MaterialExpressiveTheme(typography = MaterialTypography) {
            CompositionLocalProvider(LocalLayoutDirection provides direction,
                LocalDensity provides Density(LocalDensity.current.density, fontScale), content = content)
        }
    }
