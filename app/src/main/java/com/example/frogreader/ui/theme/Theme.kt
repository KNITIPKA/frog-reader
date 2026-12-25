package com.example.frogreader.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.example.frogreader.data.AppTheme
import com.example.frogreader.ui.motion.FrogMotionScheme

/**
 * App-wide theme: Material 3 Expressive with the app's own motion, see docs/motion.md. The reader passes its own.
 *
 * The fixed Light palette uses clean neutral surfaces and a forest accent; see
 * docs/light-theme.md for role assignments. On Android 12+, Material You can paint
 * Light and Midnight; Beige and Dusk always keep their own palettes, see
 * [usesWallpaperColors]. docs/beige-theme.md has the contrast contract of Beige.
 *
 * Hex literals live ONLY in this file — composables read
 * `MaterialTheme.colorScheme.*` or [LocalFrogColors].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FrogReaderTheme(
    theme: AppTheme,
    dynamicColor: Boolean = false,
    backgroundTexture: Boolean = false,
    typography: Typography = FrogTypography,
    motionScheme: MotionScheme = FrogMotionScheme,
    content: @Composable () -> Unit,
) {
    val colorScheme = appColorSchemeFor(theme, dynamicColor)
    val extras = frogColorsFor(theme, colorScheme, dynamicColor)

    CompositionLocalProvider(
        LocalFrogColors provides extras,
        LocalTexture provides rememberTexture(theme, backgroundTexture),
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = motionScheme,
            typography = typography.sided(),
            content = content,
        )
    }
}

/**
 * Material You is offered only where it suits the theme. Beige and Dusk are defined by their own
 * colors, so they keep them whatever the switch says.
 */
val AppTheme.supportsWallpaperColors: Boolean get() = this == AppTheme.WHITE || this == AppTheme.OLED

/** Whether this theme is really painted from the wallpaper now. The one place that decides it. */
fun AppTheme.usesWallpaperColors(dynamicColor: Boolean): Boolean =
    dynamicColor && supportsWallpaperColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** The palette of the app itself, with wallpaper colors where [usesWallpaperColors] allows them. */
@Composable
fun appColorSchemeFor(theme: AppTheme, dynamicColor: Boolean): ColorScheme {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(theme, dynamicColor, context, configuration) { appColorScheme(context, theme, dynamicColor) }
}

/** The same outside composition: the window is painted before the first frame. */
fun appColorScheme(context: Context, theme: AppTheme, dynamicColor: Boolean): ColorScheme {
    val wallpaper = when {
        !theme.usesWallpaperColors(dynamicColor) || Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> null
        theme.isDark() -> dynamicDarkColorScheme(context)
        else -> dynamicLightColorScheme(context)
    }
    return resolveAppColorScheme(theme, wallpaper)
}

internal fun resolveAppColorScheme(theme: AppTheme, wallpaper: ColorScheme?): ColorScheme = when {
    wallpaper == null || !theme.supportsWallpaperColors -> colorSchemeFor(theme)
    theme == AppTheme.OLED -> wallpaper.onBlack()
    else -> wallpaper
}

/** The system's dark palette is grey. Midnight stays black, and its cards are as quiet as in the fixed palette. */
private fun ColorScheme.onBlack(): ColorScheme {
    fun Color.dim(part: Float) = lerp(Color.Black, this, part)
    return copy(
        // Fills whole folders and buttons, too loud on black as it comes.
        primaryContainer = primaryContainer.dim(.8f),
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceContainerLowest = surfaceContainer.dim(.7f),
        surfaceContainerLow = surfaceContainerLow.dim(.6f),
        surfaceContainer = surfaceContainer.dim(.7f),
        surfaceContainerHigh = surfaceContainerHigh.dim(.8f),
        surfaceContainerHighest = surfaceContainerHighest.dim(.85f),
    )
}

/** True when the theme needs light status-bar icons. */
fun AppTheme.isDark(): Boolean = this == AppTheme.OLED || this == AppTheme.DUSK

/**
 * The palette of a theme that is not necessarily the active one. Needed by the
 * reader, which paints its page from these roles and also previews the
 * themes side by side in its settings sheet — so it cannot just read the
 * ambient `MaterialTheme.colorScheme`.
 */
fun colorSchemeFor(theme: AppTheme): ColorScheme = when (theme) {
    AppTheme.WHITE -> LightColorScheme
    AppTheme.SEPIA -> BeigeColorScheme
    AppTheme.DUSK -> DuskColorScheme
    AppTheme.OLED -> MidnightColorScheme
}

/** The name shown in the theme picker — the stored enum names never change. */
val AppTheme.displayNameRes: Int
    get() = when (this) {
        AppTheme.WHITE -> com.example.frogreader.R.string.theme_light
        AppTheme.SEPIA -> com.example.frogreader.R.string.theme_beige
        AppTheme.DUSK -> com.example.frogreader.R.string.theme_dusk
        AppTheme.OLED -> com.example.frogreader.R.string.theme_midnight
    }

val AppTheme.descriptionRes: Int
    get() = when (this) {
        AppTheme.WHITE -> com.example.frogreader.R.string.theme_light_note
        AppTheme.SEPIA -> com.example.frogreader.R.string.theme_beige_note
        AppTheme.DUSK -> com.example.frogreader.R.string.theme_dusk_note
        AppTheme.OLED -> com.example.frogreader.R.string.theme_midnight_note
    }

/** The two halves of the 44dp swatch in the theme picker: surface / accent. */
val AppTheme.swatch: Pair<Color, Color>
    get() = colorSchemeFor(this).let { it.surface to it.primary }

/** Reading paper is stable even when app surfaces are redesigned. */
val AppTheme.readingPageBackground: Color
    get() = when (this) {
        AppTheme.WHITE -> Color.White
        AppTheme.SEPIA -> Color(0xFFF3E7D2)
        AppTheme.DUSK -> DuskPage
        AppTheme.OLED -> Color.Black
    }

/** Reading ink follows the page theme, independently of Material You. */
val AppTheme.readingPageText: Color
    get() = if (this == AppTheme.DUSK) Color(0xFFC8C8C8) else colorSchemeFor(this).onSurface

/**
 * Text laid over cover artwork, and the veil under it. The same in every
 * palette: what they sit on is the picture, not the theme, so a light theme's
 * dark ink would vanish into a dark cover just as often as it would not.
 */
val CoverCaptionInk = Color(0xFFFFFFFF)

val CoverCaptionScrim = Color(0xFF060908)

// ------------------------------------------------------------ extra colors
