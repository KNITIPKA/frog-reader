package com.example.frogreader.ui.reader

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.theme.MarkdownCalloutColors
import com.example.frogreader.ui.theme.MarkdownCanvasPalette
import com.example.frogreader.ui.theme.MarkdownSyntaxColors
import com.example.frogreader.ui.theme.canonicalMarkdownCalloutType
import com.example.frogreader.ui.theme.canvasPaletteFor
import com.example.frogreader.ui.theme.colorSchemeFor
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.isDark
import com.example.frogreader.ui.theme.markdownReaderPaletteFor
import com.example.frogreader.ui.theme.quoteInk
import com.example.frogreader.ui.theme.readingPageBackground
import com.example.frogreader.ui.theme.readingPageText

/** Colors of the reading surface and its controls. */
@Immutable
data class ReaderColors(
    val background: Color,
    val text: Color,
    val secondaryText: Color,
    val chrome: Color,
    val onChrome: Color,
    val onChromeVariant: Color,
    val accent: Color,
    val onAccent: Color,
    /** Filled selected settings share the action palette in every theme. */
    val selectedControl: Color,
    val onSelectedControl: Color,
    val selectedControlBorder: Color,
    /** Progress has its own accent so the rail need not compete with actions. */
    val progress: Color,
    val onProgress: Color,
    /** Opaque shadow ink; drawing components choose the appropriate opacity. */
    val shadow: Color,
    /** Inset control groups, nested buttons, and inactive progress tracks. */
    val control: Color,
    val controlStrong: Color,
    /** Distinct button faces within an inset stepper group. */
    val controlButton: Color,
    val track: Color,
    /** Tiles of the reading panel, the small marks on them, and the frame of a switch that is off. */
    val tile: Color,
    val chip: Color,
    val onChip: Color,
    val outline: Color,
    /** Background of text saved as a quote. */
    val quoteHighlight: Color,
    /** Background of the text being selected right now, and its handles. */
    val selection: Color,
    /** Opaque swatches shared with the color picker. */
    val quoteInks: Map<QuoteColor, Color> = emptyMap(),
    /** Page fills preserve text contrast independently of the swatch brightness. */
    val quoteHighlights: Map<QuoteColor, Color> = emptyMap(),
    /** Semantic Obsidian Markdown highlight fills (default, red, orange, yellow, green, blue, purple). */
    val markdownHighlights: Map<String, Color>,
    /** Semantic Obsidian callout palettes for all 13 canonical callout types. */
    val markdownCallouts: Map<String, MarkdownCalloutColors>,
    /** Semantic syntax-highlighting and diff roles for fenced code blocks. */
    val markdownSyntax: MarkdownSyntaxColors,
    /** Code block container and header chrome. */
    val codeBlockBackground: Color,
    val codeBlockBorder: Color,
    val codeHeaderBackground: Color,
    val codeHeaderText: Color,
    /** Inline `#tag` pill styling. */
    val tagPillBackground: Color,
    val tagPillText: Color,
    val tagPillBorder: Color,
    /** Inline `<kbd>` keycap styling. */
    val kbdBackground: Color,
    val kbdBorder: Color,
    val kbdText: Color,
    /** YAML frontmatter Properties card styling. */
    val propertiesBackground: Color,
    val propertiesBorder: Color,
    val propertiesKeyText: Color,
    /** Muted non-destructive ink for unresolved wikilinks. */
    val unresolvedLinkText: Color,
    /** Deferred embed fallback card styling. */
    val embedCardBackground: Color,
    val embedCardBorder: Color,
    /** Board, cards, groups, edges and the six preset colors of an Obsidian canvas. */
    val canvasPalette: MarkdownCanvasPalette,
) {
    /**
     * The small pages drawn in settings. In dark themes they are lighter than the tile under them: in the real color
     * of the page, black in Midnight, they looked like holes in the panel.
     */
    val picturePaper: Color get() = if (background.luminance() > .5f) background else lerp(tile, onChrome, .13f)

    /** Lines of text on those pages, and the back of a page. */
    val pictureLine: Color get() = if (background.luminance() > .5f) lerp(background, text, .28f) else lerp(picturePaper, onChrome, .36f)

    /** The number printed on them. */
    val pictureText: Color get() = if (background.luminance() > .5f) pageCounterText else lerp(picturePaper, onChrome, .85f)

    /** Quiet, opaque ink for the counter printed on the reading page. */
    val pageCounterText: Color get() = lerp(secondaryText, background, 0.12f)

    fun quoteInk(color: QuoteColor): Color = quoteInks[color] ?: accent

    fun quoteHighlight(color: QuoteColor): Color =
        quoteHighlights[color] ?: quoteInk(color).copy(alpha = quoteHighlight.alpha)

    fun markdownHighlight(colorKey: String?): Color =
        markdownHighlights[colorKey?.trim()?.lowercase()] ?: markdownHighlights.getValue("default")

    fun markdownCallout(type: String?): MarkdownCalloutColors =
        markdownCallouts[canonicalMarkdownCalloutType(type)] ?: markdownCallouts.getValue("note")

    fun markdownSyntaxColor(token: String?): Color? = when (token?.trim()?.lowercase()) {
        "kw", "keyword" -> markdownSyntax.keyword
        "str", "string" -> markdownSyntax.string
        "num", "number" -> markdownSyntax.number
        "cmt", "comment" -> markdownSyntax.comment
        "type" -> markdownSyntax.type
        "fn", "function" -> markdownSyntax.function
        "op", "operator" -> markdownSyntax.operator
        "attr", "attribute" -> markdownSyntax.attribute
        "add", "diffadded" -> markdownSyntax.diffAdded
        "del", "diffdeleted" -> markdownSyntax.diffDeleted
        else -> null
    }
}

