package com.example.frogreader.data.update

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import com.example.frogreader.data.model.GitHubUpdate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import java.io.File
import java.io.IOException
import java.security.MessageDigest

@OptIn(ExperimentalCoroutinesApi::class)
class GitHubUpdatesBehaviorTest {
    @get:Rule val temp = TemporaryFolder()

    private val mainDispatcher = UnconfinedTestDispatcher()
    private val activeInstances = mutableListOf<GitHubUpdates>()

    @Before fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After fun tearDown() {
        activeInstances.forEach { it.close() }
        activeInstances.clear()
        Dispatchers.resetMain()
    }

    @Test fun readyInForegroundIncrementsAutoInstallTokenWithoutBackgroundNotification() = runTest(mainDispatcher) {
        val bytes = "fake-apk-payload".encodeToByteArray()
        val offer = fakeOffer(bytes, versionCode = 18)
        val updates = createUpdates(bytes, offer)
        updates.awaitInitialized()

        updates.setUpdatesScreenVisible(true)
        updates.download(offer)
        var backgroundNotified: GitHubUpdate? = null
        updates.downloadInService(
            onProgress = { _, _ -> },
            onReadyInBackground = { backgroundNotified = it },
        )

        val state = updates.state.value
        assertEquals(UpdateTransfer.Ready(offer), state.transfer)
        assertTrue(state.autoInstallToken > 0L)
        assertNull(state.readerNotice)
        assertNull(backgroundNotified)

        updates.consumeAutoInstallToken()
        assertEquals(0L, updates.state.value.autoInstallToken)
    }

    @Test fun readyInBackgroundSetsReaderNoticeAndTriggersBackgroundNotification() = runTest(mainDispatcher) {
        val bytes = "fake-apk-payload-bg".encodeToByteArray()
        val offer = fakeOffer(bytes, versionCode = 19)
        val updates = createUpdates(bytes, offer)
        updates.awaitInitialized()

        updates.setUpdatesScreenVisible(false)
        updates.download(offer)
        var backgroundNotified: GitHubUpdate? = null
        updates.downloadInService(
            onProgress = { _, _ -> },
            onReadyInBackground = { backgroundNotified = it },
        )

        val state = updates.state.value
        assertEquals(UpdateTransfer.Ready(offer), state.transfer)
        assertEquals(0L, state.autoInstallToken)
        assertEquals(offer, state.readerNotice)
        assertEquals(offer, backgroundNotified)

        // Dismissing reader notice clears readerNotice WITHOUT snoozing Library banner.
        updates.dismissReaderNotice(offer)
        assertNull(updates.state.value.readerNotice)
        assertNull(updates.state.value.bannerDismissedCode)
        assertTrue(updates.state.value.showLibraryBanner)

        // Dismissing Library banner snoozes Library banner while keeping Settings badge.
        updates.dismissLibraryBanner(offer)
        assertEquals(offer.versionCode, updates.state.value.bannerDismissedCode)
        assertFalse(updates.state.value.showLibraryBanner)
        assertTrue(updates.state.value.hasBadge)
    }

    @Test fun openingUpdatesScreenClearsReaderNotice() = runTest(mainDispatcher) {
        val bytes = "fake-apk-payload-clear".encodeToByteArray()
        val offer = fakeOffer(bytes, versionCode = 20)
        val updates = createUpdates(bytes, offer)
        updates.awaitInitialized()

        updates.setUpdatesScreenVisible(false)
        updates.download(offer)
        updates.downloadInService(onProgress = { _, _ -> })
        assertEquals(offer, updates.state.value.readerNotice)

        updates.setUpdatesScreenVisible(true)
        assertNull(updates.state.value.readerNotice)
    }

    @Test fun etagIsSentWhenInstalledCodeUnchangedAndBypassedAfterUpgrade() = runTest(mainDispatcher) {
        val sharedDir = temp.newFolder()
        val bytes = "apk-etag".encodeToByteArray()
        val offer = fakeOffer(bytes, versionCode = 20)
        val receivedEtags = mutableListOf<String?>()

        // Launch 1 on versionCode = 17: initial check stores ETag "\"etag-17\"" bound to installedCode = 17.
        val first = createUpdates(
            apkBytes = bytes,
            offer = offer,
            noBackupDir = sharedDir,
            installedVersionCode = 17,
            onCheck = { etag ->
                receivedEtags += etag
                if (etag == "\"etag-17\"") GitHubReleaseResponse.NotModified
                else GitHubReleaseResponse.Changed(etag = "\"etag-17\"", update = offer)
            },
        )
        first.awaitInitialized()
        first.check(automatic = false)
        // Second check on same installedCode sends the cached ETag.
        first.check(automatic = false)
        assertEquals(listOf(null, "\"etag-17\""), receivedEtags)
        first.closeAndJoin()

        // Launch 2 after upgrading to versionCode = 18: ETag bound to 17 must be bypassed (null).
        val upgraded = createUpdates(
            apkBytes = bytes,
            offer = offer,
            noBackupDir = sharedDir,
            installedVersionCode = 18,
            onCheck = { etag ->
                receivedEtags += etag
                GitHubReleaseResponse.Changed(etag = "\"etag-18\"", update = offer)
            },
        )
        upgraded.awaitInitialized()
        upgraded.check(automatic = false)
        assertEquals(listOf(null, "\"etag-17\"", null), receivedEtags)
    }

