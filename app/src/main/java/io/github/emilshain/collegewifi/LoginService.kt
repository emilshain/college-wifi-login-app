package io.github.emilshain.collegewifi

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class LoginService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var prefs: Prefs
    private lateinit var cm: ConnectivityManager
    private var lastAttempt = 0L

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val caps = cm.getNetworkCapabilities(network) ?: return
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return
            attemptLogin("wifi available")
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            // Wait until the network is validated (online) or portal-captive.
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                attemptLogin("wifi capabilities")
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        cm = getSystemService(ConnectivityManager::class.java)
        startForeground(NOTIF_ID, buildNotification("Waiting for college Wi-Fi"))
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        cm.registerNetworkCallback(request, callback)

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "college-wifi-backup",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<LoginWorker>(15, TimeUnit.MINUTES).build(),
        )
    }

    private fun attemptLogin(reason: String) {
        if (!prefs.enabled || !prefs.isConfigured()) return
        val now = System.currentTimeMillis()
        // Throttle: don't hammer the portal on every capability callback.
        if (now - lastAttempt < 20_000L) return
        lastAttempt = now

        scope.launch {
            if (PortalClient.hasInternet()) return@launch
            val portal = prefs.portal
            if (!PortalClient.portalReachable(portal)) return@launch
            val res = PortalClient.login(portal, prefs.username, prefs.password)
            val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            val line = if (res.ok) "$time  Login sent: ${res.message}" else "$time  Login failed: ${res.message}"
            prefs.lastStatus = "$line ($reason)"
            updateNotification(if (res.ok) "Logged in to college Wi-Fi" else "Login failed, tap app for details")
            LoginWorker.runIfNeeded(applicationContext, force = false)
        }
    }

    private fun buildNotification(text: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Wi-Fi login status", NotificationManager.IMPORTANCE_LOW)
            )
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("College WiFi Login")
            .setContentText(text)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(text))
    }

    override fun onDestroy() {
        cm.unregisterNetworkCallback(callback)
        scope.cancel()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "login_status"
        const val NOTIF_ID = 1001

        fun start(ctx: Context) {
            val i = Intent(ctx, LoginService::class.java)
            ctx.startForegroundService(i)
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, LoginService::class.java))
        }
    }
}
