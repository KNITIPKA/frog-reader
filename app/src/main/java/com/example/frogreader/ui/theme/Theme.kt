package com.example.frogreader.ui.theme

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.ProfileSearchCategory
import com.example.frogreader.data.model.QuoteColor

/**
 * App-wide theme: Material 3 Expressive with the springy motion scheme.
 *
 * The fixed Light palette uses clean neutral surfaces and a forest accent; see
 * docs/light-theme.md for role assignments. On Android 12+, Material You can own the full
 * Material palette, including neutral surfaces and backgrounds, for Light and
 * Midnight. Beige is deliberately excluded and always keeps its warm palette;
 * see docs/beige-theme.md for its component and contrast contract.
 *
 * Hex literals live ONLY in this file — composables read
 * `MaterialTheme.colorScheme.*` or [LocalFrogColors].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FrogReaderTheme(
    theme: AppTheme,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = appColorSchemeFor(theme, dynamicColor)
    val extras = frogColorsFor(theme, colorScheme, dynamicColor)

    CompositionLocalProvider(LocalFrogColors provides extras) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}

/**
 * Resolves the palette for app chrome. Dynamic colour deliberately returns the
 * complete system scheme: Material You's subtly tinted neutral roles are what
 * make backgrounds and cards feel related to the wallpaper without painting
 * the whole app in the accent colour.
 */
@Composable
fun appColorSchemeFor(theme: AppTheme, dynamicColor: Boolean): ColorScheme {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(theme, dynamicColor, context, configuration) {
        val dynamicScheme = if (
            dynamicColor &&
            theme != AppTheme.SEPIA &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        ) {
            if (theme.isDark()) {
                dynamicDarkColorScheme(context)
            } else {
                dynamicLightColorScheme(context)
            }
        } else {
            null
        }
        resolveAppColorScheme(theme, dynamicScheme)
    }
}

internal fun resolveAppColorScheme(
    theme: AppTheme,
    dynamicScheme: ColorScheme?,
): ColorScheme = if (theme == AppTheme.SEPIA) {
    colorSchemeFor(theme)
} else {
    dynamicScheme ?: colorSchemeFor(theme)
}

/** True when the theme needs light status-bar icons. */
fun AppTheme.isDark(): Boolean = this == AppTheme.OLED

/**
 * The palette of a theme that is not necessarily the active one. Needed by the
 * reader, which paints its page from these roles and also previews all three
 * themes side by side in its settings sheet — so it cannot just read the
 * ambient `MaterialTheme.colorScheme`.
 */
fun colorSchemeFor(theme: AppTheme): ColorScheme = when (theme) {
    AppTheme.WHITE -> LightColorScheme
    AppTheme.SEPIA -> BeigeColorScheme
    AppTheme.OLED -> MidnightColorScheme
}

/** The name shown in the theme picker — the stored enum names never change. */
val AppTheme.displayNameRes: Int
    get() = when (this) {
        AppTheme.WHITE -> com.example.frogreader.R.string.theme_light
        AppTheme.SEPIA -> com.example.frogreader.R.string.theme_beige
        AppTheme.OLED -> com.example.frogreader.R.string.theme_midnight
    }

val AppTheme.descriptionRes: Int
    get() = when (this) {
        AppTheme.WHITE -> com.example.frogreader.R.string.theme_light_note
        AppTheme.SEPIA -> com.example.frogreader.R.string.theme_beige_note
        AppTheme.OLED -> com.example.frogreader.R.string.theme_midnight_note
    }

/** The two halves of the 44dp swatch in the theme picker: surface / accent. */
val AppTheme.swatch: Pair<Color, Color>
    get() = colorSchemeFor(this).let { it.surface to it.primary }

/** Floating controls stay light on light palettes, including Material You. */
val ColorScheme.floatingSurface: Color
    get() = if (surface.luminance() > 0.5f) surfaceContainerLowest else surfaceContainerHigh

/** Saved highlight colors share named inks across the page, picker and quote cards. */
fun ColorScheme.quoteInk(color: QuoteColor): Color {
    val dark = surface.luminance() < 0.5f
    return when (color) {
        QuoteColor.DEFAULT -> primary
        QuoteColor.BLUE -> if (dark) Color(0xFF8EBBE8) else Color(0xFF28689D)
        QuoteColor.ROSE -> if (dark) Color(0xFFEAA0B6) else Color(0xFFA34564)
        QuoteColor.AMBER -> if (dark) Color(0xFFE6BD72) else Color(0xFF976B13)
        QuoteColor.VIOLET -> if (dark) Color(0xFFC3ADE8) else Color(0xFF7754A2)
    }
}

/** Reading paper is stable even when app surfaces are redesigned. */
val AppTheme.readingPageBackground: Color
    get() = when (this) {
        AppTheme.WHITE -> Color.White
        AppTheme.SEPIA -> Color(0xFFF3E7D2)
        AppTheme.OLED -> Color.Black
    }

/**
 * Text laid over cover artwork, and the veil under it. The same in every
 * palette: what they sit on is the picture, not the theme, so a light theme's
 * dark ink would vanish into a dark cover just as often as it would not.
 */
val CoverCaptionInk = Color(0xFFFFFFFF)
val CoverCaptionScrim = Color(0xFF060908)

// ------------------------------------------------------------ extra colors

enum class ProfileLandscapeStyle { FOREST, DUNES, NIGHT }

/** Decorative art and its foreground controls belong to the profile only. */
@Immutable
data class ProfileLandscapeColors(
    val style: ProfileLandscapeStyle,
    val distant: Color,
    val middle: Color,
    val foreground: Color,
    val detail: Color,
    val celestial: Color,
    val action: Color,
    val onAction: Color,
    val actionBorder: Color,
    val actionIcon: Color = onAction,
    val actionIconBackground: Color = onAction.copy(alpha = .12f),
    val actionSecondary: Color = onAction,
)

/** Semantic palette for a single category section in Profile Global Search. */
@Immutable
data class ProfileSearchCategoryPalette(
    val headerInk: Color,
    val cardContainer: Color,
    val cardBorder: Color,
    val cardDivider: Color,
    val iconBadgeContainer: Color,
    val iconInk: Color,
    val titleInk: Color,
    val subtitleInk: Color,
    val accentInk: Color,
    val highlightFill: Color,
    val highlightInk: Color,
)

/** Chrome and category palettes for Profile Global Search. */
@Immutable
data class ProfileSearchColors(
    val searchBarContainer: Color,
    val searchBarBorder: Color,
    val categoryOrderContainer: Color,
    val categoryOrderBorder: Color,
    val dragHandleContainer: Color,
    val quotes: ProfileSearchCategoryPalette,
    val bookmarks: ProfileSearchCategoryPalette,
    val readingQueue: ProfileSearchCategoryPalette,
    val readingLog: ProfileSearchCategoryPalette,
) {
    fun paletteFor(category: ProfileSearchCategory): ProfileSearchCategoryPalette = when (category) {
        ProfileSearchCategory.QUOTES -> quotes
        ProfileSearchCategory.BOOKMARKS -> bookmarks
        ProfileSearchCategory.READING_QUEUE -> readingQueue
        ProfileSearchCategory.READING_LOG -> readingLog
    }
}

/** Split two-part status pill palette for Reading Log cards. */
@Immutable
data class ReadingLogSplitPillColors(
    val leadingFill: Color,
    val leadingInk: Color,
    val trailingFill: Color,
    val trailingInk: Color,
    val border: Color,
)

/** Qualitative verdict badge palette for Reading Log ratings. */
@Immutable
data class ReadingLogBadgeColors(
    val fill: Color,
    val ink: Color,
    val border: Color,
)

/** Reading Log hub, card, split-pill, verdict, and review-note palette. */
@Immutable
data class ReadingLogColors(
    val filterTrack: Color,
    val filterBorder: Color,
    val cardBorder: Color,
    val noteContainer: Color,
    val noteBorder: Color,
    val inProgress: ReadingLogSplitPillColors,
    val finished: ReadingLogSplitPillColors,
    val abandoned: ReadingLogSplitPillColors,
    val verdict5: ReadingLogBadgeColors,
    val verdict4: ReadingLogBadgeColors,
    val verdict3: ReadingLogBadgeColors,
    val verdict2: ReadingLogBadgeColors,
    val verdict1: ReadingLogBadgeColors,
)

/** Semantic bar and legend segment palette for Storage settings. */
@Immutable
data class StorageSegmentColors(
    val books: Color,
    val covers: Color,
    val fonts: Color,
    val cache: Color,
    val data: Color,
)

