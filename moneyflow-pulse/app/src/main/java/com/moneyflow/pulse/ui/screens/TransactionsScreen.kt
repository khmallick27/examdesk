package com.moneyflow.pulse.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.moneyflow.pulse.data.TxType
import com.moneyflow.pulse.data.Txn
import com.moneyflow.pulse.domain.Money
import com.moneyflow.pulse.domain.Periods
import com.moneyflow.pulse.ui.FinanceViewModel
import com.moneyflow.pulse.ui.components.ChipRow
import com.moneyflow.pulse.ui.components.DropdownField
import com.moneyflow.pulse.ui.components.EmptyState
import com.moneyflow.pulse.ui.components.TxnRow
import com.moneyflow.pulse.ui.theme.Fin
import java.time.Instant
import java.time.ZoneOffset

private val sorts = listOf("Newest first", "Oldest first", "Highest amount", "Lowest amount")
private val periods = listOf("All time", "This month", "Last month", "This week", "Custom")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(vm: FinanceViewModel, onEdit: (Txn) -> Unit) {
    val txns by vm.txns.collectAsState()
    val cats by vm.categories.collectAsState()
    val accs by vm.accounts.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf("ALL") }
    var period by rememberSaveable { mutableStateOf(periods[0]) }
    var sort by rememberSaveable { mutableStateOf(sorts[0]) }
    var catFilter by rememberSaveable { mutableStateOf<Long?>(null) }
    var accFilter by rememberSaveable { mutableStateOf<Long?>(null) }
    var custom by rememberSaveable { mutableStateOf<Pair<Long, Long>?>(null) }
    var pickRange by remember { mutableStateOf(false) }
    var sortOpen by remember { mutableStateOf(false) }
    val catMap = cats.associateBy { it.id }
    val accMap = accs.associateBy { it.id }
    val now = System.currentTimeMillis()

    val range: LongRange? = when (period) {
        "This month" -> Periods.month(now); "Last month" -> Periods.month(now, -1); "This week" -> Periods.week(now)
        "Custom" -> custom?.let { it.first..it.second }; else -> null
    }
    val q = query.trim().lowercase()
    val filtered = txns.filter { t ->
        (type == "ALL" || t.type == type) && (range == null || t.timestamp in range) &&
            (catFilter == null || t.categoryId == catFilter || catMap[t.categoryId]?.parentId == catFilter) &&
            (accFilter == null || t.accountId == accFilter || t.toAccountId == accFilter) &&
            (q.isEmpty() || t.merchant.lowercase().contains(q) || t.note.lowercase().contains(q) || t.referenceId.lowercase().contains(q) ||
                (catMap[t.categoryId]?.name?.lowercase()?.contains(q) ?: false) || Money.toPlain(t.amount).startsWith(q))
    }.let { l ->
        when (sort) { "Oldest first" -> l.sortedBy { it.timestamp }; "Highest amount" -> l.sortedByDescending { it.amount }; "Lowest amount" -> l.sortedBy { it.amount }; else -> l }
    }
    val inSum = filtered.filter { it.type == TxType.INCOME || it.type == TxType.REFUND }.sumOf { it.amount }
    val outSum = filtered.filter { it.type == TxType.EXPENSE }.sumOf { it.amount }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Transactions", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f).padding(top = 8.dp))
                Box {
                    IconButton(onClick = { sortOpen = true }) { Icon(Icons.Rounded.Sort, "Sort") }
                    DropdownMenu(sortOpen, { sortOpen = false }) { sorts.forEach { s -> DropdownMenuItem(text = { Text((if (s == sort) "✓ " else "   ") + s) }, onClick = { sort = s; sortOpen = false }) } }
                }
            }
            OutlinedTextField(query, { query = it }, placeholder = { Text("Search merchant, note, category, amount, ref…") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear") } },
                singleLine = true, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.padding(4.dp))
            ChipRow(listOf("ALL") + TxType.all, type, { if (it == "ALL") "All" else it.lowercase().replaceFirstChar { c -> c.uppercase() } }, { type = it })
            ChipRow(periods, period, { if (it == "Custom" && custom != null) Periods.fmtShort(custom!!.first) + " – " + Periods.fmtShort(custom!!.second) else it }, { period = it; if (it == "Custom") pickRange = true })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                DropdownField("Category", listOf<Long?>(null) + cats.map { it.id }, catFilter, { id -> id?.let { catMap[it]?.let { c -> "${c.emoji} ${c.name}" } } ?: "All categories" }, { catFilter = it }, Modifier.weight(1f))
                DropdownField("Account", listOf<Long?>(null) + accs.map { it.id }, accFilter, { id -> id?.let { accMap[it]?.name } ?: "All accounts" }, { accFilter = it }, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(10.dp)) {
                Text("${filtered.size} items", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Text("+" + Money.format(inSum, false), color = Fin.income, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(12.dp))
                Text("−" + Money.format(outSum, false), color = Fin.expense, style = MaterialTheme.typography.labelLarge)
            }
        }
        if (filtered.isEmpty()) EmptyState("🔍", if (txns.isEmpty()) "Nothing recorded yet" else "No matches", if (txns.isEmpty()) "Tap + to add a transaction." else "Try a different search or filter.")
        else LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 140.dp)) {
            val grouped = if (sort.startsWith("Newest") || sort.startsWith("Oldest")) filtered.groupBy { Periods.date(it.timestamp) } else mapOf(null to filtered)
            grouped.forEach { (day, list) ->
                if (day != null) item(key = "h$day") {
                    val net = list.sumOf { when (it.type) { TxType.INCOME, TxType.REFUND -> it.amount; TxType.EXPENSE -> -it.amount; else -> 0 } }
                    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 14.dp, bottom = 2.dp)) {
                        Text(Periods.fmtDay(list.first().timestamp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Text(Money.format(net, false, sign = true), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = if (net >= 0) Fin.income else Fin.expense)
                    }
                }
                items(list, key = { it.id }) { t ->
                    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
                        if (v == SwipeToDismissBoxValue.EndToStart) {
                            vm.deleteWithUndo(t)
                            true
                        } else false
                    })
                    SwipeToDismissBox(state, enableDismissFromStartToEnd = false, backgroundContent = {
                        Row(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(Fin.danger.copy(.85f)).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.weight(1f)); Icon(Icons.Rounded.Delete, "Delete", tint = androidx.compose.ui.graphics.Color.White)
                        }
                    }) {
                        Box(Modifier.background(MaterialTheme.colorScheme.background)) { TxnRow(t, catMap, accMap) { onEdit(t) } }
                    }
                }
            }
        }
    }

    if (pickRange) {
        val st = rememberDateRangePickerState()
        DatePickerDialog(onDismissRequest = { pickRange = false; if (custom == null) period = periods[0] }, confirmButton = {
            TextButton(onClick = {
                val s = st.selectedStartDateMillis; val e = st.selectedEndDateMillis ?: s
                if (s != null && e != null) {
                    fun local(utc: Long) = Instant.ofEpochMilli(utc).atZone(ZoneOffset.UTC).toLocalDate()
                    custom = Periods.start(local(s)) to Periods.end(local(e))
                } else period = periods[0]
                pickRange = false
            }) { Text("Apply") }
        }) { DateRangePicker(st, Modifier.weight(1f)) }
    }
}
