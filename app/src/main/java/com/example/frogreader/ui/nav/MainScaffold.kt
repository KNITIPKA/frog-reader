package com.example.frogreader.ui.nav

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp as lerpFloat
import com.example.frogreader.R
import com.example.frogreader.ui.components.PagerPillInteraction
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.components.rememberPagerPillInteraction
import com.example.frogreader.ui.dock.DockEdgePadding
import com.example.frogreader.ui.dock.DockHost
import com.example.frogreader.data.importing.ImportState
import com.example.frogreader.ui.dock.DockItem
import com.example.frogreader.ui.dock.DockRing
import com.example.frogreader.ui.dock.DockSpec
import com.example.frogreader.ui.dock.DockTone
import com.example.frogreader.ui.dock.FrogDock
import com.example.frogreader.ui.dock.LocalDockHost
import com.example.frogreader.ui.dock.dockBarHeight
import com.example.frogreader.ui.dock.dockSpring
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.library.LibraryBarMotion
import com.example.frogreader.ui.library.LibraryHero
import com.example.frogreader.ui.library.LocalLibraryBarMotion
import com.example.frogreader.ui.library.libraryDockHidden
import com.example.frogreader.ui.library.libraryDockMotion
import com.example.frogreader.ui.library.libraryDockShadeFraction
import com.example.frogreader.ui.theme.dockSurface

