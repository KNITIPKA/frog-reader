package com.example.frogreader.data.update

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import com.example.frogreader.data.model.GitHubUpdate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import java.io.File

class UpdateApkVerifierTest {
    @Suppress("DEPRECATION")
    @Test fun requestsBothFlagsToCollectArchiveCertificatesOnAndroidNine() {
        val apk = File("update.apk")
        val packages = mock<PackageManager> {
            on { getPackageInfo(UPDATE_PACKAGE, PackageManager.GET_SIGNING_CERTIFICATES) } doReturn PackageInfo()
        }
        val update = GitHubUpdate(1, 8, 28, "Beta 4", "", 1, "", "")

        assertThrows(InvalidUpdate::class.java) { UpdateApkVerifier(packages, UPDATE_PACKAGE).verify(apk, update) }
        verify(packages).getPackageArchiveInfo(
            apk.absolutePath,
            PackageManager.GET_SIGNATURES or PackageManager.GET_SIGNING_CERTIFICATES,
        )
    }

    @Test fun rejectsPackagesWithoutThePermanentReleaseCertificate() {
        val otherCertificate = mock<Signature> { on { toByteArray() } doReturn byteArrayOf(1, 2, 3) }
        val signer = mock<SigningInfo> { on { apkContentsSigners } doReturn arrayOf(otherCertificate) }
        val installed = PackageInfo().apply {
            packageName = UPDATE_PACKAGE
            signingInfo = signer
        }
        val archive = PackageInfo().apply {
            packageName = UPDATE_PACKAGE
            signingInfo = signer
            @Suppress("DEPRECATION")
            versionCode = 8
            applicationInfo = ApplicationInfo().apply { minSdkVersion = 28 }
        }
        val update = GitHubUpdate(1, 8, 28, "Beta 4", "", 1, "", "")
        assertFalse(installed.hasProductionSigner())
        assertFalse(canReplace(installed, archive, update, sdk = 28))
    }

    @Test fun debugVerifierAcceptsMatchingDebugPackageAndCertWithNewerVersionCode() {
        val debugCert = mock<Signature> { on { toByteArray() } doReturn byteArrayOf(10, 20, 30, 40) }
        val signer = mock<SigningInfo> { on { apkContentsSigners } doReturn arrayOf(debugCert) }
        val installed = packageInfo("knitipka.frogreader.debug", 17, 28, signer, debuggable = true)
        val archive = packageInfo("knitipka.frogreader.debug", 18, 28, signer, debuggable = true)
        val update = GitHubUpdate(1, 18, 28, "Beta 4 ver 11", "", 100, "", "")

        assertTrue(canReplaceDebug(installed, archive, update, sdk = 28))
        // Production verifier must still reject debug builds.
        assertFalse(canReplace(installed, archive, update, sdk = 28))
    }

    @Test fun debugVerifierRejectsMismatchedPackageCertVersionOrSdk() {
        val certA = mock<Signature> { on { toByteArray() } doReturn byteArrayOf(1, 2, 3) }
        val certB = mock<Signature> { on { toByteArray() } doReturn byteArrayOf(4, 5, 6) }
        val signerA = mock<SigningInfo> { on { apkContentsSigners } doReturn arrayOf(certA) }
        val signerB = mock<SigningInfo> { on { apkContentsSigners } doReturn arrayOf(certB) }

        val installed = packageInfo("knitipka.frogreader.debug", 17, 28, signerA, debuggable = true)
        val update18 = GitHubUpdate(1, 18, 28, "v18", "", 100, "", "")

        // Wrong package name
        val wrongPkg = packageInfo("knitipka.frogreader", 18, 28, signerA, debuggable = true)
        assertFalse(canReplaceDebug(installed, wrongPkg, update18, sdk = 28))

        // Different signing certificate
        val wrongSigner = packageInfo("knitipka.frogreader.debug", 18, 28, signerB, debuggable = true)
        assertFalse(canReplaceDebug(installed, wrongSigner, update18, sdk = 28))

        // Same version code (not an upgrade)
        val sameVersion = packageInfo("knitipka.frogreader.debug", 17, 28, signerA, debuggable = true)
        val update17 = GitHubUpdate(1, 17, 28, "v17", "", 100, "", "")
        assertFalse(canReplaceDebug(installed, sameVersion, update17, sdk = 28))

        // minSdk too high for device
        val newerSdk = packageInfo("knitipka.frogreader.debug", 18, 35, signerA, debuggable = true)
        assertFalse(canReplaceDebug(installed, newerSdk, update18.copy(minSdk = 35), sdk = 28))
    }

    @Suppress("DEPRECATION")
    private fun packageInfo(
        pkg: String,
        code: Int,
        minSdk: Int,
        signer: SigningInfo,
        debuggable: Boolean,
    ): PackageInfo = PackageInfo().apply {
        packageName = pkg
        versionCode = code
        signingInfo = signer
        applicationInfo = ApplicationInfo().apply {
            minSdkVersion = minSdk
            flags = if (debuggable) ApplicationInfo.FLAG_DEBUGGABLE else 0
        }
    }
}