/** Semantic callout accent bar, container background, and title ink for Markdown callouts. */
@Immutable
data class MarkdownCalloutColors(
    val accent: Color,
    val background: Color,
    val titleColor: Color,
)

/** Semantic syntax-highlighting and diff colors for Markdown code blocks. */
@Immutable
data class MarkdownSyntaxColors(
    val keyword: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val type: Color,
    val function: Color,
    val operator: Color,
    val attribute: Color,
    val diffAdded: Color,
    val diffDeleted: Color,
    val diffAddedBg: Color,
    val diffDeletedBg: Color,
)

/** Canonical Obsidian highlight palette keys supported on [com.example.frogreader.ui.reader.ReaderColors]. */
val MARKDOWN_HIGHLIGHT_KEYS: List<String> = listOf(
    "default",
    "red",
    "orange",
    "yellow",
    "green",
    "blue",
    "purple",
)

/** Canonical Obsidian callout types supported on [com.example.frogreader.ui.reader.ReaderColors]. */
val MARKDOWN_CALLOUT_TYPES: List<String> = listOf(
    "note",
    "abstract",
    "info",
    "todo",
    "tip",
    "success",
    "question",
    "warning",
    "failure",
    "danger",
    "bug",
    "example",
    "quote",
)

/** Maps any Obsidian callout type or alias (case-insensitive) to one of [MARKDOWN_CALLOUT_TYPES]. */
fun canonicalMarkdownCalloutType(type: String?): String = when (type?.trim()?.lowercase()) {
    "abstract", "summary", "tldr" -> "abstract"
    "info" -> "info"
    "todo" -> "todo"
    "tip", "hint", "important" -> "tip"
    "success", "check", "done" -> "success"
    "question", "help", "faq" -> "question"
    "warning", "caution", "attention" -> "warning"
    "failure", "fail", "missing" -> "failure"
    "danger", "error" -> "danger"
    "bug" -> "bug"
    "example" -> "example"
    "quote", "cite" -> "quote"
    else -> "note"
}

/** Internal Markdown reading-surface palette bundle keeping all hex literals in Theme.kt. */
@Immutable
internal data class MarkdownReaderPalette(
    val markdownHighlights: Map<String, Color>,
    val markdownCallouts: Map<String, MarkdownCalloutColors>,
    val markdownSyntax: MarkdownSyntaxColors,
    val codeBlockBackground: Color,
    val codeBlockBorder: Color,
    val codeHeaderBackground: Color,
    val codeHeaderText: Color,
    val tagPillBackground: Color,
    val tagPillText: Color,
    val tagPillBorder: Color,
    val kbdBackground: Color,
    val kbdBorder: Color,
    val kbdText: Color,
    val propertiesBackground: Color,
    val propertiesBorder: Color,
    val propertiesKeyText: Color,
    val unresolvedLinkText: Color,
    val embedCardBackground: Color,
    val embedCardBorder: Color,
)

/**
 * App-specific surfaces and decoration. Controls derive from the Material
 * roles; only scoped artwork and the header gradient need separate colors.
 * Read through [LocalFrogColors] so new components inherit the active theme.
 */
@Immutable
data class FrogExtraColors(
    /** Top / bottom of the library header gradient. */
    val headerTop: Color,
    val headerBottom: Color,
    /** Search field and gear button sitting on the colored header. */
    val glass: Color,
    /** Progress track and the hero's ⋮ button. */
    val chip: Color,
    /** The "85%" badge on a cover. */
    val pill: Color,
    /** The "+N" tile in a shelf's spine strip. */
    val pill60: Color,
    /** Veil drawn over a book that is currently being dragged. */
    val lift: Color,
    val dock: FrogDockColors,
    /** Shelf background, and the progress fill of a list row. */
    val folder: Color,
    /** Soft gold background reserved for completed books in the library list. */
    val completionFill: Color,
    /** Gold percentage text, readable on [completionFill] and cover [pill] badges. */
    val completionInk: Color,
    /** Text on the colored header. */
    val ink: Color,
    /** Secondary text and icons on the colored header. */
    val ink2: Color,
    /** Sky, lower haze and identity text of the profile landscape. */
    val profileTop: Color,
    val profileBottom: Color,
    val onProfile: Color,
    val profileLandscape: ProfileLandscapeColors,
    /** Scoped chrome and 5-category semantic palettes for Profile Global Search. */
    val profileSearch: ProfileSearchColors,
    /** Scoped surfaces and semantic status/verdict badges for Reading Log. */
    val readingLog: ReadingLogColors,
    /** Distinct ≥3:1 storage breakdown segment and legend dot colors. */
    val storageSegments: StorageSegmentColors,
)

@Immutable
data class FrogDockColors(
    val container: Color,
    val content: Color,
    val selection: Color,
    val onSelection: Color,
    val action: Color,
    val onAction: Color,
)

private fun ColorScheme.dockColors(dark: Boolean = false) = FrogDockColors(
    container = if (dark) surfaceContainerHigh else surfaceContainerLowest,
    content = onSurfaceVariant,
    selection = if (dark) primary else primaryContainer,
    onSelection = if (dark) onPrimary else onPrimaryContainer,
    action = primary,
    onAction = onPrimary,
)

private val MidnightDockAccent = Color(0xFF61D595)
private val MidnightDockInk = Color(0xFF072618)

// Completion is a semantic gold accent, including with Material You enabled.
private val LightCompletionFill = Color(0xFFF3E5BE)
private val LightCompletionInk = Color(0xFF805B10)
private val DarkCompletionFill = Color(0xFF342B16)
private val DarkCompletionInk = Color(0xFFE8C568)

private val LightProfileSearchColors by lazy {
    val scheme = LightColorScheme
    ProfileSearchColors(
        searchBarContainer = scheme.surfaceContainerLowest,
        searchBarBorder = scheme.outlineVariant,
        categoryOrderContainer = scheme.surfaceContainerLowest,
        categoryOrderBorder = scheme.outlineVariant,
        dragHandleContainer = scheme.surfaceContainerHigh,
        quotes = ProfileSearchCategoryPalette(
            headerInk = Color(0xFF78510A),
            cardContainer = Color(0xFFFCF8EE),
            cardBorder = Color(0xFFEBE1CA),
            cardDivider = Color(0xFFEBE1CA),
            iconBadgeContainer = Color(0xFFF3E7C9),
            iconInk = Color(0xFF78510A),
            titleInk = Color(0xFF241E12),
            subtitleInk = Color(0xFF5E533E),
            accentInk = Color(0xFF78510A),
            highlightFill = Color(0xFFF2DFB1),
            highlightInk = Color(0xFF382400),
        ),
        bookmarks = ProfileSearchCategoryPalette(
            headerInk = Color(0xFF1D5685),
            cardContainer = Color(0xFFF2F7FC),
            cardBorder = Color(0xFFD6E4F0),
            cardDivider = Color(0xFFD6E4F0),
            iconBadgeContainer = Color(0xFFDCEBF8),
            iconInk = Color(0xFF1D5685),
            titleInk = Color(0xFF16222C),
            subtitleInk = Color(0xFF465868),
            accentInk = Color(0xFF1D5685),
            highlightFill = Color(0xFFCDE2F6),
            highlightInk = Color(0xFF0B2A44),
        ),
        readingQueue = ProfileSearchCategoryPalette(
            headerInk = Color(0xFF1E6349),
            cardContainer = Color(0xFFF1F9F4),
            cardBorder = Color(0xFFD2E8DC),
            cardDivider = Color(0xFFD2E8DC),
            iconBadgeContainer = Color(0xFFD8EFE2),
            iconInk = Color(0xFF1E6349),
            titleInk = Color(0xFF16261F),
            subtitleInk = Color(0xFF445D52),
            accentInk = Color(0xFF1E6349),
            highlightFill = Color(0xFFC4E7D3),
            highlightInk = Color(0xFF0B2E20),
        ),
        readingLog = ProfileSearchCategoryPalette(
            headerInk = Color(0xFF5D3D8C),
            cardContainer = Color(0xFFF7F3FC),
            cardBorder = Color(0xFFE1D6F0),
            cardDivider = Color(0xFFE1D6F0),
            iconBadgeContainer = Color(0xFFE8DDF7),
            iconInk = Color(0xFF5D3D8C),
            titleInk = Color(0xFF221A2E),
            subtitleInk = Color(0xFF574A6B),
            accentInk = Color(0xFF5D3D8C),
            highlightFill = Color(0xFFDCCBF5),
            highlightInk = Color(0xFF2A144A),
        ),
    )
}

