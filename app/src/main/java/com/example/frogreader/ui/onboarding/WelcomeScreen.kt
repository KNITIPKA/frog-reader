package com.example.frogreader.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.dock.DockAccessory
import com.example.frogreader.ui.dock.DockItem
import com.example.frogreader.ui.dock.DockSpec
import com.example.frogreader.ui.dock.DockTone
import com.example.frogreader.ui.dock.LocalDockHost
import com.example.frogreader.ui.dock.LocalDockPage
import com.example.frogreader.ui.dock.ScreenDock
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.PagerBackHandler
import com.example.frogreader.ui.motion.TickOnSwipe
import com.example.frogreader.ui.settings.openContact
import com.example.frogreader.ui.theme.ThemeWhenSeen
import com.example.frogreader.ui.theme.texturedBackground
import com.example.frogreader.ui.theme.valueWhenSeen
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The steps of the first launch, in their order. */
internal enum class WelcomeStep { WELCOME, LOOK, CONTROLS, BETA }

/** Under this name the setup holds the dock of the app. */
internal const val WelcomeDockPage = "welcome"

/**
 * The first launch, a screen for each choice. It lies over the library and borrows the app dock: when [open] turns off,
 * the dock goes back to the library by itself, so Back becomes Library, the last button Profile, and + grows between.
 */
@Composable
internal fun WelcomeScreen(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    onFinish: () -> Unit,
    open: Boolean = true,
    isSaving: Boolean = false,
    errorMessage: String? = null,
    /** Kept with the settings of the reader, not with those of the app. */
    readingMode: ReadingMode = ReadingMode.PAGES,
    onReadingMode: (ReadingMode) -> Unit = {},
    startStep: WelcomeStep = WelcomeStep.WELCOME,
) {
    val steps = WelcomeStep.entries
    val pager = rememberPagerState(initialPage = startStep.ordinal) { steps.size }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val haptics = LocalFrogHaptics.current
    val host = LocalDockHost.current
    val go: (Int) -> Unit = { page ->
        scope.launch { pager.animateScrollToPage(page.coerceIn(0, steps.lastIndex), animationSpec = FrogMotion.move()) }
    }
    val target = pager.targetPage

    DisposableEffect(host, open) {
        if (open) host?.openPage(WelcomeDockPage)
        onDispose { host?.closePage(WelcomeDockPage) }
    }
    TickOnSwipe(pager)
    // Back on the first step is not taken: the system closes the app, with its own preview of it.
    PagerBackHandler(pager, enabled = open && !isSaving && target > 0, to = { (it - 1).coerceAtLeast(0) }, onSelect = go)
    BackHandler(open && isSaving) {}

    // A link that could not be opened. It says so above the buttons and goes away by itself.
    var linkFailure by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(linkFailure, target) {
        if (linkFailure != null) {
            delay(if (target == WelcomeStep.BETA.ordinal) NoticeMillis else 0)
            linkFailure = null
        }
    }
    // Saving takes a moment that cannot be seen; the button only says so when it takes longer.
    // The other steps are built one by one while nothing moves, so the first swipe to them only has to move.
    var built by remember { mutableIntStateOf(0) }
    LaunchedEffect(pager) {
        while (built < steps.lastIndex) {
            delay(BuildMillis)
            snapshotFlow { pager.isScrollInProgress }.first { !it }
            built++
        }
    }
    var slowSave by remember { mutableStateOf(false) }
    LaunchedEffect(isSaving) {
        if (isSaving) delay(SlowSaveMillis)
        slowSave = isSaving
    }

    val scheme = MaterialTheme.colorScheme
    val pane = stringResource(R.string.welcome_pane)
    CompositionLocalProvider(LocalDockPage provides WelcomeDockPage, LocalContentColor provides scheme.onSurface) {
        Box(
            Modifier.fillMaxSize().texturedBackground(scheme.surface)
                // Being hit keeps touches from the library underneath.
                .pointerInput(Unit) { detectDragGestures { change, _ -> change.consume() } }
                .semantics { paneTitle = pane; isTraversalGroup = true },
        ) {
            Column(
                Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                StepMarks(pager, Modifier.padding(top = 14.dp, bottom = 6.dp))
                HorizontalPager(
                    pager, Modifier.fillMaxWidth().weight(1f), beyondViewportPageCount = built,
                    userScrollEnabled = open && !isSaving, key = { steps[it].name },
                ) { page ->
                    val hidden by remember(pager, page) {
                        derivedStateOf { abs(pager.currentPage + pager.currentPageOffsetFraction - page) >= 1f }
                    }
                    ThemeWhenSeen(hidden, turn = page) {
                        val shown = valueWhenSeen(settings, hidden, turn = page)
                        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                            when (steps[page]) {
                                WelcomeStep.WELCOME -> GreetingPage()
                                WelcomeStep.LOOK -> LookPage(shown, onSettingsChange, enabled = !isSaving)
                                WelcomeStep.CONTROLS -> ControlsPage(shown, onSettingsChange, readingMode, onReadingMode, enabled = !isSaving)
                                WelcomeStep.BETA -> BetaPage { linkFailure = context.openContact(it) }
                            }
                        }
                    }
                }
            }
            val notice = errorMessage ?: linkFailure?.let { stringResource(it) }
            ScreenDock(DockSpec(
                items = welcomeButtons(
                    steps[target], busy = slowSave,
                    onBack = { if (open && !isSaving) go(target - 1) },
                    onNext = {
                        if (open && !isSaving) {
                            if (target < steps.lastIndex) go(target + 1)
                            else {
                                haptics.confirm()
                                onFinish()
                            }
                        }
                    },
                ),
                accessory = notice?.let { text -> DockAccessory("welcome:$text") { WelcomeNotice(text) } },
            ), active = open, fades = true)
        }
    }
}

