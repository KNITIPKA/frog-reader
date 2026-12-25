package com.example.frogreader.ui.motion

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection

/**
 * How everything outside the reader moves. Springs, never fixed times: a new touch takes over from
 * the current place and speed, so nothing waits and nothing jumps. See docs/motion.md.
 */
internal object FrogMotion {
    /** Places and sizes: pages, panels, cards, the dock. Settles in about a third of a second. */
    fun <T> move(threshold: T? = null): SpringSpec<T> = spring(Spring.DampingRatioNoBouncy, 420f, threshold)

    /** Small parts under the finger: chevrons, pills, checks, row heights. */
    fun <T> quick(threshold: T? = null): SpringSpec<T> = spring(Spring.DampingRatioNoBouncy, 900f, threshold)

    /** Colors and opacity. Quicker than movement, so nothing travels half-transparent. */
    fun <T> fade(threshold: T? = null): SpringSpec<T> = spring(Spring.DampingRatioNoBouncy, 1200f, threshold)

    /** A small thing that lands: a tick, a star, a new folder. The only spring that overshoots. */
    fun <T> pop(threshold: T? = null): SpringSpec<T> = spring(.62f, 700f, threshold)

    /** Progress and charts filling up: slow enough to be read as an amount. */
    fun <T> fill(threshold: T? = null): SpringSpec<T> = spring(Spring.DampingRatioNoBouncy, 120f, threshold)

    // Without a threshold a spring of pixels runs on for a hundredth of a pixel, and keeps its content alive.
    val moveOffset: FiniteAnimationSpec<IntOffset> = move(IntOffset.VisibilityThreshold)
    val moveSize: FiniteAnimationSpec<IntSize> = move(IntSize.VisibilityThreshold)
    private val quickSize: FiniteAnimationSpec<IntSize> = quick(IntSize.VisibilityThreshold)
    val fadeAlpha: FiniteAnimationSpec<Float> = fade(.004f)
    // One thing instead of another in the same place: the old one is gone before the new one can be read.
    val makeWay: FiniteAnimationSpec<Float> = spring(Spring.DampingRatioNoBouncy, 6000f, .01f)
    val takeOver: FiniteAnimationSpec<Float> = spring(Spring.DampingRatioNoBouncy, 800f, .004f)
    private val moveScale: FiniteAnimationSpec<Float> = move(.0005f)

    /** Items of a lazy list or grid taking new places: `Modifier.animateItem(fadeAlpha, itemPlacement, fadeAlpha)`. */
    val itemPlacement: FiniteAnimationSpec<IntOffset> = spring(Spring.DampingRatioNoBouncy, 600f, IntOffset.VisibilityThreshold)

    /** `Modifier.animateContentSize(FrogMotion.resize)`. */
    val resize: FiniteAnimationSpec<IntSize> = quickSize

    /** A row or section unfolding in the flow of a page. */
    fun unfold(from: Alignment.Vertical = Alignment.Top): EnterTransition = expandVertically(quickSize, from) + fadeIn(fadeAlpha)

    fun fold(towards: Alignment.Vertical = Alignment.Top): ExitTransition = shrinkVertically(quickSize, towards) + fadeOut(fadeAlpha)

    /** A small thing appearing in a place kept for it. */
    fun appear(): EnterTransition = scaleIn(pop(.001f), .7f) + fadeIn(fadeAlpha)

    fun vanish(): ExitTransition = scaleOut(quick(.001f), .7f) + fadeOut(fadeAlpha)

    /** One text or picture replacing another in the same place. */
    fun swap(): ContentTransform = fadeIn(takeOver) togetherWith fadeOut(makeWay)

    /**
     * Steps inside one page or panel: deeper and later come from the right, back and earlier from the left.
     * The old step leaves at the same pace, so they read as neighbours. On a right-to-left phone all of it is
     * the other way round, so screens take it from [rememberStep].
     */
    fun step(forward: Boolean, rtl: Boolean = false): ContentTransform {
        val side = if (forward != rtl) 1 else -1
        return ContentTransform(
            targetContentEnter = slideInHorizontally(moveOffset) { side * it / 6 } + fadeIn(takeOver),
            initialContentExit = slideOutHorizontally(moveOffset) { -side * it / 6 } + fadeOut(makeWay),
            sizeTransform = SizeTransform(clip = false) { _, _ -> moveSize },
        )
    }

    /** [step] for the side this phone reads from. */
    @Composable
    fun rememberStep(): (forward: Boolean) -> ContentTransform {
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        return remember(rtl) { { forward -> step(forward, rtl) } }
    }

    /** Something settling into place over the page: a closing welcome screen, a preview. */
    fun zoomOut(): ExitTransition = scaleOut(moveScale, 1.03f) + fadeOut(fadeAlpha)
}

/** The same springs for Material parts: menus, dialogs, bottom panels, switches. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal object FrogMotionScheme : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = FrogMotion.move()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = FrogMotion.quick()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = spring(Spring.DampingRatioNoBouncy, 300f)
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = FrogMotion.fade()
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = spring(Spring.DampingRatioNoBouncy, 2000f)
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = spring(Spring.DampingRatioNoBouncy, 700f)
}
