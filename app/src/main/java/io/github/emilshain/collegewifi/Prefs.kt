package io.github.emilshain.collegewifi

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject

data class Account(val username: String, val password: String)

class Prefs(context: Context) {
    private val app = context.applicationContext
    private val masterKey = MasterKey.Builder(app)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val sp = EncryptedSharedPreferences.create(
        app,
        "secure_prefs",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    var portal: String
        get() = sp.getString("portal", DEFAULT_PORTAL) ?: DEFAULT_PORTAL
        set(v) = sp.edit().putString("portal", v.trim()).apply()

    /** Saved accounts. The first one is the main account; the rest are backups. */
    var accounts: List<Account>
        get() = readAccounts()
        set(v) = sp.edit().putString(KEY_ACCOUNTS, encodeAccounts(v)).apply()

    var enabled: Boolean
        get() = sp.getBoolean("enabled", false)
        set(v) = sp.edit().putBoolean("enabled", v).apply()

    var lastStatus: String
        get() = sp.getString("status", "Not run yet") ?: "Not run yet"
        set(v) = sp.edit().putString("status", v).apply()

    fun isConfigured() = accounts.isNotEmpty()

    private fun readAccounts(): List<Account> {
        val raw = sp.getString(KEY_ACCOUNTS, null)
        if (raw == null) {
            // Migrate the old single username/password settings.
            val u = sp.getString("username", "") ?: ""
            val p = sp.getString("password", "") ?: ""
            return if (u.isNotBlank() && p.isNotBlank()) listOf(Account(u, p)) else emptyList()
        }
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val u = o.optString("username")
                val p = o.optString("password")
                if (u.isNotBlank() && p.isNotBlank()) Account(u, p) else null
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeAccounts(list: List<Account>): String {
        val arr = JSONArray()
        for (a in list) {
            arr.put(JSONObject().put("username", a.username).put("password", a.password))
        }
        return arr.toString()
    }

    companion object {
        const val DEFAULT_PORTAL = "http://172.16.16.16:8090"
        private const val KEY_ACCOUNTS = "accounts"
    }
}
