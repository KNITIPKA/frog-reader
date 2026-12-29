package com.example.frogreader.screens

import android.graphics.drawable.Drawable
import android.util.StateSet
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.Bookmark
import com.example.frogreader.data.model.DocumentLocation
import com.example.frogreader.data.model.PdfOutline
import com.example.frogreader.data.model.PdfOutlineEntry
import com.example.frogreader.data.model.PdfToolbarAppearance
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.reader.ReaderColors
import com.example.frogreader.ui.reader.pdf.PdfBarPanel
import com.example.frogreader.ui.reader.pdf.PdfBookHeader
import com.example.frogreader.ui.reader.pdf.PdfBottomBar
import com.example.frogreader.ui.reader.pdf.PdfContentsPanel
import com.example.frogreader.ui.reader.pdf.PdfOutlineState
import com.example.frogreader.ui.reader.pdf.PdfPanelTab
import com.example.frogreader.ui.reader.pdf.PdfReaderSettings
import com.example.frogreader.ui.reader.pdf.PdfSavedPanel
import com.example.frogreader.ui.reader.pdf.PdfScrollThumb
import com.example.frogreader.ui.reader.readerColors
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.ui.theme.MaterialTypography

private val Outline = PdfOutline(listOf(
    PdfOutlineEntry("Contents", 1), PdfOutlineEntry("Unit 1. New beginnings", 3), PdfOutlineEntry("1.1 Vocabulary", 3, 1),
    PdfOutlineEntry("1.2 Grammar: question tags and echo questions in everyday speech", 5, 1), PdfOutlineEntry("Unit 2. It takes all sorts", 17),
    PdfOutlineEntry("2.1 Vocabulary", 17, 1), PdfOutlineEntry("Part 3: Grammar and language in focus", 110), PdfOutlineEntry("3.1 Articles", 112, 1),
    PdfOutlineEntry("3.2 Abstract nouns", 115, 1), PdfOutlineEntry("Nouns with plural forms", 116, 2), PdfOutlineEntry("3.3 Phrasal verbs", 117, 1),
    PdfOutlineEntry("3.4 Particles in phrasal verbs", 118, 1), PdfOutlineEntry("Word lists", 130), PdfOutlineEntry("A section without a page", null),
))

private fun paper(empty: Boolean) = Book(
    "pdf", "Focus 5. Student's Book", format = BookFormat.PDF, addedAtMillis = 0, fileName = "a.pdf",
    quotes = if (empty) emptyList() else listOf(
        Quote("a", "Phrasal verbs are meaning groups made up of a single verb and a particle.", -1, 0, color = QuoteColor.DEFAULT, documentLocation = DocumentLocation.Pdf(117, y = 90f)),
        Quote("b", "Some phrasal verbs can be both transitive and intransitive.", -1, 0, color = QuoteColor.BLUE, documentLocation = DocumentLocation.Pdf(117, y = 300f)),
        Quote("c", "Schooling for exams is very different from developing appetite for learning.", -1, 0, color = QuoteColor.BLUE, note = "For the essay",
            documentLocation = DocumentLocation.Pdf(116, y = 300f)),
    ),
    bookmarks = if (empty) emptyList() else listOf(3, 117, 140, 400).mapIndexed { index, page ->
        Bookmark("m$index", -1, -1, if (index == 1) "Phrasal verbs are frequently used in English." else "", index.toLong(), documentLocation = DocumentLocation.Pdf(page)) },
)

