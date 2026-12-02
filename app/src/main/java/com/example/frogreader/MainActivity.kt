package com.example.frogreader

import com.example.frogreader.ui.theme.floatingSurface
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.KeyEvent
import android.view.animation.PathInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.constrainHeight
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.components.rememberPagerPillInteraction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.graphics.drawable.toDrawable
import androidx.activity.compose.LocalActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.frogreader.data.AppLockDelay
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.LightThemeDefault
import com.example.frogreader.data.model.ReaderChromeStyle
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.SettingsRepository
import com.example.frogreader.data.StartupDestination
import com.example.frogreader.data.effectiveTheme
import com.example.frogreader.data.parser.BookParsers
import com.example.frogreader.data.model.GitHubUpdate
import com.example.frogreader.ui.reader.ReaderUpdateNotice
import com.example.frogreader.data.update.GitHubUpdates
import com.example.frogreader.data.update.UpdateCheckStatus
import com.example.frogreader.data.update.UpdateTransfer
import com.example.frogreader.ui.onboarding.WelcomeScreen
import com.example.frogreader.ui.library.DuplicateBookDialog
import com.example.frogreader.ui.library.ImportPreviewScreen
import com.example.frogreader.ui.library.BookMetadataScreen
import com.example.frogreader.ui.nav.BookMetadataRoute
import com.example.frogreader.ui.nav.BookInfoRoute
import com.example.frogreader.ui.library.BookInfoScreen
import com.example.frogreader.ui.library.LibraryScreen
import com.example.frogreader.ui.library.ScanFolderScreen
import com.example.frogreader.ui.library.LibraryViewModel
import com.example.frogreader.ui.library.buildEntries
import com.example.frogreader.ui.library.prepareLibraryCovers
import com.example.frogreader.ui.library.welcomeCoverBooks
import com.example.frogreader.ui.lock.LockScreen
import com.example.frogreader.ui.lock.LockViewModel
import com.example.frogreader.ui.nav.LibraryRoute
import com.example.frogreader.ui.nav.NavTab
import com.example.frogreader.ui.nav.TabSwitchController
import com.example.frogreader.ui.nav.ReaderRoute
import com.example.frogreader.ui.nav.SettingsRoute
import com.example.frogreader.ui.nav.UpdatesRoute
import com.example.frogreader.ui.nav.ProfileRoute
import com.example.frogreader.ui.nav.ProfileSearchRoute
import com.example.frogreader.ui.nav.QuotesAndBookmarksRoute
import com.example.frogreader.ui.nav.FrogAddFab
import com.example.frogreader.ui.nav.FrogDockContentPadding
import com.example.frogreader.ui.nav.FrogDockMinHeight
import com.example.frogreader.ui.nav.ReadingQueueFabState
import com.example.frogreader.ui.profile.ReadingQueueScreen
import com.example.frogreader.ui.nav.ReadingQueueRoute
import com.example.frogreader.ui.nav.ReadingLogRoute
import com.example.frogreader.ui.nav.ReadingLogInfoRoute
import com.example.frogreader.ui.nav.ReadingLogCameraRoute
import com.example.frogreader.ui.profile.ReadingLogScreen
import com.example.frogreader.ui.profile.readingLogPageEnter
import com.example.frogreader.ui.profile.readingLogPageExit
import com.example.frogreader.ui.profile.ReadingLogPageEnterMillis
import com.example.frogreader.ui.profile.ReadingLogPageExitMillis
import com.example.frogreader.ui.profile.ReadingLogCameraScreen
import com.example.frogreader.ui.nav.StatsRoute
import com.example.frogreader.ui.nav.TrackerRoute
import com.example.frogreader.ui.reader.ReaderScreen
import com.example.frogreader.ui.settings.LibraryUpdateBanner
import com.example.frogreader.ui.settings.SettingsScreen
import com.example.frogreader.ui.settings.UpdateSettingsPage
import com.example.frogreader.ui.settings.rememberInstallUpdate
import com.example.frogreader.ui.profile.ProfileScreen
import com.example.frogreader.ui.profile.ProfileSearchScreen
import com.example.frogreader.ui.profile.ProfileSectionScreen
import com.example.frogreader.ui.stats.StatsScreen
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.ui.theme.colorSchemeFor
import com.example.frogreader.ui.theme.isDark
import com.example.frogreader.ui.tracker.TrackerScreen
import com.example.frogreader.widget.ContinueReadingWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.ui.unit.Dp
import kotlin.math.abs
import kotlin.math.roundToInt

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
        val bootScheme = if (
            bootDynamicColor &&
            bootTheme != AppTheme.SEPIA &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        ) {
            if (bootTheme.isDark()) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
        } else {
            colorSchemeFor(bootTheme)
        }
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
                CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface),
                    ) {
                        when {
                            // Still waiting on DataStore. The splash is holding
                            // the screen, so this is never actually seen.
                            settings == null || welcomeRequired == null -> Unit

                            settings.appLock && !lockViewModel.unlocked ->
                                LockScreen(onUnlocked = { lockViewModel.unlocked = true })

                            else -> {
                                val showingWelcome = welcomeRequired == true
                                if (effectiveStartupResolved && (!showingWelcome || preparingNavigation)) {
                                    Box(
                                        if (showingWelcome) Modifier.clearAndSetSemantics { }
                                        else Modifier,
                                    ) {
                                        AppNavigation(
                                            navController = navController,
                                            startupReaderBookId = startupReaderBookId,
                                            theme = theme,
                                            active = !showingWelcome,
                                            onNavigationLaidOut = { navigationLaidOut.complete(Unit) },
                                            updates = updates,
                                            onInstallUpdate = installUpdate,
                                        )
                                    }
                                }
                                AnimatedVisibility(
                                    visible = showingWelcome,
                                    enter = EnterTransition.None,
                                    exit = fadeOut(tween(220, easing = FastOutSlowInEasing)) +
                                        scaleOut(
                                            tween(220, easing = FastOutSlowInEasing),
                                            targetScale = 1.03f,
                                            transformOrigin = TransformOrigin.Center,
                                        ),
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
                                if (showingWelcome) {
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
        val onTopLevel = destination?.isTopLevel() ?: startsInLibrary
        val onReadingQueue = destination?.hasRoute<ReadingQueueRoute>() == true
        val onReadingLog = destination?.hasRoute<ReadingLogRoute>() == true
        var readingQueueFab by remember { mutableStateOf<Pair<String, ReadingQueueFabState>?>(null) }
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
        val inReader = destination?.hasRoute<ReaderRoute>() == true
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
        var libraryDockVisible by remember { mutableStateOf(true) }
        var libraryTabSwipeEnabled by remember { mutableStateOf(true) }

        BackHandler(fabMenuExpanded) { fabMenuExpanded = false }
        // Back gesture on Profile tab returns to Library tab:
        BackHandler(enabled = onTopLevel && !fabMenuExpanded && backReturnsToLibrary) {
            tabSwitch.select(0)
        }

        // Import is available on both tabs, but not over a reader or detail page.
        LaunchedEffect(onTopLevel) {
            if (!onTopLevel) fabMenuExpanded = false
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

        FrogMainScaffold(
            readingQueueActive = onReadingQueue || onReadingLog,
            readingEntryFlowActive = onReadingQueue || onReadingLog ||
                destination?.hasRoute<ReadingLogInfoRoute>() == true || destination?.hasRoute<ReadingLogCameraRoute>() == true,
            readingQueueFab = readingQueueFab?.takeIf { it.first == backStackEntry?.id }?.second,
            navigationVisible = onTopLevel,
            dockVisible = !onLibrary || libraryDockVisible,
            selectedTab = selectedTab,
            onTabSelected = onTabSelected,
            tabProgress = tabProgress,
            importVisible = onTopLevel,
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
        ) { innerPadding ->
            // NOT padded by innerPadding: a screen that resizes the
            // moment the route changes re-measures itself in the middle
            // of its own transition. The screens that need clearance
            // take it as content padding instead, so their scrolling
            // content clears the bar while their background does not.
            NavHost(
                navController = navController,
                startDestination = startupReaderBookId?.let { ReaderRoute(it) } ?: LibraryRoute,
                modifier = Modifier.fillMaxSize().onGloballyPositioned {
                    navigationHasLayout = it.size.width > 0 && it.size.height > 0
                },
                enterTransition = {
                    when {
                        !active -> EnterTransition.None
                        switchingTabs -> tabEnter()
                        initialState.destination.hasRoute<ReaderRoute>() &&
                            targetState.destination.hasRoute<LibraryRoute>() -> readerReturnEnter()
                        else -> pushEnter()
                    }
                },
                exitTransition = {
                    when {
                        switchingTabs -> tabExit()
                        targetState.destination.hasRoute<ReadingLogInfoRoute>() ->
                            fadeOut(tween(ReadingLogPageEnterMillis, easing = FastOutSlowInEasing))
                        else -> fadeOut(NavFade)
                    }
                },
                popEnterTransition = { appPopEnter() },
                popExitTransition = { appPopExit() },
                // Navigation 2.10 resolves gesture transitions independently
                // of ordinary pop transitions. Share the policy so a gesture
                // can seek/cancel the same motion as the Back button.
                predictivePopEnterTransition = { _ -> appPopEnter() },
                predictivePopExitTransition = { _ -> appPopExit() },
            ) {
                composable<LibraryRoute> {
                    // Keep beyondViewportPageCount = 0 until the user actually drags or
                    // switches tabs so background ProfileScreen composition never drops
                    // a frame while scrolling Library. Once visited/dragged, keep both
                    // tabs mounted so subsequent switches stay instant.
                    var keepOffscreenTab by rememberSaveable { mutableStateOf(false) }
                    val needOffscreenTab by remember(pagerState) {
                        derivedStateOf {
                            keepOffscreenTab || pagerState.currentPage != 0 || pagerState.isScrollInProgress
                        }
                    }
                    LaunchedEffect(needOffscreenTab) {
                        if (needOffscreenTab) keepOffscreenTab = true
                    }
                    val activeLibraryViewModel = libraryViewModel
                        ?: viewModel(viewModelStoreOwner = this@MainActivity, factory = LibraryViewModel.Factory)
                    HorizontalPager(
                        state = pagerState,
                        beyondViewportPageCount = if (needOffscreenTab) 1 else 0,
                        userScrollEnabled = onTopLevel && !fabMenuExpanded && (!onLibrary || libraryTabSwipeEnabled),
                        modifier = Modifier.fillMaxSize(),
                        key = { page -> if (page == 0) "library" else "profile" },
                    ) { page ->
                        when (page) {
                            0 -> LibraryScreen(
                                onDockVisible = { libraryDockVisible = it },
                                onTabSwipeEnabled = { libraryTabSwipeEnabled = it },
                                dockScrollEnabled = onTopLevel && onLibrary && !fabMenuExpanded,
                                viewModel = activeLibraryViewModel,
                                contentPadding = innerPadding,
                                onOpenBook = { book ->
                                    navController.navigate(ReaderRoute(book.id))
                                },
                                onOpenSettings = { navController.navigate(SettingsRoute) },
                                onEditBook = { navController.navigate(BookInfoRoute(it.id, editRequested = true)) },
                                onBookInfo = { navController.navigate(BookInfoRoute(it.id)) },
                                settingsHasBadge = settingsHasBadge,
                                updateBanner = libraryUpdateBanner,
                            )
                            1 -> ProfileScreen(
                                contentPadding = innerPadding,
                                isActive = active && onTopLevel && !onLibrary,
                                onOpenSettings = { navController.navigate(SettingsRoute) },
                                onOpenSearch = { navController.navigate(ProfileSearchRoute) { launchSingleTop = true } },
                                onOpenQuotesAndBookmarks = { navController.navigate(QuotesAndBookmarksRoute) { launchSingleTop = true } },
                                onOpenStats = { navController.navigate(StatsRoute) { launchSingleTop = true } },
                                onOpenReadingQueue = { navController.navigate(ReadingQueueRoute) { launchSingleTop = true } },
                                onOpenReadingLog = { navController.navigate(ReadingLogRoute) { launchSingleTop = true } },
                                settingsHasBadge = settingsHasBadge,
                            )
                        }
                    }
                }

                composable<BookMetadataRoute>(
                    enterTransition = {
                        if (initialState.destination.hasRoute<BookInfoRoute>()) {
                            slideInHorizontally(NavSlide) { it } + fadeIn(NavFade)
                        } else {
                            pushEnter()
                        }
                    },
                    // Back is resolved by the shared NavHost policy rather
                    // than implicitly inheriting this forward transition.
                    popEnterTransition = null,
                ) { entry ->
                    BookMetadataScreen(entry.toRoute<BookMetadataRoute>().bookId, onBack = { navController.popBackStack() })
                }

                composable<BookInfoRoute>(
                    exitTransition = {
                        when {
                            targetState.destination.hasRoute<BookMetadataRoute>() ->
                                slideOutHorizontally(NavSlide) { -it } + fadeOut(NavFade)
                            targetState.destination.hasRoute<ReadingLogInfoRoute>() ->
                                fadeOut(tween(ReadingLogPageEnterMillis, easing = FastOutSlowInEasing))
                            else -> fadeOut(NavFade)
                        }
                    },
                    popExitTransition = null,
                ) { entry ->
                    val info = entry.toRoute<BookInfoRoute>()
                    val id = info.bookId
                    BookInfoScreen(id, onBack = { navController.popBackStack() },
                        reviewRequested = info.reviewRequested,
                        editRequested = info.editRequested,
                        onOpenBook = { navController.navigate(ReaderRoute(id)) },
                        onEditReadingLog = { logId ->
                            navController.navigate(ReadingLogRoute) { launchSingleTop = true }
                            navController.currentBackStackEntry?.savedStateHandle?.set("readingLogEditId", logId)
                        },
                        onOpenReadingLog = { navController.navigate(ReadingLogInfoRoute(it)) })
                }

                composable<ProfileRoute> {
                    LaunchedEffect(Unit) {
                        pagerState.scrollToPage(1)
                        navController.navigate(LibraryRoute) {
                            popUpTo(LibraryRoute) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                }

                composable<ProfileSearchRoute> {
                    ProfileSearchScreen(
                        onBack = { navController.popBackStack() },
                        onOpenQuote = { hit ->
                            if (hit.hasBookFile) {
                                navController.navigate(ReaderRoute(hit.bookId, quoteId = hit.quoteId))
                            } else {
                                navController.navigate(BookInfoRoute(hit.bookId))
                            }
                        },
                        onOpenBookmark = { hit ->
                            if (hit.hasBookFile) {
                                navController.navigate(ReaderRoute(hit.bookId, bookmarkId = hit.bookmarkId))
                            } else {
                                navController.navigate(BookInfoRoute(hit.bookId))
                            }
                        },
                        onOpenReadingQueue = {
                            navController.navigate(ReadingQueueRoute) { launchSingleTop = true }
                        },
                        onOpenReadingLog = { hit ->
                            navController.navigate(ReadingLogInfoRoute(hit.entryId))
                        },
                    )
                }

                composable<QuotesAndBookmarksRoute> {
                    com.example.frogreader.ui.profile.QuotesAndBookmarksScreen(
                        onBack = { navController.popBackStack() },
                        onOpenQuoteOrBookmark = { bookId, quoteId, bookmarkId ->
                            navController.navigate(ReaderRoute(bookId, quoteId, bookmarkId))
                        },
                        onBookInfo = { navController.navigate(BookInfoRoute(it)) },
                    )
                }
                composable<ReadingQueueRoute> { entry ->
                    ReadingQueueScreen(onBack = { navController.popBackStack() },
                        onOpenBook = { navController.navigate(ReaderRoute(it)) },
                        onFabStateChange = { state ->
                            if (state != null) readingQueueFab = entry.id to state
                            else if (readingQueueFab?.first == entry.id) readingQueueFab = null
                        })
                }
                composable<ReadingLogRoute> { entry ->
                    val captured by entry.savedStateHandle.getStateFlow<String?>("readingLogCoverUri", null).collectAsStateWithLifecycle()
                    val editId by entry.savedStateHandle.getStateFlow<String?>("readingLogEditId", null).collectAsStateWithLifecycle()
                    ReadingLogScreen(onBack = { navController.popBackStack() },
                        onOpenEntry = { navController.navigate(ReadingLogInfoRoute(it)) },
                        onFabStateChange = { state ->
                            if (state != null) readingQueueFab = entry.id to state
                            else if (readingQueueFab?.first == entry.id) readingQueueFab = null
                        },
                        onCaptureCover = { navController.navigate(ReadingLogCameraRoute) },
                        capturedCoverUri = captured?.let(Uri::parse),
                        onCapturedCoverConsumed = { entry.savedStateHandle["readingLogCoverUri"] = null },
                        editEntryId = editId,
                        onEditRequestConsumed = { entry.savedStateHandle["readingLogEditId"] = null },
                        deletedReading = deletedLogReading,
                        onDeletedReadingConsumed = { deletedLogReading = null })
                }
                composable<ReadingLogInfoRoute>(
                    enterTransition = { readingLogPageEnter() },
                    exitTransition = { fadeOut(tween(ReadingLogPageEnterMillis, easing = FastOutSlowInEasing)) },
                    popEnterTransition = { fadeIn(tween(ReadingLogPageExitMillis, easing = FastOutSlowInEasing)) },
                    popExitTransition = { readingLogPageExit() },
                ) { entry ->
                    val id = entry.toRoute<ReadingLogInfoRoute>().entryId
                    BookInfoScreen("", onBack = { navController.popBackStack() }, readingLogId = id,
                        onEditReadingLog = { logId ->
                            if (!navController.popBackStack(ReadingLogRoute, inclusive = false)) navController.navigate(ReadingLogRoute)
                            navController.currentBackStackEntry?.savedStateHandle?.set("readingLogEditId", logId)
                        },
                        onOpenReadingLog = { navController.navigate(ReadingLogInfoRoute(it)) },
                        onReadingLogDeleted = { deletion ->
                            deletedLogReading = deletion
                            if (!navController.popBackStack(ReadingLogRoute, inclusive = false)) {
                                navController.popBackStack()
                                navController.navigate(ReadingLogRoute) { launchSingleTop = true }
                            }
                        })
                }
                composable<ReadingLogCameraRoute> {
                    ReadingLogCameraScreen(onBack = { navController.popBackStack() }, onCaptured = { uri ->
                        navController.previousBackStackEntry?.savedStateHandle?.set("readingLogCoverUri", uri.toString())
                        navController.popBackStack()
                    })
                }

                composable<TrackerRoute> {
                    TrackerScreen(
                        onOpenSettings = { navController.navigate(SettingsRoute) },
                        onOpenStats = { navController.navigate(StatsRoute) },
                    )
                }

                composable<ReaderRoute>(
                    exitTransition = {
                        if (targetState.destination.hasRoute<LibraryRoute>()) {
                            readerCloseExit()
                        } else {
                            fadeOut(NavFade)
                        }
                    },
                    popExitTransition = null,
                ) { entry ->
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
                    ReaderScreen(
                        bookId = route.bookId,
                        initialQuoteId = route.quoteId,
                        initialBookmarkId = route.bookmarkId,
                        onBack = {
                            if (!navController.popBackStack()) openLibrary()
                        },
                        onExitToLibrary = openLibrary,
                        contentMotion = Modifier.animateEnterExit(
                            enter = EnterTransition.None,
                            exit = scaleOut(
                                ReaderCloseMotion,
                                targetScale = 0.86f,
                                transformOrigin = TransformOrigin.Center,
                            ),
                        ),
                        updateNotice = notice,
                    )
                }


                composable<SettingsRoute> {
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
                    )
                }

                if (updates != null) composable<UpdatesRoute> {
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

                composable<StatsRoute> {
                    StatsScreen(onBack = { navController.popBackStack() })
                }
            }

        }

        // Hosted here rather than inside the library screen: a book
        // opened from another app can arrive while the reader is on
        // screen, and a question rendered by a screen that is not
        // composed is a question nobody ever gets asked.
        libraryViewModel?.let { vm ->
            conflict?.let { pending ->
                DuplicateBookDialog(
                    conflict = pending,
                    onChoice = { choice, applyToRest ->
                        vm.answerConflict(choice, applyToRest)
                    },
                )
            }

            offered?.let { staged ->
                ImportPreviewScreen(
                    staged = staged,
                    onCancel = { vm.answerOffer(false) },
                    onAdd = { vm.answerOffer(true) },
                )
            }
        }

        scanningFolder?.let { folder ->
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
private const val SplashExitMillis = 260L
private const val SplashExitScale = 1.08f

/**
 * Flag to control the visibility of the bottom navigation bar (Library & Profile tabs).
 */
private const val ShowBottomBar = true
private val ImportButtonGap = 12.dp
private val DockSidePadding = 16.dp
private const val DockSelectedWidth = 0.66f

// ------------------------------------------------------------------ chrome

/** Shared chrome: the import button sits beside navigation, not over books. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FrogMainScaffold(
    navigationVisible: Boolean,
    dockVisible: Boolean = true,
    selectedTab: NavTab,
    onTabSelected: (NavTab) -> Unit,
    tabProgress: () -> Float = { if (selectedTab == NavTab.PROFILE) 1f else 0f },
    importVisible: Boolean,
    importing: Boolean,
    importExpanded: Boolean,
    onImportExpandedChange: (Boolean) -> Unit,
    onAddBook: () -> Unit,
    onScanFolder: () -> Unit,
    onNewShelf: () -> Unit,
    readingQueueActive: Boolean = false,
    readingEntryFlowActive: Boolean = readingQueueActive,
    readingQueueFab: ReadingQueueFabState? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val density = LocalDensity.current
    val labelLineHeight = MaterialTheme.typography.labelLarge.lineHeight
    // Estimate the initial dock height from the current font scale so the first
    // Scaffold pass already matches the measured bar height without triggering a
    // second full-screen layout pass on cold start.
    val estimatedDockHeight = remember(density, labelLineHeight) {
        val textLineDp = with(density) { labelLineHeight.toDp() }
        val itemHeight = maxOf(48.dp, textLineDp + 8.dp)
        maxOf(FrogDockMinHeight, itemHeight + FrogDockContentPadding * 2)
    }
    var dockHeight by remember(estimatedDockHeight) { mutableStateOf(estimatedDockHeight) }
    val fabSize = dockHeight
    val controlsVisible = (navigationVisible && dockVisible) || importExpanded
    val fabContainerVisible = controlsVisible || readingEntryFlowActive
    val hidden = animateFloatAsState(
        targetValue = if (controlsVisible) 0f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "bottomDockHidden",
    )
    val fabHidden = animateFloatAsState(
        targetValue = if (fabContainerVisible) 0f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "sharedFabHidden",
    )
    val fabMounted by remember { derivedStateOf { fabHidden.value < 0.999f } }
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                // Keep content clearance constant throughout the slide. Menu
                // expansion and hiding must never reflow the book grid.
                if (ShowBottomBar) {
                    Spacer(Modifier.fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility
                            .only(WindowInsetsSides.Bottom))
                        .height(dockHeight + 16.dp))
                }
            },
            content = content,
        )
        FabMenuScrim(importExpanded, { onImportExpandedChange(false) }, Modifier.fillMaxSize())
        // The dock keeps its own slide. The FAB follows the same motion on main
        // screens, but stays anchored when it becomes the Reading Queue action.
        Box(
            Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .graphicsLayer { translationY = size.height * hidden.value }
                .then(if (controlsVisible) Modifier else Modifier.clearAndSetSemantics {}),
            contentAlignment = Alignment.BottomCenter,
        ) {
            if (ShowBottomBar) {
                FrogNavigationBar(
                    visible = controlsVisible && !importExpanded,
                    selectedTab = selectedTab,
                    onTabSelected = onTabSelected,
                    tabProgress = tabProgress,
                    importButtonSize = fabSize,
                    onDockHeightChanged = { measured ->
                        val measuredPx = with(density) { measured.roundToPx() }
                        val currentPx = with(density) { dockHeight.roundToPx() }
                        // Ignore 1px sub-dp rounding jitter across non-integer densities
                        // so cold start does not trigger a redundant Scaffold relayout pass.
                        if (abs(measuredPx - currentPx) > 1) {
                            dockHeight = measured
                        }
                    },
                )
            }
        }
        if (fabContainerVisible || fabMounted) {
            Box(
                modifier = Modifier.align(Alignment.BottomCenter)
                    .graphicsLayer { translationY = size.height * fabHidden.value }
                    .then(if (fabContainerVisible) Modifier else Modifier.clearAndSetSemantics {})
                    .windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility
                        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .padding(horizontal = DockSidePadding, vertical = 8.dp)
                    .fillMaxWidth(),
                contentAlignment = Alignment.BottomEnd,
            ) {
                ImportFabMenu(
                    buttonSize = fabSize,
                    // While sliding off-screen via fabHidden, keep FrogAddFab's own
                    // opacity/scale steady to avoid double hide animations; fade/scale
                    // in place only when the container stays anchored.
                    visible = when {
                        readingQueueActive -> readingQueueFab?.visible == true
                        !fabContainerVisible -> true
                        else -> importVisible && !readingEntryFlowActive
                    },
                    interactive = fabContainerVisible,
                    readingQueueActive = readingQueueActive,
                    keepExpanded = readingEntryFlowActive,
                    readingQueueFab = readingQueueFab,
                    importing = importing && !readingQueueActive,
                    expanded = importExpanded && !readingQueueActive,
                    onExpandedChange = onImportExpandedChange,
                    onAddBook = onAddBook,
                    onScanFolder = onScanFolder,
                    onNewShelf = onNewShelf,
                )
            }
        }
    }
}

/** The floating two-tab capsule; its parent owns dock movement and content clearance. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FrogNavigationBar(
    visible: Boolean,
    selectedTab: NavTab,
    onTabSelected: (NavTab) -> Unit,
    tabProgress: () -> Float,
    importButtonSize: Dp,
    onDockHeightChanged: (Dp) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = LocalFrogColors.current.dock
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pillInteraction = rememberPagerPillInteraction(
        selectedIndex = if (selectedTab == NavTab.PROFILE) 1 else 0,
        selectedWidthFraction = DockSelectedWidth,
        pagerProgress = tabProgress,
        enabled = visible,
        onSelect = { onTabSelected(if (it == 1) NavTab.PROFILE else NavTab.LIBRARY) },
    )
    val progress = pillInteraction.progress
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(
                scheme.surface.copy(alpha = 0f),
                scheme.surface.copy(alpha = 0.92f),
                scheme.surface,
            )))
            // Keep the dock anchored while the system bar returns from the reader.
            .windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility
                .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(horizontal = DockSidePadding, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .onSizeChanged { onDockHeightChanged(with(density) { it.height.toDp() }) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.weight(1f),
                shape = CircleShape,
                color = colors.container,
                shadowElevation = 3.dp,
            ) {
                Layout(
                    modifier = Modifier.padding(FrogDockContentPadding)
                        .then(pillInteraction.modifier)
                        .selectableGroup()
                        .drawBehind {
                            val pillWidth = (size.width * DockSelectedWidth).roundToInt().toFloat()
                            val offset = if (isRtl) 1f - progress() else progress()
                            drawRoundRect(
                                color = colors.selection,
                                topLeft = Offset((size.width - pillWidth) * offset, 0f),
                                size = Size(pillWidth, size.height),
                                cornerRadius = CornerRadius(size.height / 2f),
                            )
                        },
                    content = {
                        FrogNavigationItem(
                            selected = selectedTab == NavTab.LIBRARY,
                            selectionProgress = { 1f - progress() },
                            enabled = visible,
                            onClick = { pillInteraction.select(0) },
                            icon = painterResource(R.drawable.ic_dock_library),
                            label = stringResource(R.string.nav_library),
                        )
                        FrogNavigationItem(
                            selected = selectedTab == NavTab.PROFILE,
                            selectionProgress = progress,
                            enabled = visible,
                            onClick = { pillInteraction.select(1) },
                            icon = painterResource(R.drawable.ic_dock_profile),
                            label = stringResource(R.string.nav_profile),
                        )
                    },
                ) { measurables, constraints ->
                    val width = constraints.maxWidth
                    val selectedWidth = (width * DockSelectedWidth).roundToInt()
                    val libraryWidth = (selectedWidth + (width - 2 * selectedWidth) * progress()).roundToInt()
                    val library = measurables[0].measure(constraints.copy(minWidth = libraryWidth, maxWidth = libraryWidth))
                    val profileWidth = width - libraryWidth
                    val profile = measurables[1].measure(constraints.copy(minWidth = profileWidth, maxWidth = profileWidth))
                    val height = constraints.constrainHeight(maxOf(library.height, profile.height))
                    layout(width, height) {
                        library.placeRelative(0, (height - library.height) / 2)
                        profile.placeRelative(libraryWidth, (height - profile.height) / 2)
                    }
                }
            }
            Spacer(Modifier.width(importButtonSize + ImportButtonGap))
        }
    }
}

@Composable
private fun FrogNavigationItem(
    selected: Boolean,
    selectionProgress: () -> Float,
    enabled: Boolean,
    icon: Painter,
    label: String,
    onClick: () -> Unit,
) {
    val colors = LocalFrogColors.current.dock
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale = animateFloatAsState(
        if (pressed) 0.94f else 1f,
        animationSpec = tween(100),
        label = "tabPressScale",
    )
    val labelProgress = { (selectionProgress() * 2f - 1f).coerceIn(0f, 1f) }
    Row(
        modifier = Modifier.clip(CircleShape)
            .selectable(
                selected = selected, enabled = enabled, role = Role.Tab,
                interactionSource = interactionSource, indication = null, onClick = onClick,
            )
            .semantics { contentDescription = label }
            .heightIn(min = 48.dp)
            .graphicsLayer { scaleX = pressScale.value; scaleY = pressScale.value }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(20.dp)) {
            // The icon is covered before the tab is halfway selected because the pill is wider.
            val covered = ((selectionProgress() - (1f - DockSelectedWidth)) / 0.12f + 0.5f).coerceIn(0f, 1f)
            val tint = lerp(colors.content, colors.onSelection, covered)
            with(icon) { draw(size, colorFilter = ColorFilter.tint(tint)) }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = colors.onSelection,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics {}
                .clipToBounds()
                .layout { measurable, constraints ->
                    val caption = measurable.measure(constraints)
                    val width = (caption.width * labelProgress()).roundToInt()
                    layout(width, caption.height) { caption.placeRelative(0, 0) }
                }
                .graphicsLayer { alpha = labelProgress() }
                .padding(start = 8.dp),
        )
    }
}

/**
 * Add-a-book button and the import actions that rise out of it.
 *
 * Rendered over the dock in a separate overlay. The navigation row reserves
 * its width; the menu can grow upwards without moving the grid or the button.
 *
 * Moves with the navigation capsule through the shared dock parent. Its own
 * layout and scale remain constant when scrolling hides the controls.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportFabMenu(
    buttonSize: Dp,
    visible: Boolean,
    interactive: Boolean,
    readingQueueActive: Boolean,
    keepExpanded: Boolean,
    readingQueueFab: ReadingQueueFabState?,
    importing: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onAddBook: () -> Unit,
    onScanFolder: () -> Unit,
    onNewShelf: () -> Unit,
) {
    // Hand-rolled rather than FloatingActionButtonMenu. That component staggers
    // its items by animating an INTEGER — the count of visible ones — with a
    // spring, and reveals them as `index >= itemCount - value`. Across six
    // items that reads as a cascade. Across two it steps 2 → 1 → 0, so each
    // item switches off in a discrete jump and the pair leaves at visibly
    // different moments. One shared pair of springs instead: all items rise
    // and fade as one thing, and stay uncomposed while the menu is closed.
    val rise = animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "fabItemRise",
    )
    val fade = animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "fabItemFade",
    )
    val menuVisible by remember {
        derivedStateOf { fade.value > 0.001f || rise.value > 0.001f }
    }

    Column(
        // Bottom anchored by the overlay: items expand upwards while the
        // rounded-square toggle stays level with the navigation capsule.
        horizontalAlignment = Alignment.End,
    ) {
        if (expanded || menuVisible) {
            FabMenuItem(
                icon = Icons.Rounded.FileOpen,
                label = stringResource(R.string.fab_add_book),
                visible = expanded,
                rise = { rise.value },
                fade = { fade.value },
                collapsedOffset = 56.dp,
                onClick = {
                    onExpandedChange(false)
                    onAddBook()
                },
            )
            Spacer(Modifier.height(10.dp))
            FabMenuItem(
                icon = Icons.Rounded.FolderOpen,
                label = stringResource(R.string.fab_scan_folder),
                visible = expanded,
                rise = { rise.value },
                fade = { fade.value },
                collapsedOffset = 46.dp,
                onClick = {
                    onExpandedChange(false)
                    onScanFolder()
                },
            )
            Spacer(Modifier.height(10.dp))
            FabMenuItem(
                icon = Icons.Rounded.CreateNewFolder,
                label = stringResource(R.string.fab_new_shelf),
                visible = expanded,
                rise = { rise.value },
                fade = { fade.value },
                collapsedOffset = 36.dp,
                onClick = {
                    onExpandedChange(false)
                    onNewShelf()
                },
            )
            Spacer(Modifier.height(16.dp))
        }

        FrogAddFab(
            // Log details/camera keep the hidden FAB's geometry and anchor. Only opacity/scale
            // change, so returning does not collapse and re-expand Add a book mid-flight.
            expanded = keepExpanded,
            visible = visible,
            enabled = if (readingQueueActive) {
                readingQueueFab?.enabled == true
            } else {
                interactive && (visible || expanded)
            },
            importing = importing,
            menuExpanded = expanded,
            buttonSize = buttonSize,
            onClick = {
                if (readingQueueActive) readingQueueFab?.onClick?.invoke()
                else onExpandedChange(!expanded)
            },
        )
    }
}

/**
 * One choice above the add button.
 *
 * Only composed while the menu is expanding, open, or fading out, so closed
 * cold starts pay zero composition or measurement cost for hidden menu items.
 * Disabled while closing so a fading pill cannot be tapped.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FabMenuItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    visible: Boolean,
    rise: () -> Float,
    fade: () -> Float,
    collapsedOffset: Dp,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val endOriginX = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 0f else 1f

    Surface(
        onClick = onClick,
        enabled = visible,
        shape = RoundedCornerShape(20.dp),
        color = scheme.floatingSurface,
        contentColor = scheme.onSurface,
        shadowElevation = 3.dp,
        modifier = Modifier
            .graphicsLayer {
                val r = rise()
                alpha = fade().coerceIn(0f, 1f)
                val scale = 0.82f + 0.18f * r
                scaleX = scale
                scaleY = scale
                translationY = (1f - r) * collapsedOffset.toPx()
                // Grows out of the button rather than from its own middle.
                transformOrigin = TransformOrigin(endOriginX, 1f)
            },
    ) {
        Row(
            modifier = Modifier
                .height(56.dp)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = scheme.primary)
            Spacer(Modifier.size(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

/**
 * The dim behind an open FAB menu.
 *
 * Drawn above the entire Scaffold so both content and navigation dim together.
 * The import overlay is drawn afterwards, keeping its actions lit and tappable.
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
        // The menu items rise on the motion scheme's fast springs; the dim
        // behind them has to arrive on the same kind of curve or it reads as a
        // separate, slower thing happening.
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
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

// -------------------------------------------------------------- transitions

/** How dark the library goes behind an open FAB menu. */
private const val FabScrimAlpha = 0.32f

// Shared by tab taps and Back. Direct drags retain the pager's native fling.
private val TabSwitchAnimation = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
    visibilityThreshold = 0.25f,
)

private val NavFade = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
    visibilityThreshold = 0.001f,
)

private val NavScale = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
    visibilityThreshold = 0.001f,
)

/**
 * A screen-wide slide needs its visibility threshold spelled out. Without it
 * the spring settles to a hundredth of a PIXEL, so the transition — and both
 * destinations composed inside it — stays alive long after the motion is over.
 */
private val NavSlide = spring(
    stiffness = Spring.StiffnessMediumLow,
    visibilityThreshold = IntOffset.VisibilityThreshold,
)

private fun NavDestination?.isTopLevel(): Boolean {
    val destination = this ?: return false
    return destination.hasRoute<LibraryRoute>() || destination.hasRoute<ProfileRoute>()
}

/** Tab to tab: sideways. Anything else is a push, and zooms. */
private val AnimatedContentTransitionScope<NavBackStackEntry>.switchingTabs: Boolean
    get() = initialState.destination.isTopLevel() && targetState.destination.isTopLevel()

private val AnimatedContentTransitionScope<NavBackStackEntry>.towardsProfile: Boolean
    get() = targetState.destination.hasRoute<ProfileRoute>()

private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabEnter(): EnterTransition {
    val fromRight = towardsProfile
    return slideInHorizontally(NavSlide) { width -> if (fromRight) width else -width } +
        fadeIn(animationSpec = NavFade)
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabExit(): ExitTransition {
    val fromRight = towardsProfile
    return slideOutHorizontally(NavSlide) { width -> if (fromRight) -width else width } +
        fadeOut(animationSpec = NavFade)
}

private fun pushEnter(): EnterTransition =
    fadeIn(NavFade) + scaleIn(NavScale, initialScale = 0.92f, transformOrigin = TransformOrigin.Center)

private fun popEnter(): EnterTransition =
    fadeIn(NavFade)

private fun popExit(): ExitTransition =
    fadeOut(NavFade) + scaleOut(NavScale, targetScale = 0.94f)

private fun AnimatedContentTransitionScope<NavBackStackEntry>.appPopEnter(): EnterTransition =
    when {
        (initialState.destination.hasRoute<ReadingLogInfoRoute>() ||
            targetState.destination.hasRoute<ReadingLogInfoRoute>()) ->
            fadeIn(tween(ReadingLogPageExitMillis, easing = FastOutSlowInEasing))
        switchingTabs -> tabEnter()
        targetState.destination.hasRoute<BookMetadataRoute>() ->
            if (initialState.destination.hasRoute<BookInfoRoute>()) {
                slideInHorizontally(NavSlide) { it } + fadeIn(NavFade)
            } else {
                popEnter()
            }
        initialState.destination.hasRoute<ReaderRoute>() -> readerReturnEnter()
        initialState.destination.hasRoute<BookMetadataRoute>() &&
            targetState.destination.hasRoute<BookInfoRoute>() ->
            slideInHorizontally(NavSlide) { -it } + fadeIn(NavFade)
        else -> popEnter()
    }

private fun AnimatedContentTransitionScope<NavBackStackEntry>.appPopExit(): ExitTransition =
    when {
        initialState.destination.hasRoute<ReadingLogInfoRoute>() -> readingLogPageExit()
        switchingTabs -> tabExit()
        initialState.destination.hasRoute<ReaderRoute>() -> readerCloseExit()
        initialState.destination.hasRoute<BookMetadataRoute>() &&
            targetState.destination.hasRoute<BookInfoRoute>() ->
            slideOutHorizontally(NavSlide) { it } + fadeOut(NavFade)
        initialState.destination.hasRoute<BookInfoRoute>() ->
            if (targetState.destination.hasRoute<BookMetadataRoute>()) {
                slideOutHorizontally(NavSlide) { -it } + fadeOut(NavFade)
            } else {
                popExit()
            }
        else -> popExit()
    }

// Reader closing uses a bounded, non-overshooting curve for both layers.
// Navigation owns it, so Back gestures can seek and cancel the same transition.
private val ReaderCloseMotion = tween<Float>(durationMillis = 220, easing = LinearOutSlowInEasing)

private fun readerCloseExit(): ExitTransition =
    fadeOut(ReaderCloseMotion)

private fun readerReturnEnter(): EnterTransition =
    fadeIn(ReaderCloseMotion) +
        scaleIn(ReaderCloseMotion, initialScale = 0.97f, transformOrigin = TransformOrigin.Center)
