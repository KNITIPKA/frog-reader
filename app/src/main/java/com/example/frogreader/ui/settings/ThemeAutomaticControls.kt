package com.example.frogreader.ui.settings

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.AppTheme
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.rememberLast
import com.example.frogreader.ui.theme.appColorSchemeFor
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.displayNameRes
import com.example.frogreader.ui.theme.supportsWallpaperColors

/**
 * The automatic theme toggles of Settings. First-launch setup takes [FollowSystemCard] and [WallpaperColorsCard] of them.
 *
 * Uses flat M3 Expressive segmented cards (`cardSurface` with `3.dp` gaps)
 * matching the redesigned Library and Profile surfaces. When Follow the system
 * is enabled, Day & Night defaults are selected directly on [ThemePreviewPicker]
 * above and summarized live in the subtitle here.
 */
@Composable
internal fun ThemeAutomaticControls(
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val firstShape = RoundedCornerShape(
        topStart = 22.dp,
        topEnd = 22.dp,
        bottomStart = 6.dp,
        bottomEnd = 6.dp,
    )
    val lastShape = RoundedCornerShape(
        topStart = 6.dp,
        topEnd = 6.dp,
        bottomStart = 22.dp,
        bottomEnd = 22.dp,
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        FollowSystemCard(
            settings = settings,
            onChange = { followSystem -> onUpdate { it.copy(followSystemTheme = followSystem) } },
            shape = firstShape,
            enabled = enabled,
        )

        if (WallpaperColorsExist) {
            WallpaperColorsCard(
                settings = settings,
                onChange = { dynamicColor -> onUpdate { it.copy(dynamicColor = dynamicColor) } },
                shape = RoundedCornerShape(6.dp),
                enabled = enabled,
            )
        }
        ThemeToggleCard(
            shape = lastShape,
            icon = frogIcon(R.drawable.ic_fr_grip),
            title = stringResource(R.string.settings_texture),
            subtitle = stringResource(R.string.settings_texture_hint),
            checked = settings.backgroundTexture,
            onCheckedChange = { checked -> onUpdate { it.copy(backgroundTexture = checked) } },
            enabled = enabled,
        )
    }
}

/** Follow the system, with the pair it switches between named under it. */
@Composable
internal fun FollowSystemCard(
    settings: AppSettings,
    onChange: (Boolean) -> Unit,
    shape: Shape,
    enabled: Boolean = true,
) = ThemeToggleCard(
    shape = shape,
    icon = frogIcon(R.drawable.ic_fr_sun_moon),
    title = stringResource(R.string.settings_follow_system),
    subtitle = if (settings.followSystemTheme) {
        stringResource(
            R.string.settings_follow_system_pair_subtitle,
            stringResource(settings.lightThemeDefault.theme.displayNameRes),
            stringResource(settings.darkThemeDefault.theme.displayNameRes),
        )
    } else {
        stringResource(R.string.settings_follow_system_off_subtitle, stringResource(settings.theme.displayNameRes))
    },
    checked = settings.followSystemTheme,
    onCheckedChange = onChange,
    enabled = enabled,
)

/** Android gives the colours of the wallpaper away since 12. */
internal val WallpaperColorsExist get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Colours from the wallpaper. Where a chosen theme keeps its own, the card names the ones that take them, and with
 * nothing to turn on it has no switch at all: a grey one looked broken.
 */
@Composable
internal fun WallpaperColorsCard(
    settings: AppSettings,
    onChange: (Boolean) -> Unit,
    shape: Shape,
    enabled: Boolean = true,
) {
    // With system switching on, day and night can differ in whether they take the wallpaper.
    val themes = if (settings.followSystemTheme) listOf(settings.lightThemeDefault.theme, settings.darkThemeDefault.theme)
        else listOf(settings.theme)
    val (painted, own) = themes.partition { it.supportsWallpaperColors }
    ThemeToggleCard(
        shape = shape,
        icon = frogIcon(R.drawable.ic_fr_pipette),
        title = stringResource(R.string.settings_dynamic_color),
        subtitle = stringResource(R.string.settings_dynamic_color_subtitle),
        onlyIn = if (own.isEmpty()) null else OnlyIn(painted.ifEmpty { AppTheme.entries.filter { it.supportsWallpaperColors } }, settings.dynamicColor),
        // The choice itself is kept for the themes that take it.
        available = painted.isNotEmpty(),
        checked = settings.dynamicColor && painted.isNotEmpty(),
        onCheckedChange = onChange,
        enabled = enabled,
    )
}

