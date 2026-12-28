package com.example.frogreader.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.FOOTNOTE_TAG
import com.example.frogreader.data.model.LINK_TAG
import com.example.frogreader.data.model.NoteDocument
import com.example.frogreader.data.model.ReadingProgress
import com.example.frogreader.data.model.withFootnoteRefStyle
import com.example.frogreader.ui.reader.FootnoteHandler
import com.example.frogreader.ui.reader.FootnoteSheet
import com.example.frogreader.ui.reader.ReaderReturnLocation
import com.example.frogreader.ui.reader.RenderPart
import com.example.frogreader.ui.reader.VisibleNote
import com.example.frogreader.ui.reader.readerColors
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.ui.theme.MaterialTypography
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking

private fun paragraph(text: String) = ContentElement.Paragraph(AnnotatedString(text))

private fun referring(before: String, mark: String, key: String, after: String, tag: String = FOOTNOTE_TAG) = ContentElement.Paragraph(
    buildAnnotatedString {
        append(before)
        pushStringAnnotation(tag, key)
        append(mark)
        pop()
        append(after)
    }.withFootnoteRefStyle(),
)

private const val Filler = "The wind had got up before dawn and the harbour was full of small sounds: a halyard tapping, water under the boards, " +
    "somebody’s kettle. She counted the boats twice and both times one was missing."

private val Notes = mapOf(
    // The way FB2 books and their EPUB conversions write a note: the number is a title of its own.
    "titled" to NoteDocument(listOf(
        ContentElement.Heading("3", 4),
        paragraph("A halyard is the rope that raises a sail. In a small harbour it is the first thing one hears in the morning."),
    )),
    "nested" to NoteDocument(listOf(
        referring("[4] The register of 1911 counts eleven boats", "[5]", "deep", ", the parish book only ten."),
        referring("The difference has never been explained.", " ↩", "page", "", LINK_TAG),
    )),
    "deep" to NoteDocument(listOf(paragraph("[5] Kept in the town archive until the flood of 1953. " + Filler))),
    "plain" to NoteDocument(listOf(paragraph("Translated from the first edition; later ones leave the sentence out."))),
    "long" to NoteDocument(listOf(paragraph("12")) + List(14) { paragraph("${it + 1}st remark. $Filler") }),
    "arabic" to NoteDocument(listOf(paragraph("[7] الميناء الصغير المذكور هنا هو ميناء خيالي، لكن أوصافه مأخوذة من مدينة حقيقية على الساحل."))),
)

/** The card of a footnote: its look, a note inside a note, a long note, and how all of it moves. */
internal fun AppDriver.footnotes(theme: AppTheme) {
    var visible by mutableStateOf<VisibleNote?>(null)
    var nested by mutableStateOf(false)
    var direction by mutableStateOf(LayoutDirection.Ltr)
    var fontSize by mutableStateOf(19f)
    fun note(key: String, inside: Boolean = false) =
        VisibleNote(key, Notes.getValue(key), underlay = ReaderReturnLocation.Main(0), contextualReturn = inside)
    val handler = FootnoteHandler(notes = Notes, onNote = { _, _ -> }, linkTargets = mapOf("nested" to 1, "deep" to 2, "page" to 0),
        onNavigate = { visible = null })
    show {
        FrogReaderTheme(theme) {
            MaterialExpressiveTheme(typography = MaterialTypography, motionScheme = MotionScheme.expressive()) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Page(theme, fontSize, handler)
                    FootnoteSheet(
                        note = visible, settings = ReaderSettings(), appSettings = AppSettings(theme = theme), fontSize = fontSize,
                        colors = readerColors(theme, MaterialTheme.colorScheme), bookFonts = emptyMap(), language = "en", footnotes = handler,
                        returnsToPreviousNote = nested,
                        onReturn = { nested = false; visible = note("nested") },
                        onDismiss = { visible = null; nested = false },
                    )
                }
            }
        }
    }
    shot("56_footnote_page")
    visible = note("titled")
    film("56_a_open", 10, 32)
    settle()
    shot("56_footnote_titled")
    click("Close", settleMillis = 0)
    film("56_b_close", 8, 32)
    settle()
    visible = note("nested")
    settle()
    shot("56_footnote_nested")
    nested = true
    visible = note("deep", inside = true)
    film("56_c_deeper", 10, 32)
    settle()
    shot("56_footnote_deep")
    click("Back to the previous note", settleMillis = 0)
    film("56_d_back", 10, 32)
    settle()
    click("Show in the book", settleMillis = 0)
    film("56_e_to_book", 8, 32)
    settle()
    visible = note("long")
    settle()
    shot("56_footnote_long")
    scroll(700f)
    shot("56_footnote_long_middle")
    scroll(20_000f)
    shot("56_footnote_long_end")
    visible = null
    settle()
    visible = note("plain")
    settle()
    shot("56_footnote_plain")
    visible = null
    settle()
    fontSize = 32f
    visible = note("nested")
    settle()
    shot("56_footnote_large")
    visible = null
    settle()
    fontSize = 19f
    direction = LayoutDirection.Rtl
    visible = note("arabic")
    settle()
    shot("56_footnote_rtl")
    restart()
}

