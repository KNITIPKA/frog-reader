package com.example.frogreader.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.reader.ReaderColors
import com.example.frogreader.ui.reader.SelectionMenu
import com.example.frogreader.ui.reader.SelectionMenuShape
import com.example.frogreader.ui.reader.SelectionToolbar
import com.example.frogreader.ui.reader.readerColors
import com.example.frogreader.ui.reader.selection.BookAnchor
import com.example.frogreader.ui.reader.selection.BookSelection
import com.example.frogreader.ui.reader.selection.SelectionController
import com.example.frogreader.ui.reader.selection.readerHighlights
import com.example.frogreader.ui.reader.selection.rememberReaderHighlights
import com.example.frogreader.ui.reader.selection.rememberTextFragment
import com.example.frogreader.ui.reader.selectionMenuPalette
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.ui.theme.MaterialTypography

/** The menu over selected text: a new selection, a saved quote, PDF with its note button, and large text. */
internal fun AppDriver.selectionMenus(theme: AppTheme) {
    show {
        FrogReaderTheme(theme) {
            MaterialExpressiveTheme(typography = MaterialTypography) {
                val colors = readerColors(theme, MaterialTheme.colorScheme)
                Column(
                    Modifier.fillMaxSize().background(colors.background).padding(top = 48.dp),
                    Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally,
                ) {
                    Menu(colors)
                    Text("Meantime was Neptune moved with grief to see", Modifier.background(colors.selection), colors.text)
                    Menu(colors, QuoteColor.BLUE, delete = "Delete quote")
                    Menu(colors, note = true)
                    Menu(colors, QuoteColor.BLUE, delete = "Delete highlight", note = true)
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.6f)) {
                        Menu(colors, QuoteColor.AMBER, delete = "Delete highlight", note = true)
                    }
                }
            }
        }
    }
    shot("51_selection_menu")
    show {
        FrogReaderTheme(theme) {
            MaterialExpressiveTheme(typography = MaterialTypography) {
                val colors = readerColors(theme, MaterialTheme.colorScheme)
                Column(
                    Modifier.fillMaxSize().background(colors.background).padding(top = 48.dp),
                    Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally,
                ) {
                    Menu(colors, note = true)
                    Menu(colors, QuoteColor.VIOLET, delete = "Delete highlights (3)", note = true)
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Menu(colors, QuoteColor.BLUE, delete = "Delete highlight", note = true)
                    }
                    // The narrowest phones leave the menu less room.
                    Box(Modifier.width(288.dp)) { Menu(colors, note = true) }
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.6f)) {
                        Menu(colors, QuoteColor.AMBER, delete = "Delete highlight", note = true)
                    }
                }
            }
        }
    }
    shot("51_selection_pdf")
    // The page is always laid out left to right; the menu over it follows the phone's language.
    LayoutDirection.entries.forEach { direction ->
        show { FrogReaderTheme(theme) { MaterialExpressiveTheme(typography = MaterialTypography) { MenuOverPage(theme, direction) } } }
        shot("51_selection_page_${direction.name.lowercase()}", settleMillis = 1_200)
    }
    show {
        FrogReaderTheme(theme) {
            MaterialExpressiveTheme(typography = MaterialTypography) {
                val colors = readerColors(theme, MaterialTheme.colorScheme)
                Column(
                    Modifier.fillMaxSize().background(colors.background).padding(24.dp, 48.dp),
                    Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally,
                ) {
                    Menu(colors)
                    QuoteColor.entries.forEach { color ->
                        Text("Meantime was Neptune moved with grief to see the Greeks so overmatched",
                            Modifier.background(colors.quoteHighlight(color)), colors.text)
                    }
                }
            }
        }
    }
    shot("51_selection_colors")
    restart()
}

@Composable
private fun MenuOverPage(theme: AppTheme, direction: LayoutDirection) {
    val colors = readerColors(theme, MaterialTheme.colorScheme)
    val controller = remember { SelectionController().apply { set(BookSelection.of(BookAnchor(0, 130), BookAnchor(0, 190))) } }
    val highlights = rememberReaderHighlights(controller, emptyList(), emptyMap(), colors.selection)
    val fragment = rememberTextFragment(highlights, 0, 0, PageText.length)
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Box(Modifier.fillMaxSize().background(colors.background).onGloballyPositioned { controller.space = it }) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(PageText, Modifier.padding(start = 24.dp, top = 260.dp, end = 24.dp).readerHighlights(fragment, highlights),
                    colors.text, onTextLayout = { fragment?.layout = it })
            }
            SelectionToolbar(controller, colors, emptyList(), {}, {}, {}, {}, {}, {}, {})
        }
    }
}

private val PageText = "Meantime was Neptune moved with grief to see the Greeks so overmatched, and came down from the wooded peak. ".repeat(4)

@Composable
private fun Menu(colors: ReaderColors, current: QuoteColor? = null, delete: String? = null, note: Boolean = false) {
    Surface(color = selectionMenuPalette(colors).container, contentColor = colors.onChrome, shape = SelectionMenuShape, shadowElevation = 8.dp) {
        SelectionMenu(colors, current, {}, {}, {}, {}, {}, noteLabel = (if (current == QuoteColor.VIOLET) "Edit note" else "Add note").takeIf { note }, deleteLabel = delete)
    }
}
