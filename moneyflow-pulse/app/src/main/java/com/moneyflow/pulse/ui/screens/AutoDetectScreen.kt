package com.moneyflow.pulse.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import com.moneyflow.pulse.domain.Money
import com.moneyflow.pulse.domain.NotificationParser
import com.moneyflow.pulse.domain.SupportedApps
import com.moneyflow.pulse.ui.FinanceViewModel
import com.moneyflow.pulse.ui.components.AppCard
import com.moneyflow.pulse.ui.components.Pill
import com.moneyflow.pulse.ui.components.ScreenPadding
import com.moneyflow.pulse.ui.theme.Fin
import com.moneyflow.pulse.ui.theme.LocalPalette

@Composable
fun AutoDetectScreen(vm: FinanceViewModel, nav: NavController) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsState()
    var access by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current
    // Re-check after the user returns from Android settings.
    LaunchedEffect(Unit) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { access = ctx.packageName in NotificationManagerCompat.getEnabledListenerPackages(ctx) } }
    val installed = remember { SupportedApps.all.associate { a -> a.pkg to runCatching { ctx.packageManager.getPackageInfo(a.pkg, 0); true }.getOrDefault(false) } }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var sample by rememberSaveable { mutableStateOf("") }

    Column {
        TopBar("Automatic UPI detection", nav, "Opt-in · on-device only")
        LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Detect payments from notifications", style = MaterialTheme.typography.titleMedium)
                            Text(if (s.autoDetect) "On" else "Off", color = if (s.autoDetect) Fin.income else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(s.autoDetect, { on -> vm.updateSettings { it.copy(autoDetect = on) } })
                    }
                }
            }
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Notification access", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Pill(if (access) "Granted" else "Not granted", if (access) Fin.income else Fin.danger)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Android only lets an app read notifications after you allow it in system settings. MoneyFlow Pulse reads notifications only from the apps you switch on below, extracts amount/payee/reference, and discards everything else immediately. Nothing leaves your phone.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }, colors = ButtonDefaults.buttonColors(containerColor = LocalPalette.current.primary), modifier = Modifier.fillMaxWidth()) {
                        Text(if (access) "Manage notification access" else "Grant notification access")
                    }
                    if (!access && Build.VERSION.SDK_INT >= 33) {
                        Spacer(Modifier.height(8.dp))
                        Text("Can't switch it on (greyed out / “Restricted setting”)? Android 13+ blocks this for apps installed from an APK. Open App info → ⋮ (top-right) → “Allow restricted settings”, then try again.",
                            style = MaterialTheme.typography.bodySmall, color = Fin.warn)
                        OutlinedButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) }, modifier = Modifier.fillMaxWidth()) { Text("Open App info") }
                    }
                }
            }
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Text("When a payment is detected", style = MaterialTheme.typography.titleMedium)
                    listOf(
                        "AUTO" to ("Automatic Save" to "Saves high-confidence (≥${NotificationParser.AUTO_SAVE_CONFIDENCE}%) successful payments directly. Anything uncertain, pending or possibly duplicate still goes to the review inbox."),
                        "REVIEW" to ("Review First" to "Every detected payment waits in the review inbox until you approve it."),
                    ).forEach { (k, v) ->
                        Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(top = 8.dp)) {
                            RadioButton(s.detectMode == k, { vm.updateSettings { it.copy(detectMode = k) } })
                            Column { Text(v.first, fontWeight = FontWeight.SemiBold); Text(v.second, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                    if (s.ignoredFailed > 0) Text("${s.ignoredFailed} failed/declined payment notification(s) were ignored.", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
                }
            }
            item { Text("Apps to monitor", style = MaterialTheme.typography.titleLarge) }
            val visible = SupportedApps.all.filter { showAll || installed[it.pkg] == true || it.pkg in s.enabledApps }
            if (visible.isEmpty()) item { Text("None of the supported payment or banking apps were found on this phone.", style = MaterialTheme.typography.bodyMedium) }
            items(visible, key = { it.pkg }) { a ->
                AppCard(Modifier.fillMaxWidth(), padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.label, style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Pill(a.kind, LocalPalette.current.primary)
                                Pill(if (installed[a.pkg] == true) "Installed" else "Not installed", if (installed[a.pkg] == true) Fin.income else Fin.catColor(15))
                            }
                        }
                        Switch(a.pkg in s.enabledApps, { on -> vm.updateSettings { st -> st.copy(enabledApps = if (on) st.enabledApps + a.pkg else st.enabledApps - a.pkg) } })
                    }
                    if (a.note.isNotEmpty()) Text(a.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
            }
            item { OutlinedButton(onClick = { showAll = !showAll }, Modifier.fillMaxWidth()) { Text(if (showAll) "Show installed apps only" else "Show all supported apps") } }
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Text("Test the detector", style = MaterialTheme.typography.titleMedium)
                    Text("Paste or type a payment notification to see exactly how it would be read. Nothing is saved.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(sample, { sample = it }, placeholder = { Text("e.g. Paid ₹250 to Swiggy. UPI Ref 412345678901") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(), minLines = 2)
                    if (sample.isNotBlank()) {
                        val d = NotificationParser.parse("Test", "UPI", "", sample)
                        Spacer(Modifier.height(8.dp))
                        if (d == null) Text("Not a transaction — would be ignored (no amount, a promotion/reminder/request, or an OTP).", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else {
                            Text("${d.type} · ${Money.format(d.amount)} · ${d.status} · confidence ${d.confidence}%", fontWeight = FontWeight.Bold, color = Fin.typeColor(d.type))
                            if (d.merchant.isNotBlank()) Text("Payee/payer: ${d.merchant}")
                            if (d.referenceId.isNotBlank()) Text("Reference: ${d.referenceId}")
                            Text(d.explanation, style = MaterialTheme.typography.bodySmall)
                            Text(if (d.status == "SUCCESS" && d.confidence >= NotificationParser.AUTO_SAVE_CONFIDENCE && d.type != "TRANSFER") "→ Would be auto-saved in Automatic mode" else "→ Would go to the review inbox",
                                style = MaterialTheme.typography.labelMedium, color = LocalPalette.current.primary)
                        }
                    }
                }
            }
            item {
                Text("Limitations: PhonePe, Google Pay, Paytm and banks do not offer public APIs for your personal transaction history, so this feature works only from the notifications those apps show. If a notification is disabled, dismissed by the app before Android delivers it, or worded unusually, the payment will not be detected — use manual or voice entry, or import a CSV statement. UPI PINs, OTPs and passwords are never requested, read or stored; notifications containing OTPs are skipped.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(1.dp))
            }
        }
    }
}
