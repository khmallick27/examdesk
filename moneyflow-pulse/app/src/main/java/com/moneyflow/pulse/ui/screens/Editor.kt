package com.moneyflow.pulse.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneyflow.pulse.data.PAYMENT_METHODS
import com.moneyflow.pulse.data.PendingDetection
import com.moneyflow.pulse.data.TxType
import com.moneyflow.pulse.data.Txn
import com.moneyflow.pulse.domain.Money
import com.moneyflow.pulse.domain.Periods
import com.moneyflow.pulse.ui.FinanceViewModel
import com.moneyflow.pulse.ui.components.ChipRow
import com.moneyflow.pulse.ui.components.ConfirmDialog
import com.moneyflow.pulse.ui.components.DatePickerButton
import com.moneyflow.pulse.ui.components.DropdownField
import com.moneyflow.pulse.ui.components.DropdownLikeButton
import com.moneyflow.pulse.ui.theme.Fin
import com.moneyflow.pulse.ui.theme.LocalPalette
import java.time.Instant

/** What the editor should open with: a new/edited txn, a pending detection to approve, or a voice result to confirm. */
data class EditorRequest(val txn: Txn, val pending: PendingDetection? = null, val heard: String? = null, val doubts: List<String> = emptyList())

private val typeLabels = mapOf(TxType.EXPENSE to "Expense", TxType.INCOME to "Income", TxType.TRANSFER to "Transfer", TxType.REFUND to "Refund")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TxnEditorSheet(vm: FinanceViewModel, req: EditorRequest, onDismiss: () -> Unit) {
    val accounts by vm.accounts.collectAsState()
    val categories by vm.categories.collectAsState()
    val t0 = req.txn
    var type by remember { mutableStateOf(t0.type) }
    var amount by remember { mutableStateOf(if (t0.amount > 0) Money.toPlain(t0.amount).removeSuffix(".00") else "") }
    var categoryId by remember { mutableStateOf(t0.categoryId) }
    var accountId by remember { mutableStateOf(t0.accountId) }
    var toAccountId by remember { mutableStateOf(t0.toAccountId) }
    var merchant by remember { mutableStateOf(t0.merchant) }
    var method by remember { mutableStateOf(t0.paymentMethod) }
    var note by remember { mutableStateOf(t0.note) }
    var ref by remember { mutableStateOf(t0.referenceId) }
    var ts by remember { mutableStateOf(t0.timestamp) }
    var timeOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val active = accounts.filter { !it.archived || it.id == accountId || it.id == toAccountId }
    val kind = if (type == TxType.INCOME) "INCOME" else "EXPENSE"
    val color = Fin.typeColor(type)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when { req.pending != null -> "Review detected payment"; req.heard != null -> "Confirm voice entry"; t0.id == 0L -> "Add transaction"; else -> "Edit transaction" },
                    style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f),
                )
                if (t0.id != 0L) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Rounded.Delete, "Delete", tint = Fin.danger) }
            }
            if (req.heard != null) Banner("🎙 Heard: “${req.heard}”" + if (req.doubts.isNotEmpty()) "\nPlease check: " + req.doubts.joinToString("; ") else "\nLooks clear — tap Save to confirm.", if (req.doubts.isEmpty()) Fin.income else Fin.warn)
            if (req.pending != null) Banner("⚡ ${req.pending.sourceApp} · confidence ${req.pending.confidence}%\n${req.pending.explanation}", LocalPalette.current.primary)
            Spacer(Modifier.height(12.dp))

            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                TxType.all.forEachIndexed { i, tp ->
                    SegmentedButton(selected = type == tp, onClick = {
                        if (type != tp) { val wasIncome = type == TxType.INCOME; type = tp; if (wasIncome != (tp == TxType.INCOME)) categoryId = null }
                    }, shape = SegmentedButtonDefaults.itemShape(i, 4),
                        colors = SegmentedButtonDefaults.colors(activeContainerColor = Fin.typeColor(tp).copy(.18f), activeContentColor = Fin.typeColor(tp))) {
                        Text(typeLabels.getValue(tp), maxLines = 1, fontSize = 12.sp)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            // Big amount entry
            TextField(
                value = amount, onValueChange = { s -> if (s.all { it.isDigit() || it == '.' || it == ',' } && s.count { it == '.' } <= 1) amount = s },
                placeholder = { Text("0", style = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.ExtraBold)) },
                prefix = { Text("₹", style = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = color)) },
                textStyle = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = color), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                colors = TextFieldDefaults.colors(focusedContainerColor = color.copy(.08f), unfocusedContainerColor = color.copy(.08f), focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))

            if (type == TxType.TRANSFER) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DropdownField("From account", active, active.firstOrNull { it.id == accountId }, { it.name }, { accountId = it.id }, Modifier.weight(1f))
                    DropdownField("To account", active, active.firstOrNull { it.id == toAccountId }, { it.name }, { toAccountId = it.id }, Modifier.weight(1f))
                }
                Text("Transfers move money between your own accounts and are not counted as income or expense.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            } else {
                Text("Category", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                val roots = categories.filter { it.kind == kind && it.parentId == null }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    roots.forEach { c ->
                        CatChip("${c.emoji} ${c.name}", categoryId == c.id, Fin.catColor(c.colorIndex)) { categoryId = c.id }
                    }
                }
                val parent = categories.firstOrNull { it.id == categoryId }?.let { it.parentId ?: it.id }
                val subs = categories.filter { it.parentId != null && it.parentId == parent }
                if (subs.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Subcategory", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        subs.forEach { c -> CatChip("${c.emoji} ${c.name}", categoryId == c.id, Fin.catColor(c.colorIndex)) { categoryId = c.id } }
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(merchant, { merchant = it }, label = { Text(if (type == TxType.INCOME) "Received from (payer)" else "Merchant / payee") }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                DropdownField("Account", active, active.firstOrNull { it.id == accountId }, { it.name }, { accountId = it.id }, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(12.dp))
            Text("Payment method", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            ChipRow(PAYMENT_METHODS, method, { it }, { method = it })
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DatePickerButton("Date", ts, { ts = it }, Modifier.weight(1f))
                DropdownLikeButton("Time", Periods.fmtTime(ts), Modifier.weight(1f)) { timeOpen = true }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(note, { note = it }, label = { Text("Note") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(), maxLines = 3)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(ref, { ref = it.trim() }, label = { Text("Reference / UTR ID (optional)") }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
            error?.let { Text(it, color = Fin.danger, modifier = Modifier.padding(top = 8.dp)) }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (req.pending != null) TextButton(onClick = { vm.reject(req.pending); onDismiss() }, modifier = Modifier.weight(1f).height(54.dp)) { Text("Dismiss", color = Fin.danger) }
                Button(
                    onClick = {
                        val paise = Money.parse(amount)
                        error = when {
                            paise == null -> "Enter an amount greater than zero"
                            type == TxType.TRANSFER && (toAccountId == null || toAccountId == accountId) -> "Choose two different accounts"
                            accounts.none { it.id == accountId } -> "Choose an account"
                            else -> null
                        }
                        if (error == null) {
                            val t = t0.copy(amount = paise!!, type = type, categoryId = if (type == TxType.TRANSFER) null else categoryId, accountId = accountId,
                                toAccountId = if (type == TxType.TRANSFER) toAccountId else null, merchant = merchant.trim(), paymentMethod = method,
                                note = note.trim(), referenceId = ref, timestamp = ts)
                            if (req.pending != null) vm.approve(req.pending, t) else vm.saveTxn(t)
                            onDismiss()
                        }
                    },
                    modifier = Modifier.weight(2f).height(54.dp), shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LocalPalette.current.primary),
                ) { Text(if (req.pending != null) "Approve & save" else "Save", fontSize = 17.sp) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (timeOpen) {
        val lt = Instant.ofEpochMilli(ts).atZone(Periods.zone)
        val st = rememberTimePickerState(lt.hour, lt.minute, false)
        AlertDialog(onDismissRequest = { timeOpen = false }, text = { TimePicker(st) },
            confirmButton = { TextButton(onClick = { ts = lt.withHour(st.hour).withMinute(st.minute).toInstant().toEpochMilli(); timeOpen = false }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { timeOpen = false }) { Text("Cancel") } })
    }
    if (confirmDelete) ConfirmDialog("Delete transaction?", "This permanently removes ${Money.format(t0.amount)} from your records.", onDismiss = { confirmDelete = false }) {
        vm.deleteTxn(t0); onDismiss()
    }
}

@Composable
private fun CatChip(text: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    Text(
        text,
        Modifier.clip(CircleShape).background(if (selected) color.copy(.22f) else Color.Transparent)
            .border(1.5.dp, if (selected) color else MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        color = if (selected) color else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge,
    )
}

@Composable
fun Banner(text: String, color: Color) {
    Text(text, Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).background(color.copy(.12f)).padding(12.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
}