/** Material You accents can be much brighter than our fixed inks. */
private fun readableHighlight(ink: Color, opacity: Float, background: Color, text: Color): Color {
    fun readable(alpha: Float): Boolean {
        val fill = ink.copy(alpha = alpha).compositeOver(background).luminance()
        val foreground = text.luminance()
        return (maxOf(fill, foreground) + 0.05f) / (minOf(fill, foreground) + 0.05f) >= 4.6f
    }
    if (readable(opacity)) return ink.copy(alpha = opacity)
    var lower = 0f
    var upper = opacity
    repeat(12) {
        val middle = (lower + upper) / 2f
        if (readable(middle)) lower = middle else upper = middle
    }
    return ink.copy(alpha = lower)
}

/**
 * The reading page, derived from the app palette rather than a table of its own.
 *
 * It used to carry hardcoded hexes written for the pre-redesign theme — a pure
 * white page with a brown accent, beige tones from the old sepia scheme, and a
 * warm grey accent in the dark theme — so the reader drifted further from the
 * rest of the app with every palette change. Deriving keeps them in step for
 * good.
 *
 * Not a @Composable and not reading the ambient scheme on purpose: the reader's
 * settings sheet previews the theme choices, so it must be able to ask
 * for a palette that is not the active one.
 */
fun readerColors(
    theme: AppTheme,
    chromeScheme: ColorScheme = colorSchemeFor(theme),
): ReaderColors {
    val pageScheme = colorSchemeFor(theme)
    val pageText = theme.readingPageText
    val beige = theme == AppTheme.SEPIA
    val control = if (beige) chromeScheme.surfaceContainerHigh
        else if (!theme.isDark()) chromeScheme.surfaceContainer
        else chromeScheme.onSurface.copy(alpha = 0.06f)
    val chrome = if (beige) theme.readingPageBackground else chromeScheme.floatingSurface
    val quoteInks = QuoteColor.entries.associateWith { chromeScheme.quoteInk(it) }
    val quoteHighlights = quoteInks.mapValues { (_, ink) ->
        readableHighlight(ink, if (theme.isDark()) 0.62f else 0.34f, theme.readingPageBackground, pageText)
    }
    val markdown = markdownReaderPaletteFor(theme, chromeScheme)
    val tile = if (beige) chromeScheme.surfaceVariant
        else if (!theme.isDark()) lerp(chrome, chromeScheme.primaryContainer, 0.62f)
        else control.compositeOver(chrome)
    val loudContainer = theme.isDark() && chromeScheme.primaryContainer.luminance() > 0.3f
    return ReaderColors(
        // Paper remains independent of app surfaces and Material You.
        // Light is pure white so white-backed book illustrations blend in.
        background = theme.readingPageBackground,
        text = pageText,
        secondaryText = pageScheme.onSurfaceVariant,
        // The page remains a stable reading surface, while its controls and
        // interactive colour can follow Material You like the rest of the app.
        // Beige panels extend the paper in both styles and every drawer state.
        // Raised buttons and inset groups provide the surface hierarchy.
        chrome = chrome,
        onChrome = chromeScheme.onSurface,
        onChromeVariant = chromeScheme.onSurfaceVariant,
        accent = chromeScheme.primary,
        onAccent = chromeScheme.onPrimary,
        selectedControl = chromeScheme.primary,
        onSelectedControl = chromeScheme.onPrimary,
        selectedControlBorder = Color.Transparent,
        progress = if (beige) chromeScheme.secondary else chromeScheme.primary,
        onProgress = if (beige) chromeScheme.onSecondary else chromeScheme.onPrimary,
        shadow = chromeScheme.scrim,
        control = control,
        controlStrong = if (beige) chromeScheme.surfaceContainerHighest
            else if (!theme.isDark()) chromeScheme.surfaceContainerHigh
            else chromeScheme.onSurface.copy(alpha = 0.08f),
        controlButton = if (beige) theme.readingPageBackground
            else if (!theme.isDark()) chromeScheme.surfaceContainerLowest
            else chromeScheme.onSurface.copy(alpha = 0.08f),
        // On white the tiles take the green of the app: a plain gray looked dirty beside it.
        track = if (beige) chromeScheme.surfaceContainerHighest
            else if (!theme.isDark()) lerp(chromeScheme.primaryContainer, chromeScheme.primary, 0.15f)
            else chromeScheme.onSurfaceVariant.copy(alpha = 0.3f).compositeOver(chrome),
        tile = tile,
        // Midnight fills its containers with the accent itself: a column of such marks would outshine the page.
        chip = if (loudContainer) lerp(tile, chromeScheme.primary, 0.2f) else chromeScheme.primaryContainer,
        onChip = if (loudContainer) lerp(chromeScheme.primary, chromeScheme.onSurface, 0.35f) else chromeScheme.onPrimaryContainer,
        // The frame of a switch that is off has to be seen on a tile.
        outline = if (loudContainer) lerp(chromeScheme.outline, chromeScheme.onSurfaceVariant, 0.5f) else chromeScheme.outline,
        // Search matches: the accent, so that they are not taken for saved quotes.
        quoteHighlight = readableHighlight(chromeScheme.primary, if (theme.isDark()) 0.50f else 0.22f,
            theme.readingPageBackground, pageText),
        // Paint one readable selection fill, even across several saved colors.
        // Stacking translucent fills would wash out text on the brighter dark quotes.
        selection = readableHighlight(chromeScheme.primary, if (theme.isDark()) 0.54f else 0.34f,
            theme.readingPageBackground, pageText).compositeOver(theme.readingPageBackground),
        quoteInks = quoteInks,
        quoteHighlights = quoteHighlights,
        markdownHighlights = markdown.markdownHighlights,
        markdownCallouts = markdown.markdownCallouts,
        markdownSyntax = markdown.markdownSyntax,
        codeBlockBackground = markdown.codeBlockBackground,
        codeBlockBorder = markdown.codeBlockBorder,
        codeHeaderBackground = markdown.codeHeaderBackground,
        codeHeaderText = markdown.codeHeaderText,
        tagPillBackground = markdown.tagPillBackground,
        tagPillText = markdown.tagPillText,
        tagPillBorder = markdown.tagPillBorder,
        kbdBackground = markdown.kbdBackground,
        kbdBorder = markdown.kbdBorder,
        kbdText = markdown.kbdText,
        propertiesBackground = markdown.propertiesBackground,
        propertiesBorder = markdown.propertiesBorder,
        propertiesKeyText = markdown.propertiesKeyText,
        unresolvedLinkText = markdown.unresolvedLinkText,
        embedCardBackground = markdown.embedCardBackground,
        embedCardBorder = markdown.embedCardBorder,
        canvasPalette = canvasPaletteFor(chromeScheme),
    )
}
