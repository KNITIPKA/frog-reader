package com.example.frogreader.data.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.frogreader.FrogReaderApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updates = (context.applicationContext as FrogReaderApp).githubUpdates ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                updates.installerResult(intent)
            } finally {
                pending.finish()
            }
        }
    }
}
