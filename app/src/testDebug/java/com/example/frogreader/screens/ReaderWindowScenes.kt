package com.example.frogreader.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.PageTurnAnimation
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.model.PdfToolbarAppearance
import com.example.frogreader.data.model.PublisherStyle
import com.example.frogreader.ui.reader.CustomFontsDialog
import com.example.frogreader.ui.reader.MarkdownBundleLinkSheet
import com.example.frogreader.ui.reader.PageCounterInfo
import com.example.frogreader.ui.reader.ReaderColors
import com.example.frogreader.ui.reader.ReaderPageCounterSettings
import com.example.frogreader.ui.reader.ReaderPageTurnPicker
import com.example.frogreader.ui.reader.ReaderSettingsPanel
import com.example.frogreader.ui.reader.pdf.PdfReaderSettings
import com.example.frogreader.ui.reader.pdf.PdfToolbarColors
import com.example.frogreader.ui.reader.pdf.pdfChromeSurface
import com.example.frogreader.ui.reader.readerColors
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.ui.theme.MaterialTypography
import com.example.frogreader.ui.theme.texturedBackground
import org.robolectric.RuntimeEnvironment

/** Large windows of the reader and the bars of PDF, all with the grain of the app. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun AppDriver.readerWindows(app: FrogReaderApp, theme: AppTheme) {
    fun window(name: String, content: @Composable (ReaderColors) -> Unit) {
        restart()
        show {
            FrogReaderTheme(theme, backgroundTexture = true) {
                MaterialExpressiveTheme(typography = MaterialTypography) {
                    val colors = readerColors(theme, MaterialTheme.colorScheme)
                    Box(Modifier.fillMaxSize().background(colors.background), contentAlignment = Alignment.Center) { content(colors) }
                }
            }
        }
        settle(1_500)
        shot("38_grain_w_$name")
    }
    val book = checkNotNull(app.bookRepository.bookById("piranesi"))
    window("link") { MarkdownBundleLinkSheet(book, "Index.md", "wiki:Missing note", it, {}, {}, {}) }
    window("fonts") { CustomFontsDialog(it, selectedPath = null, fontsVersion = 0, onAdd = {}, onPick = {}, onDelete = {}, onDismiss = {}) }
    window("pdf") { colors ->
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            val bar = PdfToolbarColors(colors, PdfToolbarAppearance.SOLID)
            Box(Modifier.fillMaxWidth().height(96.dp).pdfChromeSurface(bar, null, bottomEdge = true))
            Box(Modifier.fillMaxWidth().height(120.dp).pdfChromeSurface(bar, null, topEdge = true))
        }
    }
    restart()
}

/** The drawings of page turns, each pressed and turning its page in its own way. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun AppDriver.pageTurnPictures(theme: AppTheme) {
    show {
        FrogReaderTheme(theme, backgroundTexture = true) {
            MaterialExpressiveTheme(typography = MaterialTypography) {
                val colors = readerColors(theme, MaterialTheme.colorScheme)
                var way by remember { mutableStateOf(PageTurnAnimation.NONE) }
                Column(Modifier.fillMaxSize().texturedBackground(colors.chrome).padding(16.dp)) {
                    ReaderPageTurnPicker(way, colors) { way = it }
                    ReaderPageCounterSettings(ReaderSettings(), colors, PageCounterInfo(406, 635, 14)) {}
                }
            }
        }
    }
    settle(1_000)
    for (label in listOf("Slide", "Stack", "Curl", "None")) {
        click(label, settleMillis = 0)
        film("46_turn_${label.lowercase()}", frames = 16, stepMillis = 48)
        settle(1_000)
    }
    shot("46_turn_done", 0)
    restart()
}

/**
 * Reading settings from the first row to the last one, on a screen tall enough to show them without scrolling:
 * as usual, with the style of a book, with large text on a narrow phone, mirrored, and those of PDF.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun AppDriver.readerSettingsWhole(theme: AppTheme) {
    val usual = RuntimeEnvironment.getQualifiers()
    fun panel(name: String, narrow: Boolean = false, fontScale: Float = 1f, rtl: Boolean = false, content: @Composable (ReaderColors) -> Unit) {
        RuntimeEnvironment.setQualifiers(if (narrow) "+w320dp-h2300dp" else "+h1500dp")
        RuntimeEnvironment.setFontScale(fontScale)
        restart()
        show {
            FrogReaderTheme(theme, backgroundTexture = true) {
                MaterialExpressiveTheme(typography = MaterialTypography) {
                    val colors = readerColors(theme, MaterialTheme.colorScheme)
                    CompositionLocalProvider(
                        LocalContentColor provides colors.onChrome,
                        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    ) {
                        Box(Modifier.fillMaxSize().texturedBackground(colors.chrome).padding(vertical = 16.dp)) { content(colors) }
                    }
                }
            }
        }
        settle(1_500)
        shot("39_settings_$name")
        RuntimeEnvironment.setFontScale(1f)
        RuntimeEnvironment.setQualifiers(usual)
    }
    val app = AppSettings(theme = theme, followSystemTheme = false)
    val whole: @Composable (ReaderColors) -> Unit = { colors ->
        ReaderSettingsPanel(
            settings = ReaderSettings(showTotalPageCount = true), appSettings = app, colors = colors, brightness = null,
            onUpdate = {}, onUpdateApp = {}, onBrightnessChange = {}, pageCounterInfo = PageCounterInfo(27, 304, 4),
        )
    }
    panel("whole", content = whole)
    panel("large", narrow = true, fontScale = 1.5f, content = whole)
    panel("rtl", rtl = true, content = whole)
    panel("book") { colors ->
        ReaderSettingsPanel(
            settings = ReaderSettings(readingMode = ReadingMode.SCROLL, bookStyles = true), appSettings = app, colors = colors, brightness = .3f,
            onUpdate = {}, onUpdateApp = {}, onBrightnessChange = {}, isMarkdown = true, bookParagraphs = 5,
            publisherStyle = PublisherStyle(fontName = "Garamond Premier", fontCss = "serif", justify = true, lineHeight = 1.7f, dropCaps = true),
        )
    }
    panel("pdf") { colors -> PdfReaderSettings(colors, app, settings = ReaderSettings(), onBookInfo = {}) }
    restart()
}
