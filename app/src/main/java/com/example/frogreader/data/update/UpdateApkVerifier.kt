package com.example.frogreader.data.update

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import com.example.frogreader.data.model.GitHubUpdate
import java.io.File
import java.security.MessageDigest

internal class UpdateApkVerifier(private val packages: PackageManager, private val packageName: String) {
    @Suppress("DEPRECATION")
    fun installed(): PackageInfo = packages.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)

    @Suppress("DEPRECATION")
    fun verify(file: File, update: GitHubUpdate) {
        val installed = installed()
        // Android 9 only collects archive certificates when GET_SIGNATURES is also present.
        val archive = packages.getPackageArchiveInfo(
            file.absolutePath,
            PackageManager.GET_SIGNATURES or PackageManager.GET_SIGNING_CERTIFICATES,
        )
        if (!canReplace(installed, archive, update, Build.VERSION.SDK_INT)) {
            throw InvalidUpdate("APK package, version, Android requirement or signer did not match")
        }
    }
}

internal fun canReplace(installed: PackageInfo, archive: PackageInfo?, update: GitHubUpdate, sdk: Int): Boolean {
    val app = archive?.applicationInfo ?: return false
    return installed.packageName == UPDATE_PACKAGE &&
        archive.packageName == UPDATE_PACKAGE &&
        PackageInfoCompat.getLongVersionCode(installed) < update.versionCode &&
        PackageInfoCompat.getLongVersionCode(archive) == update.versionCode &&
        app.minSdkVersion == update.minSdk && app.minSdkVersion <= sdk &&
        app.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0 &&
        installed.hasProductionSigner() && archive.hasProductionSigner()
}

internal fun PackageInfo.signingCertificateSha256(): String? {
    val signer = signingInfo?.apkContentsSigners?.singleOrNull() ?: return null
    return MessageDigest.getInstance("SHA-256").digest(signer.toByteArray()).toHexString()
}

internal fun PackageInfo.hasProductionSigner(): Boolean =
    signingCertificateSha256() == UPDATE_CERTIFICATE_SHA256
