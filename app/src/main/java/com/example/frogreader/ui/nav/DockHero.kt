package com.example.frogreader.ui.nav

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp as lerpFloat
import com.example.frogreader.ui.dock.dockBarHeight
import com.example.frogreader.ui.library.LibraryHero
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.theme.librarySurface
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val DockHeroGap = 6.dp

/**
 * Single borderless `22.dp` floating container above the bottom bar.
 * Displays the currently-reading Hero card at rest on Library, and smoothly
 * container-transforms in place into the 3-row Add menu when `+` is tapped
 * (expanding upward from 0dp on Profile or empty Library).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DockMorphContainer(
    modifier: Modifier = Modifier,
    hero: LibraryHero?,
    onLibrary: Boolean,
    heroReveal: () -> Float,
    importExpanded: Boolean,
    adding: AddingBooks,
    cardColor: Color,
    isLight: Boolean,
    onDismiss: () -> Unit,
    onAddBook: () -> Unit,
    onScanFolder: () -> Unit,
    onNewShelf: () -> Unit,
    onAddToQueue: () -> Unit,
    onLogBook: () -> Unit,
) {
    val morph = animateFloatAsState(
        targetValue = if (importExpanded) 1f else 0f,
        animationSpec = FrogMotion.move(.001f),
        label = "dockHeroAddMorph",
    )
    val menuMounted by remember { derivedStateOf { importExpanded || morph.value > 0.001f } }

    // Retain the outgoing hero briefly so swipe-dismiss and search smoothly
    // collapse the 78dp slot and 6dp gap down to 0dp instead of snapping.
    var displayedHero by remember { mutableStateOf(hero) }
    if (hero != null) displayedHero = hero
    var heroInitialized by remember { mutableStateOf(hero != null) }
    val heroPresence = remember { Animatable(if (hero != null) 1f else 0f) }
    val swipeOffsetX = remember { Animatable(0f) }
    var cardWidthPx by remember { mutableStateOf(0) }
    var dismissingKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(hero != null) {
        if (hero != null) {
            if (!heroInitialized) {
                heroInitialized = true
                heroPresence.snapTo(1f)
            } else {
                heroPresence.animateTo(
                    targetValue = 1f,
                    animationSpec = FrogMotion.move(.001f),
                )
            }
        } else {
            heroInitialized = true
            heroPresence.animateTo(
                targetValue = 0f,
                animationSpec = FrogMotion.move(.001f),
            )
            displayedHero = null
            dismissingKey = null
            swipeOffsetX.snapTo(0f)
        }
    }

    LaunchedEffect(hero?.key) {
        val active = hero ?: return@LaunchedEffect
        if (dismissingKey != active.key) {
            dismissingKey = null
            swipeOffsetX.snapTo(0f)
        }
    }

    val activeHero = displayedHero
    if (activeHero == null && !menuMounted) return

    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val barHeight = dockBarHeight()
    val haptics = LocalFrogHaptics.current
    val scope = rememberCoroutineScope()
    val currentHero by rememberUpdatedState(hero)
    val origin = activeHero?.bookId?.let { rememberBookOrigin(it) }
    val opening = LocalBookOpening.current
    if (opening != null && origin != null && hero != null) DisposableEffect(opening, origin) {
        opening.bar = origin
        onDispose { if (opening.bar === origin) opening.bar = null }
    }
    // The place of a book in the air is kept at its full size, and stays so until the bar has come in around it.
    val rawReveal by rememberUpdatedState(heroReveal)
    val inFront by rememberUpdatedState(onLibrary)
    var seated by remember(origin) { mutableStateOf(false) }
    LaunchedEffect(origin) {
        if (origin == null) return@LaunchedEffect
        snapshotFlow { origin.lent }.collectLatest { lent ->
            if (lent) seated = true
            else {
                snapshotFlow { !inFront || rawReveal() * heroPresence.value >= .999f }.first { it }
                seated = false
            }
        }
    }
    val reveal = remember(origin) {
        { if (seated || origin?.lent == true) 1f else rawReveal().coerceIn(0f, 1f) * heroPresence.value.coerceIn(0f, 1f) }
    }
    val cardShape = RoundedCornerShape(22.dp)
    val baseShadow = if (isLight) 2.dp else 0.dp
    val openShadow = if (isLight) 12.dp else 10.dp
    val menuSurface = scheme.librarySurface
    val menuShape = RoundedCornerShape(24.dp)
    val swipeEnabled = hero != null && hero.onDismiss != null && !importExpanded && onLibrary && dismissingKey != hero.key

    // It is thrown towards the side reading comes from: left, or right on a right-to-left phone.
    val outwards = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f

    // Outer Layout reserves the dynamic 6dp bottom gap outside the clipped card.
    // Clip only at the bottom edge (top of the segmented bar) so horizontal swipe-left
    // can glide freely off-screen while vertical tuck never peeks through the 3dp bar gaps.
    Layout(
        modifier = modifier
            .fillMaxWidth()
            .drawWithContent {
                clipRect(
                    left = -size.width * 2f,
                    top = -size.height * 2f,
                    right = size.width * 3f,
                    bottom = size.height,
                ) {
                    this@drawWithContent.drawContent()
                }
            },
        content = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { cardWidthPx = it.width }
                    .liftsBook(origin, enabled = hero != null && !importExpanded && onLibrary && dismissingKey != hero.key)
                    .then(if (origin != null && !importExpanded) Modifier.preparesBook(origin) else Modifier)
                    .then(if (origin != null) Modifier.bookOrigin(origin, 22.dp, cardColor) else Modifier)
                    .then(
                        if (swipeEnabled) {
                            Modifier.pointerInput(hero.key, outwards) {
                                val velocityTracker = VelocityTracker()
                                var crossedThreshold = false
                                var activeDrag = false
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        velocityTracker.resetTracking()
                                        crossedThreshold = false
                                        activeDrag = true
                                        scope.launch { swipeOffsetX.stop() }
                                    },
                                    onHorizontalDrag = { change, dragged ->
                                        val dragAmount = dragged * outwards
                                        if (!activeDrag) return@detectHorizontalDragGestures
                                        change.consume()
                                        velocityTracker.addPointerInputChange(change)
                                        val current = swipeOffsetX.value
                                        // A swipe away tracks 1:1; the other way gives subtle rubber-band tension.
                                        val maxRight = with(density) { 26.dp.toPx() }
                                        val next = when {
                                            current + dragAmount <= 0f -> current + dragAmount
                                            dragAmount > 0f -> (current + dragAmount * 0.22f).coerceAtMost(maxRight)
                                            else -> (current + dragAmount).coerceAtLeast(0f)
                                        }
                                        // In this very event: the next one adds to the value it leaves.
                                        scope.launch(start = CoroutineStart.UNDISPATCHED) { swipeOffsetX.snapTo(next) }
                                        val width = cardWidthPx.coerceAtLeast(1)
                                        val nowCrossed = next <= -width * 0.28f
                                        if (nowCrossed != crossedThreshold) {
                                            crossedThreshold = nowCrossed
                                            haptics.threshold(nowCrossed)
                                        }
                                    },
                                    onDragCancel = {
                                        activeDrag = false
                                        scope.launch {
                                            swipeOffsetX.animateTo(
                                                targetValue = 0f,
                                                animationSpec = FrogMotion.move(.5f),
                                            )
                                        }
                                    },
                                    onDragEnd = {
                                        activeDrag = false
                                        val width = cardWidthPx.coerceAtLeast(1).toFloat()
                                        val velocityX = velocityTracker.calculateVelocity().x * outwards
                                        val flingThresholdPx = with(density) { 620.dp.toPx() }
                                        val minFlingDragPx = with(density) { 18.dp.toPx() }
                                        val shouldDismiss = swipeOffsetX.value <= -width * 0.28f ||
                                            (velocityX <= -flingThresholdPx && swipeOffsetX.value < -minFlingDragPx)
                                        val targetHero = currentHero
                                        if (shouldDismiss && targetHero?.onDismiss != null) {
                                            dismissingKey = targetHero.key
                                            // It leaves at the speed of the finger, and the place under it closes meanwhile.
                                            scope.launch { swipeOffsetX.animateTo(-width * 1.15f, FrogMotion.move(.5f), velocityX.coerceAtMost(0f)) }
                                            targetHero.onDismiss.invoke()
                                        } else {
                                            scope.launch {
                                                swipeOffsetX.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = FrogMotion.move(.5f),
                                                    initialVelocity = velocityX,
                                                )
                                            }
                                        }
                                    },
                                )
                            }
                        } else {
                            Modifier
                        },
                    )
                    .graphicsLayer {
                        val m = morph.value.coerceIn(0f, 1f)
                        val shown = reveal()
                        val eff = maxOf(shown, m)
                        // Fade the whole card surface to zero BEFORE its height gets thin,
                        // and tuck it smoothly behind the bottom bar horizon so no sliver remains.
                        val tuckAlpha = ((eff - 0.18f) / 0.82f).coerceIn(0f, 1f)
                        val tuckScale = lerpFloat(0.95f, 1f, eff)
                        val w = size.width.coerceAtLeast(1f)
                        val dragX = swipeOffsetX.value
                        val dragProgress = ((-dragX) / (w * 0.92f)).coerceIn(0f, 1f)
                        val swipeAlpha = lerpFloat((1f - dragProgress * 1.08f).coerceIn(0f, 1f), 1f, m)
                        val swipeScale = lerpFloat(1f, 0.95f, dragProgress * (1f - m))
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        translationX = dragX * (1f - m) * outwards
                        translationY = (1f - eff) * 14.dp.toPx()
                        scaleX = swipeScale * tuckScale
                        scaleY = swipeScale * tuckScale
                        alpha = swipeAlpha * tuckAlpha
                        shadowElevation = lerpFloat(
                            baseShadow.toPx() * (1f - dragProgress),
                            openShadow.toPx(),
                            m,
                        ) * tuckAlpha
                        shape = if (m > 0.5f) menuShape else cardShape
                        clip = true
                        ambientShadowColor = scheme.scrim
                        spotShadowColor = scheme.scrim
                    }
                    .drawBehind {
                        drawRect(lerp(cardColor, menuSurface, morph.value.coerceIn(0f, 1f)))
                    },
            ) {
                Layout(
                    modifier = Modifier.fillMaxWidth(),
                    content = {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    val m = morph.value.coerceIn(0f, 1f)
                                    val shown = reveal()
                                    val heroAlpha = ((shown - 0.10f) / 0.90f).coerceIn(0f, 1f) *
                                        (1f - m / .3f).coerceIn(0f, 1f)
                                    alpha = heroAlpha
                                    val scale = 1f - 0.03f * m
                                    scaleX = scale
                                    scaleY = scale
                                    translationY = m * 10.dp.toPx()
                                }
                                .then(
                                    if (importExpanded || !onLibrary || hero == null) {
                                        Modifier.clearAndSetSemantics {}
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) {
                            activeHero?.content?.invoke()
                        }
                        if (menuMounted) {
                            DockAddMenu(
                                enabled = importExpanded,
                                adding = adding,
                                morphProgress = { morph.value },
                                onScanLast = {
                                    onDismiss()
                                    adding.onScanLast()
                                },
                                onAddBook = {
                                    onDismiss()
                                    onAddBook()
                                },
                                onScanFolder = {
                                    onDismiss()
                                    onScanFolder()
                                },
                                onNewShelf = {
                                    onDismiss()
                                    onNewShelf()
                                },
                                onAddToQueue = {
                                    onDismiss()
                                    onAddToQueue()
                                },
                                onLogBook = {
                                    onDismiss()
                                    onLogBook()
                                },
                            )
                        } else {
                            Spacer(Modifier)
                        }
                    },
                ) { measurables, constraints ->
                    val childConstraints = constraints.copy(minHeight = 0)
                    val heroPlaceable = measurables[0].measure(childConstraints)
                    // Leave the close button reachable in landscape and with large text.
                    val menuMaxHeight = (constraints.maxHeight -
                        (barHeight + DockHeroGap).roundToPx()).coerceAtLeast(0)
                    val menuPlaceable = measurables[1].measure(childConstraints.copy(maxHeight = menuMaxHeight))
                    val shown = reveal()
                    val m = morph.value.coerceIn(0f, 1f)
                    val closedH = if (activeHero != null) heroPlaceable.height * shown else 0f
                    val openH = if (menuMounted) menuPlaceable.height.toFloat() else 0f
                    val h = lerpFloat(closedH, openH, m).roundToInt().coerceAtLeast(0)
                    layout(constraints.maxWidth, h) {
                        if (activeHero != null && h > 0) {
                            val heroY = if (m > 0.001f) {
                                h - heroPlaceable.height
                            } else {
                                (h - heroPlaceable.height) / 2
                            }
                            heroPlaceable.placeRelative(0, heroY)
                        }
                        if (menuMounted && h > 0) {
                            menuPlaceable.placeRelative(0, 0)
                        }
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val card = measurables[0].measure(constraints)
        val eff = maxOf(
            reveal(),
            morph.value.coerceIn(0f, 1f),
        )
        val gap = if (card.height > 0) (DockHeroGap.toPx() * eff).roundToInt() else 0
        layout(card.width, card.height + gap) {
            if (card.height > 0) card.placeRelative(0, 0)
        }
    }
}