private val BeigeProfileSearchColors by lazy {
    val scheme = BeigeColorScheme
    ProfileSearchColors(
        searchBarContainer = scheme.surfaceContainerLowest,
        searchBarBorder = scheme.outlineVariant,
        categoryOrderContainer = scheme.surfaceContainerLowest,
        categoryOrderBorder = scheme.outlineVariant,
        dragHandleContainer = scheme.surfaceContainerHigh,
        quotes = ProfileSearchCategoryPalette(
            headerInk = Color(0xFF6E4908),
            cardContainer = Color(0xFFFFF9EC),
            cardBorder = Color(0xFFE6D7BD),
            cardDivider = Color(0xFFE6D7BD),
            iconBadgeContainer = Color(0xFFF2E3C4),
            iconInk = Color(0xFF6E4908),
            titleInk = Color(0xFF2E2416),
            subtitleInk = Color(0xFF61513B),
            accentInk = Color(0xFF6E4908),
            highlightFill = Color(0xFFEED8AD),
            highlightInk = Color(0xFF362100),
        ),
        bookmarks = ProfileSearchCategoryPalette(
            headerInk = Color(0xFF245073),
            cardContainer = Color(0xFFF6F7F7),
            cardBorder = Color(0xFFD5DCE0),
            cardDivider = Color(0xFFD5DCE0),
            iconBadgeContainer = Color(0xFFDDE7EE),
            iconInk = Color(0xFF245073),
            titleInk = Color(0xFF222A30),
            subtitleInk = Color(0xFF4C5963),
            accentInk = Color(0xFF245073),
            highlightFill = Color(0xFFCBDCE9),
            highlightInk = Color(0xFF102A40),
        ),
        readingQueue = ProfileSearchCategoryPalette(
            headerInk = Color(0xFF265A42),
            cardContainer = Color(0xFFF6FAF5),
            cardBorder = Color(0xFFD4E1D3),
            cardDivider = Color(0xFFD4E1D3),
            iconBadgeContainer = Color(0xFFDCEAD9),
            iconInk = Color(0xFF265A42),
            titleInk = Color(0xFF212B24),
            subtitleInk = Color(0xFF4B5C50),
            accentInk = Color(0xFF265A42),
            highlightFill = Color(0xFFC8E0C8),
            highlightInk = Color(0xFF102E1E),
        ),
        readingLog = ProfileSearchCategoryPalette(
            headerInk = Color(0xFF613E78),
            cardContainer = Color(0xFFFAF6F9),
            cardBorder = Color(0xFFE2D5E0),
            cardDivider = Color(0xFFE2D5E0),
            iconBadgeContainer = Color(0xFFEADCE8),
            iconInk = Color(0xFF613E78),
            titleInk = Color(0xFF2B2130),
            subtitleInk = Color(0xFF5D4C64),
            accentInk = Color(0xFF613E78),
            highlightFill = Color(0xFFDEC8DC),
            highlightInk = Color(0xFF2D143B),
        ),
    )
}

private val MidnightProfileSearchColors = ProfileSearchColors(
    searchBarContainer = Color(0xFF131D16),
    searchBarBorder = Color(0xFF233227),
    categoryOrderContainer = Color(0xFF121A14),
    categoryOrderBorder = Color(0xFF223026),
    dragHandleContainer = Color(0xFF202A22),
    quotes = ProfileSearchCategoryPalette(
        headerInk = Color(0xFFE0B86B),
        cardContainer = Color(0xFF231F14),
        cardBorder = Color(0xFF332D1D),
        cardDivider = Color(0xFF3A3322),
        iconBadgeContainer = Color(0xFF332D1D),
        iconInk = Color(0xFFE0B86B),
        titleInk = Color(0xFFF3EFE6),
        subtitleInk = Color(0xFFB5AC99),
        accentInk = Color(0xFFE0B86B),
        highlightFill = Color(0xFF473F29),
        highlightInk = Color(0xFFFFF8E8),
    ),
    bookmarks = ProfileSearchCategoryPalette(
        headerInk = Color(0xFF87BCE8),
        cardContainer = Color(0xFF13202B),
        cardBorder = Color(0xFF1E3142),
        cardDivider = Color(0xFF233646),
        iconBadgeContainer = Color(0xFF1E3142),
        iconInk = Color(0xFF87BCE8),
        titleInk = Color(0xFFEAF2F8),
        subtitleInk = Color(0xFF9BB0C1),
        accentInk = Color(0xFF87BCE8),
        highlightFill = Color(0xFF2B445A),
        highlightInk = Color(0xFFF2F8FF),
    ),
    readingQueue = ProfileSearchCategoryPalette(
        headerInk = Color(0xFF7BD69B),
        cardContainer = Color(0xFF13241B),
        cardBorder = Color(0xFF1E3629),
        cardDivider = Color(0xFF223B2D),
        iconBadgeContainer = Color(0xFF1E3629),
        iconInk = Color(0xFF7BD69B),
        titleInk = Color(0xFFE9F4EC),
        subtitleInk = Color(0xFF9DB6A5),
        accentInk = Color(0xFF7BD69B),
        highlightFill = Color(0xFF294B38),
        highlightInk = Color(0xFFF0FFF5),
    ),
    readingLog = ProfileSearchCategoryPalette(
        headerInk = Color(0xFFC5A8EB),
        cardContainer = Color(0xFF20182B),
        cardBorder = Color(0xFF2F2340),
        cardDivider = Color(0xFF352846),
        iconBadgeContainer = Color(0xFF2F2340),
        iconInk = Color(0xFFC5A8EB),
        titleInk = Color(0xFFF1ECF8),
        subtitleInk = Color(0xFFB1A3C4),
        accentInk = Color(0xFFC5A8EB),
        highlightFill = Color(0xFF43335A),
        highlightInk = Color(0xFFF9F4FF),
    ),
)

private val LightReadingLogColors by lazy {
    val scheme = LightColorScheme
    ReadingLogColors(
        filterTrack = scheme.surfaceContainer,
        filterBorder = scheme.outlineVariant,
        cardBorder = Color(0xFFE3E8EB),
        noteContainer = Color(0xFFF4F6F7),
        noteBorder = Color(0xFFE1E6E9),
        inProgress = ReadingLogSplitPillColors(
            leadingFill = scheme.primaryContainer,
            leadingInk = scheme.onPrimaryContainer,
            trailingFill = Color(0xFFF4F6F7),
            trailingInk = scheme.onSurface,
            border = Color(0xFFB5D9C5),
        ),
        finished = ReadingLogSplitPillColors(
            leadingFill = LightCompletionFill,
            leadingInk = LightCompletionInk,
            trailingFill = Color(0xFFF4F6F7),
            trailingInk = scheme.onSurface,
            border = Color(0xFFDFC994),
        ),
        abandoned = ReadingLogSplitPillColors(
            leadingFill = Color(0xFFE5EAEC),
            leadingInk = Color(0xFF4C5752),
            trailingFill = Color(0xFFF4F6F7),
            trailingInk = scheme.onSurfaceVariant,
            border = Color(0xFFD4DCE0),
        ),
        verdict5 = ReadingLogBadgeColors(
            fill = Color(0xFFF7E8BF),
            ink = Color(0xFF73510A),
            border = Color(0xFFDFC994),
        ),
        verdict4 = ReadingLogBadgeColors(
            fill = Color(0xFFDDF0E6),
            ink = Color(0xFF1E513B),
            border = Color(0xFFB5D9C5),
        ),
        verdict3 = ReadingLogBadgeColors(
            fill = Color(0xFFEDF1F3),
            ink = Color(0xFF45544E),
            border = Color(0xFFD4DCE0),
        ),
        verdict2 = ReadingLogBadgeColors(
            fill = Color(0xFFF1F3F5),
            ink = Color(0xFF54605B),
            border = Color(0xFFD8DFE2),
        ),
        verdict1 = ReadingLogBadgeColors(
            fill = Color(0xFFFCE5E2),
            ink = Color(0xFF94312A),
            border = Color(0xFFEBC0BA),
        ),
    )
}

