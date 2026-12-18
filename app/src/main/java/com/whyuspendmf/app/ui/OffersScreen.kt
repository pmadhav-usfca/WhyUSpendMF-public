@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.whyuspendmf.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.mutableStateListOf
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
import com.whyuspendmf.app.core.CardOffer
import com.whyuspendmf.app.core.Offers
import com.whyuspendmf.app.data.AccountUi
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Accent for offer rewards: the same dark purple family as the bottom bar. */
private val OfferPurple = Color(0xFF6B4FB8)

/** Cards and accounts that can carry offers: credit cards first, then checking (Chase Offers also run on debit cards). */
internal fun UiState.offerCards(): List<AccountUi> =
    accounts.filter { it.type == "credit" } + accounts.filter { it.type == "depository" && it.subtype == "checking" }

internal fun offersSubtitle(state: UiState): String {
    val today = LocalDate.now()
    val live = state.offers.filter { Offers.active(it, today) }
    if (live.isEmpty()) return "Which card has a deal where: add Chase, Amex, Capital One offers"
    val cards = live.map { it.accountId }.distinct().size
    return "${live.size} offer${if (live.size == 1) "" else "s"} on $cards card${if (cards == 1) "" else "s"}"
}

private fun expiresText(d: LocalDate?, today: LocalDate): String? {
    d ?: return null
    val days = ChronoUnit.DAYS.between(today, d)
    return when {
        days < 0 -> "Expired ${shortDate(d.toString())}"
        days == 0L -> "Ends today"
        days <= 7 -> "$days day${if (days == 1L) "" else "s"} left"
        else -> "Ends ${shortDate(d.toString())}"
    }
}

private fun amt(v: Double): String = if (v % 1.0 == 0.0) "%.0f".format(Locale.US, v) else "%.2f".format(Locale.US, v)

