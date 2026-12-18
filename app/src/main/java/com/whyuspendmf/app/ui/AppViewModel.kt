package com.whyuspendmf.app.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.plaid.link.result.LinkExit
import com.plaid.link.result.LinkResult
import com.plaid.link.result.LinkSuccess
import com.whyuspendmf.app.R
import com.whyuspendmf.app.WhyUSpendApp
import com.whyuspendmf.app.core.BackupCrypto
import com.whyuspendmf.app.core.CardOffer
import com.whyuspendmf.app.core.CardSetup
import com.whyuspendmf.app.core.DailyMoves
import com.whyuspendmf.app.core.Move
import com.whyuspendmf.app.core.Offers
import com.whyuspendmf.app.core.Period
import com.whyuspendmf.app.core.Planning
import com.whyuspendmf.app.core.RewardCat
import com.whyuspendmf.app.core.Rule
import com.whyuspendmf.app.core.Spend
import com.whyuspendmf.app.core.SpendCalendar
import com.whyuspendmf.app.core.SpendMonth
import com.whyuspendmf.app.data.CategoryStat
import com.whyuspendmf.app.data.InvAccount
import com.whyuspendmf.app.data.TagUi
import com.whyuspendmf.app.data.TxnFilter
import com.whyuspendmf.app.widget.SpendWidget
import com.whyuspendmf.app.data.AccountUi
import com.whyuspendmf.app.data.AlertUi
import com.whyuspendmf.app.data.Backup
import com.whyuspendmf.app.data.BackupInfo
import com.whyuspendmf.app.data.BudgetMonth
import com.whyuspendmf.app.data.CategoryUi
import com.whyuspendmf.app.data.ConnectionUi
import com.whyuspendmf.app.data.DuplicateConnection
import com.whyuspendmf.app.data.InvestmentsNotSupported
import com.whyuspendmf.app.data.NoInvestmentAccounts
import com.whyuspendmf.app.data.PlaidApi
import com.whyuspendmf.app.data.GoalUi
import com.whyuspendmf.app.data.HoldingUi
import com.whyuspendmf.app.data.MissingKeys
import com.whyuspendmf.app.data.MonthFlow
import com.whyuspendmf.app.data.OfferScanner
import com.whyuspendmf.app.data.PlaidException
import com.whyuspendmf.app.data.Point
import com.whyuspendmf.app.data.RecurringUi
import com.whyuspendmf.app.data.SecurityInfo
import com.whyuspendmf.app.data.Summary
import com.whyuspendmf.app.data.TrialCapReached
import com.whyuspendmf.app.data.TxnUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

enum class Tab(val label: String, val icon: Int) {
    HOME("Home", R.drawable.ic_home),
    ACTIVITY("Activity", R.drawable.ic_list),
    BUDGET("Budget", R.drawable.ic_budget),
    INVEST("Invest", R.drawable.ic_trending),
    MORE("More", R.drawable.ic_more),
}

enum class Page(val title: String) {
    MENU("More"), GOALS("Goals"), RECURRING("Recurring"), REPORTS("Reports"), ACCOUNTS("Accounts"),
    CONNECTIONS("Connections"), ALERTS("Alerts"), SETTINGS("Settings & backup"),
    CARDS("Which card?"), RULES("Rules"), CATEGORIES("Categories & tags"), OFFERS("Card offers"),
}

data class SettingsUi(
    val clientId: String = "", val hasSandboxSecret: Boolean = false, val hasProductionSecret: Boolean = false,
    val env: String = "sandbox", val dueDays: String = "5", val buffer: String = "500", val large: String = "500",
    val expectedIncome: String = "",
    val widgetAmounts: Boolean = true,
)

/** Offers read from a screenshot, waiting for you to tick which ones to keep. */
data class OfferImport(val accountId: String, val found: List<Pair<String, String>>)

data class PendingImport(val bytes: ByteArray, val passphrase: CharArray, val info: BackupInfo)

