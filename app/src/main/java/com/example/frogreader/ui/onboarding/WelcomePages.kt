package com.example.frogreader.ui.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.effectiveTheme
import com.example.frogreader.ui.components.FrogSegmentedControl
import com.example.frogreader.ui.components.SheetQuickButton
import com.example.frogreader.ui.components.SheetRow
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.dock.dockClearance
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.reader.readerColors
import com.example.frogreader.ui.settings.ContactLink
import com.example.frogreader.ui.settings.ContactLinks
import com.example.frogreader.ui.settings.FollowSystemCard
import com.example.frogreader.ui.settings.ReaderChromeStylePicker
import com.example.frogreader.ui.settings.ReaderPageDemo
import com.example.frogreader.ui.settings.ThemePairs
import com.example.frogreader.ui.settings.ThemePreviewPicker
import com.example.frogreader.ui.settings.ThemePreviewShape
import com.example.frogreader.ui.settings.ThemeToggleCard
import com.example.frogreader.ui.settings.WallpaperColorsCard
import com.example.frogreader.ui.settings.WallpaperColorsExist
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import kotlinx.coroutines.launch

@Composable
internal fun GreetingPage() = WelcomePage(Arrangement.Center) { room ->
    Frog(min(room * .38f, 208.dp))
    Text(
        stringResource(R.string.welcome_title), Modifier.padding(top = 28.dp).semantics { heading() },
        style = MaterialTheme.typography.headlineLarge.copy(fontSize = 34.sp, lineHeight = 39.sp, fontWeight = FontWeight.Bold),
        textAlign = TextAlign.Center,
    )
    Text(
        stringResource(R.string.welcome_release_label),
        Modifier.padding(top = 14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
    )
    Text(
        stringResource(R.string.settings_about_intro), Modifier.padding(top = 18.dp),
        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
    )
}

/** On the ground of the app icon: the glasses would vanish on Midnight and the pages of the book on Light. */
@Composable
private fun Frog(size: Dp) = Box(
    Modifier.size(size).clip(RoundedCornerShape(percent = 28)).background(colorResource(R.color.ic_frogus_background)), Alignment.Center,
) { Image(painterResource(R.drawable.ic_frog_reader), null, Modifier.fillMaxSize(.72f)) }

@Composable
internal fun LookPage(settings: AppSettings, onChange: (AppSettings) -> Unit, enabled: Boolean) {
    val theme = settings.effectiveTheme(isSystemInDarkTheme())
    ChoicePage(R.string.welcome_look_title, R.string.welcome_look_text) { room ->
        // Taken off: names of the themes, gaps and the cards under them; in trays also headings and edges.
        val pictures = room - if (WallpaperColorsExist) 73.dp else 0.dp
        val pairs = ThemePairs(
            card = min((pictures - 164.dp) / 2 * ThemePreviewShape, 190.dp),
            cardInTray = min((pictures - 250.dp) / 2 * ThemePreviewShape, 160.dp),
        )
        ThemePreviewPicker(
            settings = settings,
            effectiveTheme = theme,
            enabled = enabled,
            // A smaller one would be no better than four in a row.
            pairs = pairs.takeIf { it.cardInTray >= 84.dp },
            onSelect = { onChange(settings.copy(theme = it, followSystemTheme = false)) },
            onSelectLightDefault = { onChange(settings.copy(lightThemeDefault = it)) },
            onSelectDarkDefault = { onChange(settings.copy(darkThemeDefault = it)) },
        )
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            FollowSystemCard(
                settings,
                // No fixed theme has been chosen yet: turning it off keeps the one on the screen.
                onChange = { follow -> onChange(settings.copy(followSystemTheme = follow, theme = if (follow) settings.theme else theme)) },
                shape = if (WallpaperColorsExist) RoundedCornerShape(22.dp, 22.dp, 6.dp, 6.dp) else RoundedCornerShape(22.dp),
                enabled = enabled,
            )
            if (WallpaperColorsExist) WallpaperColorsCard(
                settings, { onChange(settings.copy(dynamicColor = it)) }, RoundedCornerShape(6.dp, 6.dp, 22.dp, 22.dp), enabled,
            )
        }
    }
}

@Composable
internal fun ControlsPage(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    readingMode: ReadingMode,
    onReadingMode: (ReadingMode) -> Unit,
    enabled: Boolean,
) =
    ChoicePage(R.string.welcome_controls_title, R.string.welcome_controls_text) { room ->
        val theme = settings.effectiveTheme(isSystemInDarkTheme())
        val scheme = MaterialTheme.colorScheme
        val demo = remember { ReaderPageDemo() }
        val scope = rememberCoroutineScope()
        ReaderChromeStylePicker(
            selected = settings.readerChromeStyle,
            colors = remember(theme, scheme) { readerColors(theme, scheme) },
            enabled = enabled,
            // As tall as there is room for above the two choices under it.
            shape = (174.dp / (room - 194.dp).coerceAtLeast(1.dp)).coerceIn(.5f, 1f),
            onSelected = { onChange(settings.copy(readerChromeStyle = it)) },
            demo = demo,
        )
        ReadingModePicker(
            readingMode,
            onSelect = { mode ->
                onReadingMode(mode)
                scope.launch { demo.play(mode) }
            },
            enabled = enabled,
        )
        ThemeToggleCard(
            shape = RoundedCornerShape(22.dp),
            icon = frogIcon(R.drawable.ic_fr_volume_2),
            title = stringResource(R.string.welcome_volume_title),
            subtitle = stringResource(R.string.welcome_volume_text),
            checked = settings.volumeKeyPaging,
            onCheckedChange = { onChange(settings.copy(volumeKeyPaging = it)) },
            enabled = enabled,
        )
    }