/** A switch on a card of its own. The themes it is [onlyIn] stand in for the subtitle; without being [available] it has no switch. */
@Composable
internal fun ThemeToggleCard(
    shape: Shape,
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean,
    available: Boolean = true,
    onlyIn: OnlyIn? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalFrogHaptics.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.cardSurface)
            .toggleable(
                value = checked,
                enabled = enabled && available,
                role = Role.Switch,
                onValueChange = { value ->
                    haptics.toggle(value)
                    onCheckedChange(value)
                },
            )
            .heightIn(min = 70.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .dimmed(!enabled),
        verticalArrangement = Arrangement.Center,
    ) {
        // The switch lies over the row: the words keep their place and width when it goes.
        Box(contentAlignment = Alignment.CenterEnd) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                // Only the icon goes quiet: the words explain why and stay readable.
                Box(Modifier.dimmed(!available)) { SettingsIconCircle(icon, scheme.highlightSurface, scheme.onHighlightSurface) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        modifier = Modifier.padding(end = SwitchRoom),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.5.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = scheme.onSurface,
                    )
                    // As tall as the names of the themes, so the card is one size with them and without.
                    val line = with(LocalDensity.current) { 16.sp.toDp() } + ThemeNamePadding * 2
                    Swap(Note(subtitle, onlyIn, available), Modifier.fillMaxWidth().heightIn(min = line), Alignment.CenterStart) { note ->
                        val room = Modifier.fillMaxWidth().padding(end = if (note.besideSwitch) SwitchRoom else 0.dp)
                        if (note.onlyIn != null) WallpaperThemes(note.onlyIn, room) else Text(
                            text = note.words,
                            modifier = room,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                            ),
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
            CardSwitch(checked, enabled, available)
        }
    }
}

@Composable
private fun CardSwitch(checked: Boolean, enabled: Boolean, available: Boolean) {
    // Leaves as it was, without turning itself off on the way.
    val shown = rememberLast(checked.takeIf { available }) ?: checked
    AnimatedVisibility(available, enter = FrogMotion.appear(), exit = FrogMotion.vanish()) {
        Switch(checked = shown, enabled = enabled, onCheckedChange = null)
    }
}

/** What stands under the title of a [ThemeToggleCard]. */
private data class Note(val words: String, val onlyIn: OnlyIn?, val besideSwitch: Boolean)

/** The [themes] a switch has an effect in, and whether their colours come from the wallpaper now. */
internal data class OnlyIn(val themes: List<AppTheme>, val dynamicColor: Boolean)

/** The switch and the gap before it. */
private val SwitchRoom = 66.dp
private val ThemeNamePadding = 2.dp

/** Names the themes that take the wallpaper as things of their own, in the colours their pictures have, so they are not read as part of a sentence. */
@Composable
private fun WallpaperThemes(onlyIn: OnlyIn, modifier: Modifier) {
    val style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp)
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.settings_dynamic_color_only_in), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        onlyIn.themes.forEach { theme ->
            Row(
                Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.cardInsetSurface).padding(start = 3.dp, end = 9.dp, top = ThemeNamePadding, bottom = ThemeNamePadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ThemeSwatch(appColorSchemeFor(theme, onlyIn.dynamicColor), 14.dp)
                Text(stringResource(theme.displayNameRes), style = style, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** A theme as a small disc: its page and its accent. */
@Composable
internal fun ThemeSwatch(scheme: ColorScheme, size: Dp) {
    Row(Modifier.size(size).clip(CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)) {
        Box(Modifier.weight(1f).fillMaxHeight().background(scheme.surface))
        Box(Modifier.weight(1f).fillMaxHeight().background(scheme.primary))
    }
}