data class UiState(
    val locked: Boolean = true,
    /** "system", "light" or "dark". Kept outside the encrypted database so it also applies to the lock screen. */
    val theme: String = "system",
    val tab: Tab = Tab.HOME,
    val page: Page = Page.MENU,
    val busy: Boolean = false,
    val syncing: Boolean = false,
    val message: String? = null,
    val summary: Summary? = null,
    val accounts: List<AccountUi> = emptyList(),
    val txns: List<TxnUi> = emptyList(),
    val txnQuery: String = "",
    val txnFilter: TxnFilter = TxnFilter(),
    val rules: List<Rule> = emptyList(),
    val tags: List<TagUi> = emptyList(),
    val cards: List<CardSetup> = emptyList(),
    val offers: List<CardOffer> = emptyList(),
    val offerImport: OfferImport? = null,
    val rewardCat: RewardCat = RewardCat.DINING,
    val rewardSpends: List<Spend> = emptyList(),
    val categoryStats: List<CategoryStat> = emptyList(),
    val invHistory: List<InvAccount> = emptyList(),
    val invPeriod: Period = Period.D90,
    val holdings: List<HoldingUi> = emptyList(),
    /** Daily gains and losses of every position (and of accounts that only report a value). */
    val invMoves: List<Move> = emptyList(),
    val securities: Map<String, SecurityInfo> = emptyMap(),
    /** The day picked on the Invest tab (null = the latest day with a move). */
    val invDay: LocalDate? = null,
    /** Home: the month shown in the spending calendar. */
    val homeMonth: YearMonth = YearMonth.now(),
    val calendar: SpendMonth? = null,
    val connections: List<ConnectionUi> = emptyList(),
    val alerts: List<AlertUi> = emptyList(),
    val categories: List<CategoryUi> = emptyList(),
    val budgetMonth: YearMonth = YearMonth.now(),
    val budget: BudgetMonth? = null,
    val budgetStyle: String = "flex",
    val goals: List<GoalUi> = emptyList(),
    val recurring: List<RecurringUi> = emptyList(),
    val cashFlow: List<MonthFlow> = emptyList(),
    val reportMonth: YearMonth = YearMonth.now(),
    val spendByCategory: List<Pair<String, Double>> = emptyList(),
    val netWorth: List<Point> = emptyList(),
    val forecast12: Double? = null,
    val settings: SettingsUi = SettingsUi(),
    val pendingImport: PendingImport? = null,
)

