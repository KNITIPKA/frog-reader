package com.example.frogreader.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.ProfileSearchCategory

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

/** How one reading status looks wherever it is named. */
@Immutable
data class ReadingLogStatusColors(
    val fill: Color,
    val ink: Color,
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
    val cardBorder: Color,
    val noteContainer: Color,
    val noteBorder: Color,
    val inProgress: ReadingLogStatusColors,
    val finished: ReadingLogStatusColors,
    val abandoned: ReadingLogStatusColors,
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

internal val LightCompletionInk = Color(0xFF805B10)

private val DarkCompletionFill = Color(0xFF342B16)

internal val DarkCompletionInk = Color(0xFFE8C568)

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
        cardBorder = Color(0xFFE3E8EB),
        noteContainer = Color(0xFFF4F6F7),
        noteBorder = Color(0xFFE1E6E9),
        inProgress = ReadingLogStatusColors(
            fill = scheme.primaryContainer,
            ink = scheme.onPrimaryContainer,
            border = Color(0xFFB5D9C5),
        ),
        finished = ReadingLogStatusColors(
            fill = LightCompletionFill,
            ink = LightCompletionInk,
            border = Color(0xFFDFC994),
        ),
        abandoned = ReadingLogStatusColors(
            fill = Color(0xFFE5EAEC),
            ink = Color(0xFF4C5752),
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
        cardBorder = Color(0xFFE5D8C6),
        noteContainer = Color(0xFFF4ECE1),
        noteBorder = Color(0xFFDFD1BF),
        inProgress = ReadingLogStatusColors(
            fill = scheme.primaryContainer,
            ink = scheme.onPrimaryContainer,
            border = Color(0xFFD8C4AC),
        ),
        finished = ReadingLogStatusColors(
            fill = LightCompletionFill,
            ink = LightCompletionInk,
            border = Color(0xFFDFC994),
        ),
        abandoned = ReadingLogStatusColors(
            fill = scheme.surfaceContainerHigh,
            ink = Color(0xFF5A4B3B),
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
    cardBorder = Color(0xFF1E241F),
    noteContainer = Color(0xFF171C18),
    noteBorder = Color(0xFF242C25),
    inProgress = ReadingLogStatusColors(
        fill = Color(0xFF1F3627),
        ink = Color(0xFF7BD69B),
        border = Color(0xFF2E4D39),
    ),
    finished = ReadingLogStatusColors(
        fill = DarkCompletionFill,
        ink = DarkCompletionInk,
        border = Color(0xFF524423),
    ),
    abandoned = ReadingLogStatusColors(
        fill = Color(0xFF212822),
        ink = Color(0xFFA2AEA1),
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
    AppTheme.DUSK -> DuskExtraColors
    AppTheme.OLED -> MidnightExtraColors
}

private val DuskExtraColors by lazy { dynamicFrogColors(DuskColorScheme, dark = true) }

/** The same extra-token policy used by the live app and by theme previews. */
internal fun frogColorsFor(
    theme: AppTheme,
    scheme: ColorScheme,
    dynamicColor: Boolean,
): FrogExtraColors = if (theme.usesWallpaperColors(dynamicColor)) {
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
                cardBorder = scheme.outlineVariant.copy(alpha = 0.45f),
                noteContainer = scheme.surfaceContainer,
                noteBorder = scheme.outlineVariant,
                inProgress = ReadingLogStatusColors(
                    fill = scheme.primaryContainer,
                    ink = scheme.onPrimaryContainer,
                    border = scheme.outlineVariant,
                ),
                finished = base.finished.copy(
                ),
                abandoned = ReadingLogStatusColors(
                    fill = scheme.surfaceContainerHigh,
                    ink = scheme.onSurfaceVariant,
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
