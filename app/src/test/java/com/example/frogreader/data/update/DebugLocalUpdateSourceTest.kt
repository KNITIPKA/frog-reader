package com.example.frogreader.data.update

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import com.example.frogreader.data.model.GitHubUpdate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import java.io.File
import java.security.MessageDigest

class DebugLocalUpdateSourceTest {
    @get:Rule val temp = TemporaryFolder()

    @Suppress("DEPRECATION")
    @Test fun discoversHighestCompatibleLocalApkAndBuildsMultiReleaseTimeline() = runTest {
        val updatesDir = temp.newFolder("debug-updates")
        val noBackupDir = temp.newFolder("no-backup")

        val oldApk = File(updatesDir, "FrogReader-debug-v17.apk").apply { writeBytes("v17-bytes".encodeToByteArray()) }
        val v18Apk = File(updatesDir, "FrogReader-debug-v18.apk").apply { writeBytes("v18-bytes-content".encodeToByteArray()) }
        val v20Apk = File(updatesDir, "FrogReader-debug-v20.apk").apply { writeBytes("v20-bytes-newer-apk".encodeToByteArray()) }
        File(updatesDir, "README.txt").writeText("ignored")

        val cert = mock<Signature> { on { toByteArray() } doReturn byteArrayOf(7, 8, 9) }
        val signer = mock<SigningInfo> { on { apkContentsSigners } doReturn arrayOf(cert) }
        val installed = packageInfo("knitipka.frogreader.debug", 17, "Beta 4 ver 10", 28, signer)
        val oldInfo = packageInfo("knitipka.frogreader.debug", 17, "Beta 4 ver 10", 28, signer)
        val v18Info = packageInfo("knitipka.frogreader.debug", 18, "Beta 4 ver 11", 28, signer)
        val v20Info = packageInfo("knitipka.frogreader.debug", 20, "Beta 4 ver 13", 28, signer)

        val archiveFlags = PackageManager.GET_SIGNATURES or PackageManager.GET_SIGNING_CERTIFICATES
        val packages = mock<PackageManager> {
            on { getPackageInfo("knitipka.frogreader.debug", PackageManager.GET_SIGNING_CERTIFICATES) } doReturn installed
            on { getPackageArchiveInfo(oldApk.absolutePath, archiveFlags) } doReturn oldInfo
            on { getPackageArchiveInfo(v18Apk.absolutePath, archiveFlags) } doReturn v18Info
            on { getPackageArchiveInfo(v20Apk.absolutePath, archiveFlags) } doReturn v20Info
        }
        val context = mock<Context> {
            on { packageManager } doReturn packages
            on { packageName } doReturn "knitipka.frogreader.debug"
            on { getExternalFilesDir(DebugLocalUpdateSource.DEBUG_UPDATES_DIR) } doReturn updatesDir
            on { noBackupFilesDir } doReturn noBackupDir
        }

        val source = DebugLocalUpdateSource(context, packages, "knitipka.frogreader.debug")
        val result = source.check(etag = null, installedCode = 17, sdk = 28, now = 1_000L)
        assertTrue(result is GitHubReleaseResponse.Changed)
        val update = (result as GitHubReleaseResponse.Changed).update
        assertNotNull(update)
        update!!

        assertEquals(20L, update.versionCode)
        assertEquals("Beta 4 ver 13", update.versionName)
        assertEquals("Beta 4 ver 13", update.title)
        assertEquals(v20Apk.length(), update.size)
        assertEquals(sha256(v20Apk.readBytes()), update.sha256)
        assertEquals("FrogReader-debug-v20.apk", source.currentDebugLocalApkName)
        assertTrue(update.releases.size >= 2)
        assertEquals(20L, update.releases.first().versionCode)
        assertTrue(update.releases.last().isInstalled)
        assertEquals(17L, update.releases.last().versionCode)

        // Instant simulated download copies exact bytes and reports progress.
        val host = object : DebugUpdateHost {
            override fun onDebugMetadataChanged(localApkName: String?, simulatedSpeedMbps: Float) = Unit
            override fun triggerDebugRefresh() = Unit
            override fun applySimulatedCheckStatus(status: UpdateCheckStatus, sampleOffer: GitHubUpdate?) = Unit
            override fun applySimulatedFailure(failure: UpdateFailure, fallbackOffer: GitHubUpdate) = Unit
            override fun resetAllDebugState() = Unit
        }
        val controls = source.createDebugControls(host)
        controls.setSimulatedSpeedMbps(0f)
        val downloaded = temp.newFile("downloaded.apk")
        var lastBytes = 0L
        source.download(update, downloaded) { lastBytes = it }
        assertEquals(v20Apk.length(), lastBytes)
        assertTrue(matchesApkContents(downloaded, update))
    }

    @Suppress("DEPRECATION")
    @Test fun returnsNullWhenOnlySameOrOlderApksExist() {
        val updatesDir = temp.newFolder("debug-updates-empty")
        val noBackupDir = temp.newFolder("no-backup-empty")
        val sameApk = File(updatesDir, "same.apk").apply { writeBytes("same".encodeToByteArray()) }

        val cert = mock<Signature> { on { toByteArray() } doReturn byteArrayOf(7, 8, 9) }
        val signer = mock<SigningInfo> { on { apkContentsSigners } doReturn arrayOf(cert) }
        val installed = packageInfo("knitipka.frogreader.debug", 17, "Beta 4 ver 10", 28, signer)

        val archiveFlags = PackageManager.GET_SIGNATURES or PackageManager.GET_SIGNING_CERTIFICATES
        val packages = mock<PackageManager> {
            on { getPackageInfo("knitipka.frogreader.debug", PackageManager.GET_SIGNING_CERTIFICATES) } doReturn installed
            on { getPackageArchiveInfo(sameApk.absolutePath, archiveFlags) } doReturn installed
        }
        val context = mock<Context> {
            on { packageManager } doReturn packages
            on { packageName } doReturn "knitipka.frogreader.debug"
            on { getExternalFilesDir(DebugLocalUpdateSource.DEBUG_UPDATES_DIR) } doReturn updatesDir
            on { noBackupFilesDir } doReturn noBackupDir
        }

        val source = DebugLocalUpdateSource(context, packages, "knitipka.frogreader.debug")
        val result = source.check(etag = null, installedCode = 17, sdk = 28, now = 1_000L)
        assertTrue(result is GitHubReleaseResponse.Changed)
        assertNull((result as GitHubReleaseResponse.Changed).update)
        assertNull(source.currentDebugLocalApkName)
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()

    @Suppress("DEPRECATION")
    private fun packageInfo(
        pkg: String,
        code: Int,
        name: String,
        minSdk: Int,
        signer: SigningInfo,
    ): PackageInfo = PackageInfo().apply {
        packageName = pkg
        versionCode = code
        versionName = name
        signingInfo = signer
        applicationInfo = ApplicationInfo().apply {
            minSdkVersion = minSdk
            flags = ApplicationInfo.FLAG_DEBUGGABLE
        }
    }
}
