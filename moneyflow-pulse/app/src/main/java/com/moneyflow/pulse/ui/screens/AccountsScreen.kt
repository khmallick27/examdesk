package com.moneyflow.pulse.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moneyflow.pulse.data.Account
import com.moneyflow.pulse.domain.Money
import com.moneyflow.pulse.domain.Stats
import com.moneyflow.pulse.ui.FinanceViewModel
import com.moneyflow.pulse.ui.components.AppCard
import com.moneyflow.pulse.ui.components.ChipRow
import com.moneyflow.pulse.ui.components.ConfirmDialog
import com.moneyflow.pulse.ui.components.EmojiBadge
import com.moneyflow.pulse.ui.components.Pill
import com.moneyflow.pulse.ui.components.ScreenPadding
import com.moneyflow.pulse.ui.theme.Fin

private val accountTypes = listOf("CASH" to "💵", "BANK" to "🏦", "UPI" to "📲", "WALLET" to "👛", "CREDIT_CARD" to "💳")
fun accountEmoji(type: String) = accountTypes.firstOrNull { it.first == type }?.second ?: "🏦"

@Composable
fun AccountsScreen(vm: FinanceViewModel, nav: NavController) {
    val accs by vm.accounts.collectAsState()
    val txns by vm.txns.collectAsState()
    val s by vm.settings.collectAsState()
    var edit by remember { mutableStateOf<Account?>(null) }
    val balances = Stats.accountBalances(accs, txns)
    Column {
        TopBar("Accounts", nav, "Total ${Money.format(Stats.totalBalance(accs, txns), false)}")
        LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("Accounts are where money sits (cash, bank, wallet). The payment method (UPI, card…) is recorded separately, so a UPI payment from Bank Account 1 is counted once. Balances are calculated only from what you record here — there is no bank synchronisation.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(accs.filter { !it.archived }, key = { it.id }) { a ->
                AppCard(Modifier.fillMaxWidth(), onClick = { edit = a }, padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EmojiBadge(accountEmoji(a.type), Fin.catColor(a.colorIndex))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.name, style = MaterialTheme.typography.titleMedium)
                            Text(a.type.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val b = balances[a.id] ?: 0
                        Text(Money.format(b), fontWeight = FontWeight.Bold, color = if (b < 0) Fin.expense else MaterialTheme.colorScheme.onSurface)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = s.defaultAccountId == a.id, onClick = { vm.updateSettings { it.copy(defaultAccountId = a.id) } })
                        Text("Default for new & detected entries", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            val archived = accs.filter { it.archived }
            if (archived.isNotEmpty()) item {
                Text("Archived", style = MaterialTheme.typography.titleMedium)
                archived.forEach { a -> Row(verticalAlignment = Alignment.CenterVertically) { Text("${a.name} · ${Money.format(balances[a.id] ?: 0)}", Modifier.weight(1f)); TextButton(onClick = { vm.saveAccount(a.copy(archived = false)) }) { Text("Restore") } } }
            }
            item { OutlinedButton(onClick = { edit = Account(name = "", type = "BANK", colorIndex = accs.size) }, Modifier.fillMaxWidth()) { Text("➕  Add account") } }
        }
    }
    edit?.let { a ->
        var name by remember(a) { mutableStateOf(a.name) }
        var type by remember(a) { mutableStateOf(a.type) }
        var opening by remember(a) { mutableStateOf(if (a.openingBalance != 0L) Money.toPlain(a.openingBalance) else "") }
        var del by remember(a) { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { edit = null }, title = { Text(if (a.id == 0L) "New account" else "Edit account") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ChipRow(accountTypes, accountTypes.first { it.first == type }, { "${it.second} ${it.first.replace('_', ' ').lowercase()}" }, { type = it.first })
                OutlinedTextField(opening, { s -> if (s.all { it.isDigit() || it == '.' || it == '-' }) opening = s }, label = { Text("Opening balance (₹, negative for card dues)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (a.id != 0L) TextButton(onClick = { del = true }) { Text("Delete / archive", color = Fin.danger) }
            }
        }, confirmButton = {
            TextButton(onClick = {
                if (name.isBlank()) return@TextButton vm.say("Enter a name")
                val neg = opening.trim().startsWith("-")
                val ob = Money.parse(opening.replace("-", ""))?.let { if (neg) -it else it } ?: 0
                vm.saveAccount(a.copy(name = name.trim(), type = type, openingBalance = ob)); edit = null
            }) { Text("Save") }
        }, dismissButton = { TextButton(onClick = { edit = null }) { Text("Cancel") } })
        if (del) ConfirmDialog("Remove ${a.name}?", "Accounts with transactions are archived (kept for history); empty accounts are deleted.", "Remove", onDismiss = { del = false }) { vm.deleteAccount(a); edit = null }
    }
}
