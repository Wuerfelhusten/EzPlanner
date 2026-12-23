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
