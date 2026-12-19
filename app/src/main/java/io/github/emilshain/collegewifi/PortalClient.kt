package io.github.emilshain.collegewifi

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object PortalClient {
    private const val PROBE_URL = BuildConfig.PROBE_URL

    data class Result(val ok: Boolean, val message: String)

    /** Returns the connected Wi-Fi network, or null when none is present. */
    fun wifiNetwork(ctx: Context): Network? {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return null
        return cm.allNetworks.firstOrNull { n ->
            cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
    }

    private fun open(network: Network?, url: String): HttpURLConnection {
        val u = URL(url)
        val c = if (network != null) network.openConnection(u) else u.openConnection()
        return c as HttpURLConnection
    }

    fun hasInternet(network: Network? = null): Boolean = try {
        val c = open(network, PROBE_URL)
        c.connectTimeout = 4000
        c.readTimeout = 4000
        c.instanceFollowRedirects = false
        val ok = c.responseCode == 204
        c.disconnect()
        ok
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    }

    fun portalReachable(base: String, network: Network? = null): Boolean = try {
        val c = open(network, base.trimEnd('/') + "/httpclient.html")
        c.connectTimeout = 4000
        c.readTimeout = 4000
        c.requestMethod = "GET"
        val ok = c.responseCode in 200..399
        c.disconnect()
        ok
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    }

    fun login(base: String, username: String, password: String, network: Network? = null): Result {
        val body = listOf(
            "mode" to "191",
            "username" to username,
            "password" to password,
            "a" to System.currentTimeMillis().toString(),
            "producttype" to "0",
        ).joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }

        return try {
            val c = open(network, base.trimEnd('/') + "/login.xml")
            c.requestMethod = "POST"
            c.connectTimeout = 8000
            c.readTimeout = 12000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            c.disconnect()
            val ok = code in 200..299 && !text.contains("FAILED", ignoreCase = true)
            Result(ok, "HTTP $code: ${text.take(120)}")
        } catch (e: IOException) {
            Result(false, e.message ?: "Network error")
        } catch (e: SecurityException) {
            Result(false, e.message ?: "Network error")
        }
    }

    /** Tries each saved account in order. Stops at the first account that logs in. */
    fun loginFirst(base: String, accounts: List<Account>, network: Network? = null): Result {
        if (accounts.isEmpty()) return Result(false, "No account saved")
        var last = Result(false, "No account saved")
        for (a in accounts) {
            val r = login(base, a.username, a.password, network)
            last = Result(r.ok, "${a.username}: ${r.message}")
            if (r.ok) return last
        }
        return last
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
