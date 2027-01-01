package com.moddingforge.ezplanner.domain

import com.moddingforge.ezplanner.data.db.CategoryEntity
import com.moddingforge.ezplanner.data.db.ExpenseTypeEntity
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Months of [year] the app was really used in, so that a year started in November is not treated as twelve months. */
data class YearPeriod(val first: YearMonth, val last: YearMonth) {
    val months: Int get() = ChronoUnit.MONTHS.between(first, last).toInt() + 1
    val isFullYear: Boolean get() = months == 12
    operator fun contains(month: YearMonth) = month in first..last

    companion object {
        /** Corrections do not count as use: a starting balance is not a month of bookings. */
        private val TransactionEntity.isUse get() = kind != TxKind.ADJUSTMENT && kind != TxKind.POT_ADJUSTMENT

        fun firstUse(all: List<TransactionEntity>): YearMonth? = all.filter { it.isUse }.minOfOrNull { it.countedMonth }

        /** From the first month with bookings (January if there are older ones) up to [until]; null if nothing is in it. */
        fun of(year: Int, all: List<TransactionEntity>, until: YearMonth = YearMonth.of(year, 12)): YearPeriod? {
            val first = maxOf(firstUse(all) ?: return null, YearMonth.of(year, 1))
            val last = minOf(until, YearMonth.of(year, 12))
            return if (first > last || all.none { it.isUse && it.countedMonth in first..last }) null else YearPeriod(first, last)
        }
    }
}

/** The finished year in figures. Everything optional is null when there is too little data to say it honestly. */
data class YearReview(
    val year: Int,
    val period: YearPeriod,
    val summary: MonthSummary,
    /** Number of expenses, standing orders included. */
    val expenseCount: Int,
    val topCategories: List<CategoryAmount>,
    /** Largest expense entered by hand; rent and other standing orders are no news. */
    val biggest: TransactionEntity?,
    /** Title entered most often, with how often and how much. */
    val favorite: Favorite?,
    val priciestMonth: MonthAmount?,
    val cheapestMonth: MonthAmount?,
    /** Days without an expense entered by hand, since the first booking. */
    val freeDays: Int,
    val days: Int,
    /** Months with a budget, and how many of them stayed within it. */
    val budgetMonths: Int,
    val budgetKept: Int,
    /** Expenses per month compared with the year before, in percent. */
    val changePercent: Int?,
) {
    data class Favorite(val title: String, val count: Int, val cents: Long)
    data class MonthAmount(val month: YearMonth, val cents: Long)

    /** Null with a single month: an average of one says nothing. */
    val expensesPerMonth: Long? get() = if (period.months > 1) summary.expensesTotal / period.months else null

    /** Share of the income that was saved or invested; null without income or savings. */
    val savingsPercent: Int?
        get() = if (summary.incomeTotal > 0 && summary.savedNet > 0) (summary.savedNet * 100 / summary.incomeTotal).toInt() else null

    companion object {
        private const val TOP = 5
        private const val FAVORITE_MIN = 3
        private const val COMPARE_MIN_MONTHS = 3

        /** Newest year that is over on [today]. */
        fun latestYear(today: LocalDate): Int = today.year - 1

        /** Null if there are no expenses in [year]. */
        fun of(
            year: Int,
            all: List<TransactionEntity>,
            types: List<ExpenseTypeEntity>,
            categories: List<CategoryEntity>,
            budget: BudgetPlan,
            fx: Fx = Fx.current,
            debtPots: Set<Long> = emptySet(),
        ): YearReview? {
            val period = YearPeriod.of(year, all) ?: return null
            val list = all.filter { it.countedMonth.year == year }
            val summary = MonthSummaryCalculator.summarize(list, types, categories, fx, debtPots = debtPots)
            if (summary.expensesTotal <= 0) return null

            val saving = types.filter { it.countsAsSaving }.map { it.id }.toSet()
            val expenses = list.filter { it.kind == TxKind.EXPENSE && it.expenseTypeId !in saving }
            val manual = expenses.filter { it.standingOrderId == null }

            val months = generateSequence(period.first) { it.plusMonths(1) }.takeWhile { it <= period.last }.toList()
            val perMonth = months.map { m -> MonthAmount(m, expenses.filter { it.countedMonth == m }.sumOf { fx.toBase(it) }) }
            val withBudget = months.filter { budget.forMonth(it) > 0 }
            val start = maxOf(LocalDate.of(year, 1, 1), all.filter { it.kind == TxKind.EXPENSE || it.kind == TxKind.INCOME }.minOf { it.date })
            val days = ChronoUnit.DAYS.between(start, LocalDate.of(year, 12, 31)).toInt() + 1
            val average = summary.expensesTotal / period.months

            val before = YearPeriod.of(year - 1, all)?.takeIf { it.months >= COMPARE_MIN_MONTHS && period.months >= COMPARE_MIN_MONTHS }
            val averageBefore = before?.let { p ->
                MonthSummaryCalculator.summarize(all.filter { it.countedMonth.year == year - 1 }, types, categories, fx).expensesTotal / p.months
            }

            return YearReview(
                year = year,
                period = period,
                summary = summary,
                expenseCount = expenses.size,
                topCategories = summary.expensesByCategory.filter { it.category != null && it.cents > 0 }.take(TOP),
                biggest = manual.maxByOrNull { fx.toBase(it) },
                favorite = manual.groupBy { it.title.trim().lowercase() }.values
                    .maxWithOrNull(compareBy({ it.size }, { l -> l.sumOf { fx.toBase(it) } }))
                    ?.takeIf { it.size >= FAVORITE_MIN }
                    ?.let { l -> Favorite(l.first().title, l.size, l.sumOf { fx.toBase(it) }) },
                priciestMonth = perMonth.maxBy { it.cents }.takeIf { months.size > 1 },
                cheapestMonth = perMonth.minBy { it.cents }.takeIf { months.size > 2 },
                freeDays = days - manual.map { it.date }.filter { it.year == year && it >= start }.distinct().size,
                days = days,
                budgetMonths = withBudget.size,
                budgetKept = withBudget.count { m ->
                    MonthSummaryCalculator.calculate(m, list, types, categories, fx).budgetUsed <= budget.forMonth(m)
                },
                changePercent = averageBefore?.takeIf { it > 0 }?.let { Math.round((average - it) * 100.0 / it).toInt() },
            )
        }
    }
}
