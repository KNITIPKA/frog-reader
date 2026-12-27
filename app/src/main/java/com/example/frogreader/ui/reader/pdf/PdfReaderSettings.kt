package com.example.frogreader.ui.reader.pdf

import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.effectiveTheme
import com.example.frogreader.data.model.PdfToolbarAppearance
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.reader.*

/** Fixed-layout preferences, using the same controls as the reflowable reader. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PdfReaderSettings(
    colors: ReaderColors,
    appSettings: AppSettings? = null,
    onUpdateAppSettings: ((AppSettings) -> AppSettings) -> Unit = {},
    brightness: Float? = null,
    onBrightness: (Float?) -> Unit = {},
    onBookInfo: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    settings: ReaderSettings? = null,
    onUpdateSettings: ((ReaderSettings) -> ReaderSettings) -> Unit = {},
) {
    val scroll = rememberScrollState()
    Box(modifier.fillMaxWidth().imePadding()) {
        Column(Modifier.fillMaxWidth().fadeWhileMoreFollows(scroll).verticalScroll(scroll).padding(horizontal = 16.dp)) {
            if (settings != null) {
                val appTheme = appSettings?.effectiveTheme(isSystemInDarkTheme()) ?: AppTheme.WHITE
                val chosen = settings.pdfTheme ?: appTheme
                PanelSectionLabel(stringResource(R.string.pdf_reader_theme), colors)
                ReaderThemeChips(selected = chosen, colors = colors) { theme ->
                    onUpdateSettings { it.copy(pdfTheme = theme) }
                }
                PanelNote(stringResource(R.string.pdf_reader_theme_hint), colors)
                if (appSettings != null) {
                    Spacer(Modifier.height(12.dp))
                    SettingsGroup {
                        SettingToggleRow(
                            ReaderGlyphs.Invert, stringResource(R.string.pdf_auto_invert), colors, appSettings.autoInvertPdf,
                            { checked -> onUpdateAppSettings { it.copy(autoInvertPdf = checked) } },
                            stringResource(R.string.pdf_auto_invert_subtitle),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            ReaderBrightnessRow(brightness, colors, onBrightness)

            if (settings != null) {
                Spacer(Modifier.height(18.dp))
                PanelSectionLabel(stringResource(R.string.pdf_reading_mode), colors)
                SettingsGroup {
                    ReaderTextStrip(
                        listOf(stringResource(R.string.pdf_mode_pages), stringResource(R.string.pdf_mode_scroll)),
                        if (settings.pdfSinglePage) 0 else 1, colors,
                        { index -> onUpdateSettings { it.copy(pdfSinglePage = index == 0) } },
                        edge = if (appSettings == null) StripEdge.WHOLE else StripEdge.TOP,
                    )
                    if (appSettings != null) {
                        PanelSeam()
                        SettingToggleRow(
                            stringResource(R.string.pdf_sideways_lock), colors, appSettings.pdfSidewaysLock,
                            { checked -> onUpdateAppSettings { it.copy(pdfSidewaysLock = checked) } },
                            stringResource(R.string.pdf_sideways_lock_subtitle),
                        ) { tint, _ -> PanelMark(R.drawable.ic_fr_move_vertical, tint) }
                    }
                }
                PanelNote(
                    stringResource(if (settings.pdfSinglePage) R.string.pdf_mode_pages_hint else R.string.pdf_mode_scroll_hint), colors,
                )
            }

            if (appSettings != null) {
                Spacer(Modifier.height(18.dp))
                PdfToolbarSettings(colors, appSettings, onUpdateAppSettings)
                Spacer(Modifier.height(18.dp))
                PanelSectionLabel(stringResource(R.string.reader_section_device), colors)
                SettingsGroup {
                    SettingToggleRow(
                        ReaderGlyphs.Volume, stringResource(R.string.settings_volume_keys), colors, appSettings.volumeKeyPaging,
                        { checked -> onUpdateAppSettings { it.copy(volumeKeyPaging = checked) } },
                        stringResource(R.string.settings_volume_keys_subtitle),
                    )
                    PanelSeam()
                    SettingToggleRow(
                        ReaderGlyphs.Awake, stringResource(R.string.settings_keep_screen_on), colors, appSettings.keepScreenOn,
                        { checked -> onUpdateAppSettings { it.copy(keepScreenOn = checked) } },
                    )
                }
            }
            if (onBookInfo != null) {
                Spacer(Modifier.height(18.dp))
                SettingsGroup {
                    PanelRow(
                        colors, Modifier.clickable(role = Role.Button, onClick = onBookInfo),
                        mark = { PanelMark(R.drawable.ic_fr_info, it) },
                    ) {
                        Text(stringResource(R.string.book_info_title), Modifier.weight(1f), style = PanelText, color = colors.onChrome)
                        ReaderGlyphIcon(ReaderGlyphs.More, colors.accent, 18.dp, Modifier.padding(end = 8.dp))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        ReaderSettingsScrollbar(scroll, colors, Modifier.align(Alignment.CenterEnd).padding(end = 6.dp))
    }
}

@Composable
private fun PdfToolbarSettings(
    colors: ReaderColors,
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
) {
    val appearance = settings.pdfToolbarAppearance
    val hint = when (appearance) {
        PdfToolbarAppearance.SOLID -> R.string.pdf_toolbar_solid_hint
        PdfToolbarAppearance.CLEAR -> R.string.pdf_toolbar_clear_hint
    }
    PanelSectionLabel(stringResource(R.string.pdf_toolbar_appearance), colors)
    SettingsGroup {
        ReaderTextStrip(
            listOf(stringResource(R.string.pdf_toolbar_solid), stringResource(R.string.pdf_toolbar_clear)),
            PdfToolbarAppearance.entries.indexOf(appearance), colors,
            { index -> onUpdate { it.copy(pdfToolbarAppearance = PdfToolbarAppearance.entries[index]) } }, edge = StripEdge.TOP,
        )
        PanelSeam()
        SettingToggleRow(
            stringResource(R.string.pdf_show_top_bar), colors, settings.showPdfTopBar,
            { checked -> onUpdate { it.copy(showPdfTopBar = checked) } },
        ) { tint, _ -> PanelMark(R.drawable.ic_fr_panel_top, tint) }
    }
    PanelNote(stringResource(hint), colors)
}

@Composable
private fun PanelMark(drawable: Int, tint: Color) = Icon(frogIcon(drawable), null, Modifier.size(18.dp), tint)

/** A word about the choice above it. */
@Composable
private fun PanelNote(text: String, colors: ReaderColors) =
    Text(text, Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp), color = colors.onChromeVariant, style = PanelHint)
