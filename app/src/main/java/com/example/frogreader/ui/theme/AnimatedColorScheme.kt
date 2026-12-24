package com.example.frogreader.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import com.example.frogreader.ui.motion.FrogMotion

/**
 * Keeps the theme settings page in place while its palette changes, including rapid retargets.
 *
 * Uses a single [Animatable] driving fast sRGB interpolation instead of 48 independent
 * `Transition.animateColor` animations, avoiding per-frame Oklab conversion spikes in debug builds
 * and returning [target] directly with zero allocations once settled.
 */
@Composable
internal fun animatedColorScheme(target: ColorScheme): ColorScheme {
    var fromScheme by remember { mutableStateOf(target) }
    var toScheme by remember { mutableStateOf(target) }
    var activeTarget by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }

    if (target != toScheme) {
        val liveFraction = if (activeTarget == toScheme) progress.value else 0f
        val current = if (liveFraction >= 1f || fromScheme == toScheme) {
            toScheme
        } else {
            lerpColorScheme(fromScheme, toScheme, liveFraction)
        }
        fromScheme = current
        toScheme = target
    }

    LaunchedEffect(toScheme) {
        if (fromScheme != toScheme) {
            progress.snapTo(0f)
            activeTarget = toScheme
            progress.animateTo(
                targetValue = 1f,
                animationSpec = FrogMotion.move(.002f),
            )
            fromScheme = toScheme
        } else {
            activeTarget = toScheme
        }
    }

    val fraction = if (activeTarget == toScheme) progress.value else 0f
    return when {
        fromScheme == toScheme || fraction >= 1f -> toScheme
        fraction <= 0f -> fromScheme
        else -> lerpColorScheme(fromScheme, toScheme, fraction)
    }
}

internal fun fastLerp(start: Color, stop: Color, fraction: Float): Color {
    if (start == stop) return stop
    val s = if (start.colorSpace == ColorSpaces.Srgb) start else start.convert(ColorSpaces.Srgb)
    val e = if (stop.colorSpace == ColorSpaces.Srgb) stop else stop.convert(ColorSpaces.Srgb)
    val inv = 1f - fraction
    return Color(
        red = s.red * inv + e.red * fraction,
        green = s.green * inv + e.green * fraction,
        blue = s.blue * inv + e.blue * fraction,
        alpha = s.alpha * inv + e.alpha * fraction,
        colorSpace = ColorSpaces.Srgb,
    )
}

internal fun lerpColorScheme(a: ColorScheme, b: ColorScheme, t: Float): ColorScheme = b.copy(
    primary = fastLerp(a.primary, b.primary, t),
    onPrimary = fastLerp(a.onPrimary, b.onPrimary, t),
    primaryContainer = fastLerp(a.primaryContainer, b.primaryContainer, t),
    onPrimaryContainer = fastLerp(a.onPrimaryContainer, b.onPrimaryContainer, t),
    inversePrimary = fastLerp(a.inversePrimary, b.inversePrimary, t),
    secondary = fastLerp(a.secondary, b.secondary, t),
    onSecondary = fastLerp(a.onSecondary, b.onSecondary, t),
    secondaryContainer = fastLerp(a.secondaryContainer, b.secondaryContainer, t),
    onSecondaryContainer = fastLerp(a.onSecondaryContainer, b.onSecondaryContainer, t),
    tertiary = fastLerp(a.tertiary, b.tertiary, t),
    onTertiary = fastLerp(a.onTertiary, b.onTertiary, t),
    tertiaryContainer = fastLerp(a.tertiaryContainer, b.tertiaryContainer, t),
    onTertiaryContainer = fastLerp(a.onTertiaryContainer, b.onTertiaryContainer, t),
    background = fastLerp(a.background, b.background, t),
    onBackground = fastLerp(a.onBackground, b.onBackground, t),
    surface = fastLerp(a.surface, b.surface, t),
    onSurface = fastLerp(a.onSurface, b.onSurface, t),
    surfaceVariant = fastLerp(a.surfaceVariant, b.surfaceVariant, t),
    onSurfaceVariant = fastLerp(a.onSurfaceVariant, b.onSurfaceVariant, t),
    surfaceTint = fastLerp(a.surfaceTint, b.surfaceTint, t),
    inverseSurface = fastLerp(a.inverseSurface, b.inverseSurface, t),
    inverseOnSurface = fastLerp(a.inverseOnSurface, b.inverseOnSurface, t),
    error = fastLerp(a.error, b.error, t),
    onError = fastLerp(a.onError, b.onError, t),
    errorContainer = fastLerp(a.errorContainer, b.errorContainer, t),
    onErrorContainer = fastLerp(a.onErrorContainer, b.onErrorContainer, t),
    outline = fastLerp(a.outline, b.outline, t),
    outlineVariant = fastLerp(a.outlineVariant, b.outlineVariant, t),
    scrim = fastLerp(a.scrim, b.scrim, t),
    surfaceBright = fastLerp(a.surfaceBright, b.surfaceBright, t),
    surfaceDim = fastLerp(a.surfaceDim, b.surfaceDim, t),
    surfaceContainerLowest = fastLerp(a.surfaceContainerLowest, b.surfaceContainerLowest, t),
    surfaceContainerLow = fastLerp(a.surfaceContainerLow, b.surfaceContainerLow, t),
    surfaceContainer = fastLerp(a.surfaceContainer, b.surfaceContainer, t),
    surfaceContainerHigh = fastLerp(a.surfaceContainerHigh, b.surfaceContainerHigh, t),
    surfaceContainerHighest = fastLerp(a.surfaceContainerHighest, b.surfaceContainerHighest, t),
    primaryFixed = fastLerp(a.primaryFixed, b.primaryFixed, t),
    primaryFixedDim = fastLerp(a.primaryFixedDim, b.primaryFixedDim, t),
    onPrimaryFixed = fastLerp(a.onPrimaryFixed, b.onPrimaryFixed, t),
    onPrimaryFixedVariant = fastLerp(a.onPrimaryFixedVariant, b.onPrimaryFixedVariant, t),
    secondaryFixed = fastLerp(a.secondaryFixed, b.secondaryFixed, t),
    secondaryFixedDim = fastLerp(a.secondaryFixedDim, b.secondaryFixedDim, t),
    onSecondaryFixed = fastLerp(a.onSecondaryFixed, b.onSecondaryFixed, t),
    onSecondaryFixedVariant = fastLerp(a.onSecondaryFixedVariant, b.onSecondaryFixedVariant, t),
    tertiaryFixed = fastLerp(a.tertiaryFixed, b.tertiaryFixed, t),
    tertiaryFixedDim = fastLerp(a.tertiaryFixedDim, b.tertiaryFixedDim, t),
    onTertiaryFixed = fastLerp(a.onTertiaryFixed, b.onTertiaryFixed, t),
    onTertiaryFixedVariant = fastLerp(a.onTertiaryFixedVariant, b.onTertiaryFixedVariant, t),
).also { blendRoles(a, b, t, it) }