private val BeigeReadingLogColors by lazy {
    val scheme = BeigeColorScheme
    ReadingLogColors(
        filterTrack = scheme.surfaceContainer,
        filterBorder = scheme.outlineVariant,
        cardBorder = Color(0xFFE5D8C6),
        noteContainer = Color(0xFFF4ECE1),
        noteBorder = Color(0xFFDFD1BF),
        inProgress = ReadingLogSplitPillColors(
            leadingFill = scheme.primaryContainer,
            leadingInk = scheme.onPrimaryContainer,
            trailingFill = Color(0xFFF5EDE2),
            trailingInk = scheme.onSurface,
            border = Color(0xFFD8C4AC),
        ),
        finished = ReadingLogSplitPillColors(
            leadingFill = LightCompletionFill,
            leadingInk = LightCompletionInk,
            trailingFill = Color(0xFFF5EDE2),
            trailingInk = scheme.onSurface,
            border = Color(0xFFDFC994),
        ),
        abandoned = ReadingLogSplitPillColors(
            leadingFill = scheme.surfaceContainerHigh,
            leadingInk = Color(0xFF5A4B3B),
            trailingFill = Color(0xFFF5EDE2),
            trailingInk = scheme.onSurfaceVariant,
            border = scheme.outlineVariant,
        ),
        verdict5 = ReadingLogBadgeColors(
            fill = Color(0xFFF5E5B8),
            ink = Color(0xFF6C4B09),
            border = Color(0xFFDEC891),
        ),
        verdict4 = ReadingLogBadgeColors(
            fill = Color(0xFFDFECE0),
            ink = Color(0xFF26563D),
            border = Color(0xFFC0D6C4),
        ),
        verdict3 = ReadingLogBadgeColors(
            fill = Color(0xFFEEE5D8),
            ink = Color(0xFF554739),
            border = Color(0xFFD3C3AF),
        ),
        verdict2 = ReadingLogBadgeColors(
            fill = Color(0xFFF2EAE0),
            ink = Color(0xFF645443),
            border = Color(0xFFD9CBB9),
        ),
        verdict1 = ReadingLogBadgeColors(
            fill = Color(0xFFFBE2DC),
            ink = Color(0xFF882F26),
            border = Color(0xFFE8C0B7),
        ),
    )
}

private val MidnightReadingLogColors = ReadingLogColors(
    filterTrack = Color(0xFF101310),
    filterBorder = Color(0xFF242C25),
    cardBorder = Color(0xFF1E241F),
    noteContainer = Color(0xFF171C18),
    noteBorder = Color(0xFF242C25),
    inProgress = ReadingLogSplitPillColors(
        leadingFill = Color(0xFF1F3627),
        leadingInk = Color(0xFF7BD69B),
        trailingFill = Color(0xFF1A1F1A),
        trailingInk = Color(0xFFE8EDE7),
        border = Color(0xFF2E4D39),
    ),
    finished = ReadingLogSplitPillColors(
        leadingFill = DarkCompletionFill,
        leadingInk = DarkCompletionInk,
        trailingFill = Color(0xFF1A1F1A),
        trailingInk = Color(0xFFE8EDE7),
        border = Color(0xFF524423),
    ),
    abandoned = ReadingLogSplitPillColors(
        leadingFill = Color(0xFF212822),
        leadingInk = Color(0xFFA2AEA1),
        trailingFill = Color(0xFF171C18),
        trailingInk = Color(0xFFA2AEA1),
        border = Color(0xFF313B32),
    ),
    verdict5 = ReadingLogBadgeColors(
        fill = Color(0xFF2D2614),
        ink = Color(0xFFE8C568),
        border = Color(0xFF524423),
    ),
    verdict4 = ReadingLogBadgeColors(
        fill = Color(0xFF192D21),
        ink = Color(0xFF7BD69B),
        border = Color(0xFF2E523C),
    ),
    verdict3 = ReadingLogBadgeColors(
        fill = Color(0xFF1E251F),
        ink = Color(0xFFB3C0B4),
        border = Color(0xFF343F36),
    ),
    verdict2 = ReadingLogBadgeColors(
        fill = Color(0xFF1A1F1B),
        ink = Color(0xFF9AA699),
        border = Color(0xFF2E3730),
    ),
    verdict1 = ReadingLogBadgeColors(
        fill = Color(0xFF2F191A),
        ink = Color(0xFFF89494),
        border = Color(0xFF542B2D),
    ),
)

// Lazy because the shared Material palette is declared below these extra roles.
private val LightExtraColors by lazy {
    val scheme = LightColorScheme
    FrogExtraColors(
        headerTop = Color(0xFFE5F1EB),
        headerBottom = scheme.surface,
        glass = scheme.surfaceContainerLowest.copy(alpha = 0.82f),
        chip = scheme.surfaceContainerHigh,
        pill = scheme.surfaceContainerLowest.copy(alpha = 0.96f),
        pill60 = scheme.surfaceContainerLowest.copy(alpha = 0.78f),
        lift = scheme.surface.copy(alpha = 0.82f),
        dock = scheme.dockColors(),
        folder = scheme.primary.copy(alpha = 0.08f),
        completionFill = LightCompletionFill,
        completionInk = LightCompletionInk,
        ink = scheme.onSurface,
        ink2 = scheme.onSurfaceVariant,
        profileTop = Color(0xFFE5EBEA),
        profileBottom = Color(0xFFF8FAF8),
        onProfile = Color(0xFF202B29),
        profileLandscape = ProfileLandscapeColors(
            style = ProfileLandscapeStyle.FOREST,
            distant = Color(0xFFCEDBDB),
            middle = Color(0xFFAABFC1),
            foreground = Color(0xFF7F9D9F),
            detail = Color(0xFF557C7D),
            celestial = Color(0xFFFFFCF2),
            action = scheme.surfaceContainerLowest,
            onAction = scheme.onSurface,
            actionBorder = scheme.outlineVariant,
            actionIcon = scheme.primary,
            actionIconBackground = scheme.surfaceContainer,
            actionSecondary = scheme.onSurfaceVariant,
        ),
        profileSearch = LightProfileSearchColors,
        readingLog = LightReadingLogColors,
        storageSegments = StorageSegmentColors(
            books = scheme.primary,
            covers = Color(0xFFB07219),
            fonts = Color(0xFF2A699B),
            cache = scheme.outline,
            data = Color(0xFF6E4E96),
        ),
    )
}

private val BeigeExtraColors by lazy {
    val scheme = BeigeColorScheme
    FrogExtraColors(
        headerTop = Color(0xFFF0E3D0),
        headerBottom = scheme.surface,
        glass = scheme.surfaceContainerLowest.copy(alpha = 0.90f),
        chip = scheme.surfaceContainerHigh,
        pill = scheme.surfaceContainerLowest.copy(alpha = 0.96f),
        pill60 = scheme.surfaceContainerLowest.copy(alpha = 0.78f),
        lift = scheme.surface.copy(alpha = 0.82f),
        dock = scheme.dockColors(),
        folder = scheme.primary.copy(alpha = 0.09f),
        completionFill = LightCompletionFill,
        completionInk = LightCompletionInk,
        ink = scheme.onSurface,
        ink2 = scheme.onSurfaceVariant,
        profileTop = Color(0xFFF0E5D8),
        profileBottom = scheme.surfaceContainerLowest,
        onProfile = scheme.onSurface,
        profileLandscape = ProfileLandscapeColors(
            style = ProfileLandscapeStyle.DUNES,
            distant = Color(0xFFE4D2BC),
            middle = Color(0xFFCEB597),
            foreground = Color(0xFFB4997B),
            detail = Color(0xFF85684D),
            celestial = Color(0xFFFFEED2),
            action = scheme.surfaceContainerLowest.copy(alpha = 0.96f),
            onAction = scheme.onSurface,
            actionBorder = scheme.outlineVariant,
            actionIcon = scheme.primary,
            actionIconBackground = scheme.surfaceContainer,
            actionSecondary = scheme.onSurfaceVariant,
        ),
        profileSearch = BeigeProfileSearchColors,
        readingLog = BeigeReadingLogColors,
        storageSegments = StorageSegmentColors(
            books = scheme.primary,
            covers = Color(0xFF9E534D),
            fonts = Color(0xFF356A57),
            cache = scheme.outline,
            data = Color(0xFF375F7D),
        ),
    )
}

