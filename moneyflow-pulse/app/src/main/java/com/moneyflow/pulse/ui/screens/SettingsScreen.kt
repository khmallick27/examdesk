package com.moneyflow.pulse.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moneyflow.pulse.domain.BackupCodec
import com.moneyflow.pulse.domain.Periods
import com.moneyflow.pulse.notify.Notifier
import com.moneyflow.pulse.ui.FinanceViewModel
import com.moneyflow.pulse.ui.Reports
import com.moneyflow.pulse.ui.components.AppCard
import com.moneyflow.pulse.ui.components.ScreenPadding
import com.moneyflow.pulse.ui.theme.Fin
import com.moneyflow.pulse.ui.theme.Palettes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ExportKind { CSV_ALL, CSV_MONTH, CSV_FY, PDF_MONTH, PDF_LAST_MONTH, PDF_FY, JSON }

@Composable
fun SettingsScreen(vm: FinanceViewModel, nav: NavController) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsState()
    val pending by vm.pending.collectAsState()
    val scope = rememberCoroutineScope()
    var exportKind by remember { mutableStateOf(ExportKind.CSV_ALL) }
    var backupPassword by remember { mutableStateOf("") }
    var askBackupPassword by remember { mutableStateOf(false) }
    var restoreText by remember { mutableStateOf<String?>(null) }
    var confirmWipe by remember { mutableStateOf(false) }
    var notifGranted by remember { mutableIntStateOf(0) }
    val notifier = remember { Notifier(ctx) }
    val now = System.currentTimeMillis()

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> notifGranted++; vm.say(if (ok) "Notifications allowed" else "Notifications denied — alerts and reminders stay silent; you can enable them later in Android settings") }

    val createDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri)!!.use { out ->
                        when (exportKind) {
                            ExportKind.CSV_ALL -> out.write(vm.repo.exportCsv(null).toByteArray())
                            ExportKind.CSV_MONTH -> out.write(vm.repo.exportCsv(Periods.month(now)).toByteArray())
                            ExportKind.CSV_FY -> out.write(vm.repo.exportCsv(Periods.financialYear(now)).toByteArray())
                            ExportKind.JSON -> out.write(vm.repo.backupJson(backupPassword.ifBlank { null }).toByteArray())
                            else -> {
                                val (title, r) = when (exportKind) {
                                    ExportKind.PDF_LAST_MONTH -> "Monthly report" to Periods.month(now, -1)
                                    ExportKind.PDF_FY -> "Financial year report" to Periods.financialYear(now)
                                    else -> "Monthly report" to Periods.month(now)
                                }
                                Reports.writePdf(out, title, r, vm.txns.value, vm.accounts.value, vm.categories.value)
                            }
                        }
                    }
                }
                vm.say("Saved")
            } catch (e: Exception) { vm.say("Export failed: ${e.message}") }
            backupPassword = ""
        }
    }
    fun export(k: ExportKind) {
        exportKind = k
        val stamp = Periods.date(now).toString()
        createDoc.launch(when (k) {
            ExportKind.JSON -> "moneyflow-backup-$stamp.json"
            ExportKind.PDF_MONTH, ExportKind.PDF_LAST_MONTH, ExportKind.PDF_FY -> "moneyflow-report-$stamp.pdf"
            else -> "moneyflow-transactions-$stamp.csv"
        })
    }
    val openCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val text = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) } }
                val r = withContext(Dispatchers.IO) { vm.repo.importCsv(text) }
                vm.say("Imported ${r.added}, skipped ${r.duplicates} duplicate(s)" + if (r.errors.isNotEmpty()) ", ${r.errors.size} unreadable row(s): ${r.errors.first()}" else "")
            } catch (e: Exception) { vm.say("Import failed: ${e.message}") }
        }
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch { restoreText = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) } } }
    }

    LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("Settings", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 8.dp)) }

        item {
            Group("🎨 Appearance") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEachIndexed { i, (k, l) ->
                        SegmentedButton(s.theme == k, { vm.updateSettings { it.copy(theme = k) } }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(l) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Colour theme", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Palettes.forEachIndexed { i, p ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { vm.updateSettings { it.copy(palette = i) } }) {
                            Box(Modifier.size(44.dp).clip(CircleShape).background(p.gradient).then(if (s.palette == i) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier))
                            Text(p.name.substringBefore(' '), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        item {
            Group("⚡ Automatic detection") {
                Nav("Payment notification detection", if (s.autoDetect) "On · ${s.enabledApps.size} app(s) · ${if (s.detectMode == "AUTO") "Automatic save" else "Review first"}" else "Off") { nav.navigate("autodetect") }
                HorizontalDivider()
                Nav("Review inbox", if (pending.isEmpty()) "Nothing waiting" else "${pending.size} waiting for approval") { nav.navigate("review") }
            }
        }
        item {
            Group("🗂 Money setup") {
                Nav("Accounts", "Cash, banks, UPI, wallet, credit card · rename & opening balances") { nav.navigate("accounts") }
                HorizontalDivider()
                Nav("Categories", "Add, edit and nest categories") { nav.navigate("categories") }
                HorizontalDivider()
                Text("Voice entry language", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("en-IN" to "English", "hi-IN" to "हिन्दी", "bn-IN" to "বাংলা").forEachIndexed { i, (k, l) ->
                        SegmentedButton(s.voiceLanguage == k, { vm.updateSettings { it.copy(voiceLanguage = k) } }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(l) }
                    }
                }
            }
        }
        item {
            Group("🔔 Notifications") {
                notifGranted.let { }
                if (!notifier.canPost()) {
                    Text("Notification permission is off, so budget alerts and reminders can't be shown.", style = MaterialTheme.typography.bodySmall, color = Fin.warn)
                    TextButton(onClick = { if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Allow notifications") }
                }
                Toggle("Budget alerts (50%, 80%, 100%)", s.budgetAlerts) { v -> vm.updateSettings { it.copy(budgetAlerts = v) } }
                Toggle("Bill, recurring & goal reminders", s.reminders) { v -> vm.updateSettings { it.copy(reminders = v) } }
            }
        }
        item {
            val canLock = BiometricManager.from(ctx).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
            Group("🔒 Security & privacy") {
                Toggle("App lock (fingerprint / face / screen lock)", s.appLock, enabled = canLock || s.appLock) { v -> vm.updateSettings { it.copy(appLock = v) } }
                if (!canLock) Text("Set up a screen lock on your phone to use App lock.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("With App lock on, screenshots and the recent-apps preview are blocked. All data stays on this phone in the app's private storage (encrypted at rest by Android). No account, no cloud, no ads, no analytics or tracking SDKs. SMS is read only if you switch on bank-SMS detection, and only bank alerts are processed.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        }
        item {
            Group("📤 Export & reports") {
                Nav("CSV — all transactions", "Excel-compatible") { export(ExportKind.CSV_ALL) }
                Nav("CSV — this month", "") { export(ExportKind.CSV_MONTH) }
                Nav("CSV — this financial year", "April–March") { export(ExportKind.CSV_FY) }
                HorizontalDivider()
                Nav("PDF report — this month", "") { export(ExportKind.PDF_MONTH) }
                Nav("PDF report — last month", "") { export(ExportKind.PDF_LAST_MONTH) }
                Nav("PDF report — financial year", "") { export(ExportKind.PDF_FY) }
            }
        }
        item {
            Group("💾 Backup & import") {
                Nav("Back up everything (JSON)", "Optionally password-encrypted (AES-256)") { askBackupPassword = true }
                Nav("Restore from backup", "Replaces current data") { openBackup.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) }
                Nav("Import transactions from CSV", "Duplicates are skipped automatically") { openCsv.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "*/*")) }
                HorizontalDivider()
                Nav("Delete all data", "Permanently erase everything on this phone", Fin.danger) { confirmWipe = true }
            }
        }
        item {
            Text("MoneyFlow Pulse 2.1 · made for India 🇮🇳 · ₹ amounts are stored to the paisa", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
        }
    }

    if (askBackupPassword) AlertDialog(onDismissRequest = { askBackupPassword = false }, title = { Text("Back up") }, text = {
        Column {
            Text("Leave empty for a plain JSON file, or set a password to encrypt it. A forgotten password cannot be recovered.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(backupPassword, { backupPassword = it }, label = { Text("Password (optional)") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        }
    }, confirmButton = { TextButton(onClick = { askBackupPassword = false; export(ExportKind.JSON) }) { Text("Choose file") } },
        dismissButton = { TextButton(onClick = { askBackupPassword = false; backupPassword = "" }) { Text("Cancel") } })

    restoreText?.let { text ->
        val encrypted = remember(text) { BackupCodec.isEncrypted(text) }
        var pw by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { restoreText = null }, title = { Text("Restore backup?") }, text = {
            Column {
                Text("This replaces ALL current transactions, accounts, categories, budgets, goals and recurring items with the backup's contents.")
                if (encrypted) { Spacer(Modifier.height(8.dp)); OutlinedTextField(pw, { pw = it }, label = { Text("Backup password") }, singleLine = true, visualTransformation = PasswordVisualTransformation()) }
            }
        }, confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    try { withContext(Dispatchers.IO) { vm.repo.restore(text, pw) }; vm.say("Backup restored") } catch (e: Exception) { vm.say("Restore failed: ${e.message}") }
                    restoreText = null
                }
            }) { Text("Restore", color = Fin.danger) }
        }, dismissButton = { TextButton(onClick = { restoreText = null }) { Text("Cancel") } })
    }

    if (confirmWipe) {
        var typed by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { confirmWipe = false }, title = { Text("Delete all data?") }, text = {
            Column { Text("Type DELETE to permanently erase all records. Consider a backup first."); OutlinedTextField(typed, { typed = it }, singleLine = true) }
        }, confirmButton = { TextButton(enabled = typed == "DELETE", onClick = { vm.deleteAll(); confirmWipe = false }) { Text("Delete everything", color = Fin.danger) } },
            dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Cancel") } })
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun Nav(title: String, sub: String, color: Color = Color.Unspecified, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = color)
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(4.dp))
    }
}

@Composable
private fun Toggle(title: String, value: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(value, onChange, enabled = enabled)
    }
}
