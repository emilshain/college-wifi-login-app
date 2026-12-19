package io.github.emilshain.collegewifi

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.WorkManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class LoginWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        runIfNeeded(applicationContext, force = true)
        enqueueConnectedWork(applicationContext)
        return Result.success()
    }

    companion object {
        fun runIfNeeded(ctx: Context, force: Boolean) {
            val prefs = Prefs(ctx)
            if (!prefs.enabled || !prefs.isConfigured()) return
            val network = PortalClient.wifiNetwork(ctx) ?: return
            val caps = ctx.getSystemService(ConnectivityManager::class.java)
                ?.getNetworkCapabilities(network)
            if (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            ) return
            if (PortalClient.hasInternet(network)) return
            val portal = prefs.portal
            if (!PortalClient.portalReachable(portal, network)) return
            val res = PortalClient.loginFirst(portal, prefs.accounts, network)
            val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            prefs.lastStatus = if (res.ok) "$time  Login sent: ${res.message} (background)" else "$time  Login failed: ${res.message} (background)"
            if (force && !res.ok) {
                // Worker will be retried on the next periodic cycle; nothing else to do.
            }
        }

        fun ensurePeriodic(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                "college-wifi-backup",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<LoginWorker>(15, TimeUnit.MINUTES).build(),
            )
        }

        fun enqueueConnectedWork(ctx: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<LoginWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(
                "college-wifi-connected",
                ExistingWorkPolicy.KEEP,
                req,
            )
        }
    }
}
