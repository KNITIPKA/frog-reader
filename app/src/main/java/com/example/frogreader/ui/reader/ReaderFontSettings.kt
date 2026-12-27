package com.example.frogreader.ui.reader

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.ReaderFont
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.groupCustomFonts
import com.example.frogreader.data.model.PublisherStyle
import com.example.frogreader.data.readCustomFontFace
import com.example.frogreader.data.refreshCustomFontFamily
import com.example.frogreader.data.removeCustomFontFiles
import com.example.frogreader.data.selectCustomFont
import com.example.frogreader.data.selectCustomFontFamily
import com.example.frogreader.data.storeBookFontFamily
import com.example.frogreader.data.storeFontFile
import com.example.frogreader.ui.theme.IBMPlexSansFamily
import com.example.frogreader.ui.theme.LiterataFamily
import com.example.frogreader.ui.theme.bundledFontFamilyForCss
import com.example.frogreader.ui.theme.customFontFamily
import com.example.frogreader.ui.theme.customFontPreviewFamily
import com.example.frogreader.ui.theme.forgetCustomFontFiles
import com.example.frogreader.ui.theme.publisherFontFamily
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The three buttons of fonts, and the library of fonts behind the last one. */
@Composable
internal fun ReaderFontSettings(
    settings: ReaderSettings,
    colors: ReaderColors,
    publisherStyle: PublisherStyle?,
    /** [publisherStyle] while publisher's formatting is on. */
    book: PublisherStyle?,
    edits: ReaderPublisherEdits,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fontsDir = remember(context) { File(context.filesDir, "fonts") }
    var showLibrary by remember { mutableStateOf(false) }
    var fontsVersion by remember { mutableIntStateOf(0) }
    val fromBook = book?.fontName != null
    fun library() = groupCustomFonts(fontsDir.listFiles().orEmpty().toList())
    fun choose(select: (ReaderSettings) -> ReaderSettings) {
        val leave = edits.leaving(dictated = fromBook)
        edits.settings { select(leave(it)) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val imported = withContext(Dispatchers.IO) { uris.mapNotNull { storeCustomFont(context, it) } }
            if (imported.isNotEmpty()) {
                forgetCustomFontFiles(imported)
                val groups = withContext(Dispatchers.IO) { library() }
                edits.settings { it.refreshCustomFontFamily(groups) }
                fontsVersion++
                showLibrary = true
            }
            if (imported.size < uris.size) Toast.makeText(context, R.string.reader_fonts_import_failed, Toast.LENGTH_SHORT).show()
        }
    }
    val bookFamily = remember(book?.fontPath, book?.fontCss, book?.fontFaces) {
        book?.fontPath?.let { publisherFontFamily(book.fontFaces) ?: customFontFamily(it) }
            ?: book?.fontCss?.let { css ->
                bundledFontFamilyForCss(css) ?: when (css) {
                    "serif" -> FontFamily.Serif
                    "sans-serif" -> FontFamily.SansSerif
                    "monospace" -> FontFamily.Monospace
                    "cursive" -> FontFamily.Cursive
                    else -> null
                }
            }
    }
    ReaderFontPicker(settings, colors, book?.fontName, book?.fontPath, bookFamily) { index ->
        when (index) {
            0 -> choose { it.copy(font = ReaderFont.LITERATA) }
            1 -> choose { it.copy(font = ReaderFont.SANS) }
            else -> showLibrary = true
        }
    }
    if (showLibrary) CustomFontsDialog(
        colors = colors,
        bookFonts = publisherStyle?.embeddedFonts.orEmpty(),
        bodyFontPath = book?.fontPath,
        bodyFontAuto = book?.fontPath != null,
        onPickBookFont = { font ->
            scope.launch {
                val adopted = withContext(Dispatchers.IO) {
                    val group = groupCustomFonts(publisherStyle?.embeddedFonts.orEmpty().map { File(it.path) })
                        .firstOrNull { it.contains(font.path) }
                    group?.let {
                        val index = it.faces.indexOfFirst { face -> face.key == font.key }
                        storeBookFontFamily(fontsDir, it)?.let { stored ->
                            stored.faces.getOrNull(index)?.let { selected -> selected to stored }
                        }
                    }
                }
                if (adopted != null) {
                    choose { it.selectCustomFont(adopted.first).refreshCustomFontFamily(listOf(adopted.second)) }
                    fontsVersion++
                    showLibrary = false
                }
            }
        },
        onPickBookFamily = { group ->
            scope.launch {
                val adopted = withContext(Dispatchers.IO) { storeBookFontFamily(fontsDir, group) }
                if (adopted != null) {
                    choose { it.selectCustomFontFamily(adopted) }
                    fontsVersion++
                    showLibrary = false
                }
            }
        },
        selectedPath = settings.customFontPath?.takeIf { settings.font == ReaderFont.CUSTOM && !fromBook },
        selectedAxes = settings.customFontAxes,
        selectedAuto = settings.customFontAuto,
        fontsVersion = fontsVersion,
        onAdd = {
            picker.launch(arrayOf("font/ttf", "font/otf", "font/*", "application/x-font-ttf", "application/octet-stream"))
        },
        onPick = { face ->
            scope.launch {
                val groups = withContext(Dispatchers.IO) { library() }
                choose { it.selectCustomFont(face).refreshCustomFontFamily(groups) }
                showLibrary = false
            }
        },
        onPickAuto = { group ->
            choose { it.selectCustomFontFamily(group) }
            showLibrary = false
        },
        onDelete = { paths ->
            scope.launch {
                val deleted = withContext(Dispatchers.IO) { paths.filter { File(it).delete() } }
                forgetCustomFontFiles(deleted)
                fontsVersion++
                edits.settings { it.removeCustomFontFiles(deleted) }
            }
        },
        onDismiss = { showLibrary = false },
    )
}