/** The reader of a PDF without the file: its bars over a page of print and both panels. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun AppDriver.pdfReader(theme: AppTheme) {
    fun reading(look: PdfToolbarAppearance, name: String, empty: Boolean = false, fontScale: Float = 1f, rtl: Boolean = false,
        outline: PdfOutlineState = PdfOutlineState.Ready(Outline)) = show {
        key(name) {
            FrogReaderTheme(theme, backgroundTexture = true) {
                MaterialExpressiveTheme(typography = MaterialTypography) {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale),
                        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) { Viewer(theme, look, paper(empty), outline) }
                }
            }
        }
    }
    reading(PdfToolbarAppearance.CLEAR, "clear")
    shot("60_pdf_a_bars")
    click("Settings", settleMillis = 0)
    film("60_pdf_b_open", frames = 24, stepMillis = 16)
    settle(1_000)
    shot("60_pdf_c_settings")
    click("Settings", settleMillis = 0)
    film("60_pdf_d_close", frames = 30, stepMillis = 16)
    settle(1_000)
    click("Bookmark this page", settleMillis = 0)
    film("60_pdf_e_mark", frames = 14, stepMillis = 16)
    click("Contents", settleMillis = 0)
    film("60_pdf_f_contents", frames = 24, stepMillis = 16)
    settle(1_000)
    shot("60_pdf_g_contents")
    click("Pages")
    shot("60_pdf_h_pages")
    click("Saved")
    shot("60_pdf_i_highlights")
    click("Notes")
    shot("60_pdf_j_notes")
    click("Bookmarks")
    shot("60_pdf_k_bookmarks")
    reading(PdfToolbarAppearance.SOLID, "solid", empty = true, outline = PdfOutlineState.Error)
    click("Contents")
    shot("60_pdf_l_error")
    click("Saved")
    shot("60_pdf_m_empty")
    reading(PdfToolbarAppearance.SOLID, "large", fontScale = 1.6f)
    click("Contents")
    shot("60_pdf_n_large_contents")
    click("Saved")
    shot("60_pdf_o_large_saved")
    reading(PdfToolbarAppearance.SOLID, "rtl", rtl = true)
    click("Contents")
    shot("60_pdf_p_rtl")
    restart()
}

@Composable
private fun Viewer(theme: AppTheme, look: PdfToolbarAppearance, book: Book, outline: PdfOutlineState) {
    val colors = readerColors(theme, MaterialTheme.colorScheme)
    var marked by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(117) }
    val app = AppSettings(theme = theme, followSystemTheme = false, pdfToolbarAppearance = look)
    Box(Modifier.fillMaxSize().background(Color.White)) {
        Text("Phrasal verbs do not always have a single verb equivalent but whenever they do, we choose the single verb. ".repeat(24),
            Modifier.padding(16.dp), color = Color.Black, fontSize = 13.sp, lineHeight = 17.sp)
        PdfBookHeader(book.title, null, colors, look, null, marked, {}, { marked = !marked }, Modifier.align(Alignment.TopCenter))
        PdfBottomBar(
            colors, look, page, 151, showCollapsedHandle = false, expandOnSwipe = true, offer = null, onOffer = {}, onPageIndicator = {}, onSearch = {},
            onPanelOpenChange = {}, panelFraction = remember { mutableFloatStateOf(0f) }, modifier = Modifier.align(Alignment.BottomCenter),
        ) { panel, inks ->
            when (panel) {
                PdfBarPanel.CONTENTS -> PdfContentsPanel(book.id, 151, page, inks, { page = it }, outline)
                PdfBarPanel.SAVED -> PdfSavedPanel(book, 151, page, inks, {}, {}, {}, {}, {}, initialTab = PdfPanelTab.HIGHLIGHTS)
                PdfBarPanel.SETTINGS -> PdfReaderSettings(inks, app, settings = ReaderSettings(), onBookInfo = {})
            }
        }
    }
}

/** The handle on a page of print: white paper above, the paper of the theme below. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun AppDriver.pdfHandle(theme: AppTheme) {
    var held by mutableStateOf(false)
    var showFinger by mutableStateOf(false)
    show {
        FrogReaderTheme(theme, backgroundTexture = true) {
            val colors = readerColors(theme, MaterialTheme.colorScheme)
            Column(Modifier.fillMaxSize()) {
                for ((paper, ink) in listOf(Color.White to Color.Black, colors.background to colors.text)) {
                    Box(Modifier.weight(1f).fillMaxWidth().background(paper)) {
                        Text("Phrasal verbs do not always have a single verb equivalent but whenever they do, we choose the single verb. ".repeat(12),
                            Modifier.padding(16.dp), color = ink, fontSize = 13.sp, lineHeight = 17.sp)
                        // In the middle of its way, and at the very top of it.
                        Handle(colors, held, showFinger, room = 400, finger = 10.dp, Modifier.align(Alignment.CenterEnd))
                        Handle(colors, held, false, room = 0, finger = 0.dp, Modifier.align(Alignment.TopEnd))
                    }
                }
            }
        }
    }
    shot("61_handle_a_rest")
    held = true
    film("61_handle_b_open", frames = 24, stepMillis = 16)
    shot("61_handle_c_held", settleMillis = 900)
    showFinger = true
    shot("61_handle_c_under_finger")
    showFinger = false
    held = false
    film("61_handle_d_back", frames = 24, stepMillis = 16)
    restart()
}

@Composable
private fun Handle(colors: ReaderColors, held: Boolean, showFinger: Boolean, room: Int, finger: Dp, modifier: Modifier) {
    val density = LocalDensity.current
    var redraw by remember { mutableIntStateOf(0) }
    val thumb = remember(colors) {
        PdfScrollThumb({ colors }, density.density).apply {
            callback = object : Drawable.Callback {
                override fun invalidateDrawable(who: Drawable) { redraw++ }
                override fun scheduleDrawable(who: Drawable, what: Runnable, time: Long) = Unit
                override fun unscheduleDrawable(who: Drawable, what: Runnable) = Unit
            }
        }
    }
    LaunchedEffect(held) { thumb.state = if (held) intArrayOf(android.R.attr.state_pressed) else StateSet.NOTHING }
    val size = with(density) { DpSize(thumb.intrinsicWidth.toDp(), thumb.intrinsicHeight.toDp()) }
    Canvas(modifier.size(size)) {
        redraw
        thumb.setBounds(0, 0, this.size.width.toInt(), this.size.height.toInt())
        thumb.setRoom(above = room, below = 400)
        thumb.setHotspot(0f, this.size.height / 2 + finger.toPx())
        drawIntoCanvas { thumb.draw(it.nativeCanvas) }
        // A fingertip as wide as a real one, 15 mm, to see what it leaves of the handle.
        if (held && showFinger) {
            val wide = 94.dp.toPx()
            drawRoundRect(Color(0xE6D9A58A), Offset(this.size.width - 26.dp.toPx() - wide / 2, this.size.height / 2 + finger.toPx() - 42.dp.toPx()),
                Size(wide, 200.dp.toPx()), CornerRadius(wide / 2))
        }
    }
}
