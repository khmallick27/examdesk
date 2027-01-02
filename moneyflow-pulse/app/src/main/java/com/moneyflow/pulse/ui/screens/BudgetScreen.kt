package com.moneyflow.pulse.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneyflow.pulse.data.Budget
import com.moneyflow.pulse.data.Goal
import com.moneyflow.pulse.data.PAYMENT_METHODS
import com.moneyflow.pulse.data.Recurring
import com.moneyflow.pulse.data.TxType
import com.moneyflow.pulse.domain.Money
import com.moneyflow.pulse.domain.Periods
import com.moneyflow.pulse.domain.Recurrence
import com.moneyflow.pulse.domain.Stats
import com.moneyflow.pulse.ui.FinanceViewModel
import com.moneyflow.pulse.ui.components.AppCard
import com.moneyflow.pulse.ui.components.ChipRow
import com.moneyflow.pulse.ui.components.ConfirmDialog
import com.moneyflow.pulse.ui.components.DatePickerButton
import com.moneyflow.pulse.ui.components.DropdownField
import com.moneyflow.pulse.ui.components.EmojiBadge
import com.moneyflow.pulse.ui.components.EmptyState
import com.moneyflow.pulse.ui.components.MoneyField
import com.moneyflow.pulse.ui.components.Pill
import com.moneyflow.pulse.ui.components.ProgressBar
import com.moneyflow.pulse.ui.components.Ring
import com.moneyflow.pulse.ui.components.ScreenPadding
import com.moneyflow.pulse.ui.components.progressColor
import com.moneyflow.pulse.ui.theme.Fin
import com.moneyflow.pulse.ui.theme.LocalPalette
import kotlin.math.roundToInt

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun BudgetScreen(vm: FinanceViewModel, initialTab: Int) {
    var tab by rememberSaveable(initialTab) { mutableIntStateOf(initialTab) }
    Column {
        Text("Plan", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
        PrimaryTabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
            listOf("💰 Budgets", "🎯 Goals", "🔄 Recurring").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
        }
        when (tab) { 0 -> BudgetsTab(vm); 1 -> GoalsTab(vm); else -> RecurringTab(vm) }
    }
}