private val MidnightExtraColors = FrogExtraColors(
    headerTop = Color(0xFF131A14),
    headerBottom = Color(0xFF000000),
    glass = Color.White.copy(alpha = 0.08f),
    chip = Color(0xFF191D19),
    pill = Color(0xFF191D19).copy(alpha = 0.94f),
    pill60 = Color(0xFF191D19).copy(alpha = 0.60f),
    lift = Color(0xFF1E241E).copy(alpha = 0.84f),
    dock = FrogDockColors(
        container = Color(0xFF161A17),
        content = Color(0xFF909B94),
        selection = MidnightDockAccent,
        onSelection = MidnightDockInk,
        action = MidnightDockAccent,
        onAction = MidnightDockInk,
    ),
    folder = Color(0xFF7BD69B).copy(alpha = 0.14f),
    completionFill = DarkCompletionFill,
    completionInk = DarkCompletionInk,
    ink = Color(0xFFE8EDE7),
    ink2 = Color(0xFFB9C2B8),
    profileTop = Color(0xFF10171D),
    profileBottom = Color(0xFF070B0E),
    onProfile = Color(0xFFF0F3F3),
    profileLandscape = ProfileLandscapeColors(
        style = ProfileLandscapeStyle.NIGHT,
        distant = Color(0xFF293037),
        middle = Color(0xFF1D242A),
        foreground = Color(0xFF0B1015),
        detail = Color(0xFF444A4D),
        celestial = Color(0xFFE5CCA2),
        action = Color(0xFF24282B).copy(alpha = 0.92f),
        onAction = Color(0xFFF0F3F3),
        actionBorder = Color(0xFF62686C).copy(alpha = 0.36f),
    ),
    profileSearch = MidnightProfileSearchColors,
    readingLog = MidnightReadingLogColors,
    storageSegments = StorageSegmentColors(
        books = Color(0xFF7BD69B),
        covers = Color(0xFFE0B86B),
        fonts = Color(0xFF7BB4E3),
        cache = Color(0xFF8D998C),
        data = Color(0xFFC5A8EB),
    ),
)

val LocalFrogColors = staticCompositionLocalOf { LightExtraColors }

private fun fixedFrogColors(theme: AppTheme): FrogExtraColors = when (theme) {
    AppTheme.WHITE -> LightExtraColors
    AppTheme.SEPIA -> BeigeExtraColors
    AppTheme.OLED -> MidnightExtraColors
}

/** The same extra-token policy used by the live app and by theme previews. */
internal fun frogColorsFor(
    theme: AppTheme,
    scheme: ColorScheme,
    dynamicColor: Boolean,
): FrogExtraColors = if (
    dynamicColor &&
    theme != AppTheme.SEPIA &&
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
) {
    dynamicFrogColors(scheme, dark = theme.isDark())
} else {
    fixedFrogColors(theme)
}

/**
 * FrogReader-specific roles derived from the active Material You scheme. These
 * keep the library header, folders and floating controls in the same tonal
 * family as standard Material surfaces instead of leaving fixed green behind.
 */
internal fun dynamicFrogColors(scheme: ColorScheme, dark: Boolean): FrogExtraColors {
    val raisedSurface = if (dark) scheme.surfaceContainerHighest else scheme.surfaceContainerLowest
    return FrogExtraColors(
        headerTop = if (dark) scheme.primaryContainer else lerp(scheme.primaryContainer, scheme.surface, 0.55f),
        headerBottom = if (dark) scheme.surfaceContainerLow else scheme.surface,
        glass = if (dark) {
            scheme.onPrimaryContainer.copy(alpha = 0.10f)
        } else {
            scheme.surfaceContainerLowest.copy(alpha = 0.82f)
        },
        chip = scheme.surfaceContainerHigh,
        pill = raisedSurface.copy(alpha = 0.94f),
        pill60 = raisedSurface.copy(alpha = 0.62f),
        lift = scheme.surfaceContainerHigh.copy(alpha = 0.84f),
        dock = scheme.dockColors(dark),
        folder = scheme.primary.copy(alpha = if (dark) 0.20f else 0.08f),
        completionFill = if (dark) DarkCompletionFill else LightCompletionFill,
        completionInk = if (dark) DarkCompletionInk else LightCompletionInk,
        ink = if (dark) scheme.onPrimaryContainer else scheme.onSurface,
        ink2 = if (dark) scheme.onPrimaryContainer.copy(alpha = 0.76f) else scheme.onSurfaceVariant,
        profileTop = lerp(scheme.surface, scheme.primaryContainer, if (dark) 0.18f else 0.30f),
        profileBottom = scheme.surfaceContainerLowest,
        onProfile = scheme.onSurface,
        profileLandscape = ProfileLandscapeColors(
            style = if (dark) ProfileLandscapeStyle.NIGHT else ProfileLandscapeStyle.FOREST,
            distant = lerp(scheme.surface, scheme.primary, if (dark) 0.19f else 0.22f),
            middle = lerp(scheme.surface, scheme.primary, if (dark) 0.12f else 0.34f),
            foreground = if (dark) scheme.surfaceContainerLowest else lerp(scheme.surface, scheme.primary, 0.46f),
            detail = lerp(scheme.surface, scheme.primary, if (dark) 0.30f else 0.60f),
            celestial = if (dark) scheme.tertiary else scheme.surfaceContainerLowest,
            action = if (dark) scheme.surfaceContainerHigh.copy(alpha = 0.94f) else scheme.surfaceContainerLowest,
            onAction = scheme.onSurface,
            actionBorder = scheme.outlineVariant.copy(alpha = 0.60f),
            actionIcon = if (dark) scheme.onSurface else scheme.primary,
            actionIconBackground = if (dark) scheme.onSurface.copy(alpha = .12f) else scheme.surfaceContainer,
            actionSecondary = if (dark) scheme.onSurface else scheme.onSurfaceVariant,
        ),
        profileSearch = run {
            val base = if (dark) MidnightProfileSearchColors else LightProfileSearchColors
            base.copy(
                searchBarContainer = if (dark) scheme.surfaceContainerHigh else scheme.surfaceContainerLowest,
                searchBarBorder = scheme.outlineVariant,
                categoryOrderContainer = if (dark) scheme.surfaceContainerLow else scheme.surfaceContainerLowest,
                categoryOrderBorder = scheme.outlineVariant,
                dragHandleContainer = scheme.surfaceContainerHigh,
            )
        },
        readingLog = run {
            val base = if (dark) MidnightReadingLogColors else LightReadingLogColors
            base.copy(
                filterTrack = scheme.surfaceContainer,
                filterBorder = scheme.outlineVariant,
                cardBorder = scheme.outlineVariant.copy(alpha = 0.45f),
                noteContainer = scheme.surfaceContainer,
                noteBorder = scheme.outlineVariant,
                inProgress = ReadingLogSplitPillColors(
                    leadingFill = scheme.primaryContainer,
                    leadingInk = scheme.onPrimaryContainer,
                    trailingFill = scheme.surfaceContainer,
                    trailingInk = scheme.onSurface,
                    border = scheme.outlineVariant,
                ),
                finished = base.finished.copy(
                    trailingFill = scheme.surfaceContainer,
                    trailingInk = scheme.onSurface,
                ),
                abandoned = ReadingLogSplitPillColors(
                    leadingFill = scheme.surfaceContainerHigh,
                    leadingInk = scheme.onSurfaceVariant,
                    trailingFill = scheme.surfaceContainer,
                    trailingInk = scheme.onSurfaceVariant,
                    border = scheme.outlineVariant,
                ),
            )
        },
        storageSegments = StorageSegmentColors(
            books = scheme.primary,
            covers = scheme.tertiary,
            fonts = scheme.secondary,
            cache = scheme.onSurfaceVariant,
            data = if (dark) {
                lerp(scheme.primary, scheme.tertiary, 0.5f)
            } else {
                scheme.onPrimaryContainer
            },
        ),
    )
}

/** Decorative cover swatches belong only to the abstract theme-picker specimen. */
@Immutable
internal data class ThemePreviewCoverColors(
    val featured: Color,
    val first: Color,
    val second: Color,
    val third: Color,
)

internal fun themePreviewCoverColorsFor(
    theme: AppTheme,
    scheme: ColorScheme,
    dynamicColor: Boolean,
): ThemePreviewCoverColors {
    if (dynamicColor && theme != AppTheme.SEPIA && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        return ThemePreviewCoverColors(
            featured = scheme.primaryContainer,
            first = scheme.primaryContainer,
            second = scheme.secondaryContainer,
            third = scheme.tertiaryContainer,
        )
    }
    return when (theme) {
        AppTheme.WHITE -> ThemePreviewCoverColors(
            featured = Color(0xFFD1DDD5), first = Color(0xFFD1DDD5),
            second = Color(0xFFE9E6DF), third = Color(0xFFD3DCE6),
        )
        AppTheme.SEPIA -> ThemePreviewCoverColors(
            featured = Color(0xFFDDCFC0), first = Color(0xFFDDCDB7),
            second = Color(0xFFDDBFB6), third = Color(0xFFC8CCBC),
        )
        AppTheme.OLED -> ThemePreviewCoverColors(
            featured = Color(0xFF32594B), first = Color(0xFF304F43),
            second = Color(0xFF3E4F62), third = Color(0xFF5B435A),
        )
    }
}

