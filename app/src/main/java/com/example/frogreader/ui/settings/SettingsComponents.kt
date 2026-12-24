package com.example.frogreader.ui.settings

import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.highlightSurface
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.components.FrogSegmentedControl
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.theme.texturedBackground
import com.example.frogreader.ui.theme.cardSurface

internal val SettingsCardShape = RoundedCornerShape(22.dp)
internal val SettingsRowShape = RoundedCornerShape(22.dp)

/** A row that cannot be used right now steps back instead of switching to pale. */
@Composable
internal fun Modifier.dimmed(dimmed: Boolean): Modifier {
    val shown = animateFloatAsState(if (dimmed) 0.55f else 1f, FrogMotion.fadeAlpha, label = "dimmed")
    return graphicsLayer { alpha = shown.value }
}

@Composable
internal fun SettingsPageScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    SettingsPageFrame(title, onBack) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            content = {
                content()
                Spacer(Modifier.height(40.dp))
            },
        )
    }
}

/** The large title that folds away on scrolling. [content] brings its own scrolling, for example a lazy list. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsPageFrame(
    title: String,
    onBack: () -> Unit,
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .texturedBackground(MaterialTheme.colorScheme.surface)
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        bottomBar = bottomBar,
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 34.sp,
                            lineHeight = 40.sp,
                            letterSpacing = (-0.8).sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = frogIcon(R.drawable.ic_fr_arrow_left),
                            contentDescription = stringResource(R.string.reader_back),
                        )
                    }
                },
                // The page itself shows through, so the title and the page are one sheet of paper.
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
                scrollBehavior = scrollBehavior,
            )
        },
        content = content,
    )
}

@Composable
internal fun SettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SettingsCardShape,
        color = MaterialTheme.colorScheme.cardSurface,
        content = { Column(content = content) },
    )
}

@Composable
internal fun SettingsDivider(start: androidx.compose.ui.unit.Dp = 70.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = start),
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
internal fun SettingsNavigationRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconContainer: Color = MaterialTheme.colorScheme.highlightSurface,
    iconTint: Color = MaterialTheme.colorScheme.onHighlightSurface,
    trailing: (@Composable () -> Unit)? = null,
    showChevron: Boolean = true,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .dimmed(!enabled),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsIconCircle(icon, iconContainer, iconTint)
        Spacer(Modifier.width(16.dp))
        SettingsRowText(title, subtitle, Modifier.weight(1f))
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
        if (showChevron) {
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = frogIcon(R.drawable.ic_fr_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
internal fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val haptics = LocalFrogHaptics.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = { value ->
                    haptics.toggle(value)
                    onCheckedChange(value)
                },
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .dimmed(!enabled),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsIconCircle(
            icon = icon,
            containerColor = MaterialTheme.colorScheme.highlightSurface,
            tint = MaterialTheme.colorScheme.onHighlightSurface,
        )
        Spacer(Modifier.width(16.dp))
        SettingsRowText(title, subtitle, Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = null,
        )
    }
}

@Composable
internal fun <T> SettingsControlRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: T,
    options: List<Pair<T, String>>,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .dimmed(!enabled),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SettingsControlHeader(icon, title, subtitle)
        SettingsSegmentedControl(
            selected = selected,
            options = options,
            onSelected = onSelected,
            enabled = enabled,
        )
    }
}

@Composable
internal fun SettingsControlHeader(icon: ImageVector, title: String, subtitle: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SettingsIconCircle(
            icon = icon,
            containerColor = MaterialTheme.colorScheme.highlightSurface,
            tint = MaterialTheme.colorScheme.onHighlightSurface,
        )
        Spacer(Modifier.width(16.dp))
        SettingsRowText(title, subtitle, Modifier.weight(1f))
    }
}

@Composable
internal fun <T> SettingsSegmentedControl(
    selected: T,
    options: List<Pair<T, String>>,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val haptics = LocalFrogHaptics.current
    val colors = MaterialTheme.colorScheme
    FrogSegmentedControl(
        count = options.size,
        selectedIndex = options.indexOfFirst { it.first == selected },
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        containerColor = colors.surfaceContainer,
        indicatorColor = colors.primary,
        contentColor = colors.onSurface,
        selectedContentColor = colors.onPrimary,
        gap = 4.dp,
        onSelect = { index ->
            val value = options[index].first
            if (value != selected) {
                haptics.tick()
                onSelected(value)
            }
        },
    ) { index, _, foreground ->
        Text(
            text = options[index].second,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
            color = foreground,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
        )
    }
}

@Composable
internal fun SettingsSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.1.sp,
        ),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 8.dp, bottom = 10.dp),
    )
}

@Composable
internal fun SettingsHelper(text: String) {
    Swap(text, Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 10.dp), Alignment.TopStart) { shown ->
        Text(
            text = shown,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 16.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

internal val SettingsIconSize = 38.dp

@Composable
internal fun SettingsIconCircle(
    icon: ImageVector,
    containerColor: Color,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(SettingsIconSize)
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun SettingsRowText(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.1.sp,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Swap(subtitle, Modifier.fillMaxWidth(), Alignment.TopStart) { shown ->
            Text(
                text = shown,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