@Composable
internal fun welcomeButtons(step: WelcomeStep, busy: Boolean, onBack: () -> Unit, onNext: () -> Unit): List<DockItem> {
    val last = step == WelcomeStep.entries.last()
    return listOfNotNull(
        DockItem(
            "welcome:back", frogIcon(R.drawable.ic_fr_arrow_left), stringResource(R.string.welcome_back),
            DockTone.QUIET, enabled = !busy, onClick = onBack,
        ).takeIf { step != WelcomeStep.entries.first() },
        DockItem(
            "welcome:next", frogIcon(if (last) R.drawable.ic_fr_check else R.drawable.ic_fr_arrow_right),
            stringResource(when {
                busy -> R.string.welcome_saving
                last -> R.string.welcome_finish
                step == WelcomeStep.WELCOME -> R.string.welcome_start
                else -> R.string.welcome_continue
            }),
            DockTone.SAVE, enabled = !busy, busy = busy,
            // The longer words, and they have to fit in large letters too.
            weight = 1.25f, onClick = onNext,
        ),
    )
}

/** A mark for each step; the one on the screen is long and in the accent, and follows the finger. */
@Composable
private fun StepMarks(pager: PagerState, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val description = stringResource(R.string.welcome_step, pager.currentPage + 1, pager.pageCount)
    Row(
        modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(pager.pageCount) { index ->
            Spacer(Modifier.size(28.dp, 4.dp).drawBehind {
                val place = pager.currentPage + pager.currentPageOffsetFraction
                val here = (1f - abs(place - index)).coerceIn(0f, 1f)
                drawRoundRect(lerp(scheme.outlineVariant, scheme.primary, here), cornerRadius = CornerRadius(size.height / 2f))
            })
        }
    }
}

@Composable
private fun WelcomeNotice(text: String) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        Icon(frogIcon(R.drawable.ic_fr_circle_alert), null, Modifier.size(15.dp), tint = colors.error)
        Text(
            text, Modifier.weight(1f, fill = false).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall, color = colors.error,
        )
    }
}

private const val NoticeMillis = 4_000L
private const val SlowSaveMillis = 400L
private const val BuildMillis = 250L