sealed interface UiEvent {
    data class OpenLink(val token: String) : UiEvent
    data class CreateBackupFile(val name: String) : UiEvent
    data object OpenBackupFile : UiEvent
    data class CreateCsvFile(val name: String) : UiEvent
    data object AskNotifications : UiEvent
    data object PickOfferScreenshot : UiEvent
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Application get() = getApplication()
    private val wa: WhyUSpendApp get() = getApplication()
    private val repo get() = wa.repo
    private val engine get() = wa.engine
    private val uiPrefs = app.getSharedPreferences("whyuspendmf_ui", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(UiState(theme = uiPrefs.getString("theme", null) ?: "system"))
    val state: StateFlow<UiState> = _state.asStateFlow()
    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var pendingLinkResult: LinkResult? = null
    private var exportPassphrase: CharArray? = null
    private var importPassphrase: CharArray? = null

    var linkInProgress = false
        private set
    var pickingFile = false
        private set

    fun say(m: String?) = _state.update { it.copy(message = m) }
    fun selectTab(t: Tab) = _state.update { it.copy(tab = t, page = if (t == Tab.MORE) it.page else Page.MENU) }
    fun openPage(p: Page) = _state.update { it.copy(tab = Tab.MORE, page = p) }

    // --- Lock ----------------------------------------------------------------------------
    fun unlocked() {
        _state.update { it.copy(locked = false) }
        refreshAll()
        if (!uiPrefs.getBoolean("asked_notifications", false)) {
            uiPrefs.edit().putBoolean("asked_notifications", true).apply()
            _events.tryEmit(UiEvent.AskNotifications)
        }
        pendingLinkResult?.let { pendingLinkResult = null; handleLinkResult(it) }
        viewModelScope.launch {
            val shouldSync = withContext(Dispatchers.IO) {
                val last = repo.setting("last_sync_at")
                val stale = last == null ||
                    runCatching { Duration.between(Instant.parse(last), Instant.now()).toHours() >= 4 }.getOrDefault(true)
                stale && repo.connections().isNotEmpty() && repo.summary(engine).hasKeys
            }
            if (shouldSync) syncNow(force = false)
        }
    }

    /** Clears every number from memory; the encrypted database stays on disk. */
    fun lock() {
        if (_state.value.locked) return
        _state.value = UiState(locked = true)
    }

    // --- Loading -------------------------------------------------------------------------
    fun refreshAll() {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                val s = _state.value
                val loaded = withContext(Dispatchers.IO) {
                    val summary = repo.summary(engine)
                    val flows = repo.cashFlow(12)
                    val recentNet = flows.dropLast(1).takeLast(3).map { it.income - it.spending }
                    s.copy(
                        busy = false, summary = summary, accounts = repo.accounts(), txns = repo.transactions(s.txnFilter),
                        rules = repo.rules(), tags = repo.tags(), cards = repo.cardSetups(), offers = repo.offers(), rewardSpends = repo.rewardSpends(90),
                        categoryStats = repo.categoryStats(s.budgetMonth), invHistory = repo.investmentHistory(),
                        holdings = repo.holdings(), invMoves = loadMoves(), securities = repo.securities(),
                        calendar = loadCalendar(s.homeMonth), connections = repo.connections(), alerts = repo.alerts(),
                        categories = repo.categories(), budget = repo.budgetMonth(s.budgetMonth), goals = repo.goals(),
                        recurring = repo.recurring(), cashFlow = flows,
                        spendByCategory = repo.spendingByCategory(s.reportMonth.toString()),
                        netWorth = repo.netWorthHistory(365),
                        forecast12 = if (recentNet.isEmpty()) null else Planning.projectNetWorth(summary.netWorth, recentNet, 12).last(),
                        settings = loadSettings(),
                        budgetStyle = repo.setting("budget_style") ?: "flex",
                    )
                }
                _state.update { cur -> loaded.copy(tab = cur.tab, page = cur.page, message = cur.message,
                    syncing = cur.syncing, locked = cur.locked, pendingImport = cur.pendingImport, offerImport = cur.offerImport,
                    txnFilter = cur.txnFilter, rewardCat = cur.rewardCat, invPeriod = cur.invPeriod, invDay = cur.invDay,
                    homeMonth = cur.homeMonth, calendar = if (cur.homeMonth == loaded.homeMonth) loaded.calendar else cur.calendar) }
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    private fun loadSettings() = SettingsUi(
        clientId = repo.setting("plaid_client_id") ?: "",
        hasSandboxSecret = repo.setting("plaid_secret_sandbox") != null,
        hasProductionSecret = repo.setting("plaid_secret_production") != null,
        env = repo.setting("plaid_env") ?: "sandbox",
        dueDays = repo.setting("alert_due_days") ?: "5",
        buffer = repo.setting("low_balance_buffer") ?: "500",
        large = repo.setting("large_txn_threshold") ?: "500",
        expectedIncome = repo.setting("expected_monthly_income") ?: "",
        widgetAmounts = repo.setting("widget_amounts") != "off",
    )

    fun syncNow(force: Boolean = true) {
        if (_state.value.syncing) return
        viewModelScope.launch {
            _state.update { it.copy(syncing = true) }
            try {
                val out = engine.syncAll(force)
                val failed = out.results.filter { !it.ok }
                when {
                    out.results.isEmpty() -> say("No connections yet. Add one under More → Connections.")
                    failed.isEmpty() -> say("Synced ${out.results.size} connection(s)" +
                        if (out.newAlerts.isNotEmpty()) ", ${out.newAlerts.size} new alert(s)." else ".")
                    else -> say("Synced, but ${failed.joinToString { it.institution }} failed. Check Connections.")
                }
            } catch (e: Exception) {
                fail(e)
            } finally {
                _state.update { it.copy(syncing = false) }
                refreshAll()
                refreshWidget()
            }
        }
    }

    private fun refreshWidget() {
        viewModelScope.launch { runCatching { SpendWidget.refresh(ctx) } }
    }

    /** Edits run one at a time, in the order they were made (e.g. a color change, then a rename, from one dialog). */
    private val ioLock = Mutex()

    private fun io(okMessage: String? = null, block: suspend () -> Unit) {
        viewModelScope.launch {          // Main.immediate: the lock is requested right away, in call order
            try {
                ioLock.withLock { withContext(Dispatchers.IO) { block() } }
                if (okMessage != null) say(okMessage)
                refreshAll()
                refreshWidget()
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    // --- Transactions & budget -------------------------------------------------------------
    fun search(q: String) = setFilter(_state.value.txnFilter.copy(query = q))

    fun setFilter(f: TxnFilter) {
        _state.update { it.copy(txnFilter = f, txnQuery = f.query) }
        viewModelScope.launch {
            val t = withContext(Dispatchers.IO) { repo.transactions(f) }
            _state.update { it.copy(txns = t) }
        }
    }

    fun clearFilter() = setFilter(TxnFilter(query = _state.value.txnFilter.query))

    /** Opens Activity showing one tag, category or account. */
    fun showInActivity(f: TxnFilter) {
        _state.update { it.copy(tab = Tab.ACTIVITY, page = Page.MENU) }
        setFilter(f)
    }

    fun setCategory(t: TxnUi, category: String, makeRule: Boolean, note: String) =
        editTxn(t, category, makeRule, note, t.displayName, t.tags, t.excluded)

    fun editTxn(t: TxnUi, category: String, makeRule: Boolean, note: String, displayName: String?, tags: List<String>, excluded: Boolean) = io(
        if (makeRule && t.merchant != null) "Future ${t.merchant} charges will be $category." else null,
    ) { repo.editTransaction(t.id, category, makeRule, note, displayName?.takeIf { it != (t.merchant ?: t.name) }, tags, excluded) }

    // --- Rules -----------------------------------------------------------------------------------
    fun addRule(r: Rule, applyToHistory: Boolean) {
        viewModelScope.launch {
            try {
                val changed = withContext(Dispatchers.IO) {
                    repo.addRule(r)
                    if (applyToHistory) engine.applyRuleToHistory(r) else 0
                }
                say(if (applyToHistory) "Rule saved and applied to $changed past transaction(s)." else "Rule saved. It applies to new transactions.")
                refreshAll()
                refreshWidget()
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    fun deleteRule(id: Long) = io("Rule deleted. Transactions it already changed stay as they are.") { repo.deleteRule(id) }

    // --- Categories --------------------------------------------------------------------------------
    fun renameCategory(old: String, new: String) = io("Renamed to ${new.trim()}.") { repo.renameCategory(old, new) }
    fun deleteCategory(name: String) = io("$name removed.") { repo.deleteCategory(name) }
    fun setRollover(category: String, on: Boolean, startBalance: Double) =
        io(if (on) "Rollover on for $category from this month." else "Rollover off for $category.") {
            repo.setRollover(category, on, _state.value.budgetMonth.toString(), startBalance)
        }

    // --- Cards & investments -----------------------------------------------------------------------
    fun setRewardCat(c: RewardCat) = _state.update { it.copy(rewardCat = c) }
    fun saveCard(c: CardSetup) = io("${c.name} rewards saved.") { repo.saveCardSetup(c) }

    // --- Card offers -------------------------------------------------------------------------------
    fun saveOffer(o: CardOffer) {
        val (pct, fixed) = Offers.parseReward(o.reward)
        io("${o.merchant.trim()} offer saved.") { repo.saveOffer(o.copy(percent = o.percent ?: pct, fixed = o.fixed ?: fixed)) }
    }
    fun deleteOffer(o: CardOffer) = io("${o.merchant} offer removed.") { repo.deleteOffer(o.id) }
    fun setOfferAdded(o: CardOffer, added: Boolean) = io(null) { repo.setOfferAdded(o.id, added) }
    fun clearExpiredOffers() = io("Expired offers cleared.") {
        val today = LocalDate.now()
        _state.value.offers.filter { it.expires != null && it.expires.isBefore(today) }.forEach { repo.deleteOffer(it.id) }
    }

    private var offerAccount: String? = null

    /** Pick a screenshot of the bank's offers page for [accountId]; the photo picker needs no permission. */
    fun beginOfferScreenshot(accountId: String) {
        offerAccount = accountId
        pickingFile = true
        _events.tryEmit(UiEvent.PickOfferScreenshot)
    }

    fun onOfferScreenshot(uri: Uri?) {
        pickingFile = false
        val account = offerAccount ?: return
        offerAccount = null
        if (uri == null) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                val found = withContext(Dispatchers.IO) { OfferScanner.scan(ctx, uri) }
                _state.update { it.copy(busy = false) }
                if (found.isEmpty()) say("No offers found in that picture. Try a screenshot of the offers list itself, or add them by hand.")
                else _state.update { it.copy(offerImport = OfferImport(account, found)) }
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    fun confirmOfferImport(keep: List<Pair<String, String>>) {
        val imp = _state.value.offerImport ?: return
        _state.update { it.copy(offerImport = null) }
        if (keep.isEmpty()) return
        io(null) {
            val added = repo.importOffers(imp.accountId, keep)
            val updated = keep.size - added
            say(listOfNotNull(if (added > 0) "$added offer${if (added == 1) "" else "s"} added" else null,
                if (updated > 0) "$updated updated" else null).joinToString(", ") + ".")
        }
    }
    fun setInvPeriod(p: Period) = _state.update { it.copy(invPeriod = p) }
    fun setWidgetAmounts(on: Boolean) = io(if (on) "Widget shows amounts." else "Widget hides amounts.") {
        repo.setSetting("widget_amounts", if (on) "on" else "off")
    }

    // --- Daily gains and losses, spending calendar ------------------------------------------------
    /** Runs on the IO thread. Accounts with saved positions use them; the rest use their daily value. */
    private fun loadMoves(): List<Move> {
        val snaps = repo.holdingSnaps(LocalDate.now().minusDays(400))
        val withPositions = snaps.map { it.accountId }.toSet()
        return DailyMoves.moves(snaps, repo.securityCloses()) +
            repo.investmentHistory().filter { it.id !in withPositions }.flatMap { DailyMoves.accountMoves(it.id, it.points) }
    }

    /** Runs on the IO thread. */
    private fun loadCalendar(month: YearMonth): SpendMonth = SpendCalendar.build(month,
        repo.spendTxns(SpendCalendar.windowStart(month), month.atEndOfMonth()), LocalDate.now(),
        SpendCalendar.parseLeaveOut(repo.setting("calendar_leave_out")))

    private fun reloadCalendar() {
        val month = _state.value.homeMonth
        viewModelScope.launch {
            try {
                val cal = withContext(Dispatchers.IO) { loadCalendar(month) }
                _state.update { if (it.homeMonth == month) it.copy(calendar = cal) else it }
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    fun shiftHomeMonth(by: Long) {
        _state.update { it.copy(homeMonth = it.homeMonth.plusMonths(by)) }
        reloadCalendar()
    }

    fun setCalendarLeaveOut(categories: Set<String>) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.setSetting("calendar_leave_out", SpendCalendar.formatLeaveOut(categories)) }
            reloadCalendar()
        }
    }

    fun setInvDay(day: LocalDate?) = _state.update { it.copy(invDay = day) }

    fun shiftBudgetMonth(by: Long) {
        _state.update { it.copy(budgetMonth = it.budgetMonth.plusMonths(by)) }
        refreshAll()
    }

    fun shiftReportMonth(by: Long) {
        _state.update { it.copy(reportMonth = it.reportMonth.plusMonths(by)) }
        refreshAll()
    }

    fun setBudgetStyle(style: String) = io { repo.setSetting("budget_style", style) }
    fun setBudget(category: String, amount: Double, group: String) = io { repo.setBudget(category, amount, group) }
    fun addCategory(name: String, kind: String, group: String) = io("${name.trim()} added.") { repo.addCategory(name, kind, group) }
    fun setExpectedIncome(v: String) = io { repo.setSetting("expected_monthly_income", v.toDoubleOrNull()?.toString()) }

    // --- Goals, recurring, manual accounts ---------------------------------------------------
    fun addGoal(name: String, target: Double, date: String?, accounts: List<String>, onlyNew: Boolean) =
        io("Goal added.") { repo.addGoal(name, target, date?.takeIf { runCatching { LocalDate.parse(it) }.isSuccess }, accounts, onlyNew) }

    fun deleteGoal(id: Long) = io { repo.deleteGoal(id) }
    fun hideRecurring(id: String) = io { repo.hideRecurring(id) }
    fun addManual(name: String, kind: String, balance: Double) = io("$name added.") { repo.addManualAccount(name, kind, balance) }
    fun setManualBalance(id: String, balance: Double) = io { repo.setManualBalance(id, balance); engine.postProcess(emptyList()) }
    fun deleteManual(id: String) = io { repo.deleteManualAccount(id) }
    fun markAlertsRead() = io { repo.markAlertsRead() }

    // --- Plaid Link ---------------------------------------------------------------------------
    fun startLink(mode: String?, itemId: String?) {
        viewModelScope.launch {
            try {
                val token = engine.createLinkToken(mode, itemId, ctx.packageName)
                uiPrefs.edit().putString("link_mode", mode).putString("link_item", itemId).apply()
                linkInProgress = true
                _events.emit(UiEvent.OpenLink(token))
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    fun onLinkResult(result: LinkResult) {
        linkInProgress = false
        if (_state.value.locked) {
            pendingLinkResult = result      // Android restarted the app during bank sign-in: finish after unlock
            return
        }
        handleLinkResult(result)
    }

    private fun handleLinkResult(result: LinkResult) {
        val mode = uiPrefs.getString("link_mode", null) ?: "banking"
        val itemId = uiPrefs.getString("link_item", null)
        uiPrefs.edit().remove("link_mode").remove("link_item").apply()
        when (result) {
            is LinkSuccess -> if (mode == PlaidApi.MODE_ADD_INVESTMENTS && itemId != null) finishAddInvestments(itemId, result) else viewModelScope.launch {
                _state.update { it.copy(busy = true) }
                try {
                    val name = result.metadata.institution?.name
                    val id = if (itemId != null) {
                        withContext(Dispatchers.IO) { engine.markReconnected(itemId) }
                        itemId
                    } else {
                        engine.addConnection(result.publicToken, result.metadata.institution?.id, name, mode)
                    }
                    say("${name ?: "Account"} connected. Downloading history…")
                    val out = engine.syncAll(force = false, onlyItem = id)
                    val r = out.results.firstOrNull()
                    say(if (r?.ok == true) "${name ?: "Account"}: ${r.added} transactions so far. Plaid keeps adding history for a few minutes; tap ⟳ later."
                        else "${name ?: "Account"} connected; first sync will retry.")
                } catch (e: Exception) {
                    fail(e)
                } finally {
                    refreshAll()
                }
            }
            is LinkExit -> {
                val error = result.error
                if (error != null) say(error.displayMessage?.ifBlank { null } ?: error.errorMessage)
            }
        }
    }

    /** Update mode finished: add Investments to the same login (no new Item, no Trial slot), then pull holdings. */
    private fun finishAddInvestments(itemId: String, result: LinkSuccess) = viewModelScope.launch {
        val name = result.metadata.institution?.name
            ?: _state.value.connections.firstOrNull { it.id == itemId }?.institution ?: "This login"
        _state.update { it.copy(busy = true) }
        say("Adding investments to $name…")
        try {
            val positions = engine.addInvestments(itemId)
            engine.syncAll(force = false, onlyItem = itemId)
            say(if (positions == null) "Investments added to $name. Plaid is still preparing holdings; they'll appear after the next sync."
                else "Investments added to $name: $positions holding(s). No new Trial slot was used.")
        } catch (e: Exception) {
            fail(e)
        } finally {
            refreshAll()
            refreshWidget()
        }
    }

    fun setAccountColor(id: String, color: Long?) = io { repo.setAccountColor(id, color) }
    fun editAccount(id: String, nickname: String?, colorChanged: Boolean, color: Long?) =
        io("Saved.") { repo.editAccount(id, nickname, colorChanged, color) }

    fun setTheme(mode: String) {
        uiPrefs.edit().putString("theme", mode).apply()
        _state.update { it.copy(theme = mode) }
    }
    fun setCategoryColor(name: String, color: Long?) = io { repo.setCategoryColor(name, color) }

    fun removeConnection(c: ConnectionUi) = io("${c.institution} removed. Its Trial slot stays used.") { engine.removeConnection(c.id) }

    // --- Settings -----------------------------------------------------------------------------
    fun savePlaidKeys(clientId: String, sandbox: String, production: String) = io("Plaid keys saved on this phone.") {
        repo.setSetting("plaid_client_id", clientId)
        if (sandbox.isNotBlank()) repo.setSetting("plaid_secret_sandbox", sandbox)
        if (production.isNotBlank()) repo.setSetting("plaid_secret_production", production)
    }

    fun setEnvironment(env: String) {
        if (_state.value.connections.isNotEmpty()) {
            say("Remove or erase your ${_state.value.settings.env} connections first: tokens don't work across environments.")
            return
        }
        io("Using Plaid ${if (env == "production") "Production (Trial)" else "Sandbox"}.") { repo.setSetting("plaid_env", env) }
    }

    fun saveAlertSettings(dueDays: String, buffer: String, large: String) = io("Alert settings saved.") {
        dueDays.toIntOrNull()?.let { repo.setSetting("alert_due_days", it.toString()) }
        buffer.toDoubleOrNull()?.let { repo.setSetting("low_balance_buffer", it.toString()) }
        large.toDoubleOrNull()?.let { repo.setSetting("large_txn_threshold", it.toString()) }
    }

    fun eraseAll() = io("Everything on this phone was erased.") { wa.db.wipe() }

    // --- Backup / restore / CSV -------------------------------------------------------------
    fun beginExport(passphrase: String) {
        if (passphrase.length < BackupCrypto.MIN_PASSPHRASE) {
            say("Use a passphrase of at least ${BackupCrypto.MIN_PASSPHRASE} characters.")
            return
        }
        exportPassphrase = passphrase.toCharArray()
        pickingFile = true
        _events.tryEmit(UiEvent.CreateBackupFile("WhyUSpendMF-backup-${LocalDate.now()}.wusmf"))
    }

    fun onExportUri(uri: Uri?) {
        pickingFile = false
        val pass = exportPassphrase ?: return
        exportPassphrase = null
        if (uri == null) { pass.fill(' '); return }
        io("Backup saved. Keep the file and passphrase safe: together they open all your accounts.") {
            try {
                val bytes = Backup.export(wa.db, pass)
                ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: throw IOException("Couldn't write the file")
            } finally {
                pass.fill(' ')
            }
        }
    }

    fun beginImport(passphrase: String) {
        importPassphrase = passphrase.toCharArray()
        pickingFile = true
        _events.tryEmit(UiEvent.OpenBackupFile)
    }

    fun onImportUri(uri: Uri?) {
        pickingFile = false
        val pass = importPassphrase ?: return
        importPassphrase = null
        if (uri == null) { pass.fill(' '); return }
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                val bytes = withContext(Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException("Couldn't read the file")
                }
                val info = withContext(Dispatchers.Default) { Backup.inspect(bytes, pass).second }
                _state.update { it.copy(busy = false, pendingImport = PendingImport(bytes, pass, info)) }
            } catch (e: Exception) {
                pass.fill(' ')
                fail(e)
            }
        }
    }

    fun confirmImport(yes: Boolean) {
        val p = _state.value.pendingImport ?: return
        _state.update { it.copy(pendingImport = null) }
        if (!yes) { p.passphrase.fill(' '); return }
        io("Restored ${p.info.transactions} transactions and ${p.info.connections} connections. No new Plaid slots used.") {
            try {
                Backup.restore(wa.db, p.bytes, p.passphrase)
            } finally {
                p.passphrase.fill(' ')
            }
        }
    }

    fun beginCsv() {
        pickingFile = true
        _events.tryEmit(UiEvent.CreateCsvFile("WhyUSpendMF-transactions-${LocalDate.now()}.csv"))
    }

    fun onCsvUri(uri: Uri?) {
        pickingFile = false
        if (uri == null) return
        io("CSV saved. It is not encrypted, so delete it when you're done.") {
            val bytes = Backup.transactionsCsv(wa.db)
            ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: throw IOException("Couldn't write the file")
        }
    }

    // --- Errors --------------------------------------------------------------------------------
    private fun fail(e: Exception) {
        val msg = when (e) {
            is MissingKeys, is TrialCapReached, is DuplicateConnection, is NoInvestmentAccounts, is InvestmentsNotSupported -> e.message
            is PlaidException -> if (e.code == "ADDITIONAL_CONSENT_REQUIRED")
                "Plaid didn't get permission for investments. Try again and allow investments on Plaid's screen."
                else "Plaid: ${e.friendly}"
            is BackupCrypto.WrongPassphraseOrDamaged, is BackupCrypto.NotABackup -> e.message
            is java.net.UnknownHostException, is java.net.ConnectException, is java.net.SocketTimeoutException ->
                "No connection to Plaid. Check your internet."
            is IllegalArgumentException -> e.message
            else -> e.message ?: e.javaClass.simpleName
        }
        _state.update { it.copy(busy = false, message = msg) }
    }
}
