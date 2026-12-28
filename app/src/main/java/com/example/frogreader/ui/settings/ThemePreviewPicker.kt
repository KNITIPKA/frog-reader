package com.example.frogreader.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.LightThemeDefault
import com.example.frogreader.data.model.DarkThemeDefault
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.PreviewCoverColors
import com.example.frogreader.ui.theme.appColorSchemeFor
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.displayNameRes
import com.example.frogreader.ui.theme.isDark
import com.example.frogreader.ui.theme.nearEdge
import com.example.frogreader.ui.theme.previewCovers
import com.example.frogreader.ui.theme.usesWallpaperColors
import kotlin.math.roundToInt

internal val LightThemeDefault.theme: AppTheme
    get() = when (this) {
        LightThemeDefault.LIGHT -> AppTheme.WHITE
        LightThemeDefault.BEIGE -> AppTheme.SEPIA
    }

/** How wide the pictures are two by two: alone, and between the headings and edges of the Day and Night trays. */
@Immutable
internal data class ThemePairs(val card: Dp, val cardInTray: Dp)

/** Width to height of the pictures. */
internal const val ThemePreviewShape = .68f

@Composable
internal fun ThemePreviewPicker(
    settings: AppSettings,
    effectiveTheme: AppTheme,
    onSelect: (AppTheme) -> Unit,
    onSelectLightDefault: ((LightThemeDefault) -> Unit)? = null,
    onSelectDarkDefault: ((DarkThemeDefault) -> Unit)? = null,
    enabled: Boolean = true,
    /** Two and two instead of four in a row, for a page with room for them. */
    pairs: ThemePairs? = null,
) {
    val systemPairMode = settings.followSystemTheme &&
        onSelectLightDefault != null &&
        onSelectDarkDefault != null
    val haptics = LocalFrogHaptics.current
    val dayThemes = remember { listOf(AppTheme.WHITE, AppTheme.SEPIA) }
    val nightThemes = remember { listOf(AppTheme.DUSK, AppTheme.OLED) }

    val handleTap: (AppTheme) -> Unit = { theme ->
        if (systemPairMode) {
            when (theme) {
                AppTheme.WHITE -> if (settings.lightThemeDefault != LightThemeDefault.LIGHT) {
                    haptics.tick()
                    onSelectLightDefault(LightThemeDefault.LIGHT)
                }
                AppTheme.SEPIA -> if (settings.lightThemeDefault != LightThemeDefault.BEIGE) {
                    haptics.tick()
                    onSelectLightDefault(LightThemeDefault.BEIGE)
                }
                AppTheme.DUSK -> if (settings.darkThemeDefault != DarkThemeDefault.DUSK) {
                    haptics.tick()
                    onSelectDarkDefault(DarkThemeDefault.DUSK)
                }
                AppTheme.OLED -> if (settings.darkThemeDefault != DarkThemeDefault.MIDNIGHT) {
                    haptics.tick()
                    onSelectDarkDefault(DarkThemeDefault.MIDNIGHT)
                }
            }
        } else if (theme != effectiveTheme || settings.followSystemTheme) {
            haptics.tick()
            onSelect(theme)
        }
    }

    val useRows = LocalConfiguration.current.screenWidthDp < 352 ||
        LocalDensity.current.fontScale >= 1.3f

    // One movement for the trays, the space inside them and the space between them.
    val tray = animateFloatAsState(if (systemPairMode) 1f else 0f, FrogMotion.quick(.002f), label = "themeTrays")

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val paired = pairs != null && !useRows
        if (useRows || paired) {
            Column(
                if (paired) Modifier.layout { measurable, constraints ->
                    // Along with the trays, and only measured: nothing is composed again on the way.
                    val width = lerp(pairs.card * 2 + 10.dp, pairs.cardInTray * 2 + 20.dp, tray.value).roundToPx()
                        .coerceIn(0, constraints.maxWidth)
                    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                    layout(width, placeable.height) { placeable.place(0, 0) }
                } else Modifier.widthIn(max = 460.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ThemePairTray(
                    icon = frogIcon(R.drawable.ic_fr_sun),
                    title = stringResource(R.string.settings_theme_day),
                    isLiveNow = !effectiveTheme.isDark(),
                    showTray = systemPairMode,
                    tray = tray,
                    horizontalCards = !paired,
                    themes = dayThemes,
                    settings = settings,
                    effectiveTheme = effectiveTheme,
                    onSelect = handleTap,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
                ThemePairTray(
                    icon = frogIcon(R.drawable.ic_fr_moon),
                    title = stringResource(R.string.settings_theme_night),
                    isLiveNow = effectiveTheme.isDark(),
                    showTray = systemPairMode,
                    tray = tray,
                    horizontalCards = !paired,
                    themes = nightThemes,
                    settings = settings,
                    effectiveTheme = effectiveTheme,
                    onSelect = handleTap,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Row(
                Modifier.widthIn(max = 460.dp).fillMaxWidth(),
                horizontalArrangement = remember(tray) { MovingGap(10.dp, 8.dp, tray) },
            ) {
                ThemePairTray(
                    icon = frogIcon(R.drawable.ic_fr_sun),
                    title = stringResource(R.string.settings_theme_day),
                    isLiveNow = !effectiveTheme.isDark(),
                    showTray = systemPairMode,
                    tray = tray,
                    horizontalCards = false,
                    themes = dayThemes,
                    settings = settings,
                    effectiveTheme = effectiveTheme,
                    onSelect = handleTap,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
                ThemePairTray(
                    icon = frogIcon(R.drawable.ic_fr_moon),
                    title = stringResource(R.string.settings_theme_night),
                    isLiveNow = effectiveTheme.isDark(),
                    showTray = systemPairMode,
                    tray = tray,
                    horizontalCards = false,
                    themes = nightThemes,
                    settings = settings,
                    effectiveTheme = effectiveTheme,
                    onSelect = handleTap,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * In Follow-the-system mode, wraps each pair (`Light | Beige` and `Dusk | Midnight`)
 * inside a framed `Day` / `Night` tray so both selectable defaults are unmistakable at
 * a glance without looking like clickable toggle buttons. In manual mode the tray melts
 * away cleanly to leave one uniform 4-card row.
 */
@Composable
private fun ThemePairTray(
    icon: ImageVector,
    title: String,
    isLiveNow: Boolean,
    showTray: Boolean,
    tray: State<Float>,
    horizontalCards: Boolean,
    themes: List<AppTheme>,
    settings: AppSettings,
    effectiveTheme: AppTheme,
    onSelect: (AppTheme) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val nowPillBg = lerp(scheme.cardSurface, scheme.primary, 0.14f)

    Column(
        modifier = modifier
            // Drawn, not clipped: without the tray its corners would cut the outlines of the cards.
            .drawBehind {
                drawRoundRect(scheme.cardSurface, cornerRadius = CornerRadius(20.dp.toPx()), alpha = tray.value.coerceIn(0f, 1f))
            }
            .layout { measurable, constraints ->
                val across = (7.dp * tray.value).roundToPx()
                val along = (9.dp * tray.value).roundToPx()
                val placeable = measurable.measure(constraints.offset(-2 * across, -2 * along))
                layout(placeable.width + 2 * across, placeable.height + 2 * along) { placeable.place(across, along) }
            },
    ) {
        AnimatedVisibility(
            visible = showTray,
            enter = FrogMotion.unfold(),
            exit = FrogMotion.fold(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 3.dp, end = 2.dp, bottom = 8.dp)
                    // Both trays keep the place of "Now", so their cards stand level.
                    .heightIn(min = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.weight(1f))
                androidx.compose.animation.AnimatedVisibility(isLiveNow, enter = FrogMotion.appear(), exit = FrogMotion.vanish()) {
                    Text(
                        text = stringResource(R.string.settings_theme_now),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = scheme.primary,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(nowPillBg)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
        }

        if (horizontalCards) {
            Column(
                Modifier.fillMaxWidth().selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                themes.forEach { theme ->
                    ThemePreviewOption(
                        theme = theme,
                        settings = settings,
                        effectiveTheme = effectiveTheme,
                        systemPairMode = showTray,
                        horizontal = true,
                        onSelect = onSelect,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                    )
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = remember(tray) { MovingGap(10.dp, 6.dp, tray) },
            ) {
                themes.forEach { theme ->
                    ThemePreviewOption(
                        theme = theme,
                        settings = settings,
                        effectiveTheme = effectiveTheme,
                        systemPairMode = showTray,
                        horizontal = false,
                        onSelect = onSelect,
                        modifier = Modifier.weight(1f),
                        enabled = enabled,
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemePreviewOption(
    theme: AppTheme,
    settings: AppSettings,
    effectiveTheme: AppTheme,
    systemPairMode: Boolean,
    horizontal: Boolean,
    onSelect: (AppTheme) -> Unit,
    modifier: Modifier,
    enabled: Boolean,
) {
    val hostScheme = MaterialTheme.colorScheme
    val scheme = appColorSchemeFor(theme, settings.dynamicColor)
    val selected = if (systemPairMode) {
        theme == settings.lightThemeDefault.theme || theme == settings.darkThemeDefault.theme
    } else {
        theme == effectiveTheme
    }
    val selectionState = animateFloatAsState(
        if (selected) 1f else 0f,
        FrogMotion.quick(.002f),
        label = "themePreviewSelection",
    )
    val description = stringResource(
        if (theme.usesWallpaperColors(settings.dynamicColor)) R.string.theme_preview_material_note
        else when (theme) {
            AppTheme.WHITE -> R.string.theme_preview_light_note
            AppTheme.SEPIA -> R.string.theme_preview_beige_note
            AppTheme.DUSK -> R.string.theme_preview_dusk_note
            AppTheme.OLED -> R.string.theme_preview_midnight_note
        },
    )
    val label: @Composable (Modifier) -> Unit = { labelModifier ->
        ChoiceLabel(stringResource(theme.displayNameRes), selected, selectionState, labelModifier,
            if (horizontal) nearEdge else TextAlign.Center)
    }
    val source = remember { MutableInteractionSource() }
    val optionModifier = modifier
        .pressScale(source)
        .semantics(mergeDescendants = true) { contentDescription = description }
        .selectable(
            selected = selected,
            enabled = enabled,
            interactionSource = source,
            indication = null,
            role = Role.RadioButton,
            onClick = { onSelect(theme) },
        )
    val specimen: @Composable (Modifier) -> Unit = { specimenModifier ->
        MiniLibrary(
            scheme = scheme,
            covers = scheme.previewCovers,
            columns = settings.libraryColumns.coerceIn(3, 5),
            dark = theme.isDark(),
            selected = selected,
            selectionState = selectionState,
            borderIdle = hostScheme.outlineVariant.copy(alpha = 0.55f),
            borderChosen = hostScheme.primary,
            modifier = specimenModifier,
        )
    }
    if (horizontal) {
        Row(
            optionModifier
                .clip(RoundedCornerShape(16.dp))
                .background(if (systemPairMode) Color.Transparent else hostScheme.cardSurface)
                .padding(if (systemPairMode) 4.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            specimen(Modifier.width(70.dp))
            label(Modifier.weight(1f).padding(horizontal = 14.dp))
        }
    } else {
        Column(optionModifier, horizontalAlignment = Alignment.CenterHorizontally) {
            specimen(Modifier.fillMaxWidth())
            label(Modifier.fillMaxWidth().padding(top = 7.dp))
        }
    }
}

/**
 * Pure GPU-cached Canvas miniature of the redesigned FrogReader Library:
 * flat rounded screen, top search pill, live 3/4/5-column flat cover grid,
 * cover-washed Hero card, and 3-segment Library | + | Profile bottom bar.
 *
 * Zero nested composables or subcompositions keep theme switching and column
 * changes locked to 120fps even in unoptimized debug builds.
 */
@Composable
private fun MiniLibrary(
    scheme: ColorScheme,
    covers: PreviewCoverColors,
    columns: Int,
    dark: Boolean,
    selected: Boolean,
    selectionState: State<Float>,
    borderIdle: Color,
    borderChosen: Color,
    modifier: Modifier,
) {
    Box(
        modifier = modifier
            .aspectRatio(ThemePreviewShape)
            .clearAndSetSemantics { },
    ) {
        MiniLibraryCanvas(
            scheme = scheme,
            covers = covers,
            columns = columns,
            dark = dark,
            modifier = Modifier.matchParentSize().drawnOnce(),
        )
        Spacer(Modifier.matchParentSize().drawBehind {
            drawChoiceOutline(selectionState.value, borderIdle, borderChosen, size.width / MiniUnits * MiniCorner)
        })
        ChoiceBadge(selected, Modifier.align(Alignment.TopEnd))
    }
}

/** Drawn at one size and scaled to the one it gets: the pictures change their width in every frame of the trays. */
private fun Modifier.drawnOnce() = layout { measurable, constraints ->
    val width = MiniUnits.dp.roundToPx()
    val picture = measurable.measure(Constraints.fixed(width, (width / ThemePreviewShape).roundToInt()))
    layout(constraints.maxWidth, constraints.maxHeight) {
        picture.placeWithLayer(0, 0) {
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = constraints.maxWidth / picture.width.toFloat()
            scaleY = constraints.maxHeight / picture.height.toFloat()
        }
    }
}

@Composable
private fun MiniLibraryCanvas(
    scheme: ColorScheme,
    covers: PreviewCoverColors,
    columns: Int,
    dark: Boolean,
    modifier: Modifier,
) {
    val tilePalette = remember(covers) {
        listOf(
            covers.first,
            covers.second,
            covers.third,
            covers.featured,
            lerp(covers.second, covers.third, 0.45f),
            lerp(covers.first, covers.featured, 0.40f),
        )
    }
    Spacer(
        modifier = modifier
            .drawWithCache {
                val u = size.width / MiniUnits
                val cardR = u * MiniCorner
                val padX = u * 8f
                val padTop = u * 9f
                val padBottom = u * 8f
                val innerW = (size.width - padX * 2f).coerceAtLeast(1f)

                val surfaceColor = scheme.surface
                val card = scheme.cardSurface
                val placeholder = lerp(card, scheme.onSurface, if (dark) 0.24f else 0.13f)
                val activeSegment = lerp(card, scheme.primary, 0.16f)
                val gearDot = scheme.primary.copy(alpha = 0.80f)
                val heroTitleColor = scheme.onSurface.copy(alpha = 0.78f)
                val heroSubColor = scheme.onSurfaceVariant.copy(alpha = 0.52f)
                val heroPctColor = lerp(scheme.onSurfaceVariant, covers.featured, 0.30f)
                val inactiveTabColor = scheme.onSurfaceVariant.copy(alpha = 0.50f)

                // 1. Top search pill
                val searchY = padTop
                val searchH = u * 13f
                val searchR = searchH * 0.5f

                // 4. Bottom 3-segment dock bar (cached asymmetric corner paths)
                val barH = u * 16f
                val barY = size.height - padBottom - barH
                val segGap = u * 2f
                val centerW = u * 16f
                val sideW = ((innerW - centerW - segGap * 2f) * 0.5f).coerceAtLeast(1f)
                val outerSegR = CornerRadius(u * 6f)
                val innerSegR = CornerRadius(u * 2.5f)
                val leftSegPath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = padX,
                            top = barY,
                            right = padX + sideW,
                            bottom = barY + barH,
                            topLeftCornerRadius = outerSegR,
                            bottomLeftCornerRadius = outerSegR,
                            topRightCornerRadius = innerSegR,
                            bottomRightCornerRadius = innerSegR,
                        ),
                    )
                }
                val centerX = padX + sideW + segGap
                val rightX = centerX + centerW + segGap
                val rightSegPath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = rightX,
                            top = barY,
                            right = rightX + sideW,
                            bottom = barY + barH,
                            topLeftCornerRadius = innerSegR,
                            bottomLeftCornerRadius = innerSegR,
                            topRightCornerRadius = outerSegR,
                            bottomRightCornerRadius = outerSegR,
                        ),
                    )
                }

                // 3. Floating Hero card with cover wash
                val heroH = u * 21f
                val heroY = barY - u * 3f - heroH
                val heroR = u * 6f
                val heroWash = Brush.horizontalGradient(
                    0.00f to covers.featured.copy(alpha = if (dark) 0.36f else 0.28f),
                    0.55f to covers.featured.copy(alpha = if (dark) 0.12f else 0.08f),
                    0.82f to Color.Transparent,
                    startX = padX,
                    endX = padX + innerW,
                )

                // 2. Flat live book cover grid preserving authentic ~2:3 book proportions
                // Only whole rows: 2 for 3 and 4 columns, 3 for 5.
                val gridTop = searchY + searchH + u * 5.5f
                val gridBottom = heroY - u * 5.5f
                val availGridH = (gridBottom - gridTop).coerceAtLeast(1f)
                val colGap = when (columns) {
                    3 -> u * 4.5f
                    4 -> u * 3.5f
                    else -> u * 2.5f
                }
                val rowGap = when (columns) {
                    3 -> u * 4.5f
                    4 -> u * 6f
                    else -> u * 4.2f
                }
                val tileW = ((innerW - colGap * (columns - 1)) / columns).coerceAtLeast(1f)
                val tileH = when (columns) {
                    3 -> minOf(tileW * 1.42f, (availGridH - rowGap) * 0.5f)
                    4 -> tileW * 1.65f
                    else -> tileW * 1.43f
                }.coerceAtLeast(1f)
                val gridRows = if (columns == 5) 3 else 2
                // What is left over goes above and below equally.
                val firstRow = gridTop + ((availGridH - gridRows * tileH - (gridRows - 1) * rowGap) * 0.5f).coerceAtLeast(0f)
                val tileR = when (columns) {
                    3 -> u * 5f
                    4 -> u * 4f
                    else -> u * 3f
                }

                onDrawBehind {
                    // Screen canvas
                    drawRoundRect(
                        color = surfaceColor,
                        cornerRadius = CornerRadius(cardR, cardR),
                    )

                    // Search bar
                    drawRoundRect(
                        color = card,
                        topLeft = Offset(padX, searchY),
                        size = Size(innerW, searchH),
                        cornerRadius = CornerRadius(searchR, searchR),
                    )
                    val searchMidY = searchY + searchR
                    drawCircle(
                        color = placeholder,
                        radius = u * 2.1f,
                        center = Offset(padX + u * 6.5f, searchMidY),
                    )
                    drawRoundRect(
                        color = placeholder,
                        topLeft = Offset(padX + u * 11.5f, searchMidY - u * 1.4f),
                        size = Size(u * 34f, u * 2.8f),
                        cornerRadius = CornerRadius(u * 1.4f, u * 1.4f),
                    )
                    drawCircle(
                        color = gearDot,
                        radius = u * 2.1f,
                        center = Offset(padX + innerW - u * 6.5f, searchMidY),
                    )

                    // Flat cover grid clipped cleanly above the Hero dock
                    clipRect(
                        left = padX,
                        top = gridTop,
                        right = padX + innerW,
                        bottom = gridBottom,
                    ) {
                        for (row in 0 until gridRows) {
                            val y = firstRow + row * (tileH + rowGap)
                            for (col in 0 until columns) {
                                val x = padX + col * (tileW + colGap)
                                drawRoundRect(
                                    color = tilePalette[(row * 3 + col) % tilePalette.size],
                                    topLeft = Offset(x, y),
                                    size = Size(tileW, tileH),
                                    cornerRadius = CornerRadius(tileR, tileR),
                                )
                            }
                        }
                    }

                    // Floating Hero card
                    drawRoundRect(
                        color = card,
                        topLeft = Offset(padX, heroY),
                        size = Size(innerW, heroH),
                        cornerRadius = CornerRadius(heroR, heroR),
                    )
                    drawRoundRect(
                        brush = heroWash,
                        topLeft = Offset(padX, heroY),
                        size = Size(innerW, heroH),
                        cornerRadius = CornerRadius(heroR, heroR),
                    )
                    val coverX = padX + u * 4.5f
                    val coverY = heroY + u * 3.5f
                    val coverW = u * 9.5f
                    val coverH = heroH - u * 7f
                    drawRoundRect(
                        color = covers.featured,
                        topLeft = Offset(coverX, coverY),
                        size = Size(coverW, coverH),
                        cornerRadius = CornerRadius(u * 2.2f, u * 2.2f),
                    )
                    val textX = coverX + coverW + u * 4f
                    drawRoundRect(
                        color = heroTitleColor,
                        topLeft = Offset(textX, heroY + u * 6.3f),
                        size = Size(innerW * 0.40f, u * 2.8f),
                        cornerRadius = CornerRadius(u * 1.4f, u * 1.4f),
                    )
                    drawRoundRect(
                        color = heroSubColor,
                        topLeft = Offset(textX, heroY + u * 11.6f),
                        size = Size(innerW * 0.25f, u * 2.2f),
                        cornerRadius = CornerRadius(u * 1.1f, u * 1.1f),
                    )
                    drawRoundRect(
                        color = heroPctColor,
                        topLeft = Offset(padX + innerW - u * 15f, heroY + heroH * 0.5f - u * 2.1f),
                        size = Size(u * 10.5f, u * 4.2f),
                        cornerRadius = CornerRadius(u * 2f, u * 2f),
                    )

                    // 3-segment bottom bar
                    drawPath(path = leftSegPath, color = activeSegment)
                    val barMidY = barY + barH * 0.5f
                    drawRoundRect(
                        color = scheme.primary,
                        topLeft = Offset(padX + (sideW - u * 14f) * 0.5f, barMidY - u * 1.6f),
                        size = Size(u * 14f, u * 3.2f),
                        cornerRadius = CornerRadius(u * 1.6f, u * 1.6f),
                    )
                    drawRoundRect(
                        color = card,
                        topLeft = Offset(centerX, barY),
                        size = Size(centerW, barH),
                        cornerRadius = innerSegR,
                    )
                    val plusCenterX = centerX + centerW * 0.5f
                    drawRoundRect(
                        color = scheme.primary,
                        topLeft = Offset(plusCenterX - u * 3.4f, barMidY - u * 0.9f),
                        size = Size(u * 6.8f, u * 1.8f),
                        cornerRadius = CornerRadius(u * 0.9f, u * 0.9f),
                    )
                    drawRoundRect(
                        color = scheme.primary,
                        topLeft = Offset(plusCenterX - u * 0.9f, barMidY - u * 3.4f),
                        size = Size(u * 1.8f, u * 6.8f),
                        cornerRadius = CornerRadius(u * 0.9f, u * 0.9f),
                    )
                    drawPath(path = rightSegPath, color = card)
                    drawRoundRect(
                        color = inactiveTabColor,
                        topLeft = Offset(rightX + (sideW - u * 11f) * 0.5f, barMidY - u * 1.5f),
                        size = Size(u * 11f, u * 3f),
                        cornerRadius = CornerRadius(u * 1.5f, u * 1.5f),
                    )
                }
            },
    )
}

/** The width of the picture and its corner, in its own units. */
private const val MiniUnits = 114f
private const val MiniCorner = 15f

/** The outline of a pictured choice, [chosen] from 0 to 1. Read while drawing. */
internal fun DrawScope.drawChoiceOutline(chosen: Float, idle: Color, active: Color, corner: Float) {
    val stroke = (1.dp + 1.25.dp * chosen).toPx()
    drawRoundRect(
        color = lerp(idle, active, chosen.coerceIn(0f, 1f)),
        topLeft = Offset(stroke / 2, stroke / 2),
        size = Size((size.width - stroke).coerceAtLeast(0f), (size.height - stroke).coerceAtLeast(0f)),
        cornerRadius = CornerRadius((corner - stroke / 2).coerceAtLeast(0f)),
        style = Stroke(stroke),
    )
}

@Composable
internal fun ChoiceBadge(selected: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    AnimatedVisibility(selected, modifier.padding(5.dp), enter = FrogMotion.appear(), exit = FrogMotion.vanish()) {
        Box(Modifier.size(18.dp).background(scheme.primary, CircleShape), Alignment.Center) {
            Icon(frogIcon(R.drawable.ic_fr_check), null, Modifier.size(11.dp), tint = scheme.onPrimary)
        }
    }
}

@Composable
internal fun ChoiceLabel(
    text: String, selected: Boolean, chosen: State<Float>, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Center,
) {
    val scheme = MaterialTheme.colorScheme
    BasicText(
        text = text,
        modifier = if (align == TextAlign.Center) modifier.setOnce() else modifier,
        style = MaterialTheme.typography.labelLarge.copy(
            fontSize = 12.5.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, textAlign = align,
        ),
        // From the choice, not animated by itself: the host theme may be changing its colors right now. Read while drawing.
        color = { lerp(scheme.onSurfaceVariant, scheme.primary, chosen.value.coerceIn(0f, 1f)) },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** A line in the middle of a width that may be moving: while it fits, it is only moved along and not set again. */
private fun Modifier.setOnce() = layout { measurable, constraints ->
    val fits = measurable.maxIntrinsicWidth(constraints.maxHeight) <= constraints.maxWidth
    val line = measurable.measure(constraints.copy(minWidth = 0, maxWidth = if (fits) Constraints.Infinity else constraints.maxWidth))
    val width = maxOf(line.width, constraints.minWidth)
    layout(width, line.height) { line.place((width - line.width) / 2, 0) }
}

/** A gap between two sizes, read while measuring: nothing is composed again as it moves. */
private class MovingGap(private val from: Dp, private val to: Dp, private val progress: State<Float>) : Arrangement.Horizontal {
    override val spacing: Dp get() = lerp(from, to, progress.value)

    override fun Density.arrange(totalSize: Int, sizes: IntArray, layoutDirection: LayoutDirection, outPositions: IntArray) =
        with(Arrangement.spacedBy(spacing)) { arrange(totalSize, sizes, layoutDirection, outPositions) }
}