/**
 * The app around the navigation graph: the page, the dim of an open Add menu and the one dock.
 * On Library and Profile the dock shows the tabs, with the book in progress above them.
 * Any other screen names its own actions through [ScreenDock][com.example.frogreader.ui.dock.ScreenDock],
 * and the same tiles reshape into them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FrogMainScaffold(
    hero: LibraryHero? = null,
    topLevel: Boolean,
    dockVisible: Boolean = true,
    selectedTab: NavTab,
    onTabSelected: (NavTab) -> Unit,
    tabProgress: () -> Float = { if (selectedTab == NavTab.PROFILE) 1f else 0f },
    adding: AddingBooks = remember { AddingBooks() },
    importExpanded: Boolean,
    onImportExpandedChange: (Boolean) -> Unit,
    onAddBook: () -> Unit,
    onScanFolder: () -> Unit,
    onNewShelf: () -> Unit,
    onAddToQueue: () -> Unit = {},
    onLogBook: () -> Unit = {},
    dockHost: DockHost = remember { DockHost() },
    /** The navigation entry in front, whose actions the dock shows. */
    screen: String? = null,
    /** This screen will name its actions in a moment: wait for them instead of hiding. */
    screenHasDock: Boolean = false,
    content: @Composable (PaddingValues) -> Unit,
) {
    val published = dockHost.current(screen)
    val held = remember { HeldDock() }
    // A page that has the dock but no buttons yet is about to name them as well.
    val waiting = published == null && (dockHost.page != null || !topLevel && screenHasDock)
    val home = if (waiting) held.home else published == null && topLevel
    val profileActive = home && selectedTab == NavTab.PROFILE
    val menuExpanded = importExpanded && home
    // Scrolling hides the dock in Library only. Elsewhere it leaves when a screen has no actions.
    val shown = !home || dockVisible || (menuExpanded && !profileActive)
    val hidden = animateFloatAsState(if (shown) 0f else 1f, libraryDockMotion(shown), label = "libraryDockHidden")
    val libraryMotion = remember(hidden) { LibraryBarMotion(hidden) }
    // Keep the hero offstage during a horizontal drag from a collapsed library.
    // Wait for full vertical collapse so hiding never changes the dock height mid-slide.
    val libraryCollapsed by remember(libraryMotion) { derivedStateOf { libraryMotion.value >= 1f } }
    LaunchedEffect(home, shown, libraryMotion) {
        if (!home) libraryMotion.reset() else if (shown) libraryMotion.release()
    }
    val partiallyVisible by remember(libraryMotion) { derivedStateOf { libraryMotion.limit?.value?.let { it < 1f } == true } }

    val pill = rememberPagerPillInteraction(
        selectedIndex = if (selectedTab == NavTab.PROFILE) 1 else 0,
        selectedWidthFraction = .5f,
        pagerProgress = tabProgress,
        enabled = home && !waiting && !menuExpanded && (shown || profileActive || partiallyVisible),
        onSelect = {
            if (menuExpanded) onImportExpandedChange(false)
            onTabSelected(if (it == 1) NavTab.PROFILE else NavTab.LIBRARY)
        },
    )
    // Under an open folder the dock just leaves: turning into tabs on the way out would be noise.
    val retiring = home && !waiting && !shown && !profileActive && !held.tabs && !libraryCollapsed
    val spec = when {
        waiting || retiring -> held.spec
        home -> homeDock(selectedTab, pill, adding.state, menuExpanded) { onImportExpandedChange(!menuExpanded) }
        else -> published ?: DockSpec.None
    }
    SideEffect {
        held.spec = spec
        held.home = home
        if (!waiting && !retiring) held.tabs = home
    }
    // The app starts with its first tiles in place, whatever screen they are of: nothing slides in or grows.
    val starting = held.starting
    if (spec.items.isNotEmpty()) SideEffect { held.starting = false }
    val leaving = !home && spec.items.isEmpty() && !(starting && waiting)
    val gone = animateFloatAsState(if (leaving) 1f else 0f,
        FrogMotion.move(.002f), label = "dockGone")
    val away = animateFloatAsState(if (home) 0f else 1f, dockSpring(.002f), label = "dockAwayFromHome")
    val offstage = { 1f - (1f - libraryDockHidden(libraryMotion.value, tabProgress())) * (1f - gone.value.coerceIn(0f, 1f)) }
    val enabled = !waiting && !retiring && !leaving && (shown || profileActive || partiallyVisible)

    val scheme = MaterialTheme.colorScheme
    val light = scheme.surface.luminance() > .5f
    val opening = LocalBookOpening.current
    // The shade lies over the pages and so over a book in the air, but under its card. It waits for the book to land.
    val shadeOfBook = animateFloatAsState(if (opening?.bar?.lent == true) 0f else 1f, FrogMotion.fade(), label = "dockShade")
    val clearance = dockBarHeight() + 18.dp
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            // The activity has painted the screen already.
            containerColor = Color.Transparent,
            contentColor = scheme.onBackground,
            bottomBar = {
                // Keep content clearance constant throughout the slide. Menu
                // expansion and hiding must never reflow the book grid.
                Spacer(
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility.only(WindowInsetsSides.Bottom))
                        .height(clearance),
                )
            },
            content = { padding ->
                CompositionLocalProvider(
                    LocalLibraryBarMotion provides libraryMotion,
                    LocalDockHost provides dockHost,
                ) {
                    content(padding)
                }
            },
        )
        // Scrim sits behind the dock so the morphed Add card and segmented bar
        // stay lit and interactive above the dimmed library/profile canvas.
        FabMenuScrim(
            visible = menuExpanded,
            onDismiss = { onImportExpandedChange(false) },
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .graphicsLayer {
                    val gone = offstage()
                    translationY = (size.height + 8.dp.toPx()) * gone
                    // A keyboard lifts the dock, also an absent one: it must not rise over a page without a dock.
                    alpha = if (gone >= .999f && opening?.bar?.landing != true) 0f else 1f
                }
                .then(if (enabled) Modifier else Modifier.clearAndSetSemantics {}),
            contentAlignment = Alignment.BottomCenter,
        ) {
            if (home && !menuExpanded) {
                // The measured dock includes the hero when present and travels with it.
                val strength = if (light) .13f else .26f
                Box(Modifier.matchParentSize().padding(top = DockEdgePadding).drawWithCache {
                    val ramp = 28.dp.toPx()
                    val shade = Brush.verticalGradient(
                        0f to scheme.scrim.copy(alpha = 0f),
                        .5f to scheme.scrim.copy(alpha = strength * .72f),
                        1f to scheme.scrim.copy(alpha = strength),
                        endY = ramp,
                    )
                    onDrawBehind {
                        val bottom = libraryMotion.bottomClearance?.value ?: return@onDrawBehind
                        val amount = libraryDockShadeFraction(size.height, bottom, ramp, tabProgress())
                        if (amount > 0f) drawRect(shade, alpha = amount * (1f - away.value.coerceIn(0f, 1f)) * shadeOfBook.value)
                    }
                })
            }
            FrogDock(
                spec = spec,
                barModifier = if (home && !retiring) pill.modifier else Modifier,
                home = home && !retiring,
                enabled = enabled,
                animate = { !starting && offstage() < .98f },
                onHeight = { dockHost.height = it },
                shadow = { lerpFloat(if (light) .13f else .24f, if (light) .05f else 0f, tabProgress()) },
            ) {
                DockMorphContainer(
                    hero = hero,
                    onLibrary = home && selectedTab == NavTab.LIBRARY,
                    heroReveal = {
                        if (home && !dockVisible && libraryCollapsed) 0f
                        else (1f - tabProgress()).coerceIn(0f, 1f) * (1f - away.value.coerceIn(0f, 1f))
                    },
                    importExpanded = menuExpanded,
                    adding = adding,
                    cardColor = scheme.dockSurface,
                    isLight = light,
                    onDismiss = { onImportExpandedChange(false) },
                    onAddBook = onAddBook,
                    onScanFolder = onScanFolder,
                    onNewShelf = onNewShelf,
                    onAddToQueue = onAddToQueue,
                    onLogBook = onLogBook,
                )
            }
        }
    }
}

