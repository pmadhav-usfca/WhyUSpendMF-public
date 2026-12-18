@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.whyuspendmf.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import com.whyuspendmf.app.core.Palette
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whyuspendmf.app.core.CardSetup
import com.whyuspendmf.app.core.Performance
import com.whyuspendmf.app.core.Period
import com.whyuspendmf.app.core.RewardCat
import com.whyuspendmf.app.core.Rewards
import com.whyuspendmf.app.core.Rule
import com.whyuspendmf.app.core.Rules
import com.whyuspendmf.app.data.AccountUi
import com.whyuspendmf.app.data.CategoryUi
import com.whyuspendmf.app.data.TxnFilter
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

private fun pct(v: Double): String = "%.1f%%".format(Locale.US, v)
private fun rate(v: Double): String = if (v % 1.0 == 0.0) "%.0f".format(Locale.US, v) else "%.2f".format(Locale.US, v).trimEnd('0').trimEnd('.')
private fun parseMoney(s: String): Double? = s.replace(",", "").replace("$", "").trim().toDoubleOrNull()

// --- Which card should I use ----------------------------------------------------------------------------
@Composable
fun CardsPage(state: UiState, vm: AppViewModel) {
    val today = LocalDate.now()
    var editing by remember { mutableStateOf<CardSetup?>(null) }
    val ranked = Rewards.rank(state.cards, state.rewardCat, today)
    val missed = remember(state.cards, state.rewardSpends) { Rewards.missed(state.cards, state.rewardSpends) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("What are you buying?", style = MaterialTheme.typography.titleMedium) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in RewardCat.entries) FilterChip(selected = state.rewardCat == c, onClick = { vm.setRewardCat(c) }, label = { Text(c.label) })
            }
        }
        val liveOffers = state.offers.count { com.whyuspendmf.app.core.Offers.active(it, today) }
        item {
            Banner(if (liveOffers > 0) "Card offers: $liveOffers deal${if (liveOffers == 1) "" else "s"} at specific stores. Check before you pay →"
                else "Card offers: add your Chase, Amex or Capital One deals to see which card has one where →") { vm.openPage(Page.OFFERS) }
        }
        if (state.cards.isEmpty()) item { Banner("No credit cards yet. Connect your cards under More → Connections.") { vm.openPage(Page.CONNECTIONS) } }
        items(ranked, key = { "pick-" + it.card.accountId }) { p ->
            val best = p === ranked.first() && ranked.size > 1 && p.returnPct > ranked[1].returnPct
            Card(Modifier.fillMaxWidth().clickable { editing = p.card }) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AccountBadge(p.card.name, state.accountColor(p.card.accountId))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text((if (best) "★ " else "") + p.card.name + maskOf(p.card.mask), fontWeight = FontWeight.Medium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(Rewards.preset(p.card.preset)?.name?.let { n -> p.card.variant?.let { "$n $it" } ?: n } ?: "Rates not set: tap to add",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(pct(p.returnPct), style = MaterialTheme.typography.titleLarge, color = if (best) Positive else Color.Unspecified)
                            Text(if (Rewards.isCash(p.card)) "${rate(p.rate)}% back" else "${rate(p.rate)}x ${p.unit}",
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    p.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        item {
            Text("Return = rate × what a point is worth to you (tap a card to set it; 1¢ by default). Rates as of Nov 2026; " +
                "issuers change them, so check yours and edit any rate.", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val worth = missed.filter { it.missed >= 1.0 }
        if (worth.isNotEmpty()) {
            item { SectionHeader("Last 90 days", "≈ ${money0(worth.sumOf { it.missed })} left on the table") }
            items(worth.take(6), key = { "miss-" + it.category.name }) { m ->
                Column(Modifier.fillMaxWidth()) {
                    Row {
                        Text(m.category.label, Modifier.weight(1f))
                        Text("+${money(m.missed)}", color = Negative)
                    }
                    Text("${money0(m.spent)} spent · earned ${money(m.earned)} · ${m.bestCard ?: "best card"} would have earned ${money(m.best)}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    editing?.let { c -> CardSetupDialog(c, onDismiss = { editing = null }) { vm.saveCard(it); editing = null } }
}

@Composable
private fun CardSetupDialog(card: CardSetup, onDismiss: () -> Unit, onSave: (CardSetup) -> Unit) {
    var preset by remember { mutableStateOf(card.preset) }
    var variant by remember { mutableStateOf(card.variant) }
    var choice by remember { mutableStateOf(card.choice) }
    var boost by remember { mutableStateOf(card.boost) }
    var cents by remember { mutableStateOf(card.pointCents?.let { rate(it) } ?: "1") }
    val overrides = remember { mutableStateMapOf<RewardCat, String>().apply { card.overrides.forEach { (k, v) -> put(k, rate(v)) } } }
    val p = Rewards.preset(preset)
    val draft = CardSetup(card.accountId, card.name, card.mask, preset, variant, choice, boost, parseMoney(cents),
        overrides.mapNotNull { (k, v) -> v.toDoubleOrNull()?.let { k to it } }.toMap())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(card.name + maskOf(card.mask), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Card", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (pr in Rewards.PRESETS) FilterChip(selected = preset == pr.id, onClick = { preset = pr.id; variant = pr.variants.firstOrNull(); choice = null },
                        label = { Text(pr.name) })
                    FilterChip(selected = preset == null, onClick = { preset = null }, label = { Text("Other (my own rates)") })
                }
                if (p != null && p.variants.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (v in p.variants) FilterChip(selected = variant == v, onClick = { variant = v }, label = { Text(v) })
                    }
                }
                if (p != null && p.choices.isNotEmpty() && (p.id != "bilt" || variant == "Obsidian")) {
                    Text(p.choiceLabel ?: "Your bonus category", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (c in p.choices) FilterChip(selected = (choice ?: p.choices.first().name) == c.name, onClick = { choice = c.name }, label = { Text(c.label) })
                    }
                }
                if (p != null && p.boosts.isNotEmpty()) {
                    Text("Preferred Rewards bonus", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (b in p.boosts) FilterChip(selected = boost == b, onClick = { boost = b }, label = { Text(if (b == 0.0) "None" else "+${(b * 100).toInt()}%") })
                    }
                }
                if (p == null || !p.cash) {
                    OutlinedTextField(cents, { cents = it.filter { c -> c.isDigit() || c == '.' } }, singleLine = true,
                        label = { Text("One point / mile is worth (¢)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth())
                }
                Text("Rates" + (p?.let { " (${it.asOf}; type to override)" } ?: ""), style = MaterialTheme.typography.labelLarge)
                for (c in RewardCat.entries) {
                    val base = Rewards.earn(draft.copy(overrides = emptyMap(), boost = 0.0), c, LocalDate.now()).rate
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        OutlinedTextField(overrides[c] ?: "", { v -> val f = v.filter { ch -> ch.isDigit() || ch == '.' }; if (f.isEmpty()) overrides.remove(c) else overrides[c] = f },
                            placeholder = { Text(rate(base)) }, singleLine = true, modifier = Modifier.width(90.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(draft) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// --- Rules ---------------------------------------------------------------------------------------------
@Composable
fun RulesPage(state: UiState, vm: AppViewModel) {
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Rule?>(null) }
    val names = state.accounts.associate { it.id to (it.label + maskOf(it.mask)) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Button(onClick = { adding = true }) { Text("Add a rule") } }
        item {
            Text("Rules run on every new transaction: match by merchant or description, account and amount; then set a category, " +
                "rename the merchant, add a tag or leave it out of your budget. Categories you pick by hand always win.",
                style = MaterialTheme.typography.bodySmall)
        }
        if (state.rules.isEmpty()) item { Text("No rules yet. Ticking \"Always use this\" on a transaction also makes one.") }
        items(state.rules, key = { "rule-" + it.id }) { r ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(Rules.describe(r, names[r.accountId]), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { deleting = r }) { Text("Delete") }
                }
            }
        }
    }
    if (adding) RuleDialog(null, state.categories, state.accounts, onDismiss = { adding = false }) { r, apply -> vm.addRule(r, apply); adding = false }
    deleting?.let { r ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this rule?") },
            text = { Text(Rules.describe(r, names[r.accountId])) },
            confirmButton = { TextButton(onClick = { vm.deleteRule(r.id); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep") } },
        )
    }
}

/** prefill: start from a transaction (merchant, account, amount). */
@Composable
fun RuleDialog(prefill: Rule?, categories: List<CategoryUi>, accounts: List<AccountUi>, onDismiss: () -> Unit, onSave: (Rule, Boolean) -> Unit) {
    var matchType by remember { mutableStateOf(prefill?.matchType ?: "name_contains") }
    var pattern by remember { mutableStateOf(prefill?.pattern ?: "") }
    var account by remember { mutableStateOf(prefill?.accountId) }
    var min by remember { mutableStateOf(prefill?.amountMin?.let { "%.2f".format(Locale.US, it) } ?: "") }
    var max by remember { mutableStateOf(prefill?.amountMax?.let { "%.2f".format(Locale.US, it) } ?: "") }
    var category by remember { mutableStateOf(prefill?.category) }
    var rename by remember { mutableStateOf(prefill?.renameTo ?: "") }
    var tag by remember { mutableStateOf(prefill?.tag ?: "") }
    var exclude by remember { mutableStateOf(prefill?.exclude ?: false) }
    var apply by remember { mutableStateOf(true) }
    var pickCategory by remember { mutableStateOf(false) }
    val rule = Rule(matchType, pattern.trim(), category, 20, account, parseMoney(min), parseMoney(max),
        rename.trim().ifBlank { null }, tag.trim().removePrefix("#").ifBlank { null }, exclude)
    val valid = (matchType == "any" || pattern.isNotBlank()) && (category != null || rule.renameTo != null || rule.tag != null || exclude) &&
        (matchType != "any" || account != null || rule.amountMin != null || rule.amountMax != null)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (prefill == null) "New rule" else "Rule from this transaction") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("When", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = matchType == "name_contains", onClick = { matchType = "name_contains" }, label = { Text("Contains") })
                    FilterChip(selected = matchType == "merchant", onClick = { matchType = "merchant" }, label = { Text("Merchant is") })
                    FilterChip(selected = matchType == "any", onClick = { matchType = "any" }, label = { Text("Any merchant") })
                }
                if (matchType != "any") OutlinedTextField(pattern, { pattern = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (matchType == "merchant") "Merchant name" else "Text in merchant or description") })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(min, { min = it.filter { c -> c.isDigit() || c == '.' } }, singleLine = true, label = { Text("Min $") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(max, { max = it.filter { c -> c.isDigit() || c == '.' } }, singleLine = true, label = { Text("Max $") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                Text("Account", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = account == null, onClick = { account = null }, label = { Text("Any") })
                    for (a in accounts.filter { !it.manual }) FilterChip(selected = account == a.id, onClick = { account = a.id },
                        label = { Text(a.label + maskOf(a.mask), maxLines = 1) })
                }
                HorizontalDivider()
                Text("Then", style = MaterialTheme.typography.labelLarge)
                OutlinedButton(onClick = { pickCategory = true }) { Text("Category: " + (category ?: "don't change")) }
                OutlinedTextField(rename, { rename = it }, singleLine = true, label = { Text("Rename merchant to (optional)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(tag, { tag = it.replace(" ", "-") }, singleLine = true, label = { Text("Add tag (optional), e.g. work") }, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = exclude, onCheckedChange = { exclude = it })
                    Text("  Exclude from budget and reports")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = apply, onCheckedChange = { apply = it })
                    Text("Also apply to past transactions")
                }
                if (valid) Text(Rules.describe(rule, accounts.firstOrNull { it.id == account }?.label), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(rule, apply) }, enabled = valid) { Text("Save rule") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (pickCategory) CategoryPicker(categories, category, allowNone = true, onDismiss = { pickCategory = false }) { category = it; pickCategory = false }
}

@Composable
fun CategoryPicker(categories: List<CategoryUi>, current: String?, allowNone: Boolean, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Category") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                if (allowNone) item {
                    Row(Modifier.fillMaxWidth().clickable { onPick(null) }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = current == null, onClick = { onPick(null) }); Text("Don't change")
                    }
                }
                items(categories, key = { "pick-" + it.name }) { c ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(c.name) }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = current == c.name, onClick = { onPick(c.name) })
                        ColorDot(argb(c.color))
                        Spacer(Modifier.width(8.dp))
                        Text(c.name, Modifier.weight(1f))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

// --- Categories & tags -----------------------------------------------------------------------------------
@Composable
fun CategoriesPage(state: UiState, vm: AppViewModel) {
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CategoryUi?>(null) }
    val spent = state.categoryStats.associateBy { it.name }
    val groups = listOf("need" to "Needs", "want" to "Wants", "income" to "Income", "transfer" to "Transfers", "saving" to "Saving & investing")
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { adding = true }) { Text("New category") }
            }
        }
        item {
            Text("Make your own (Education, Kids' sports, Side business…), then pick it on any transaction in Activity. " +
                "Tap a category to rename it, change its color, set a budget, turn on rollover or see its transactions. " +
                "${monthTitle(state.budgetMonth)} totals shown.",
                style = MaterialTheme.typography.bodySmall)
        }
        for ((kind, label) in groups) {
            val list = state.categories.filter { it.kind == kind }
            if (list.isEmpty()) continue
            item(key = "cg-$kind") { SectionHeader(label) }
            items(list, key = { "cat-" + it.name }) { c ->
                val st = spent[c.name]
                Row(Modifier.fillMaxWidth().clickable { editing = c }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ColorDot(argb(c.color), 14.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.name + if (c.custom) "  ·  yours" else "")
                        Text(listOfNotNull(GROUP_LABEL[c.group], c.budget.takeIf { it > 0 }?.let { "budget ${money0(it)}" },
                            "rollover".takeIf { c.rollover }).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(st?.let { "${money0(if (kind == "income") -it.spent else it.spent)} · ${it.count}" } ?: "—",
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        item { SectionHeader("Tags", "${state.tags.size}") }
        if (state.tags.isEmpty()) item {
            Text("No tags yet. Add tags like #work, #japan-trip or #reimbursable on a transaction or with a rule, " +
                "and see each tag's total here.", style = MaterialTheme.typography.bodySmall)
        }
        items(state.tags, key = { "tag-" + it.name }) { t ->
            Row(Modifier.fillMaxWidth().clickable { vm.showInActivity(TxnFilter(tag = t.name)) }.padding(vertical = 6.dp)) {
                Text("#${t.name}", Modifier.weight(1f))
                Text("${money0(t.spent)} · ${t.count}", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    if (adding) AddCategoryDialog(onDismiss = { adding = false }) { n, k, g -> vm.addCategory(n, k, g); adding = false }
    editing?.let { c -> CategoryDialog(c, vm) { editing = null } }
}

@Composable
private fun CategoryDialog(c: CategoryUi, vm: AppViewModel, onClose: () -> Unit) {
    var name by remember { mutableStateOf(c.name) }
    var budget by remember { mutableStateOf(if (c.budget > 0) rate(c.budget) else "") }
    var group by remember { mutableStateOf(c.group) }
    var rollover by remember { mutableStateOf(c.rollover) }
    var startBal by remember { mutableStateOf(if (c.rolloverBalance != 0.0) rate(c.rolloverBalance) else "") }
    var color by remember { mutableStateOf(if (c.customColor) c.color else null) }   // null = automatic
    var pickColor by remember { mutableStateOf(false) }
    val spending = c.kind == "need" || c.kind == "want"
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(c.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().clickable { pickColor = true }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ColorDot(argb(color ?: Palette.category(c.name, null)), 22.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Color" + if (color == null) " (automatic)" else "", Modifier.weight(1f))
                    Text("Change", color = MaterialTheme.colorScheme.primary)
                }
                if (spending) {
                    OutlinedTextField(budget, { budget = it.filter { ch -> ch.isDigit() || ch == '.' } }, singleLine = true,
                        label = { Text("Monthly budget ($)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for ((g, label) in GROUP_LABEL) FilterChip(selected = group == g, onClick = { group = g }, label = { Text(label) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = rollover, onCheckedChange = { rollover = it })
                        Text("  Roll over unspent money", Modifier.weight(1f))
                    }
                    if (rollover) {
                        Text("Each month's leftover (or overspending) carries into the next, starting ${monthTitle(YearMonth.now())}. " +
                            "Good for Travel, gifts and other lumpy costs.", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(startBal, { startBal = it.filter { ch -> ch.isDigit() || ch == '.' || ch == '-' } }, singleLine = true,
                            label = { Text("Already set aside ($, optional)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth())
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.showInActivity(TxnFilter(category = c.name)); onClose() }) { Text("Transactions") }
                    TextButton(onClick = { vm.deleteCategory(c.name); onClose() }) {
                        Text(if (c.custom) "Delete" else "Hide", color = Negative)
                    }
                }
                if (c.custom) Text("Deleting moves its transactions to Other.", style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (color != (if (c.customColor) c.color else null)) vm.setCategoryColor(c.name, color)   // before a rename: the color moves with the row
                if (name.trim() != c.name) vm.renameCategory(c.name, name)
                val target = name.trim().ifBlank { c.name }
                if (spending) {
                    vm.setBudget(target, parseMoney(budget) ?: 0.0, group)
                    if (rollover != c.rollover || (rollover && parseMoney(startBal) != c.rolloverBalance)) {
                        vm.setRollover(target, rollover, parseMoney(startBal) ?: 0.0)
                    }
                }
                onClose()
            }, enabled = name.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
    if (pickColor) ColorPickerDialog("Color for ${c.name}", color, onDismiss = { pickColor = false }) { color = it; pickColor = false }
}

// --- Activity filters --------------------------------------------------------------------------------------
@Composable
fun FilterChipsRow(state: UiState, vm: AppViewModel, onOpen: () -> Unit) {
    val f = state.txnFilter
    val acct = state.accounts.firstOrNull { it.id == f.accountId }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AssistChip(onClick = onOpen, label = { Text(if (f.active) "Filters ✓" else "Filters") })
        if (f.from != null || f.to != null) InputChip(selected = true, onClick = onOpen, label = { Text("${f.from?.let { shortDate(it) } ?: "…"} – ${f.to?.let { shortDate(it) } ?: "…"}") })
        if (f.minAmount != null || f.maxAmount != null) InputChip(selected = true, onClick = onOpen,
            label = { Text("${f.minAmount?.let { money0(it) } ?: "$0"}–${f.maxAmount?.let { money0(it) } ?: "any"}") })
        acct?.let { InputChip(selected = true, onClick = onOpen, label = { Text(it.label + maskOf(it.mask), maxLines = 1) },
            avatar = { ColorDot(argb(it.color)) }) }
        f.category?.let { InputChip(selected = true, onClick = onOpen, label = { Text(it) }, avatar = { ColorDot(state.categoryColor(it)) }) }
        f.tag?.let { InputChip(selected = true, onClick = onOpen, label = { Text("#$it") }) }
        if (f.excludedOnly) InputChip(selected = true, onClick = onOpen, label = { Text("Excluded") })
        if (f.active) TextButton(onClick = { vm.clearFilter() }) { Text("Clear") }
    }
}

@Composable
fun TxnFilterDialog(state: UiState, onDismiss: () -> Unit, onApply: (TxnFilter) -> Unit) {
    val f = state.txnFilter
    var from by remember { mutableStateOf(f.from ?: "") }
    var to by remember { mutableStateOf(f.to ?: "") }
    var min by remember { mutableStateOf(f.minAmount?.let { rate(it) } ?: "") }
    var max by remember { mutableStateOf(f.maxAmount?.let { rate(it) } ?: "") }
    var account by remember { mutableStateOf(f.accountId) }
    var category by remember { mutableStateOf(f.category) }
    var tag by remember { mutableStateOf(f.tag) }
    var excluded by remember { mutableStateOf(f.excludedOnly) }
    var pickCategory by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    fun valid(d: String) = d.isBlank() || runCatching { LocalDate.parse(d) }.isSuccess
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Filter transactions") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Dates", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val presets = listOf(
                        "This month" to (today.withDayOfMonth(1) to today),
                        "Last month" to (today.minusMonths(1).withDayOfMonth(1) to today.withDayOfMonth(1).minusDays(1)),
                        "90 days" to (today.minusDays(90) to today),
                        "This year" to (today.withDayOfYear(1) to today),
                    )
                    for ((label, range) in presets) AssistChip(onClick = { from = range.first.toString(); to = range.second.toString() }, label = { Text(label) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(from, { from = it.trim() }, singleLine = true, isError = !valid(from), label = { Text("From yyyy-mm-dd") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(to, { to = it.trim() }, singleLine = true, isError = !valid(to), label = { Text("To") }, modifier = Modifier.weight(1f))
                }
                Text("Amount", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(min, { min = it.filter { c -> c.isDigit() || c == '.' } }, singleLine = true, label = { Text("Min $") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(max, { max = it.filter { c -> c.isDigit() || c == '.' } }, singleLine = true, label = { Text("Max $") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                Text("Account", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = account == null, onClick = { account = null }, label = { Text("All") })
                    for (a in state.accounts) FilterChip(selected = account == a.id, onClick = { account = a.id }, label = { Text(a.label + maskOf(a.mask), maxLines = 1) })
                }
                OutlinedButton(onClick = { pickCategory = true }) { Text("Category: " + (category ?: "all")) }
                if (state.tags.isNotEmpty()) {
                    Text("Tag", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = tag == null, onClick = { tag = null }, label = { Text("Any") })
                        for (t in state.tags) FilterChip(selected = tag == t.name, onClick = { tag = t.name }, label = { Text("#${t.name}") })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = excluded, onCheckedChange = { excluded = it })
                    Text("Only transactions excluded from budget")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onApply(TxnFilter(f.query, from.ifBlank { null }, to.ifBlank { null }, parseMoney(min), parseMoney(max), account, category, tag, excluded))
            }, enabled = valid(from) && valid(to)) { Text("Show") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (pickCategory) CategoryPicker(state.categories, category, allowNone = true, onDismiss = { pickCategory = false }) { category = it; pickCategory = false }
}

// --- Investment performance --------------------------------------------------------------------------------
@Composable
fun InvestPerformance(state: UiState, vm: AppViewModel) {
    val today = LocalDate.now()
    val from = Performance.periodStart(state.invPeriod, today)
    val total = Performance.combine(state.invHistory.associate { it.id to it.points })
    val perf = Performance.summarize(total, from)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Performance", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                for (p in Period.entries) FilterChip(selected = state.invPeriod == p, onClick = { vm.setInvPeriod(p) }, label = { Text(p.label) },
                    modifier = Modifier.padding(start = 4.dp))
            }
            if (perf == null || perf.points.size < 2) {
                Text("Your history starts today: the app saves a snapshot of every investment account each day it syncs " +
                    "(Plaid only reports today's holdings), so this chart fills in over the coming days.",
                    style = MaterialTheme.typography.bodySmall)
            } else {
                val up = perf.change >= 0
                Text("${if (up) "+" else ""}${money(perf.change)}" + (perf.changePct?.let { " (${if (up) "+" else ""}${pct(it)})" } ?: ""),
                    style = MaterialTheme.typography.headlineSmall, color = if (up) Positive else Negative)
                perf.marketGain?.let { g ->
                    Text("Market gain ${if (g >= 0) "+" else ""}${money(g)}" + (perf.marketGainPct?.let { " (${pct(it)})" } ?: "") +
                        " · added ${money(perf.contributions ?: 0.0)}", style = MaterialTheme.typography.bodySmall)
                }
                LineChart(perf.points.map { it.value })
                Text("${shortDate(perf.start.date.toString())} ${perf.start.date.year} → today" +
                    if (perf.partial) " · history only goes back to ${shortDate(perf.start.date.toString())}" else "",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    val rows = state.invHistory.mapNotNull { a -> Performance.summarize(a.points, from)?.let { a to it } }
    if (rows.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((a, p) in rows) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ColorDot(state.accountColor(a.id))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(state.accountTitle(a.id, a.name, a.institution), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(money0(p.end.value) + (p.marketGain?.let { " · market ${if (it >= 0) "+" else ""}${money0(it)}" } ?: ""),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text((if (p.change >= 0) "+" else "") + (p.changePct?.let { pct(it) } ?: money0(p.change)),
                        color = if (p.change >= 0) Positive else Negative)
                }
            }
        }
    }
}
