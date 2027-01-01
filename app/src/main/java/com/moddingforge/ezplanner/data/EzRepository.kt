package com.moddingforge.ezplanner.data

import androidx.room.withTransaction
import com.moddingforge.ezplanner.data.db.AccountEntity
import com.moddingforge.ezplanner.data.db.CategoryEntity
import com.moddingforge.ezplanner.data.db.DebtDirection
import com.moddingforge.ezplanner.data.db.DefaultData
import com.moddingforge.ezplanner.data.db.ExpenseTypeEntity
import com.moddingforge.ezplanner.data.db.EzDatabase
import com.moddingforge.ezplanner.data.db.HoldingEntity
import com.moddingforge.ezplanner.data.db.HoldingKind
import com.moddingforge.ezplanner.data.db.IncomeType
import com.moddingforge.ezplanner.data.db.Interval
import com.moddingforge.ezplanner.data.db.PotEntity
import com.moddingforge.ezplanner.data.db.Overdraft
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.data.db.PriceSource
import com.moddingforge.ezplanner.data.db.StandingOrderEntity
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import com.moddingforge.ezplanner.data.db.ExchangeRateEntity
import com.moddingforge.ezplanner.data.rates.CoinGecko
import com.moddingforge.ezplanner.data.rates.EcbRates
import com.moddingforge.ezplanner.data.rates.Eodhd
import com.moddingforge.ezplanner.data.rates.HttpException
import com.moddingforge.ezplanner.data.rates.PriceMatch
import com.moddingforge.ezplanner.domain.Depot
import com.moddingforge.ezplanner.domain.Position
import com.moddingforge.ezplanner.domain.BudgetDebt
import com.moddingforge.ezplanner.domain.Fx
import com.moddingforge.ezplanner.domain.RateTable
import com.moddingforge.ezplanner.domain.Ledger
import com.moddingforge.ezplanner.domain.OverdraftCheck
import com.moddingforge.ezplanner.domain.Shortfall
import com.moddingforge.ezplanner.domain.Schedule
import com.moddingforge.ezplanner.domain.toTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.YearMonth

