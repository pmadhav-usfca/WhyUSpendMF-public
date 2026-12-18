@file:OptIn(ExperimentalMaterial3Api::class)

package com.whyuspendmf.app.ui

import com.whyuspendmf.app.data.PlaidApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whyuspendmf.app.data.AccountUi
import com.whyuspendmf.app.data.ConnectionUi

@Composable
fun MoreScreen(state: UiState, vm: AppViewModel) {
    when (state.page) {
        Page.MENU -> MenuPage(state, vm)
        Page.GOALS -> GoalsPage(state, vm)
        Page.RECURRING -> RecurringPage(state, vm)
        Page.REPORTS -> ReportsPage(state, vm)
        Page.ACCOUNTS -> AccountsPage(state, vm)
        Page.CONNECTIONS -> ConnectionsPage(state, vm)
        Page.ALERTS -> AlertsPage(state, vm)
        Page.SETTINGS -> SettingsPage(state, vm)
        Page.CARDS -> CardsPage(state, vm)
        Page.RULES -> RulesPage(state, vm)
        Page.CATEGORIES -> CategoriesPage(state, vm)
        Page.OFFERS -> OffersPage(state, vm)
    }
}

@Composable
private fun MenuPage(state: UiState, vm: AppViewModel) {
    val unread = state.summary?.unreadAlerts ?: 0
    val entries = listOf(
        Triple(Page.CONNECTIONS, "Connections", "${state.connections.size} linked · ${state.summary?.itemsUsed ?: 0} of ${state.summary?.itemCap ?: 10} Trial slots used"),
        Triple(Page.CARDS, "Which card should I use?", "Best card for dining, groceries, travel, rent… and what you missed"),
        Triple(Page.OFFERS, "Card offers", offersSubtitle(state)),
        Triple(Page.CATEGORIES, "Categories & tags", "${state.categories.count { it.custom }} of your own · ${state.tags.size} tag(s)"),
        Triple(Page.RULES, "Rules", "${state.rules.size} rule(s): category, rename, tag or exclude automatically"),
        Triple(Page.GOALS, "Goals", "${state.goals.size} goal(s)"),
        Triple(Page.RECURRING, "Recurring", "${state.recurring.size} bills, subscriptions and paychecks"),
        Triple(Page.REPORTS, "Reports", "Cash flow, spending by category and by tag"),
        Triple(Page.ACCOUNTS, "Accounts", "Add a home, car, crypto or other account by hand"),
        Triple(Page.ALERTS, "Alerts", if (unread > 0) "$unread new" else "Card due dates, low cash, large charges"),
        Triple(Page.SETTINGS, "Settings & backup", "Plaid keys, alert rules, export / import, erase"),
    )
    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
        items(entries, key = { it.first.name }) { (page, title, sub) ->
            Column(Modifier.fillMaxWidth().clickable { vm.openPage(page) }.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider()
        }
    }
}

// --- Goals --------------------------------------------------------------------------------------
@Composable
private fun GoalsPage(state: UiState, vm: AppViewModel) {
    var adding by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Button(onClick = { adding = true }) { Text("Add a goal") } }
        if (state.goals.isEmpty()) item { Text("Goals track savings in the accounts you pick, e.g. an emergency fund in Discover savings.") }
        items(state.goals, key = { "goal-" + it.id }) { g ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row { Text(g.name, Modifier.weight(1f), fontWeight = FontWeight.Medium); Text("${money0(g.progress.saved)} / ${money0(g.target)}") }
                    LinearProgressIndicator(progress = { g.progress.fraction.toFloat() }, modifier = Modifier.fillMaxWidth())
                    val byText = g.targetDate?.let { " by ${shortDate(it)} ${it.take(4)}" } ?: ""
                    Text(g.progress.monthlyNeeded?.let { "Save ${money0(it)}/month to reach it$byText" } ?: "No target date",
                        style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { vm.deleteGoal(g.id) }) { Text("Delete") }
                }
            }
        }
    }
    if (adding) {
        GoalDialog(state.accounts.filter { it.type == "depository" || it.type == "investment" || it.type == "brokerage" },
            onDismiss = { adding = false }) { name, target, date, ids, onlyNew ->
            vm.addGoal(name, target, date, ids, onlyNew); adding = false
        }
    }
}

