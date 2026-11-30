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
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.moneyflow.pulse.domain.Money
import com.moneyflow.pulse.domain.Periods
import com.moneyflow.pulse.domain.Point
import com.moneyflow.pulse.domain.Stats
import com.moneyflow.pulse.ui.FinanceViewModel
import com.moneyflow.pulse.ui.components.AppCard
import com.moneyflow.pulse.ui.components.BarChart
import com.moneyflow.pulse.ui.components.ChipRow
import com.moneyflow.pulse.ui.components.DonutChart
import com.moneyflow.pulse.ui.components.EmojiBadge
import com.moneyflow.pulse.ui.components.EmptyState
import com.moneyflow.pulse.ui.components.Legend
import com.moneyflow.pulse.ui.components.LineChart
import com.moneyflow.pulse.ui.components.ProgressBar
import com.moneyflow.pulse.ui.components.ScreenPadding
import com.moneyflow.pulse.ui.components.StackBar
import com.moneyflow.pulse.ui.theme.Fin
import com.moneyflow.pulse.ui.theme.LocalPalette
import java.time.Instant
import java.time.ZoneOffset

private val ranges = listOf("This month", "Last month", "3 months", "6 months", "12 months", "This FY", "Custom")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyticsScreen(vm: FinanceViewModel) {
    val txns by vm.txns.collectAsState()
    val cats by vm.categories.collectAsState()
    var sel by rememberSaveable { mutableStateOf(ranges[0]) }
    var custom by rememberSaveable { mutableStateOf<Pair<Long, Long>?>(null) }
    var pick by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val months = when (sel) { "3 months" -> 3; "6 months" -> 6; "12 months" -> 12; "This FY" -> 12; else -> 1 }
    val range: LongRange = when (sel) {
        "Last month" -> Periods.month(now, -1)
        "Custom" -> custom?.let { it.first..it.second } ?: Periods.month(now)
        "This FY" -> Periods.financialYear(now)
        "This month" -> Periods.month(now)
        else -> Periods.month(now, -(months - 1).toLong()).first..Periods.month(now).last
    }
    val totals = Stats.totals(txns, range)
    val slices = Stats.categorySlices(txns, cats, range)
    val days = (range.last - range.first) / 86_400_000L
    val trend = if (days <= 62) Stats.daily(txns, range) else Stats.monthly(txns, minOf(range.last, now), ((days / 30) + 1).toInt().coerceAtMost(24)).map { Point(it.label, it.start, it.b) }
    val barMonths = maxOf(6, months)
    val monthly = Stats.monthly(txns, minOf(range.last, now), barMonths)
    val avg = Stats.averageDaily(txns, range, now)

    LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("Analytics", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 8.dp)) }
        item {
            ChipRow(ranges, sel, { if (it == "Custom" && custom != null) "${Periods.fmtShort(custom!!.first)} – ${Periods.fmtShort(custom!!.second)}" else it }, { sel = it; if (it == "Custom") pick = true })
            Text(Periods.fmtRange(range), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Mini("Income", totals.income, Fin.income, Modifier.weight(1f))
                Mini("Spent", totals.netExpense, Fin.expense, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Mini("Saved", totals.savings, LocalPalette.current.primary, Modifier.weight(1f))
                Mini("Avg / day", avg, Fin.catColor(4), Modifier.weight(1f))
            }
            if (totals.refunds > 0) Text("Spending is shown after ${Money.format(totals.refunds, false)} of refunds/reversals.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
        if (txns.isEmpty()) { item { EmptyState("📊", "Charts appear as you record", "Every chart here is calculated from your own transactions — add a few to see trends.") }; return@LazyColumn }

        item {
            AppCard(Modifier.fillMaxWidth()) {
                Text("Income vs expense", style = MaterialTheme.typography.titleMedium)
                Text("Last $barMonths months · tap a month", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                BarChart(monthly)
            }
        }
        item {
            AppCard(Modifier.fillMaxWidth()) {
                Text("Spending by category", style = MaterialTheme.typography.titleMedium)
                Text("Tap a slice to focus", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (slices.isEmpty()) Text("No spending in this period.", modifier = Modifier.padding(vertical = 20.dp))
                else {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { DonutChart(slices, Modifier.padding(vertical = 12.dp), "Spent") }
                    Legend(slices.take(8))
                }
            }
        }
        item {
            AppCard(Modifier.fillMaxWidth()) {
                Text(if (days <= 62) "Daily spending trend" else "Monthly spending trend", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                LineChart(trend, LocalPalette.current.secondary)
            }
        }
        item {
            val weeks = Stats.weekly(txns, now, 8)
            AppCard(Modifier.fillMaxWidth()) {
                Text("Weekly comparison", style = MaterialTheme.typography.titleMedium)
                Text("Spending per week (Mon–Sun), last 8 weeks", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                BarChart(weeks, colorA = Fin.catColor(9), single = true)
                val (prev, cur) = weeks[6].a to weeks[7].a
                if (prev > 0) Text("This week vs last: ${if (cur >= prev) "+" else "−"}${"%.0f".format(kotlin.math.abs(cur - prev) * 100.0 / prev)}%", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
            }
        }
        item {
            val sav = Stats.monthly(txns, now, maxOf(6, months)).map { Point(it.label, it.start, it.a - it.b) }
            AppCard(Modifier.fillMaxWidth()) {
                Text("Monthly savings trend", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                LineChart(sav, Fin.income, valueLabel = { Money.format(it, false, sign = true) })
            }
        }
        if (slices.isNotEmpty()) item {
            AppCard(Modifier.fillMaxWidth()) {
                Text("Top 5 expense categories", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                val top = slices.take(5); val max = top.first().value
                top.forEach { s ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                        EmojiBadge(s.emoji, Fin.catColor(s.colorIndex), 36.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Row { Text(s.label, Modifier.weight(1f)); Text(Money.format(s.value, false), fontWeight = FontWeight.SemiBold) }
                            Spacer(Modifier.height(4.dp))
                            ProgressBar(s.value.toFloat() / max, Fin.catColor(s.colorIndex), height = 8.dp)
                        }
                    }
                }
            }
        }
        item {
            val merchants = Stats.topMerchants(txns, range)
            AppCard(Modifier.fillMaxWidth()) {
                Text("Top merchants", style = MaterialTheme.typography.titleMedium)
                if (merchants.isEmpty()) Text("Add merchant names to see where your money goes.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                merchants.forEachIndexed { i, (m, v) ->
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}", Modifier.width(24.dp), color = LocalPalette.current.primary, fontWeight = FontWeight.Bold)
                        Text(m, Modifier.weight(1f)); Text(Money.format(v, false), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        item {
            val methods = Stats.paymentMethods(txns, range)
            AppCard(Modifier.fillMaxWidth()) {
                Text("Payment methods", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                if (methods.isEmpty()) Text("No expenses in this period.") else StackBar(methods, listOf(4, 0, 2, 6, 3, 9, 13, 15).map { Fin.catColor(it) })
            }
        }
        item {
            val inc = Stats.incomeSlices(txns, cats, range)
            if (inc.isNotEmpty()) AppCard(Modifier.fillMaxWidth()) {
                Text("Income sources", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Legend(inc)
            }
        }
    }

    if (pick) {
        val st = rememberDateRangePickerState()
        DatePickerDialog(onDismissRequest = { pick = false; if (custom == null) sel = ranges[0] }, confirmButton = {
            TextButton(onClick = {
                val s = st.selectedStartDateMillis; val e = st.selectedEndDateMillis ?: s
                if (s != null && e != null) {
                    fun local(utc: Long) = Instant.ofEpochMilli(utc).atZone(ZoneOffset.UTC).toLocalDate()
                    custom = Periods.start(local(s)) to Periods.end(local(e))
                } else sel = ranges[0]
                pick = false
            }) { Text("Apply") }
        }) { DateRangePicker(st, Modifier.weight(1f)) }
    }
}

@Composable
private fun Mini(label: String, v: Long, c: Color, modifier: Modifier) {
    AppCard(modifier, padding = 14.dp) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(Money.format(v, false), style = MaterialTheme.typography.titleLarge, color = c, maxLines = 1)
    }
}
