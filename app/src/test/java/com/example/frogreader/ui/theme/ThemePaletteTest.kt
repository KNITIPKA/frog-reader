package com.example.frogreader.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.FolderColor
import com.example.frogreader.data.model.PdfToolbarAppearance
import com.example.frogreader.data.model.ProfileSearchCategory
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.library.vaultCoverColor
import com.example.frogreader.ui.reader.contentsRowBackground
import com.example.frogreader.ui.reader.pdf.PdfToolbarColors
import com.example.frogreader.ui.reader.readerColors
import com.example.frogreader.ui.reader.verdictInk
import com.example.frogreader.ui.reader.selectionMenuPalette
import kotlin.math.pow
import kotlin.math.sqrt
import com.example.frogreader.ui.stats.insights.InsightInk
import com.example.frogreader.ui.stats.insights.InsightTopic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemePaletteTest {
    @Test
    fun folderTintsPreserveTextContrast() {
        for (theme in AppTheme.entries) {
            val scheme = colorSchemeFor(theme)
            assertEquals(scheme.highlightSurface, scheme.folderTile(FolderColor.DEFAULT))
            assertEquals(scheme.floatingSurface, scheme.folderSurface(FolderColor.DEFAULT))
            for (color in FolderColor.entries) {
                val panel = scheme.folderSurface(color)
                val row = scheme.folderSurface(color, scheme.librarySurface)
                assertContrast("$theme $color folder heading", scheme.onSurface, panel)
                assertContrast("$theme $color folder author", scheme.onSurfaceVariant, panel)
                assertContrast("$theme $color folder progress", scheme.primary, panel)
                assertContrast("$theme $color folder count", scheme.onSurfaceVariant, row)
            }
        }
    }


    @Test
    fun `words on the cards of Overview are readable in every topic`() {
        for (theme in AppTheme.entries) for (topic in InsightTopic.entries) {
            val ink = InsightInk(colorSchemeFor(theme), topic.color)
            for ((name, color) in listOf("label" to ink.label, "text" to ink.text, "quiet" to ink.quiet)) assertContrast("$theme $topic $name", color, ink.card)
            assertContrast("$theme $topic words on a picture", ink.card, ink.fill)
            assertContrast("$theme $topic words on a soft picture", ink.text, ink.soft)
            assertContrast("$theme $topic value on a pale picture", ink.text, ink.faint)
        }
    }

    @Test
    fun `Midnight quote fills remain visible against the black reading page`() {
        listOf(readerColors(AppTheme.OLED), readerColors(AppTheme.OLED, systemDarkBlueScheme)).forEach { colors ->
            QuoteColor.entries.forEach { color ->
                val fill = colors.quoteHighlight(color).compositeOver(colors.background)
                assertContrast("Midnight highlight $color against page", fill, colors.background, minimum = 3f)
                assertContrast("Midnight highlighted text $color", colors.text, fill)
            }
        }
    }

    @Test
    fun `active selection has a stable readable fill across saved quote colors`() {
        AppTheme.entries.forEach { theme ->
            val colors = readerColors(theme)
            assertEquals(1f, colors.selection.alpha)
            QuoteColor.entries.forEach { color ->
                val quote = colors.quoteHighlight(color).compositeOver(colors.background)
                assertEquals(colors.selection, colors.selection.compositeOver(quote))
                assertContrast("$theme active selection $color", colors.text, colors.selection)
            }
        }
    }

    @Test
    fun `bright dynamic quote accents retain reading text contrast`() {
        val colors = readerColors(AppTheme.OLED, systemDarkBlueScheme.copy(primary = Color.White))
        assertContrast("bright dynamic quote", colors.text, colors.quoteHighlight.compositeOver(colors.background))
        assertContrast("bright dynamic selection", colors.text, colors.selection)
    }

    @Test
    fun `quote colors differ from each other as dots and on the page`() {
        fun distance(a: Color, b: Color): Float {
            val (x, y) = listOf(a, b).map { it.convert(ColorSpaces.Oklab) }
            return sqrt((x.red - y.red).pow(2) + (x.green - y.green).pow(2) + (x.blue - y.blue).pow(2))
        }
        AppTheme.entries.forEach { theme ->
            val colors = readerColors(theme)
            QuoteColor.entries.forEachIndexed { index, one ->
                QuoteColor.entries.drop(index + 1).forEach { other ->
                    assertTrue("$theme dots $one $other", distance(colors.quoteInk(one), colors.quoteInk(other)) > 0.13f)
                    val (a, b) = listOf(one, other).map { colors.quoteHighlight(it).compositeOver(colors.background) }
                    assertTrue("$theme fills $one $other", distance(a, b) > 0.06f)
                }
            }
        }
    }

    @Test
    fun `colored quotes keep text and active selections readable in every reading theme`() {
        val palettes = AppTheme.entries.map { readerColors(it) } + listOf(
            readerColors(AppTheme.WHITE, systemBlueScheme),
            readerColors(AppTheme.OLED, systemDarkBlueScheme),
        )
        palettes.forEachIndexed { index, colors ->
            QuoteColor.entries.forEach { color ->
                val highlight = colors.quoteHighlight(color).compositeOver(colors.background)
                assertContrast("quote $index $color", colors.text, highlight)
                assertContrast("selection over quote $index $color", colors.text, colors.selection.compositeOver(highlight))
                assertContrast("color swatch $index $color", colors.quoteInk(color), colors.chrome, minimum = 3f)
            }
        }
    }

    @Test
    fun `completed book gold keeps list metadata and cover percentages readable`() {
        val palettes = AppTheme.entries.map { theme ->
            val scheme = colorSchemeFor(theme)
            scheme to frogColorsFor(theme, scheme, dynamicColor = false)
        } + listOf(
            systemBlueScheme to dynamicFrogColors(systemBlueScheme, dark = false),
            systemDarkBlueScheme to dynamicFrogColors(systemDarkBlueScheme, dark = true),
        )
        palettes.forEachIndexed { index, (scheme, frog) ->
            assertEquals(1f, frog.completionFill.alpha)
            assertEquals(1f, frog.completionInk.alpha)
            assertContrast("completed title $index", scheme.onSurface, frog.completionFill)
            assertContrast("completed author and format $index", scheme.onSurfaceVariant, frog.completionFill)
            assertContrast("completed list percentage $index", frog.completionInk, frog.completionFill)
            listOf(Color.Black, Color.White).forEach { cover ->
                assertContrast("completed cover percentage $index", frog.completionInk, frog.pill.compositeOver(cover))
            }
        }
    }

    @Test
    fun `muted page counters remain readable in every theme`() {
        AppTheme.entries.forEach { theme ->
            val colors = readerColors(theme)
            assertEquals(1f, colors.pageCounterText.alpha)
            assertContrast("$theme page counter", colors.pageCounterText, colors.background)
            assertContrast("$theme number on a drawn page", colors.pictureText, colors.picturePaper)
            // The last page of a book: its stars and words lie on the tiles of the reading panels.
            val stars = frogColorsFor(theme, colorSchemeFor(theme), dynamicColor = false).completionInk
            assertContrast("$theme verdict", verdictInk(stars, colors), colors.tile)
            assertContrast("$theme review hint", colors.onChromeVariant, colors.tile)
        }
    }

    @Test
    fun `PDF toolbar colors protect labels and the page counter across appearances`() {
        val palettes = AppTheme.entries.map { readerColors(it) } + listOf(
            readerColors(AppTheme.WHITE, systemBlueScheme), readerColors(AppTheme.OLED, systemDarkBlueScheme),
        )
        palettes.forEach { colors ->
            val toolbarColors = PdfToolbarAppearance.entries.associateWith { PdfToolbarColors(colors, it) }
            val solid = toolbarColors.getValue(PdfToolbarAppearance.SOLID)
            val clear = toolbarColors.getValue(PdfToolbarAppearance.CLEAR)
            assertEquals(1f, solid.tint.alpha)
            assertTrue(clear.tint.alpha < 1f)
            val limit = clear.clearLuminanceLimit + 0.05f
            val foreground = clear.ink.luminance() + 0.05f
            assertTrue(
                "Adaptive CLEAR protects the minimum contrast",
                maxOf(limit, foreground) / minOf(limit, foreground) >= 4.5f,
            )
            toolbarColors.forEach { (mode, toolbar) ->
                assertEquals(1f, toolbar.ink.alpha)
                assertEquals(1f, toolbar.selectedInk.alpha)
                assertEquals(1f, toolbar.counterInk.alpha)
                for (paper in listOf(Color.White, Color.Black)) {
                    val fill = toolbar.tint.compositeOver(paper)
                    assertContrast("$mode label", toolbar.ink, fill)
                    assertContrast("$mode header mark", toolbar.headerColors.accent, fill)
                    assertContrast("$mode header author", toolbar.headerColors.onChromeVariant, fill)
                    // Only an open panel has something selected, and its ground is the dense one.
                    val panel = toolbar.dense.compositeOver(paper)
                    assertContrast("$mode selected label", toolbar.selectedInk, panel)
                    assertContrast("$mode panel metadata", toolbar.panelColors.onChromeVariant, panel)
                    assertContrast("$mode panel accent", toolbar.panelColors.accent, panel)
                    assertContrast("$mode page counter", toolbar.counterInk, toolbar.counterTint.compositeOver(fill))
                }
            }
        }
    }

    @Test
    fun `buttons of the Add menu stand out from its panel`() {
        for (theme in AppTheme.entries) {
            val colors = colorSchemeFor(theme)
            val (light, dark) = listOf(colors.menuControl, colors.librarySurface).map { it.luminance() + .05f }.sortedDescending()
            assertTrue("$theme ${light / dark}", light / dark >= if (colors.surface.luminance() < .5f) 1.18f else 1.08f)
            assertContrast("$theme title", colors.onSurface, colors.menuControl)
            assertContrast("$theme second line", colors.onSurfaceVariant, colors.menuControl)
            assertContrast("$theme icon", colors.primary, colors.menuControl, 3f)
        }
    }

    @Test
    fun `floating actions have readable text across themes`() {
        for (theme in AppTheme.entries) {
            val colors = colorSchemeFor(theme)
            assertContrast("$theme selected", colors.onHighlightSurface, colors.highlightSurface)
            assertContrast("$theme inactive", colors.onSurfaceVariant, colors.cardSurface)
            assertContrast("$theme remove", colors.error,
                androidx.compose.ui.graphics.lerp(colors.floatingSurface, colors.error, .08f))
        }
    }

    private fun assertContrast(label: String, foreground: Color, background: Color, minimum: Float = 4.5f) {
        val painted = foreground.compositeOver(background)
        val light = maxOf(painted.luminance(), background.luminance())
        val dark = minOf(painted.luminance(), background.luminance())
        val ratio = (light + 0.05f) / (dark + 0.05f)
        assertTrue("$label: $ratio < $minimum", ratio >= minimum)
    }

    @Test
    fun `light foreground roles stay readable on every supporting surface`() {
        assertForegroundRoles(AppTheme.WHITE)
    }

    @Test
    fun `Beige foreground roles stay readable on every supporting surface`() {
        assertForegroundRoles(AppTheme.SEPIA)
    }

    private fun assertForegroundRoles(theme: AppTheme) {
        val s = colorSchemeFor(theme)
        val surfaces = listOf(s.surface, s.surfaceContainerLowest, s.surfaceContainerLow,
            s.surfaceContainer, s.surfaceContainerHigh, s.surfaceContainerHighest)
        surfaces.forEachIndexed { i, surface ->
            assertContrast("body on surface $i", s.onSurface, surface)
            assertContrast("secondary text on surface $i", s.onSurfaceVariant, surface)
            assertContrast("action on surface $i", s.primary, surface)
            assertContrast("destructive action on surface $i", s.error, surface)
        }
        listOf(
            "primary" to (s.onPrimary to s.primary),
            "primary container" to (s.onPrimaryContainer to s.primaryContainer),
            "secondary" to (s.onSecondary to s.secondary),
            "secondary container" to (s.onSecondaryContainer to s.secondaryContainer),
            "tertiary" to (s.onTertiary to s.tertiary),
            "tertiary container" to (s.onTertiaryContainer to s.tertiaryContainer),
            "error" to (s.onError to s.error),
            "error container" to (s.onErrorContainer to s.errorContainer),
            "inverse" to (s.inverseOnSurface to s.inverseSurface),
            "primary fixed" to (s.onPrimaryFixedVariant to s.primaryFixedDim),
            "secondary fixed" to (s.onSecondaryFixedVariant to s.secondaryFixedDim),
            "tertiary fixed" to (s.onTertiaryFixedVariant to s.tertiaryFixedDim),
        ).forEach { (label, pair) -> assertContrast(label, pair.first, pair.second) }
        assertContrast("control outline", s.outline, s.surfaceContainerHigh, 3f)
        assertContrast("slider fill against track", s.primary, s.outlineVariant, 3f)
    }

    @Test
    fun `goal states are readable and distinct in every theme`() {
        AppTheme.entries.forEach { theme ->
            val scheme = colorSchemeFor(theme)
            assertContrast("$theme day number on a met goal", scheme.onGoalMet, scheme.goalMet)
            assertContrast("$theme met goal on a card", scheme.goalMet, scheme.cardSurface, 3f)
            assertContrast("$theme partial goal on a card", scheme.goalPartial, scheme.cardSurface, 3f)
            val met = scheme.goalMet
            val partial = scheme.goalPartial
            val distance = kotlin.math.abs(met.red - partial.red) + kotlin.math.abs(met.green - partial.green) +
                kotlin.math.abs(met.blue - partial.blue)
            assertTrue("$theme goal states look alike", distance > .45f)
        }
    }

    @Test
    fun `light custom chrome remains readable after compositing`() {
        val s = colorSchemeFor(AppTheme.WHITE)
        val frog = frogColorsFor(AppTheme.WHITE, s, dynamicColor = false)
        listOf(frog.headerTop, frog.headerBottom).forEach { header ->
            assertContrast("header title", frog.ink, header)
            assertContrast("search hint", frog.ink2, frog.glass.compositeOver(header))
        }
        assertContrast("shelf label", frog.ink2, frog.folder.compositeOver(s.surface))
        assertContrast("progress label", s.onSurface, frog.pill.compositeOver(Color.Black))
    }

    @Test
    fun `light reader text stays readable under overlapping quote and selection`() {
        val c = readerColors(AppTheme.WHITE)
        val quote = c.quoteHighlight.compositeOver(c.background)
        assertContrast("page", c.text, c.background)
        assertContrast("saved quote", c.text, quote)
        assertContrast("selection", c.text, c.selection.compositeOver(c.background))
        assertContrast("selection over quote", c.text, c.selection.compositeOver(quote))
        assertContrast("reader caption", c.onChromeVariant, c.chrome)
        assertContrast("stepper value", c.onChrome, c.control)
        assertContrast("stepper action", c.accent, c.controlStrong)
        assertContrast("stepper button", c.accent, c.controlButton)
        assertContrast("selected option", c.onAccent, c.accent)
    }

    @Test
    fun `light neutral surfaces have ordered levels and cards separate from canvas`() {
        val s = colorSchemeFor(AppTheme.WHITE)
        val levels = listOf(s.surfaceContainerLowest, s.surfaceContainerLow, s.surfaceContainer,
            s.surfaceContainerHigh, s.surfaceContainerHighest).map { it.luminance() }
        assertTrue(levels.zipWithNext().all { (a, b) -> a > b })
        assertTrue(s.surfaceContainerLowest.luminance() - s.surface.luminance() >= 0.08f)
        assertEquals(s.surfaceContainerLowest, s.floatingSurface)
    }

    @Test
    fun `light inactive surfaces stay neutral and stepper buttons separate from their group`() {
        val s = colorSchemeFor(AppTheme.WHITE)
        // The rejected palette mixed yellow canvas and olive controls. Neutrals
        // may have a slight cool cast, but must not drift back toward cream/olive.
        listOf(s.surface, s.surfaceContainerLow, s.surfaceContainer, s.surfaceContainerHigh,
            s.surfaceContainerHighest, s.secondaryContainer, s.outlineVariant).forEach { color ->
            assertTrue("neutral has yellow cast: $color", color.blue >= color.red)
            assertTrue("neutral has olive cast: $color", color.blue >= color.green)
            assertTrue("neutral is too saturated: $color",
                maxOf(color.red, color.green, color.blue) - minOf(color.red, color.green, color.blue) < 0.04f)
        }
        val reader = readerColors(AppTheme.WHITE)
        assertTrue(reader.controlButton.luminance() - reader.control.luminance() >= 0.08f)
        assertContrast("selected backup caption", s.onPrimaryContainer, s.primaryContainer)
    }

    @Test
    fun `backup selection text and checkmark stay readable in fixed and dynamic themes`() {
        val schemes = AppTheme.entries.map(::colorSchemeFor) + listOf(systemBlueScheme, systemDarkBlueScheme)
        schemes.forEachIndexed { index, scheme ->
            assertContrast("backup selection title and captions $index", scheme.onPrimaryContainer, scheme.primaryContainer)
            assertContrast("backup selection checkmark $index", scheme.onPrimaryContainer, scheme.primaryContainer, minimum = 3f)
            assertContrast("backup unselected title $index", scheme.onSurface, scheme.surfaceContainerLowest)
            assertContrast("backup unselected captions $index", scheme.onSurfaceVariant, scheme.surfaceContainerLowest)
        }
    }

    @Test
    fun `reader colors compare by value to preserve decorated text caches`() {
        AppTheme.entries.forEach { theme ->
            assertEquals(readerColors(theme), readerColors(theme))
        }
    }

    @Test
    fun `reader bars preserve their theme surfaces and keep captions and actions readable`() {
        AppTheme.entries.forEach { theme ->
            val c = readerColors(theme)
            val expected = if (theme == AppTheme.SEPIA) c.background else colorSchemeFor(theme).floatingSurface
            assertEquals(expected, c.chrome)
            assertContrast("$theme Classic title", c.onChrome, c.chrome)
            assertContrast("$theme Classic caption", c.onChromeVariant, c.chrome)
            assertContrast("$theme Classic action", c.accent, c.chrome)
            assertContrast("$theme Classic progress", c.progress, c.track.compositeOver(c.chrome), minimum = 3f)
        }
        for ((theme, scheme) in listOf(
            AppTheme.WHITE to systemBlueScheme,
            AppTheme.OLED to systemDarkBlueScheme,
        )) {
            val c = readerColors(theme, scheme)
            assertEquals(scheme.floatingSurface, c.chrome)
            assertEquals(scheme.primary, c.accent)
            assertContrast("$theme dynamic Classic action", c.accent, c.chrome)
        }
    }

    @Test
    fun `contents title foregrounds contrast against all three reader palettes`() {
        fun contrast(a: Color, b: Color): Float {
            val x = a.luminance()
            val y = b.luminance()
            return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
        }
        AppTheme.entries.forEach { theme ->
            val scheme = colorSchemeFor(theme)
            val colors = readerColors(theme, scheme)
            assertTrue("$theme chapter", contrast(scheme.onSurface, colors.tile) >= 4.5f)
            val group = contentsRowBackground(colors, current = false, group = true)
            val current = contentsRowBackground(colors, current = true, group = false)
            assertTrue("$theme group", contrast(scheme.onSurface, group) >= 4.5f)
            assertTrue("$theme current", contrast(scheme.onSurface, current) >= 4.5f)
            assertTrue("$theme section label", contrast(scheme.primary, group) >= 4.5f)
            // The tiles of the reading panel.
            assertTrue("$theme tile hint", contrast(colors.onChromeVariant, colors.tile) >= 4.5f)
            assertTrue("$theme tile accent", contrast(colors.accent, colors.tile) >= 4.5f)
            assertTrue("$theme tile mark", contrast(colors.onChip, colors.chip) >= 4.5f)
            assertTrue("$theme button accent", contrast(colors.accent, colors.controlButton.compositeOver(colors.tile)) >= 4.5f)
            assertTrue("$theme switch frame", contrast(colors.outline, colors.tile) >= 3f)
        }
    }

    private val systemBlueScheme = lightColorScheme(
        primary = Color(0xFF315DA8),
        primaryContainer = Color(0xFFD8E2FF),
        onPrimaryContainer = Color(0xFF001A41),
        background = Color(0xFFF9F9FF),
        surface = Color(0xFFF9F9FF),
        surfaceContainerLow = Color(0xFFF1F3FC),
        surfaceContainerHigh = Color(0xFFE2E7F3),
        surfaceContainerLowest = Color(0xFFFFFFFF),
    )

    private val systemDarkBlueScheme = darkColorScheme(
        primary = Color(0xFFA9C7FF),
        primaryContainer = Color(0xFF16447F),
        onPrimaryContainer = Color(0xFFD8E2FF),
        background = Color(0xFF101318),
        surface = Color(0xFF101318),
        surfaceContainerLow = Color(0xFF181C22),
        surfaceContainerHigh = Color(0xFF282C33),
        surfaceContainerLowest = Color(0xFF0B0E13),
    )

    @Test
    fun `dynamic scheme owns the complete app palette`() {
        val resolved = resolveAppColorScheme(AppTheme.WHITE, systemBlueScheme)

        assertSame(systemBlueScheme, resolved)
        assertEquals(systemBlueScheme.background, resolved.background)
        assertEquals(systemBlueScheme.surfaceContainerHigh, resolved.surfaceContainerHigh)
    }

    @Test
    fun `Midnight takes wallpaper colors but stays black`() {
        val resolved = resolveAppColorScheme(AppTheme.OLED, systemDarkBlueScheme)

        assertEquals(Color.Black, resolved.background)
        assertEquals(Color.Black, resolved.surface)
        assertEquals(systemDarkBlueScheme.primary, resolved.primary)
        assertTrue(resolved.highlightSurface.luminance() < systemDarkBlueScheme.primaryContainer.luminance())
        assertContrast("chosen", resolved.onHighlightSurface, resolved.highlightSurface)
        val levels = listOf(resolved.surface, resolved.surfaceContainerLow, resolved.surfaceContainer,
            resolved.surfaceContainerHigh, resolved.surfaceContainerHighest).map { it.luminance() }
        assertEquals("cards must rise from the page", levels.sorted(), levels)
        assertEquals("every level must differ", levels.size, levels.toSet().size)
        listOf(resolved.cardSurface, resolved.floatingSurface, resolved.surfaceContainerHighest).forEach { surface ->
            assertContrast("title", resolved.onSurface, surface)
            assertContrast("caption", resolved.onSurfaceVariant, surface)
        }
    }

    @Test
    fun `only Light and Midnight take wallpaper colors`() {
        assertEquals(listOf(AppTheme.WHITE, AppTheme.OLED), AppTheme.entries.filter { it.supportsWallpaperColors })
        assertSame(colorSchemeFor(AppTheme.DUSK), resolveAppColorScheme(AppTheme.DUSK, systemDarkBlueScheme))
    }

    @Test
    fun `a palette between two themes keeps every role between them`() {
        val palettes = AppTheme.entries.map(::colorSchemeFor) + listOf(systemBlueScheme, resolveAppColorScheme(AppTheme.OLED, systemDarkBlueScheme))
        val roles = mapOf<String, (ColorScheme) -> Color>(
            "highlight" to { it.highlightSurface }, "highlight ink" to { it.onHighlightSurface },
            "card" to { it.cardSurface }, "inset" to { it.cardInsetSurface }, "floating" to { it.floatingSurface },
            "library" to { it.librarySurface }, "dock" to { it.dockSurface }, "cover" to { it.previewCovers.first },
        )
        fun between(label: String, value: Float, a: Float, b: Float) =
            assertTrue("$label: $value is not between $a and $b", value in minOf(a, b) - .01f..maxOf(a, b) + .01f)
        for (from in palettes) for (to in palettes) {
            val half = lerpColorScheme(from, to, .5f)
            // A second tap during the change starts from the mixed palette.
            val again = lerpColorScheme(half, from, .01f)
            roles.forEach { (name, role) ->
                val (a, b) = role(from) to role(to)
                between(name, role(half).red, a.red, b.red)
                between(name, role(half).green, a.green, b.green)
                between(name, role(half).blue, a.blue, b.blue)
                assertEquals("$name after a second tap", role(half).green, role(again).green, .02f)
            }
        }
    }

    @Test
    fun `fixed palette remains when dynamic colour is unavailable`() {
        assertSame(colorSchemeFor(AppTheme.WHITE), resolveAppColorScheme(AppTheme.WHITE, null))
    }

    @Test
    fun `Beige always ignores the dynamic palette`() {
        val beige = colorSchemeFor(AppTheme.SEPIA)
        val resolved = resolveAppColorScheme(AppTheme.SEPIA, systemBlueScheme)

        assertSame(beige, resolved)
        assertEquals(beige.background, resolved.background)
        assertEquals(beige.primary, resolved.primary)
    }

    @Test
    fun `frog specific surfaces follow the dynamic palette`() {
        val colors = dynamicFrogColors(systemBlueScheme, dark = false)

        assertEquals(lerp(systemBlueScheme.primaryContainer, systemBlueScheme.surface, 0.55f), colors.headerTop)
        assertEquals(systemBlueScheme.surface, colors.headerBottom)
        assertEquals(systemBlueScheme.surfaceContainerHigh, colors.chip)
        assertEquals(systemBlueScheme.surfaceContainerLowest, colors.dock.container)
        assertEquals(systemBlueScheme.primary.copy(alpha = 0.08f), colors.folder)
        assertEquals(systemBlueScheme.onSurface, colors.ink)
        assertEquals(systemBlueScheme.onSurfaceVariant, colors.ink2)
    }

    @Test
    fun `reader keeps its page but adopts the dynamic chrome and accent`() {
        val colors = readerColors(AppTheme.WHITE, chromeScheme = systemBlueScheme)
        val pageScheme = colorSchemeFor(AppTheme.WHITE)

        assertEquals(Color.White, colors.background)
        assertEquals(pageScheme.onSurface, colors.text)
        assertEquals(systemBlueScheme.surfaceContainerLowest, colors.chrome)
        assertEquals(systemBlueScheme.primary, colors.accent)
        assertEquals(systemBlueScheme.onPrimary, colors.onAccent)
        assertEquals(systemBlueScheme.onSurfaceVariant, colors.onChromeVariant)
    }

    @Test
    fun `Beige reader chrome stays Beige when Material You is enabled`() {
        val beige = resolveAppColorScheme(AppTheme.SEPIA, systemBlueScheme)
        val colors = readerColors(AppTheme.SEPIA, chromeScheme = beige)

        assertEquals(AppTheme.SEPIA.readingPageBackground, colors.background)
        assertEquals(colors.background, colors.chrome)
        assertEquals(beige.primary, colors.accent)
    }

    @Test
    fun `Beige surfaces keep a restrained warm cast and ordered levels`() {
        val s = colorSchemeFor(AppTheme.SEPIA)
        val surfaces = listOf(s.surfaceContainerLowest, s.surfaceContainerLow,
            s.surfaceContainer, s.surfaceContainerHigh, s.surfaceContainerHighest)
        assertTrue(surfaces.map { it.luminance() }.zipWithNext().all { (a, b) -> a > b })
        assertTrue(s.surfaceContainerLowest.luminance() - s.surface.luminance() >= 0.08f)
        (surfaces + s.surface).forEach { color ->
            assertTrue("Beige must be warm: $color", color.red > color.green && color.green > color.blue)
            assertTrue("Beige must not become ochre: $color", color.red - color.blue < 0.15f)
        }
        assertEquals(s.surfaceContainerLowest, s.floatingSurface)
    }

    @Test
    fun `Beige chrome and list metadata contrast across layered backgrounds`() {
        val s = colorSchemeFor(AppTheme.SEPIA)
        val frog = frogColorsFor(AppTheme.SEPIA, s, dynamicColor = false)
        listOf(frog.headerTop, frog.headerBottom).forEach { header ->
            assertContrast("Beige header title", frog.ink, header)
            assertContrast("Beige search hint", frog.ink2, frog.glass.compositeOver(header))
        }
        assertContrast("Beige cover badge", s.onSurface, frog.pill.compositeOver(Color.Black))
        assertContrast("Beige shelf metadata", s.onSurfaceVariant, frog.folder.compositeOver(s.surface))
        val progressRow = frog.folder.compositeOver(s.surfaceContainer)
        assertContrast("Beige list title", s.onSurface, progressRow)
        assertContrast("Beige list author and format", s.onSurfaceVariant, progressRow)
        assertContrast("Beige list progress", s.primary, progressRow)
        assertTrue("Progress wash must not dominate the text", frog.folder.alpha <= 0.10f)
        assertEquals(s.surfaceContainerLowest, frog.dock.container)
    }

    @Test
    fun `dock icons and labels contrast in every palette`() {
        val palettes = AppTheme.entries.map { theme ->
            theme.name to frogColorsFor(theme, colorSchemeFor(theme), dynamicColor = false).dock
        } + listOf(
            "dynamic light" to dynamicFrogColors(systemBlueScheme, dark = false).dock,
            "dynamic dark" to dynamicFrogColors(systemDarkBlueScheme, dark = true).dock,
        )
        palettes.forEach { (label, colors) ->
            assertContrast("$label inactive tab", colors.content, colors.container, 3f)
            assertContrast("$label selected tab", colors.onSelection, colors.selection)
            assertContrast("$label add button", colors.onAction, colors.action)
        }
        val midnight = palettes.first { it.first == AppTheme.OLED.name }.second
        assertEquals(midnight.selection, midnight.action)
        assertEquals(midnight.onSelection, midnight.onAction)
    }

    @Test
    fun `Beige reader preserves paper and separates enabled controls`() {
        val c = readerColors(AppTheme.SEPIA)
        assertEquals(Color(0xFFF3E7D2), c.background)
        assertEquals("Beige panels must blend into the reading paper", c.background, c.chrome)
        assertEquals("Beige button faces must match the paper", c.background, c.controlButton)
        assertTrue("Insets must remain darker than the paper", c.control.luminance() < c.chrome.luminance())
        assertTrue("Nested insets must remain darker than their group", c.controlStrong.luminance() < c.control.luminance())
        assertContrast("Beige page", c.text, c.background)
        assertContrast("Beige page caption", c.secondaryText, c.background)
        val quote = c.quoteHighlight.compositeOver(c.background)
        assertContrast("Beige saved quote", c.text, quote)
        assertContrast("Beige selection", c.text, c.selection.compositeOver(c.background))
        assertContrast("Beige selection over quote", c.text, c.selection.compositeOver(quote))
        listOf(c.chrome, c.control, c.controlStrong, c.controlButton).forEach { surface ->
            assertEquals(1f, surface.alpha)
            assertContrast("Beige control value", c.onChrome, surface)
            assertContrast("Beige control caption", c.onChromeVariant, surface)
            assertContrast("Beige control action", c.accent, surface)
        }
        assertTrue(c.controlButton.luminance() - c.control.luminance() >= 0.08f)
        assertContrast("Beige selected option", c.onAccent, c.accent)
        assertContrast("Beige progress track", c.progress, c.track, minimum = 3f)
    }

    @Test
    fun `selected reader settings use filled actions with readable labels in every theme`() {
        val palettes = AppTheme.entries.map(::readerColors) + listOf(
            readerColors(AppTheme.WHITE, systemBlueScheme),
            readerColors(AppTheme.OLED, systemDarkBlueScheme),
        )
        palettes.forEach { c ->
            assertContrast("selected setting label", c.onSelectedControl, c.selectedControl)
            assertContrast("selected setting against group", c.selectedControl, c.control.compositeOver(c.chrome), minimum = 3f)
            assertEquals("Selected settings share the action fill", c.accent, c.selectedControl)
            assertEquals("Selected settings share the action foreground", c.onAccent, c.onSelectedControl)
            assertEquals("Filled selections need no extra outline", Color.Transparent, c.selectedControlBorder)
            assertContrast("progress fill", c.progress, c.track.compositeOver(c.chrome), minimum = 3f)
            assertContrast("progress ticks", c.onProgress, c.progress)
        }
        val beige = readerColors(AppTheme.SEPIA)
        assertEquals(1f, beige.selectedControl.alpha)
    }

    @Test
    fun `selection menu keeps icons, labels and colors readable across all themes and Material You`() {
        val palettes = AppTheme.entries.map { it.name to readerColors(it) } + listOf(
            "dynamic light" to readerColors(AppTheme.WHITE, systemBlueScheme),
            "dynamic dark" to readerColors(AppTheme.OLED, systemDarkBlueScheme),
        )
        palettes.forEach { (name, colors) ->
            val toolbar = selectionMenuPalette(colors)
            assertEquals("$name container must be opaque", 1f, toolbar.container.alpha)
            assertContrast("$name toolbar label", toolbar.label, toolbar.container)
            assertContrast("$name toolbar icon", toolbar.icon, toolbar.container, minimum = 3f)
            QuoteColor.entries.forEach { assertContrast("$name $it dot", colors.quoteInk(it), toolbar.container, minimum = 3f) }
        }
    }

    @Test
    fun `profile search categories and chrome preserve WCAG contrast across all themes and Material You`() {
        val configs = listOf(
            Triple("WHITE", colorSchemeFor(AppTheme.WHITE), frogColorsFor(AppTheme.WHITE, colorSchemeFor(AppTheme.WHITE), dynamicColor = false)),
            Triple("SEPIA", colorSchemeFor(AppTheme.SEPIA), frogColorsFor(AppTheme.SEPIA, colorSchemeFor(AppTheme.SEPIA), dynamicColor = false)),
            Triple("OLED", colorSchemeFor(AppTheme.OLED), frogColorsFor(AppTheme.OLED, colorSchemeFor(AppTheme.OLED), dynamicColor = false)),
            Triple("dynamic light", systemBlueScheme, dynamicFrogColors(systemBlueScheme, dark = false)),
            Triple("dynamic dark", systemDarkBlueScheme, dynamicFrogColors(systemDarkBlueScheme, dark = true)),
        )

        configs.forEach { (name, scheme, frog) ->
            val search = frog.profileSearch
            assertEquals("$name search bar opaque", 1f, search.searchBarContainer.alpha)
            assertEquals("$name category order card opaque", 1f, search.categoryOrderContainer.alpha)
            assertEquals("$name drag handle opaque", 1f, search.dragHandleContainer.alpha)

            assertContrast("$name search bar text", scheme.onSurface, search.searchBarContainer)
            assertContrast("$name search bar placeholder", scheme.onSurfaceVariant, search.searchBarContainer)
            assertContrast("$name category order title", scheme.onSurface, search.categoryOrderContainer)
            assertContrast("$name category order subtitle", scheme.onSurfaceVariant, search.categoryOrderContainer)
            assertContrast("$name category order eye active", scheme.primary, search.categoryOrderContainer, minimum = 3f)
            assertContrast("$name category order drag icon", scheme.onSurfaceVariant, search.dragHandleContainer, minimum = 3f)
            assertContrast("$name category order Done button", scheme.onPrimary, scheme.primary)

            val seenHeaderInks = HashSet<Color>()
            val seenContainers = HashSet<Color>()
            ProfileSearchCategory.entries.forEach { category ->
                val p = search.paletteFor(category)
                seenHeaderInks += p.headerInk
                seenContainers += p.cardContainer

                assertEquals("$name $category card opaque", 1f, p.cardContainer.alpha)
                assertEquals("$name $category subtitle opaque", 1f, p.subtitleInk.alpha)
                assertEquals("$name $category highlight opaque", 1f, p.highlightFill.alpha)

                assertContrast("$name $category header on canvas", p.headerInk, scheme.surface)
                assertContrast("$name $category title on card", p.titleInk, p.cardContainer)
                assertContrast("$name $category subtitle on card", p.subtitleInk, p.cardContainer)
                assertContrast("$name $category accent on card", p.accentInk, p.cardContainer)
                assertContrast("$name $category highlight ink on fill", p.highlightInk, p.highlightFill)
                assertContrast("$name $category icon on badge", p.iconInk, p.iconBadgeContainer, minimum = 3f)
            }
            val categoryCount = ProfileSearchCategory.entries.size
            assertEquals("$name must have a distinct header ink for each category", categoryCount, seenHeaderInks.size)
            assertEquals("$name must have a distinct card container for each category", categoryCount, seenContainers.size)
        }
    }

    @Test
    fun `reading log controls, statuses, verdict badges, and notes preserve contrast across all themes`() {
        val configs = listOf(
            Triple("WHITE", colorSchemeFor(AppTheme.WHITE), frogColorsFor(AppTheme.WHITE, colorSchemeFor(AppTheme.WHITE), dynamicColor = false)),
            Triple("SEPIA", colorSchemeFor(AppTheme.SEPIA), frogColorsFor(AppTheme.SEPIA, colorSchemeFor(AppTheme.SEPIA), dynamicColor = false)),
            Triple("OLED", colorSchemeFor(AppTheme.OLED), frogColorsFor(AppTheme.OLED, colorSchemeFor(AppTheme.OLED), dynamicColor = false)),
            Triple("dynamic light", systemBlueScheme, dynamicFrogColors(systemBlueScheme, dark = false)),
            Triple("dynamic dark", systemDarkBlueScheme, dynamicFrogColors(systemDarkBlueScheme, dark = true)),
        )

        configs.forEach { (name, scheme, frog) ->
            val log = frog.readingLog
            assertEquals("$name note container opaque", 1f, log.noteContainer.alpha)
            assertContrast("$name filter count", scheme.onSurface, scheme.dockSurface)
            assertContrast("$name filter label", scheme.onSurfaceVariant, scheme.dockSurface)
            assertContrast("$name selected filter tab", scheme.onHighlightSurface, scheme.highlightSurface)
            assertContrast("$name note collapsed", scheme.onSurfaceVariant, log.noteContainer)
            assertContrast("$name note expanded", scheme.onSurface, log.noteContainer)

            listOf(
                "inProgress" to log.inProgress,
                "finished" to log.finished,
                "abandoned" to log.abandoned,
            ).forEach { (pillName, pill) ->
                assertEquals("$name $pillName opaque", 1f, pill.fill.alpha)
                assertContrast("$name $pillName ink", pill.ink, pill.fill)
            }

            listOf(
                "verdict5" to log.verdict5,
                "verdict4" to log.verdict4,
                "verdict3" to log.verdict3,
                "verdict2" to log.verdict2,
                "verdict1" to log.verdict1,
            ).forEach { (verdictName, badge) ->
                assertEquals("$name $verdictName fill opaque", 1f, badge.fill.alpha)
                assertContrast("$name $verdictName ink", badge.ink, badge.fill)
            }
        }

        val lightLog = frogColorsFor(AppTheme.WHITE, colorSchemeFor(AppTheme.WHITE), dynamicColor = false).readingLog
        listOf(
            lightLog.noteContainer,
            lightLog.abandoned.fill,
        ).forEach { color ->
            assertTrue("Light reading log neutral has yellow cast: $color", color.blue >= color.red)
            assertTrue("Light reading log neutral has olive cast: $color", color.blue >= color.green)
            assertTrue(
                "Light reading log neutral is too saturated: $color",
                maxOf(color.red, color.green, color.blue) - minOf(color.red, color.green, color.blue) < 0.04f,
            )
        }
    }

    @Test
    fun `storage segment colors maintain distinct hues and 3 to 1 contrast on cards across all themes`() {
        val configs = listOf(
            Triple("WHITE", colorSchemeFor(AppTheme.WHITE), frogColorsFor(AppTheme.WHITE, colorSchemeFor(AppTheme.WHITE), dynamicColor = false)),
            Triple("SEPIA", colorSchemeFor(AppTheme.SEPIA), frogColorsFor(AppTheme.SEPIA, colorSchemeFor(AppTheme.SEPIA), dynamicColor = false)),
            Triple("OLED", colorSchemeFor(AppTheme.OLED), frogColorsFor(AppTheme.OLED, colorSchemeFor(AppTheme.OLED), dynamicColor = false)),
            Triple("dynamic light", systemBlueScheme, dynamicFrogColors(systemBlueScheme, dark = false)),
            Triple("dynamic dark", systemDarkBlueScheme, dynamicFrogColors(systemDarkBlueScheme, dark = true)),
        )

        configs.forEach { (name, scheme, frog) ->
            val segments = frog.storageSegments
            val entries = listOf(
                "books" to segments.books,
                "covers" to segments.covers,
                "fonts" to segments.fonts,
                "cache" to segments.cache,
                "data" to segments.data,
            )
            entries.forEach { (label, color) ->
                assertEquals("$name storage $label must be opaque", 1f, color.alpha)
                assertContrast(
                    "$name storage $label on card",
                    color,
                    scheme.surfaceContainerLowest,
                    minimum = 3f,
                )
            }
            assertEquals(
                "$name storage segments must stay visually distinct",
                entries.size,
                entries.map { it.second }.toSet().size,
            )
        }
    }

    @Test
    fun `markdown highlights keep body text readable across all themes and Material You`() {
        val palettes = listOf(
            "WHITE" to readerColors(AppTheme.WHITE),
            "SEPIA" to readerColors(AppTheme.SEPIA),
            "OLED" to readerColors(AppTheme.OLED),
            "dynamic light" to readerColors(AppTheme.WHITE, systemBlueScheme),
            "dynamic dark" to readerColors(AppTheme.OLED, systemDarkBlueScheme),
        )
        val expectedKeys = setOf("default", "red", "orange", "yellow", "green", "blue", "purple")

        palettes.forEach { (name, colors) ->
            assertEquals("$name highlight keys", expectedKeys, colors.markdownHighlights.keys)
            assertEquals(colors.markdownHighlights.getValue("default"), colors.markdownHighlight(null))
            assertEquals(colors.markdownHighlights.getValue("default"), colors.markdownHighlight("unknown"))

            colors.markdownHighlights.forEach { (key, rawFill) ->
                val composited = rawFill.compositeOver(colors.background)
                assertContrast("$name markdown highlight '$key' text", colors.text, composited)
                if (name == "OLED" || name == "dynamic dark") {
                    assertContrast(
                        "$name markdown highlight '$key' visibility on black",
                        composited,
                        colors.background,
                        minimum = 3f,
                    )
                }
            }
        }
    }

    @Test
    fun `markdown callouts preserve text, title, and accent contrast for all 13 canonical types`() {
        val palettes = listOf(
            "WHITE" to readerColors(AppTheme.WHITE),
            "SEPIA" to readerColors(AppTheme.SEPIA),
            "OLED" to readerColors(AppTheme.OLED),
            "dynamic light" to readerColors(AppTheme.WHITE, systemBlueScheme),
            "dynamic dark" to readerColors(AppTheme.OLED, systemDarkBlueScheme),
        )
        val expectedTypes = setOf(
            "note", "abstract", "info", "todo", "tip", "success", "question",
            "warning", "failure", "danger", "bug", "example", "quote",
        )

        palettes.forEach { (name, colors) ->
            assertEquals("$name callout keys", expectedTypes, colors.markdownCallouts.keys)
            colors.markdownCallouts.forEach { (type, callout) ->
                assertEquals("$name callout '$type' background opaque", 1f, callout.background.alpha)
                assertEquals("$name callout '$type' title opaque", 1f, callout.titleColor.alpha)
                assertEquals("$name callout '$type' accent opaque", 1f, callout.accent.alpha)

                assertContrast("$name callout '$type' title on background", callout.titleColor, callout.background)
                assertContrast("$name callout '$type' body text on background", colors.text, callout.background)
                assertContrast("$name callout '$type' secondary text on background", colors.secondaryText, callout.background)
                assertContrast("$name callout '$type' accent on background", callout.accent, callout.background, minimum = 3f)
                assertContrast("$name callout '$type' accent on page", callout.accent, colors.background, minimum = 3f)
            }
        }

        // Verify Obsidian alias normalization resolves all 14 aliases cleanly.
        val light = readerColors(AppTheme.WHITE)
        mapOf(
            "summary" to "abstract",
            "tldr" to "abstract",
            "hint" to "tip",
            "important" to "tip",
            "check" to "success",
            "done" to "success",
            "help" to "question",
            "faq" to "question",
            "caution" to "warning",
            "attention" to "warning",
            "fail" to "failure",
            "missing" to "failure",
            "error" to "danger",
            "cite" to "quote",
            "UNKNOWN_CALLOUT" to "note",
        ).forEach { (alias, canonical) ->
            assertEquals("alias '$alias' -> '$canonical'", light.markdownCallouts.getValue(canonical), light.markdownCallout(alias))
        }
    }

    @Test
    fun `markdown syntax tokens and diff lines achieve WCAG contrast across all themes and Material You`() {
        val palettes = listOf(
            "WHITE" to readerColors(AppTheme.WHITE),
            "SEPIA" to readerColors(AppTheme.SEPIA),
            "OLED" to readerColors(AppTheme.OLED),
            "dynamic light" to readerColors(AppTheme.WHITE, systemBlueScheme),
            "dynamic dark" to readerColors(AppTheme.OLED, systemDarkBlueScheme),
        )

        palettes.forEach { (name, colors) ->
            val syntax = colors.markdownSyntax
            val codeBg = colors.codeBlockBackground.compositeOver(colors.background)
            assertEquals("$name codeBlockBackground opaque", 1f, colors.codeBlockBackground.alpha)
            assertContrast("$name body text on codeBlockBackground", colors.text, codeBg)

            val foregroundTokens = listOf(
                "keyword" to syntax.keyword,
                "string" to syntax.string,
                "number" to syntax.number,
                "comment" to syntax.comment,
                "type" to syntax.type,
                "function" to syntax.function,
                "operator" to syntax.operator,
                "attribute" to syntax.attribute,
                "diffAdded" to syntax.diffAdded,
                "diffDeleted" to syntax.diffDeleted,
            )
            foregroundTokens.forEach { (role, color) ->
                assertEquals("$name syntax '$role' opaque", 1f, color.alpha)
                assertContrast("$name syntax '$role' on codeBlockBackground", color, codeBg)
            }
            assertEquals(
                "$name core syntax roles should be visually distinct",
                8,
                foregroundTokens.take(8).map { it.second }.toSet().size,
            )

            val diffAddBg = syntax.diffAddedBg.compositeOver(codeBg)
            val diffDelBg = syntax.diffDeletedBg.compositeOver(codeBg)
            assertContrast("$name diffAdded on diffAddedBg", syntax.diffAdded, diffAddBg)
            assertContrast("$name text on diffAddedBg", colors.text, diffAddBg)
            assertContrast("$name diffDeleted on diffDeletedBg", syntax.diffDeleted, diffDelBg)
            assertContrast("$name text on diffDeletedBg", colors.text, diffDelBg)
        }
    }

    @Test
    fun `markdown code chrome, pills, kbd, properties, links, and embed cards pass contrast and opacity rules`() {
        val palettes = listOf(
            "WHITE" to readerColors(AppTheme.WHITE),
            "SEPIA" to readerColors(AppTheme.SEPIA),
            "OLED" to readerColors(AppTheme.OLED),
            "dynamic light" to readerColors(AppTheme.WHITE, systemBlueScheme),
            "dynamic dark" to readerColors(AppTheme.OLED, systemDarkBlueScheme),
            "dynamic dark bright primary" to readerColors(AppTheme.OLED, systemDarkBlueScheme.copy(primary = Color.White)),
        )

        palettes.forEach { (name, colors) ->
            // Enabled metadata text colors must never be alpha-faded.
            listOf(
                "codeHeaderText" to colors.codeHeaderText,
                "tagPillText" to colors.tagPillText,
                "kbdText" to colors.kbdText,
                "propertiesKeyText" to colors.propertiesKeyText,
                "unresolvedLinkText" to colors.unresolvedLinkText,
            ).forEach { (label, ink) ->
                assertEquals("$name $label must be opaque (alpha == 1f)", 1f, ink.alpha)
            }

            // Surfaces and borders must remain opaque.
            listOf(
                "codeBlockBackground" to colors.codeBlockBackground,
                "codeBlockBorder" to colors.codeBlockBorder,
                "codeHeaderBackground" to colors.codeHeaderBackground,
                "tagPillBackground" to colors.tagPillBackground,
                "tagPillBorder" to colors.tagPillBorder,
                "kbdBackground" to colors.kbdBackground,
                "kbdBorder" to colors.kbdBorder,
                "propertiesBackground" to colors.propertiesBackground,
                "propertiesBorder" to colors.propertiesBorder,
                "embedCardBackground" to colors.embedCardBackground,
                "embedCardBorder" to colors.embedCardBorder,
            ).forEach { (label, color) ->
                assertEquals("$name $label must be opaque", 1f, color.alpha)
            }

            // Text foregrounds >= 4.5:1 on their respective surfaces.
            assertContrast("$name codeHeaderText on codeHeaderBackground", colors.codeHeaderText, colors.codeHeaderBackground)
            assertContrast("$name tagPillText on tagPillBackground", colors.tagPillText, colors.tagPillBackground)
            assertContrast("$name kbdText on kbdBackground", colors.kbdText, colors.kbdBackground)
            assertContrast("$name propertiesKeyText on propertiesBackground", colors.propertiesKeyText, colors.propertiesBackground)
            assertContrast("$name text on propertiesBackground", colors.text, colors.propertiesBackground)
            assertContrast("$name secondaryText on propertiesBackground", colors.secondaryText, colors.propertiesBackground)
            assertContrast("$name unresolvedLinkText on page", colors.unresolvedLinkText, colors.background)
            assertContrast("$name text on embedCardBackground", colors.text, colors.embedCardBackground)
            assertContrast("$name secondaryText on embedCardBackground", colors.secondaryText, colors.embedCardBackground)

            // Key borders / controls >= 3.0:1 against both container and page background.
            assertContrast("$name codeBlockBorder on codeBlockBackground", colors.codeBlockBorder, colors.codeBlockBackground, minimum = 3f)
            assertContrast("$name codeBlockBorder on codeHeaderBackground", colors.codeBlockBorder, colors.codeHeaderBackground, minimum = 3f)
            assertContrast("$name codeBlockBorder on page", colors.codeBlockBorder, colors.background, minimum = 3f)
            assertContrast("$name tagPillBorder on tagPillBackground", colors.tagPillBorder, colors.tagPillBackground, minimum = 3f)
            assertContrast("$name tagPillBorder on page", colors.tagPillBorder, colors.background, minimum = 3f)
            assertContrast("$name kbdBorder on kbdBackground", colors.kbdBorder, colors.kbdBackground, minimum = 3f)
            assertContrast("$name kbdBorder on page", colors.kbdBorder, colors.background, minimum = 3f)
            assertContrast("$name propertiesBorder on propertiesBackground", colors.propertiesBorder, colors.propertiesBackground, minimum = 3f)
            assertContrast("$name propertiesBorder on page", colors.propertiesBorder, colors.background, minimum = 3f)
            assertContrast("$name embedCardBorder on embedCardBackground", colors.embedCardBorder, colors.embedCardBackground, minimum = 3f)
            assertContrast("$name embedCardBorder on page", colors.embedCardBorder, colors.background, minimum = 3f)
        }
    }

    @Test
    fun `markdown neutral surfaces respect Light cool neutrality, Beige fixed warmth, and Material You`() {
        // Light neutral Markdown containers and borders must carry zero yellow/olive cast.
        val light = readerColors(AppTheme.WHITE)
        listOf(
            "codeBlockBackground" to light.codeBlockBackground,
            "codeBlockBorder" to light.codeBlockBorder,
            "codeHeaderBackground" to light.codeHeaderBackground,
            "kbdBackground" to light.kbdBackground,
            "kbdBorder" to light.kbdBorder,
            "propertiesBackground" to light.propertiesBackground,
            "propertiesBorder" to light.propertiesBorder,
            "embedCardBackground" to light.embedCardBackground,
            "embedCardBorder" to light.embedCardBorder,
            "quoteCalloutBackground" to light.markdownCallouts.getValue("quote").background,
        ).forEach { (label, color) ->
            assertTrue("Light $label has yellow cast: $color", color.blue >= color.red)
            assertTrue("Light $label has olive cast: $color", color.blue >= color.green)
            assertTrue(
                "Light $label is too saturated: $color",
                maxOf(color.red, color.green, color.blue) - minOf(color.red, color.green, color.blue) < 0.04f,
            )
        }

        // Beige neutral Markdown surfaces keep restrained linen/taupe warmth and ignore Material You.
        val beige = readerColors(AppTheme.SEPIA)
        val beigeWithDynamic = readerColors(AppTheme.SEPIA, chromeScheme = systemBlueScheme)
        assertEquals(beige.markdownHighlights, beigeWithDynamic.markdownHighlights)
        assertEquals(beige.markdownCallouts, beigeWithDynamic.markdownCallouts)
        assertEquals(beige.markdownSyntax, beigeWithDynamic.markdownSyntax)
        assertEquals(beige.codeBlockBackground, beigeWithDynamic.codeBlockBackground)
        assertEquals(beige.tagPillBackground, beigeWithDynamic.tagPillBackground)
        assertEquals(beige.propertiesBackground, beigeWithDynamic.propertiesBackground)
        listOf(
            "codeBlockBackground" to beige.codeBlockBackground,
            "codeHeaderBackground" to beige.codeHeaderBackground,
            "kbdBackground" to beige.kbdBackground,
            "propertiesBackground" to beige.propertiesBackground,
            "embedCardBackground" to beige.embedCardBackground,
            "quoteCalloutBackground" to beige.markdownCallouts.getValue("quote").background,
        ).forEach { (label, color) ->
            assertTrue("Beige $label must stay warm: $color", color.red > color.green && color.green > color.blue)
            assertTrue("Beige $label must not become ochre: $color", color.red - color.blue < 0.15f)
        }

        // Material You Light & Midnight adopt dynamic scheme containers and tag pills without fixed forest leaks.
        val dynamicLight = readerColors(AppTheme.WHITE, systemBlueScheme)
        assertEquals(systemBlueScheme.primaryContainer, dynamicLight.tagPillBackground)
        assertEquals(systemBlueScheme.onPrimaryContainer, dynamicLight.tagPillText)
        assertEquals(systemBlueScheme.surfaceContainerLow, dynamicLight.codeBlockBackground)
        assertEquals(systemBlueScheme.surfaceContainerHigh, dynamicLight.codeHeaderBackground)

        val dynamicDark = readerColors(AppTheme.OLED, systemDarkBlueScheme)
        assertEquals(systemDarkBlueScheme.primaryContainer, dynamicDark.tagPillBackground)
        assertEquals(systemDarkBlueScheme.onPrimaryContainer, dynamicDark.tagPillText)
        assertEquals(systemDarkBlueScheme.surfaceContainerLow, dynamicDark.codeBlockBackground)
        assertEquals(systemDarkBlueScheme.surfaceContainerHigh, dynamicDark.codeHeaderBackground)
    }

    @Test
    fun `vault covers show their label and notes in every theme`() {
        val palettes = AppTheme.entries.map { theme ->
            val scheme = colorSchemeFor(theme)
            theme.name to (scheme to frogColorsFor(theme, scheme, dynamicColor = false))
        } + listOf(
            "DynamicLight" to (systemBlueScheme to dynamicFrogColors(systemBlueScheme, dark = false)),
            "DynamicDark" to (systemDarkBlueScheme to dynamicFrogColors(systemDarkBlueScheme, dark = true)),
        )

        palettes.forEach { (name, pair) ->
            val scheme = pair.first
            val cover = vaultCoverColor(scheme)
            assertContrast("$name vault label", scheme.primary, cover)
            assertContrast("$name vault note", scheme.onSurface, scheme.cardSurface)
            assertTrue("$name notes must stand out on a vault cover",
                kotlin.math.abs(scheme.cardSurface.luminance() - cover.luminance()) >= 0.005f)
        }
    }

    @Test
    fun `markdown canvas palette preserves contrast, card lift, and all six Obsidian presets across themes`() {
        val palettes = AppTheme.entries.map { theme ->
            theme.name to readerColors(theme)
        } + listOf(
            "DynamicLight" to readerColors(AppTheme.WHITE, systemBlueScheme),
            "DynamicDark" to readerColors(AppTheme.OLED, systemDarkBlueScheme),
        )

        palettes.forEach { (name, colors) ->
            val canvas = colors.canvasPalette
            assertEquals("$name canvas must provide presets 1..6", (1..6).toSet(), canvas.presetColors.keys)
            canvas.presetColors.forEach { (index, color) ->
                assertEquals("$name canvas preset $index opaque", 1f, color.alpha)
            }
            listOf(canvas.board, canvas.card, canvas.group, canvas.dot, canvas.edge).forEach {
                assertEquals("$name canvas fills and lines opaque", 1f, it.alpha)
            }
            assertContrast("$name canvas header", canvas.ink, canvas.board)
            assertContrast("$name canvas header detail", canvas.quietInk, canvas.board)
            (listOf(null) + canvas.presetColors.values).forEach { accent ->
                listOf(canvas.card, canvas.group).forEach { fill ->
                    val tinted = canvas.tinted(fill, accent)
                    assertContrast("$name canvas text on $accent", canvas.ink, tinted)
                    assertContrast("$name canvas table heading on $accent", canvas.ink, canvas.inset.compositeOver(tinted))
                }
            }
            listOf(canvas.board, canvas.group).forEach { assertContrast("$name canvas edge", canvas.edge, it, minimum = 3f) }
            listOf(canvas.board, canvas.group).forEach {
                assertTrue("$name canvas cards must separate from what is under them", kotlin.math.abs(canvas.card.luminance() - it.luminance()) >= 0.0015f)
            }
            assertTrue("$name canvas cards must separate from the board", kotlin.math.abs(canvas.card.luminance() - canvas.board.luminance()) >= 0.005f)
        }
    }

    @Test
    fun `a canvas never takes its page from one theme and its words from another`() {
        val shown = AppTheme.entries.associateWith(::colorSchemeFor)
        // The app follows the system: a light theme is stored, a dark one is on the screen, and the other way round.
        shown.forEach { (theme, scheme) ->
            AppTheme.entries.forEach { stored ->
                val canvas = readerColors(stored, scheme).canvasPalette
                assertEquals("$stored stored, $theme shown", scheme.surface, canvas.board)
                assertContrast("$stored stored, $theme shown", canvas.ink, canvas.board)
                assertContrast("$stored stored, $theme shown, card", canvas.ink, canvas.card)
            }
        }
    }

    @Test
    fun `segmented bottom dock, morphed add menu, and hero percentage preserve contrast across all themes`() {
        val schemes = AppTheme.entries.map { it.name to colorSchemeFor(it) } + listOf(
            "DynamicLight" to systemBlueScheme,
            "DynamicDark" to systemDarkBlueScheme,
        )
        val sampleCoverAccents = listOf(
            Color(0xFFD98541), // Dune orange
            Color(0xFF4F82C0), // Cool blue
            Color(0xFF7B9E6B), // Sage green
            Color(0xFF9C5C78), // Muted plum
        )
        schemes.forEach { (name, scheme) ->
            val card = scheme.cardSurface
            val inset = scheme.cardInsetSurface
            val activeTabBg = lerp(card, scheme.primary, 0.14f)
            val isLight = scheme.surface.luminance() > 0.5f

            assertEquals("$name cardSurface opaque", 1f, card.alpha)
            assertEquals("$name cardInsetSurface opaque", 1f, inset.alpha)
            assertContrast("$name active dock tab foreground", scheme.primary, activeTabBg)
            assertContrast("$name inactive dock tab foreground", scheme.onSurfaceVariant, card)
            assertContrast("$name closed add segment icon", scheme.primary, card)
            assertContrast("$name open add segment icon", scheme.onPrimary, scheme.primary)
            assertContrast("$name morphed add menu label", scheme.onSurface, inset)
            assertContrast("$name morphed add menu default icon", scheme.primary, inset, minimum = 3f)

            val neutralPctInk = lerp(scheme.onSurfaceVariant, scheme.onSurface, 0.68f)
            val subtitleColor = lerp(scheme.onSurfaceVariant, scheme.onSurface, 0.35f)
            val heroFillAlpha = if (isLight) 0.21f else 0.34f
            sampleCoverAccents.forEachIndexed { idx, coverAccent ->
                val pctColor = lerp(neutralPctInk, coverAccent, 0.22f)
                val tintedHeroBg = coverAccent.copy(alpha = heroFillAlpha).compositeOver(card)
                assertContrast("$name hero calm pct #$idx", pctColor, card)
                assertContrast("$name hero title over progress fill #$idx", scheme.onSurface, tintedHeroBg)
                assertContrast("$name hero subtitle over progress fill #$idx", subtitleColor, tintedHeroBg)
                assertContrast("$name hero calm pct over progress fill #$idx", pctColor, tintedHeroBg)
                val menuTint = lerp(scheme.onSurface, coverAccent, if (isLight) 0.42f else 0.52f)
                assertContrast("$name morphed menu cover-tinted icon #$idx", menuTint, inset, minimum = 3f)
            }
        }
    }

    @Test
    fun `theme settings segmented cards, icon tiles, and day-night headers preserve contrast across all themes`() {
        val schemes = AppTheme.entries.map { it.name to colorSchemeFor(it) } + listOf(
            "DynamicLight" to systemBlueScheme,
            "DynamicDark" to systemDarkBlueScheme,
        )
        schemes.forEach { (name, scheme) ->
            val card = scheme.cardSurface
            val inset = scheme.cardInsetSurface
            val activeSegment = lerp(card, scheme.primary, 0.14f)
            val iconTile = lerp(inset, scheme.primary, 0.16f)

            assertContrast("$name theme card title", scheme.onSurface, card)
            assertContrast("$name theme card subtitle", scheme.onSurfaceVariant, card)
            assertContrast("$name theme icon on tonal tile", scheme.primary, iconTile, minimum = 3f)
            assertContrast("$name active day/night now badge", scheme.primary, activeSegment)
            assertContrast("$name unselected books-per-row number on inset track", scheme.onSurfaceVariant, inset)
            assertContrast("$name selected books-per-row thumb", scheme.onPrimary, scheme.primary)
            assertContrast("$name preview corner badge icon", scheme.onPrimary, scheme.primary)
            assertTrue(
                "$name cardSurface must lift above canvas (never sunken)",
                card.luminance() > scheme.surface.luminance(),
            )
        }
    }
}