/** What the dock showed last, for the frames before a new screen names its own actions. */
private class HeldDock {
    var spec = DockSpec.None
    var home = false
    /** Whether [spec] is the library tabs. */
    var tabs = true
    /** No tiles have been shown yet. */
    var starting = true
}

@Composable
private fun homeDock(
    selectedTab: NavTab, pill: PagerPillInteraction, importing: ImportState?, menuExpanded: Boolean, onAdd: () -> Unit,
): DockSpec {
    // One reversible timeline keeps the icon and both colors in sync on rapid taps.
    val open = animateFloatAsState(if (menuExpanded) 1f else 0f, FrogMotion.move(.002f), label = "quickAddProgress")
    val fraction = importing?.fraction
    val present = animateFloatAsState(if (fraction != null) 1f else 0f, FrogMotion.fade(.004f), label = "importRingPresence")
    // It leaves as far as it got: full after the last book, and where it was when it is stopped.
    val filled = remember { Animatable(0f) }
    LaunchedEffect(fraction) {
        if (fraction == null) return@LaunchedEffect
        if (present.value < .05f) filled.snapTo(0f)
        filled.animateTo(fraction, FrogMotion.fill(.002f))
    }
    val ring = remember { DockRing({ filled.value }, { present.value }) }
    return DockSpec(listOf(
        DockItem("library", frogIcon(R.drawable.ic_fr_book_open), stringResource(R.string.nav_library),
            selected = selectedTab == NavTab.LIBRARY, selection = { 1f - pill.progress() }, onClick = { pill.select(0) }),
        DockItem("add", frogIcon(R.drawable.ic_fr_plus), label = null, tone = DockTone.ADD,
            busy = importing != null && fraction == null && !menuExpanded, ring = ring,
            width = 56.dp, selection = { open.value }, turn = { 45f * open.value },
            description = stringResource(if (menuExpanded) R.string.fab_menu_close else R.string.fab_menu_open),
            state = importing?.let { importProgressText(it) }
                ?: stringResource(if (menuExpanded) R.string.fab_menu_expanded else R.string.fab_menu_collapsed),
            onClick = onAdd),
        DockItem("profile", frogIcon(R.drawable.ic_fr_user), stringResource(R.string.nav_profile),
            selected = selectedTab == NavTab.PROFILE, selection = { pill.progress() }, onClick = { pill.select(1) }),
    ))
}

/**
 * The dim behind an open Add menu.
 *
 * Drawn above the entire Scaffold so screen content dims together while the
 * morphed dock card and bottom bar above it stay lit and tappable.
 *
 * Not composed at all once it has faded out, so an invisible sheet of glass is
 * never left over the library swallowing taps.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FabMenuScrim(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val alphaState = animateFloatAsState(
        targetValue = if (visible) FabScrimAlpha else 0f,
        animationSpec = FrogMotion.move(.002f),
        label = "fabMenuScrim",
    )
    val mounted by remember { derivedStateOf { alphaState.value > 0.001f } }
    if (!visible && !mounted) return

    val scrim = MaterialTheme.colorScheme.scrim
    Box(
        modifier = modifier
            .drawWithContent {
                val a = alphaState.value.coerceIn(0f, 1f)
                if (a > 0f) drawRect(scrim.copy(alpha = a))
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = visible,
                onClick = onDismiss,
            ),
    )
}

/** How dark the library goes behind an open Add menu. */
private const val FabScrimAlpha = 0.44f