@Composable
private fun GoalDialog(accounts: List<AccountUi>, onDismiss: () -> Unit, onSave: (String, Double, String?, List<String>, Boolean) -> Unit) {
    var name by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    var onlyNew by remember { mutableStateOf(true) }
    val picked = remember { mutableStateListOf<String>() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New goal") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(target, { target = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Target ($)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(date, { date = it }, label = { Text("Target date (YYYY-MM-DD, optional)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                Text("Counts the balance of:", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                LazyColumn(Modifier.heightIn(max = 180.dp)) {
                    items(accounts, key = { "ga-" + it.id }) { a ->
                        Row(Modifier.fillMaxWidth().clickable { if (a.id in picked) picked.remove(a.id) else picked.add(a.id) },
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = a.id in picked, onCheckedChange = { if (it) picked.add(a.id) else picked.remove(a.id) })
                            Text(a.label + maskOf(a.mask), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = onlyNew, onCheckedChange = { onlyNew = it })
                    Text("Count only money added from today")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, target.toDoubleOrNull() ?: 0.0, date.ifBlank { null }, picked.toList(), onlyNew) },
                enabled = name.isNotBlank() && (target.toDoubleOrNull() ?: 0.0) > 0) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// --- Recurring ------------------------------------------------------------------------------------
@Composable
private fun RecurringPage(state: UiState, vm: AppViewModel) {
    val bills = state.recurring.filter { it.amount < 0 }
    val income = state.recurring.filter { it.amount > 0 }
    val monthly = bills.sumOf { r ->
        when (r.cadence) { "weekly" -> r.amount * 52 / 12; "biweekly" -> r.amount * 26 / 12; "quarterly" -> r.amount / 3
            "yearly" -> r.amount / 12; else -> r.amount }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Text("Found automatically from your history (3+ regular charges). About ${money0(-monthly)}/month in bills and subscriptions.",
                style = MaterialTheme.typography.bodyMedium)
        }
        if (bills.isNotEmpty()) item(key = "h-bills") { SectionHeader("Bills & subscriptions") }
        items(bills, key = { it.id }) { r -> RecurringRow(r.name, r.cadence, r.amount, r.varies, r.nextDate, r.category) { vm.hideRecurring(r.id) } }
        if (income.isNotEmpty()) item(key = "h-income") { SectionHeader("Income") }
        items(income, key = { it.id }) { r -> RecurringRow(r.name, r.cadence, r.amount, r.varies, r.nextDate, r.category) { vm.hideRecurring(r.id) } }
    }
}

@Composable
private fun RecurringRow(name: String, cadence: String, amount: Double, varies: Boolean, next: String, category: String?, onHide: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$cadence · next ${shortDate(next)}${category?.let { " · $it" } ?: ""}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text((if (varies) "≈ " else "") + money(amount), color = if (amount > 0) Positive else Color.Unspecified)
        TextButton(onClick = onHide) { Text("Hide") }
    }
}

