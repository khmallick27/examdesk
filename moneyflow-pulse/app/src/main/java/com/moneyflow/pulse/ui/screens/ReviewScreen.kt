package com.moneyflow.pulse.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moneyflow.pulse.data.PendingDetection
import com.moneyflow.pulse.data.TxType
import com.moneyflow.pulse.data.Txn
import com.moneyflow.pulse.domain.Money
import com.moneyflow.pulse.domain.Periods
import com.moneyflow.pulse.ui.FinanceViewModel
import com.moneyflow.pulse.ui.components.AppCard
import com.moneyflow.pulse.ui.components.EmojiBadge
import com.moneyflow.pulse.ui.components.EmptyState
import com.moneyflow.pulse.ui.components.Pill
import com.moneyflow.pulse.ui.components.ProgressBar
import com.moneyflow.pulse.ui.components.ScreenPadding
import com.moneyflow.pulse.ui.theme.Fin
import com.moneyflow.pulse.ui.theme.LocalPalette
import kotlinx.coroutines.launch

@Composable
fun TopBar(title: String, nav: NavController, sub: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        Column {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            if (sub != null) Text(sub, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ReviewScreen(vm: FinanceViewModel, nav: NavController, onEdit: (PendingDetection, Txn) -> Unit) {
    val pending by vm.pending.collectAsState()
    val scope = rememberCoroutineScope()
    Column {
        TopBar("Review inbox", nav, "Detected from bank SMS and payment notifications")
        LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val ready = pending.count { it.type != TxType.TRANSFER }
            if (ready > 1) item {
                Button(onClick = { vm.approveAll() }, colors = ButtonDefaults.buttonColors(containerColor = LocalPalette.current.primary), modifier = Modifier.fillMaxWidth()) {
                    Text("Approve all $ready", fontWeight = FontWeight.Bold)
                }
            }
            if (pending.isEmpty()) item { EmptyState("📥", "All caught up", "Detected payments that need your approval appear here. Nothing is added to your records until you approve it.") }
            items(pending, key = { it.id }) { p ->
                var expanded by remember { mutableStateOf(false) }
                val c = Fin.typeColor(p.type)
                AppCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EmojiBadge(when (p.type) { TxType.INCOME -> "⬇️"; TxType.REFUND -> "↩️"; TxType.TRANSFER -> "🔁"; else -> "⬆️" }, c)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.merchant.ifBlank { "Unknown payee" }, style = MaterialTheme.typography.titleMedium)
                            Text("${p.sourceApp} · ${Periods.fmtDay(p.timestamp)} ${Periods.fmtTime(p.timestamp)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Money.format(p.amount), color = c, style = MaterialTheme.typography.titleLarge)
                            Text(p.type.lowercase().replaceFirstChar { it.uppercase() }, color = c, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Confidence ${p.confidence}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(120.dp))
                        ProgressBar(p.confidence / 100f, if (p.confidence >= 75) Fin.income else Fin.warn, Modifier.weight(1f), 8.dp)
                    }
                    if (p.status == "PENDING") { Spacer(Modifier.height(6.dp)); Pill("⏳ Payment still pending at the bank", Fin.warn) }
                    if (p.referenceId.isNotBlank()) Text("Ref: ${p.referenceId}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
                    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide why ▲" else "Why this classification? ▼") }
                    if (expanded) {
                        Text(p.explanation, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(6.dp))
                        Text("Notification: ${p.snippet}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { vm.reject(p) }) { Text("Dismiss", color = Fin.danger) }
                        Spacer(Modifier.weight(1f))
                        OutlinedButton(onClick = { scope.launch { onEdit(p, vm.pendingAsTxn(p)) } }) { Text("Edit") }
                        Button(onClick = { vm.quickApprove(p) }, enabled = p.type != TxType.TRANSFER, colors = ButtonDefaults.buttonColors(containerColor = LocalPalette.current.primary)) { Text("Approve", fontWeight = FontWeight.Bold) }
                    }
                    if (p.type == TxType.TRANSFER) Text("Transfers need a destination account — use Edit.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