// ------------------------------------------------------------------ Budgets
@Composable
private fun BudgetsTab(vm: FinanceViewModel) {
    val budgets by vm.budgets.collectAsState()
    val txns by vm.txns.collectAsState()
    val cats by vm.categories.collectAsState()
    var edit by remember { mutableStateOf<Budget?>(null) }
    val now = System.currentTimeMillis()
    val catMap = cats.associateBy { it.id }
    LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            OutlinedButton(onClick = { edit = Budget(name = "Monthly spending", amount = 0) }, Modifier.fillMaxWidth()) { Text("➕  New budget") }
        }
        if (budgets.isEmpty()) item { EmptyState("💰", "No budgets yet", "Set a monthly total, category limits, weekly caps or a daily target. You'll be warned at 50%, 80% and 100%.") }
        items(budgets, key = { it.id }) { b ->
            val p = Stats.budgetProgress(b, txns, cats, now)
            val c = progressColor(p.pct)
            AppCard(Modifier.fillMaxWidth(), onClick = { edit = b }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (b.categoryId == null) Ring(p.pct.toFloat() / 100f, c, Modifier.size(54.dp)) { Text("${p.pct.roundToInt()}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold) }
                    else catMap[b.categoryId]?.let { EmojiBadge(it.emoji, Fin.catColor(it.colorIndex), 50.dp) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(b.name, style = MaterialTheme.typography.titleMedium)
                        Text(when (b.period) { "DAILY" -> "Today"; "WEEKLY" -> "This week"; "CUSTOM" -> Periods.fmtRange(p.range); else -> "This month" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Pill(when (p.level) { 100 -> "Over budget"; 80 -> "80%+ used"; 50 -> "50%+ used"; else -> "On track" }, c)
                }
                Spacer(Modifier.height(12.dp))
                ProgressBar(p.pct.toFloat() / 100f, c)
                Spacer(Modifier.height(8.dp))
                Row {
                    Text("${Money.format(p.spent, false)} of ${Money.format(b.amount, false)}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(if (p.remaining >= 0) "${Money.format(p.remaining, false)} left" else "${Money.format(-p.remaining, false)} over", color = c, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
    edit?.let { b -> BudgetDialog(vm, b) { edit = null } }
}

@Composable
private fun BudgetDialog(vm: FinanceViewModel, b: Budget, onDismiss: () -> Unit) {
    val cats by vm.categories.collectAsState()
    var name by remember { mutableStateOf(b.name) }
    var amount by remember { mutableStateOf(if (b.amount > 0) Money.toPlain(b.amount).removeSuffix(".00") else "") }
    var catId by remember { mutableStateOf(b.categoryId) }
    var period by remember { mutableStateOf(b.period) }
    var start by remember { mutableStateOf(b.customStart ?: Periods.month(System.currentTimeMillis()).first) }
    var end by remember { mutableStateOf(b.customEnd ?: Periods.month(System.currentTimeMillis()).last) }
    var alerts by remember { mutableStateOf(b.alertsEnabled) }
    var del by remember { mutableStateOf(false) }
    val expenseCats = cats.filter { it.kind == "EXPENSE" }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (b.id == 0L) "New budget" else "Edit budget") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DropdownField("Applies to", listOf<Long?>(null) + expenseCats.map { it.id }, catId, { id -> id?.let { i -> expenseCats.firstOrNull { it.id == i }?.let { "${it.emoji} ${it.name}" } } ?: "All spending (total)" }, {
                catId = it; name = it?.let { i -> expenseCats.firstOrNull { c -> c.id == i }?.name } ?: "Total spending"
            }, Modifier.fillMaxWidth())
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            MoneyField(amount, { amount = it }, "Limit")
            ChipRow(listOf("DAILY", "WEEKLY", "MONTHLY", "CUSTOM"), period, { it.lowercase().replaceFirstChar { c -> c.uppercase() } }, { period = it })
            if (period == "CUSTOM") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickerButton("From", start, { start = Periods.start(Periods.date(it)) }, Modifier.weight(1f))
                DatePickerButton("To", end, { end = Periods.end(Periods.date(it)) }, Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Alerts at 50/80/100%", Modifier.weight(1f)); Switch(alerts, { alerts = it }) }
            if (b.id != 0L) TextButton(onClick = { del = true }) { Text("Delete budget", color = Fin.danger) }
        }
    }, confirmButton = {
        TextButton(onClick = {
            val a = Money.parse(amount) ?: return@TextButton vm.say("Enter a limit")
            if (period == "CUSTOM" && end < start) return@TextButton vm.say("End date must be after start date")
            vm.saveBudget(b.copy(name = name.ifBlank { "Budget" }, amount = a, categoryId = catId, period = period,
                customStart = if (period == "CUSTOM") start else null, customEnd = if (period == "CUSTOM") end else null, alertsEnabled = alerts))
            onDismiss()
        }) { Text("Save") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
    if (del) ConfirmDialog("Delete budget?", "“${b.name}” will be removed.", onDismiss = { del = false }) { vm.deleteBudget(b); onDismiss() }
}

// ------------------------------------------------------------------ Goals
private val goalTemplates = listOf("🛟" to "Emergency Fund", "🏖️" to "Vacation", "📱" to "Smartphone", "🚗" to "Vehicle", "🎓" to "Education", "🎯" to "Custom Goal")

@Composable
private fun GoalsTab(vm: FinanceViewModel) {
    val goals by vm.goals.collectAsState()
    var edit by remember { mutableStateOf<Goal?>(null) }
    var add by remember { mutableStateOf<Goal?>(null) }
    val now = System.currentTimeMillis()
    LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Start a goal", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            ChipRow(goalTemplates, goalTemplates[0], { "${it.first} ${it.second}" }, { (e, n) -> edit = Goal(name = n, emoji = e, target = 0, colorIndex = goalTemplates.indexOfFirst { it.second == n } * 2) })
        }
        if (goals.isEmpty()) item { EmptyState("🎯", "Dream it, save it", "Create a savings goal with a target and deadline. Track progress and get gentle weekly reminders.") }
        items(goals, key = { it.id }) { g ->
            val f = if (g.target > 0) g.saved.toFloat() / g.target else 0f
            val c = Fin.catColor(g.colorIndex)
            AppCard(Modifier.fillMaxWidth(), onClick = { edit = g }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Ring(f, c, Modifier.size(84.dp)) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(g.emoji, fontSize = 24.sp); Text("${(f * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold) } }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(g.name, style = MaterialTheme.typography.titleMedium)
                        Text("${Money.format(g.saved, false)} of ${Money.format(g.target, false)}", style = MaterialTheme.typography.bodyMedium)
                        g.deadline?.let { d ->
                            val days = ((d - now) / 86_400_000L)
                            val left = (g.target - g.saved).coerceAtLeast(0)
                            Text(if (g.saved >= g.target) "🎉 Goal reached!" else if (days < 0) "Deadline passed ${Periods.fmtDay(d)}" else "$days days left · ${Money.format(left / maxOf(1, (days + 29) / 30), false)}/month needed",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (g.reminder) Text("🔔 Weekly reminder on", style = MaterialTheme.typography.labelSmall, color = LocalPalette.current.primary)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { add = g }, Modifier.weight(1f)) { Text("➕ Add money") }
                    OutlinedButton(onClick = { add = g.copy(saved = -1) }, Modifier.weight(1f)) { Text("➖ Withdraw") }
                }
            }
        }
        item { Text("Goal savings are tracked separately and don't change your transaction balance. Record a Transfer if you also move money to a savings account.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    edit?.let { g -> GoalDialog(vm, g) { edit = null } }
    add?.let { g ->
        val withdraw = g.saved == -1L
        val real = goals.first { it.id == g.id }
        var amt by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { add = null }, title = { Text(if (withdraw) "Withdraw from ${real.name}" else "Add to ${real.name}") }, text = { MoneyField(amt, { amt = it }, "Amount") },
            confirmButton = { TextButton(onClick = {
                Money.parse(amt)?.let { v -> vm.saveGoal(real.copy(saved = (real.saved + if (withdraw) -v else v).coerceAtLeast(0))) }
                add = null
            }) { Text("Save") } }, dismissButton = { TextButton(onClick = { add = null }) { Text("Cancel") } })
    }
}

@Composable
private fun GoalDialog(vm: FinanceViewModel, g: Goal, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(g.name) }
    var emoji by remember { mutableStateOf(g.emoji) }
    var target by remember { mutableStateOf(if (g.target > 0) Money.toPlain(g.target).removeSuffix(".00") else "") }
    var saved by remember { mutableStateOf(if (g.saved > 0) Money.toPlain(g.saved).removeSuffix(".00") else "") }
    var hasDeadline by remember { mutableStateOf(g.deadline != null) }
    var deadline by remember { mutableStateOf(g.deadline ?: (System.currentTimeMillis() + 180L * 86_400_000L)) }
    var reminder by remember { mutableStateOf(g.reminder) }
    var del by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (g.id == 0L) "New goal" else "Edit goal") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(emoji, { if (it.length <= 4) emoji = it }, label = { Text("Icon") }, singleLine = true, modifier = Modifier.width(80.dp))
                OutlinedTextField(name, { name = it }, label = { Text("Goal name") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            MoneyField(target, { target = it }, "Target amount")
            MoneyField(saved, { saved = it }, "Already saved")
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Deadline", Modifier.weight(1f)); Switch(hasDeadline, { hasDeadline = it }) }
            if (hasDeadline) DatePickerButton("Target date", deadline, { deadline = it }, Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Weekly reminder", Modifier.weight(1f)); Switch(reminder, { reminder = it }) }
            if (g.id != 0L) TextButton(onClick = { del = true }) { Text("Delete goal", color = Fin.danger) }
        }
    }, confirmButton = {
        TextButton(onClick = {
            val t = Money.parse(target) ?: return@TextButton vm.say("Enter a target amount")
            vm.saveGoal(g.copy(name = name.ifBlank { "Goal" }, emoji = emoji.ifBlank { "🎯" }, target = t, saved = Money.parse(saved) ?: 0, deadline = if (hasDeadline) deadline else null, reminder = reminder))
            onDismiss()
        }) { Text("Save") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
    if (del) ConfirmDialog("Delete goal?", "“${g.name}” and its progress will be removed.", onDismiss = { del = false }) { vm.deleteGoal(g); onDismiss() }
}

// ------------------------------------------------------------------ Recurring
private val recurringTemplates = listOf(
    Triple("💼 Salary", TxType.INCOME, "Salary"), Triple("🏠 Rent", TxType.EXPENSE, "Rent"), Triple("💡 Electricity", TxType.EXPENSE, "Electricity"),
    Triple("🌐 Internet", TxType.EXPENSE, "Internet"), Triple("🏦 Loan EMI", TxType.EXPENSE, "EMI"), Triple("🛡️ Insurance", TxType.EXPENSE, "Insurance"),
    Triple("🎓 Fees", TxType.EXPENSE, "Education"),
)

@Composable
private fun RecurringTab(vm: FinanceViewModel) {
    val items by vm.recurring.collectAsState()
    val cats by vm.categories.collectAsState()
    val accs by vm.accounts.collectAsState()
    var edit by remember { mutableStateOf<Recurring?>(null) }
    val now = System.currentTimeMillis()
    fun template(t: Triple<String, String, String>) {
        val cat = cats.firstOrNull { it.name == t.third }
        edit = Recurring(title = t.first.substringAfter(' '), type = t.second, amount = 0, categoryId = cat?.id, accountId = accs.firstOrNull { it.type == "BANK" }?.id ?: accs.firstOrNull()?.id ?: 0, nextDue = now)
    }
    LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Add a recurring item", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            ChipRow(recurringTemplates, recurringTemplates[0], { it.first }, ::template)
            Spacer(Modifier.height(4.dp))
            OutlinedButton(onClick = { template(Triple("📌 Custom", TxType.EXPENSE, "Miscellaneous")) }, Modifier.fillMaxWidth()) { Text("➕  Custom recurring item") }
        }
        if (items.isEmpty()) item { EmptyState("🔄", "Nothing recurring yet", "Add salary, rent, bills, EMIs or subscriptions. Get reminders before they're due, or let them post automatically.") }
        items(items, key = { it.id }) { r ->
            val cat = cats.firstOrNull { it.id == r.categoryId }
            val days = Math.floorDiv(Periods.start(Periods.date(r.nextDue)) - Periods.start(Periods.date(now)), 86_400_000L)
            AppCard(Modifier.fillMaxWidth(), onClick = { edit = r }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EmojiBadge(cat?.emoji ?: "🔄", Fin.catColor(cat?.colorIndex ?: 6))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.title, style = MaterialTheme.typography.titleMedium)
                        Text("${r.frequency.lowercase().replaceFirstChar { it.uppercase() }} · next ${Periods.fmtDay(r.nextDue)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text((if (r.type == TxType.INCOME) "+" else "−") + Money.format(r.amount, false), color = Fin.typeColor(r.type), fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(if (r.autoPost) "Auto-adds" else "Remind ${r.remindDaysBefore}d before", LocalPalette.current.primary)
                    if (!r.active) Pill("Paused", Fin.catColor(15))
                    else Pill(when { days < 0 -> "Overdue ${-days}d"; days == 0L -> "Due today"; else -> "In ${days}d" }, if (days <= 0) Fin.danger else Fin.income)
                    Spacer(Modifier.weight(1f))
                    if (!r.autoPost && r.active) TextButton(onClick = { vm.markPaid(r) }) { Text(if (r.type == TxType.INCOME) "Mark received" else "Mark paid") }
                }
            }
        }
        item { Text("A detected UPI payment matching a due item (same amount ±2%, within 3 days) is linked to it instead of being counted twice.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    edit?.let { r -> RecurringDialog(vm, r) { edit = null } }
}

@Composable
private fun RecurringDialog(vm: FinanceViewModel, r: Recurring, onDismiss: () -> Unit) {
    val cats by vm.categories.collectAsState()
    val accs by vm.accounts.collectAsState()
    var title by remember { mutableStateOf(r.title) }
    var type by remember { mutableStateOf(r.type) }
    var amount by remember { mutableStateOf(if (r.amount > 0) Money.toPlain(r.amount).removeSuffix(".00") else "") }
    var catId by remember { mutableStateOf(r.categoryId) }
    var accId by remember { mutableStateOf(r.accountId) }
    var merchant by remember { mutableStateOf(r.merchant) }
    var method by remember { mutableStateOf(r.paymentMethod) }
    var freq by remember { mutableStateOf(r.frequency) }
    var next by remember { mutableStateOf(r.nextDue) }
    var auto by remember { mutableStateOf(r.autoPost) }
    var remind by remember { mutableStateOf(r.remindDaysBefore.toString()) }
    var active by remember { mutableStateOf(r.active) }
    var del by remember { mutableStateOf(false) }
    val kindCats = cats.filter { it.kind == (if (type == TxType.INCOME) "INCOME" else "EXPENSE") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (r.id == 0L) "New recurring item" else "Edit recurring item") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            ChipRow(listOf(TxType.EXPENSE, TxType.INCOME), type, { if (it == TxType.INCOME) "Income" else "Expense" }, { if (it != type) { type = it; catId = null } })
            MoneyField(amount, { amount = it }, "Amount")
            DropdownField("Category", kindCats, kindCats.firstOrNull { it.id == catId }, { "${it.emoji} ${it.name}" }, { catId = it.id }, Modifier.fillMaxWidth())
            DropdownField("Account", accs.filter { !it.archived }, accs.firstOrNull { it.id == accId }, { it.name }, { accId = it.id }, Modifier.fillMaxWidth())
            OutlinedTextField(merchant, { merchant = it }, label = { Text("Payee / payer (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            DropdownField("Payment method", PAYMENT_METHODS, method, { it }, { method = it }, Modifier.fillMaxWidth())
            ChipRow(Recurrence.frequencies, freq, { it.lowercase().replaceFirstChar { c -> c.uppercase() } }, { freq = it })
            DatePickerButton("Next due date", next, { next = it }, Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Add automatically"); Text("Off = remind me, I'll mark it paid", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Switch(auto, { auto = it })
            }
            if (!auto) OutlinedTextField(remind, { s -> if (s.length <= 2 && s.all { it.isDigit() }) remind = s }, label = { Text("Remind days before") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Active", Modifier.weight(1f)); Switch(active, { active = it }) }
            if (r.id != 0L) TextButton(onClick = { del = true }) { Text("Delete", color = Fin.danger) }
        }
    }, confirmButton = {
        TextButton(onClick = {
            val a = Money.parse(amount) ?: return@TextButton vm.say("Enter an amount")
            vm.saveRecurring(r.copy(title = title.ifBlank { "Recurring" }, type = type, amount = a, categoryId = catId, accountId = accId, merchant = merchant.trim(), paymentMethod = method,
                frequency = freq, nextDue = next, autoPost = auto, remindDaysBefore = remind.toIntOrNull() ?: 1, active = active,
                anchorDay = if (next != r.nextDue || r.anchorDay == 0) Periods.date(next).dayOfMonth else r.anchorDay))
            onDismiss()
        }) { Text("Save") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
    if (del) ConfirmDialog("Delete recurring item?", "Past transactions stay; future reminders stop.", onDismiss = { del = false }) { vm.deleteRecurring(r); onDismiss() }
}

