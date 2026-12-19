package io.github.emilshain.collegewifi

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!Prefs(context).enabled) return
        LoginWorker.ensurePeriodic(context)
        LoginWorker.enqueueConnectedWork(context)
        try {
            LoginService.start(context)
        } catch (_: IllegalStateException) {
            // Background service start is blocked; the connected work above handles login.
        }
    }
}
