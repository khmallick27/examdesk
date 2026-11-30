package com.moneyflow.pulse.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moneyflow.pulse.data.Category
import com.moneyflow.pulse.ui.FinanceViewModel
import com.moneyflow.pulse.ui.components.AppCard
import com.moneyflow.pulse.ui.components.ChipRow
import com.moneyflow.pulse.ui.components.ConfirmDialog
import com.moneyflow.pulse.ui.components.DropdownField
import com.moneyflow.pulse.ui.components.EmojiBadge
import com.moneyflow.pulse.ui.components.ScreenPadding
import com.moneyflow.pulse.ui.theme.Fin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoriesScreen(vm: FinanceViewModel, nav: NavController) {
    val cats by vm.categories.collectAsState()
    var kind by rememberSaveable { mutableStateOf("EXPENSE") }
    var edit by remember { mutableStateOf<Category?>(null) }
    val list = cats.filter { it.kind == kind }
    Column {
        TopBar("Categories", nav, "Unlimited categories and subcategories")
        LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { ChipRow(listOf("EXPENSE", "INCOME"), kind, { if (it == "EXPENSE") "Expense" else "Income" }, { kind = it }) }
            items(list.filter { it.parentId == null }, key = { it.id }) { c ->
                AppCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                    Row(Modifier.clickable { edit = c }, verticalAlignment = Alignment.CenterVertically) {
                        EmojiBadge(c.emoji, Fin.catColor(c.colorIndex), 40.dp); Spacer(Modifier.width(12.dp))
                        Text(c.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { edit = Category(name = "", kind = kind, emoji = c.emoji, colorIndex = c.colorIndex, parentId = c.id) }) { Text("+ Sub") }
                    }
                    list.filter { it.parentId == c.id }.forEach { sc ->
                        Row(Modifier.fillMaxWidth().clickable { edit = sc }.padding(start = 52.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${sc.emoji}  ${sc.name}", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
            item { OutlinedButton(onClick = { edit = Category(name = "", kind = kind, emoji = if (kind == "INCOME") "💰" else "📦", colorIndex = list.size) }, Modifier.fillMaxWidth()) { Text("➕  New category") } }
        }
    }
    edit?.let { c ->
        var name by remember(c) { mutableStateOf(c.name) }
        var emoji by remember(c) { mutableStateOf(c.emoji) }
        var color by remember(c) { mutableStateOf(c.colorIndex) }
        var parent by remember(c) { mutableStateOf(c.parentId) }
        var del by remember(c) { mutableStateOf(false) }
        val roots = cats.filter { it.kind == c.kind && it.parentId == null && it.id != c.id }
        AlertDialog(onDismissRequest = { edit = null }, title = { Text(if (c.id == 0L) "New category" else "Edit category") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(emoji, { if (it.length <= 4) emoji = it }, label = { Text("Emoji") }, singleLine = true, modifier = Modifier.width(80.dp))
                    OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                DropdownField("Parent (for a subcategory)", listOf<Long?>(null) + roots.map { it.id }, parent, { id -> id?.let { i -> roots.firstOrNull { it.id == i }?.name } ?: "None (top level)" }, { parent = it }, Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Fin.cat.indices.forEach { i ->
                        Box(Modifier.size(32.dp).clip(CircleShape).background(Fin.catColor(i)).clickable { color = i }, contentAlignment = Alignment.Center) { if (i == color) Text("✓", color = androidx.compose.ui.graphics.Color.White) }
                    }
                }
                if (c.id != 0L) TextButton(onClick = { del = true }) { Text("Delete category", color = Fin.danger) }
            }
        }, confirmButton = {
            TextButton(onClick = {
                if (name.isBlank()) return@TextButton vm.say("Enter a name")
                vm.saveCategory(c.copy(name = name.trim(), emoji = emoji.ifBlank { "📦" }, colorIndex = color, parentId = parent)); edit = null
            }) { Text("Save") }
        }, dismissButton = { TextButton(onClick = { edit = null }) { Text("Cancel") } })
        if (del) ConfirmDialog("Delete ${c.name}?", "Its transactions become Uncategorised and its subcategories move to top level.", onDismiss = { del = false }) { vm.deleteCategory(c); edit = null }
    }
}