// --------------------------------------------------------------- palettes

/** Light — clean whites, neutral controls, fresh green accents. See docs/light-theme.md. */
private val LightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF246B50),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDDF0E6),
    onPrimaryContainer = Color(0xFF20513C),
    inversePrimary = Color(0xFFA3D6BB),
    secondary = Color(0xFF50615B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEEF2F4),
    onSecondaryContainer = Color(0xFF3B5549),
    tertiary = Color(0xFF786039),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF0E4CC),
    onTertiaryContainer = Color(0xFF574321),
    background = Color(0xFFF4F6F7),
    onBackground = Color(0xFF222B27),
    surface = Color(0xFFF4F6F7),
    onSurface = Color(0xFF222B27),
    surfaceVariant = Color(0xFFE3E8EB),
    onSurfaceVariant = Color(0xFF58635E),
    surfaceTint = Color(0xFF246B50),
    inverseSurface = Color(0xFF2B3630),
    inverseOnSurface = Color(0xFFF3F7F5),
    error = Color(0xFFAC4138),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFE5DF),
    onErrorContainer = Color(0xFF742D27),
    outline = Color(0xFF78847E),
    outlineVariant = Color(0xFFD8DFE2),
    scrim = Color(0xFF18251E),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFDEE3E6),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFBFC),
    surfaceContainer = Color(0xFFF1F3F5),
    surfaceContainerHigh = Color(0xFFE9EDEF),
    surfaceContainerHighest = Color(0xFFE1E6E9),
    primaryFixed = Color(0xFFDDF0E6),
    primaryFixedDim = Color(0xFFB5D9C5),
    onPrimaryFixed = Color(0xFF183C2B),
    onPrimaryFixedVariant = Color(0xFF20513C),
    secondaryFixed = Color(0xFFEEF2F4),
    secondaryFixedDim = Color(0xFFCCD6D2),
    onSecondaryFixed = Color(0xFF253A30),
    onSecondaryFixedVariant = Color(0xFF40594D),
    tertiaryFixed = Color(0xFFF0E4CC),
    tertiaryFixedDim = Color(0xFFDCCCAC),
    onTertiaryFixed = Color(0xFF392C12),
    onTertiaryFixedVariant = Color(0xFF624D29),
)

/** Beige — linen canvas, ivory cards, walnut actions. See docs/beige-theme.md.
 * Stored as [AppTheme.SEPIA]; never rename that persistence key.
 */
private val BeigeColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF745031),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEDDDC9),
    onPrimaryContainer = Color(0xFF49321F),
    inversePrimary = Color(0xFFDFBC98),
    secondary = Color(0xFF665746),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEBE0D1),
    onSecondaryContainer = Color(0xFF574736),
    tertiary = Color(0xFF805854),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF3DED8),
    onTertiaryContainer = Color(0xFF563530),
    background = Color(0xFFF2EBE0),
    onBackground = Color(0xFF30291F),
    surface = Color(0xFFF2EBE0),
    onSurface = Color(0xFF30291F),
    surfaceVariant = Color(0xFFE6DACA),
    onSurfaceVariant = Color(0xFF645443),
    surfaceTint = Color(0xFF745031),
    inverseSurface = Color(0xFF382D23),
    inverseOnSurface = Color(0xFFFAF4EB),
    error = Color(0xFF98392F),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFBE2DC),
    onErrorContainer = Color(0xFF742B24),
    outline = Color(0xFF887661),
    outlineVariant = Color(0xFFD3C3AF),
    scrim = Color(0xFF241C14),
    surfaceBright = Color(0xFFFFFAF2),
    surfaceDim = Color(0xFFDCCDB9),
    surfaceContainerLowest = Color(0xFFFFFAF2),
    surfaceContainerLow = Color(0xFFFAF4EB),
    surfaceContainer = Color(0xFFEEE5D8),
    surfaceContainerHigh = Color(0xFFE6DACA),
    surfaceContainerHighest = Color(0xFFDCCDB9),
    // Explicit fixed roles prevent new Material components inheriting purple defaults.
    primaryFixed = Color(0xFFEDDDC9),
    primaryFixedDim = Color(0xFFDEC3A5),
    onPrimaryFixed = Color(0xFF302114),
    onPrimaryFixedVariant = Color(0xFF49321F),
    secondaryFixed = Color(0xFFEBE0D1),
    secondaryFixedDim = Color(0xFFD6C7B3),
    onSecondaryFixed = Color(0xFF30291F),
    onSecondaryFixedVariant = Color(0xFF574736),
    tertiaryFixed = Color(0xFFF3DED8),
    tertiaryFixedDim = Color(0xFFE0BDB4),
    onTertiaryFixed = Color(0xFF39201C),
    onTertiaryFixedVariant = Color(0xFF563530),
)

/** Midnight — true black, mint green accents. Stored as [AppTheme.OLED]. */
private val MidnightColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF7BD69B),
    onPrimary = Color(0xFF06140B),
    primaryContainer = Color(0xFF7BD69B),
    onPrimaryContainer = Color(0xFF06140B),
    inversePrimary = Color(0xFF2A6A47),
    secondary = Color(0xFFA9C9B3),
    onSecondary = Color(0xFF14301F),
    secondaryContainer = Color(0xFF2B4636),
    onSecondaryContainer = Color(0xFFC5E5CE),
    tertiary = Color(0xFFA0CFD8),
    onTertiary = Color(0xFF00363E),
    tertiaryContainer = Color(0xFF1E4C55),
    onTertiaryContainer = Color(0xFFBCEBF4),
    background = Color(0xFF000000),
    onBackground = Color(0xFFE8EDE7),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFE8EDE7),
    surfaceVariant = Color(0xFF2A332B),
    onSurfaceVariant = Color(0xFF8D998C),
    surfaceTint = Color(0xFF7BD69B),
    inverseSurface = Color(0xFFE8EDE7),
    inverseOnSurface = Color(0xFF1A1F1A),
    error = Color(0xFFFF9E93),
    onError = Color(0xFF5A1408),
    errorContainer = Color(0xFF7A2A1C),
    onErrorContainer = Color(0xFFFFDAD3),
    outline = Color(0xFF56655A),
    outlineVariant = Color(0xFF354036),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF262B26),
    surfaceDim = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF121612),
    surfaceContainerLow = Color(0xFF0A0C0A),
    surfaceContainer = Color(0xFF101310),
    surfaceContainerHigh = Color(0xFF191D19),
    surfaceContainerHighest = Color(0xFF222722),
)

// --------------------------------------------------- markdown reader palettes

