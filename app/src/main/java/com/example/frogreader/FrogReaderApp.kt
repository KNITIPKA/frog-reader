package com.example.frogreader

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import androidx.compose.foundation.ComposeFoundationFlags
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import com.example.frogreader.ui.reader.CachedSvgDecoder
import com.example.frogreader.ui.reader.EpubImageFetcher
import com.example.frogreader.ui.reader.EpubImageKeyer
import com.example.frogreader.ui.reader.EpubImageStringMapper
import com.example.frogreader.ui.reader.MermaidSvgRenderer
import com.example.frogreader.ui.reader.ReaderWarmup
import com.example.frogreader.ui.reader.pdf.PdfSandboxWarmup
import java.io.File
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.ReadingTraceRepository
import com.example.frogreader.data.SettingsRepository
import com.example.frogreader.data.StatsRepository
import com.example.frogreader.data.diagnostics.ReaderDiagnosticsTracker
import com.example.frogreader.data.backup.BackupRepository
import com.example.frogreader.data.importing.ImportQueue
import com.example.frogreader.data.importing.ScanFolderMemory
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.update.GitHubUpdates
import com.example.frogreader.data.update.createUpdateBackend
import com.example.frogreader.ui.settings.BackupOperation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class FrogReaderApp : Application(), SingletonImageLoader.Factory, Configuration.Provider {
    private val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val bookRepository: BookRepository by lazy { BookRepository(this, asyncInitialLoad = true) }
    /** Adds books for as long as the app lives, whatever page is open. */
    internal val importQueue by lazy { ImportQueue(bookRepository, importScope) }
    internal val scanFolder by lazy { ScanFolderMemory(this, bookRepository, importScope) { importQueue.state.first { it == null } } }
    private val importScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(this) }
    val statsRepository: StatsRepository by lazy { StatsRepository(this, asyncInitialLoad = true) }
    val readingTraces: ReadingTraceRepository by lazy { ReadingTraceRepository(filesDir) }
    val readerDiagnostics = ReaderDiagnosticsTracker()
    val backupRepository: BackupRepository by lazy {
        BackupRepository(this, bookRepository, statsRepository, settingsRepository)
    }
    internal val backupOperation by lazy { BackupOperation(importScope) }
    internal val pdfSandboxWarmup: PdfSandboxWarmup by lazy { PdfSandboxWarmup(this) }
    internal val readerWarmup by lazy { ReaderWarmup(this) }
    internal val mermaidSvgRenderer by lazy { MermaidSvgRenderer(this) }
    internal val githubUpdates: GitHubUpdates? by lazy {
        if (BuildConfig.GITHUB_UPDATES) {
            createUpdateBackend(this)?.let { GitHubUpdates(this, it) }
        } else {
            null
        }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    @OptIn(ExperimentalFoundationApi::class)
    override fun onCreate() {
        super.onCreate()
        // AndroidX PDF and the compatibility text parser run in isolated processes. Their
        // Application must not initialize app-private libraries, preferences, or backup work.
        if (getProcessName() != packageName) return
        // Compose 1.12 enables a new selection context menu that ignores
        // LocalTextToolbar, which hides the reader's "Add quote" action.
        // Keep the legacy toolbar until the new menu exposes the selection
        // to custom items (b/455589857).
        ComposeFoundationFlags.isNewContextMenuEnabled = false

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) = pdfSandboxWarmup.onActivityStarted()
            override fun onActivityStopped(activity: Activity) = pdfSandboxWarmup.onActivityStopped()
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })

        // Warm DataStore settings, first-launch marker, and SQLite library snapshot in parallel
        // off the main thread. StatsRepository warms lazily when Profile or backup needs it.
        startupScope.launch {
            runCatching {
                settingsRepository.startGoalHistory()
                settingsRepository.appSettings.first()
            }
        }
        startupScope.launch { runCatching { settingsRepository.shouldShowWelcome() } }
        bookRepository.startWarmup()
        startupScope.launch {
            runCatching {
                bookRepository.books.first { books -> books.any { it.format == BookFormat.PDF } }
                pdfSandboxWarmup.markPdfLibraryPresent()
            }
        }
    }

    /**
     * A parsed book is tens of megabytes, held only to make reopening it
     * instant, so it should go when the system needs room — but not at the
     * first excuse.
     *
     * Deliberately NOT at UI_HIDDEN or BACKGROUND. Those arrive every time the
     * app is merely put aside, which is exactly the moment before the user
     * comes back to the book they were reading; observed on the device firing
     * within seconds of the app losing focus, with memory otherwise fine.
     * Rebuilding costs seconds, so hold on until the system is genuinely
     * short: critical pressure while in front, or far enough down the LRU list
     * that the whole process is a candidate anyway.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (getProcessName() != packageName) return
        if (level >= TRIM_MEMORY_BACKGROUND) {
            pdfSandboxWarmup.releaseNow()
            readerWarmup.release()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        trimLegacyContentCache(level)
    }

    // These pressure signals are still delivered on our API 26–33 floor, but
    // Android 14+ no longer sends them. Keep deprecated symbols scoped here.
    // https://developer.android.com/reference/android/content/ComponentCallbacks2
    @Suppress("DEPRECATION")
    private fun trimLegacyContentCache(level: Int) {
        if (level == TRIM_MEMORY_RUNNING_CRITICAL || level >= TRIM_MEMORY_MODERATE) {
            pdfSandboxWarmup.releaseNow()
            readerWarmup.release()
            bookRepository.releaseContentCache()
        }
    }

    /** Coil with vector and animated-image support for book illustrations. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(EpubImageStringMapper())
                add(EpubImageKeyer())
                add(EpubImageFetcher.Factory())
                add(CachedSvgDecoder.Factory(cacheDirProvider = { File(cacheDir, "svg_raster_cache") }))
                // ImageDecoder handles animated GIF/WebP/HEIF from API 28;
                // Movie keeps GIF animation working on our API 26/27 floor.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(AnimatedImageDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            // Explicit and generous: the library grid rebuilds every cover node
            // when the view mode is toggled, and only a memory-cache hit makes
            // that repaint free. The default is smaller and device-dependent.
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.25)
                    .build()
            }
            .build()
}
