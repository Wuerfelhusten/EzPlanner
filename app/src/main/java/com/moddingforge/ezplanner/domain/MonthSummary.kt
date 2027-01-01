package com.moddingforge.ezplanner.domain

import com.moddingforge.ezplanner.data.db.CategoryEntity
import com.moddingforge.ezplanner.data.db.ExpenseTypeEntity
import com.moddingforge.ezplanner.data.db.IncomeType
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import java.time.LocalDate
import java.time.YearMonth

/** Month a booking counts in: its own, or the next one for money taken out of a pot for the next month. */
val TransactionEntity.countedMonth: YearMonth
    get() = YearMonth.from(date).let { if (kind == TxKind.FROM_POT && carryOver) it.plusMonths(1) else it }

/** Paid from the money carried over from last month, so it does not reduce what is left of this one. */
val TransactionEntity.paidFromCarryOver: Boolean
    get() = carryOver && (kind == TxKind.EXPENSE || kind == TxKind.TO_POT)

/**
 * What the bookings counted in a month took from the carry-over. Money taken out of a pot for the month
 * is used first: it already counts in the month, so with both switches on it must not count twice.
 * No more than [available] (see [carryOverAvailable]) can come from there; the rest is this month's money.
 */
internal fun fromCarryOver(counted: List<TransactionEntity>, fx: Fx, available: Long): Long {
    val takenOut = counted.filter { it.kind == TxKind.FROM_POT && it.carryOver }.sumOf { fx.toBase(it) }
    return (counted.filter { it.paidFromCarryOver }.sumOf { fx.toBase(it) } - takenOut).coerceAtMost(available).coerceAtLeast(0)
}

/**
 * Money on the accounts in [month] that is not from this month: the balance at the end of the month
 * before, without what was taken out of pots for this one. A balance entered during the month
 * ("Kontostand setzen") is money that was already there, too, e.g. right after the first start.
 */
fun carryOverAvailable(month: YearMonth, all: List<TransactionEntity>, fx: Fx = Fx.current): Long {
    val start = Ledger.accountBalance(all, month.minusMonths(1).atEndOfMonth(), fx)
    val before = all.filter { it.countedMonth == month && YearMonth.from(it.date) != month }.sumOf { fx.toBase(it) }
    val set = all.filter { it.kind == TxKind.ADJUSTMENT && YearMonth.from(it.date) == month }.sumOf { fx.toBase(it) }
    return (start - before + set.coerceAtLeast(0)).coerceAtLeast(0)
}

data class TypeAmount(val type: ExpenseTypeEntity?, val cents: Long)

data class CategoryAmount(val category: CategoryEntity?, val cents: Long)

/**
 * Totals of a period. Saving (money moved into or out of pots, or invested) is its own area: it is neither
 * income nor expense, so it shows up separately and does not inflate either side. Debts are apart from
 * saving: paying one back lowers what is left, but nothing was saved by it.
 */
data class MonthSummary(
    val incomeRegular: Long,
    val incomeOther: Long,
    val expensesByType: List<TypeAmount>,
    /** Expense types that count as saving (e.g. Investieren). */
    val investedByType: List<TypeAmount>,
    val expensesByCategory: List<CategoryAmount>,
    /** Expenses of types that count toward the monthly budget. */
    val budgetUsed: Long,
    /** Account -> savings pots. */
    val toPots: Long,
    /** Savings pots -> account. */
    val fromPots: Long,
    /** Part of the expenses and saving that was paid from last month's money (beyond [fromPots]). */
    val fromCarryOver: Long = 0,
    /** Shares, ETFs or crypto sold. */
    val fromDepot: Long = 0,
    /** Account -> debt pots (repaying, lending). */
    val toDebts: Long = 0,
    /** Debt pots -> account (borrowing, being repaid). */
    val fromDebts: Long = 0,
) {
    val incomeTotal: Long get() = incomeRegular + incomeOther
    val expensesTotal: Long get() = expensesByType.sumOf { it.cents }
    val invested: Long get() = investedByType.sumOf { it.cents }
    /** Put aside in the period, no matter what was taken out of pots. */
    val setAside: Long get() = toPots + invested
    /** What the savings really grew by: money out of a pot or the depot was saved before and does not count twice. */
    val savedNet: Long get() = setAside - fromPots - fromDepot
    /** What is left of this month's money after expenses, saving and debts. */
    val net: Long get() = incomeTotal - expensesTotal - savedNet - toDebts + fromDebts + fromCarryOver
}

object MonthSummaryCalculator {

    /** [all] must contain every booking up to the end of [month]: the carry-over depends on the earlier ones. */
    fun calculate(
        month: YearMonth,
        all: List<TransactionEntity>,
        types: List<ExpenseTypeEntity>,
        categories: List<CategoryEntity>,
        fx: Fx = Fx.current,
        debtPots: Set<Long> = emptySet(),
    ): MonthSummary = summarize(all.filter { it.countedMonth == month }, types, categories, fx, carryOverAvailable(month, all, fx), debtPots)

    fun calculate(
        from: LocalDate,
        to: LocalDate,
        all: List<TransactionEntity>,
        types: List<ExpenseTypeEntity>,
        categories: List<CategoryEntity>,
        fx: Fx = Fx.current,
    ): MonthSummary = summarize(all.filter { !it.date.isBefore(from) && !it.date.isAfter(to) }, types, categories, fx)

