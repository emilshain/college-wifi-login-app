package io.github.emilshain.collegewifi

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object PortalClient {
    private const val PROBE_URL = "http://connectivitycheck.gstatic.com/generate_204"

    data class Result(val ok: Boolean, val message: String)

    fun hasInternet(): Boolean = try {
        val c = URL(PROBE_URL).openConnection() as HttpURLConnection
        c.connectTimeout = 4000
        c.readTimeout = 4000
        c.instanceFollowRedirects = false
        c.responseCode == 204
    } catch (_: IOException) {
        false
    }

    fun portalReachable(base: String): Boolean = try {
        val c = URL(base.trimEnd('/') + "/httpclient.html").openConnection() as HttpURLConnection
        c.connectTimeout = 4000
        c.readTimeout = 4000
        c.requestMethod = "GET"
        c.responseCode in 200..399
    } catch (_: IOException) {
        false
    }

    fun login(base: String, username: String, password: String): Result {
        val body = listOf(
            "mode" to "191",
            "username" to username,
            "password" to password,
            "a" to System.currentTimeMillis().toString(),
            "producttype" to "0",
        ).joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }

        return try {
            val c = (URL(base.trimEnd('/') + "/login.xml").openConnection() as HttpURLConnection)
            c.requestMethod = "POST"
            c.connectTimeout = 8000
            c.readTimeout = 12000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code in 200..299) Result(true, "HTTP $code: ${text.take(120)}")
            else Result(false, "HTTP $code: ${text.take(120)}")
        } catch (e: IOException) {
            Result(false, e.message ?: "Network error")
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
