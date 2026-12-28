package com.example.frogreader.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.example.frogreader.data.model.FolderColor
import com.example.frogreader.data.model.QuoteColor
import java.util.Collections
import java.util.WeakHashMap

/**
 * Roles the app adds to Material's palette. Most have their own value in each fixed theme, so a palette
 * halfway between two themes cannot work them out: it is given them by [blendRoles].
 */
private class Roles(
    val floating: Color, val card: Color, val cardInset: Color, val library: Color, val dock: Color,
    val highlight: Color, val onHighlight: Color,
    val finishedBook: Color, val goalMet: Color, val onGoalMet: Color, val goalPartial: Color,
    val covers: PreviewCoverColors,
)

private val blended: MutableMap<ColorScheme, Roles> = Collections.synchronizedMap(WeakHashMap())

/** Without this every role would jump to its fallback during a change of theme and back at the end. */
internal fun blendRoles(from: ColorScheme, to: ColorScheme, fraction: Float, into: ColorScheme) {
    fun mix(role: (ColorScheme) -> Color) = fastLerp(role(from), role(to), fraction)
    blended[into] = Roles(
        mix { it.floatingSurface }, mix { it.cardSurface }, mix { it.cardInsetSurface }, mix { it.librarySurface }, mix { it.dockSurface },
        mix { it.highlightSurface }, mix { it.onHighlightSurface },
        mix { it.finishedBookInk }, mix { it.goalMet }, mix { it.onGoalMet }, mix { it.goalPartial },
        PreviewCoverColors(mix { it.previewCovers.first }, mix { it.previewCovers.second }, mix { it.previewCovers.third }, mix { it.previewCovers.featured }),
    )
}

/** Floating controls stay light on light palettes, including Material You. */
val ColorScheme.floatingSurface: Color
    get() = blended[this]?.floating ?: if (surface.luminance() > 0.5f) surfaceContainerLowest else surfaceContainerHigh

/** Primary flat card and dock surface: white/ivory on light palettes, elevated card on dark. */
val ColorScheme.cardSurface: Color
    get() = blended[this]?.card ?: if (surface.luminance() > 0.5f) surfaceContainerLowest else surfaceContainer

/** Quiet inset fill inside a [cardSurface] (badges, segmented add rows, tracks). */
val ColorScheme.cardInsetSurface: Color
    get() = blended[this]?.cardInset ?: if (surface.luminance() > 0.5f) surfaceContainer else surfaceContainerHigh

/**
 * Saved highlight colors share named inks across the page, picker and quote cards. They are far more vivid than
 * the rest of the palette on purpose: paler ones look alike as dots and more so as a fill behind text. None follows the theme: the accent already marks the selection.
 */
fun ColorScheme.quoteInk(color: QuoteColor): Color {
    val dark = surface.luminance() < 0.5f
    return when (color) {
        QuoteColor.DEFAULT -> if (dark) Color(0xFF7BD69B) else Color(0xFF2E8B57)
        QuoteColor.BLUE -> if (dark) Color(0xFF38B6FF) else Color(0xFF0A6EDB)
        QuoteColor.ROSE -> if (dark) Color(0xFFFF7A8A) else Color(0xFFD81B60)
        QuoteColor.AMBER -> if (dark) Color(0xFFFFC93C) else Color(0xFFA96500)
        QuoteColor.VIOLET -> if (dark) Color(0xFFCB7DFF) else Color(0xFF8E2DE2)
    }
}

// Fixed themes match the prototype. Wallpaper-derived schemes retain their own role pairs.
internal val ColorScheme.finishedBookInk: Color
    get() = blended[this]?.finishedBook ?: if (this == DuskColorScheme) Color(0xFF88DFC6) else primary

/** A day that reached its goal. Kept apart from [goalPartial], which brown [ColorScheme.primary] is not in Beige. */
internal val ColorScheme.goalMet: Color get() = blended[this]?.goalMet ?: when (this) {
    BeigeColorScheme -> Color(0xFF426849)
    DuskColorScheme -> Color(0xFF88DBBC)
    else -> primary
}

internal val ColorScheme.onGoalMet: Color get() = blended[this]?.onGoalMet ?: when (this) {
    DuskColorScheme -> Color(0xFF133D32)
    else -> onPrimary
}

/** A day with reading that stayed below its goal. */
internal val ColorScheme.goalPartial: Color get() = blended[this]?.goalPartial ?: when (this) {
    LightColorScheme -> Color(0xFFB36C16)
    BeigeColorScheme -> Color(0xFFB76A30)
    DuskColorScheme -> Color(0xFFF5BD74)
    else -> if (surface.luminance() > 0.5f) LightCompletionInk else DarkCompletionInk
}