// --- Reports --------------------------------------------------------------------------------------
@Composable
private fun ReportsPage(state: UiState, vm: AppViewModel) {
    val full = state.cashFlow.dropLast(1)
    val avgIn = if (full.isEmpty()) 0.0 else full.map { it.income }.average()
    val avgOut = if (full.isEmpty()) 0.0 else full.map { it.spending }.average()
    val max = state.spendByCategory.maxOfOrNull { it.second } ?: 0.0
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { SectionHeader("Cash flow, last 12 months") }
        item { CashFlowBars(state.cashFlow) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Labeled("Avg income", money0(avgIn), Positive)
                Labeled("Avg spending", money0(avgOut), Negative)
                Labeled("Savings rate", if (avgIn > 0) "${((avgIn - avgOut) / avgIn * 100).toInt()}%" else "—")
            }
        }
        items(state.cashFlow.reversed(), key = { "cf-" + it.month }) { f ->
            Row(Modifier.fillMaxWidth()) {
                Text(f.month, Modifier.width(80.dp), style = MaterialTheme.typography.bodySmall)
                Text("in ${money0(f.income)}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Positive)
                Text("out ${money0(f.spending)}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Text("net ${money0(f.income - f.spending)}", style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                TextButton(onClick = { vm.shiftReportMonth(-1) }) { Text("‹") }
                Text("Spending by category · ${monthTitle(state.reportMonth)}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { vm.shiftReportMonth(1) }) { Text("›") }
            }
        }
        if (state.spendByCategory.isEmpty()) item { Text("No spending recorded for this month.") }
        items(state.spendByCategory, key = { "sc-" + it.first }) { (cat, v) ->
            Column(Modifier.clickable { vm.showInActivity(com.whyuspendmf.app.data.TxnFilter(category = cat,
                from = state.reportMonth.atDay(1).toString(), to = state.reportMonth.atEndOfMonth().toString())) }) {
                HBar(cat, v, max, color = state.categoryColor(cat))
            }
        }
        val tags = state.tags.filter { it.count > 0 }
        if (tags.isNotEmpty()) {
            item { SectionHeader("Spending by tag", "all time") }
            val tagMax = tags.maxOf { kotlin.math.abs(it.spent) }
            items(tags, key = { "tg-" + it.name }) { t ->
                Column(Modifier.clickable { vm.showInActivity(com.whyuspendmf.app.data.TxnFilter(tag = t.name)) }) {
                    HBar("#${t.name} · ${t.count}", kotlin.math.abs(t.spent), tagMax, money0(t.spent))
                }
            }
        }
    }
}

// --- Accounts (manual) --------------------------------------------------------------------------------
@Composable
private fun AccountsPage(state: UiState, vm: AppViewModel) {
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AccountUi?>(null) }
    var coloring by remember { mutableStateOf<AccountUi?>(null) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Button(onClick = { adding = true }) { Text("Add a manual account") } }
        item {
            Text("For things Plaid can't link: your home's value, a car, a crypto wallet, a personal loan. Update the balance whenever you like.",
                style = MaterialTheme.typography.bodySmall)
        }
        items(state.accounts.filter { it.manual }, key = { "m-" + it.id }) { a ->
            Card(Modifier.fillMaxWidth().clickable { editing = a }) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    AccountBadge(a.label, argb(a.color))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.name)
                        Text(listOfNotNull(a.subtype ?: a.type, a.nickname?.takeIf { it.isNotBlank() }?.let { "shown as “$it”" })
                            .joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(money(a.current))
                }
            }
        }
        item { SectionHeader("Linked accounts") }
        item {
            Text("Tap an account to give it a nickname or change its color. Both show everywhere in the app except " +
                "this page and Connections, which keep the bank's own names.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(state.accounts.filter { !it.manual }, key = { "l-" + it.id }) { a ->
            Row(Modifier.fillMaxWidth().clickable { coloring = a }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                AccountBadge(a.label, argb(a.color), 30.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("${a.institution} · ${a.name}${maskOf(a.mask)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    a.nickname?.takeIf { it.isNotBlank() }?.let {
                        Text("shown as “$it”", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(money(a.current))
            }
        }
    }
    if (adding) ManualDialog(onDismiss = { adding = false }) { n, k, b -> vm.addManual(n, k, b); adding = false }
    editing?.let { a ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(a.name) },
            text = {
                Column {
                    UpdateBalance(a) { v -> vm.setManualBalance(a.id, v); editing = null }
                    TextButton(onClick = { coloring = a; editing = null }) { Text("Nickname & color") }
                }
            },
            confirmButton = { TextButton(onClick = { vm.deleteManual(a.id); editing = null }) { Text("Delete account") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Close") } },
        )
    }
    coloring?.let { a ->
        AccountEditDialog(a, onDismiss = { coloring = null }) { nick, colorChanged, color ->
            vm.editAccount(a.id, nick, colorChanged, color); coloring = null
        }
    }
}

internal fun accountEditTitle(a: AccountUi): String =
    listOfNotNull(a.institution.takeIf { !a.manual }, a.name).joinToString(" · ") + maskOf(a.mask)

/** The editor's fields: nickname, what it's used for, and the color (null = automatic). */
@Composable
internal fun AccountEditForm(a: AccountUi, nick: String, onNick: (String) -> Unit, color: Long?, onPickColor: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(nick, { onNick(it.take(40)) }, singleLine = true, label = { Text("Nickname") },
            placeholder = { Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }, modifier = Modifier.fillMaxWidth())
        Text("Used on Home, Activity, Budget, Invest, Which card?, Rules, Goals and alerts. Leave it empty to use the bank's name.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().clickable(onClick = onPickColor).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            AccountBadge(nick.ifBlank { a.name }, argb(color ?: a.color))
            Spacer(Modifier.width(12.dp))
            Text("Color" + if (color == null) " (automatic)" else "", Modifier.weight(1f))
            Text("Change", color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Nickname and color for one account. Blank nickname = the bank's name. */
@Composable
private fun AccountEditDialog(a: AccountUi, onDismiss: () -> Unit, onSave: (String?, Boolean, Long?) -> Unit) {
    var nick by remember { mutableStateOf(a.nickname.orEmpty()) }
    var color by remember { mutableStateOf<Long?>(a.color) }       // null = automatic
    var colorChanged by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(accountEditTitle(a)) },
        text = { AccountEditForm(a, nick, { nick = it }, color) { picking = true } },
        confirmButton = { TextButton(onClick = { onSave(nick.trim().ifEmpty { null }, colorChanged, color) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (picking) ColorPickerDialog("Color for ${nick.ifBlank { a.name }}", color, onDismiss = { picking = false }) {
        color = it; colorChanged = true; picking = false
    }
}

@Composable
private fun UpdateBalance(a: AccountUi, onSave: (Double) -> Unit) {
    var v by remember { mutableStateOf(a.current?.toString() ?: "") }
    Column {
        OutlinedTextField(v, { v = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Current value ($)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        Button(onClick = { v.toDoubleOrNull()?.let(onSave) }, modifier = Modifier.padding(top = 8.dp)) { Text("Update balance") }
    }
}

@Composable
private fun ManualDialog(onDismiss: () -> Unit, onSave: (String, String, Double) -> Unit) {
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("Real estate") }
    var balance by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manual account") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                for (row in listOf(listOf("Real estate", "Vehicle", "Crypto"), listOf("Cash", "Loan", "Other"))) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (k in row) FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k) })
                    }
                }
                OutlinedTextField(balance, { balance = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text(if (kind == "Loan") "Amount owed ($)" else "Value ($)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, kind, balance.toDoubleOrNull() ?: 0.0) }, enabled = name.isNotBlank()) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// --- Connections ------------------------------------------------------------------------------------
@Composable
private fun ConnectionsPage(state: UiState, vm: AppViewModel) {
    var confirmMode by remember { mutableStateOf<String?>(null) }
    var confirmRemove by remember { mutableStateOf<ConnectionUi?>(null) }
    var confirmInvest by remember { mutableStateOf<ConnectionUi?>(null) }
    val used = state.summary?.itemsUsed ?: 0
    val cap = state.summary?.itemCap ?: 10
    val hasKeys = state.summary?.hasKeys == true
    val live = state.summary?.environment == "production"
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (live) "$used of $cap Plaid Trial connections used" else "Sandbox: $used test connection(s), no limit",
                        style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator(progress = { (used.toFloat() / cap).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    Text("Each bank login uses one slot, and removing a connection does not give it back. " +
                        "If a bank breaks, use Reconnect. Moving phones? Use Settings → Export so nothing has to be re-linked.",
                        style = MaterialTheme.typography.bodySmall)
                    if (state.summary?.environment != "production") {
                        Text("You're in Sandbox (test data, no slots used). Switch to Production in Settings when your Trial is approved.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        if (!hasKeys) item { Banner("Add your Plaid keys first", true) { vm.openPage(Page.SETTINGS) } }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { confirmMode = "banking" }, enabled = hasKeys && (!live || used < cap), modifier = Modifier.fillMaxWidth()) {
                    Text("Add a card or bank account")
                }
                OutlinedButton(onClick = { confirmMode = "investments" }, enabled = hasKeys && (!live || used < cap), modifier = Modifier.fillMaxWidth()) {
                    Text("Add a 401(k), HSA or brokerage")
                }
            }
        }
        if (state.connections.isNotEmpty()) item { SectionHeader("Connected") }
        items(state.connections, key = { "c-" + it.id }) { c ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(c.institution, style = MaterialTheme.typography.titleMedium)
                    Text("${c.accounts} account(s) · ${c.pulls} · synced ${ago(c.lastSync)}",
                        style = MaterialTheme.typography.bodySmall)
                    if (c.needsRelink) Text("Needs sign-in again (${c.errorCode ?: c.status})", color = Negative, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (c.needsRelink) Button(onClick = { vm.startLink(null, c.id) }) { Text("Reconnect") }
                        if (!c.hasInvestments && !c.needsRelink) {
                            TextButton(onClick = { confirmInvest = c }, enabled = hasKeys) { Text("Add investments") }
                        }
                        TextButton(onClick = { confirmRemove = c }) { Text("Remove") }
                    }
                }
            }
        }
    }
    confirmMode?.let { mode ->
        AlertDialog(
            onDismissRequest = { confirmMode = null },
            title = { Text(if (mode == "investments") "Add a 401(k), HSA or brokerage" else "Add a card or bank") },
            text = {
                Text("Plaid opens and you sign in to your bank there; your bank password never reaches this app. " +
                    (if (state.summary?.environment == "production") "This uses 1 of your $cap Trial slots (${cap - used} left). " else "Sandbox: sign in with user_good / pass_good. ") +
                    "Select every account at that bank on the account screen.")
            },
            confirmButton = { TextButton(onClick = { vm.startLink(mode, null); confirmMode = null }) { Text("Continue") } },
            dismissButton = { TextButton(onClick = { confirmMode = null }) { Text("Cancel") } },
        )
    }
    confirmInvest?.let { c ->
        AlertDialog(
            onDismissRequest = { confirmInvest = null },
            title = { Text("Add investments to ${c.institution}?") },
            text = {
                Text("For a brokerage, 401(k) or HSA that was linked as a bank. Plaid opens for this same login: sign in if it " +
                    "asks, allow investments, and tick your investment accounts on the account screen. Holdings are added; " +
                    "transactions and history stay as they are. It reuses this connection, so no Trial slot is used.")
            },
            confirmButton = {
                TextButton(onClick = { vm.startLink(PlaidApi.MODE_ADD_INVESTMENTS, c.id); confirmInvest = null }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { confirmInvest = null }) { Text("Cancel") } },
        )
    }
    confirmRemove?.let { c ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove ${c.institution}?") },
            text = { Text("Its accounts and history are deleted from this phone and Plaid access is revoked. On the Trial plan the slot is not returned.") },
            confirmButton = { TextButton(onClick = { vm.removeConnection(c); confirmRemove = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("Keep") } },
        )
    }
}

// --- Alerts -------------------------------------------------------------------------------------------
@Composable
private fun AlertsPage(state: UiState, vm: AppViewModel) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.alerts.any { !it.read }) item { OutlinedButton(onClick = { vm.markAlertsRead() }) { Text("Mark all read") } }
        if (state.alerts.isEmpty()) item { Text("No alerts yet. Card due dates, low checking, large charges and broken connections show up here and as notifications.") }
        items(state.alerts, key = { "al-" + it.id }) { a ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(a.message, fontWeight = if (a.read) FontWeight.Normal else FontWeight.SemiBold)
                    Text("${a.kind.replace('_', ' ')} · ${shortDate(a.createdAt)}", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

// --- Settings & backup -----------------------------------------------------------------------------------
@Composable
private fun SettingsPage(state: UiState, vm: AppViewModel) {
    val st = state.settings
    var clientId by remember(st.clientId) { mutableStateOf(st.clientId) }
    var sandbox by remember { mutableStateOf("") }
    var production by remember { mutableStateOf("") }
    var dueDays by remember(st.dueDays) { mutableStateOf(st.dueDays) }
    var buffer by remember(st.buffer) { mutableStateOf(st.buffer.substringBefore(".")) }
    var large by remember(st.large) { mutableStateOf(st.large.substringBefore(".")) }
    var passDialog by remember { mutableStateOf<String?>(null) }   // "export" | "import"
    var eraseDialog by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SectionHeader("Plaid keys") }
        item {
            Text("From dashboard.plaid.com → Developers → Keys. Stored only in this phone's encrypted database, never in the app file.",
                style = MaterialTheme.typography.bodySmall)
        }
        item { OutlinedTextField(clientId, { clientId = it.trim() }, label = { Text("client_id") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item {
            OutlinedTextField(sandbox, { sandbox = it.trim() }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text(if (st.hasSandboxSecret) "Sandbox secret (saved; type to replace)" else "Sandbox secret") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false))
        }
        item {
            OutlinedTextField(production, { production = it.trim() }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text(if (st.hasProductionSecret) "Production secret (saved; type to replace)" else "Production secret (after Trial approval)") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false))
        }
        item {
            Button(onClick = { vm.savePlaidKeys(clientId, sandbox, production); sandbox = ""; production = "" }, enabled = clientId.isNotBlank()) {
                Text("Save keys")
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Environment", Modifier.weight(1f))
                FilterChip(selected = st.env == "sandbox", onClick = { vm.setEnvironment("sandbox") }, label = { Text("Sandbox") })
                FilterChip(selected = st.env == "production", onClick = { vm.setEnvironment("production") }, label = { Text("Production (Trial)") })
            }
        }

        item { SectionHeader("Appearance") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Theme", Modifier.weight(1f))
                for ((mode, label) in listOf("system" to "System", "light" to "Light", "dark" to "Dark")) {
                    FilterChip(selected = state.theme == mode, onClick = { vm.setTheme(mode) }, label = { Text(label) })
                }
            }
        }

        item { SectionHeader("Alerts") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField("Due within (days)", dueDays, Modifier.weight(1f)) { dueDays = it }
                NumberField("Low checking ($)", buffer, Modifier.weight(1f)) { buffer = it }
                NumberField("Large charge ($)", large, Modifier.weight(1f)) { large = it }
            }
        }
        item { OutlinedButton(onClick = { vm.saveAlertSettings(dueDays, buffer, large) }) { Text("Save alert rules") } }

        item { SectionHeader("Home screen widget") }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Show amounts on the widget")
                    Text("Long-press your home screen → Widgets → WhyUSpendMF to add it. Turn this off to show •••• instead of numbers.",
                        style = MaterialTheme.typography.bodySmall)
                }
                androidx.compose.material3.Switch(checked = st.widgetAmounts, onCheckedChange = { vm.setWidgetAmounts(it) })
            }
        }

        item { SectionHeader("Move to a new phone") }
        item {
            Text("Export saves everything (accounts, history, budgets, goals, rules, and your Plaid keys and connections) " +
                "to one file encrypted with a passphrase you choose. Import it on the new phone and every bank keeps working " +
                "with no re-linking and no new Trial slots. Anyone with the file and passphrase can read your accounts, so store it carefully.",
                style = MaterialTheme.typography.bodySmall)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { passDialog = "export" }) { Text("Export backup") }
                OutlinedButton(onClick = { passDialog = "import" }) { Text("Import backup") }
            }
        }
        item { OutlinedButton(onClick = { vm.beginCsv() }) { Text("Export transactions as CSV (not encrypted)") } }

        item { SectionHeader("Danger zone") }
        item {
            TextButton(onClick = { eraseDialog = true }) { Text("Erase all data on this phone", color = Negative) }
        }
        item {
            Text("WhyUSpendMF · data stays on this phone · Plaid ${if (st.env == "production") "Production (Trial)" else "Sandbox"}",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    passDialog?.let { mode -> PassphraseDialog(mode == "export", onDismiss = { passDialog = null }) { p ->
        if (mode == "export") vm.beginExport(p) else vm.beginImport(p); passDialog = null } }
    if (eraseDialog) {
        var typed by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { eraseDialog = false },
            title = { Text("Erase everything?") },
            text = {
                Column {
                    Text("Deletes all data and your Plaid keys from this phone. Your bank connections stay active at Plaid, " +
                        "but without a backup they can't be recovered and re-linking uses new Trial slots. Type ERASE to confirm.")
                    OutlinedTextField(typed, { typed = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(onClick = { vm.eraseAll(); eraseDialog = false }, enabled = typed == "ERASE") { Text("Erase") } },
            dismissButton = { TextButton(onClick = { eraseDialog = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun NumberField(label: String, value: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(value, { onChange(it.filter { c -> c.isDigit() }) }, label = { Text(label, maxLines = 1) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = modifier)
}

@Composable
private fun PassphraseDialog(export: Boolean, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    val ok = if (export) p1.length >= 12 && p1 == p2 else p1.isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (export) "Backup passphrase" else "Passphrase for this backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (export) Text("At least 12 characters. There is no way to recover it, so save it in your password manager.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(p1, { p1 = it }, label = { Text("Passphrase") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false))
                if (export) OutlinedTextField(p2, { p2 = it }, label = { Text("Repeat passphrase") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false))
            }
        },
        confirmButton = { TextButton(onClick = { onOk(p1) }, enabled = ok) { Text(if (export) "Choose where to save" else "Choose file") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
