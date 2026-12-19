package io.github.emilshain.collegewifi

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
        if (prefs.enabled) {
            LoginService.start(this, check = true)
            LoginWorker.ensurePeriodic(this)
            LoginWorker.enqueueConnectedWork(this)
        }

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
    val context = LocalContext.current
    var portal by remember { mutableStateOf(prefs.portal) }
    var accounts by remember { mutableStateOf(prefs.accounts) }
    var enabled by remember { mutableStateOf(prefs.enabled) }
    var status by remember { mutableStateOf(prefs.lastStatus) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }
    var editIndex by remember { mutableStateOf(-1) }
    var formUser by remember { mutableStateOf("") }
    var formPass by remember { mutableStateOf("") }
    var showAllAccounts by remember { mutableStateOf(false) }

    fun persist() {
        prefs.portal = portal
        prefs.accounts = accounts
        prefs.enabled = enabled
    }

    fun mergeImported(imported: List<Account>): Int {
        val known = accounts.map { it.username }.toMutableSet()
        val added = imported.filter { known.add(it.username) }
        if (added.isNotEmpty()) {
            accounts = accounts + added
            persist()
        }
        return added.size
    }

    fun showMessage(msg: String) {
        testResult = msg
        status = msg
        prefs.lastStatus = msg
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            val msg = try {
                val text = Csv.encode(accounts)
                val out = context.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Cannot open file")
                out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                "Exported ${accounts.size} account(s)"
            } catch (e: Exception) {
                "Export failed: ${e.message ?: "file error"}"
            }
            showMessage(msg)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val msg = try {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Cannot open file")
                val text = input.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val imported = Csv.parse(text)
                if (imported.isEmpty()) "Import failed: no accounts found"
                else "Imported ${mergeImported(imported)} new account(s)"
            } catch (e: Exception) {
                "Import failed: ${e.message ?: "file error"}"
            }
            showMessage(msg)
        }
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

        Text("Accounts (main first, then backups)", style = MaterialTheme.typography.titleMedium)
        if (accounts.isEmpty()) {
            Text("No account saved yet.", style = MaterialTheme.typography.bodySmall)
        }
        val visibleIndices = if (showAllAccounts) accounts.indices.toList() else accounts.indices.take(3)
        visibleIndices.forEach { i ->
            val acc = accounts[i]
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "${if (i == 0) "Main" else "Backup $i"}: ${acc.username}",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium
                )
                TextButton(onClick = {
                    editIndex = i
                    formUser = acc.username
                    formPass = acc.password
                }) { Text("Edit") }
                TextButton(onClick = {
                    accounts = accounts.filterIndexed { idx, _ -> idx != i }
                    if (editIndex == i) {
                        editIndex = -1
                        formUser = ""
                        formPass = ""
                    }
                    persist()
                }) { Text("Remove") }
            }
        }
        if (accounts.size > 3) {
            TextButton(onClick = { showAllAccounts = !showAllAccounts }) {
                Text(if (showAllAccounts) "View less" else "View more (${accounts.size - 3} more)")
            }
        }

        OutlinedTextField(
            value = formUser,
            onValueChange = { formUser = it },
            label = { Text(if (editIndex >= 0) "Edit username" else "New username") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = formPass,
            onValueChange = { formPass = it },
            label = { Text(if (editIndex >= 0) "Edit password" else "New password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = formUser.isNotBlank() && formPass.isNotBlank(),
                onClick = {
                    val u = formUser.trim()
                    val p = formPass
                    accounts = if (editIndex in accounts.indices) {
                        accounts.toMutableList().also { it[editIndex] = Account(u, p) }
                    } else {
                        accounts + Account(u, p)
                    }
                    editIndex = -1
                    formUser = ""
                    formPass = ""
                    persist()
                }
            ) { Text(if (editIndex >= 0) "Update account" else "Add account") }

            if (editIndex >= 0) {
                TextButton(onClick = {
                    editIndex = -1
                    formUser = ""
                    formPass = ""
                }) { Text("Cancel") }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) {
                Text("Import CSV")
            }
            OutlinedButton(onClick = { exportLauncher.launch("college-wifi-accounts.csv") }) {
                Text("Export CSV")
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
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
            Text(if (enabled) "Auto-login on" else "Auto-login off")
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                persist()
                saved = true
            }) { Text(if (saved) "Saved" else "Save") }

            OutlinedButton(
                enabled = !testing && accounts.isNotEmpty(),
                onClick = {
                    testing = true
                    testResult = null
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            val base = portal.trimEnd('/')
                            val network = PortalClient.wifiNetwork(context)
                            when {
                                PortalClient.hasInternet(network) -> "Already online; nothing to do."
                                !PortalClient.portalReachable(base, network) -> "Portal not reachable at $base"
                                else -> {
                                    val r = PortalClient.loginFirst(base, accounts, network)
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
