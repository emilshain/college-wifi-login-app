package io.github.emilshain.collegewifi

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LoginWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        runIfNeeded(applicationContext, force = true)
        return Result.success()
    }

    companion object {
        fun runIfNeeded(ctx: Context, force: Boolean) {
            val prefs = Prefs(ctx)
            if (!prefs.enabled || !prefs.isConfigured()) return
            if (PortalClient.hasInternet()) return
            val portal = prefs.portal
            if (!PortalClient.portalReachable(portal)) return
            val res = PortalClient.login(portal, prefs.username, prefs.password)
            val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            prefs.lastStatus = if (res.ok) "$time  Login sent: ${res.message} (background)" else "$time  Login failed: ${res.message} (background)"
            if (force && !res.ok) {
                // Worker will be retried on the next periodic cycle; nothing else to do.
            }
        }
    }
}