internal val ColorScheme.librarySurface: Color get() = blended[this]?.library ?: when (this) {
    MidnightColorScheme -> Color(0xFF1C231E)
    DuskColorScheme -> Color(0xFF2A2B39)
    BeigeColorScheme -> Color(0xFFFFFBF5)
    else -> floatingSurface
}

internal val ColorScheme.dockSurface: Color get() = blended[this]?.dock ?: when (this) {
    MidnightColorScheme -> Color(0xFF121612)
    DuskColorScheme -> Color(0xFF21212D)
    else -> cardSurface
}

/** A card that says something went wrong: the page's own card with a breath of red, so the text on it stays the usual color. */
internal val ColorScheme.problemSurface: Color get() = lerp(cardSurface, error, .14f)

/** Buttons of the Add menu, which lies on [librarySurface]. The dark containers are too close to that panel to show an edge. */
internal val ColorScheme.menuControl: Color
    get() = if (surface.luminance() > .5f) lerp(librarySurface, surfaceContainerHigh, .56f) else lerp(librarySurface, onSurface, .08f)

/** Rows and buttons lying on a floating panel. */
internal val ColorScheme.sheetControl: Color get() = lerp(floatingSurface, surfaceContainerHighest, .74f)

internal val ColorScheme.highlightSurface: Color get() = blended[this]?.highlight ?: when (this) {
    LightColorScheme -> Color(0xFFD3E9DE)
    BeigeColorScheme -> Color(0xFFE9D5BE)
    DuskColorScheme -> Color(0xFF394565)
    MidnightColorScheme -> Color(0xFF233F30)
    else -> primaryContainer
}

internal val ColorScheme.onHighlightSurface: Color
    get() = blended[this]?.onHighlight ?: when (this) {
        LightColorScheme -> Color(0xFF17583E)
        BeigeColorScheme -> Color(0xFF603C21)
        DuskColorScheme -> Color(0xFFDEE5FF)
        MidnightColorScheme -> Color(0xFFA0E7B7)
        else -> onPrimaryContainer
    }

/** Covers in the small pictures of the library on the Theme page. */
@Immutable
internal data class PreviewCoverColors(val first: Color, val second: Color, val third: Color, val featured: Color)

internal val ColorScheme.previewCovers: PreviewCoverColors get() = blended[this]?.covers ?: when (this) {
    LightColorScheme -> PreviewCoverColors(Color(0xFFD1DDD5), Color(0xFFE9E6DF), Color(0xFFD3DCE6), featured = Color(0xFFD1DDD5))
    BeigeColorScheme -> PreviewCoverColors(Color(0xFFDDCDB7), Color(0xFFDDBFB6), Color(0xFFC8CCBC), featured = Color(0xFFDDCFC0))
    DuskColorScheme -> PreviewCoverColors(Color(0xFF454E72), Color(0xFF554C66), Color(0xFF664D5F), featured = Color(0xFF4D5577))
    MidnightColorScheme -> PreviewCoverColors(Color(0xFF304F43), Color(0xFF3E4F62), Color(0xFF5B435A), featured = Color(0xFF32594B))
    else -> PreviewCoverColors(primaryContainer, secondaryContainer, tertiaryContainer, featured = primaryContainer)
}

/** Store the hue, so changing theme never leaves a light folder on a dark screen. */
internal fun ColorScheme.folderAccent(color: FolderColor): Color {
    val dark = surface.luminance() < .5f
    return when (color) {
        FolderColor.DEFAULT -> primary
        FolderColor.SAGE -> if (dark) Color(0xFF8CCCAE) else Color(0xFF35785B)
        FolderColor.BLUE -> if (dark) Color(0xFF8FBDED) else Color(0xFF326FAE)
        FolderColor.VIOLET -> if (dark) Color(0xFFC5AAF8) else Color(0xFF8152B8)
        FolderColor.ROSE -> if (dark) Color(0xFFF09BAB) else Color(0xFFB74E69)
        FolderColor.AMBER -> if (dark) Color(0xFFEEC078) else Color(0xFFB57219)
    }
}

internal fun ColorScheme.folderTile(color: FolderColor): Color =
    if (color == FolderColor.DEFAULT) highlightSurface
    else lerp(librarySurface, folderAccent(color), .33f)

internal fun ColorScheme.folderSurface(color: FolderColor, base: Color = floatingSurface): Color {
    if (color == FolderColor.DEFAULT) return base
    if (base.luminance() >= .5f) return lerp(base, folderAccent(color), .17f)
    // Keep dark surfaces close in luminance, even for bright amber and green accents.
    val tint = when (color) {
        FolderColor.DEFAULT -> base
        FolderColor.SAGE -> Color(0xFF152E24)
        FolderColor.BLUE -> Color(0xFF16283C)
        FolderColor.VIOLET -> Color(0xFF26243B)
        FolderColor.ROSE -> Color(0xFF35212A)
        FolderColor.AMBER -> Color(0xFF322514)
    }
    return lerp(base, tint, .75f)
}