    @Test fun failedDownloadClearsPersistedRecordSoRestartStartsClean() = runTest(mainDispatcher) {
        val sharedDir = temp.newFolder()
        val bytes = "apk-fail".encodeToByteArray()
        val offer = fakeOffer(bytes, versionCode = 19)

        val first = createUpdates(
            apkBytes = bytes,
            offer = offer,
            noBackupDir = sharedDir,
            downloadAction = { _, _, _ -> throw IOException("connection dropped") },
        )
        first.awaitInitialized()
        first.download(offer)
        first.downloadInService(onProgress = { _, _ -> })
        assertEquals(UpdateTransfer.Failed(offer, UpdateFailure.NETWORK), first.state.value.transfer)
        first.closeAndJoin()

        // Restarting the app should NOT show a stale Failed(INTERRUPTED).
        val restarted = createUpdates(apkBytes = bytes, offer = offer, noBackupDir = sharedDir)
        restarted.awaitInitialized()
        assertEquals(UpdateTransfer.Idle, restarted.state.value.transfer)
    }

    @Test fun fullDiskIsReportedAsStorage() = runTest(mainDispatcher) {
        val bytes = "apk-full".encodeToByteArray()
        val offer = fakeOffer(bytes, versionCode = 19)
        val updates = createUpdates(bytes, offer, downloadAction = { _, _, _ -> throw IOException("write failed: ENOSPC") })
        updates.awaitInitialized()
        updates.download(offer)
        updates.downloadInService(onProgress = { _, _ -> })
        assertEquals(UpdateTransfer.Failed(offer, UpdateFailure.STORAGE), updates.state.value.transfer)
    }

    @Test fun cancelIsSeenAtOnceWhileTheNetworkStalls() = runTest(mainDispatcher) {
        val bytes = "apk-stall".encodeToByteArray()
        val offer = fakeOffer(bytes, versionCode = 19)
        lateinit var updates: GitHubUpdates
        var afterCancel: UpdateTransfer? = null
        updates = createUpdates(bytes, offer, downloadAction = { _, _, onProgress ->
            // Still inside a read that does not notice the cancellation.
            updates.cancelDownload()
            afterCancel = updates.state.value.transfer
            runCatching { onProgress(1L) }
            throw IOException("connection dropped")
        })
        updates.awaitInitialized()
        updates.download(offer)
        launch { updates.downloadInService(onProgress = { _, _ -> }) }.join()
        assertEquals(UpdateTransfer.Idle, afterCancel)
        assertEquals(UpdateTransfer.Idle, updates.state.value.transfer)
    }

    @Test fun interruptedDownloadRecordIsSurfacedOnceThenClearedOnNextRestart() = runTest(mainDispatcher) {
        val sharedDir = temp.newFolder()
        val bytes = "apk-interrupted".encodeToByteArray()
        val offer = fakeOffer(bytes, versionCode = 19)

        // Complete a download so KEY_DOWNLOAD is persisted, then simulate missing APK before restart.
        val first = createUpdates(apkBytes = bytes, offer = offer, noBackupDir = sharedDir)
        first.awaitInitialized()
        first.download(offer)
        first.downloadInService(onProgress = { _, _ -> })
        assertEquals(UpdateTransfer.Ready(offer), first.state.value.transfer)
        first.closeAndJoin()

        // Delete the staged APK as if process died mid-download after persisting KEY_DOWNLOAD.
        val stagedApk = File(File(sharedDir, "github-updates"), "update.apk")
        assertTrue(stagedApk.delete())

        // First restart surfaces INTERRUPTED once and clears KEY_DOWNLOAD.
        val second = createUpdates(apkBytes = bytes, offer = offer, noBackupDir = sharedDir)
        second.awaitInitialized()
        assertEquals(UpdateTransfer.Failed(offer, UpdateFailure.INTERRUPTED), second.state.value.transfer)
        second.closeAndJoin()

        // Second restart returns cleanly to Idle instead of repeating INTERRUPTED forever.
        val third = createUpdates(apkBytes = bytes, offer = offer, noBackupDir = sharedDir)
        third.awaitInitialized()
        assertEquals(UpdateTransfer.Idle, third.state.value.transfer)
    }

