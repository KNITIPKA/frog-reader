package com.example.frogreader.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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

private fun TextStyle.shell(tracking: TextUnit, weight: FontWeight? = fontWeight) =
    copy(letterSpacing = tracking, fontWeight = weight)
