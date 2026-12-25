package com.example.frogreader.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** Material's own scale. The reader keeps it, so reading controls do not change with the app shell. */
internal val MaterialTypography = Typography()

/**
 * App shell typography: the mockup's tight tracking and heavier titles.
 *
 * Material's defaults add positive tracking, and `Text` without a style inherits
 * `bodyLarge`. Set tracking here rather than at call sites, otherwise every
 * `Text(fontSize = …)` silently falls back to the loose Material value.
 */
internal val FrogTypography = with(MaterialTypography) {
    copy(
        displayLarge = displayLarge.shell((-1.6).sp),
        displayMedium = displayMedium.shell((-1.4).sp),
        displaySmall = displaySmall.shell((-1.2).sp),
        headlineLarge = headlineLarge.shell((-1.0).sp),
        headlineMedium = headlineMedium.shell((-0.8).sp),
        headlineSmall = headlineSmall.shell((-0.6).sp),
        titleLarge = titleLarge.shell((-0.55).sp, FontWeight.Bold),
        titleMedium = titleMedium.shell((-0.3).sp, FontWeight.SemiBold),
        titleSmall = titleSmall.shell((-0.2).sp, FontWeight.SemiBold),
        bodyLarge = bodyLarge.shell((-0.2).sp),
        bodyMedium = bodyMedium.shell((-0.12).sp),
        bodySmall = bodySmall.shell((-0.08).sp),
        labelLarge = labelLarge.shell((-0.15).sp, FontWeight.SemiBold),
        labelMedium = labelMedium.shell((-0.08).sp, FontWeight.SemiBold),
        labelSmall = labelSmall.shell(0.sp, FontWeight.SemiBold),
    )
}

/**
 * Text runs the way its own letters do, so an English line stays whole on an Arabic phone and an Arabic title
 * on an English one. It still stands on the side the layout begins from, beside its icon or cover. A quote or a description
 * asks for `TextAlign.Start` instead, and stands on the side of its own language.
 */
internal fun Typography.sidedWith(direction: LayoutDirection): Typography {
    fun TextStyle.sided() = sidedWith(direction)
    return copy(
        displayLarge = displayLarge.sided(),
        displayMedium = displayMedium.sided(),
        displaySmall = displaySmall.sided(),
        headlineLarge = headlineLarge.sided(),
        headlineMedium = headlineMedium.sided(),
        headlineSmall = headlineSmall.sided(),
        titleLarge = titleLarge.sided(),
        titleMedium = titleMedium.sided(),
        titleSmall = titleSmall.sided(),
        bodyLarge = bodyLarge.sided(),
        bodyMedium = bodyMedium.sided(),
        bodySmall = bodySmall.sided(),
        labelLarge = labelLarge.sided(),
        labelMedium = labelMedium.sided(),
        labelSmall = labelSmall.sided(),
    )
}

@Composable
internal fun Typography.sided(): Typography {
    val direction = LocalLayoutDirection.current
    return remember(this, direction) { sidedWith(direction) }
}

private fun TextStyle.sidedWith(direction: LayoutDirection) =
    copy(textDirection = TextDirection.ContentOrLtr, textAlign = nearEdge(direction))

/** For a style that is not taken from the theme, such as that of a text field. */
@Composable @ReadOnlyComposable
internal fun TextStyle.sided(): TextStyle = sidedWith(LocalLayoutDirection.current)

private fun nearEdge(direction: LayoutDirection) =
    if (direction == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left

/** The side a layout begins from, whatever the text says. This is the default. */
internal val nearEdge: TextAlign
    @Composable @ReadOnlyComposable get() = nearEdge(LocalLayoutDirection.current)

/** The other side: a value across the row from its label. */
internal val farEdge: TextAlign
    @Composable @ReadOnlyComposable get() =
        if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Left else TextAlign.Right

private fun TextStyle.shell(tracking: TextUnit, weight: FontWeight? = fontWeight) =
    copy(letterSpacing = tracking, fontWeight = weight)
