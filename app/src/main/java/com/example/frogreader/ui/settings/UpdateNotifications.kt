package com.example.frogreader.ui.settings

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

/** The message that an update is downloaded can be seen only with the phone's consent. */
internal class UpdateNotifications(val allowed: Boolean, /** Asks, whatever the answer was before. */ val ask: () -> Unit, private val askOnce: () -> Unit) {
    /** Downloading is the moment when the question makes sense. The download does not wait for the answer. */
    fun beforeDownload() {
        if (!allowed) askOnce()
    }
}

@Composable
internal fun rememberUpdateNotifications(): UpdateNotifications {
    val context = LocalContext.current
    var allowed by remember(context) { mutableStateOf(context.notificationsAllowed()) }
    var openSettings by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = context.notificationsAllowed()
        // The phone no longer shows its question once it has been refused for good.
        if (openSettings && !granted && !context.canAskAgain()) context.openNotificationSettings()
        openSettings = false
    }
    LifecycleResumeEffect(context) {
        allowed = context.notificationsAllowed()
        onPauseOrDispose { }
    }
    fun request(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return false
        return runCatching { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }.isSuccess
    }
    return UpdateNotifications(
        allowed = allowed,
        ask = {
            openSettings = true
            if (!request()) {
                openSettings = false
                context.openNotificationSettings()
            }
        },
        askOnce = { request() },
    )
}

private fun Context.notificationsAllowed(): Boolean =
    runCatching { getSystemService(NotificationManager::class.java).areNotificationsEnabled() }.getOrDefault(true)

private fun Context.canAskAgain(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    val activity = generateSequence(this) { (it as? ContextWrapper)?.baseContext }.firstOrNull { it is ComponentActivity } as? ComponentActivity
    return activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true
}

private fun Context.openNotificationSettings() {
    runCatching {
        startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }
}
