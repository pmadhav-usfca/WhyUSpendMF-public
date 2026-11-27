@file:OptIn(ExperimentalMaterial3Api::class)

package com.whyuspendmf.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whyuspendmf.app.core.CategoryBudget
import com.whyuspendmf.app.data.HoldingUi

internal val GROUP_LABEL = mapOf("fixed" to "Fixed", "flexible" to "Flexible", "non_monthly" to "Non-monthly")

// --- Budget (Monarch-style category and Flex budgets) ------------------------------------------
@Composable
fun BudgetScreen(state: UiState, vm: AppViewModel) {
    val b = state.budget
    var editing by remember { mutableStateOf<CategoryBudget?>(null) }
    var editIncome by remember { mutableStateOf(false) }
    var addCategory by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { vm.shiftBudgetMonth(-1) }) { Text("‹") }
                Text(monthTitle(state.budgetMonth), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { vm.shiftBudgetMonth(1) }) { Text("›") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = state.budgetStyle == "flex", onClick = { vm.setBudgetStyle("flex") }, label = { Text("Flex") })
                FilterChip(selected = state.budgetStyle == "category", onClick = { vm.setBudgetStyle("category") }, label = { Text("Category") })
            }
        }
        if (b == null) {
            item { Text("Loading…") }
        } else if (state.budgetStyle == "flex") {
            val f = b.flex
            item {
                Card(Modifier.fillMaxWidth().clickable { editIncome = true }) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Flexible spending left", style = MaterialTheme.typography.labelLarge)
                        Text(money0(f.flexibleRemaining), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold,
                            color = if (f.flexibleRemaining < 0) Negative else Positive)
                        BudgetBar(f.flexibleSpent, f.flexiblePool)
                        Text("${money0(f.flexibleSpent)} spent of ${money0(f.flexiblePool)} " +
                            "= expected income ${money0(f.expectedIncome)} − fixed ${money0(f.fixedBudget)} − non-monthly ${money0(f.nonMonthlyBudget)}",
                            style = MaterialTheme.typography.bodySmall)
                        Text("Tap to set expected income · received this month ${money0(b.income)}",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            // Group cards count money rolled over from earlier months, like the category rows below.
            item { GroupCard("Fixed", f.fixedSpent, b.rows.filter { it.group == "fixed" }.sumOf { it.available }) }
            item { GroupCard("Non-monthly", f.nonMonthlySpent, b.rows.filter { it.group == "non_monthly" }.sumOf { it.available }) }
        } else {
            item {
                val budgeted = b.rows.sumOf { it.budget }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Spent ${money0(b.spent)} of ${money0(budgeted)} budgeted", style = MaterialTheme.typography.titleMedium)
                        BudgetBar(b.spent, budgeted)
                        Text("Income this month ${money0(b.income)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        if (b != null) {
            for (group in listOf("fixed", "non_monthly", "flexible")) {
                val rows = b.rows.filter { it.group == group }
                if (rows.isEmpty()) continue
                item(key = "g-$group") { SectionHeader(GROUP_LABEL[group] ?: group) }
                items(rows, key = { "b-" + it.name }) { r ->
                    val cc = state.categoryColor(r.name)
                    Column(Modifier.fillMaxWidth().clickable { editing = r }.padding(vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ColorDot(cc)
                            Spacer(Modifier.width(8.dp))
                            Text(r.name, Modifier.weight(1f))
                            Text(if (r.available > 0 || r.rolloverOn) "${money0(r.spent)} / ${money0(r.available)}" else money0(r.spent),
                                color = if ((r.available > 0 || r.rolloverOn) && r.spent > r.available) Negative else MaterialTheme.colorScheme.onSurface)
                        }
                        if (r.available > 0 || group != "flexible" || state.budgetStyle == "category") BudgetBar(r.spent, r.available, cc)
                        if (r.rolloverOn) Text(
                            "↻ " + (if (r.rollover >= 0) "${money0(r.rollover)} rolled over" else "${money0(-r.rollover)} overspent earlier") +
                                " · ${money0(r.remaining)} left",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (r.remaining < 0) Negative else MaterialTheme.colorScheme.primary)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { addCategory = true }) { Text("Add category") }
                }
                Text("Tap any category to set its monthly budget, move it between Fixed, Flexible and Non-monthly, or roll over " +
                    "unspent money. Only categories with a budget, rollover or spending this month are shown.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    editing?.let { r ->
        BudgetDialog(r, onDismiss = { editing = null }) { amt, grp, roll ->
            vm.setBudget(r.name, amt, grp)
            if (roll != r.rolloverOn) vm.setRollover(r.name, roll, 0.0)
            editing = null
        }
    }
    if (editIncome) {
        AmountDialog("Expected monthly income (after tax)", state.settings.expectedIncome, onDismiss = { editIncome = false }) {
            vm.setExpectedIncome(it); editIncome = false
        }
    }
    if (addCategory) AddCategoryDialog(onDismiss = { addCategory = false }) { n, k, g -> vm.addCategory(n, k, g); addCategory = false }
}

@Composable
private fun GroupCard(title: String, spent: Double, budget: Double) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row { Text(title, Modifier.weight(1f)); Text("${money0(spent)} / ${money0(budget)}") }
            BudgetBar(spent, budget)
        }
    }
}

@Composable
private fun BudgetDialog(r: CategoryBudget, onDismiss: () -> Unit, onSave: (Double, String, Boolean) -> Unit) {
    var amount by remember { mutableStateOf(if (r.budget > 0) r.budget.toInt().toString() else "") }
    var group by remember { mutableStateOf(r.group) }
    var roll by remember { mutableStateOf(r.rolloverOn) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(r.name) },
        text = {
            Column {
                OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Monthly budget ($)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                for ((g, label) in GROUP_LABEL) {
                    Row(Modifier.fillMaxWidth().clickable { group = g }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = group == g, onClick = { group = g })
                        Text(label)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = roll, onCheckedChange = { roll = it })
                    Text("  Roll over unspent money each month")
                }
                if (roll) Text(if (r.rolloverOn) "Carried in this month: ${money0(r.rollover)}"
                    else "Starts this month. Leftover (or overspending) carries into the next month.",
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(amount.toDoubleOrNull() ?: 0.0, group, roll) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun AmountDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var v by remember { mutableStateOf(initial.substringBefore(".")) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(v, { v = it.filter { c -> c.isDigit() || c == '.' || c == '-' } }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton(onClick = { onSave(v) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun AddCategoryDialog(onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("want") }
    var group by remember { mutableStateOf("flexible") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New category") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (k in listOf("need", "want", "income")) FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((g, label) in GROUP_LABEL) FilterChip(selected = group == g, onClick = { group = g }, label = { Text(label) })
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, kind, if (kind == "income") "none" else group) }, enabled = name.isNotBlank()) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// --- Invest -----------------------------------------------------------------------------------
@Composable
fun InvestScreen(state: UiState, vm: AppViewModel) {
    val h = state.holdings
    val total = h.sumOf { it.value ?: 0.0 }
    val withBasis = h.filter { it.costBasis != null && it.value != null }
    val gain = withBasis.sumOf { (it.value ?: 0.0) - (it.costBasis ?: 0.0) }
    val basis = withBasis.sumOf { it.costBasis ?: 0.0 }
    val byType = h.groupBy { securityTypeLabel(it.type) }
        .mapValues { (_, v) -> v.sumOf { it.value ?: 0.0 } }.toList().sortedByDescending { it.second }
    val top = h.groupBy { it.ticker ?: it.name }.mapValues { (_, v) -> v.sumOf { it.value ?: 0.0 } }
        .toList().sortedByDescending { it.second }.take(5)
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("401(k), HSA and brokerage", style = MaterialTheme.typography.labelLarge)
                    Text(money(total), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                    if (withBasis.isNotEmpty()) {
                        Text("${if (gain >= 0) "+" else ""}${money(gain)} (${"%.1f".format(if (basis > 0) gain / basis * 100 else 0.0)}%) vs cost basis",
                            color = if (gain >= 0) Positive else Negative)
                    }
                }
            }
        }
        if (state.invHistory.isNotEmpty()) item { InvestPerformance(state, vm) }
        if (h.isEmpty()) item { Text("No holdings yet. Connect your 401(k), HSA or E*TRADE under More → Connections.") }
        if (byType.isNotEmpty()) {
            item { SectionHeader("Allocation") }
            items(byType, key = { "t-" + it.first }) { (type, v) ->
                HBar(type, v, total, "${money0(v)} · ${"%.0f".format(if (total > 0) v / total * 100 else 0.0)}%")
            }
            item { SectionHeader("Largest positions") }
            items(top, key = { "top-" + it.first }) { (name, v) -> HBar(name, v, top.first().second) }
        }
        h.groupBy { it.accountId }.forEach { (acct, rows) ->
            val first = rows.first()
            item(key = "a-$acct") {
                SectionHeader("${first.institution} · ${first.accountName}", money0(rows.sumOf { it.value ?: 0.0 }), state.accountColor(acct))
            }
            items(rows, key = { it.accountId + "|" + it.securityId }) { HoldingRow(it) }
        }
    }
}

@Composable
private fun HoldingRow(h: HoldingUi) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(h.ticker ?: h.name, fontWeight = FontWeight.Medium)
                if (h.ticker != null) Text(h.name, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${h.quantity?.let { "%,.3f".format(it) } ?: "—"} × ${money(h.price)}", style = MaterialTheme.typography.bodySmall)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(money(h.value), style = MaterialTheme.typography.titleMedium)
                val cb = h.costBasis
                val v = h.value
                if (cb != null && v != null && cb > 0) {
                    val g = v - cb
                    Text("${if (g >= 0) "+" else ""}${"%.1f".format(g / cb * 100)}%", color = if (g >= 0) Positive else Negative,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/** Plaid security types ("etf", "equity", "fixed income", …) as people say them. */
private fun securityTypeLabel(type: String?): String = when (type?.lowercase()) {
    "etf" -> "ETFs"
    "equity" -> "Stocks"
    "mutual fund" -> "Mutual funds"
    "fixed income" -> "Bonds"
    "cash" -> "Cash"
    "derivative" -> "Options"
    "cryptocurrency" -> "Crypto"
    null, "", "other" -> "Other"
    else -> type.replaceFirstChar { it.uppercase() }
}
