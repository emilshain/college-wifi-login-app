package io.github.emilshain.collegewifi

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)

        val notifPermission = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { }

        setContent {
            MaterialTheme {
                Screen(
                    prefs = prefs,
                    onRequestNotifications = {
                        if (Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                            PackageManager.PERMISSION_GRANTED
                        ) {
                            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun Screen(prefs: Prefs, onRequestNotifications: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var portal by remember { mutableStateOf(prefs.portal) }
    var username by remember { mutableStateOf(prefs.username) }
    var password by remember { mutableStateOf(prefs.password) }
    var enabled by remember { mutableStateOf(prefs.enabled) }
    var status by remember { mutableStateOf(prefs.lastStatus) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }

    fun persist() {
        prefs.portal = portal
        prefs.username = username
        prefs.password = password
        prefs.enabled = enabled
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("College WiFi Login", style = MaterialTheme.typography.headlineSmall)
        Text("Logs in automatically when you connect to the campus portal.", style = MaterialTheme.typography.bodySmall)

        OutlinedTextField(
            value = portal,
            onValueChange = { portal = it },
            label = { Text("Portal address") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Username") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth()
        )

        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Switch(
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    persist()
                    if (it) {
                        onRequestNotifications()
                        LoginService.start(context)
                    } else {
                        LoginService.stop(context)
                    }
                }
            )
            Spacer(Modifier.width(8.dp))
            Text(if (enabled) "Auto-login on (background service running)" else "Auto-login off")
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                persist()
                saved = true
            }) { Text(if (saved) "Saved" else "Save") }

            OutlinedButton(
                enabled = !testing && username.isNotBlank() && password.isNotBlank(),
                onClick = {
                    testing = true
                    testResult = null
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            val base = portal.trimEnd('/')
                            when {
                                PortalClient.hasInternet() -> "Already online; nothing to do."
                                !PortalClient.portalReachable(base) -> "Portal not reachable at $base"
                                else -> {
                                    val r = PortalClient.login(base, username, password)
                                    if (r.ok) "Login sent: ${r.message}" else "Login failed: ${r.message}"
                                }
                            }
                        }
                        testResult = res
                        prefs.lastStatus = res
                        status = res
                        testing = false
                    }
                }
            ) { Text(if (testing) "Testing..." else "Test login now") }
        }

        if (testResult != null) {
            Text("Test result: $testResult", style = MaterialTheme.typography.bodyMedium)
        }
        HorizontalDivider()
        Text("Last status", style = MaterialTheme.typography.titleMedium)
        Text(status, style = MaterialTheme.typography.bodySmall)
        Text(
            "Note: the portal address is not unique to your college. Only enable this on networks you trust.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