/** Everything the UI needs, in one place. */
class EzRepository(
    private val db: EzDatabase,
    val settingsStore: SettingsStore,
    val apiKeys: ApiKeys,
) {
    private val txDao = db.transactions()
    private val orderDao = db.standingOrders()
    private val potDao = db.pots()
    private val typeDao = db.expenseTypes()
    private val categoryDao = db.categories()
    private val accountDao = db.accounts()
    private val rateDao = db.exchangeRates()
    private val holdingDao = db.holdings()

    val transactions: Flow<List<TransactionEntity>> = txDao.observeAll()
    val standingOrders: Flow<List<StandingOrderEntity>> = orderDao.observeAll()
    val pots: Flow<List<PotEntity>> = potDao.observeAll()
    val expenseTypes: Flow<List<ExpenseTypeEntity>> = typeDao.observeAll()
    val categories: Flow<List<CategoryEntity>> = categoryDao.observeAll()
    val accounts: Flow<List<AccountEntity>> = accountDao.observeAll()
    val settings: Flow<Settings> = settingsStore.settings

    val rates: Flow<RateTable> = rateDao.observeAll().map(::rateTable)

    /** Conversion between the account currencies and the base currency. */
    val fx: Flow<Fx> = combine(accounts, rates, settings.map { it.baseCurrency }.distinctUntilChanged()) { accounts, rates, base ->
        Fx(base, accounts.associate { it.id to it.currency }, rates)
    }

    private suspend fun currentFx(): Fx = fx.first()

    /** Balance of all accounts today in the base currency; future-dated bookings are not included yet. */
    val accountBalance: Flow<Long> = combine(transactions, fx) { all, fx -> Ledger.accountBalance(all, LocalDate.now(), fx) }

    /** Per account, in the account's currency. */
    val accountBalances: Flow<Map<Long, Long>> =
        combine(transactions, accounts, fx) { all, accounts, fx -> Ledger.accountBalances(all, accounts, LocalDate.now(), fx) }

    val potBalances: Flow<Map<Long, Long>> =
        combine(transactions, pots, fx) { all, pots, fx -> Ledger.potBalances(all, pots, LocalDate.now(), fx) }

    /** The depot, biggest position first; sold ones last. */
    val positions: Flow<List<Position>> = combine(holdingDao.observeAll(), transactions, fx) { holdings, all, fx ->
        Depot.sorted(holdings.map { Depot.position(it, all, LocalDate.now(), fx) })
    }

    fun observePot(id: Long): Flow<PotEntity?> = potDao.observe(id)
    fun observePotTransactions(potId: Long): Flow<List<TransactionEntity>> = txDao.observeForPot(potId)

    // --- Bookings ------------------------------------------------------------------------

    suspend fun getTransaction(id: Long): TransactionEntity? = txDao.get(id)

    suspend fun saveTransaction(tx: TransactionEntity) {
        if (tx.id == 0L) txDao.insert(tx) else txDao.update(tx)
    }

    /** What saving [tx] would overdraw, see [OverdraftCheck]. */
    suspend fun shortfalls(tx: TransactionEntity): List<Shortfall> =
        OverdraftCheck.of(tx, txDao.getAll(), potDao.getAll(), accountDao.getAll(), LocalDate.now(), currentFx())

    suspend fun deleteTransaction(tx: TransactionEntity) = txDao.delete(tx)

    /** Restores a deleted booking (undo), keeping its id. */
    suspend fun restoreTransaction(tx: TransactionEntity) {
        txDao.insertIgnore(tx)
    }

    /** "Kontostand setzen": books the difference on [accountId] as an adjustment dated [date]. */
    suspend fun setAccountBalance(targetCents: Long, date: LocalDate, accountId: Long = DefaultData.MAIN_ACCOUNT) {
        // Balance on the chosen day, so later (planned) bookings stay untouched by the correction.
        val current = Ledger.accountBalanceFor(txDao.getAll(), accountId, date, currentFx())
        val diff = targetCents - current
        if (diff == 0L) return
        txDao.insert(
            TransactionEntity(
                date = date, amountCents = diff, kind = TxKind.ADJUSTMENT, title = "Kontostand-Anpassung", accountId = accountId,
            ),
        )
    }

    // --- Accounts ----------------------------------------------------------------------------

    suspend fun saveAccount(account: AccountEntity) {
        // The currency is fixed once something was booked on the account.
        val old = accountDao.getAll().firstOrNull { it.id == account.id }
        val locked = old != null && old.currency != account.currency &&
            (txDao.countForAccount(account.id) > 0 || orderDao.countForAccount(account.id) > 0)
        accountDao.upsert(if (locked) account.copy(currency = old!!.currency) else account)
        if (!locked && account.currency != (old?.currency ?: "EUR")) updateRates()
    }

    /** True once an account has bookings or standing orders: its currency can no longer change. */
    suspend fun isAccountUsed(accountId: Long): Boolean =
        txDao.countForAccount(accountId) > 0 || orderDao.countForAccount(accountId) > 0

    // --- Depot -----------------------------------------------------------------------------------

    suspend fun getHolding(id: Long): HoldingEntity? = holdingDao.get(id)

    suspend fun saveHolding(holding: HoldingEntity) {
        holdingDao.upsert(holding)
        updateRates()
    }

    /** Bookings stay in the history; the money was really moved. */
    suspend fun deleteHolding(holding: HoldingEntity) = db.withTransaction {
        txDao.detachHolding(holding.id)
        holdingDao.delete(holding)
    }

    /** True if saving the sale [tx] would leave less than nothing. */
    suspend fun sellsTooMuch(tx: TransactionEntity): Boolean {
        val holding = tx.holdingId?.let { holdingDao.get(it) } ?: return false
        return Depot.sellsTooMuch(holding, txDao.getAll(), tx)
    }

    suspend fun setDepot(on: Boolean) = settingsStore.setDepot(on)

    suspend fun searchHoldings(kind: HoldingKind, query: String): List<PriceMatch> {
        val base = settingsStore.current().baseCurrency
        return withContext(Dispatchers.IO) {
            if (kind == HoldingKind.CRYPTO) CoinGecko.search(query, base) else Eodhd.search(query, apiKeys.eodhd.value)
        }
    }

    private val priceMutex = Mutex()

    /**
     * Loads prices that are due: coins after ten minutes, shares after half a day (they are closing
     * prices, and a free key only allows 20 requests a day). [force] shortens that, but never to nothing.
     * Only the ids of the holdings are sent. Returns the first error; what could be loaded is stored.
     */
    suspend fun refreshPrices(force: Boolean = false): Throwable? = priceMutex.withLock {
        val now = System.currentTimeMillis()
        fun due(h: HoldingEntity, minutes: Long) = h.symbol != null && (h.priceAt == null || now - h.priceAt >= minutes * 60_000)
        val holdings = holdingDao.getAll()
        var error: Throwable? = null

        val coins = holdings.filter { it.source == PriceSource.COINGECKO && due(it, if (force) 1 else 10) }
        for ((currency, list) in coins.groupBy { it.currency }) {
            runCatching {
                val quotes = withContext(Dispatchers.IO) { CoinGecko.quotes(list.map { it.symbol!! }.distinct(), currency) }
                for (h in list) quotes[h.symbol]?.let { holdingDao.setPrice(h.id, h.symbol!!, it.price, it.date, now) }
            }.onFailure { error = error ?: it }
        }

        val key = apiKeys.eodhd.value
        val shares = holdings.filter { it.source == PriceSource.EODHD && due(it, if (force) 60 else 12 * 60) }.sortedBy { it.priceAt ?: 0L }
        if (key.isNotBlank()) {
            for ((symbol, list) in shares.groupBy { it.symbol!! }) {
                val failure = runCatching {
                    val quote = withContext(Dispatchers.IO) { Eodhd.quote(symbol, key) }
                    if (quote != null) for (h in list) holdingDao.setPrice(h.id, symbol, quote.price, quote.date, now)
                }.exceptionOrNull() ?: continue
                error = error ?: failure
                // Offline, wrong key or limit reached: the others would fail as well.
                if (failure !is HttpException || failure.code in listOf(401, 402, 429)) break
            }
        }
        updateRates()
        error?.let { android.util.Log.w("Ez.Prices", "loading prices failed: ${it.javaClass.simpleName} ${(it as? HttpException)?.code ?: ""}") }
        error
    }

    // --- Exchange rates ------------------------------------------------------------------------

    private val rateMutex = Mutex()
    @Volatile private var lastRateAttempt = 0L

    /**
     * Loads the ECB reference rates when another currency than the euro is in use: the last
     * 90 days the first time, afterwards once a day. Errors (offline) are ignored; the last
     * known rates are used meanwhile. Returns false if loading failed.
     */
    suspend fun updateRates(force: Boolean = false): Boolean = rateMutex.withLock {
        val base = settingsStore.current().baseCurrency
        val needed = base != RateTable.EUR || accountDao.getAll().any { it.currency != RateTable.EUR } ||
            holdingDao.getAll().any { it.currency != RateTable.EUR }
        if (!needed && !force) return@withLock true
        val latest = rateDao.latestDate()
        val now = System.currentTimeMillis()
        if (!force && latest != null && (latest >= LocalDate.now() || now - lastRateAttempt < 60 * 60 * 1000)) return@withLock true
        lastRateAttempt = now
        runCatching {
            val history = latest == null || latest.isBefore(LocalDate.now().minusDays(80))
            val fetched = withContext(Dispatchers.IO) { EcbRates.fetch(history) }
            check(fetched.isNotEmpty()) { "no rates" }
            rateDao.upsertAll(fetched)
        }.onFailure { android.util.Log.w("Ez.Rates", "loading rates failed", it) }.isSuccess
    }

    private fun rateTable(list: List<ExchangeRateEntity>): RateTable =
        RateTable(list.groupBy { it.currency }.mapValues { (_, l) -> l.associate { it.date to it.perEur } })

    /**
     * Deletes an unused account. An account with bookings or standing orders (and the main
     * account) cannot be deleted; returns false then.
     */
    suspend fun deleteAccount(account: AccountEntity): Boolean {
        if (account.id == DefaultData.MAIN_ACCOUNT) return false
        return db.withTransaction {
            if (txDao.countForAccount(account.id) > 0 || orderDao.countForAccount(account.id) > 0) {
                false
            } else {
                accountDao.delete(account)
                true
            }
        }
    }

    // --- Standing orders -------------------------------------------------------------------

    suspend fun getStandingOrder(id: Long): StandingOrderEntity? = orderDao.get(id)

    suspend fun lastBookingOfOrder(orderId: Long): TransactionEntity? = txDao.lastBookingOfOrder(orderId)

    /**
     * Saves an order.
     *
     * [adjustLastBooking] = false: changes apply to future dates only. If the schedule changed,
     * the order continues after the last booked date (never twice in the same month).
     *
     * [adjustLastBooking] = true: the most recent booking of this order is corrected as well -
     * amount, title and kind are taken over; if the schedule changed, that booking is removed and
     * the occurrence is booked again on its new date (immediately if that date has passed,
     * otherwise on the day). This is how a wrongly entered salary is fixed.
     */
    suspend fun saveStandingOrder(order: StandingOrderEntity, adjustLastBooking: Boolean = false) {
        db.withTransaction {
            val toSave = if (order.id == 0L) {
                order.copy(nextIndex = 0)
            } else {
                val old = orderDao.get(order.id)
                val scheduleChanged = old == null || old.startDate != order.startDate || old.interval != order.interval
                val last = if (adjustLastBooking) txDao.lastBookingOfOrder(order.id) else null
                when {
                    last != null && scheduleChanged -> {
                        txDao.delete(last)
                        order.copy(nextIndex = Schedule.indexAfter(order, txDao.lastDueDate(order.id)))
                    }
                    last != null -> {
                        val date = last.dueDate ?: last.date
                        txDao.update(order.toTransaction(date).copy(id = last.id, date = last.date, note = last.note, carryOver = last.carryOver, holdingId = last.holdingId, quantity = last.quantity))
                        order.copy(nextIndex = old!!.nextIndex)
                    }
                    scheduleChanged -> order.copy(nextIndex = Schedule.indexAfter(order, txDao.lastDueDate(order.id)))
                    else -> order.copy(nextIndex = old!!.nextIndex)
                }
            }
            orderDao.upsert(toSave)
        }
        runDueStandingOrders()
    }

    suspend fun setStandingOrderActive(order: StandingOrderEntity, active: Boolean) {
        orderDao.upsert(order.copy(active = active))
        if (active) runDueStandingOrders()
    }

    /** Deletes the order; bookings already made stay in the history. */
    suspend fun deleteStandingOrder(order: StandingOrderEntity) = orderDao.delete(order)

    private val runMutex = Mutex()

    /**
     * Books every due occurrence (on or before [today]) of all active orders, each dated on its
     * due day. Missed days (app not opened) are caught up. Safe to call any number of times.
     *
     * Repayments of a debt pot stop once the debt is settled: the last rate is reduced to what is
     * still open and the order ends with it, so it never pays into the minus.
     */
    suspend fun runDueStandingOrders(today: LocalDate = LocalDate.now()): Int = runMutex.withLock {
        db.withTransaction {
            var booked = 0
            val fx = currentFx()
            val pots = potDao.getAll().associateBy { it.id }
            for (order in orderDao.getActive()) {
                val due = Schedule.dueOccurrences(order, today)
                if (due.isEmpty()) continue
                val pot = order.potId?.let(pots::get)
                val repays = pot != null && Ledger.repaymentKind(pot) == order.kind
                var settledOn: LocalDate? = null
                var nextIndex = order.nextIndex
                for ((index, date) in due) {
                    var tx = order.toTransaction(date)
                    if (repays) {
                        // What is open now - the debt may have been entered later than a caught-up due date.
                        // Pots are kept in the base currency, the rate in the account's currency.
                        val open = Ledger.potBalances(txDao.getAll(), listOf(pot!!), maxOf(date, today), fx).getValue(pot.id)
                        if (open <= 0) {
                            settledOn = date.minusDays(1)
                            break
                        }
                        if (fx.toBase(tx) >= open) {
                            tx = tx.copy(amountCents = fx.convert(open, fx.base, fx.currencyOf(tx.accountId), date))
                            settledOn = date
                        }
                    }
                    if (txDao.insertIgnore(tx) != -1L) booked++
                    nextIndex = index + 1
                    if (settledOn != null) break
                }
                orderDao.upsert(order.copy(nextIndex = nextIndex, endDate = settledOn ?: order.endDate))
            }
            booked
        }
    }

    // --- Pots --------------------------------------------------------------------------------

    suspend fun getPot(id: Long): PotEntity? = potDao.get(id)
    suspend fun savePot(pot: PotEntity): Long = potDao.upsert(pot).let { if (it == -1L) pot.id else it }

    suspend fun getPotBalance(pot: PotEntity): Long =
        Ledger.potBalances(txDao.getAll(), listOf(pot), LocalDate.now(), currentFx()).getValue(pot.id)

    /** Saves [pot] and, if [targetCents] is given, corrects its balance (pot only, no account booking). */
    suspend fun savePotWithBalance(pot: PotEntity, targetCents: Long?) {
        db.withTransaction {
            val saved = pot.copy(id = savePot(pot))
            if (targetCents != null) {
                Ledger.potCorrection(txDao.getAll(), saved, targetCents, LocalDate.now(), currentFx())?.let { txDao.insert(it) }
            }
        }
    }

    /** Deletes the pot together with all its bookings and standing orders. */
    suspend fun deletePot(pot: PotEntity) = db.withTransaction {
        Ledger.detachTransfers(txDao.getAll(), pot).forEach { txDao.update(it) }
        potDao.delete(pot)
    }

    /** Archives savings pots that reached their goal and have [PotEntity.archiveOnGoal] switched on. */
    suspend fun archiveReachedGoals(balances: Map<Long, Long>) {
        for (pot in potDao.getAll()) {
            val target = pot.targetCents ?: continue
            if (pot.kind != PotKind.SAVINGS || pot.archived || !pot.archiveOnGoal || target <= 0) continue
            if ((balances[pot.id] ?: 0) >= target) potDao.upsert(pot.copy(archived = true))
        }
    }

    // --- Budget debt ---------------------------------------------------------------------------

    /**
     * Keeps the "Budget-Überzug" debt pot in line with the bookings (see [BudgetDebt]). Only
     * entries that differ are written, so calling it after every change is cheap.
     */
    suspend fun syncBudgetDebt(today: LocalDate = LocalDate.now()) = runMutex.withLock {
        var s = settingsStore.current()
        if (s.budgetDebt && s.budgetDebtSince == null) {
            settingsStore.setBudgetDebt(true, YearMonth.from(today).toString())
            s = settingsStore.current()
        }
        db.withTransaction {
            val all = txDao.getAll()
            val existing = all.filter(BudgetDebt::isAuto)
            val wanted = if (s.budgetDebt) {
                BudgetDebt.entries(all, typeDao.getAll(), s.budget, YearMonth.parse(s.budgetDebtSince!!), today, currentFx())
            } else {
                emptyList()
            }
            var pot = potDao.getSystem(DefaultData.SYSTEM_BUDGET_DEBT)
            if (wanted.isNotEmpty() && pot == null) {
                val new = PotEntity(
                    name = "Budget-Überzug", kind = PotKind.DEBT, person = "Budget", direction = DebtDirection.I_OWE,
                    system = DefaultData.SYSTEM_BUDGET_DEBT,
                    note = "Wird automatisch geführt: Überzieht ein Monat das Budget, steht der Betrag hier. " +
                        "Nicht genutztes Budget in den Folgemonaten gleicht ihn wieder aus.",
                )
                pot = new.copy(id = potDao.upsert(new))
            }
            existing.filter { e -> wanted.none { it.key == e.autoKey } }.forEach { txDao.delete(it) }
            // An undone deletion can bring back an entry that was already written again.
            existing.groupBy { it.autoKey }.values.forEach { same -> same.drop(1).forEach { txDao.delete(it) } }
            for (w in wanted) {
                val tx = TransactionEntity(
                    date = w.date, amountCents = w.amountCents, kind = TxKind.POT_ADJUSTMENT, title = w.title,
                    potId = pot!!.id, autoKey = w.key,
                )
                val e = existing.firstOrNull { it.autoKey == w.key }
                when {
                    e == null -> txDao.insert(tx)
                    e.amountCents != tx.amountCents || e.date != tx.date || e.title != tx.title || e.potId != tx.potId ->
                        txDao.update(tx.copy(id = e.id))
                }
            }
        }
    }

    /** Settles the budget debt with what is free of this month's budget, see [BudgetDebt.settleable]. */
    suspend fun settleBudgetDebt(today: LocalDate = LocalDate.now()) {
        runMutex.withLock {
            val budget = settingsStore.current().budget
            db.withTransaction {
                val all = txDao.getAll()
                val pot = potDao.getSystem(DefaultData.SYSTEM_BUDGET_DEBT) ?: return@withTransaction
                val cents = BudgetDebt.settleable(all, typeDao.getAll(), budget, today, currentFx())
                if (cents <= 0) return@withTransaction
                val key = "${BudgetDebt.SETTLE_PREFIX}${YearMonth.from(today)}"
                val earlier = all.firstOrNull { it.autoKey == key }
                if (earlier != null) {
                    txDao.update(earlier.copy(amountCents = earlier.amountCents - cents, date = today))
                } else {
                    txDao.insert(TransactionEntity(date = today, amountCents = -cents, kind = TxKind.POT_ADJUSTMENT, title = "", potId = pot.id, autoKey = key))
                }
            }
        }
        syncBudgetDebt(today)
    }

    suspend fun setBudgetDebt(enabled: Boolean) {
        val since = if (enabled) YearMonth.now().toString() else null
        settingsStore.setBudgetDebt(enabled, since)
        syncBudgetDebt()
    }

    // --- Expense types & categories --------------------------------------------------------

    suspend fun saveExpenseType(type: ExpenseTypeEntity) {
        typeDao.upsert(type)
    }

    /** Custom types only; their bookings and orders move to "Sonderausgaben". */
    suspend fun deleteExpenseType(type: ExpenseTypeEntity) {
        if (type.builtin) return
        db.withTransaction {
            txDao.reassignExpenseType(type.id, DefaultData.TYPE_SPECIAL)
            orderDao.reassignExpenseType(type.id, DefaultData.TYPE_SPECIAL)
            typeDao.delete(type)
        }
    }

    suspend fun saveCategory(category: CategoryEntity) {
        categoryDao.upsert(category)
    }

    suspend fun deleteCategory(category: CategoryEntity) = categoryDao.delete(category)

    // --- Order of lists ("Übersicht anpassen") --------------------------------------------------

    suspend fun reorderPots(list: List<PotEntity>) = db.withTransaction {
        list.forEachIndexed { i, p -> potDao.upsert(p.copy(sortOrder = i)) }
    }

    suspend fun reorderAccounts(list: List<AccountEntity>) = db.withTransaction {
        list.forEachIndexed { i, a -> accountDao.upsert(a.copy(sortOrder = i)) }
    }

    suspend fun reorderExpenseTypes(list: List<ExpenseTypeEntity>) = db.withTransaction {
        list.forEachIndexed { i, t -> typeDao.upsert(t.copy(sortOrder = i)) }
    }

    suspend fun reorderCategories(list: List<CategoryEntity>) = db.withTransaction {
        list.forEachIndexed { i, c -> categoryDao.upsert(c.copy(sortOrder = i)) }
    }

    // --- Settings ------------------------------------------------------------------------------

    /** Budget of [month], see [com.moddingforge.ezplanner.domain.BudgetPlan.with]. */
    suspend fun setBudget(month: YearMonth, cents: Long) {
        settingsStore.setBudget(settingsStore.current().budget.with(month, cents, YearMonth.now()))
        syncBudgetDebt()
    }

    suspend fun setWarnPercent(percent: Int) = settingsStore.setWarnPercent(percent)

    suspend fun setOrdersAveraged(on: Boolean) = settingsStore.setOrdersAveraged(on)
    suspend fun setReviewDismissed(year: Int) = settingsStore.setReviewDismissed(year)

    suspend fun setOverdraft(value: Overdraft) = settingsStore.setOverdraft(value)

    /** First start: nothing entered yet and the setup neither finished nor skipped. */
    val needsSetup: Flow<Boolean> = combine(settings, transactions, pots, standingOrders) { s, tx, pots, orders ->
        !s.setupDone && tx.isEmpty() && pots.isEmpty() && orders.isEmpty()
    }.distinctUntilChanged()

    /** Stores what was entered in the setup; null = skipped, everything stays at its default. */
    suspend fun finishSetup(choices: SetupChoices?) {
        if (choices != null) {
            // The currency first: the empty main account takes it over, and the amounts are in it.
            setBaseCurrency(choices.currency)
            setOverdraft(choices.overdraft)
            setOverdraftForAll(choices.overdraft)
            if (choices.monthlyBudget > 0) setBudget(YearMonth.now(), choices.monthlyBudget)
            setAccountBalance(choices.balance, LocalDate.now())
            if (choices.salary > 0) {
                saveStandingOrder(
                    StandingOrderEntity(
                        title = choices.salaryTitle, amountCents = choices.salary, kind = TxKind.INCOME, interval = Interval.MONTHLY,
                        startDate = choices.nextPayday(LocalDate.now()), nextIndex = 0, incomeType = IncomeType.REGULAR,
                    ),
                )
            }
        }
        settingsStore.setSetupDone()
    }

    /** Sets every account and savings pot to [value]. */
    suspend fun setOverdraftForAll(value: Overdraft) = db.withTransaction {
        accountDao.getAll().forEach { accountDao.upsert(it.copy(overdraft = value)) }
        potDao.getAll().filter { it.kind == PotKind.SAVINGS }.forEach { potDao.upsert(it.copy(overdraft = value)) }
    }

    /**
     * New main currency. Nothing is converted: budget and pot corrections keep their numbers.
     * Accounts still empty and in the old main currency move along with it.
     */
    suspend fun setBaseCurrency(code: String) {
        val old = settingsStore.current().baseCurrency
        if (code == old) return
        db.withTransaction {
            for (a in accountDao.getAll()) {
                if (a.currency == old && !isAccountUsed(a.id)) accountDao.upsert(a.copy(currency = code))
            }
        }
        settingsStore.setBaseCurrency(code)
        updateRates()
    }

    // --- Backup --------------------------------------------------------------------------------

    suspend fun snapshot(): Snapshot = Snapshot(
        expenseTypes = typeDao.getAll(),
        categories = categoryDao.getAll(),
        pots = potDao.getAll(),
        standingOrders = orderDao.getAll(),
        transactions = txDao.getAll(),
        settings = settingsStore.current(),
        accounts = accountDao.getAll(),
        holdings = holdingDao.getAll(),
    )

    /** Replaces all data with [snapshot]. */
    suspend fun restore(snapshot: Snapshot) {
        db.withTransaction {
            txDao.deleteAll()
            orderDao.deleteAll()
            potDao.deleteAll()
            categoryDao.deleteAll()
            typeDao.deleteAll()
            accountDao.deleteAll()
            holdingDao.deleteAll()
            holdingDao.insertAll(snapshot.holdings)
            accountDao.insertAll(snapshot.accounts.ifEmpty { listOf(DefaultData.mainAccount) })
            typeDao.insertAll(snapshot.expenseTypes)
            categoryDao.insertAll(snapshot.categories)
            potDao.insertAll(snapshot.pots)
            orderDao.insertAll(snapshot.standingOrders)
            txDao.insertAll(snapshot.transactions)
        }
        settingsStore.replace(snapshot.settings)
    }
}

/** Answers of the setup on the first start; amounts in [currency]. */
data class SetupChoices(
    val currency: String,
    val balance: Long,
    /** Monthly, 0 = none. */
    val salary: Long,
    val salaryTitle: String,
    val payday: LocalDate,
    val monthlyBudget: Long,
    val overdraft: Overdraft,
) {
    /** First payday still to come: an earlier one is already in the balance and must not be booked on top. */
    fun nextPayday(today: LocalDate): LocalDate =
        generateSequence(0L) { it + 1 }.map { payday.plusMonths(it) }.first { it > today }
}

data class Snapshot(
    val expenseTypes: List<ExpenseTypeEntity>,
    val categories: List<CategoryEntity>,
    val pots: List<PotEntity>,
    val standingOrders: List<StandingOrderEntity>,
    val transactions: List<TransactionEntity>,
    val settings: Settings,
    val accounts: List<AccountEntity> = listOf(DefaultData.mainAccount),
    val holdings: List<HoldingEntity> = emptyList(),
)
