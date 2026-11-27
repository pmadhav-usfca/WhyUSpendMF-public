@file:OptIn(ExperimentalMaterial3Api::class)

package com.whyuspendmf.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whyuspendmf.app.data.AccountUi
import com.whyuspendmf.app.data.CategoryUi
import com.whyuspendmf.app.core.Rule
import com.whyuspendmf.app.data.TxnUi

// --- Home -------------------------------------------------------------------------------------
@Composable
fun HomeScreen(state: UiState, vm: AppViewModel) {
    val s = state.summary
    val broken = state.connections.filter { it.needsRelink }
    val upcoming = state.recurring.filter { (daysUntil(it.nextDate) ?: 99) in 0..10 }.take(4)
    val groups = listOf(
        "Cash" to listOf("depository"), "Credit cards" to listOf("credit"),
        "Investments, retirement & HSA" to listOf("investment", "brokerage"),
        "Property & other assets" to listOf("other"), "Loans" to listOf("loan"),
    )
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Net worth", style = MaterialTheme.typography.labelLarge)
                    Text(money(s?.netWorth), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        Labeled("Assets", money0(s?.assets))
                        Labeled("Owed", money0(s?.liabilities))
                        state.forecast12?.let { Labeled("In 12 mo at this pace", money0(it)) }
                    }
                    LineChart(state.netWorth.map { it.value })
                }
            }
        }
        if (s != null && !s.hasKeys) item { Banner("Add your Plaid keys to connect accounts → More, Settings", true) { vm.openPage(Page.SETTINGS) } }
        if (broken.isNotEmpty()) item { Banner("${broken.joinToString { it.institution }} needs you to sign in again", true) { vm.openPage(Page.CONNECTIONS) } }
        if ((s?.unreadAlerts ?: 0) > 0) item { Banner("${s?.unreadAlerts} new alert(s)") { vm.openPage(Page.ALERTS) } }
        if (upcoming.isNotEmpty()) {
            item { SectionHeader("Coming up") }
            items(upcoming, key = { "up-" + it.id }) { r ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ColorDot(state.categoryColor(r.category))
                    Spacer(Modifier.width(8.dp))
                    Text("${shortDate(r.nextDate)}  ${r.name}", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text((if (r.varies) "≈ " else "") + money(r.amount), color = if (r.amount > 0) Positive else Color.Unspecified)
                }
            }
        }
        if (state.accounts.isEmpty() && !state.busy) {
            item { Banner("No accounts yet. Connect your cards, HSA, 401(k) and E*TRADE under More → Connections.") { vm.openPage(Page.CONNECTIONS) } }
        }
        groups.forEach { (title, types) ->
            val list = state.accounts.filter { it.type in types }
            if (list.isNotEmpty()) {
                item(key = "h-$title") { SectionHeader(title, money0(list.sumOf { it.current ?: 0.0 })) }
                items(list, key = { it.id }) { a -> if (a.type == "credit") CardRow(a) else AccountRow(a) }
            }
        }
        item {
            Text("Synced ${ago(s?.lastSync)} · Plaid ${if (s?.environment == "production") "Trial (live)" else "Sandbox"}",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AccountRow(a: AccountUi) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            AccountBadge(a.name, argb(a.color))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.name + maskOf(a.mask), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                Text(listOfNotNull(a.institution, a.subtype).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!a.connectionOk) Text("Sign-in needed", color = Negative, style = MaterialTheme.typography.labelSmall)
            }
            Text(money(a.current), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun CardRow(a: AccountUi) {
    val dueIn = daysUntil(a.dueDate)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AccountBadge(a.name, argb(a.color))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.name + maskOf(a.mask), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Text(a.institution, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(money(a.current), style = MaterialTheme.typography.titleMedium)
            }
            a.utilization?.let { u ->
                LinearProgressIndicator(progress = { u.toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(),
                    color = if (u > 0.3) Negative else MaterialTheme.colorScheme.primary)
                Text("${(u * 100).toInt()}% of ${money0(a.limit)} limit", style = MaterialTheme.typography.labelSmall)
            }
            if (a.dueDate != null) {
                val urgent = dueIn != null && dueIn in 0..5 && (a.statementBalance ?: 0.0) > 0
                Text("Statement ${money(a.statementBalance)} · min ${money(a.minimumPayment)} · due ${shortDate(a.dueDate)}" +
                    (if (dueIn != null && dueIn >= 0) " (in $dueIn d)" else ""),
                    style = MaterialTheme.typography.bodySmall, color = if (urgent) Negative else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!a.connectionOk) Text("Sign-in needed", color = Negative, style = MaterialTheme.typography.labelSmall)
        }
    }
}

// --- Activity (transactions) -----------------------------------------------------------------
@Composable
fun ActivityScreen(state: UiState, vm: AppViewModel) {
    var query by rememberSaveable { mutableStateOf(state.txnQuery) }
    var editing by remember { mutableStateOf<TxnUi?>(null) }
    var filtering by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            label = { Text("Search merchant, description or note") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { vm.search(query) }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        FilterChipsRow(state, vm) { filtering = true }
        if (state.txnFilter.active || state.txnFilter.query.isNotBlank()) {
            val out = state.txns.filter { it.amount < 0 }.sumOf { -it.amount }
            val inn = state.txns.filter { it.amount > 0 }.sumOf { it.amount }
            Text("${state.txns.size} transactions · out ${money(out)} · in ${money(inn)}",
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
        }
        if (state.txns.isEmpty()) Text("No transactions match.", Modifier.padding(16.dp))
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(state.txns, key = { it.id }) { t ->
                TxnRow(t) { editing = t }
                HorizontalDivider()
            }
        }
    }
    val current = editing
    if (current != null) {
        TxnDialog(current, state, vm, onDismiss = { editing = null }) { cat, rule, note, name, tags, excluded ->
            vm.editTxn(current, cat, rule, note, name, tags, excluded)
            editing = null
        }
    }
    if (filtering) TxnFilterDialog(state, onDismiss = { filtering = false }) { vm.setFilter(it); filtering = false }
}

@Composable
private fun TxnRow(t: TxnUi, onEdit: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${shortDate(t.date)} · ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ColorDot(argb(t.accountColor), 8.dp)
                Text(" ${t.accountName}${maskOf(t.mask)}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CategoryChip(t.category ?: "Uncategorized", argb(t.categoryColor), onEdit)
                if (t.pending) Text("Pending", style = MaterialTheme.typography.labelSmall)
                if (t.isTransfer) Text("Transfer", style = MaterialTheme.typography.labelSmall)
                if (t.excluded) Text("Excluded", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                if (t.tags.isNotEmpty()) Text(t.tags.joinToString(" ") { "#$it" }, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!t.notes.isNullOrBlank()) Text("Note", style = MaterialTheme.typography.labelSmall)
            }
        }
        Text(money(t.amount), style = MaterialTheme.typography.titleMedium,
            color = if (t.excluded) MaterialTheme.colorScheme.onSurfaceVariant else if (t.amount > 0) Positive else Color.Unspecified)
    }
}

@Composable
internal fun TxnDialog(
    t: TxnUi, state: UiState, vm: AppViewModel, onDismiss: () -> Unit,
    onSave: (category: String, makeRule: Boolean, note: String, displayName: String?, tags: List<String>, excluded: Boolean) -> Unit,
) {
    var picked by remember { mutableStateOf(t.category ?: "") }
    var makeRule by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf(t.notes ?: "") }
    var name by remember { mutableStateOf(t.title) }
    var tags by remember { mutableStateOf(t.tags.joinToString(" ") { "#$it" }) }
    var excluded by remember { mutableStateOf(t.excluded) }
    var pickCategory by remember { mutableStateOf(false) }
    var newCategory by remember { mutableStateOf(false) }
    var makeAdvancedRule by remember { mutableStateOf(false) }
    val tagList = tags.split(' ', ',').map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${money(t.amount)} · ${shortDate(t.date)} · ${t.institution} ${t.accountName}${maskOf(t.mask)}", style = MaterialTheme.typography.bodySmall)
                if (t.name != t.title) Text("Bank description: ${t.name}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { pickCategory = true }, modifier = Modifier.weight(1f)) {
                        if (picked.isNotBlank()) { ColorDot(state.categoryColor(picked)); Spacer(Modifier.width(8.dp)) }
                        Text(picked.ifBlank { "Pick a category" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(onClick = { newCategory = true }) { Text("+ New") }
                }
                if (t.merchant != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = makeRule, onCheckedChange = { makeRule = it })
                        Text("Always use this category for ${t.merchant}")
                    }
                }
                OutlinedTextField(name, { name = it }, label = { Text("Name shown") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(tags, { tags = it }, label = { Text("Tags, e.g. #work #japan-trip") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                val suggestions = state.tags.map { it.name }.filter { s -> tagList.none { it.equals(s, ignoreCase = true) } }.take(6)
                if (suggestions.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (s in suggestions) AssistChip(onClick = { tags = (tags.trim() + " #$s").trim() }, label = { Text("#$s") })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = excluded, onCheckedChange = { excluded = it })
                    Text("  Exclude from budget and reports", Modifier.weight(1f))
                }
                if (excluded) Text("For reimbursable work expenses, one-offs or anything you don't want counted. It still shows here.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { makeAdvancedRule = true }) { Text("Create a rule from this…") }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(picked, makeRule && t.merchant != null, note, name.trim().ifBlank { null }, tagList, excluded) },
                enabled = picked.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (pickCategory) CategoryPicker(state.categories, picked, allowNone = false, onDismiss = { pickCategory = false }) { picked = it ?: picked; pickCategory = false }
    if (newCategory) AddCategoryDialog(onDismiss = { newCategory = false }) { n, k, g -> vm.addCategory(n, k, g); picked = n.trim(); newCategory = false }
    if (makeAdvancedRule) {
        RuleDialog(
            Rule(if (t.merchant != null) "merchant" else "name_contains", t.merchant ?: t.name, t.category, accountId = null,
                amountMin = null, amountMax = null, renameTo = if (name != (t.merchant ?: t.name)) name else null,
                tag = tagList.firstOrNull(), exclude = excluded),
            state.categories, state.accounts, onDismiss = { makeAdvancedRule = false },
        ) { r, apply -> vm.addRule(r, apply); makeAdvancedRule = false }
    }
}