    /** Totals of exactly the given bookings. [debtPots]: see [Ledger.debtIds]; without them debts count as saving. */
    fun summarize(
        list: List<TransactionEntity>,
        types: List<ExpenseTypeEntity>,
        categories: List<CategoryEntity>,
        fx: Fx = Fx.current,
        carryOver: Long = Long.MAX_VALUE,
        debtPots: Set<Long> = emptySet(),
    ): MonthSummary {
        fun moved(kind: TxKind, debts: Boolean) = list.filter { it.kind == kind && (it.potId in debtPots) == debts }.sumOf { fx.toBase(it) }
        val typeById = types.associateBy { it.id }
        val categoryById = categories.associateBy { it.id }
        val (invested, expenses) = list.filter { it.kind == TxKind.EXPENSE }
            .partition { tx -> tx.expenseTypeId?.let(typeById::get)?.countsAsSaving == true }

        // Every type is listed (also with 0), in the user's order; unknown/deleted types last.
        val byType = expenses.groupBy { it.expenseTypeId?.takeIf(typeById::containsKey) }
        val typeAmounts = types.filter { !it.countsAsSaving }.map { t -> TypeAmount(t, byType[t.id].orEmpty().sumOf { fx.toBase(it) }) } +
            listOfNotNull(byType[null]?.let { l -> TypeAmount(null, l.sumOf { fx.toBase(it) }) })

        val categoryAmounts = expenses
            .groupBy { it.categoryId?.let(categoryById::get) }
            .map { (cat, l) -> CategoryAmount(cat, l.sumOf { fx.toBase(it) }) }
            .sortedByDescending { it.cents }

        return MonthSummary(
            incomeRegular = list.filter { it.kind == TxKind.INCOME && it.incomeType != IncomeType.OTHER }.sumOf { fx.toBase(it) },
            incomeOther = list.filter { it.kind == TxKind.INCOME && it.incomeType == IncomeType.OTHER }.sumOf { fx.toBase(it) },
            expensesByType = typeAmounts,
            investedByType = types.filter { it.countsAsSaving }
                .map { t -> TypeAmount(t, invested.filter { it.expenseTypeId == t.id }.sumOf { fx.toBase(it) }) },
            expensesByCategory = categoryAmounts,
            budgetUsed = expenses
                .filter { e -> e.expenseTypeId?.let(typeById::get)?.countsTowardBudget == true }
                .sumOf { fx.toBase(it) },
            toPots = moved(TxKind.TO_POT, debts = false),
            fromPots = moved(TxKind.FROM_POT, debts = false),
            fromCarryOver = fromCarryOver(list, fx, carryOver),
            fromDepot = list.filter { it.kind == TxKind.FROM_DEPOT }.sumOf { fx.toBase(it) },
            toDebts = moved(TxKind.TO_POT, debts = true),
            fromDebts = moved(TxKind.FROM_POT, debts = true),
        )
    }
}

/**
 * How the account balance (all accounts, base currency) got from the end of the previous month to
 * the end of the month: [carriedOver] - [takenOutBefore] - [paidFromCarryOver] + [net] + [takenOutForNext] +
 * [adjustments] + [exchange] = [end].
 */
data class BalanceCarry(
    /** Balance at the end of the previous month. */
    val carriedOver: Long,
    /** Income minus expenses and saving of the month, see [MonthSummary.net]. */
    val net: Long,
    /** Manual corrections ("Kontostand setzen"); neither income nor expense. */
    val adjustments: Long,
    /** Change in value of accounts in other currencies; 0 with a single currency. */
    val exchange: Long,
    /** Balance at the end of the month. */
    val end: Long,
    /** Taken out of pots last month for this one: part of [carriedOver] that counts in [net]. */
    val takenOutBefore: Long = 0,
    /** Taken out of pots this month for the next one: on the account, but not in [net]. */
    val takenOutForNext: Long = 0,
    /** Spent, invested or saved from [carriedOver] instead of this month's money. */
    val paidFromCarryOver: Long = 0,
) {
    companion object {
        /** [all] must contain every booking up to the end of [month], not only those of the month. */
        fun of(month: YearMonth, all: List<TransactionEntity>, fx: Fx = Fx.current): BalanceCarry {
            val inMonth = all.filter { YearMonth.from(it.date) == month }
            val (corrections, flows) = inMonth.partition { it.kind == TxKind.ADJUSTMENT }
            val start = Ledger.accountBalance(all, month.minusMonths(1).atEndOfMonth(), fx)
            val end = Ledger.accountBalance(all, month.atEndOfMonth(), fx)
            val moved = flows.sumOf { Ledger.baseDelta(it, fx) }
            val adjustments = corrections.sumOf { Ledger.baseDelta(it, fx) }
            val before = all.filter { it.countedMonth == month && YearMonth.from(it.date) != month }.sumOf { fx.toBase(it) }
            val forNext = flows.filter { it.countedMonth != month }.sumOf { fx.toBase(it) }
            val paid = fromCarryOver(all.filter { it.countedMonth == month }, fx, carryOverAvailable(month, all, fx))
            return BalanceCarry(
                carriedOver = start,
                net = moved + before - forNext + paid,
                adjustments = adjustments,
                exchange = end - start - moved - adjustments,
                end = end,
                takenOutBefore = before,
                takenOutForNext = forNext,
                paidFromCarryOver = paid,
            )
        }
    }
}

/** State of the monthly budget for display. */
data class BudgetState(
    val budget: Long,
    val used: Long,
    val warnPercent: Int,
    /** Overdrawn budget carried over from earlier months (see [BudgetDebt]). */
    val carried: Long = 0,
) {
    val available: Long get() = budget - used - carried
    val ratio: Float get() = if (budget <= 0) 0f else (used + carried).toFloat() / budget
    val isOver: Boolean get() = budget > 0 && used + carried > budget
    val isWarning: Boolean get() = budget > 0 && !isOver && ratio * 100 >= warnPercent
}