@Composable
private fun ReadingModePicker(selected: ReadingMode, onSelect: (ReadingMode) -> Unit, enabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalFrogHaptics.current
    val modes = listOf(ReadingMode.PAGES, ReadingMode.SCROLL)
    FrogSegmentedControl(
        count = modes.size, selectedIndex = modes.indexOf(selected), enabled = enabled,
        onSelect = { index ->
            // The chosen one can be tapped again to see it once more.
            if (modes[index] != selected) haptics.tick()
            onSelect(modes[index])
        },
        containerColor = colors.cardSurface, indicatorColor = colors.highlightSurface,
        contentColor = colors.onSurfaceVariant, selectedContentColor = colors.onHighlightSurface,
        containerRadius = 22.dp, indicatorRadius = 18.dp, minItemHeight = 46.dp,
    ) { index, _, ink ->
        val paged = modes[index] == ReadingMode.PAGES
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(frogIcon(if (paged) R.drawable.ic_fr_move_horizontal else R.drawable.ic_fr_move_vertical), null, Modifier.size(19.dp), tint = ink)
            Text(
                stringResource(if (paged) R.string.reader_mode_pages else R.string.reader_mode_scroll),
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = ink,
            )
        }
    }
}

@Composable
internal fun BetaPage(onOpenLink: (ContactLink) -> Unit) = WelcomePage(Arrangement.Center) { room ->
    // The picture only comes along where the ways to write do not need its place.
    if (room >= 560.dp) Image(
        painterResource(R.drawable.ic_frog_beta), null,
        Modifier.padding(bottom = 22.dp).size(min(room - 460.dp, 156.dp)).clip(RoundedCornerShape(percent = 28))
            .background(colorResource(R.color.ic_frogus_background)),
    )
    Text(
        stringResource(R.string.welcome_beta_title, stringResource(R.string.welcome_release_label)), Modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), textAlign = TextAlign.Center,
    )
    Text(
        stringResource(R.string.welcome_beta_text), Modifier.padding(top = 8.dp, bottom = 26.dp),
        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
    )
    val card = MaterialTheme.colorScheme.cardSurface
    val rows = listOfNotNull(ContactLinks.issues, ContactLinks.channel, ContactLinks.donate)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            ContactLinks.direct.forEachIndexed { index, link ->
                SheetQuickButton(
                    link.icon, stringResource(link.title), { onOpenLink(link) }, Modifier.weight(1f).fillMaxHeight(),
                    first = index == 0, last = index == ContactLinks.direct.lastIndex, topRounded = true, joined = true, color = card,
                )
            }
        }
        rows.forEachIndexed { index, link ->
            SheetRow(
                link.icon, stringResource(link.title), { onOpenLink(link) }, last = index == rows.lastIndex,
                detail = link.subtitle?.let { stringResource(it) }, trailing = R.drawable.ic_fr_external_link, color = card,
            )
        }
    }
}

/** The question at the top, what to choose from in the middle of the room under it. */
@Composable
private fun ChoicePage(title: Int, text: Int, content: @Composable ColumnScope.(room: Dp) -> Unit) = WelcomePage(HeadThenMiddle) { room ->
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(title), Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
        )
        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Column(
        Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content(room - HeadRoom) }
}

/** Fits an ordinary phone whole; [content] hears how tall the room above the dock is. With large text or in landscape it scrolls, or a part of it could not be reached. */
@Composable
private fun WelcomePage(arrangement: Arrangement.Vertical, content: @Composable ColumnScope.(room: Dp) -> Unit) {
    val bottom = dockClearance() + 12.dp
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.TopCenter) {
        val height = maxHeight
        val room = height - bottom - 14.dp
        Column(
            Modifier.verticalScroll(rememberScrollState()).widthIn(max = 520.dp).fillMaxWidth().heightIn(min = height)
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = bottom),
            verticalArrangement = arrangement,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { content(room) }
    }
}

/** The title, a line under it, and the gap to what follows. */
private val HeadRoom = 92.dp

private object HeadThenMiddle : Arrangement.Vertical {
    override val spacing = 20.dp

    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        val gap = spacing.roundToPx()
        var y = 0
        sizes.forEachIndexed { index, size ->
            if (index == sizes.lastIndex && index > 0) y += ((totalSize - y - size) / 2).coerceAtLeast(0)
            outPositions[index] = y
            y += size + gap
        }
    }
}
