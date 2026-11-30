package com.moneyflow.pulse.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.moneyflow.pulse.data.Txn
import com.moneyflow.pulse.domain.Money
import com.moneyflow.pulse.ui.FinanceViewModel
import com.moneyflow.pulse.ui.components.AnimatedMoney
import com.moneyflow.pulse.ui.components.AppCard
import com.moneyflow.pulse.ui.components.EmojiBadge
import com.moneyflow.pulse.ui.components.EmptyState
import com.moneyflow.pulse.ui.components.GradientCard
import com.moneyflow.pulse.ui.components.ScreenPadding
import com.moneyflow.pulse.ui.components.SectionHeader
import com.moneyflow.pulse.ui.components.TxnRow
import com.moneyflow.pulse.ui.theme.Fin
import com.moneyflow.pulse.ui.theme.LocalPalette
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun HomeScreen(vm: FinanceViewModel, nav: NavController, onEdit: (Txn) -> Unit, onVoice: () -> Unit, onAdd: () -> Unit) {
    val d by vm.dashboard.collectAsState()
    val txns by vm.txns.collectAsState()
    val cats by vm.categories.collectAsState()
    val accs by vm.accounts.collectAsState()
    val pending by vm.pending.collectAsState()
    val insights by vm.insights.collectAsState()
    val s by vm.settings.collectAsState()
    var hidden by rememberSaveable { mutableStateOf(false) }
    val catMap = cats.associateBy { it.id }
    val accMap = accs.associateBy { it.id }

    LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            val h = LocalTime.now().hour
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(when { h < 12 -> "Good morning 🌅"; h < 17 -> "Good afternoon ☀️"; else -> "Good evening 🌙" }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("MoneyFlow Pulse", style = MaterialTheme.typography.headlineMedium)
                }
                IconButton(onClick = { hidden = !hidden }) { Icon(if (hidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "Hide amounts") }
            }
        }
        item {
            GradientCard(Modifier.fillMaxWidth()) {
                Text("Total tracked balance", color = Color.White.copy(.85f), style = MaterialTheme.typography.labelLarge)
                AnimatedMoney(d?.balance ?: 0, MaterialTheme.typography.displaySmall, Color.White, hidden)
                Text("Calculated from your recorded transactions and opening balances", color = Color.White.copy(.7f), style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HeroStat("Income", d?.month?.income ?: 0, hidden, Modifier.weight(1f))
                    HeroStat("Spent", d?.month?.netExpense ?: 0, hidden, Modifier.weight(1f))
                    HeroStat("Saved", d?.month?.savings ?: 0, hidden, Modifier.weight(1f))
                }
            }
        }
        if (pending.isNotEmpty()) item {
            AppCard(Modifier.fillMaxWidth(), onClick = { nav.navigate("review") }, padding = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EmojiBadge("⚡", LocalPalette.current.secondary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${pending.size} detected payment${if (pending.size > 1) "s" else ""} to review", style = MaterialTheme.typography.titleMedium)
                        Text("From your payment-app notifications", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("Review ›", color = LocalPalette.current.primary, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile("☀️", "Today", Money.format(d?.today ?: 0, false), "spent", Fin.catColor(2), hidden, Modifier.weight(1f))
                StatTile("📅", "This week", Money.format(d?.week ?: 0, false), "spent", Fin.catColor(6), hidden, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val pct = d?.month?.savingsPct ?: 0.0
                StatTile("🌱", "Savings rate", if ((d?.month?.income ?: 0) > 0) "${pct.roundToInt()}%" else "—", "of income this month", Fin.income, false, Modifier.weight(1f))
                val ch = d?.expenseChangePct
                StatTile(if (ch != null && ch > 0) "📈" else "📉", "vs last month", ch?.let { (if (it > 0) "+" else "−") + "${abs(it).roundToInt()}%" } ?: "—",
                    "spending (${Money.compact(d?.prevMonth?.netExpense ?: 0)} last month)", if (ch != null && ch > 0) Fin.expense else Fin.income, false, Modifier.weight(1f))
            }
        }
        d?.topCategory?.let { top ->
            item {
                AppCard(Modifier.fillMaxWidth(), onClick = { nav.navigate("analytics") }, padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EmojiBadge(top.emoji, Fin.catColor(top.colorIndex), 52.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Highest spending this month", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(top.label, style = MaterialTheme.typography.titleLarge)
                        }
                        Text(if (hidden) "••••" else Money.format(top.value, false), style = MaterialTheme.typography.titleLarge, color = Fin.catColor(top.colorIndex))
                    }
                }
            }
        }
        if (insights.isNotEmpty()) {
            item { SectionHeader("Smart insights") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(insights) { ins ->
                        val c = when (ins.tone) { -1 -> Fin.expense; 1 -> Fin.income; else -> LocalPalette.current.primary }
                        Box(Modifier.width(240.dp).height(120.dp).clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(c.copy(.22f), c.copy(.06f)))).padding(16.dp)) {
                            Column {
                                Text(ins.emoji, fontSize = 26.sp)
                                Spacer(Modifier.height(6.dp))
                                Text(ins.text, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
        item { SectionHeader("Recent transactions", if (txns.isNotEmpty()) "See all" else null) { nav.navigate("transactions") } }
        if (txns.isEmpty()) item {
            EmptyState("💸", "No transactions yet", "Add your first income or expense, speak it, or turn on automatic UPI detection.") {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onAdd, colors = ButtonDefaults.buttonColors(containerColor = LocalPalette.current.primary)) { Text("➕  Add transaction") }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onVoice) { Text("🎙 Voice") }
                        if (!s.autoDetect) OutlinedButton(onClick = { nav.navigate("autodetect") }) { Text("⚡ Auto-detect") }
                    }
                }
            }
        } else item {
            AppCard(Modifier.fillMaxWidth(), padding = 10.dp) {
                txns.take(6).forEach { TxnRow(it, catMap, accMap) { onEdit(it) } }
            }
        }
    }
}

@Composable
private fun HeroStat(label: String, value: Long, hidden: Boolean, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(.16f)).padding(10.dp)) {
        Text(label, color = Color.White.copy(.85f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
        Text(if (hidden) "••••" else Money.compact(value), color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun StatTile(emoji: String, title: String, value: String, sub: String, color: Color, hidden: Boolean, modifier: Modifier) {
    AppCard(modifier, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(color.copy(.16f)), contentAlignment = Alignment.Center) { Text(emoji, fontSize = 16.sp) }
            Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(10.dp))
        Text(if (hidden) "••••" else value, style = MaterialTheme.typography.headlineSmall, color = color, maxLines = 1)
        Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
}
