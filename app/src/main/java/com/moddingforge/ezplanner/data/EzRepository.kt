package com.moddingforge.ezplanner.data

import androidx.room.withTransaction
import com.moddingforge.ezplanner.data.db.AccountEntity
import com.moddingforge.ezplanner.data.db.CategoryEntity
import com.moddingforge.ezplanner.data.db.DebtDirection
import com.moddingforge.ezplanner.data.db.DefaultData
import com.moddingforge.ezplanner.data.db.ExpenseTypeEntity
import com.moddingforge.ezplanner.data.db.EzDatabase
import com.moddingforge.ezplanner.data.db.PotEntity
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.data.db.StandingOrderEntity
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import com.moddingforge.ezplanner.domain.BudgetDebt
import com.moddingforge.ezplanner.domain.Ledger
import com.moddingforge.ezplanner.domain.Schedule
import com.moddingforge.ezplanner.domain.toTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.YearMonth

/** Everything the UI needs, in one place. */
class EzRepository(
    private val db: EzDatabase,
    val settingsStore: SettingsStore,
) {
    private val txDao = db.transactions()
    private val orderDao = db.standingOrders()
    private val potDao = db.pots()
    private val typeDao = db.expenseTypes()
    private val categoryDao = db.categories()
    private val accountDao = db.accounts()

    val transactions: Flow<List<TransactionEntity>> = txDao.observeAll()
    val standingOrders: Flow<List<StandingOrderEntity>> = orderDao.observeAll()
    val pots: Flow<List<PotEntity>> = potDao.observeAll()
    val expenseTypes: Flow<List<ExpenseTypeEntity>> = typeDao.observeAll()
    val categories: Flow<List<CategoryEntity>> = categoryDao.observeAll()
    val accounts: Flow<List<AccountEntity>> = accountDao.observeAll()
    val settings: Flow<Settings> = settingsStore.settings

    /** Balance of all accounts today; future-dated bookings are not included yet. */
    val accountBalance: Flow<Long> = transactions.map { Ledger.accountBalance(it, LocalDate.now()) }

    val accountBalances: Flow<Map<Long, Long>> =
        combine(transactions, accounts) { all, accounts -> Ledger.accountBalances(all, accounts, LocalDate.now()) }

    val potBalances: Flow<Map<Long, Long>> =
        combine(transactions, pots) { all, pots -> Ledger.potBalances(all, pots, LocalDate.now()) }

    fun observePot(id: Long): Flow<PotEntity?> = potDao.observe(id)
    fun observePotTransactions(potId: Long): Flow<List<TransactionEntity>> = txDao.observeForPot(potId)

    // --- Bookings ------------------------------------------------------------------------

    suspend fun getTransaction(id: Long): TransactionEntity? = txDao.get(id)

    suspend fun saveTransaction(tx: TransactionEntity) {
        if (tx.id == 0L) txDao.insert(tx) else txDao.update(tx)
    }

    suspend fun deleteTransaction(tx: TransactionEntity) = txDao.delete(tx)

    /** Restores a deleted booking (undo), keeping its id. */
    suspend fun restoreTransaction(tx: TransactionEntity) {
        txDao.insertIgnore(tx)
    }

    /** "Kontostand setzen": books the difference on [accountId] as an adjustment dated [date]. */
    suspend fun setAccountBalance(targetCents: Long, date: LocalDate, accountId: Long = DefaultData.MAIN_ACCOUNT) {
        // Balance on the chosen day, so later (planned) bookings stay untouched by the correction.
        val current = Ledger.accountBalanceFor(txDao.getAll(), accountId, date)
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
        accountDao.upsert(account)
    }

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
                        txDao.update(order.toTransaction(date).copy(id = last.id, date = last.date, note = last.note))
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
                        val open = Ledger.potBalances(txDao.getAll(), listOf(pot!!), maxOf(date, today)).getValue(pot.id)
                        if (open <= 0) {
                            settledOn = date.minusDays(1)
                            break
                        }
                        if (tx.amountCents >= open) {
                            tx = tx.copy(amountCents = open)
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
        Ledger.potBalances(txDao.getAll(), listOf(pot), LocalDate.now()).getValue(pot.id)

    /** Saves [pot] and, if [targetCents] is given, corrects its balance (pot only, no account booking). */
    suspend fun savePotWithBalance(pot: PotEntity, targetCents: Long?) {
        db.withTransaction {
            val saved = pot.copy(id = savePot(pot))
            if (targetCents != null) {
                Ledger.potCorrection(txDao.getAll(), saved, targetCents, LocalDate.now())?.let { txDao.insert(it) }
            }
        }
    }

    /** Deletes the pot together with all its bookings and standing orders. */
    suspend fun deletePot(pot: PotEntity) = potDao.delete(pot)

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
                BudgetDebt.entries(all, typeDao.getAll(), s.monthlyBudgetCents, YearMonth.parse(s.budgetDebtSince!!), today)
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

    suspend fun setBudget(cents: Long) {
        settingsStore.setBudget(cents)
        syncBudgetDebt()
    }

    suspend fun setWarnPercent(percent: Int) = settingsStore.setWarnPercent(percent)

    // --- Backup --------------------------------------------------------------------------------

    suspend fun snapshot(): Snapshot = Snapshot(
        expenseTypes = typeDao.getAll(),
        categories = categoryDao.getAll(),
        pots = potDao.getAll(),
        standingOrders = orderDao.getAll(),
        transactions = txDao.getAll(),
        settings = settingsStore.current(),
        accounts = accountDao.getAll(),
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

data class Snapshot(
    val expenseTypes: List<ExpenseTypeEntity>,
    val categories: List<CategoryEntity>,
    val pots: List<PotEntity>,
    val standingOrders: List<StandingOrderEntity>,
    val transactions: List<TransactionEntity>,
    val settings: Settings,
    val accounts: List<AccountEntity> = listOf(DefaultData.mainAccount),
)
