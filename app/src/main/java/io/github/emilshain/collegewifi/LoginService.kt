package io.github.emilshain.collegewifi

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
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
import androidx.work.OneTimeWorkRequestBuilder

import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


class LoginService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var prefs: Prefs
    private lateinit var cm: ConnectivityManager
    private var attemptJob: Job? = null
    private var attemptNetwork: Network? = null

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            handleNetwork(network, "wifi available")
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            handleNetwork(network, "wifi capabilities")
        }

        override fun onLost(network: Network) {
            if (network == attemptNetwork) stopAttempts()
        }
    }

    /**
     * Runs on every Wi-Fi change.
     * Online (connected to Wi-Fi AND validated or probe returns 204): stop and hide the notification.
     * Offline or captive portal: start the retry loop.
     */
    private fun handleNetwork(network: Network, reason: String) {
        val caps = cm.getNetworkCapabilities(network) ?: return
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return

        if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        ) {
            stopAttempts()
            return
        }
        scheduleAttempts(network, reason)
    }

    private fun isOnline(network: Network, caps: NetworkCapabilities): Boolean {
        if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        ) {
            return true
        }
        if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)) {
            return false
        }
        return PortalClient.hasInternet(network)
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        cm = getSystemService(ConnectivityManager::class.java)
        createChannel()

        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        cm.registerNetworkCallback(request, callback)

        // Check the Wi-Fi we are on now.
        PortalClient.wifiNetwork(this)?.let { handleNetwork(it, "start") }
        if (cm.allNetworks.none { n ->
                cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
        ) {
            cancelNotification()
        }

        LoginWorker.ensurePeriodic(this)
        LoginWorker.enqueueConnectedWork(this)
    }

    private fun stopAttempts() {
        attemptJob?.cancel()
        attemptJob = null
        attemptNetwork = null
        cancelNotification()
    }

    /**
     * Retries the login while the Wi-Fi network stays connected and offline.
     * The gap between tries grows up to MAX_RETRY_DELAY_MS.
     * The loop stops silently when the device is online, the login succeeds,
     * or the Wi-Fi is lost. The notification is shown only while retrying.
     */
    private fun scheduleAttempts(network: Network, reason: String) {
        if (attemptJob?.isActive == true) return
        attemptNetwork = network
        attemptJob = scope.launch {
            try {
                if (!prefs.enabled || !prefs.isConfigured()) return@launch
                var delayMs = 0L
                while (true) {
                    if (delayMs > 0) delay(delayMs)
                    ensureActive()
                    if (!prefs.enabled || !prefs.isConfigured()) break
                    val caps = cm.getNetworkCapabilities(network) ?: break
                    if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) break
                    // Connected to Wi-Fi AND online: stop and show nothing.
                    if (isOnline(network, caps)) break
                    val portal = prefs.portal
                    if (PortalClient.portalReachable(portal, network)) {
                        ensureActive()
                        val res = PortalClient.loginFirst(portal, prefs.accounts, network)
                        ensureActive()
                        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                        val line = if (res.ok) "$time  Login sent: ${res.message}" else "$time  Login failed: ${res.message}"
                        prefs.lastStatus = "$line ($reason)"
                        if (res.ok) break
                        updateNotification("Login failed, retrying")
                    } else {
                        ensureActive()
                        updateNotification("Portal not reachable, retrying")
                    }
                    delayMs = if (delayMs == 0L) 2_000L else minOf(delayMs * 2, MAX_RETRY_DELAY_MS)
                }
            } finally {
                if (attemptNetwork == network) {
                    attemptNetwork = null
                    attemptJob = null
                    cancelNotification()
                }
            }
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Wi-Fi login status", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun buildNotification(text: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("College WiFi Login")
            .setContentText(text)
            .setContentIntent(openApp)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(text))
    }

    private fun cancelNotification() {
        getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)
    }

    override fun onDestroy() {
        attemptJob?.cancel()
        cm.unregisterNetworkCallback(callback)
        cancelNotification()
        scope.cancel()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CHECK) {
            val network = PortalClient.wifiNetwork(this)
            if (network != null) {
                handleNetwork(network, "check")
            } else {
                stopAttempts()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "login_status"
        const val NOTIF_ID = 1001
        const val ACTION_CHECK = "io.github.emilshain.collegewifi.CHECK"
        private const val MAX_RETRY_DELAY_MS = 5 * 60 * 1000L

        fun start(ctx: Context, check: Boolean = false) {
            val i = Intent(ctx, LoginService::class.java)
            if (check) i.action = ACTION_CHECK
            try {
                ctx.startService(i)
            } catch (_: IllegalStateException) {
                // Background service start is blocked; run one background check instead.
                WorkManager.getInstance(ctx).enqueue(OneTimeWorkRequestBuilder<LoginWorker>().build())
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, LoginService::class.java))
        }
    }
}
