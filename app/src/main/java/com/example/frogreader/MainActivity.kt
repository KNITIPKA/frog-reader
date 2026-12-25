package com.example.frogreader

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.DocumentsContract
import android.view.KeyEvent
import android.view.animation.PathInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.drawable.toDrawable
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.frogreader.data.AppLockDelay
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.LightThemeDefault
import com.example.frogreader.data.SettingsRepository
import com.example.frogreader.data.StartupDestination
import com.example.frogreader.data.effectiveTheme
import com.example.frogreader.data.model.DarkThemeDefault
import com.example.frogreader.data.model.GitHubUpdate
import com.example.frogreader.data.model.ReaderChromeStyle
import com.example.frogreader.data.parser.BookParsers
import com.example.frogreader.data.update.GitHubUpdates
import com.example.frogreader.data.update.UpdateCheckStatus
import com.example.frogreader.data.update.UpdateTransfer
import com.example.frogreader.ui.dock.DockHost
import com.example.frogreader.ui.dock.DockPage
import com.example.frogreader.ui.latinDigits
import com.example.frogreader.ui.library.BookFileSheet
import com.example.frogreader.ui.library.BookInfoScreen
import com.example.frogreader.ui.library.BookMetadataScreen
import com.example.frogreader.ui.library.ImportPreviewScreen
import com.example.frogreader.ui.library.LibraryHero
import com.example.frogreader.ui.library.LibraryScreen
import com.example.frogreader.ui.library.LibraryViewModel
import com.example.frogreader.ui.library.ScanFolderScreen
import com.example.frogreader.ui.library.buildEntries
import com.example.frogreader.ui.library.libraryHeaderCorner
import com.example.frogreader.ui.library.prepareLibraryCovers
import com.example.frogreader.ui.library.welcomeCoverBooks
import com.example.frogreader.ui.lock.LockScreen
import com.example.frogreader.ui.lock.LockViewModel
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.PagerBackHandler
import com.example.frogreader.ui.motion.TickOnSwipe
import com.example.frogreader.ui.motion.rememberFrogHaptics
import com.example.frogreader.ui.nav.AppPages
import com.example.frogreader.ui.nav.BookInfoRoute
import com.example.frogreader.ui.nav.BookMetadataRoute
import com.example.frogreader.ui.nav.BookOpening
import com.example.frogreader.ui.nav.FrogMainScaffold
import com.example.frogreader.ui.nav.KeepBooksReady
import com.example.frogreader.ui.nav.LibraryRoute
import com.example.frogreader.ui.nav.LocalBookOpening
import com.example.frogreader.ui.nav.NavTab
import com.example.frogreader.ui.nav.ProfileRoute
import com.example.frogreader.ui.nav.ProfileSearchRoute
import com.example.frogreader.ui.nav.QuotesAndBookmarksRoute
import com.example.frogreader.ui.nav.ReaderRoute
import com.example.frogreader.ui.nav.ReadingLogCameraRoute
import com.example.frogreader.ui.nav.ReadingLogInfoRoute
import com.example.frogreader.ui.nav.ReadingLogRoute
import com.example.frogreader.ui.nav.ReadingQueueRoute
import com.example.frogreader.ui.nav.SettingsRoute
import com.example.frogreader.ui.nav.StatsRoute
import com.example.frogreader.ui.nav.TabSwitchAnimation
import com.example.frogreader.ui.nav.TabSwitchController
import com.example.frogreader.ui.nav.TrackerRoute
import com.example.frogreader.ui.nav.UpdatesRoute
import com.example.frogreader.ui.nav.hasDock
import com.example.frogreader.ui.nav.isTopLevel
import com.example.frogreader.ui.nav.open
import com.example.frogreader.ui.nav.reportsReaderScreen
import com.example.frogreader.ui.onboarding.WelcomeScreen
import com.example.frogreader.ui.profile.ProfileScreen
import com.example.frogreader.ui.profile.ProfileSearchScreen
import com.example.frogreader.ui.profile.ReadingLogCameraScreen
import com.example.frogreader.ui.profile.ReadingLogScreen
import com.example.frogreader.ui.profile.ReadingQueueScreen
import com.example.frogreader.ui.reader.ReaderScreen
import com.example.frogreader.ui.reader.ReaderUpdateNotice
import com.example.frogreader.ui.settings.LibraryUpdateBanner
import com.example.frogreader.ui.settings.SettingsScreen
import com.example.frogreader.ui.settings.UpdateSettingsPage
import com.example.frogreader.ui.settings.rememberInstallUpdate
import com.example.frogreader.ui.stats.StatsScreen
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.ui.theme.MaterialTypography
import com.example.frogreader.ui.theme.appColorScheme
import com.example.frogreader.ui.theme.isDark
import com.example.frogreader.ui.theme.sided
import com.example.frogreader.ui.tracker.TrackerScreen
import com.example.frogreader.widget.ContinueReadingWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The root of the device's own storage, for the picker to open at.
 *
 * ACTION_OPEN_DOCUMENT otherwise starts in "Recent", which lists whatever the
 * user last touched in any app — rarely where their books are. Providers that
 * do not honour the hint simply ignore it.
 */
private fun storageRootUri(): Uri? = runCatching {
    DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_PROVIDER, "primary:")
}.getOrNull()

private const val EXTERNAL_STORAGE_PROVIDER = "com.android.externalstorage.documents"

/**
 * Picks one or more book files.
 *
 * The MIME list is deliberately wide. Android has no registered type for FB2 or
 * MOBI, so nearly every provider reports them — and plenty of EPUBs — as
 * application/octet-stream; a filter listing only the "correct" ebook types
 * hides most of the user's library from them and leaves only EPUB selectable.
 * The system picker can only hide non-matching files, never grey them out, so
 * the choice is between showing some files that are not books and hiding books
 * that are. A file that turns out not to be one is caught on content when it is
 * opened, and says so.
 */
private class OpenSupportedBooksContract : ActivityResultContract<Array<String>, List<Uri>>() {
    override fun createIntent(context: Context, input: Array<String>): Intent {
        return Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, input)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            storageRootUri()?.let { putExtra(DocumentsContract.EXTRA_INITIAL_URI, it) }
        }
    }

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> {
        if (resultCode != Activity.RESULT_OK || intent == null) return emptyList()
        // A multi-select result arrives as ClipData; a single tap still arrives
        // as `data`, even when EXTRA_ALLOW_MULTIPLE was asked for.
        intent.clipData?.let { clip ->
            return (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
        }
        return listOfNotNull(intent.data)
    }
}

/** Swallows all haptics when vibration is disabled in the app settings. */
private object NoOpHapticFeedback : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

class MainActivity : ComponentActivity() {

    private val pendingIntents = MutableStateFlow<Intent?>(null)
    // Launcher taps can reopen the singleTask Activity instead of creating another one.
    private val welcomeLaunchRequests = MutableStateFlow(0L)

    /** Set by the reader while it is on screen; returns true when consumed. */
    @Volatile
    var volumeKeyHandler: ((forward: Boolean) -> Boolean)? = null
    private var volumeKeyDownConsumed = false

    /** Read by the splash screen every frame until the app has something to show. */
    private var contentReady = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        latinDigits(newBase.resources.configuration)?.let(::applyOverrideConfiguration)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Before super.onCreate, as the splash API requires. It holds the
        // system starting window on screen until `contentReady`, which is what
        // removes the blank frames the app used to boot through.
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        val updates = (application as FrogReaderApp).githubUpdates
        updates?.onActivityOpened(newTask = savedInstanceState == null)
        welcomeLaunchRequests.value = savedInstanceState?.getLong(WelcomeLaunchStateKey) ?: 0L