private val LightMarkdownReaderPalette = MarkdownReaderPalette(
    markdownHighlights = mapOf(
        "default" to Color(0xFFFFF0A0),
        "red" to Color(0xFFFDD5D5),
        "orange" to Color(0xFFFFE0B8),
        "yellow" to Color(0xFFFDE882),
        "green" to Color(0xFFD0F0DB),
        "blue" to Color(0xFFD2E8FC),
        "purple" to Color(0xFFE7D8FA),
    ),
    markdownCallouts = mapOf(
        "note" to MarkdownCalloutColors(
            accent = Color(0xFF2B5EA7),
            background = Color(0xFFEFF4FC),
            titleColor = Color(0xFF1D447C),
        ),
        "abstract" to MarkdownCalloutColors(
            accent = Color(0xFF15727E),
            background = Color(0xFFECF7F8),
            titleColor = Color(0xFF0E5660),
        ),
        "info" to MarkdownCalloutColors(
            accent = Color(0xFF22689E),
            background = Color(0xFFEEF5FB),
            titleColor = Color(0xFF174E78),
        ),
        "todo" to MarkdownCalloutColors(
            accent = Color(0xFF2E61B8),
            background = Color(0xFFEFF4FD),
            titleColor = Color(0xFF1F478B),
        ),
        "tip" to MarkdownCalloutColors(
            accent = Color(0xFF1A7562),
            background = Color(0xFFECF7F4),
            titleColor = Color(0xFF125749),
        ),
        "success" to MarkdownCalloutColors(
            accent = Color(0xFF246B50),
            background = Color(0xFFEDF7F1),
            titleColor = Color(0xFF1B523D),
        ),
        "question" to MarkdownCalloutColors(
            accent = Color(0xFF8F6210),
            background = Color(0xFFFBF6E9),
            titleColor = Color(0xFF6B4909),
        ),
        "warning" to MarkdownCalloutColors(
            accent = Color(0xFFA85212),
            background = Color(0xFFFCF3EB),
            titleColor = Color(0xFF7D3C0B),
        ),
        "failure" to MarkdownCalloutColors(
            accent = Color(0xFFAC3838),
            background = Color(0xFFFCF0F0),
            titleColor = Color(0xFF822727),
        ),
        "danger" to MarkdownCalloutColors(
            accent = Color(0xFFA62639),
            background = Color(0xFFFBEFF1),
            titleColor = Color(0xFF7D1B2A),
        ),
        "bug" to MarkdownCalloutColors(
            accent = Color(0xFF9E2B68),
            background = Color(0xFFFBF0F6),
            titleColor = Color(0xFF781E4E),
        ),
        "example" to MarkdownCalloutColors(
            accent = Color(0xFF6440A6),
            background = Color(0xFFF4F0FA),
            titleColor = Color(0xFF4A2E7E),
        ),
        "quote" to MarkdownCalloutColors(
            accent = Color(0xFF5C666E),
            background = Color(0xFFF4F6F7),
            titleColor = Color(0xFF414A52),
        ),
    ),
    markdownSyntax = MarkdownSyntaxColors(
        keyword = Color(0xFF7A2899),
        string = Color(0xFF1B6B46),
        number = Color(0xFF9C4908),
        comment = Color(0xFF556169),
        type = Color(0xFF0D676F),
        function = Color(0xFF1D53A6),
        operator = Color(0xFF3B4854),
        attribute = Color(0xFF982758),
        diffAdded = Color(0xFF166534),
        diffDeleted = Color(0xFF9E2626),
        diffAddedBg = Color(0xFFDCF5E5),
        diffDeletedBg = Color(0xFFFCE0E0),
    ),
    codeBlockBackground = Color(0xFFF4F6F8),
    codeBlockBorder = Color(0xFF7F8488),
    codeHeaderBackground = LightColorScheme.surfaceContainerHigh,
    codeHeaderText = Color(0xFF4F5A55),
    tagPillBackground = LightColorScheme.primaryContainer,
    tagPillText = LightColorScheme.onPrimaryContainer,
    tagPillBorder = Color(0xFF3E7B61),
    kbdBackground = LightColorScheme.surfaceContainer,
    kbdBorder = Color(0xFF7F8488),
    kbdText = LightColorScheme.onSurface,
    propertiesBackground = LightColorScheme.surface,
    propertiesBorder = Color(0xFF7F8488),
    propertiesKeyText = LightColorScheme.onSurfaceVariant,
    unresolvedLinkText = Color(0xFF546070),
    embedCardBackground = LightColorScheme.surface,
    embedCardBorder = Color(0xFF7F8488),
)

private val BeigeMarkdownReaderPalette = MarkdownReaderPalette(
    markdownHighlights = mapOf(
        "default" to Color(0xFFF2DA86),
        "red" to Color(0xFFF3C8C2),
        "orange" to Color(0xFFF4CF9E),
        "yellow" to Color(0xFFEED87B),
        "green" to Color(0xFFC8E2C6),
        "blue" to Color(0xFFC6DBE9),
        "purple" to Color(0xFFDDCCE6),
    ),
    markdownCallouts = mapOf(
        "note" to MarkdownCalloutColors(
            accent = Color(0xFF2C588C),
            background = Color(0xFFE7ECF0),
            titleColor = Color(0xFF1F426B),
        ),
        "abstract" to MarkdownCalloutColors(
            accent = Color(0xFF1E6770),
            background = Color(0xFFE5EFEF),
            titleColor = Color(0xFF144F57),
        ),
        "info" to MarkdownCalloutColors(
            accent = Color(0xFF275E87),
            background = Color(0xFFE6EDF2),
            titleColor = Color(0xFF1B4769),
        ),
        "todo" to MarkdownCalloutColors(
            accent = Color(0xFF32589C),
            background = Color(0xFFE9ECF3),
            titleColor = Color(0xFF234178),
        ),
        "tip" to MarkdownCalloutColors(
            accent = Color(0xFF226A58),
            background = Color(0xFFE6EFEA),
            titleColor = Color(0xFF175042),
        ),
        "success" to MarkdownCalloutColors(
            accent = Color(0xFF2B6443),
            background = Color(0xFFE7EFE6),
            titleColor = Color(0xFF1F4C32),
        ),
        "question" to MarkdownCalloutColors(
            accent = Color(0xFF82590E),
            background = Color(0xFFF5ECD4),
            titleColor = Color(0xFF614107),
        ),
        "warning" to MarkdownCalloutColors(
            accent = Color(0xFF964912),
            background = Color(0xFFF7E7D5),
            titleColor = Color(0xFF70350A),
        ),
        "failure" to MarkdownCalloutColors(
            accent = Color(0xFF99342F),
            background = Color(0xFFF7E3DC),
            titleColor = Color(0xFF752521),
        ),
        "danger" to MarkdownCalloutColors(
            accent = Color(0xFF942636),
            background = Color(0xFFF7E1DF),
            titleColor = Color(0xFF701B27),
        ),
        "bug" to MarkdownCalloutColors(
            accent = Color(0xFF8B2B5C),
            background = Color(0xFFF5E2E7),
            titleColor = Color(0xFF6A1E45),
        ),
        "example" to MarkdownCalloutColors(
            accent = Color(0xFF5E3C8C),
            background = Color(0xFFEFE6F1),
            titleColor = Color(0xFF462B6B),
        ),
        "quote" to MarkdownCalloutColors(
            accent = Color(0xFF6A5B4B),
            background = Color(0xFFECE2D3),
            titleColor = Color(0xFF4F4235),
        ),
    ),
    markdownSyntax = MarkdownSyntaxColors(
        keyword = Color(0xFF6C2B7E),
        string = Color(0xFF235A37),
        number = Color(0xFF84420A),
        comment = Color(0xFF5A4C3E),
        type = Color(0xFF16575F),
        function = Color(0xFF224A86),
        operator = Color(0xFF42362B),
        attribute = Color(0xFF84284C),
        diffAdded = Color(0xFF1B5630),
        diffDeleted = Color(0xFF8A2521),
        diffAddedBg = Color(0xFFD6E6CE),
        diffDeletedBg = Color(0xFFF1D2C9),
    ),
    codeBlockBackground = Color(0xFFEBE0D0),
    codeBlockBorder = Color(0xFF7E6C58),
    codeHeaderBackground = Color(0xFFE3D6C4),
    codeHeaderText = Color(0xFF594A3A),
    tagPillBackground = Color(0xFFE8D7C2),
    tagPillText = BeigeColorScheme.onPrimaryContainer,
    tagPillBorder = BeigeColorScheme.primary,
    kbdBackground = Color(0xFFEAE0D0),
    kbdBorder = Color(0xFF7E6C58),
    kbdText = BeigeColorScheme.onSurface,
    propertiesBackground = BeigeColorScheme.surfaceContainer,
    propertiesBorder = Color(0xFF7E6C58),
    propertiesKeyText = Color(0xFF5E4E3E),
    unresolvedLinkText = Color(0xFF605142),
    embedCardBackground = BeigeColorScheme.surfaceContainer,
    embedCardBorder = Color(0xFF7E6C58),
)

