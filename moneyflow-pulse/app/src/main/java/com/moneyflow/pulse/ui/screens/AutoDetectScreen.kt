package com.moneyflow.pulse.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.moneyflow.pulse.BuildConfig
import com.moneyflow.pulse.domain.Periods
import com.moneyflow.pulse.notify.SmsInbox
import androidx.compose.foundation.layout.ColumnScope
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
    var smsOk by remember { mutableStateOf(false) }
    var batteryOk by remember { mutableStateOf(true) }
    var smsAsked by rememberSaveable { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current
    fun refresh() {
        access = ctx.packageName in NotificationManagerCompat.getEnabledListenerPackages(ctx)
        smsOk = SmsInbox.canRead(ctx) && ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
        batteryOk = ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
    }
    // Re-check every time the user comes back from Android settings.
    LaunchedEffect(Unit) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { refresh() } }
    val installed = remember { SupportedApps.all.associate { a -> a.pkg to runCatching { ctx.packageManager.getPackageInfo(a.pkg, 0); true }.getOrDefault(false) } }
    // Once notification access is on, watch every supported app that is installed unless the user already chose.
    LaunchedEffect(access) {
        if (access && s.enabledApps.isEmpty()) vm.updateSettings { st -> st.copy(autoDetect = true, enabledApps = installed.filterValues { it }.keys) }
    }
    val smsPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        smsAsked = true
        refresh()
        if (res.values.all { it }) { vm.updateSettings { it.copy(smsDetect = true, autoDetect = true) }; vm.scanSms() }
    }
    fun openAppInfo() = ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
    var showAll by rememberSaveable { mutableStateOf(false) }
    var sample by rememberSaveable { mutableStateOf("") }
    val sideloadLocked = Build.VERSION.SDK_INT >= 33 && (!access || (!smsOk && BuildConfig.SMS_ENABLED && Build.VERSION.SDK_INT >= 35))
    val firstStep = if (sideloadLocked) 2 else 1
    val laterStep = firstStep + (if (BuildConfig.SMS_ENABLED) 1 else 0)

    Column {
        TopBar("Automatic UPI detection", nav, "Opt-in · on-device only")
        LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Automatic detection", style = MaterialTheme.typography.titleMedium)
                            Text(if (s.autoDetect) "On" else "Off", color = if (s.autoDetect) Fin.income else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(s.autoDetect, { on -> vm.updateSettings { it.copy(autoDetect = on) } })
                    }
                    Spacer(Modifier.height(8.dp))
                    if (BuildConfig.SMS_ENABLED) StatusLine("Bank SMS reader", s.smsDetect && smsOk, if (s.smsDetect && smsOk) "Working — covers payments from every UPI app" else "Off")
                    StatusLine("Notification reader", access, if (access) (if (s.listenerConnectedAt > 0) "Connected ${Periods.fmtDay(s.listenerConnectedAt)} ${Periods.fmtTime(s.listenerConnectedAt)}" else "Allowed") else "Not allowed")
                    if (s.lastSeenAt > 0) Text("Last payment-app notification: ${s.lastSeenApp}, ${Periods.fmtDay(s.lastSeenAt)} ${Periods.fmtTime(s.lastSeenAt)}",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item { Text("Set up", style = MaterialTheme.typography.titleLarge) }
            if (sideloadLocked) item {
                Step("1", "Unlock restricted settings", false, Fin.warn) {
                    Text("Android ${Build.VERSION.RELEASE} blocks Notification access${if (Build.VERSION.SDK_INT >= 35 && BuildConfig.SMS_ENABLED) " and SMS permission" else ""} for apps installed from an APK file, so the switches look greyed out. Unlock it once:",
                        style = MaterialTheme.typography.bodySmall)
                    Text("a) Tap “Allow notification access” below and try the switch — Android shows “Restricted setting”. Tap OK.\n" +
                        "b) Tap Open App info → ⋮ (top-right; on Xiaomi/Samsung it may be at the bottom) → Allow restricted settings → confirm with your screen lock.\n" +
                        "c) Come back here and finish the steps below.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                    OutlinedButton(onClick = ::openAppInfo, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Open App info") }
                }
            }
            if (BuildConfig.SMS_ENABLED) item {
                Step("$firstStep", "Read bank SMS (recommended)", s.smsDetect && smsOk, Fin.income) {
                    Text("Your bank texts you for every UPI payment, whichever app you used — PhonePe, Google Pay, Paytm, BHIM, CRED or a bank app. Reading those alerts is the most complete and reliable way to record everything automatically. Only messages from bank-style senders (like AX-HDFCBK) are read; messages from people, OTPs and offers are skipped and never stored.",
                        style = MaterialTheme.typography.bodySmall)
                    if (!smsOk) {
                        Button(onClick = { smsPerm.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)) },
                            colors = ButtonDefaults.buttonColors(containerColor = LocalPalette.current.primary), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            Text("Allow SMS & import last ${SmsInbox.SCAN_DAYS} days")
                        }
                        if (smsAsked) {
                            Text("Nothing happened or it was refused? Open App info → Permissions → SMS → Allow${if (Build.VERSION.SDK_INT >= 35) " (after step 1)" else ""}, then come back.",
                                style = MaterialTheme.typography.bodySmall, color = Fin.warn, modifier = Modifier.padding(top = 6.dp))
                            OutlinedButton(onClick = ::openAppInfo, modifier = Modifier.fillMaxWidth()) { Text("Open App info") }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                            Text("Bank SMS detection", Modifier.weight(1f))
                            Switch(s.smsDetect, { on -> vm.updateSettings { it.copy(smsDetect = on, autoDetect = it.autoDetect || on) }; if (on) vm.scanSms() })
                        }
                        OutlinedButton(onClick = { vm.scanSms() }, modifier = Modifier.fillMaxWidth()) { Text("Scan SMS inbox now") }
                    }
                }
            }
            item {
                Step("$laterStep", "Allow notification access", access, LocalPalette.current.primary) {
                    Text("Adds details SMS may not have (merchant names shown by the payment app) and catches wallet payments that send no SMS. Only switched-on apps are read.",
                        style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }, colors = ButtonDefaults.buttonColors(containerColor = LocalPalette.current.primary),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(if (access) "Manage notification access" else "Allow notification access") }
                }
            }
            item {
                Step("${laterStep + 1}", "Keep it running (optional)", batteryOk, Fin.catColor(6)) {
                    Text("Some phones (Xiaomi, Oppo, Vivo, Realme, Samsung) stop background readers to save battery. Set MoneyFlow Pulse to “Don't optimise / Unrestricted”.",
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Open battery settings") }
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
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Read payment notifications from all apps", style = MaterialTheme.typography.titleMedium)
                            Text("Also covers apps not listed below (Slice, Jupiter, Fi, Amazon, any bank). Chat apps like WhatsApp are never read. Payments from unlisted apps need stronger evidence to auto-save.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(s.allApps, { on -> vm.updateSettings { it.copy(allApps = on) } })
                    }
                    if (!s.allApps) OutlinedButton(onClick = { vm.updateSettings { st -> st.copy(enabledApps = st.enabledApps + installed.filterValues { it }.keys) } },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Turn on all installed payment & bank apps") }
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
                Text("Limitations: PhonePe, Google Pay, Paytm and banks offer no public API for your transaction history, so detection works from bank SMS alerts and the notifications these apps show. A payment is missed only if neither arrives or the wording is unusual — use manual or voice entry, or import a CSV statement, for those. UPI PINs, OTPs and passwords are never requested, read or stored; messages containing OTPs are skipped, and nothing leaves your phone.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(1.dp))
            }
        }
    }
}

@Composable
private fun StatusLine(label: String, ok: Boolean, detail: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Text(if (ok) "✅" else "⭕", modifier = Modifier.width(28.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(150.dp))
        Text(detail, style = MaterialTheme.typography.labelMedium, color = if (ok) Fin.income else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Step(n: String, title: String, done: Boolean, color: androidx.compose.ui.graphics.Color, body: @Composable ColumnScope.() -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(if (done) "✓" else n, if (done) Fin.income else color)
            Spacer(Modifier.width(10.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (done) Text("Done", color = Fin.income, style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.height(6.dp))
        body()
    }
}