// --- Card offers ----------------------------------------------------------------------------------------
@Composable
fun OffersPage(state: UiState, vm: AppViewModel) {
    val today = LocalDate.now()
    var query by remember { mutableStateOf("") }
    var cardFilter by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<CardOffer?>(null) }
    var pickingCard by remember { mutableStateOf(false) }
    val cards = state.offerCards()
    val byId = state.accounts.associateBy { it.id }
    val live = state.offers.filter { Offers.active(it, today) }
    val expired = state.offers.filter { !Offers.active(it, today) }
    val shown = live
        .filter { cardFilter == null || it.accountId == cardFilter }
        .filter { query.isBlank() || Offers.matches(it.merchant, query) || it.merchant.contains(query.trim(), ignoreCase = true) }
        .sortedWith(compareBy<CardOffer> { it.merchant.lowercase() }.thenByDescending { Offers.estimate(it, 50.0) })
    val newOffer = { CardOffer(accountId = cardFilter ?: cards.firstOrNull()?.id ?: "", merchant = query.trim(), reward = "") }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Where are you shopping?") }, placeholder = { Text("e.g. Disney+, Whole Foods, Uber Eats") })
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { editing = newOffer() }, enabled = cards.isNotEmpty()) { Text("Add offer") }
                OutlinedButton(onClick = {
                    if (cards.size == 1) vm.beginOfferScreenshot(cards.first().id) else pickingCard = true
                }, enabled = cards.isNotEmpty()) { Text("Read a screenshot") }
            }
        }
        if (cards.isEmpty()) item { Banner("No cards yet. Connect your cards under More → Connections.") { vm.openPage(Page.CONNECTIONS) } }
        if (live.isNotEmpty()) item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = cardFilter == null, onClick = { cardFilter = null }, label = { Text("All cards · ${live.size}") })
                for (c in cards) {
                    val n = live.count { it.accountId == c.id }
                    if (n > 0) FilterChip(selected = cardFilter == c.id, onClick = { cardFilter = if (cardFilter == c.id) null else c.id },
                        leadingIcon = { ColorDot(argb(c.color)) }, label = { Text("${c.label} · $n") })
                }
            }
        }
        if (query.isNotBlank()) item {
            val best = shown.maxByOrNull { Offers.estimate(it, 50.0) }
            if (best == null) Text("No offer for \"${query.trim()}\" on your cards. Use the best card for its category under Which card?",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Text("Best: ${byId[best.accountId]?.label ?: "card"}${maskOf(byId[best.accountId]?.mask)} · ${best.reward}" +
                if (!best.added) " (add it in your bank's app first)" else "",
                fontWeight = FontWeight.Medium, color = OfferPurple)
        }
        items(shown.chunked(2), key = { row -> "offers-" + row.joinToString("-") { it.id.toString() } }) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (o in row) OfferTile(o, byId[o.accountId], today, Modifier.weight(1f),
                    onClick = { editing = o }, onToggleAdded = { vm.setOfferAdded(o, !o.added) })
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (state.offers.isEmpty()) item {
            Text("Banks don't share their offers with apps (Plaid included), so add them here: take a screenshot of the offers " +
                "page in your Chase, Amex, Capital One or Bank of America app and tap Read a screenshot. The text is read on " +
                "your phone; the picture isn't stored or sent anywhere.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (expired.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Expired · ${expired.size}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    TextButton(onClick = { vm.clearExpiredOffers() }) { Text("Clear") }
                }
            }
            items(expired, key = { "exp-" + it.id }) { o ->
                Text("${o.merchant} · ${o.reward} · ${byId[o.accountId]?.label ?: "card"}", Modifier.clickable { editing = o },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (state.offers.isNotEmpty()) item {
            Text("✓ = added to the card in your bank's app. Most offers only pay after you add them there.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    editing?.let { o ->
        OfferDialog(o, cards, onDismiss = { editing = null }, onDelete = if (o.id != 0L) ({ vm.deleteOffer(o); editing = null }) else null) {
            vm.saveOffer(it); editing = null
        }
    }
    if (pickingCard) CardPickDialog(cards, "Whose offers are in the screenshot?", onDismiss = { pickingCard = false }) {
        pickingCard = false; vm.beginOfferScreenshot(it)
    }
    state.offerImport?.let { imp ->
        OfferImportDialog(imp, byId[imp.accountId], state.offers.filter { it.accountId == imp.accountId }) { vm.confirmOfferImport(it) }
    }
}

/** One offer tile, laid out like the bank's own: merchant, reward, then which card it's on. */
@Composable
internal fun OfferTile(o: CardOffer, card: AccountUi?, today: LocalDate, modifier: Modifier = Modifier,
                       onClick: () -> Unit = {}, onToggleAdded: () -> Unit = {}) {
    Card(modifier.clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp).heightIn(min = 104.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(o.merchant, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(if (o.added) "✓" else "⊕", Modifier.clickable(onClick = onToggleAdded).padding(start = 6.dp),
                    style = MaterialTheme.typography.titleMedium, color = if (o.added) Positive else OfferPurple)
            }
            Text(o.reward, style = MaterialTheme.typography.titleMedium, color = OfferPurple, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            val terms = listOfNotNull(o.minSpend?.let { "on \$${amt(it)}+" }, o.maxBack?.let { "up to \$${amt(it)}" }).joinToString(" · ")
            if (terms.isNotEmpty()) Text(terms, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f, fill = false))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ColorDot(card?.let { argb(it.color) } ?: Color.Gray, 8.dp)
                Spacer(Modifier.width(6.dp))
                Text((card?.label ?: "Card removed") + maskOf(card?.mask), style = MaterialTheme.typography.labelSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val ends = o.expires
            if (ends != null) Text(expiresText(ends, today) ?: "", style = MaterialTheme.typography.labelSmall,
                color = if (ChronoUnit.DAYS.between(today, ends) <= 7) Negative else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CardPickDialog(cards: List<AccountUi>, title: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (c in cards) Row(Modifier.fillMaxWidth().clickable { onPick(c.id) }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    AccountBadge(c.label, argb(c.color), 28.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(c.label + maskOf(c.mask))
                }
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
private fun OfferDialog(offer: CardOffer, cards: List<AccountUi>, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onSave: (CardOffer) -> Unit) {
    var account by remember { mutableStateOf(offer.accountId.ifEmpty { cards.firstOrNull()?.id ?: "" }) }
    var merchant by remember { mutableStateOf(offer.merchant) }
    var reward by remember { mutableStateOf(offer.reward) }
    var minSpend by remember { mutableStateOf(offer.minSpend?.let { amt(it) } ?: "") }
    var maxBack by remember { mutableStateOf(offer.maxBack?.let { amt(it) } ?: "") }
    var expires by remember { mutableStateOf(offer.expires?.toString() ?: "") }
    var note by remember { mutableStateOf(offer.note ?: "") }
    var added by remember { mutableStateOf(offer.added) }
    val exp = expires.trim().takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val expOk = expires.isBlank() || exp != null
    val (pct, fixed) = Offers.parseReward(reward)
    val ok = merchant.isNotBlank() && reward.isNotBlank() && account.isNotEmpty() && expOk
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (offer.id == 0L) "Add an offer" else "Edit offer") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(merchant, { merchant = it }, singleLine = true, label = { Text("Store or restaurant") })
                OutlinedTextField(reward, { reward = it }, singleLine = true, label = { Text("Reward") },
                    placeholder = { Text("5% cash back, \$20 cash back") },
                    supportingText = { Text(when { pct != null -> "${amt(pct)}% back"; fixed != null -> "\$${amt(fixed)} back"; else -> "Write it like the bank does, e.g. 10% cash back" }) })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(minSpend, { minSpend = it }, Modifier.weight(1f), singleLine = true, label = { Text("Min spend \$") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(maxBack, { maxBack = it }, Modifier.weight(1f), singleLine = true, label = { Text("Max back \$") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
                OutlinedTextField(expires, { expires = it }, singleLine = true, label = { Text("Ends (yyyy-mm-dd, optional)") },
                    isError = !expOk)
                OutlinedTextField(note, { note = it }, singleLine = true, label = { Text("Note (optional)") })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Added to card in bank's app", Modifier.weight(1f))
                    Switch(added, { added = it })
                }
                Text("Card", style = MaterialTheme.typography.titleSmall)
                for (c in cards) Row(Modifier.fillMaxWidth().clickable { account = c.id }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(account == c.id, { account = c.id })
                    ColorDot(argb(c.color))
                    Spacer(Modifier.width(8.dp))
                    Text(c.label + maskOf(c.mask), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = ok, onClick = {
                onSave(offer.copy(accountId = account, merchant = merchant.trim(), reward = reward.trim(), percent = pct, fixed = fixed,
                    minSpend = minSpend.replace("$", "").trim().toDoubleOrNull(), maxBack = maxBack.replace("$", "").trim().toDoubleOrNull(),
                    expires = exp, added = added, note = note))
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete", color = Negative) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        })
}

@Composable
private fun OfferImportDialog(imp: OfferImport, card: AccountUi?, existing: List<CardOffer>, onDone: (List<Pair<String, String>>) -> Unit) {
    val keep = remember(imp) { mutableStateListOf(*imp.found.map { true }.toTypedArray()) }
    val known = existing.map { Offers.key(it.merchant) }.toSet()
    AlertDialog(onDismissRequest = { onDone(emptyList()) },
        title = { Text("${imp.found.size} offer${if (imp.found.size == 1) "" else "s"} found") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("For ${card?.label ?: "this card"}${maskOf(card?.mask)}. Untick anything read wrong; you can edit offers later.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                imp.found.forEachIndexed { i, (merchant, reward) ->
                    Row(Modifier.fillMaxWidth().clickable { keep[i] = !keep[i] }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(keep[i], { keep[i] = it })
                        Column(Modifier.weight(1f)) {
                            Text(merchant, fontWeight = FontWeight.Medium)
                            Text(reward + if (Offers.key(merchant) in known) " · updates existing" else "",
                                style = MaterialTheme.typography.bodySmall, color = OfferPurple)
                        }
                    }
                }
            }
        },
        confirmButton = {
            val n = keep.count { it }
            TextButton(enabled = n > 0, onClick = { onDone(imp.found.filterIndexed { i, _ -> keep[i] }) }) { Text("Save $n") }
        },
        dismissButton = { TextButton(onClick = { onDone(emptyList()) }) { Text("Cancel") } })
}

/** In a transaction's details: offers on your cards at this merchant. */
@Composable
internal fun MerchantOffers(state: UiState, merchant: String?) {
    val today = LocalDate.now()
    val hits = Offers.forMerchant(state.offers, merchant, today)
    if (hits.isEmpty()) return
    val byId = state.accounts.associateBy { it.id }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("Card offers here", style = MaterialTheme.typography.titleSmall)
        for (o in hits.take(3)) Text("${o.reward} with ${byId[o.accountId]?.label ?: "card"}${maskOf(byId[o.accountId]?.mask)}" +
            if (o.added) "" else " (not added yet)", style = MaterialTheme.typography.bodySmall, color = OfferPurple)
    }
}
