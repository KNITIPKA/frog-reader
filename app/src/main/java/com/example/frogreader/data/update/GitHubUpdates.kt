package com.example.frogreader.data.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.system.ErrnoException
import android.system.OsConstants
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.frogreader.data.model.GitHubReleaseCache
import com.example.frogreader.data.model.GitHubUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

internal enum class UpdateCheckStatus { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, NETWORK, UNAVAILABLE, RATE_LIMITED }
internal enum class UpdateFailure { NETWORK, STORAGE, INVALID, INTERRUPTED, PERMISSION, INSTALLATION }

internal sealed interface UpdateTransfer {
    val update: GitHubUpdate?

    data object Idle : UpdateTransfer {
        override val update: GitHubUpdate? = null
    }

    data class Downloading(
        override val update: GitHubUpdate,
        val bytes: Long,
        val bytesPerSecond: Long? = null,
    ) : UpdateTransfer
    data class Verifying(override val update: GitHubUpdate) : UpdateTransfer
    data class Ready(override val update: GitHubUpdate, val installError: UpdateFailure? = null) : UpdateTransfer
    data class Failed(override val update: GitHubUpdate, val reason: UpdateFailure) : UpdateTransfer
    data class Installing(override val update: GitHubUpdate) : UpdateTransfer
}

internal data class UpdateState(
    val installedVersion: String = "",
    val installedVersionCode: Long = 0L,
    val autoCheck: Boolean = true,
    val initialized: Boolean = false,
    val check: UpdateCheckStatus = UpdateCheckStatus.IDLE,
    val checkedAt: Long? = null,
    val retryAt: Long? = null,
    val offer: GitHubUpdate? = null,
    val bannerDismissedCode: Long? = null,
    val readerNotice: GitHubUpdate? = null,
    val transfer: UpdateTransfer = UpdateTransfer.Idle,
    val autoInstallToken: Long = 0L,
    val isDebugMode: Boolean = false,
    val debugLocalApkName: String? = null,
    val debugSimulatedSpeedMbps: Float = 6f,
) {
    val primaryUpdate: GitHubUpdate?
        get() = transfer.update ?: offer

    val hasBadge: Boolean
        get() = primaryUpdate != null

    val showLibraryBanner: Boolean
        get() {
            val update = primaryUpdate ?: return false
            return when (transfer) {
                is UpdateTransfer.Downloading,
                is UpdateTransfer.Verifying,
                is UpdateTransfer.Installing -> true
                UpdateTransfer.Idle,
                is UpdateTransfer.Ready,
                is UpdateTransfer.Failed -> bannerDismissedCode != update.versionCode
            }
        }
}

internal fun UpdateState.noticeFor(
    offer: GitHubUpdate?,
    automatic: Boolean,
    snoozedCode: Long?,
    remindAt: Long,
    now: Long,
): GitHubUpdate? {
    if (!autoCheck || transfer is UpdateTransfer.Downloading ||
        transfer is UpdateTransfer.Verifying || transfer is UpdateTransfer.Installing
    ) return null

    val ready = (transfer as? UpdateTransfer.Ready)?.update
    val candidate = if (ready != null && (offer == null || ready.versionCode >= offer.versionCode)) ready else offer
    return candidate?.takeIf {
        (automatic || readerNotice?.assetId == it.assetId) &&
            reminderDue(it.versionCode, snoozedCode, remindAt, now)
    }
}

internal fun activeBannerDismissedCode(
    primaryUpdate: GitHubUpdate?,
    snoozedCode: Long?,
    remindAt: Long,
    now: Long,
): Long? {
    val update = primaryUpdate ?: return null
    return snoozedCode?.takeIf { !reminderDue(update.versionCode, it, remindAt, now) }
}

