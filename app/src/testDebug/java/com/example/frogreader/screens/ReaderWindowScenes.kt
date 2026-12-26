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
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.PdfToolbarAppearance
import com.example.frogreader.ui.reader.CustomFontsDialog
import com.example.frogreader.ui.reader.MarkdownBundleLinkSheet
import com.example.frogreader.ui.reader.ReaderColors
import com.example.frogreader.ui.reader.ReaderRereadCard
import com.example.frogreader.ui.reader.pdf.PdfToolbarColors
import com.example.frogreader.ui.reader.pdf.pdfChromeSurface
import com.example.frogreader.ui.reader.readerColors
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.ui.theme.MaterialTypography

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
    window("reread") { ReaderRereadCard(book, null, busy = false, error = false, {}, {}, {}, Modifier.padding(24.dp)) }
    window("pdf") { colors ->
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            val bar = PdfToolbarColors(colors, PdfToolbarAppearance.SOLID)
            Box(Modifier.fillMaxWidth().height(96.dp).pdfChromeSurface(bar, null, bottomEdge = true))
            Box(Modifier.fillMaxWidth().height(120.dp).pdfChromeSurface(bar, null, topEdge = true))
        }
    }
    restart()
}
