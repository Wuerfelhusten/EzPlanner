package com.moddingforge.ezplanner.domain

import com.moddingforge.ezplanner.data.Settings
import com.moddingforge.ezplanner.data.Snapshot
import com.moddingforge.ezplanner.data.backup.BackupManager
import com.moddingforge.ezplanner.data.db.DefaultData
import com.moddingforge.ezplanner.data.db.Interval
import com.moddingforge.ezplanner.data.db.StandingOrderEntity
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class BudgetPlanTest {
    private val oct = YearMonth.of(2026, 10)
    private val nov = YearMonth.of(2026, 11)
    private val dec = YearMonth.of(2026, 12)
    private val jan = YearMonth.of(2027, 1)
    private fun BudgetPlan.months() = listOf(oct, nov, dec, jan).map(::forMonth)

    @Test
    fun `a change applies from its month on and keeps earlier months`() {
        val first = BudgetPlan().with(nov, 50000, nov)
        assertEquals(BudgetPlan(50000), first)
        assertEquals(listOf(50000L, 50000L, 40000L, 40000L), first.with(dec, 40000, dec).months())
        // Planned ahead in November.
        assertEquals(listOf(50000L, 50000L, 40000L, 40000L), first.with(dec, 40000, nov).months())
    }

    @Test
    fun `a past month is corrected on its own`() {
        val p = BudgetPlan(40000).with(nov, 50000, dec)
        assertEquals(listOf(40000L, 50000L, 40000L, 40000L), p.months())
        // Later changes and undoing the correction leave the other months alone.
        assertEquals(listOf(40000L, 50000L, 30000L, 30000L), p.with(dec, 30000, dec).months())
        assertEquals(BudgetPlan(40000), p.with(nov, 40000, dec))
    }

    @Test
    fun `survives storing and backup`() {
        val p = BudgetPlan(50000, mapOf(dec to 40000L, jan to 0L))
        assertEquals(p.changes, BudgetPlan.decodeChanges(p.encodeChanges()))
        assertEquals(emptyMap<YearMonth, Long>(), BudgetPlan.decodeChanges(null))
        val s = Snapshot(DefaultData.expenseTypes, emptyList(), emptyList(), emptyList(), emptyList(), Settings(budget = p))
        val text = BackupManager.toJson(s)
        assertEquals(p, BackupManager.fromJson(text).settings.budget)
        // Backups before 2.9.1 only have the one budget.
        val old = text.replace(Regex(",\\s*\"budgetChanges\": \\{[^}]*\\}"), "")
        assertEquals(BudgetPlan(50000), BackupManager.fromJson(old).settings.budget)
    }

    @Test
    fun `overdraft is measured against the budget of its month`() {
        fun spend(cents: Long, date: String) = TransactionEntity(
            date = LocalDate.parse(date), amountCents = cents, kind = TxKind.EXPENSE, title = "", expenseTypeId = DefaultData.TYPE_BUDGET,
        )
        val all = listOf(spend(45000, "2026-11-10"), spend(45000, "2026-12-10"))
        val plan = BudgetPlan(50000, mapOf(dec to 40000L))
        val entries = BudgetDebt.entries(all, DefaultData.expenseTypes, plan, nov, LocalDate.parse("2026-12-20"))
        assertEquals(listOf("budget-debt:2026-12" to 5000L), entries.map { it.key to it.amountCents })
    }

    private fun saving(kind: TxKind, date: String, carry: Boolean) = TransactionEntity(
        date = LocalDate.parse(date), amountCents = 51500, kind = kind, title = "", carryOver = carry,
        expenseTypeId = if (kind == TxKind.EXPENSE) DefaultData.TYPE_INVEST else null, potId = if (kind == TxKind.EXPENSE) null else 1,
    )

    /** What is left per month (December, January), checked to add up to the balance. */
    private fun left(all: List<TransactionEntity>) = listOf(dec, jan).map { m ->
        val b = BalanceCarry.of(m, all)
        assertEquals(MonthSummaryCalculator.calculate(m, all, DefaultData.expenseTypes, emptyList()).net, b.net)
        assertEquals(b.end, b.carriedOver - b.takenOutBefore - b.paidFromCarryOver + b.net + b.takenOutForNext + b.adjustments + b.exchange)
        assertEquals(0L, b.exchange)
        b.net
    }

    @Test
    fun `money taken out for next month or paid from the carry-over`() {
        val take = TxKind.FROM_POT
        val invest = TxKind.EXPENSE
        assertEquals(listOf(51500L, -51500L), left(listOf(saving(take, "2026-12-20", false), saving(invest, "2027-01-05", false))))
        assertEquals(listOf(0L, 0L), left(listOf(saving(take, "2026-12-20", true), saving(invest, "2027-01-05", false))))
        assertEquals(listOf(51500L, 0L), left(listOf(saving(take, "2026-12-20", false), saving(invest, "2027-01-05", true))))
        // Both switches for the same money: counts once.
        assertEquals(listOf(0L, 0L), left(listOf(saving(take, "2026-12-20", true), saving(invest, "2027-01-05", true))))
        assertEquals(listOf(51500L, 0L), left(listOf(saving(take, "2026-12-20", false), saving(TxKind.TO_POT, "2027-01-05", true))))
    }

    /** Reported by a user: 515 taken out of a pot, 1000 invested, 1599.23 put into pots. */
    @Test
    fun `what was put aside does not shrink when money is taken out of a pot`() {
        fun tx(kind: TxKind, cents: Long) = saving(kind, "2026-12-05", false).copy(amountCents = cents)
        val base = listOf(tx(TxKind.INCOME, 256226), tx(TxKind.EXPENSE, 100000), tx(TxKind.TO_POT, 159923))
        fun sums(l: List<TransactionEntity>) = MonthSummaryCalculator.calculate(dec, l, DefaultData.expenseTypes, emptyList())
            .let { listOf(it.setAside, it.fromPots, it.net) }
        assertEquals(listOf(259923L, 0L, -3697L), sums(base))
        assertEquals(listOf(259923L, 51500L, 47803L), sums(base + tx(TxKind.FROM_POT, 51500)))
        assertEquals(sums(base), sums(base + tx(TxKind.FROM_POT, 51500).copy(carryOver = true)))
    }

    @Test
    fun `no more is paid from the carry-over than there is`() {
        val invest = saving(TxKind.EXPENSE, "2027-01-05", true)
        fun income(cents: Long, date: String) = TransactionEntity(date = LocalDate.parse(date), amountCents = cents, kind = TxKind.INCOME, title = "")
        // Nothing, or only a part, left from December: the rest is January's money.
        assertEquals(listOf(0L, -51500L), left(listOf(invest)))
        assertEquals(listOf(20000L, -31500L), left(listOf(income(20000, "2026-12-01"), invest)))
        // The same carry-over cannot be used twice.
        assertEquals(listOf(60000L, -43000L), left(listOf(income(60000, "2026-12-01"), invest, invest)))
        // An overdrawn December leaves nothing.
        assertEquals(listOf(-51500L, -51500L), left(listOf(saving(TxKind.EXPENSE, "2026-12-05", false), invest)))
        // A balance entered in January was already there.
        val set = TransactionEntity(date = LocalDate.parse("2027-01-10"), amountCents = 60000, kind = TxKind.ADJUSTMENT, title = "")
        assertEquals(listOf(0L, 0L), left(listOf(set, invest)))
        // The diagram agrees.
        val limit = carryOverAvailable(jan, listOf(income(20000, "2026-12-01"), invest))
        val flow = SankeyBuilder.build(listOf(invest), DefaultData.expenseTypes, emptyList(), false, firstMonth = jan, carryOverLimit = limit)
        assertEquals(listOf(20000L, 31500L), listOf("in:carry", "in:deficit").map(flow::value))
    }

    @Test
    fun `money flow shows the carry-over as its own source`() {
        val pay = TransactionEntity(date = LocalDate.parse("2027-01-02"), amountCents = 60000, kind = TxKind.INCOME, title = "")
        val take = saving(TxKind.FROM_POT, "2026-12-20", false)
        val invest = saving(TxKind.EXPENSE, "2027-01-05", true)
        fun flow(list: List<TransactionEntity>, first: YearMonth) =
            SankeyBuilder.build(list, DefaultData.expenseTypes, emptyList(), false, firstMonth = first)
        val month = flow(listOf(pay, invest), jan)
        assertEquals(51500L, month.value("in:carry"))
        assertEquals(60000L, month.value("rest"))
        assertEquals(0L, month.value("in:deficit"))
        // Taken out for January and paid from the carry-over: one source only.
        val both = flow(listOf(take.copy(carryOver = true), pay, invest), jan)
        assertEquals(listOf(51500L, 0L, 60000L), listOf("in:pots", "in:carry", "rest").map(both::value))
        // Within a year, money carried from one month to the next is the year's own money.
        val year = flow(listOf(take.copy(date = LocalDate.parse("2027-01-20")), pay, invest.copy(date = LocalDate.parse("2027-02-05"))), jan)
        assertEquals(listOf(51500L, 0L, 60000L), listOf("in:pots", "in:carry", "rest").map(year::value))
    }

    @Test
    fun `orders of a month are the real bookings`() {
        val yearly = StandingOrderEntity(
            id = 3, title = "Versicherung", amountCents = 1480, kind = TxKind.EXPENSE, interval = Interval.YEARLY,
            startDate = LocalDate.parse("2026-01-01"), nextIndex = 1, expenseTypeId = DefaultData.TYPE_FIXED,
        )
        val booked = yearly.toTransaction(LocalDate.parse("2026-01-01")).copy(id = 9, amountCents = 1400)
        val manual = TransactionEntity(date = LocalDate.parse("2027-01-03"), amountCents = 999, kind = TxKind.EXPENSE, title = "")
        fun sum(m: YearMonth) = Schedule.ofMonth(m, listOf(booked, manual), listOf(yearly)).sumOf { it.amountCents }
        assertEquals(listOf(1400L, 0L, 1480L, 0L), listOf(YearMonth.of(2026, 1), dec, jan, YearMonth.of(2027, 2)).map(::sum))
    }

    @Test
    fun `what is carried over does not change the month's result`() {
        fun income(cents: Long, date: String) = TransactionEntity(date = LocalDate.parse(date), amountCents = cents, kind = TxKind.INCOME, title = "")
        val month = listOf(income(10000, "2026-12-05"))
        val before = income(99900, "2026-11-05")
        assertEquals(BalanceCarry.of(dec, month).net, BalanceCarry.of(dec, month + before).net)
        assertEquals(99900L, BalanceCarry.of(dec, month + before).carriedOver)
    }
}