    @Test fun cleanupHelperDeletesObsoleteAndCorruptApksWhilePreservingNewerApk() {
        val folder = temp.newFolder("cleanup-obsolete")
        val partial = File(folder, "update.partial.apk").apply { writeText("partial") }
        val apk = File(folder, "update.apk").apply { writeText("obsolete") }

        // Obsolete APK (archiveCode <= installedVersionCode) and partial are deleted.
        cleanupStagedUpdateFiles(folder, installedVersionCode = 18L) { 18L }
        assertFalse(partial.exists())
        assertFalse(apk.exists())

        // Corrupt / unreadable APK (archiveCode == null) is deleted.
        apk.writeText("corrupt")
        cleanupStagedUpdateFiles(folder, installedVersionCode = 18L) { null }
        assertFalse(apk.exists())

        // Newer APK (archiveCode > installedVersionCode) is preserved while partial is still cleaned.
        partial.writeText("partial2")
        apk.writeText("newer")
        cleanupStagedUpdateFiles(folder, installedVersionCode = 18L) { 19L }
        assertFalse(partial.exists())
        assertTrue(apk.exists())
    }

    @Test fun classifyInstallStagingFailureDetectsStorageExhaustion() {
        assertEquals(
            UpdateFailure.INVALID,
            classifyInstallStagingFailure(InvalidUpdate("bad"), usableSpaceBytes = 0L, requiredBytes = 100L),
        )
        assertEquals(
            UpdateFailure.STORAGE,
            classifyInstallStagingFailure(
                IOException("write failed: ENOSPC (No space left on device)"),
                usableSpaceBytes = 1_000_000L,
                requiredBytes = 100L,
            ),
        )
        assertEquals(
            UpdateFailure.STORAGE,
            classifyInstallStagingFailure(
                IOException("disk full"),
                usableSpaceBytes = 50L,
                requiredBytes = 100L,
            ),
        )
        assertEquals(
            UpdateFailure.INSTALLATION,
            classifyInstallStagingFailure(
                IOException("session abandoned"),
                usableSpaceBytes = 1_000_000L,
                requiredBytes = 100L,
            ),
        )
        assertEquals(
            UpdateFailure.INSTALLATION,
            classifyInstallStagingFailure(
                SecurityException("denied"),
                usableSpaceBytes = 0L,
                requiredBytes = 100L,
            ),
        )
    }

    @Suppress("DEPRECATION")
    private fun createUpdates(
        apkBytes: ByteArray,
        offer: GitHubUpdate,
        noBackupDir: File = temp.newFolder(),
        installedVersionCode: Int = 17,
        onCheck: (String?) -> GitHubReleaseResponse = { GitHubReleaseResponse.Changed(etag = "\"1\"", update = offer) },
        downloadAction: suspend (GitHubUpdate, File, (Long) -> Unit) -> Unit = { _, targetFile, onProgress ->
            targetFile.writeBytes(apkBytes)
            onProgress(apkBytes.size.toLong())
        },
    ): GitHubUpdates {
        val context = mock<Context> {
            on { noBackupFilesDir } doReturn noBackupDir
            on { packageName } doReturn "knitipka.frogreader.debug"
        }
        val installed = PackageInfo().apply {
            packageName = "knitipka.frogreader.debug"
            versionCode = installedVersionCode
            versionName = "Beta 4 ver $installedVersionCode"
            applicationInfo = ApplicationInfo().apply { minSdkVersion = 28 }
        }
        val backend = object : UpdateBackend {
            override val isDebugMode: Boolean = false
            override val expectedPackageName: String = "knitipka.frogreader.debug"
            override fun installed(): PackageInfo = installed
            override fun hasValidInstalledSigner(installed: PackageInfo): Boolean = true
            override fun verify(file: File, update: GitHubUpdate) = Unit
            override fun check(etag: String?, installedCode: Long, sdk: Int, now: Long): GitHubReleaseResponse =
                onCheck(etag)
            override suspend fun download(update: GitHubUpdate, targetFile: File, onProgress: (Long) -> Unit) =
                downloadAction(update, targetFile, onProgress)
        }
        val instanceScope = CoroutineScope(SupervisorJob() + mainDispatcher)
        return GitHubUpdates(
            context = context,
            backend = backend,
            ioDispatcher = mainDispatcher,
            scope = instanceScope,
        ).also { activeInstances += it }
    }

    private fun fakeOffer(bytes: ByteArray, versionCode: Long): GitHubUpdate =
        GitHubUpdate(
            assetId = versionCode,
            versionCode = versionCode,
            minSdk = 28,
            title = "Beta 4 ver $versionCode",
            notes = "### Added\n- Great feature",
            size = bytes.size.toLong(),
            sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString(),
            url = "https://github.com/KNITIPKA/frog-reader/releases/download/v$versionCode/FrogReader-GitHub-$versionCode-sdk28.apk",
            versionName = "Beta 4 ver $versionCode",
        )
}