        // The window BEHIND the splash, painted in the theme the app was last
        // running in. Without it the hand-off exposes Theme.Material.Light's
        // own background for a frame — grey on a Midnight install.
        val bootTheme = SettingsRepository.bootTheme(this)
        val bootDynamicColor = SettingsRepository.bootDynamicColor(this)
        val bootScheme = appColorScheme(this, bootTheme, bootDynamicColor)
        window.setBackgroundDrawable(bootScheme.surface.toArgb().toDrawable())

        // Start checking first-launch state on IO immediately, in parallel with
        // Compose initialization and DataStore loading.
        val preloadedWelcome: Deferred<Boolean>? = if (savedInstanceState == null) {
            lifecycleScope.async(Dispatchers.IO) {
                (application as FrogReaderApp).settingsRepository.shouldShowWelcome(
                    completedForLaunch = false,
                )
            }
        } else {
            null
        }

        // Compose paints the app canvas (or the reader's paper) under both bars.
        // The default auto style adds a white/dark three-button navigation scrim,
        // including over Beige. Explicit styles keep it transparent on API 26–28
        // and disable platform contrast enforcement on API 29+. Icon appearance
        // continues to follow the active app theme in the effects below.
        val transparentBars = if (bootTheme.isDark()) {
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = transparentBars, navigationBarStyle = transparentBars)
        // Never trade the display's full refresh rate for power while something moves. A still screen draws nothing anyway.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) window.isFrameRatePowerSavingsBalanced = false
        // A file/widget intent remains queued while welcome or app lock is on screen.
        // An explicit saved null also prevents replaying an already consumed launch intent.
        @Suppress("DEPRECATION")
        val restoredPendingIntent = savedInstanceState?.getParcelable<Intent>(PendingIntentStateKey)
        pendingIntents.value = if (savedInstanceState?.containsKey(PendingIntentStateKey) == true) {
            restoredPendingIntent
        } else {
            intent
        }

        splash.setKeepOnScreenCondition { !contentReady }
        splash.setOnExitAnimationListener { splashView ->
            // Hand off rather than cut: the splash lifts and fades while the
            // app scales up into place underneath it.
            splashView.view.animate()
                .alpha(0f)
                .scaleX(SplashExitScale)
                .scaleY(SplashExitScale)
                .setDuration(SplashExitMillis)
                .setInterpolator(PathInterpolator(0.4f, 0f, 0.2f, 1f))
                .withEndAction { splashView.remove() }
                .start()
        }

