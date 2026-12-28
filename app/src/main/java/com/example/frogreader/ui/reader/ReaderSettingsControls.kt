package com.example.frogreader.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.BookChoice
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.model.PublisherStyle
import com.example.frogreader.data.model.ReaderChromeStyle
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.theme.takesTexture
import kotlin.math.roundToInt

/**
 * The reader settings, shown inside the pull-up panel of the bottom bar. Everything applies at once, so the page above
 * is the preview. The first group holds what is changed most often and is exactly what the half-open panel shows.
 */
@Composable
fun ReaderSettingsControls(
    settings: ReaderSettings,
    appSettings: AppSettings,
    colors: ReaderColors,
    brightness: Float?,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onUpdateApp: ((AppSettings) -> AppSettings) -> Unit,
    onBrightnessChange: (Float?) -> Unit,
    /** Reports where (px) the rows of the first group end; the last one is the end of the group. */
    onPeekStops: ((List<Int>) -> Unit)? = null,
    /** What the open book's own formatting asks for, when it asks at all. */
    publisherStyle: PublisherStyle? = null,
    /** The book's own gap between paragraphs, see [bookParagraphSpacing]. */
    bookParagraphs: Int? = null,
    /** Live book page numbers for the drawings of the page counter. */
    pageCounterInfo: PageCounterInfo? = null,
    isMarkdown: Boolean = false,
) {
    // In publisher's formatting the book overrules the reader — the controls
    // show the book's answer so the mode's effect is visible.
    val book = remember(publisherStyle, settings.bookStyles, settings.changedBookChoices) { publisherStyle?.under(settings) }
    val shownParagraphs = bookParagraphs?.takeIf { settings.followsBook(BookChoice.PARAGRAPH_SPACING) }
    val currentOnUpdate by rememberUpdatedState(onUpdate)
    val edits = remember(book, shownParagraphs) { ReaderPublisherEdits(book, shownParagraphs) { currentOnUpdate(it) } }
    val paged = settings.readingMode == ReadingMode.PAGES

    val currentOnPeekStops by rememberUpdatedState(onPeekStops)
    val stops = remember { PanelStops { currentOnPeekStops?.invoke(it) } }

    Column {
        Column(
            Modifier.then(stops.container),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(stops.row(0)) {
                ReaderThemeChips(selected = appSettings.theme, colors = colors) { theme ->
                    onUpdateApp { it.copy(theme = theme, followSystemTheme = false) }
                }
            }
            Box(stops.row(1)) { ReaderBrightnessRow(brightness, colors, onBrightnessChange) }
            ReaderTextSettings(settings, colors, book, shownParagraphs, edits, rowModifier = { stops.row(2 + it) }) {
                ReaderFontSettings(settings, colors, publisherStyle, book, edits)
            }
        }

        Spacer(Modifier.height(24.dp))
        PanelSectionLabel(stringResource(R.string.reader_section_formatting), colors)
        SettingsGroup {
            SettingToggleRow(
                ReaderGlyphs.Publisher, stringResource(R.string.reader_book_styles), colors, settings.bookStyles,
                { value -> onUpdate { it.withBookStyles(value) } }, stringResource(
                    if (settings.bookStyles && settings.changedBookChoices.isNotEmpty()) R.string.reader_book_styles_changed
                    else R.string.reader_book_styles_subtitle,
                ),
            )
        }
        Spacer(Modifier.height(8.dp))
        SettingsGroup {
            SettingToggleRow(
                ReaderGlyphs.Justify, stringResource(R.string.reader_justify), colors, book?.justify ?: settings.justify,
                { value -> edits.update(BookChoice.JUSTIFY, book?.justify != null) { it.copy(justify = value) } }, fromBook = book?.justify != null,
            )
            PanelSeam()
            SettingToggleRow(
                ReaderGlyphs.Hyphens, stringResource(R.string.reader_hyphenation), colors, book?.hyphenation ?: settings.hyphenation,
                { value -> edits.update(BookChoice.HYPHENATION, book?.hyphenation != null) { it.copy(hyphenation = value) } }, fromBook = book?.hyphenation != null,
            )
            PanelSeam()
            SettingToggleRow(
                ReaderGlyphs.Initials, stringResource(R.string.reader_drop_caps), colors, settings.dropCaps || book?.dropCaps == true,
                { value -> edits.update(BookChoice.DROP_CAPS, book?.dropCaps == true) { it.copy(dropCaps = value) } }, fromBook = book?.dropCaps == true,
            )
            PanelSeam()
            SettingToggleRow(
                ReaderGlyphs.Footnotes, stringResource(R.string.reader_hide_footnotes), colors, settings.hideFootnotes,
                { value -> onUpdate { it.copy(hideFootnotes = value) } },
            )
            if (isMarkdown) {
                PanelSeam()
                SettingToggleRow(
                    ReaderGlyphs.Properties, stringResource(R.string.reader_show_note_properties), colors, settings.showMarkdownProperties,
                    { value -> onUpdate { it.copy(showMarkdownProperties = value) } },
                )
            }
        }

        Spacer(Modifier.height(18.dp))
        PanelSectionLabel(stringResource(R.string.reader_mode_pages), colors)
        SettingsGroup {
            val modes = listOf(ReadingMode.PAGES, ReadingMode.SCROLL)
            ReaderTextStrip(
                listOf(stringResource(R.string.reader_mode_pages), stringResource(R.string.reader_mode_scroll)),
                modes.indexOf(settings.readingMode), colors, { index -> onUpdate { it.copy(readingMode = modes[index]) } }, edge = StripEdge.TOP,
            )
            // Turning pages and numbers under them mean nothing in a scroll.
            AnimatedVisibility(paged, enter = FrogMotion.unfold(), exit = FrogMotion.fold()) {
                Column {
                    PanelSeam()
                    ReaderPageTurnPicker(settings.pageTurnAnimation, colors) { way -> onUpdate { it.copy(pageTurnAnimation = way) } }
                    PanelSeam()
                    ReaderPageCounterSettings(settings, colors, pageCounterInfo, onUpdate = onUpdate)
                }
            }
            PanelSeam()
            SettingToggleRow(
                ReaderGlyphs.Chapters, stringResource(R.string.reader_chapter_new_page), colors, settings.startChaptersOnNewPage,
                { value -> onUpdate { it.copy(startChaptersOnNewPage = value) } }, enabled = paged,
            )
        }

        Spacer(Modifier.height(18.dp))
        PanelSectionLabel(stringResource(R.string.reader_section_screen), colors)
        SettingsGroup {
            SettingToggleRow(
                ReaderGlyphs.Awake, stringResource(R.string.settings_keep_screen_on), colors, appSettings.keepScreenOn,
                { value -> onUpdateApp { it.copy(keepScreenOn = value) } },
            )
            PanelSeam()
            SettingToggleRow(
                ReaderGlyphs.Invert, stringResource(R.string.reader_invert_images), colors, appSettings.autoInvertImages,
                { value -> onUpdateApp { it.copy(autoInvertImages = value) } },
            )
            PanelSeam()
            ReaderChromeStyleSetting(appSettings.readerChromeStyle, colors) { style -> onUpdateApp { it.copy(readerChromeStyle = style) } }
            PanelSeam()
            // A matter of taste, not of reading: it stays last. The choice is kept for the themes that have it.
            val grainy = colors.background.takesTexture
            SettingToggleRow(
                ReaderGlyphs.Grain, stringResource(R.string.reader_page_texture), colors, appSettings.pageTexture && grainy,
                { value -> onUpdateApp { it.copy(pageTexture = value) } },
                subtitle = if (grainy) null else stringResource(R.string.reader_page_texture_black), enabled = grainy,
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Knows where each row of the first group ends, so that a short screen can stop the panel at a whole one. */
private class PanelStops(private val report: (List<Int>) -> Unit) {
    private var group: LayoutCoordinates? = null
    private val bottoms = sortedMapOf<Int, Int>()

    val container = Modifier.onPlaced { group = it }

    fun row(index: Int) = Modifier.onPlaced { row ->
        val group = group?.takeIf { it.isAttached } ?: return@onPlaced
        val bottom = group.localBoundingBoxOf(row, clipBounds = false).bottom.roundToInt()
        if (bottoms.put(index, bottom) == bottom) return@onPlaced
        // Rows of a layout with more columns are gone, and would lie below the end.
        report(bottoms.values.filter { it <= group.size.height }.distinct().sorted())
    }
}

/** A row while both names fit beside its title; otherwise the choice takes a line of its own. */
@Composable
internal fun ReaderChromeStyleSetting(style: ReaderChromeStyle, colors: ReaderColors, onSelect: (ReaderChromeStyle) -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val inRow = maxWidth >= 330.dp && fontScale <= 1.15f
        val strip = @Composable { modifier: Modifier ->
            ReaderTextStrip(
                listOf(stringResource(R.string.reader_chrome_floating), stringResource(R.string.reader_chrome_classic)),
                ReaderChromeStyle.entries.indexOf(style), colors, { onSelect(ReaderChromeStyle.entries[it]) }, modifier,
                padding = if (inRow) 0.dp else 4.dp, container = if (inRow) colors.controlButton else colors.tile,
            )
        }
        Column(Modifier.clip(RoundedCornerShape(PanelSeamCorner))) {
            PanelRow(colors, mark = { ReaderGlyphIcon(ReaderGlyphs.Bars, it, 18.dp) }) {
                Text(stringResource(R.string.settings_reader_chrome_title), Modifier.weight(1f), style = PanelText, color = colors.onChrome)
                if (inRow) strip(Modifier.width(164.dp))
            }
            if (!inRow) {
                PanelSeam()
                strip(Modifier.fillMaxWidth())
            }
        }
    }
}
