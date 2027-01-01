package com.moddingforge.ezplanner.domain

import com.moddingforge.ezplanner.data.db.ExpenseTypeEntity
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * An overdrawn monthly budget becomes a debt to yourself:
 *  - every month the budget is exceeded, the excess is added to the debt pot ("budget-debt:<month>"),
 *  - in later months the debt is subtracted from the available budget, and whatever of the budget
 *    is not used at the end of such a month pays the debt back ("budget-repay:<month>"),
 *  - the user can settle it earlier with what is free of this month's budget ("budget-settle:<month>").
 *    That part of the budget is used then: going over later in the month is a new debt.
 * Only bookings up to [today] count. The entries are pot-only corrections, the account is untouched.
 */
object BudgetDebt {
    const val DEBT_PREFIX = "budget-debt:"
    const val REPAY_PREFIX = "budget-repay:"
    const val SETTLE_PREFIX = "budget-settle:"

    data class Entry(val key: String, val date: LocalDate, val amountCents: Long, val title: String)

    fun isAuto(tx: TransactionEntity) =
        tx.autoKey?.let { it.startsWith(DEBT_PREFIX) || it.startsWith(REPAY_PREFIX) || it.startsWith(SETTLE_PREFIX) } == true

    /** Settled by the user, so it can be taken back; the other entries follow from the bookings. */
    fun isSettlement(tx: TransactionEntity) = tx.autoKey?.startsWith(SETTLE_PREFIX) == true

    private fun settlement(all: List<TransactionEntity>, month: YearMonth) = all.firstOrNull { it.autoKey == "$SETTLE_PREFIX$month" }

    /** How much of the debt can be settled right now: no more than is free of this month's budget. */
    fun settleable(all: List<TransactionEntity>, types: List<ExpenseTypeEntity>, budget: BudgetPlan, today: LocalDate, fx: Fx = Fx.current): Long {
        val month = YearMonth.from(today)
        val settled = -(settlement(all, month)?.amountCents ?: 0)
        val free = budget.forMonth(month) - used(all, budgetTypeIds(types), month, today, fx) - settled
        return minOf(carriedInto(all, month) - settled, free).coerceAtLeast(0)
    }

    private fun budgetTypeIds(types: List<ExpenseTypeEntity>) = types.filter { it.countsTowardBudget }.map { it.id }.toSet()

    /** The entries that should exist, from month [since] up to the month of [today]. Settlements are taken from [all]. */
    fun entries(
        all: List<TransactionEntity>,
        types: List<ExpenseTypeEntity>,
        budget: BudgetPlan,
        since: YearMonth,
        today: LocalDate,
        fx: Fx = Fx.current,
    ): List<Entry> {

        val budgetTypes = budgetTypeIds(types)
        val current = YearMonth.from(today)
        val result = mutableListOf<Entry>()
        var debt = 0L
        var month = since
        while (!month.isAfter(current)) {
            val budgetCents = budget.forMonth(month)
            // A month without a budget can neither overdraw it nor pay anything back.
            if (budgetCents <= 0) {
                month = month.plusMonths(1)
                continue
            }
            // Never more than is still open, e.g. after an older expense was corrected.
            val settlement = settlement(all, month)
            val settled = minOf(-(settlement?.amountCents ?: 0), debt).coerceAtLeast(0)
            if (settlement != null && settled > 0) {
                result += Entry("$SETTLE_PREFIX$month", settlement.date, -settled, "Ausgeglichen mit Budget ${label(month)}")
                debt -= settled
            }
            val used = used(all, budgetTypes, month, today, fx) + settled
            val over = (used - budgetCents).coerceAtLeast(0)
            if (over > 0) {
                result += Entry("$DEBT_PREFIX$month", minOf(today, month.atEndOfMonth()), over, "Budget überzogen ${label(month)}")
                debt += over
            }
            // Only a finished month can pay something back.
            if (month.isBefore(current)) {
                val repay = minOf((budgetCents - used).coerceAtLeast(0), debt)
                if (repay > 0) {
                    result += Entry("$REPAY_PREFIX$month", month.atEndOfMonth(), -repay, "Ausgeglichen mit Restbudget ${label(month)}")
                    debt -= repay
                }
            }
            month = month.plusMonths(1)
        }
        return result
    }

    /** Debt carried into [month] from earlier months (reduces that month's available budget). */
    fun carriedInto(all: List<TransactionEntity>, month: YearMonth): Long =
        all.filter { isAuto(it) && YearMonth.parse(it.autoKey!!.substringAfter(':')).isBefore(month) }
            .sumOf { it.amountCents }

    private fun used(all: List<TransactionEntity>, budgetTypes: Set<Long>, month: YearMonth, today: LocalDate, fx: Fx) =
        all.filter {
            it.kind == TxKind.EXPENSE && it.expenseTypeId in budgetTypes && YearMonth.from(it.date) == month && !it.date.isAfter(today)
        }.sumOf { fx.toBase(it) }

    private fun label(m: YearMonth) = m.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.GERMANY) + " " + m.year
}
