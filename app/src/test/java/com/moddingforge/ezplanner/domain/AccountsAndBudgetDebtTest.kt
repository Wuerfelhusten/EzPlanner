package com.moddingforge.ezplanner.domain

import com.moddingforge.ezplanner.data.db.AccountEntity
import com.moddingforge.ezplanner.data.db.DebtDirection
import com.moddingforge.ezplanner.data.db.DefaultData
import com.moddingforge.ezplanner.data.db.IncomeType
import com.moddingforge.ezplanner.data.db.PotEntity
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class AccountsAndBudgetDebtTest {
    private fun d(s: String) = LocalDate.parse(s)
    private val main = DefaultData.mainAccount
    private val vacation = AccountEntity(2, "Urlaubskonto", 1)

    private fun tx(kind: TxKind, cents: Long, date: String = "2026-11-10", account: Long = 1, to: Long? = null, type: Long? = null) =
        TransactionEntity(
            date = d(date), amountCents = cents, kind = kind, title = "t", accountId = account, toAccountId = to, expenseTypeId = type,
            incomeType = if (kind == TxKind.INCOME) IncomeType.REGULAR else null,
        )

    @Test
    fun `transfer moves money between accounts and is neutral overall`() {
        val all = listOf(
            tx(TxKind.INCOME, 200000),
            tx(TxKind.TRANSFER, 50000, to = 2),
            tx(TxKind.EXPENSE, 30000, account = 2, type = DefaultData.TYPE_SPECIAL),
        )
        val b = Ledger.accountBalances(all, listOf(main, vacation), d("2026-11-30"))
        assertEquals(150000L, b[1])
        assertEquals(20000L, b[2])
        assertEquals(170000L, Ledger.accountBalance(all, d("2026-11-30")))
        // A transfer is neither income nor expense.
        val s = MonthSummaryCalculator.summarize(all, DefaultData.expenseTypes, DefaultData.categories)
        assertEquals(200000L, s.incomeTotal)
        assertEquals(30000L, s.expensesTotal)
        assertEquals(0L, s.savedNet)
        // No node for the transfer: only income, total, the expense type and the rest.
        val sankey = SankeyBuilder.build(all, DefaultData.expenseTypes, emptyList(), false)
        assertEquals(setOf("in:regular", "total", "type:${DefaultData.TYPE_SPECIAL}", "rest"), sankey.nodes.map { it.key }.toSet())
        assertTrue(sankey.nodes.none { it.label?.contains("Umbuchung") == true })
    }

    @Test
    fun `repayment kind of debt pots`() {
        val iOwe = PotEntity(1, "Max", PotKind.DEBT, "Max", DebtDirection.I_OWE)
        val owesMe = PotEntity(2, "Anna", PotKind.DEBT, "Anna", DebtDirection.OWES_ME)
        assertEquals(TxKind.TO_POT, Ledger.repaymentKind(iOwe))
        assertEquals(TxKind.FROM_POT, Ledger.repaymentKind(owesMe))
        assertEquals(null, Ledger.repaymentKind(PotEntity(3, "Notgroschen", PotKind.SAVINGS)))
    }

    @Test
    fun `overdrawn budget becomes a debt and is paid back with unused budget`() {
        val budget = 50000L
        val all = listOf(
            // October: 70 € over.
            tx(TxKind.EXPENSE, 57000, "2026-10-05", type = DefaultData.TYPE_BUDGET),
            // November: 450 € used, 50 € left -> pays back 50 of the 70.
            tx(TxKind.EXPENSE, 45000, "2026-11-05", type = DefaultData.TYPE_BUDGET),
            // Fixed costs never count.
            tx(TxKind.EXPENSE, 99999, "2026-11-06", type = DefaultData.TYPE_FIXED),
            // December: still running, 100 € used so far.
            tx(TxKind.EXPENSE, 10000, "2026-12-01", type = DefaultData.TYPE_BUDGET),
        )
        val entries = BudgetDebt.entries(all, DefaultData.expenseTypes, BudgetPlan(budget), YearMonth.of(2026, 10), d("2026-12-01"))
        assertEquals(
            listOf("budget-debt:2026-10" to 7000L, "budget-repay:2026-11" to -5000L),
            entries.map { it.key to it.amountCents },
        )
        // As pot bookings: 20 € still open, carried into December.
        val booked = entries.map {
            TransactionEntity(date = it.date, amountCents = it.amountCents, kind = TxKind.POT_ADJUSTMENT, title = it.title, potId = 9, autoKey = it.key)
        }
        assertEquals(2000L, BudgetDebt.carriedInto(booked, YearMonth.of(2026, 12)))
        val state = BudgetState(budget, 10000, 80, carried = 2000)
        assertEquals(38000L, state.available)
    }

    @Test
    fun `paying back a debt is not saving`() {
        val debt = PotEntity(7, "Schulden", PotKind.DEBT, "Max", DebtDirection.I_OWE)
        val savings = PotEntity(8, "Notgroschen", PotKind.SAVINGS)
        val all = listOf(
            tx(TxKind.INCOME, 200000),
            tx(TxKind.TO_POT, 30000).copy(potId = 8),
            tx(TxKind.TO_POT, 11500).copy(potId = 7),
        )
        val debts = Ledger.debtIds(listOf(debt, savings))
        val s = MonthSummaryCalculator.calculate(YearMonth.of(2026, 11), all, DefaultData.expenseTypes, emptyList(), debtPots = debts)
        assertEquals(listOf(30000L, 30000L, 11500L, 0L, 158500L), listOf(s.setAside, s.savedNet, s.toDebts, s.fromDebts, s.net))
        assertEquals(s.net, BalanceCarry.of(YearMonth.of(2026, 11), all).net)
        // Borrowing is no withdrawal from savings either.
        val borrowed = MonthSummaryCalculator.summarize(listOf(tx(TxKind.FROM_POT, 5000).copy(potId = 7)), DefaultData.expenseTypes, emptyList(), debtPots = debts)
        assertEquals(listOf(0L, 0L, 5000L, 5000L), listOf(borrowed.fromPots, borrowed.savedNet, borrowed.fromDebts, borrowed.net))

        val sankey = SankeyBuilder.build(all, DefaultData.expenseTypes, emptyList(), true, pots = listOf(debt, savings))
        assertEquals(30000L, sankey.value("saving"))
        assertEquals(11500L, sankey.value("debts"))
        assertEquals(11500L, sankey.links.single { it.from == "debts" && it.to == "pot:7" }.value)
        assertEquals(158500L, sankey.value("rest"))
    }

    /** What the app would store: the bookings without the old entries, plus the wanted ones. */
    private fun synced(all: List<TransactionEntity>, budget: Long, today: String): List<TransactionEntity> =
        all.filterNot(BudgetDebt::isAuto) +
            BudgetDebt.entries(all, DefaultData.expenseTypes, BudgetPlan(budget), YearMonth.of(2026, 12), d(today)).map {
                TransactionEntity(date = it.date, amountCents = it.amountCents, kind = TxKind.POT_ADJUSTMENT, title = it.title, potId = 9, autoKey = it.key)
            }

    private fun settle(all: List<TransactionEntity>, cents: Long, today: String) =
        synced(all + tx(TxKind.POT_ADJUSTMENT, -cents, today).copy(potId = 9, autoKey = "budget-settle:${YearMonth.from(d(today))}"), 46077, today)

    private fun open(all: List<TransactionEntity>) = all.filter(BudgetDebt::isAuto).sumOf { it.amountCents }

    @Test
    fun `budget debt can be settled at once with this month's budget`() {
        val january = YearMonth.of(2027, 1)
        val types = DefaultData.expenseTypes
        val before = synced(
            listOf(
                tx(TxKind.EXPENSE, 46409, "2026-12-10", type = DefaultData.TYPE_BUDGET), // 3.32 over
                tx(TxKind.EXPENSE, 5000, "2027-01-01", type = DefaultData.TYPE_BUDGET),
            ),
            46077, "2027-01-01",
        )
        assertEquals(332L, open(before))
        assertEquals(332L, BudgetDebt.settleable(before, types, BudgetPlan(46077), d("2027-01-01")))

        val after = settle(before, 332, "2027-01-01")
        assertEquals(0L, open(after))
        assertEquals(0L, BudgetDebt.settleable(after, types, BudgetPlan(46077), d("2027-01-01")))
        // It stays deducted this month: 460.77 - 50.00 - 3.32.
        assertEquals(40745L, BudgetState(46077, 5000, 80, BudgetDebt.carriedInto(after, january)).available)
        // Nothing is paid back twice, and February starts clean.
        val february = synced(after, 46077, "2027-02-01")
        assertEquals(0L, open(february))
        assertEquals(0L, BudgetDebt.carriedInto(february, YearMonth.of(2027, 2)))
        // Using up the whole budget afterwards makes it a debt again.
        val spent = synced(after + tx(TxKind.EXPENSE, 41077, "2027-01-05", type = DefaultData.TYPE_BUDGET), 46077, "2027-01-05")
        assertEquals(332L, open(spent))
        // Taken back: open as before.
        assertEquals(332L, open(synced(after.filterNot(BudgetDebt::isSettlement), 46077, "2027-01-01")))
    }

    @Test
    fun `a settlement never exceeds the debt or the free budget`() {
        val expense = tx(TxKind.EXPENSE, 56077, "2026-12-10", type = DefaultData.TYPE_BUDGET) // 100 over
        val base = synced(listOf(expense, tx(TxKind.EXPENSE, 40077, "2027-01-02", type = DefaultData.TYPE_BUDGET)), 46077, "2027-01-02")
        assertEquals(6000L, BudgetDebt.settleable(base, DefaultData.expenseTypes, BudgetPlan(46077), d("2027-01-02")))
        val settled = settle(base, 6000, "2027-01-02")
        assertEquals(4000L, open(settled))
        // The old expense is corrected to 20 over: the settlement shrinks with it instead of going below zero.
        val corrected = synced(settled.map { if (it.amountCents == 56077L) it.copy(amountCents = 48077) else it }, 46077, "2027-01-02")
        assertEquals(0L, open(corrected))
        // An overrun of the running month cannot be paid from the same budget.
        val now = synced(listOf(expense), 46077, "2026-12-11")
        assertEquals(0L, BudgetDebt.settleable(now, DefaultData.expenseTypes, BudgetPlan(46077), d("2026-12-11")))
    }

    @Test
    fun `current month overrun is shown right away, future bookings do not count`() {
        val all = listOf(
            tx(TxKind.EXPENSE, 60000, "2026-12-01", type = DefaultData.TYPE_BUDGET),
            tx(TxKind.EXPENSE, 90000, "2026-12-20", type = DefaultData.TYPE_BUDGET), // planned
        )
        val entries = BudgetDebt.entries(all, DefaultData.expenseTypes, BudgetPlan(50000), YearMonth.of(2026, 12), d("2026-12-02"))
        assertEquals(listOf(10000L), entries.map { it.amountCents })
        assertEquals(d("2026-12-02"), entries.single().date)
        // No budget = nothing.
        assertTrue(BudgetDebt.entries(all, DefaultData.expenseTypes, BudgetPlan(0), YearMonth.of(2026, 12), d("2026-12-02")).isEmpty())
    }
}
