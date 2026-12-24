package com.example.frogreader.ui.settings

import android.os.Build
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
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.theme.appColorSchemeFor
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.displayNameRes
import com.example.frogreader.ui.theme.supportsWallpaperColors

/**
 * Shared automatic theme toggles for Settings and first-launch setup.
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
    // With system switching on, day and night can differ in whether they take the wallpaper.
    val themes = if (settings.followSystemTheme) listOf(settings.lightThemeDefault.theme, settings.darkThemeDefault.theme)
        else listOf(settings.theme)
    val (painted, own) = themes.partition { it.supportsWallpaperColors }
    val showDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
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
        ThemeToggleCard(
            shape = firstShape,
            icon = frogIcon(R.drawable.ic_fr_sun_moon),
            title = stringResource(R.string.settings_follow_system),
            subtitle = if (settings.followSystemTheme) {
                stringResource(
                    R.string.settings_follow_system_pair_subtitle,
                    stringResource(settings.lightThemeDefault.theme.displayNameRes),
                    stringResource(settings.darkThemeDefault.theme.displayNameRes),
                )
            } else {
                stringResource(
                    R.string.settings_follow_system_off_subtitle,
                    stringResource(settings.theme.displayNameRes),
                )
            },
            checked = settings.followSystemTheme,
            onCheckedChange = { followSystem ->
                onUpdate { it.copy(followSystemTheme = followSystem) }
            },
            enabled = enabled,
        )

        if (showDynamic) {
            ThemeToggleCard(
                shape = RoundedCornerShape(6.dp),
                icon = frogIcon(R.drawable.ic_fr_pipette),
                title = stringResource(R.string.settings_dynamic_color),
                subtitle = when {
                    own.isEmpty() -> stringResource(R.string.settings_dynamic_color_subtitle)
                    own.size == 1 -> stringResource(R.string.settings_dynamic_color_other, stringResource(own.first().displayNameRes))
                    else -> stringResource(R.string.settings_dynamic_color_neither)
                },
                // Nothing to turn on here: a live switch without any effect looks broken. The choice itself is kept.
                available = painted.isNotEmpty(),
                checked = settings.dynamicColor && painted.isNotEmpty(),
                onCheckedChange = { dynamicColor ->
                    onUpdate { it.copy(dynamicColor = dynamicColor) }
                },
                enabled = enabled,
                extra = { WallpaperThemes(settings.dynamicColor) },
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

@Composable
private fun ThemeToggleCard(
    shape: Shape,
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean,
    available: Boolean = true,
    extra: (@Composable () -> Unit)? = null,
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        // Only the icon and the switch go quiet: the words explain why and stay readable.
        Box(Modifier.dimmed(!available)) { SettingsIconCircle(icon, scheme.highlightSurface, scheme.onHighlightSurface) }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 15.5.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = scheme.onSurface,
            )
            Swap(subtitle, Modifier.fillMaxWidth(), Alignment.TopStart) { shown ->
                Text(
                    text = shown,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                    ),
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            enabled = enabled && available,
            onCheckedChange = null,
        )
        }
        // Under the words, so the icon and the switch stay level with the title like in every other row.
        extra?.let { Box(Modifier.padding(start = SettingsIconSize + 14.dp)) { it() } }
    }
}

/** Names the themes that take the wallpaper as things of their own, so they are not read as part of a sentence. */
@Composable
private fun WallpaperThemes(dynamicColor: Boolean) {
    val style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp)
    FlowRow(
        Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.settings_dynamic_color_works_in), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppTheme.entries.filter { it.supportsWallpaperColors }.forEach { theme ->
            Row(
                Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.cardInsetSurface).padding(start = 5.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ThemeSwatch(appColorSchemeFor(theme, dynamicColor), 16.dp)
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
