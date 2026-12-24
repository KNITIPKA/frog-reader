package com.example.frogreader.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.LightThemeDefault
import com.example.frogreader.data.effectiveTheme
import com.example.frogreader.data.model.DarkThemeDefault
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.theme.animatedColorScheme
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.usesWallpaperColors
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.highlightSurface

@Composable
internal fun ThemeSettingsPage(
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onBack: () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val effectiveTheme = settings.effectiveTheme(systemDark)
    val onSelectTheme = remember(onUpdate) {
        { theme: AppTheme ->
            onUpdate { current -> current.copy(theme = theme, followSystemTheme = false) }
        }
    }
    val onSelectLightDefault = remember(onUpdate) {
        { lightDefault: LightThemeDefault ->
            onUpdate { current -> current.copy(lightThemeDefault = lightDefault) }
        }
    }
    val onSelectDarkDefault = remember(onUpdate) {
        { darkDefault: DarkThemeDefault ->
            onUpdate { current -> current.copy(darkThemeDefault = darkDefault) }
        }
    }

    MaterialTheme(colorScheme = animatedColorScheme(MaterialTheme.colorScheme)) {
        SettingsPageScaffold(
            title = stringResource(R.string.settings_theme_title),
            onBack = onBack,
        ) {
            Swap(settings.followSystemTheme, Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 14.dp), Alignment.TopStart) { following ->
                Text(
                    text = stringResource(
                        if (following) R.string.settings_theme_subtitle_system else R.string.settings_theme_subtitle,
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ThemePreviewPicker(
                settings = settings,
                effectiveTheme = effectiveTheme,
                onSelect = onSelectTheme,
                onSelectLightDefault = onSelectLightDefault,
                onSelectDarkDefault = onSelectDarkDefault,
            )

            Spacer(Modifier.height(18.dp))
            BooksPerRowCard(
                selected = settings.libraryColumns.coerceIn(3, 5),
                onSelected = { count -> onUpdate { it.copy(libraryColumns = count) } },
            )

            Spacer(Modifier.height(20.dp))
            SettingsSectionLabel(stringResource(R.string.fr_density))
            ListDensityPicker(
                compact = settings.compactList,
                onSelect = { compact -> onUpdate { it.copy(compactList = compact) } },
            )
            Spacer(Modifier.height(20.dp))
            SettingsSectionLabel(stringResource(R.string.settings_theme_automatic))
            ThemeAutomaticControls(settings = settings, onUpdate = onUpdate)

            SettingsHelper(
                when {
                    settings.followSystemTheme -> {
                        stringResource(R.string.settings_theme_helper_system_cards)
                    }
                    effectiveTheme.usesWallpaperColors(settings.dynamicColor) -> {
                        stringResource(R.string.settings_theme_helper_dynamic)
                    }
                    else -> {
                        stringResource(R.string.settings_theme_helper_manual)
                    }
                },
            )
        }
    }
}

/**
 * Compact `Books per row` card matching [ThemeAutomaticControls] geometry,
 * pairing a rounded-square grid icon tile with a smooth spring-sliding `3 | 4 | 5` pill.
 */
@Composable
private fun BooksPerRowCard(
    selected: Int,
    onSelected: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val stackControl = LocalDensity.current.fontScale >= 1.3f ||
        LocalConfiguration.current.screenWidthDp < 340

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(scheme.cardSurface)
            .heightIn(min = 70.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SettingsIconCircle(frogIcon(R.drawable.ic_fr_layout_grid), scheme.highlightSurface, scheme.onHighlightSurface)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.library_columns),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 15.5.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = scheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.library_columns_subtitle),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                    ),
                    color = scheme.onSurfaceVariant,
                )
            }
            if (!stackControl) {
                BooksPerRowPill(
                    selected = selected,
                    onSelected = onSelected,
                    modifier = Modifier.width(118.dp),
                )
            }
        }
        if (stackControl) {
            BooksPerRowPill(
                selected = selected,
                onSelected = onSelected,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun BooksPerRowPill(
    selected: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalFrogHaptics.current
    val options = remember { listOf(3, 4, 5) }
    val selectedIndex = options.indexOf(selected).coerceAtLeast(0)
    val thumbIndex = animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = FrogMotion.quick(.002f),
        label = "booksPerRowThumb",
    )

    Row(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(scheme.cardInsetSurface)
            .padding(3.dp)
            .drawBehind {
                val count = options.size
                val segW = size.width / count
                val visualIndex = if (layoutDirection == LayoutDirection.Rtl) {
                    (count - 1) - thumbIndex.value
                } else {
                    thumbIndex.value
                }
                val r = 10.dp.toPx()
                drawRoundRect(
                    color = scheme.primary,
                    topLeft = Offset(segW * visualIndex, 0f),
                    size = Size(segW, size.height),
                    cornerRadius = CornerRadius(r, r),
                )
            }
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { count ->
            val isSelected = count == selected
            val chosen = animateFloatAsState(if (isSelected) 1f else 0f, FrogMotion.fadeAlpha, label = "booksPerRowNum")
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .selectable(
                        selected = isSelected,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.RadioButton,
                        onClick = {
                            if (!isSelected) {
                                haptics.tick()
                                onSelected(count)
                            }
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    ),
                    color = lerp(scheme.onSurfaceVariant, scheme.onPrimary, chosen.value),
                )
            }
        }
    }
}