        setContent {
            val app = application as FrogReaderApp
            val appSettings by app.settingsRepository.appSettings.collectAsState(initial = null)
            val settings = appSettings
            val requestedWelcomeLaunch by welcomeLaunchRequests.collectAsState()
            var welcomeLaunch by rememberSaveable { mutableStateOf(requestedWelcomeLaunch) }
            var savingWelcome by remember { mutableStateOf(false) }
            // A launcher tap during Continue waits for its persistence coroutine. Welcome's
            // draft reset must not cancel the save or overwrite a queued file/widget intent.
            LaunchedEffect(requestedWelcomeLaunch, savingWelcome) {
                if (!savingWelcome) welcomeLaunch = requestedWelcomeLaunch
            }

            // Completion belongs to this launch: configuration changes and restoring an
            // existing task keep navigation, while a fresh debug launch replays Welcome.
            var welcomeCompletedForLaunch by rememberSaveable(welcomeLaunch) { mutableStateOf(false) }
            var welcomeRequired by remember(welcomeLaunch) {
                mutableStateOf<Boolean?>(when {
                    welcomeCompletedForLaunch -> false
                    welcomeLaunch > 0L -> true
                    else -> null
                })
            }
            var welcomeError by rememberSaveable(welcomeLaunch) { mutableStateOf<String?>(null) }
            val welcomeScope = rememberCoroutineScope()
            // Only welcome-owned fields are saved as a draft; unrelated preferences remain live.
            var draftChrome by rememberSaveable(welcomeLaunch) { mutableStateOf<String?>(null) }
            var draftDestination by rememberSaveable(welcomeLaunch) { mutableStateOf<String?>(null) }
            var draftTheme by rememberSaveable(welcomeLaunch) { mutableStateOf<String?>(null) }
            var draftFollowSystem by rememberSaveable(welcomeLaunch) { mutableStateOf<Boolean?>(null) }
            var draftLightDefault by rememberSaveable(welcomeLaunch) { mutableStateOf<String?>(null) }
            var draftDarkDefault by rememberSaveable(welcomeLaunch) { mutableStateOf<String?>(null) }
            var draftDynamicColor by rememberSaveable(welcomeLaunch) { mutableStateOf<Boolean?>(null) }
            val welcomeDraft = settings?.copy(
                readerChromeStyle = draftChrome?.let(ReaderChromeStyle::valueOf)
                    ?: settings.readerChromeStyle,
                startupDestination = draftDestination?.let(StartupDestination::valueOf)
                    ?: settings.startupDestination,
                theme = draftTheme?.let(AppTheme::valueOf) ?: settings.theme,
                followSystemTheme = draftFollowSystem ?: settings.followSystemTheme,
                lightThemeDefault = draftLightDefault?.let(LightThemeDefault::valueOf)
                    ?: settings.lightThemeDefault,
                darkThemeDefault = draftDarkDefault?.let(DarkThemeDefault::valueOf)
                    ?: settings.darkThemeDefault,
                dynamicColor = draftDynamicColor ?: settings.dynamicColor,
            )
            LaunchedEffect(welcomeLaunch) {
                if (welcomeRequired != null) return@LaunchedEffect
                try {
                    welcomeRequired = if (preloadedWelcome != null && welcomeLaunch == 0L && !welcomeCompletedForLaunch) {
                        preloadedWelcome.await()
                    } else {
                        app.settingsRepository.shouldShowWelcome(
                            completedForLaunch = welcomeCompletedForLaunch,
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Keep a usable, retryable screen if local persistence is unavailable.
                    welcomeError = getString(R.string.welcome_save_error)
                    welcomeRequired = true
                }
            }
            // Preview the theme immediately without persisting unfinished choices.
            val appearance = if (welcomeRequired == true) welcomeDraft else settings
            val systemDark = isSystemInDarkTheme()
            val theme = appearance?.effectiveTheme(systemDark) ?: bootTheme
            val dynamicColor = appearance?.dynamicColor ?: bootDynamicColor

            // Resolve LAST_BOOK after welcome saves, once per activity launch. Saveable state
            // preserves the original start across recreation and subsequent preference changes.
            var startupResolved by rememberSaveable { mutableStateOf(false) }
            var startupReaderBookId by rememberSaveable { mutableStateOf<String?>(null) }
            val immediateLibraryStart = !startupResolved &&
                settings != null &&
                welcomeRequired == false &&
                settings.startupDestination != StartupDestination.LAST_BOOK
            val effectiveStartupResolved = startupResolved || immediateLibraryStart
            LaunchedEffect(settings != null, welcomeRequired) {
                val currentSettings = settings ?: return@LaunchedEffect
                if (welcomeRequired != false || startupResolved) {
                    return@LaunchedEffect
                }
                if (currentSettings.startupDestination == StartupDestination.LAST_BOOK) {
                    startupReaderBookId = withContext(Dispatchers.IO) {
                        runCatching {
                            app.bookRepository.awaitLoaded()
                            app.bookRepository.books.value
                                .asSequence()
                                .filter { it.fileName != null && it.lastOpenedAtMillis != null }
                                .maxByOrNull { it.lastOpenedAtMillis ?: Long.MIN_VALUE }
                                ?.id
                        }.getOrNull()
                    }
                }
                startupResolved = true
            }
            val appReady = settings != null && welcomeRequired != null &&
                (welcomeRequired == true || effectiveStartupResolved)
            // Kept above the lock gate so a background re-lock does not throw
            // away the navigation stack and replay the startup destination.
            val navController = rememberNavController()
            val coverPreparation = remember(welcomeLaunch) {
                welcomeScope.async(start = CoroutineStart.LAZY) {
                    withContext(Dispatchers.IO) {
                        app.bookRepository.awaitLoaded()
                        val currentBooks = app.bookRepository.books.value
                        val currentEntries = buildEntries(currentBooks, app.bookRepository.shelves.value)
                        prepareLibraryCovers(
                            app,
                            welcomeCoverBooks(currentBooks, currentEntries)
                                .mapNotNull(app.bookRepository::coverFileFor),
                        )
                    }
                }
            }
            DisposableEffect(coverPreparation) {
                onDispose { coverPreparation.cancel() }
            }
            LaunchedEffect(welcomeRequired, coverPreparation) {
                if (welcomeRequired == true) coverPreparation.start()
            }
            var preparingNavigation by remember(welcomeLaunch) { mutableStateOf(false) }
            val navigationLaidOut = remember(welcomeLaunch) { CompletableDeferred<Unit>() }
            val completeWelcome: (AppSettings) -> Unit = { selected ->
                if (!savingWelcome) {
                    savingWelcome = true
                    welcomeError = null
                    welcomeScope.launch {
                        try {
                            app.settingsRepository.completeWelcome(selected)
                            if (!startupResolved) {
                                startupReaderBookId = withContext(Dispatchers.IO) {
                                    if (selected.startupDestination == StartupDestination.LAST_BOOK) {
                                        app.bookRepository.awaitLoaded()
                                        app.bookRepository.books.value.asSequence()
                                            .filter { it.fileName != null && it.lastOpenedAtMillis != null }
                                            .maxByOrNull { it.lastOpenedAtMillis ?: Long.MIN_VALUE }?.id
                                    } else null
                                }
                                startupResolved = true
                            }
                            if (startupReaderBookId == null) {
                                try {
                                    coverPreparation.await()
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    // Image preparation is best effort; saving preferences
                                    // must still allow entry if a local cover cannot be read.
                                }
                                // Mount navigation under the opaque welcome surface. Keep
                                // the same composition alive when that surface is removed.
                                preparingNavigation = true
                                navigationLaidOut.await()
                                // Layout precedes drawing; allow the prepared image painters
                                // and navigation's initial back stack to reach a drawn frame.
                                withFrameNanos { }
                            }
                            welcomeCompletedForLaunch = true
                            welcomeRequired = false
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            preparingNavigation = false
                            welcomeError = getString(R.string.welcome_save_error)
                        } finally {
                            savingWelcome = false
                        }
                    }
                }
            }
            // Status-bar icon contrast follows the app theme, not the system
            // dark mode (OLED on a light-mode phone still needs light icons).
            LaunchedEffect(theme, dynamicColor, welcomeRequired) {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !theme.isDark()
                    isAppearanceLightNavigationBars = !theme.isDark()
                }
                // Only committed preferences update the boot hint. An unfinished preview
                // must not become legacy-install evidence if the pending marker write failed.
                if (welcomeRequired == false) {
                    SettingsRepository.rememberBootAppearance(
                        context = this@MainActivity,
                        theme = theme,
                        dynamicColor = dynamicColor,
                    )
                }
            }

            if (appReady && !contentReady) {
                SideEffect { contentReady = true }
            }

            FrogReaderTheme(
                theme = theme,
                backgroundTexture = appearance?.backgroundTexture == true,
                dynamicColor = dynamicColor,
            ) {
                val lockViewModel: LockViewModel = viewModel()
                val installUpdate = if (updates != null) {
                    val entry by navController.currentBackStackEntryAsState()
                    val destination = entry?.destination
                    val onUpdatesRoute = welcomeRequired == false && settings != null &&
                        (!settings.appLock || lockViewModel.unlocked) &&
                        destination?.hasRoute<UpdatesRoute>() == true
                    LaunchedEffect(updates, onUpdatesRoute) {
                        updates.setUpdatesScreenVisible(onUpdatesRoute)
                    }
                    rememberInstallUpdate(
                        updates = updates,
                        canPresent = onUpdatesRoute,
                    )
                } else {
                    {}
                }
                val libraryDataLoaded by app.bookRepository.isLoaded.collectAsState()
                val landingOnLibrary = welcomeRequired == false &&
                    !(settings?.appLock == true && !lockViewModel.unlocked) &&
                    startupReaderBookId == null
                // Report fully drawn on the first real content frame (waiting for the
                // async library snapshot when landing on Library so TTFD is accurate).
                ReportDrawnWhen { appReady && (!landingOnLibrary || libraryDataLoaded) }
                RelockOnBackground(
                    lockViewModel = lockViewModel,
                    delay = settings?.appLockDelay ?: AppLockDelay.ONE_MINUTE,
                )

                val haptics =
                    if (settings?.haptics == false) NoOpHapticFeedback else LocalHapticFeedback.current
                CompositionLocalProvider(
                    LocalHapticFeedback provides haptics,
                    LocalFrogHaptics provides rememberFrogHaptics(settings?.haptics == true),
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface),
                    ) {
                        when {
                            // Still waiting on DataStore. The splash is holding
                            // the screen, so this is never actually seen.
                            settings == null || welcomeRequired == null -> Unit

                            else -> {
                                val showingWelcome = welcomeRequired == true
                                val locked = settings.appLock && !lockViewModel.unlocked
                                // Nothing of the library exists behind the lock until it opens.
                                if (!locked && effectiveStartupResolved && (!showingWelcome || preparingNavigation)) {
                                    Box(
                                        if (showingWelcome) Modifier.clearAndSetSemantics { }
                                        else Modifier,
                                    ) {
                                        AppNavigation(
                                            navController = navController,
                                            startupReaderBookId = startupReaderBookId,
                                            compactList = settings.compactList,
                                            libraryColumns = settings.libraryColumns.coerceIn(3, 5),
                                            searchCorner = libraryHeaderCorner(settings.viewMode, settings.libraryColumns),
                                            theme = theme,
                                            active = !showingWelcome,
                                            onNavigationLaidOut = { navigationLaidOut.complete(Unit) },
                                            updates = updates,
                                            onInstallUpdate = installUpdate,
                                        )
                                    }
                                }
                                AnimatedVisibility(
                                    visible = showingWelcome && !locked,
                                    enter = EnterTransition.None,
                                    exit = FrogMotion.zoomOut(),
                                ) {
                                    WelcomeScreen(
                                        settings = welcomeDraft ?: settings,
                                        onSettingsChange = { selected ->
                                            if (!savingWelcome && showingWelcome) {
                                                draftChrome = selected.readerChromeStyle.name
                                                draftDestination = selected.startupDestination.name
                                                draftTheme = selected.theme.name
                                                draftFollowSystem = selected.followSystemTheme
                                                draftLightDefault = selected.lightThemeDefault.name
                                                draftDarkDefault = selected.darkThemeDefault.name
                                                draftDynamicColor = selected.dynamicColor
                                                welcomeError = null
                                            }
                                        },
                                        onContinue = {
                                            if (showingWelcome) completeWelcome(welcomeDraft ?: settings)
                                        },
                                        isSaving = savingWelcome,
                                        errorMessage = welcomeError,
                                    )
                                }
                                AnimatedVisibility(
                                    visible = locked,
                                    enter = EnterTransition.None,
                                    exit = FrogMotion.zoomOut(),
                                ) { LockScreen(onUnlocked = { lockViewModel.unlocked = true }) }
                                if (showingWelcome && !locked) {
                                    // Hidden navigation must not respond to Back while the
                                    // welcome screen owns interaction, especially during save.
                                    BackHandler { if (!savingWelcome) finish() }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelable(PendingIntentStateKey, pendingIntents.value)
        outState.putLong(WelcomeLaunchStateKey, welcomeLaunchRequests.value)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) {
            (application as FrogReaderApp).githubUpdates?.check(automatic = true)
        }
        val isDebuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        if (shouldReplayWelcomeOnLauncherIntent(intent, isDebuggable)) {
            welcomeLaunchRequests.value += 1L
            return
        }
        pendingIntents.value = intent
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            val consumed = volumeKeyHandler
                ?.invoke(keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) == true
            volumeKeyDownConsumed = consumed
            if (consumed) return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) &&
            volumeKeyDownConsumed
        ) {
            volumeKeyDownConsumed = false
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    @Composable
    private fun RelockOnBackground(
        lockViewModel: LockViewModel,
        delay: AppLockDelay,
    ) {
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner, delay) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_STOP -> lockViewModel.onAppStopped()
                    Lifecycle.Event.ON_START -> lockViewModel.onAppStarted(delay)
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }

    @Composable
    private fun AppNavigation(
        compactList: Boolean,
        libraryColumns: Int,
        searchCorner: Dp,
        navController: NavHostController,
        startupReaderBookId: String?,
        theme: AppTheme,
        active: Boolean,
        onNavigationLaidOut: () -> Unit,
        updates: GitHubUpdates?,
        onInstallUpdate: () -> Unit,
    ) {
        val pagerState = rememberPagerState(initialPage = 0) { 2 }
        val coroutineScope = rememberCoroutineScope()
        val tabSwitch = remember(pagerState, coroutineScope) {
            TabSwitchController(coroutineScope) { page ->
                pagerState.animateScrollToPage(page, animationSpec = TabSwitchAnimation)
            }
        }

        TickOnSwipe(pagerState)

        val backStackEntry by navController.currentBackStackEntryAsState()
        val destination = backStackEntry?.destination
        var navigationHasLayout by remember { mutableStateOf(false) }
        LaunchedEffect(navigationHasLayout, backStackEntry, active) {
            if (!active && navigationHasLayout && backStackEntry != null) {
                withFrameNanos { }
                onNavigationLaidOut()
            }
        }
        // Null for the first frame, before the start destination reaches the
        // back stack. Mirror that destination so the bottom bar never flashes
        // over a reader-first launch.
        val startsInLibrary = startupReaderBookId == null
        val app = application as FrogReaderApp
        val opening = remember { BookOpening(app.readerWarmup) }
        opening.open = { navController.open(ReaderRoute(it)) }
        opening.putBack = { navController.popBackStack() }
        // A book held by a finger has not been opened yet: around it everything stays as it is in the library.
        val onTopLevel = opening.lifted || destination?.isTopLevel() ?: startsInLibrary
        val dockHost = remember { DockHost() }
        fun openReading(logId: String) {
            val repository = (application as FrogReaderApp).bookRepository
            val linked = repository.readingLog.value.firstOrNull { it.id == logId }?.linkedBookId
            if (linked != null && repository.booksIncludingArchived.value.any { it.id == linked }) {
                navController.open(BookInfoRoute(linked, readingTab = true, passId = logId))
            } else navController.open(ReadingLogInfoRoute(logId))
        }
        var deletedLogReading by remember { mutableStateOf<com.example.frogreader.data.ReadingLogDeletion?>(null) }

        // Defer LibraryViewModel creation on reader-first (LAST_BOOK) cold starts
        // until Library is actually reached or an external file import arrives.
        var libraryVmNeeded by rememberSaveable { mutableStateOf(startsInLibrary) }
        var pendingIntentImportUri by remember { mutableStateOf<Uri?>(null) }
        val needLibraryVm = libraryVmNeeded || onTopLevel || pendingIntentImportUri != null
        if (needLibraryVm && !libraryVmNeeded) {
            SideEffect { libraryVmNeeded = true }
        }
        val libraryViewModel: LibraryViewModel? = if (needLibraryVm) {
            viewModel(factory = LibraryViewModel.Factory)
        } else {
            null
        }
        opening.barInView = { pagerState.currentPage == 0 }
        LaunchedEffect(libraryViewModel, pendingIntentImportUri) {
            val vm = libraryViewModel ?: return@LaunchedEffect
            val uri = pendingIntentImportUri ?: return@LaunchedEffect
            pendingIntentImportUri = null
            vm.importFromIntent(uri)
        }

        // Logical selection changes only after settling, including accessibility,
        // back behavior and library dock lifecycle. A cancelled drag changes none
        // of these. Read continuous progress only inside the navigation visuals.
        val selectedTab = if (pagerState.settledPage == 1) NavTab.PROFILE else NavTab.LIBRARY
        val onLibrary = selectedTab == NavTab.LIBRARY
        val tabProgress: () -> Float = remember(pagerState) {
            { (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f) }
        }
        val backReturnsToLibrary by remember(pagerState) {
            derivedStateOf { pagerState.settledPage != 0 || pagerState.isScrollInProgress }
        }

        // Give the system bars back the moment the reader stops being
        // the destination — which is when the pop STARTS, not when the
        // reader finally leaves composition a transition later.
        val activity = LocalActivity.current
        val inReader = !opening.lifted && destination?.hasRoute<ReaderRoute>() == true
        // Library and Profile share one destination in the pager. Reapply icon
        // contrast on tab switches too; inReader alone stays false throughout
        // that transition and can leave stale light icons on a light surface.
        LaunchedEffect(backStackEntry, selectedTab, theme, activity, active) {
            if (!active || inReader) return@LaunchedEffect
            val window = activity?.window ?: return@LaunchedEffect
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.isAppearanceLightStatusBars = !theme.isDark()
            controller.isAppearanceLightNavigationBars = !theme.isDark()
        }

        val isImportingBook = libraryViewModel?.importing?.collectAsStateWithLifecycle()?.value ?: false

        if (active) {
            HandleIncomingIntents(
                navController = navController,
                onImportFromIntent = { uri ->
                    val vm = libraryViewModel
                    if (vm != null) {
                        vm.importFromIntent(uri)
                    } else {
                        pendingIntentImportUri = uri
                    }
                },
                hasSyntheticReaderStart = startupReaderBookId != null,
                updates = updates,
            )
        }

        var scanningFolder by remember { mutableStateOf<Uri?>(null) }
        var fabMenuExpanded by rememberSaveable { mutableStateOf(false) }
        var libraryHero by remember { mutableStateOf<LibraryHero?>(null) }
        var libraryDockVisible by remember { mutableStateOf(true) }
        var libraryTabSwipeEnabled by remember { mutableStateOf(true) }

        BackHandler(fabMenuExpanded) { fabMenuExpanded = false }
        // Back gesture on Profile tab returns to Library tab:
        PagerBackHandler(pagerState, enabled = onTopLevel && !fabMenuExpanded && backReturnsToLibrary) { tabSwitch.select(it) }

        // Horizontal paging must not reset the library's vertical scroll intent.
        LaunchedEffect(onTopLevel) {
            if (!onTopLevel) {
                fabMenuExpanded = false
                libraryDockVisible = true
            }
        }

        val onTabSelected: (NavTab) -> Unit = { tab ->
            val targetPage = when (tab) {
                NavTab.LIBRARY -> 0
                NavTab.PROFILE -> 1
            }
            if (destination?.isTopLevel() == true) {
                tabSwitch.select(targetPage)
            } else {
                navController.navigate(LibraryRoute) {
                    popUpTo(LibraryRoute) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
                coroutineScope.launch {
                    pagerState.scrollToPage(targetPage)
                }
            }
        }

        val filePicker = rememberLauncherForActivityResult(
            OpenSupportedBooksContract(),
        ) { uris ->
            if (uris.isNotEmpty()) {
                onTabSelected(NavTab.LIBRARY)
                libraryViewModel?.importBooks(uris)
            }
        }

        val folderPicker = rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocumentTree(),
        ) { treeUri -> if (treeUri != null) scanningFolder = treeUri }


        val conflict = libraryViewModel?.conflicts?.current?.collectAsStateWithLifecycle()?.value
        val offered = libraryViewModel?.offers?.current?.collectAsStateWithLifecycle()?.value
        val updateState = updates?.state?.collectAsStateWithLifecycle()?.value
        val canShowUpdate = active && navigationHasLayout && backStackEntry != null && !fabMenuExpanded &&
            !isImportingBook && conflict == null && offered == null && scanningFolder == null
        var settingsMinimizedAssetId by rememberSaveable { mutableStateOf<Long?>(null) }
        val activeTransfer = updateState?.transfer ?: UpdateTransfer.Idle
        LaunchedEffect(destination, activeTransfer) {
            val onSettingsOrUpdates = destination?.hasRoute<SettingsRoute>() == true ||
                destination?.hasRoute<UpdatesRoute>() == true
            if (!onSettingsOrUpdates || activeTransfer == UpdateTransfer.Idle) {
                settingsMinimizedAssetId = null
            }
        }
        val openUpdates: () -> Unit = {
            settingsMinimizedAssetId = null
            updates?.openUpdateSettings()
            navController.navigate(UpdatesRoute) {
                launchSingleTop = true
            }
        }
        val settingsHasBadge = updateState?.hasBadge == true
        var dismissedReaderTransferKey by rememberSaveable { mutableStateOf<String?>(null) }
        LaunchedEffect(activeTransfer is UpdateTransfer.Downloading || activeTransfer is UpdateTransfer.Verifying, activeTransfer.update?.versionCode) {
            if (activeTransfer !is UpdateTransfer.Downloading && activeTransfer !is UpdateTransfer.Verifying) {
                dismissedReaderTransferKey = null
            }
        }
        val bannerPrimary = updateState?.takeIf { it.showLibraryBanner }?.primaryUpdate
        @Composable
        fun buildUpdateBanner(
            primary: GitHubUpdate,
            transfer: UpdateTransfer,
            onDismissOverride: (() -> Unit)?,
        ) {
            val offerTitle = primary.title.ifBlank { primary.versionName }
            val percent = if (primary.size > 0L && transfer is UpdateTransfer.Downloading) {
                ((transfer.bytes * 100L) / primary.size).toInt().coerceIn(0, 100)
            } else {
                0
            }
            val downloadProgress = if (transfer is UpdateTransfer.Downloading) {
                if (primary.size > 0L) {
                    (transfer.bytes.toFloat() / primary.size.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
            } else {
                null
            }
            val statusLabel = when (transfer) {
                is UpdateTransfer.Downloading -> stringResource(R.string.updates_banner_downloading, percent)
                is UpdateTransfer.Verifying -> stringResource(R.string.updates_banner_verifying)
                is UpdateTransfer.Installing -> stringResource(R.string.updates_banner_installing)
                is UpdateTransfer.Ready -> stringResource(R.string.updates_ready)
                is UpdateTransfer.Failed -> stringResource(R.string.updates_banner_failed)
                UpdateTransfer.Idle -> stringResource(R.string.updates_available)
            }
            LibraryUpdateBanner(
                offerTitle = offerTitle,
                statusLabel = statusLabel,
                isReady = transfer is UpdateTransfer.Ready || transfer is UpdateTransfer.Installing,
                downloadProgress = downloadProgress,
                isFailed = transfer is UpdateTransfer.Failed,
                onClick = openUpdates,
                onDismiss = onDismissOverride,
            )
        }
        val libraryUpdateBanner: (@Composable () -> Unit)? =
            if (updates != null && updateState != null && bannerPrimary != null) {
                {
                    val transfer = updateState.transfer
                    val canDismiss = transfer is UpdateTransfer.Idle ||
                        transfer is UpdateTransfer.Ready ||
                        transfer is UpdateTransfer.Failed
                    buildUpdateBanner(
                        primary = bannerPrimary,
                        transfer = transfer,
                        onDismissOverride = if (canDismiss) {
                            { updates.dismissLibraryBanner(bannerPrimary) }
                        } else {
                            null
                        },
                    )
                }
            } else {
                null
            }
        val settingsMinimizedPrimary = activeTransfer.update?.takeIf {
            settingsMinimizedAssetId != null && it.assetId == settingsMinimizedAssetId
        }
        val settingsUpdateBanner: (@Composable () -> Unit)? =
            if (updates != null && settingsMinimizedPrimary != null) {
                {
                    val canDismiss = activeTransfer is UpdateTransfer.Ready ||
                        activeTransfer is UpdateTransfer.Failed
                    buildUpdateBanner(
                        primary = settingsMinimizedPrimary,
                        transfer = activeTransfer,
                        onDismissOverride = if (canDismiss) {
                            { settingsMinimizedAssetId = null }
                        } else {
                            null
                        },
                    )
                }
            } else {
                null
            }

        KeepBooksReady(app, opening, libraryHero?.bookId, inLibrary = active && onTopLevel && !opening.lifted)
        CompositionLocalProvider(LocalBookOpening provides opening) { FrogMainScaffold(
            dockHost = dockHost,
            screen = backStackEntry?.id,
            screenHasDock = destination?.hasDock() == true,
            topLevel = onTopLevel,
            hero = libraryHero,
            dockVisible = libraryDockVisible,
            selectedTab = selectedTab,
            onTabSelected = onTabSelected,
            tabProgress = tabProgress,
            importing = isImportingBook,
            importExpanded = fabMenuExpanded,
            onImportExpandedChange = { fabMenuExpanded = it },
            onAddBook = {
                if (!isImportingBook) {
                    filePicker.launch(BookParsers.SUPPORTED_MIME_TYPES)
                }
            },
            onScanFolder = { folderPicker.launch(storageRootUri()) },
            onNewShelf = {
                onTabSelected(NavTab.LIBRARY)
                libraryViewModel?.createShelf()
            },
            onAddToQueue = {
                navController.open(ReadingQueueRoute)
                navController.currentBackStackEntry?.savedStateHandle?.set("readingQueueAdd", true)
            },
            onLogBook = {
                navController.open(ReadingLogRoute)
                navController.currentBackStackEntry?.savedStateHandle?.set("readingLogAdd", true)
            },
        ) { innerPadding ->
            // NOT padded by innerPadding: a screen that resizes the
            // moment the route changes re-measures itself in the middle
            // of its own transition. The screens that need clearance
            // take it as content padding instead, so their scrolling
            // content clears the bar while their background does not.
            AppPages(
                navController = navController,
                startDestination = startupReaderBookId?.let { ReaderRoute(it) } ?: LibraryRoute,
                modifier = Modifier.fillMaxSize().reportsReaderScreen(app).onGloballyPositioned {
                    navigationHasLayout = it.size.width > 0 && it.size.height > 0
                },
                animate = active,
            ) {
                page<LibraryRoute> {
                    // Profile is built in the first quiet moment after the library is up, so the first
                    // swipe to it has nothing left to do. Never while the books are moving: that would
                    // cost the scroll frames. Once built, both tabs stay mounted.
                    var keepOffscreenTab by rememberSaveable { mutableStateOf(false) }
                    val needOffscreenTab by remember(pagerState) {
                        derivedStateOf {
                            keepOffscreenTab || pagerState.currentPage != 0 || pagerState.isScrollInProgress
                        }
                    }
                    LaunchedEffect(needOffscreenTab) {
                        if (needOffscreenTab) keepOffscreenTab = true
                    }
                    val libraryTouch = remember { LastScroll() }
                    LaunchedEffect(active) {
                        if (!active || keepOffscreenTab) return@LaunchedEffect
                        (application as FrogReaderApp).bookRepository.isLoaded.first { it }
                        do delay(QuietMillis) while (SystemClock.uptimeMillis() - libraryTouch.at < QuietMillis)
                        keepOffscreenTab = true
                    }
                    val activeLibraryViewModel = libraryViewModel
                        ?: viewModel(viewModelStoreOwner = this@MainActivity, factory = LibraryViewModel.Factory)
                    HorizontalPager(
                        state = pagerState,
                        beyondViewportPageCount = if (needOffscreenTab) 1 else 0,
                        userScrollEnabled = onTopLevel && !fabMenuExpanded && (!onLibrary || libraryTabSwipeEnabled),
                        modifier = Modifier.fillMaxSize().nestedScroll(libraryTouch),
                        key = { page -> if (page == 0) "library" else "profile" },
                    ) { page ->
                        when (page) {
                            0 -> LibraryScreen(
                                compactList = compactList,
                                columns = libraryColumns,
                                onHeroChange = { libraryHero = it },
                                onDockVisible = { libraryDockVisible = it },
                                dockVisible = libraryDockVisible,
                                onTabSwipeEnabled = { libraryTabSwipeEnabled = it },
                                dockScrollEnabled = true,
                                profileProgress = tabProgress,
                                viewModel = activeLibraryViewModel,
                                contentPadding = innerPadding,
                                onOpenBook = { book ->
                                    navController.open(ReaderRoute(book.id))
                                },
                                onOpenMarkdownNote = { book, path, returnCanvasTarget ->
                                    navController.navigate(
                                        ReaderRoute(
                                            bookId = book.id,
                                            notePath = path,
                                            returnCanvasTarget = returnCanvasTarget,
                                        ),
                                    )
                                },
                                onOpenSettings = { navController.open(SettingsRoute) },
                                onEditBook = { navController.open(BookInfoRoute(it.id, editRequested = true)) },
                                onBookInfo = { navController.open(BookInfoRoute(it.id)) },
                                onMyReading = { navController.open(BookInfoRoute(it.id, readingTab = true)) },
                                onPassages = {
                                    navController.open(QuotesAndBookmarksRoute)
                                    navController.currentBackStackEntry?.savedStateHandle?.set("showPassages", it.id)
                                },
                                settingsHasBadge = settingsHasBadge,
                                updateBanner = libraryUpdateBanner,
                            )
                            1 -> ProfileScreen(
                                contentPadding = innerPadding,
                                isActive = active && onTopLevel && !onLibrary,
                                onOpenSettings = { navController.open(SettingsRoute) },
                                onOpenSearch = { navController.open(ProfileSearchRoute) },
                                onOpenQuotesAndBookmarks = { navController.open(QuotesAndBookmarksRoute) },
                                onOpenStats = { navController.open(StatsRoute) },
                                onOpenReadingQueue = { navController.open(ReadingQueueRoute) },
                                onOpenReadingLog = { navController.open(ReadingLogRoute) },
                                settingsHasBadge = settingsHasBadge,
                            )
                        }
                    }
                }

                page<BookMetadataRoute> { entry ->
                    BookMetadataScreen(entry.toRoute<BookMetadataRoute>().bookId, onBack = { navController.popBackStack() })
                }

                page<BookInfoRoute> { entry ->
                    val info = entry.toRoute<BookInfoRoute>()
                    val id = info.bookId
                    BookInfoScreen(id, onBack = { navController.popBackStack() },
                        reviewRequested = info.reviewRequested,
                        editRequested = info.editRequested,
                        startReadingTab = info.readingTab,
                        initialPassId = info.passId,
                        onReadingLogDeleted = { deletion ->
                            deletedLogReading = deletion
                            if (!navController.popBackStack(ReadingLogRoute, inclusive = false)) {
                                navController.popBackStack()
                                navController.open(ReadingLogRoute)
                            }
                        },
                        onPassages = {
                            navController.open(QuotesAndBookmarksRoute)
                            navController.currentBackStackEntry?.savedStateHandle?.set("showPassages", id)
                        },
                        onOpenBook = { navController.open(ReaderRoute(id)) },
                        onOpenMarkdownNote = { path -> navController.open(ReaderRoute(id, notePath = path)) },
                        onEditReadingLog = { logId ->
                            if (info.passId == null || !navController.popBackStack(ReadingLogRoute, inclusive = false)) {
                                navController.open(ReadingLogRoute)
                            }
                            navController.currentBackStackEntry?.savedStateHandle?.set("readingLogEditId", logId)
                        })
                }

                page<ProfileRoute> {
                    LaunchedEffect(Unit) {
                        pagerState.scrollToPage(1)
                        navController.navigate(LibraryRoute) {
                            popUpTo(LibraryRoute) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                }

                page<ProfileSearchRoute> {
                    ProfileSearchScreen(
                        searchCorner = searchCorner,
                        onBack = { navController.popBackStack() },
                        onOpenQuote = { hit ->
                            if (hit.hasBookFile) {
                                navController.open(ReaderRoute(hit.bookId, quoteId = hit.quoteId))
                            } else {
                                navController.open(QuotesAndBookmarksRoute)
                                navController.currentBackStackEntry?.savedStateHandle?.set("showPassages", hit.bookId)
                            }
                        },
                        onOpenBookmark = { hit ->
                            if (hit.hasBookFile) {
                                navController.open(ReaderRoute(hit.bookId, bookmarkId = hit.bookmarkId))
                            } else {
                                navController.open(QuotesAndBookmarksRoute)
                                navController.currentBackStackEntry?.savedStateHandle?.set("showPassages", hit.bookId)
                            }
                        },
                        onOpenReadingQueue = {
                            navController.open(ReadingQueueRoute)
                        },
                        onOpenReadingLog = { hit ->
                            openReading(hit.entryId)
                        },
                    )
                }

                page<QuotesAndBookmarksRoute> { entry ->
                    com.example.frogreader.ui.profile.QuotesAndBookmarksScreen(
                        initialBookId = remember(entry) { entry.savedStateHandle.remove<String>("showPassages") },
                        onBack = { navController.popBackStack() },
                        onOpenQuoteOrBookmark = { bookId, quoteId, bookmarkId ->
                            navController.open(ReaderRoute(bookId, quoteId, bookmarkId))
                        },
                        onBookInfo = { navController.open(BookInfoRoute(it)) },
                    )
                }
                page<ReadingQueueRoute> { entry ->
                    val addReq by entry.savedStateHandle.getStateFlow("readingQueueAdd", false).collectAsStateWithLifecycle()
                    ReadingQueueScreen(onBack = { navController.popBackStack() },
                        onOpenBook = { navController.open(ReaderRoute(it)) },
                        addRequested = addReq,
                        onAddRequestConsumed = { entry.savedStateHandle["readingQueueAdd"] = false })
                }
                page<ReadingLogRoute> { entry ->
                    val captured by entry.savedStateHandle.getStateFlow<String?>("readingLogCoverUri", null).collectAsStateWithLifecycle()
                    val editId by entry.savedStateHandle.getStateFlow<String?>("readingLogEditId", null).collectAsStateWithLifecycle()
                    val addReq by entry.savedStateHandle.getStateFlow("readingLogAdd", false).collectAsStateWithLifecycle()
                    ReadingLogScreen(onBack = { navController.popBackStack() },
                        onOpenEntry = { openReading(it) },
                        onCaptureCover = { navController.open(ReadingLogCameraRoute) },
                        capturedCoverUri = captured?.let(Uri::parse),
                        onCapturedCoverConsumed = { entry.savedStateHandle["readingLogCoverUri"] = null },
                        editEntryId = editId,
                        onEditRequestConsumed = { entry.savedStateHandle["readingLogEditId"] = null },
                        addRequested = addReq,
                        onAddRequestConsumed = { entry.savedStateHandle["readingLogAdd"] = false },
                        deletedReading = deletedLogReading,
                        onDeletedReadingConsumed = { deletedLogReading = null })
                }
                page<ReadingLogInfoRoute> { entry ->
                    val id = entry.toRoute<ReadingLogInfoRoute>().entryId
                    BookInfoScreen("", onBack = { navController.popBackStack() }, readingLogId = id,
                        onEditReadingLog = { logId ->
                            if (!navController.popBackStack(ReadingLogRoute, inclusive = false)) navController.open(ReadingLogRoute)
                            navController.currentBackStackEntry?.savedStateHandle?.set("readingLogEditId", logId)
                        },
                        onReadingLogDeleted = { deletion ->
                            deletedLogReading = deletion
                            if (!navController.popBackStack(ReadingLogRoute, inclusive = false)) {
                                navController.popBackStack()
                                navController.open(ReadingLogRoute)
                            }
                        })
                }
                page<ReadingLogCameraRoute> {
                    ReadingLogCameraScreen(onBack = { navController.popBackStack() }, onCaptured = { uri ->
                        navController.previousBackStackEntry?.savedStateHandle?.set("readingLogCoverUri", uri.toString())
                        navController.popBackStack()
                    })
                }

                page<TrackerRoute> {
                    TrackerScreen(
                        onOpenSettings = { navController.open(SettingsRoute) },
                        onOpenStats = { navController.open(StatsRoute) },
                    )
                }

                page<ReaderRoute> { entry ->
                    val route = entry.toRoute<ReaderRoute>()
                    val openLibrary: () -> Unit = {
                        if (!navController.popBackStack<LibraryRoute>(inclusive = false)) {
                            navController.navigate(LibraryRoute) {
                                popUpTo(route) { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    }
                    // A reader used as the graph's start destination has no
                    // library entry underneath it. Back still means Library,
                    // not closing the activity.
                    BackHandler(enabled = navController.previousBackStackEntry == null) {
                        openLibrary()
                    }
                    val activeBusyUpdate = when (activeTransfer) {
                        is UpdateTransfer.Downloading -> activeTransfer.update
                        is UpdateTransfer.Verifying -> activeTransfer.update
                        else -> null
                    }
                    val busyKey = activeBusyUpdate?.let { "${it.versionCode}-transfer" }
                    val readerNoticeOffer = updateState?.readerNotice
                    val notice = when {
                        !inReader || !canShowUpdate || updates == null -> null
                        activeBusyUpdate != null && busyKey != dismissedReaderTransferKey -> {
                            val percent = if (activeBusyUpdate.size > 0L && activeTransfer is UpdateTransfer.Downloading) {
                                ((activeTransfer.bytes * 100L) / activeBusyUpdate.size).toInt().coerceIn(0, 100)
                            } else {
                                0
                            }
                            val downloadProgress = if (activeTransfer is UpdateTransfer.Downloading) {
                                if (activeBusyUpdate.size > 0L) {
                                    (activeTransfer.bytes.toFloat() / activeBusyUpdate.size.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                            } else {
                                null
                            }
                            val statusText = when (activeTransfer) {
                                is UpdateTransfer.Downloading -> stringResource(R.string.updates_banner_downloading, percent)
                                is UpdateTransfer.Verifying -> stringResource(R.string.updates_banner_verifying)
                                else -> null
                            }
                            ReaderUpdateNotice(
                                title = activeBusyUpdate.title.ifBlank { activeBusyUpdate.versionName },
                                ready = false,
                                onAction = openUpdates,
                                onDismiss = { dismissedReaderTransferKey = busyKey },
                                key = busyKey!!,
                                downloadProgress = downloadProgress,
                                isBusy = activeTransfer is UpdateTransfer.Verifying,
                                statusText = statusText,
                                actionLabel = stringResource(R.string.updates_view),
                                autoDismiss = false,
                            )
                        }
                        readerNoticeOffer != null -> {
                            val ready = (activeTransfer as? UpdateTransfer.Ready)?.update?.assetId ==
                                readerNoticeOffer.assetId
                            ReaderUpdateNotice(
                                title = readerNoticeOffer.title.ifBlank { readerNoticeOffer.versionName },
                                ready = ready,
                                onAction = openUpdates,
                                onDismiss = { updates.dismissReaderNotice(readerNoticeOffer) },
                                key = readerNoticeOffer.versionCode to ready,
                                autoDismiss = true,
                            )
                        }
                        else -> null
                    }
                    // The reader keeps its own type and motion.
                    MaterialExpressiveTheme(typography = MaterialTypography.sided(), motionScheme = MotionScheme.expressive()) {
                        ReaderScreen(
                            bookId = route.bookId,
                            initialQuoteId = route.quoteId,
                            initialBookmarkId = route.bookmarkId,
                            initialNotePath = route.notePath,
                            initialMarkdownFragment = route.markdownFragment,
                            initialReturnCanvasTarget = route.returnCanvasTarget,
                            onOpenLinkedBook = { id, fragment ->
                                navController.navigate(ReaderRoute(id, markdownFragment = fragment))
                            },
                            onBack = {
                                if (!navController.popBackStack()) openLibrary()
                            },
                            onExitToLibrary = openLibrary,
                            contentMotion = closingMotion,
                            updateNotice = notice,
                        )
                    }
                }


                page<SettingsRoute> {
                    val transfer = updateState?.transfer ?: UpdateTransfer.Idle
                    val updateSubtitle = if (updates != null && updateState != null) {
                        when (transfer) {
                            is UpdateTransfer.Downloading -> {
                                val percent = if (transfer.update.size > 0L) {
                                    ((transfer.bytes * 100L) / transfer.update.size).toInt().coerceIn(0, 100)
                                } else {
                                    0
                                }
                                stringResource(R.string.updates_banner_downloading, percent)
                            }
                            is UpdateTransfer.Verifying -> stringResource(R.string.updates_verifying)
                            is UpdateTransfer.Installing -> stringResource(R.string.updates_installing)
                            is UpdateTransfer.Ready -> transfer.update.title.ifBlank {
                                stringResource(R.string.updates_ready)
                            }
                            is UpdateTransfer.Failed -> stringResource(R.string.updates_banner_failed)
                            UpdateTransfer.Idle -> when {
                                updateState.offer != null -> updateState.offer.title.ifBlank {
                                    stringResource(R.string.updates_available)
                                }
                                updateState.check == UpdateCheckStatus.CHECKING -> stringResource(R.string.updates_checking)
                                updateState.check == UpdateCheckStatus.UP_TO_DATE -> stringResource(R.string.updates_current)
                                else -> null
                            }
                        }
                    } else {
                        null
                    }
                    val updateBadgeLabel = if (updates != null && updateState != null) {
                        when (transfer) {
                            is UpdateTransfer.Downloading -> {
                                val percent = if (transfer.update.size > 0L) {
                                    ((transfer.bytes * 100L) / transfer.update.size).toInt().coerceIn(0, 100)
                                } else {
                                    0
                                }
                                stringResource(R.string.updates_settings_badge_downloading, percent)
                            }
                            is UpdateTransfer.Ready, is UpdateTransfer.Installing ->
                                stringResource(R.string.updates_settings_badge_ready)
                            else -> if (updateState.offer != null) {
                                stringResource(R.string.updates_settings_badge_available)
                            } else {
                                null
                            }
                        }
                    } else {
                        null
                    }
                    SettingsScreen(
                        onBack = { navController.popBackStack() },
                        onOpenUpdates = updates?.let { openUpdates },
                        updateSubtitle = updateSubtitle,
                        updateBadgeLabel = updateBadgeLabel,
                        updateBanner = settingsUpdateBanner,
                        onDismissUpdateBanner = { settingsMinimizedAssetId = null },
                        onOpenReading = { navController.open(BookInfoRoute(it, readingTab = true)) },
                        onOpenPassages = {
                            navController.open(QuotesAndBookmarksRoute)
                            navController.currentBackStackEntry?.savedStateHandle?.set("showPassages", it)
                        },
                    )
                }

                if (updates != null) page<UpdatesRoute> {
                    val state by updates.state.collectAsStateWithLifecycle()
                    UpdateSettingsPage(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onCheck = { updates.check() },
                        onAutoCheck = updates::setAutoCheck,
                        onDownload = updates::download,
                        onCancel = updates::cancelDownload,
                        onInstall = onInstallUpdate,
                        onMinimize = {
                            val returningToSettings = navController.previousBackStackEntry
                                ?.destination
                                ?.hasRoute<SettingsRoute>() == true
                            val activeUpdate = when (val t = state.transfer) {
                                is UpdateTransfer.Downloading -> t.update
                                is UpdateTransfer.Verifying -> t.update
                                is UpdateTransfer.Installing -> t.update
                                else -> null
                            }
                            if (returningToSettings && activeUpdate != null) {
                                settingsMinimizedAssetId = activeUpdate.assetId
                            }
                            navController.popBackStack()
                        },
                        debugControls = updates.debugControls,
                    )
                }

                page<StatsRoute> {
                    StatsScreen(
                        onBack = { navController.popBackStack() },
                        onOpenBookReading = { bookId, readingId ->
                            navController.navigate(
                                BookInfoRoute(
                                    bookId = bookId,
                                    readingTab = true,
                                    passId = readingId,
                                ),
                            )
                        },
                    )
                }
            }

            // Above every screen: a book opened from another app can arrive while the reader is open.
            DockPage(stringResource(R.string.preview_add), offered, onBack = { libraryViewModel?.answerOffer(false) }) { staged ->
                ImportPreviewScreen(
                    staged = staged,
                    onCancel = { libraryViewModel?.answerOffer(false) },
                    onAdd = { libraryViewModel?.answerOffer(true) },
                )
            }
            DockPage(stringResource(R.string.fab_scan_folder_short), scanningFolder, onBack = { scanningFolder = null }) { folder ->
                ScanFolderScreen(
                    treeUri = folder,
                    onDismiss = { scanningFolder = null },
                    onPickAnotherFolder = { folderPicker.launch(storageRootUri()) },
                    onFinished = { added, failed ->
                        if (added > 0 || failed > 0) onTabSelected(NavTab.LIBRARY)
                        libraryViewModel?.reportBatchImport(added, failed)
                    },
                )
            }
        } }

        // Hosted here rather than inside the library screen: a book
        // opened from another app can arrive while the reader is on
        // screen, and a question rendered by a screen that is not
        // composed is a question nobody ever gets asked.
        libraryViewModel?.let { vm ->
            conflict?.let { pending ->
                BookFileSheet(
                    conflict = pending,
                    onChoice = { choice, applyToRest ->
                        vm.answerConflict(choice, applyToRest)
                    },
                )
            }
        }
    }

    /** Widget taps and "open with Frog Reader" from file managers. */
    @Composable
    private fun HandleIncomingIntents(
        navController: NavHostController,
        onImportFromIntent: (Uri) -> Unit,
        hasSyntheticReaderStart: Boolean,
        updates: GitHubUpdates?,
    ) {
        // A single long-lived coroutine handles intents sequentially, so an
        // in-flight import is never cancelled by consuming the intent.
        LaunchedEffect(Unit) {
            pendingIntents.collect { incoming ->
                if (incoming == null) return@collect
                pendingIntents.value = null
                val app = application as FrogReaderApp

                val openUpdates = updates != null && incoming.getBooleanExtra(EXTRA_OPEN_UPDATES, false)
                val targetBookId = if (incoming.action == ContinueReadingWidget.ACTION_OPEN_BOOK) {
                    withContext(Dispatchers.IO) {
                        app.bookRepository.awaitLoaded()
                        processIntentForNavigation(incoming, app.bookRepository)
                    }
                } else {
                    null
                }
                when {
                    openUpdates -> {
                        updates.openUpdateSettings()
                        if (navController.currentBackStackEntry?.destination?.hasRoute<UpdatesRoute>() != true) {
                            navController.navigate(UpdatesRoute) {
                                launchSingleTop = true
                            }
                        }
                    }

                    targetBookId != null -> {
                        // LAST_BOOK creates a synthetic reader start entry. A
                        // cold-start widget intent is more specific, so replace
                        // that entry instead of stacking a second reader behind
                        // the requested book.
                        val replaceStartupReader =
                            hasSyntheticReaderStart &&
                                navController.previousBackStackEntry == null &&
                                (navController.currentBackStackEntry == null ||
                                    navController.currentBackStackEntry
                                        ?.destination
                                        ?.hasRoute<ReaderRoute>() == true)
                        navController.navigate(ReaderRoute(targetBookId)) {
                            if (replaceStartupReader) {
                                popUpTo(navController.graph.startDestinationId) {
                                    inclusive = true
                                }
                            }
                            launchSingleTop = true
                        }
                    }

                    incoming.action == Intent.ACTION_VIEW && incoming.data != null -> {
                        // The same path as a file picked inside the app: the
                        // book is shown before it is kept, and adding it puts it
                        // on the shelf rather than opening it. Failures reach
                        // the library's snackbar like every other import.
                        onImportFromIntent(incoming.data!!)
                    }
                }

                incoming.removeExtra(EXTRA_OPEN_UPDATES)
                this@MainActivity.intent?.removeExtra(EXTRA_OPEN_UPDATES)
                incoming.action = null
                this@MainActivity.intent?.action = null
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_BOOK_ID = "open_book_id"
        const val EXTRA_OPEN_UPDATES = "open_updates"
        private const val PendingIntentStateKey = "pending_external_intent"
        private const val WelcomeLaunchStateKey = "debug_welcome_launch"

        internal fun shouldReplayWelcomeOnLauncherIntent(
            incoming: Intent,
            isDebuggable: Boolean,
        ): Boolean = false

        fun processIntentForNavigation(
            incoming: Intent,
            bookRepository: BookRepository,
        ): String? {
            if (incoming.action != ContinueReadingWidget.ACTION_OPEN_BOOK) {
                return null
            }
            val widgetBookId = incoming.getStringExtra(EXTRA_OPEN_BOOK_ID)
            if (widgetBookId.isNullOrBlank()) {
                return null
            }
            val book = bookRepository.bookById(widgetBookId)
            if (book == null) {
                return null
            }
            return widgetBookId
        }
    }
}

/** How long the splash takes to lift away, and how far it grows doing it. */
/** Remembers when the library last moved under a finger. */
private class LastScroll : NestedScrollConnection {
    var at = 0L
        private set

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        at = SystemClock.uptimeMillis()
        return Offset.Zero
    }
}

private const val QuietMillis = 700L

private const val SplashExitMillis = 260L

private const val SplashExitScale = 1.08f