internal class GitHubUpdates(
    private val context: Context,
    private val backend: UpdateBackend,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val folder by lazy { File(context.noBackupFilesDir, "github-updates") }
    private val apk by lazy { File(folder, "update.apk") }
    private val partial by lazy { File(folder, "update.partial.apk") }
    private val preferences = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        scope = CoroutineScope(scope.coroutineContext + ioDispatcher),
    ) {
        File(context.noBackupFilesDir, "github-updates.preferences_pb")
    }
    private val mutableState = MutableStateFlow(
        UpdateState(
            isDebugMode = backend.isDebugMode,
            debugLocalApkName = backend.currentDebugLocalApkName,
            debugSimulatedSpeedMbps = backend.currentDebugSimulatedSpeedMbps,
        ),
    )
    val state = mutableState.asStateFlow()

    private val mutableConfirmation = MutableStateFlow<Intent?>(null)
    val confirmation = mutableConfirmation.asStateFlow()
    private val installer get() = context.packageManager.packageInstaller
    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private var pendingDownload: GitHubUpdate? = null
    @Volatile
    private var cancelRequested = false
    private var startupCheck = false
    private var activityOpened = false
    private var updatesScreenVisible = false
    private var nextAutoInstallToken = 0L
    private var installedCode = 0L
    private var cache: GitHubReleaseCache? = null
    private var snoozedCode: Long? = null
    private var remindAt = 0L
    private var retryAt = 0L
    private var sessionId: Int? = null

    val debugControls: DebugUpdateControls? = backend.createDebugControls(
        object : DebugUpdateHost {
            override fun onDebugMetadataChanged(localApkName: String?, simulatedSpeedMbps: Float) {
                scope.launch {
                    mutableState.update {
                        it.copy(
                            debugLocalApkName = localApkName,
                            debugSimulatedSpeedMbps = simulatedSpeedMbps,
                        )
                    }
                }
            }

            override fun triggerDebugRefresh() {
                check(automatic = false)
            }

            override fun applySimulatedCheckStatus(status: UpdateCheckStatus, sampleOffer: GitHubUpdate?) {
                scope.launch {
                    initialization.await()
                    checkJob?.cancel()
                    val now = System.currentTimeMillis()
                    val newRetryAt = if (status == UpdateCheckStatus.RATE_LIMITED) now + 15 * 60_000L else null
                    retryAt = newRetryAt ?: 0L
                    mutableState.update { current ->
                        val nextOffer = when (status) {
                            UpdateCheckStatus.AVAILABLE -> current.offer ?: sampleOffer
                            UpdateCheckStatus.UP_TO_DATE -> null
                            else -> current.offer
                        }
                        val nextTransfer = if (status == UpdateCheckStatus.UP_TO_DATE &&
                            current.transfer !is UpdateTransfer.Installing
                        ) {
                            UpdateTransfer.Idle
                        } else {
                            current.transfer
                        }
                        current.copy(
                            check = status,
                            checkedAt = now,
                            retryAt = newRetryAt,
                            offer = nextOffer,
                            transfer = nextTransfer,
                            bannerDismissedCode = activeBannerDismissedCode(
                                nextTransfer.update ?: nextOffer,
                                snoozedCode,
                                remindAt,
                                now,
                            ),
                            debugLocalApkName = backend.currentDebugLocalApkName,
                            debugSimulatedSpeedMbps = backend.currentDebugSimulatedSpeedMbps,
                        )
                    }
                }
            }

            override fun applySimulatedFailure(failure: UpdateFailure, fallbackOffer: GitHubUpdate) {
                scope.launch {
                    initialization.await()
                    val target = state.value.primaryUpdate ?: fallbackOffer
                    val transfer = when (failure) {
                        UpdateFailure.PERMISSION,
                        UpdateFailure.INSTALLATION -> UpdateTransfer.Ready(target, installError = failure)
                        UpdateFailure.NETWORK,
                        UpdateFailure.STORAGE,
                        UpdateFailure.INVALID,
                        UpdateFailure.INTERRUPTED -> UpdateTransfer.Failed(target, failure)
                    }
                    mutableState.update {
                        it.copy(
                            check = UpdateCheckStatus.AVAILABLE,
                            offer = it.offer ?: target,
                            bannerDismissedCode = null,
                            transfer = transfer,
                        )
                    }
                }
            }

            override fun resetAllDebugState() {
                scope.launch {
                    initialization.await()
                    checkJob?.cancel()
                    cancelRequested = true
                    downloadJob?.cancel()
                    pendingDownload = null
                    forgetSession(sessionId, abandon = true)
                    withContext(ioDispatcher) {
                        apk.delete()
                        partial.delete()
                    }
                    UpdateDownloadService.cancelReadyNotification(context)
                    cache = null
                    snoozedCode = null
                    remindAt = 0L
                    retryAt = 0L
                    nextAutoInstallToken = 0L
                    runCatching {
                        preferences.edit { prefs ->
                            prefs.clear()
                            prefs[KEY_AUTO_CHECK] = true
                        }
                    }
                    mutableState.update {
                        UpdateState(
                            installedVersion = it.installedVersion,
                            installedVersionCode = it.installedVersionCode,
                            autoCheck = true,
                            initialized = true,
                            check = UpdateCheckStatus.IDLE,
                            isDebugMode = backend.isDebugMode,
                            debugLocalApkName = backend.currentDebugLocalApkName,
                            debugSimulatedSpeedMbps = backend.currentDebugSimulatedSpeedMbps,
                        )
                    }
                    check(automatic = false)
                }
            }
        },
    )

    private val initialization = scope.async { restore() }

    internal suspend fun awaitInitialized() {
        initialization.await()
    }

    internal fun close() {
        scope.cancel()
    }

    internal suspend fun closeAndJoin() {
        scope.coroutineContext[Job]?.cancelAndJoin()
    }

    private suspend fun restore() {
        try {
            val saved = preferences.data.first()
            val installed = withContext(ioDispatcher) { backend.installed() }
            installedCode = PackageInfoCompat.getLongVersionCode(installed)
            cache = saved[KEY_CACHE]?.decode<GitHubReleaseCache>()
            snoozedCode = saved[KEY_SNOOZE_CODE]
            // Neither is ever set further ahead: such a time was written while the clock ran ahead.
            val restoredAt = System.currentTimeMillis()
            remindAt = saved[KEY_REMIND_AT]?.takeIf { it - restoredAt <= UPDATE_REMINDER_DELAY } ?: 0L
            retryAt = saved[KEY_RETRY_AT]?.takeIf { it - restoredAt <= 24 * 60 * 60 * 1_000L } ?: 0L
            sessionId = saved[KEY_SESSION]
            val selected = saved[KEY_DOWNLOAD]?.decode<GitHubUpdate>()
            val transfer = withContext(ioDispatcher) {
                partial.delete()
                when {
                    selected == null || selected.versionCode <= installedCode -> {
                        apk.delete()
                        UpdateTransfer.Idle
                    }
                    apk.isFile && apk.length() == selected.size -> UpdateTransfer.Ready(selected)
                    else -> {
                        apk.delete()
                        UpdateTransfer.Failed(selected, UpdateFailure.INTERRUPTED)
                    }
                }
            }
            if (selected != null && transfer !is UpdateTransfer.Ready) {
                preferences.edit {
                    it.remove(KEY_DOWNLOAD)
                    it.remove(KEY_SESSION)
                }
                sessionId = null
            }
            val now = System.currentTimeMillis()
            val offer = cache?.update?.takeIf { it.versionCode > installedCode && it.minSdk <= Build.VERSION.SDK_INT }
            val primary = transfer.update ?: offer
            mutableState.value = UpdateState(
                installedVersion = installed.versionName.orEmpty(),
                installedVersionCode = installedCode,
                autoCheck = saved[KEY_AUTO_CHECK] ?: true,
                initialized = true,
                check = when {
                    retryAt > now -> UpdateCheckStatus.RATE_LIMITED
                    cache == null -> UpdateCheckStatus.IDLE
                    offer == null -> UpdateCheckStatus.UP_TO_DATE
                    else -> UpdateCheckStatus.AVAILABLE
                },
                checkedAt = cache?.checkedAt,
                retryAt = retryAt.takeIf { it > now },
                offer = offer,
                bannerDismissedCode = activeBannerDismissedCode(primary, snoozedCode, remindAt, now),
                transfer = transfer,
                isDebugMode = backend.isDebugMode,
                debugLocalApkName = backend.currentDebugLocalApkName,
                debugSimulatedSpeedMbps = backend.currentDebugSimulatedSpeedMbps,
            )
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            mutableState.update { it.copy(initialized = true, check = UpdateCheckStatus.UNAVAILABLE) }
        }
    }

    fun onActivityOpened(newTask: Boolean) {
        if (newTask || !activityOpened) check(automatic = true)
        activityOpened = true
    }

    fun setUpdatesScreenVisible(visible: Boolean) {
        updatesScreenVisible = visible
        if (visible) {
            startupCheck = false
            UpdateDownloadService.cancelReadyNotification(context)
            mutableState.update { it.copy(readerNotice = null) }
        }
    }

    fun openUpdateSettings() {
        startupCheck = false
        UpdateDownloadService.cancelReadyNotification(context)
        mutableState.update { it.copy(readerNotice = null) }
    }

    fun consumeAutoInstallToken() {
        mutableState.update { it.copy(autoInstallToken = 0L) }
    }

    fun check(automatic: Boolean = false) {
        scope.launch {
            initialization.await()
            if (automatic && !state.value.autoCheck) return@launch
            startupCheck = startupCheck || automatic
            if (checkJob?.isActive == true) return@launch
            checkJob = scope.launch { refresh() }
        }
    }

    private suspend fun refresh() {
        val now = System.currentTimeMillis()
        if (now < retryAt) {
            reportCheckProblem(UpdateCheckStatus.RATE_LIMITED)
            startupCheck = false
            return
        }
        mutableState.update { it.copy(check = UpdateCheckStatus.CHECKING, retryAt = null) }
        try {
            val requestEtag = cache?.takeIf { it.installedCode == installedCode }?.etag
            val result = withContext(ioDispatcher) {
                backend.check(requestEtag, installedCode, Build.VERSION.SDK_INT, System.currentTimeMillis())
            }
            val checkedAt = System.currentTimeMillis()
            val refreshed = when (result) {
                is GitHubReleaseResponse.Changed ->
                    GitHubReleaseCache(result.etag, checkedAt, result.update, installedCode)
                GitHubReleaseResponse.NotModified ->
                    cache?.takeIf { it.installedCode == installedCode }?.copy(checkedAt = checkedAt)
                        ?: throw GitHubResponseFailed()
                is GitHubReleaseResponse.RateLimited -> {
                    retryAt = result.retryAt
                    reportCheckProblem(UpdateCheckStatus.RATE_LIMITED)
                    preferences.edit { it[KEY_RETRY_AT] = retryAt }
                    return
                }
            }
            preferences.edit {
                it[KEY_CACHE] = updateJson.encodeToString(refreshed)
                it.remove(KEY_RETRY_AT)
            }
            cache = refreshed
            val offer = refreshed.update?.takeIf { it.versionCode > installedCode && it.minSdk <= Build.VERSION.SDK_INT }
            mutableState.update { current ->
                val nextTransfer = if (backend.isDebugMode && offer == null &&
                    current.transfer !is UpdateTransfer.Downloading &&
                    current.transfer !is UpdateTransfer.Verifying &&
                    current.transfer !is UpdateTransfer.Installing
                ) {
                    UpdateTransfer.Idle
                } else {
                    current.transfer
                }
                val primary = nextTransfer.update ?: offer
                current.copy(
                    check = if (offer == null) UpdateCheckStatus.UP_TO_DATE else UpdateCheckStatus.AVAILABLE,
                    checkedAt = refreshed.checkedAt,
                    offer = offer,
                    transfer = nextTransfer,
                    bannerDismissedCode = activeBannerDismissedCode(primary, snoozedCode, remindAt, checkedAt),
                    readerNotice = if (updatesScreenVisible) {
                        null
                    } else {
                        current.noticeFor(offer, startupCheck, snoozedCode, remindAt, checkedAt)
                    },
                    retryAt = null,
                    debugLocalApkName = backend.currentDebugLocalApkName,
                    debugSimulatedSpeedMbps = backend.currentDebugSimulatedSpeedMbps,
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val status = when (error) {
                is InvalidUpdate, is GitHubResponseFailed -> UpdateCheckStatus.UNAVAILABLE
                is IOException -> UpdateCheckStatus.NETWORK
                else -> UpdateCheckStatus.UNAVAILABLE
            }
            reportCheckProblem(status)
        } finally {
            startupCheck = false
        }
    }

    private fun reportCheckProblem(status: UpdateCheckStatus) {
        val now = System.currentTimeMillis()
        mutableState.update {
            it.copy(
                check = status,
                retryAt = retryAt.takeIf { status == UpdateCheckStatus.RATE_LIMITED },
                readerNotice = if (updatesScreenVisible) {
                    null
                } else {
                    it.noticeFor(null, startupCheck, snoozedCode, remindAt, now)
                },
                debugLocalApkName = backend.currentDebugLocalApkName,
                debugSimulatedSpeedMbps = backend.currentDebugSimulatedSpeedMbps,
            )
        }
    }

    fun setAutoCheck(enabled: Boolean) {
        mutableState.update { it.copy(autoCheck = enabled, readerNotice = it.readerNotice.takeIf { enabled }) }
        scope.launch {
            try {
                preferences.edit { it[KEY_AUTO_CHECK] = enabled }
            } catch (_: IOException) {
                mutableState.update { it.copy(check = UpdateCheckStatus.UNAVAILABLE) }
            }
        }
    }

    fun dismissLibraryBanner(offer: GitHubUpdate) {
        snoozedCode = offer.versionCode
        remindAt = System.currentTimeMillis() + UPDATE_REMINDER_DELAY
        mutableState.update {
            it.copy(
                bannerDismissedCode = offer.versionCode,
                readerNotice = it.readerNotice?.takeUnless { notice -> notice.versionCode == offer.versionCode },
            )
        }
        scope.launch {
            try {
                preferences.edit {
                    it[KEY_SNOOZE_CODE] = offer.versionCode
                    it[KEY_REMIND_AT] = remindAt
                }
            } catch (_: IOException) {
                // Keep this process's reminder dismissed even if local storage is full.
            }
        }
    }

    fun dismissReaderNotice(offer: GitHubUpdate) {
        mutableState.update {
            it.copy(
                readerNotice = it.readerNotice?.takeUnless { notice -> notice.versionCode == offer.versionCode },
            )
        }
    }

    fun download(offer: GitHubUpdate) {
        val previous = state.value.transfer
        if (downloadJob != null || pendingDownload != null ||
            previous is UpdateTransfer.Installing || offer.versionCode <= installedCode ||
            (previous is UpdateTransfer.Ready && previous.update == offer)
        ) return
        pendingDownload = offer
        cancelRequested = false
        UpdateDownloadService.cancelReadyNotification(context)
        mutableState.update {
            it.copy(
                transfer = UpdateTransfer.Downloading(offer, 0),
                bannerDismissedCode = null,
                readerNotice = null,
                autoInstallToken = 0L,
            )
        }
        try {
            ContextCompat.startForegroundService(context, Intent(context, UpdateDownloadService::class.java))
        } catch (_: RuntimeException) {
            pendingDownload = null
            mutableState.update { it.copy(transfer = UpdateTransfer.Failed(offer, UpdateFailure.INTERRUPTED)) }
        }
    }

    fun cancelDownload() {
        if (state.value.transfer !is UpdateTransfer.Downloading) return
        cancelRequested = true
        downloadJob?.cancel()
        if (pendingDownload != null) {
            pendingDownload = null
        }
        // A dead connection may hold the download for seconds more. Nothing of it is shown any longer.
        mutableState.update { it.copy(transfer = UpdateTransfer.Idle) }
    }

    fun downloadServiceUnavailable() {
        val offer = pendingDownload ?: return
        pendingDownload = null
        mutableState.update { it.copy(transfer = UpdateTransfer.Failed(offer, UpdateFailure.INTERRUPTED)) }
    }

    suspend fun downloadInService(
        onProgress: (GitHubUpdate, Long) -> Unit,
        onReadyInBackground: (GitHubUpdate) -> Unit = {},
    ) {
        val offer = pendingDownload ?: return
        pendingDownload = null
        downloadJob = currentCoroutineContext().job
        try {
            withContext(ioDispatcher) {
                if (!backend.hasValidInstalledSigner(backend.installed())) {
                    throw InvalidUpdate("Unexpected installed signer")
                }
                if ((!folder.isDirectory && !folder.mkdirs()) || folder.usableSpace < offer.size) {
                    throw DownloadStorageFailure()
                }
                if (apk.exists() && !apk.delete()) throw DownloadStorageFailure()
            }
            preferences.edit { it[KEY_DOWNLOAD] = updateJson.encodeToString(offer) }
            var lastProgress = 0L
            withContext(ioDispatcher) {
                var sampleTime = System.nanoTime() / 1_000_000L
                var sampleBytes = 0L
                var bytesPerSecond: Long? = null
                backend.download(offer, partial) { bytes ->
                    val now = System.nanoTime() / 1_000_000L
                    val sampleMillis = now - sampleTime
                    if (sampleMillis >= 500L) {
                        bytesPerSecond = (bytes - sampleBytes) * 1_000L / sampleMillis
                        sampleTime = now
                        sampleBytes = bytes
                    }
                    if (cancelRequested) throw CancellationException("Download cancelled")
                    if (bytes == offer.size || now - lastProgress >= 250L) {
                        lastProgress = now
                        mutableState.update {
                            it.copy(transfer = UpdateTransfer.Downloading(offer, bytes, bytesPerSecond))
                        }
                        onProgress(offer, bytes)
                    }
                }
                mutableState.update { it.copy(transfer = UpdateTransfer.Verifying(offer)) }
                backend.verify(partial, offer)
                if (!partial.renameTo(apk)) throw DownloadStorageFailure()
            }
            val showInstallNow = updatesScreenVisible
            val token = if (showInstallNow) ++nextAutoInstallToken else 0L
            mutableState.update {
                it.copy(
                    transfer = UpdateTransfer.Ready(offer),
                    autoInstallToken = if (showInstallNow) token else it.autoInstallToken,
                    readerNotice = if (showInstallNow) null else offer,
                )
            }
            if (!showInstallNow) {
                onReadyInBackground(offer)
            }
        } catch (error: CancellationException) {
            if (cancelRequested) {
                withContext(NonCancellable) {
                    withContext(ioDispatcher) { apk.delete() }
                    try {
                        preferences.edit { it.remove(KEY_DOWNLOAD) }
                    } catch (_: IOException) {
                        // An orphaned record is reconciled with the file on the next launch.
                    }
                }
                mutableState.update { it.copy(transfer = UpdateTransfer.Idle) }
            } else {
                mutableState.update { it.copy(transfer = UpdateTransfer.Failed(offer, UpdateFailure.INTERRUPTED)) }
            }
            throw error
        } catch (error: Exception) {
            val failure = when (error) {
                is InvalidUpdate -> UpdateFailure.INVALID
                is DownloadStorageFailure, is java.io.FileNotFoundException -> UpdateFailure.STORAGE
                else -> if (isNoSpaceException(error)) UpdateFailure.STORAGE else UpdateFailure.NETWORK
            }
            withContext(NonCancellable) {
                withContext(ioDispatcher) { apk.delete() }
                clearDownloadRecord()
            }
            // The broken connection of a cancelled download is no failure.
            mutableState.update {
                it.copy(transfer = if (cancelRequested) UpdateTransfer.Idle else UpdateTransfer.Failed(offer, failure))
            }
        } finally {
            withContext(NonCancellable + ioDispatcher) { partial.delete() }
            downloadJob = null
        }
    }

    fun installPermissionUnavailable() {
        val ready = state.value.transfer as? UpdateTransfer.Ready ?: return
        mutableState.update { it.copy(transfer = ready.copy(installError = UpdateFailure.PERMISSION)) }
    }

    fun install() {
        val ready = state.value.transfer as? UpdateTransfer.Ready ?: return
        if (!context.packageManager.canRequestPackageInstalls()) {
            installPermissionUnavailable()
            return
        }
        UpdateDownloadService.cancelReadyNotification(context)
        confirmationShown = false
        mutableState.update {
            it.copy(
                transfer = UpdateTransfer.Installing(ready.update),
                readerNotice = null,
                autoInstallToken = 0L,
            )
        }
        scope.launch {
            var created: Int? = null
            try {
                val prior = sessionId
                val session = withContext(ioDispatcher) {
                    if (prior != null) runCatching { installer.abandonSession(prior) }
                    if (!matchesApkContents(apk, ready.update)) throw InvalidUpdate("Saved APK is incomplete")
                    backend.verify(apk, ready.update)
                    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                        setAppPackageName(backend.expectedPackageName)
                        setSize(ready.update.size)
                        if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                    }
                    installer.createSession(params)
                }
                created = session
                sessionId = session
                preferences.edit { it[KEY_SESSION] = session }
                withContext(ioDispatcher) {
                    installer.openSession(session).use { openSession ->
                        apk.inputStream().use { input ->
                            openSession.openWrite("base.apk", 0, ready.update.size).use { output ->
                                input.copyTo(output)
                                openSession.fsync(output)
                            }
                        }
                        val callback = PendingIntent.getBroadcast(
                            context, session, Intent(context, UpdateInstallReceiver::class.java),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                        )
                        openSession.commit(callback.intentSender)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                forgetSession(created ?: sessionId, abandon = true)
                val usableSpace = withContext(ioDispatcher) { folder.usableSpace }
                val failure = classifyInstallStagingFailure(error, usableSpace, ready.update.size)
                if (failure == UpdateFailure.INVALID) {
                    withContext(ioDispatcher) { apk.delete() }
                    clearDownloadRecord()
                    mutableState.update { it.copy(transfer = UpdateTransfer.Failed(ready.update, UpdateFailure.INVALID)) }
                } else {
                    mutableState.update { it.copy(transfer = ready.copy(installError = failure)) }
                }
            }
        }
    }

    private var confirmationShown = false

    suspend fun installerResult(result: Intent) = withContext(Dispatchers.Main.immediate) {
        initialization.await()
        val current = sessionId ?: return@withContext
        if (result.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != current) return@withContext
        val update = when (val transfer = state.value.transfer) {
            is UpdateTransfer.Installing -> transfer.update
            is UpdateTransfer.Ready -> transfer.update
            else -> return@withContext
        }
        val status = result.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val confirm = if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            IntentCompat.getParcelableExtra(result, Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            null
        }
        if (confirm != null) {
            mutableState.update { it.copy(transfer = UpdateTransfer.Installing(update)) }
            mutableConfirmation.value = confirm
            return@withContext
        }
        forgetSession(current, abandon = status == PackageInstaller.STATUS_PENDING_USER_ACTION)
        val installed = withContext(ioDispatcher) { backend.installed() }
        val code = PackageInfoCompat.getLongVersionCode(installed)
        if (code >= update.versionCode) {
            installedCode = code
            clearDownloadRecord()
            withContext(ioDispatcher) { apk.delete() }
            UpdateDownloadService.cancelReadyNotification(context)
            mutableState.update {
                val remaining = it.offer?.takeIf { offer -> offer.versionCode > code }
                it.copy(
                    installedVersion = installed.versionName.orEmpty(),
                    installedVersionCode = code,
                    readerNotice = null,
                    bannerDismissedCode = null,
                    autoInstallToken = 0L,
                    offer = remaining,
                    check = if (remaining == null) UpdateCheckStatus.UP_TO_DATE else UpdateCheckStatus.AVAILABLE,
                    transfer = UpdateTransfer.Idle,
                )
            }
        } else {
            val failure = if (status == PackageInstaller.STATUS_FAILURE_ABORTED) null else UpdateFailure.INSTALLATION
            mutableState.update { it.copy(transfer = UpdateTransfer.Ready(update, failure)) }
        }
    }

    fun takeConfirmation(): Intent? = mutableConfirmation.getAndUpdate { null }?.also { confirmationShown = true }

    /** The system question went away without an answer reaching us, as it does when the app is opened again over it. */
    fun confirmationLeft() {
        if (!confirmationShown) return
        val active = state.value.transfer as? UpdateTransfer.Installing ?: return
        confirmationShown = false
        // The session stays: if the user did agree, its result still arrives and is still understood.
        mutableState.update { it.copy(transfer = UpdateTransfer.Ready(active.update)) }
    }

    fun confirmationUnavailable() {
        val active = state.value.transfer as? UpdateTransfer.Installing ?: return
        scope.launch {
            forgetSession(sessionId, abandon = true)
            mutableState.update { it.copy(transfer = UpdateTransfer.Ready(active.update, UpdateFailure.INSTALLATION)) }
        }
    }

    private suspend fun forgetSession(id: Int?, abandon: Boolean) {
        if (abandon && id != null) withContext(ioDispatcher) { runCatching { installer.abandonSession(id) } }
        sessionId = null
        mutableConfirmation.value = null
        try {
            preferences.edit { it.remove(KEY_SESSION) }
        } catch (_: IOException) {
            // A later retry can discard an obsolete session ID.
        }
    }

    private suspend fun clearDownloadRecord() {
        try {
            preferences.edit { it.remove(KEY_DOWNLOAD) }
        } catch (_: IOException) {
            // The installed version and the presence of the APK are checked on restart.
        }
    }

    private class DownloadStorageFailure : IOException()

    private companion object {
        val KEY_CACHE = stringPreferencesKey("release_cache")
        val KEY_AUTO_CHECK = booleanPreferencesKey("check_at_launch")
        val KEY_SNOOZE_CODE = longPreferencesKey("snoozed_version")
        val KEY_REMIND_AT = longPreferencesKey("remind_at")
        val KEY_RETRY_AT = longPreferencesKey("retry_at")
        val KEY_DOWNLOAD = stringPreferencesKey("download")
        val KEY_SESSION = intPreferencesKey("install_session")
    }
}

private val updateJson = Json { ignoreUnknownKeys = true }

private inline fun <reified T> String.decode(): T? = runCatching { updateJson.decodeFromString<T>(this) }.getOrNull()

internal fun classifyInstallStagingFailure(
    error: Exception,
    usableSpaceBytes: Long,
    requiredBytes: Long,
): UpdateFailure {
    if (error is InvalidUpdate) return UpdateFailure.INVALID
    if (error is IOException && (isNoSpaceException(error) || usableSpaceBytes < requiredBytes)) {
        return UpdateFailure.STORAGE
    }
    return UpdateFailure.INSTALLATION
}

internal fun isNoSpaceException(error: Throwable): Boolean {
    var current: Throwable? = error
    while (current != null) {
        if (current is ErrnoException && OsConstants.ENOSPC != 0 && current.errno == OsConstants.ENOSPC) {
            return true
        }
        val message = current.message
        if (message != null && (
                message.contains("ENOSPC", ignoreCase = true) ||
                    message.contains("No space left on device", ignoreCase = true)
                )
        ) {
            return true
        }
        current = current.cause
    }
    return false
}
