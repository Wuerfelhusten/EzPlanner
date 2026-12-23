package com.moddingforge.ezplanner.domain

import com.moddingforge.ezplanner.data.db.CategoryEntity
import com.moddingforge.ezplanner.data.db.DefaultData
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class YearReviewTest {
    private val types = DefaultData.expenseTypes
    private val food = CategoryEntity(id = 7, name = "Food", color = 0xFF00FF00)
    private val plan = BudgetPlan(30000)

    private fun tx(date: String, cents: Long, title: String = "x", kind: TxKind = TxKind.EXPENSE, order: Long? = null, category: Long? = null) =
        TransactionEntity(
            date = LocalDate.parse(date), amountCents = cents, kind = kind, title = title, standingOrderId = order, categoryId = category,
            expenseTypeId = if (kind != TxKind.EXPENSE) null else if (order != null) DefaultData.TYPE_FIXED else DefaultData.TYPE_BUDGET,
        )

    private fun review(all: List<TransactionEntity>, year: Int = 2026) = YearReview.of(year, all, types, listOf(food), plan)

    /** Used since 22 November: rent by order, some shopping. */
    private val started = listOf(
        tx("2026-10-01", 100000, kind = TxKind.ADJUSTMENT),
        tx("2026-11-22", 200000, kind = TxKind.INCOME),
        tx("2026-11-25", 50000, "Rent", order = 1),
        tx("2026-11-26", 1000, "Bakery", category = 7),
        tx("2026-12-01", 2000, "bakery ", category = 7),
        tx("2026-12-01", 3000, "Bakery", category = 7),
        tx("2026-12-05", 40000, "Bike"),
        tx("2026-12-25", 50000, "Rent", order = 1),
        tx("2026-12-30", 20000, kind = TxKind.TO_POT),
    )

    @Test fun `a year started in November counts two months`() {
        val r = review(started)!!
        assertEquals(YearPeriod(YearMonth.of(2026, 11), YearMonth.of(2026, 12)), r.period)
        assertFalse(r.period.isFullYear)
        assertEquals(146000L, r.summary.expensesTotal)
        assertEquals(73000L, r.expensesPerMonth)
        assertEquals(6, r.expenseCount)
        assertEquals("Bike", r.biggest?.title)
        assertEquals(3, r.favorite?.count)
        assertEquals(6000L, r.favorite?.cents)
        assertEquals(listOf(6000L), r.topCategories.map { it.cents })
        assertEquals(YearMonth.of(2026, 12), r.priciestMonth?.month)
        // Two months: the cheapest is just "the other one". No year before to compare with.
        assertNull(r.cheapestMonth)
        assertNull(r.changePercent)
        // 22 Nov to 31 Dec, shopping on three days.
        assertEquals(40, r.days)
        assertEquals(37, r.freeDays)
        assertEquals(10, r.savingsPercent)
        // Budget 300: November kept, December not.
        assertEquals(2 to 1, r.budgetMonths to r.budgetKept)
    }

    @Test fun `one month has no average and no month ranking`() {
        val r = review(listOf(tx("2026-12-20", 1000)))!!
        assertEquals(1, r.period.months)
        assertNull(r.expensesPerMonth)
        assertNull(r.priciestMonth)
        assertNull(r.favorite)
        assertNull(r.savingsPercent)
    }

    @Test fun `nothing to review without expenses`() {
        assertNull(review(emptyList()))
        assertNull(review(listOf(tx("2026-12-20", 1000, kind = TxKind.INCOME))))
        assertNull(review(started, 2025))
        assertNull(review(started, 2027))
    }

    @Test fun `compares months, not years`() {
        val old = (10..12).map { tx("2026-$it-10", 10000) }
        val full = (1..12).map { tx("2027-%02d-10".format(it), 12000) }
        val r = review(old + full, 2027)!!
        assertTrue(r.period.isFullYear)
        assertEquals(20, r.changePercent)
    }

    @Test fun `the running year ends with the given month`() {
        assertEquals(1, YearPeriod.of(2026, started, YearMonth.of(2026, 11))!!.months)
        assertNull(YearPeriod.of(2026, started, YearMonth.of(2026, 10)))
        assertNull(YearPeriod.of(2027, started, YearMonth.of(2027, 1)))
        assertEquals(2026, YearReview.latestYear(LocalDate.of(2027, 1, 1)))
        assertEquals(2025, YearReview.latestYear(LocalDate.of(2026, 12, 31)))
    }
}
