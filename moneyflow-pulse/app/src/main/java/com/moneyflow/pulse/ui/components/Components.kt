package com.moneyflow.pulse.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneyflow.pulse.data.Account
import com.moneyflow.pulse.data.Category
import com.moneyflow.pulse.data.TxType
import com.moneyflow.pulse.data.Txn
import com.moneyflow.pulse.domain.Money
import com.moneyflow.pulse.domain.Periods
import com.moneyflow.pulse.ui.theme.Fin
import com.moneyflow.pulse.ui.theme.LocalPalette
import java.time.Instant
import java.time.ZoneOffset

val CardShape = RoundedCornerShape(24.dp)

@Composable
fun AppCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, padding: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.shadow(6.dp, CardShape, ambientColor = LocalPalette.current.primary.copy(.25f), spotColor = LocalPalette.current.primary.copy(.25f))
            .then(if (onClick != null) Modifier.clip(CardShape).clickable(onClick = onClick) else Modifier),
        shape = CardShape, color = MaterialTheme.colorScheme.surface,
    ) { Column(Modifier.padding(padding), content = content) }
}

@Composable
fun GradientCard(modifier: Modifier = Modifier, brush: Brush = LocalPalette.current.gradient, content: @Composable ColumnScope.() -> Unit) {
    Box(
        modifier.shadow(14.dp, CardShape, spotColor = LocalPalette.current.primary).clip(CardShape).background(brush)
    ) {
        // decorative glow circles
        Box(Modifier.align(Alignment.TopEnd).padding(top = 0.dp).size(160.dp).background(Color.White.copy(.08f), CircleShape))
        Box(Modifier.align(Alignment.BottomStart).size(110.dp).background(Color.White.copy(.06f), CircleShape))
        Column(Modifier.padding(22.dp), content = content)
    }
}

@Composable
fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
fun EmojiBadge(emoji: String, color: Color, size: Dp = 44.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * .32f)).background(Brush.linearGradient(listOf(color.copy(.28f), color.copy(.12f)))),
        contentAlignment = Alignment.Center,
    ) { Text(emoji, fontSize = (size.value * .46f).sp) }
}

/** Number that counts up/down smoothly whenever it changes. */
@Composable
fun AnimatedMoney(paise: Long, style: androidx.compose.ui.text.TextStyle, color: Color = Color.Unspecified, hidden: Boolean = false, showPaise: Boolean = false) {
    var target by remember { mutableStateOf(0f) }
    LaunchedEffect(paise) { target = paise.toFloat() }
    val v by animateFloatAsState(target, tween(900), label = "money")
    Text(if (hidden) "₹ ••••••" else Money.format(v.toLong(), showPaise), style = style, color = color, maxLines = 1)
}

@Composable
fun TxnRow(t: Txn, categories: Map<Long, Category>, accounts: Map<Long, Account>, onClick: () -> Unit) {
    val c = t.categoryId?.let { categories[it] }
    val color = if (t.type == TxType.TRANSFER) Fin.transfer else Fin.catColor(c?.colorIndex ?: 15)
    val emoji = when (t.type) { TxType.TRANSFER -> "🔁"; else -> c?.emoji ?: if (t.type == TxType.INCOME) "💰" else "❔" }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        EmojiBadge(emoji, color)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val title = when (t.type) {
                TxType.TRANSFER -> "${accounts[t.accountId]?.name ?: "?"} → ${accounts[t.toAccountId]?.name ?: "?"}"
                else -> t.merchant.ifBlank { c?.name ?: "Uncategorised" }
            }
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = buildList {
                if (t.type != TxType.TRANSFER && t.merchant.isNotBlank()) add(c?.name ?: "Uncategorised")
                if (t.type == TxType.REFUND) add("Refund")
                add(t.paymentMethod)
                add(Periods.fmtTime(t.timestamp))
            }.joinToString(" · ")
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            val sign = when (t.type) { TxType.INCOME, TxType.REFUND -> "+"; TxType.EXPENSE -> "−"; else -> "" }
            Text(sign + Money.format(t.amount), style = MaterialTheme.typography.titleMedium, color = Fin.typeColor(t.type), fontWeight = FontWeight.Bold)
            if (t.source == "NOTIFICATION" || t.source == "VOICE" || t.source == "RECURRING")
                Text(when (t.source) { "NOTIFICATION" -> "⚡ ${t.sourceApp.ifBlank { "Auto" }}"; "VOICE" -> "🎙 Voice"; else -> "🔄 Recurring" },
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun EmptyState(emoji: String, title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(112.dp).clip(CircleShape).background(LocalPalette.current.soft), contentAlignment = Alignment.Center) { Text(emoji, fontSize = 52.sp) }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(16.dp)); action() }
    }
}

fun progressColor(pct: Double): Color = when { pct >= 100 -> Fin.danger; pct >= 80 -> Color(0xFFF97316); pct >= 50 -> Fin.warn; else -> Fin.income }

@Composable
fun ProgressBar(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 10.dp) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(800), label = "bar")
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
        Box(Modifier.fillMaxWidth(f).height(height).clip(CircleShape).background(Brush.horizontalGradient(listOf(color.copy(.75f), color))))
    }
}

/** Horizontally scrolling single-select chips. */
@Composable
fun <T> ChipRow(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            FilterChip(
                selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) }, shape = CircleShape,
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = LocalPalette.current.primary, selectedLabelColor = Color.White),
            )
        }
    }
}

/** A compact dropdown "field" that avoids the experimental exposed-dropdown APIs. */
@Composable
fun <T> DropdownField(label: String, options: List<T>, selected: T?, text: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Surface(
            onClick = { open = true }, shape = RoundedCornerShape(14.dp), color = Color.Transparent,
            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp)),
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(selected?.let(text) ?: "Select", style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Rounded.ArrowDropDown, null)
            }
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(text(o)) }, onClick = { onSelect(o); open = false }) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerButton(label: String, millis: Long, onPick: (Long) -> Unit, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    DropdownLikeButton(label, Periods.fmtDay(millis), modifier) { open = true }
    if (open) {
        // DatePicker works in UTC midnight; convert to/from the local date.
        val local = Periods.date(millis)
        val state = rememberDatePickerState(initialSelectedDateMillis = local.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest = { open = false }, confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { utc ->
                    val d = Instant.ofEpochMilli(utc).atZone(ZoneOffset.UTC).toLocalDate()
                    val time = Instant.ofEpochMilli(millis).atZone(Periods.zone).toLocalTime()
                    onPick(d.atTime(time).atZone(Periods.zone).toInstant().toEpochMilli())
                }
                open = false
            }) { Text("OK") }
        }, dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } }) { DatePicker(state) }
    }
}

@Composable
fun DropdownLikeButton(label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(14.dp), color = Color.Transparent,
        modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
        }
    }
}

@Composable
fun MoneyField(value: String, onValue: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value, onValueChange = { s -> if (s.all { it.isDigit() || it == '.' || it == ',' } && s.count { it == '.' } <= 1) onValue(s) },
        label = { Text(label) }, prefix = { Text("₹ ") }, singleLine = true, shape = RoundedCornerShape(14.dp),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String = "Delete", onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm, color = Fin.danger) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
fun Pill(text: String, color: Color) {
    Text(text, Modifier.clip(CircleShape).background(color.copy(.15f)).padding(horizontal = 10.dp, vertical = 3.dp),
        color = color, style = MaterialTheme.typography.labelMedium)
}

val ScreenPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp)
