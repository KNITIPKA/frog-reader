package com.example.frogreader.ui.nav

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import com.example.frogreader.ui.motion.FrogMotion

// Shared by tab taps and Back. Direct drags retain the pager's native fling.
internal val TabSwitchAnimation = FrogMotion.move(threshold = 0.25f)

// Opening a book is the reader's own motion: the page comes forward out of the library.
internal val ReaderFade = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
    visibilityThreshold = 0.001f,
)

/** How far the page underneath moves, and how dark it gets, while another one covers it. */
internal const val UnderShift = .25f

internal fun NavDestination?.isTopLevel(): Boolean {
    val destination = this ?: return false
    return destination.hasRoute<LibraryRoute>() || destination.hasRoute<ProfileRoute>()
}

/** Screens that always name their dock actions. The dock waits for them instead of leaving and coming back. */
internal fun NavDestination.hasDock(): Boolean =
    hasRoute<StatsRoute>() || hasRoute<ReadingQueueRoute>() || hasRoute<ReadingLogRoute>() ||
        hasRoute<BookInfoRoute>() || hasRoute<BookMetadataRoute>()

// Reader closing uses a bounded, non-overshooting curve for both layers.
internal val ReaderCloseMotion = tween<Float>(durationMillis = 220, easing = LinearOutSlowInEasing)
