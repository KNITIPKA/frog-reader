package com.example.frogreader.data.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

internal class UpdateCleanupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                UpdateDownloadService.cancelReadyNotification(appContext)
                val folder = File(appContext.noBackupFilesDir, "github-updates")
                val installedCode = runCatching {
                    val info = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
                    PackageInfoCompat.getLongVersionCode(info)
                }.getOrNull()
                if (installedCode != null) {
                    cleanupStagedUpdateFiles(
                        folder = folder,
                        installedVersionCode = installedCode,
                        readArchiveVersionCode = { apkFile ->
                            appContext.packageManager
                                .getPackageArchiveInfo(apkFile.absolutePath, 0)
                                ?.let(PackageInfoCompat::getLongVersionCode)
                        },
                    )
                } else {
                    File(folder, "update.partial.apk").delete()
                }
            } finally {
                pending.finish()
            }
        }
    }
}

internal fun cleanupStagedUpdateFiles(
    folder: File,
    installedVersionCode: Long,
    readArchiveVersionCode: (File) -> Long?,
) {
    val partial = File(folder, "update.partial.apk")
    if (partial.exists()) partial.delete()

    val apk = File(folder, "update.apk")
    if (!apk.exists()) return
    val archiveCode = runCatching { readArchiveVersionCode(apk) }.getOrNull()
    if (archiveCode == null || archiveCode <= installedVersionCode) {
        apk.delete()
    }
}
