package io.github.emilshain.collegewifi

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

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

    var username: String
        get() = sp.getString("username", "") ?: ""
        set(v) = sp.edit().putString("username", v.trim()).apply()

    var password: String
        get() = sp.getString("password", "") ?: ""
        set(v) = sp.edit().putString("password", v).apply()

    var enabled: Boolean
        get() = sp.getBoolean("enabled", false)
        set(v) = sp.edit().putBoolean("enabled", v).apply()

    var lastStatus: String
        get() = sp.getString("status", "Not run yet") ?: "Not run yet"
        set(v) = sp.edit().putString("status", v).apply()

    fun isConfigured() = username.isNotBlank() && password.isNotBlank()

    companion object {
        const val DEFAULT_PORTAL = "http://172.16.16.16:8090"
    }
}