@Composable
private fun Page(theme: AppTheme, fontSize: Float, handler: FootnoteHandler) {
    val colors = readerColors(theme, MaterialTheme.colorScheme)
    Column(Modifier.fillMaxSize().background(colors.background).padding(top = 60.dp)) {
        listOf(
            referring("$Filler Nobody spoke of it", "[3]", "titled", " until the evening."),
            referring("“Eleven,” said the old man", "[4]", "nested", ", “there were always eleven.” And he went back to his nets."),
            paragraph(Filler),
        ).forEachIndexed { index, element ->
            RenderPart(element, null, true, null, ReaderSettings(), AppSettings(theme = theme), fontSize, colors, 371.dp,
                language = "en", footnotes = handler, itemIndex = index)
        }
    }
}

/**
 * The whole way in a real book: the notes stand at its end without any note markup, as FB2 converters leave them.
 * The pages come from the cache before the texts of the notes, and the tap has to wait for them.
 */
internal fun AppDriver.footnotesInBook(app: FrogReaderApp) {
    writeConvertedBook(File(app.filesDir, "books/sample-dune.epub"))
    runBlocking { app.bookRepository.saveProgress("dune", ReadingProgress(chapterIndex = 0, elementIndex = 0, fraction = 0f, totalPages = 9)) }
    restart()
    settle(4_000)
    drag(.4f, .885f, .885f, holdMillis = 64, steps = 0)
    settle(3_000)
    shot("57_book_page")
    tapLink("[3]")
    film("57_book_open", 8, 32)
    settle()
    shot("57_book_note")
    click("Close", settleMillis = 0)
    film("57_book_close", 6, 32)
    settle()
    tapLink("[4]")
    settle()
    shot("57_book_note_next")
    // The card gives way to the place of the note.
    click("Show in the book")
    settle(1_500)
    shot("57_book_place")
    restart()
}

private fun writeConvertedBook(file: File) = ZipOutputStream(file.outputStream()).use { zip ->
    fun entry(path: String, text: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(text.encodeToByteArray())
        zip.closeEntry()
    }
    fun page(body: String) = """<html xmlns="http://www.w3.org/1999/xhtml"><head><title/></head><body>$body</body></html>"""
    entry("META-INF/container.xml", """<container><rootfiles><rootfile full-path="OPS/book.opf"/></rootfiles></container>""")
    entry("OPS/book.opf", """<package xmlns="http://www.idpf.org/2007/opf" version="2.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
        <dc:title>Dune</dc:title><dc:language>en</dc:language></metadata><manifest>
        <item id="c1" href="ch1.xhtml" media-type="application/xhtml+xml"/><item id="c2" href="ch2.xhtml" media-type="application/xhtml+xml"/>
        <item id="n" href="ch3.xhtml" media-type="application/xhtml+xml"/>
        </manifest><spine><itemref idref="c1"/><itemref idref="c2"/><itemref idref="n"/></spine></package>""")
    entry("OPS/ch1.xhtml", page("""<h1>The harbour</h1><p>Eleven boats<a href="ch3.xhtml#id40">[3]</a> lay in the harbour, and nobody spoke of it<a href="ch3.xhtml#id41">[4]</a> until the evening. $Filler</p><p>$Filler</p>"""))
    entry("OPS/ch2.xhtml", page("<h1>The evening</h1>" + "<p>$Filler</p>".repeat(30)))
    entry("OPS/ch3.xhtml", page("""<div class="title1"><p>Notes</p></div>
        <span id="id40"><div class="title4"><p>3</p></div><p>The parish book of the same year has only ten.</p><p>The difference was never explained.</p></span>
        <span id="id41"><div class="title4"><p>4</p></div><p>In the first edition: “nobody dared to speak of it”.</p></span>"""))
}