private val MidnightMarkdownReaderPalette = MarkdownReaderPalette(
    markdownHighlights = mapOf(
        "default" to Color(0xFF6E5A18),
        "red" to Color(0xFF9B3C3C),
        "orange" to Color(0xFF884F1C),
        "yellow" to Color(0xFF6D5F16),
        "green" to Color(0xFF236942),
        "blue" to Color(0xFF2C5F94),
        "purple" to Color(0xFF6B4C9C),
    ),
    markdownCallouts = mapOf(
        "note" to MarkdownCalloutColors(
            accent = Color(0xFF72A8F2),
            background = Color(0xFF101824),
            titleColor = Color(0xFF9BC2F8),
        ),
        "abstract" to MarkdownCalloutColors(
            accent = Color(0xFF5CC8D4),
            background = Color(0xFF0E1C1F),
            titleColor = Color(0xFF8ADCE5),
        ),
        "info" to MarkdownCalloutColors(
            accent = Color(0xFF68B2E8),
            background = Color(0xFF0F1A22),
            titleColor = Color(0xFF94CAF2),
        ),
        "todo" to MarkdownCalloutColors(
            accent = Color(0xFF78A4F5),
            background = Color(0xFF111826),
            titleColor = Color(0xFFA2C0F9),
        ),
        "tip" to MarkdownCalloutColors(
            accent = Color(0xFF5CD0B4),
            background = Color(0xFF0E1D1A),
            titleColor = Color(0xFF8BE2CC),
        ),
        "success" to MarkdownCalloutColors(
            accent = Color(0xFF6ED494),
            background = Color(0xFF0F1E16),
            titleColor = Color(0xFF98E4B4),
        ),
        "question" to MarkdownCalloutColors(
            accent = Color(0xFFE4BA62),
            background = Color(0xFF1E190E),
            titleColor = Color(0xFFF0D18D),
        ),
        "warning" to MarkdownCalloutColors(
            accent = Color(0xFFED9E58),
            background = Color(0xFF21160E),
            titleColor = Color(0xFFF5BA84),
        ),
        "failure" to MarkdownCalloutColors(
            accent = Color(0xFFF28282),
            background = Color(0xFF221212),
            titleColor = Color(0xFFF8A6A6),
        ),
        "danger" to MarkdownCalloutColors(
            accent = Color(0xFFF47B8E),
            background = Color(0xFF231115),
            titleColor = Color(0xFFF9A2B0),
        ),
        "bug" to MarkdownCalloutColors(
            accent = Color(0xFFEC82BA),
            background = Color(0xFF22121B),
            titleColor = Color(0xFFF5A7D0),
        ),
        "example" to MarkdownCalloutColors(
            accent = Color(0xFFB898F0),
            background = Color(0xFF191424),
            titleColor = Color(0xFFCEB7F7),
        ),
        "quote" to MarkdownCalloutColors(
            accent = Color(0xFF9CA3AB),
            background = Color(0xFF17191B),
            titleColor = Color(0xFFC4CCD4),
        ),
    ),
    markdownSyntax = MarkdownSyntaxColors(
        keyword = Color(0xFFC9A4F8),
        string = Color(0xFF7DD89E),
        number = Color(0xFFF2B872),
        comment = Color(0xFF97A2AB),
        type = Color(0xFF72D2DB),
        function = Color(0xFF85BCF8),
        operator = Color(0xFFC4CCD4),
        attribute = Color(0xFFF299B8),
        diffAdded = Color(0xFF7BE0A0),
        diffDeleted = Color(0xFFFF9B98),
        diffAddedBg = Color(0xFF143321),
        diffDeletedBg = Color(0xFF3B191B),
    ),
    codeBlockBackground = MidnightColorScheme.surfaceContainer,
    codeBlockBorder = Color(0xFF667369),
    codeHeaderBackground = MidnightColorScheme.surfaceContainerHigh,
    codeHeaderText = Color(0xFFB4C0B5),
    tagPillBackground = Color(0xFF172B20),
    tagPillText = Color(0xFF8AE0A8),
    tagPillBorder = Color(0xFF54966C),
    kbdBackground = MidnightColorScheme.surfaceContainerHigh,
    kbdBorder = Color(0xFF667369),
    kbdText = MidnightColorScheme.onSurface,
    propertiesBackground = MidnightColorScheme.surfaceContainerLowest,
    propertiesBorder = Color(0xFF667369),
    propertiesKeyText = Color(0xFFA3B0A2),
    unresolvedLinkText = Color(0xFF98A69B),
    embedCardBackground = MidnightColorScheme.surfaceContainerLowest,
    embedCardBorder = Color(0xFF667369),
)

private fun themeContrastRatio(foreground: Color, background: Color): Float {
    val fg = foreground.compositeOver(background).luminance()
    val bg = background.luminance()
    return (maxOf(fg, bg) + 0.05f) / (minOf(fg, bg) + 0.05f)
}

private fun ensureOpaqueThemeContrast(
    preferred: Color,
    minimum: Float,
    fallback: Color,
    backgrounds: List<Color>,
): Color {
    val primaryBackdrop = backgrounds.first()
    val opaquePreferred = if (preferred.alpha >= 1f) preferred else preferred.compositeOver(primaryBackdrop)
    if (backgrounds.all { themeContrastRatio(opaquePreferred, it) >= minimum }) {
        return opaquePreferred
    }
    return if (fallback.alpha >= 1f) fallback else fallback.compositeOver(primaryBackdrop)
}

/**
 * Resolves semantic Markdown reading-surface colors for [theme] and [chromeScheme].
 *
 * Beige ([AppTheme.SEPIA]) always uses its fixed warm palette, even when Material You is active.
 * Dynamic Light and Midnight retain calibrated semantic hues (highlights, callouts, syntax) for
 * the fixed reading paper while deriving neutral code/card containers and tag pills from
 * [chromeScheme] so fixed forest/sage chrome never leaks into Material You.
 */
internal fun markdownReaderPaletteFor(
    theme: AppTheme,
    chromeScheme: ColorScheme,
): MarkdownReaderPalette {
    if (theme == AppTheme.SEPIA) return BeigeMarkdownReaderPalette
    val fixedScheme = colorSchemeFor(theme)
    val base = if (theme.isDark()) MidnightMarkdownReaderPalette else LightMarkdownReaderPalette
    if (chromeScheme == fixedScheme) return base

    val pageBackground = theme.readingPageBackground
    val dark = theme.isDark()
    val codeBg = chromeScheme.surfaceContainerLow
    val codeHeaderBg = chromeScheme.surfaceContainerHigh
    val kbdBg = if (dark) chromeScheme.surfaceContainerHigh else chromeScheme.surfaceContainerLow
    val cardBg = chromeScheme.surfaceContainerLow
    val tagBg = chromeScheme.primaryContainer

    val codeBorder = ensureOpaqueThemeContrast(
        preferred = chromeScheme.outline,
        minimum = 3f,
        fallback = chromeScheme.onSurfaceVariant,
        backgrounds = listOf(codeBg, codeHeaderBg, pageBackground),
    )
    val cardBorder = ensureOpaqueThemeContrast(
        preferred = chromeScheme.outline,
        minimum = 3f,
        fallback = chromeScheme.onSurfaceVariant,
        backgrounds = listOf(cardBg, pageBackground),
    )
    val kbdBorder = ensureOpaqueThemeContrast(
        preferred = chromeScheme.outline,
        minimum = 3f,
        fallback = chromeScheme.onSurfaceVariant,
        backgrounds = listOf(kbdBg, pageBackground),
    )
    val tagBorder = ensureOpaqueThemeContrast(
        preferred = chromeScheme.primary,
        minimum = 3f,
        fallback = chromeScheme.onPrimaryContainer,
        backgrounds = listOf(tagBg, pageBackground),
    )

    return base.copy(
        codeBlockBackground = codeBg,
        codeBlockBorder = codeBorder,
        codeHeaderBackground = codeHeaderBg,
        codeHeaderText = ensureOpaqueThemeContrast(
            preferred = chromeScheme.onSurfaceVariant,
            minimum = 4.5f,
            fallback = chromeScheme.onSurface,
            backgrounds = listOf(codeHeaderBg),
        ),
        tagPillBackground = tagBg,
        tagPillText = ensureOpaqueThemeContrast(
            preferred = chromeScheme.onPrimaryContainer,
            minimum = 4.5f,
            fallback = chromeScheme.onSurface,
            backgrounds = listOf(tagBg),
        ),
        tagPillBorder = tagBorder,
        kbdBackground = kbdBg,
        kbdBorder = kbdBorder,
        kbdText = ensureOpaqueThemeContrast(
            preferred = chromeScheme.onSurface,
            minimum = 4.5f,
            fallback = fixedScheme.onSurface,
            backgrounds = listOf(kbdBg),
        ),
        propertiesBackground = cardBg,
        propertiesBorder = cardBorder,
        propertiesKeyText = ensureOpaqueThemeContrast(
            preferred = chromeScheme.onSurfaceVariant,
            minimum = 4.5f,
            fallback = chromeScheme.onSurface,
            backgrounds = listOf(cardBg),
        ),
        unresolvedLinkText = ensureOpaqueThemeContrast(
            preferred = chromeScheme.onSurfaceVariant,
            minimum = 4.5f,
            fallback = fixedScheme.onSurfaceVariant,
            backgrounds = listOf(pageBackground),
        ),
        embedCardBackground = cardBg,
        embedCardBorder = cardBorder,
    )
}