/** Every name is written in its own regular face. The last button names the font of the book or the added one in use. */
@Composable
internal fun ReaderFontPicker(
    settings: ReaderSettings,
    colors: ReaderColors,
    bookFontName: String? = null,
    bookFontPath: String? = null,
    bookFontFamily: FontFamily? = null,
    onSelect: (Int) -> Unit,
) {
    val addedPath = settings.customFontPath?.takeIf { settings.font == ReaderFont.CUSTOM && bookFontName == null }
    val own by produceState(bookFontName to bookFontFamily, bookFontName, bookFontPath, bookFontFamily, addedPath) {
        value = withContext(Dispatchers.IO) {
            val path = bookFontPath ?: addedPath
            val name = bookFontName ?: addedPath?.let { runCatching { readCustomFontFace(File(it))?.familyName }.getOrNull() }
            name to if (path == null || name == null) bookFontFamily
                else customFontPreviewFamily(path, 400, false, previewText = name) ?: bookFontFamily
        }
    }
    val names = listOf(
        stringResource(R.string.reader_font_literata),
        stringResource(R.string.reader_font_sans),
        own.first ?: stringResource(R.string.reader_more_fonts),
    )
    ReaderStrip(
        count = names.size,
        selectedIndex = when {
            bookFontName != null -> 2
            settings.font == ReaderFont.SANS -> 1
            settings.font == ReaderFont.CUSTOM -> 2
            else -> 0
        },
        colors = colors,
        onSelect = onSelect,
        edge = StripEdge.TOP,
    ) { index, selected, color ->
        val family = when (index) {
            0 -> LiterataFamily
            1 -> IBMPlexSansFamily
            else -> own.second.takeIf { own.first != null }
        }
        // No heavier than the face itself: a font should be seen as it is.
        val style = if (family == null) PanelText else PanelText.copy(
            fontFamily = family, fontWeight = FontWeight.Normal, fontSynthesis = FontSynthesis.None,
        )
        if (index < 2) PanelChoiceText(names[index], color, style = style) else Row(
            // It opens a list instead of choosing at once, so it lies on a plate of its own.
            Modifier.fillMaxWidth().heightIn(min = 40.dp).then(
                if (selected) Modifier else Modifier.background(
                    colors.controlButton,
                    RoundedCornerShape(PanelFillSeamCorner, PanelFillCorner, PanelFillSeamCorner, PanelFillSeamCorner),
                ),
            ).padding(start = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            PanelChoiceText(names[index], color, Modifier.weight(1f, fill = false), style)
            ReaderGlyphIcon(ReaderGlyphs.More, if (selected) color else colors.accent, 18.dp)
        }
    }
}

/** Copy selected files into the library; family names come from their OpenType metadata. */
private fun storeCustomFont(context: Context, uri: Uri): String? = runCatching {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
    val displayName = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "font"
    storeFontFile(File(context.filesDir, "fonts"), bytes, displayName)
}.getOrNull()
