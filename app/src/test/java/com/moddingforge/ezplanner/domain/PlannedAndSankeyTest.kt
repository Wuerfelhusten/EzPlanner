package com.moddingforge.ezplanner.domain

import com.moddingforge.ezplanner.data.db.DefaultData
import com.moddingforge.ezplanner.data.db.IncomeType
import com.moddingforge.ezplanner.data.db.PotEntity
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.data.db.Interval
import com.moddingforge.ezplanner.data.db.StandingOrderEntity
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PlannedAndSankeyTest {
    private fun d(s: String) = LocalDate.parse(s)

    private val salary = StandingOrderEntity(
        id = 7, title = "Gehalt", amountCents = 224728, kind = TxKind.INCOME, interval = Interval.MONTHLY,
        startDate = d("2026-11-28"), incomeType = IncomeType.REGULAR,
    )

    @Test
    fun `salary later in the month is planned, booked ones are not`() {
        val planned = Schedule.planned(listOf(salary), d("2026-11-01"), d("2026-11-30"))
        assertEquals(1, planned.size)
        assertEquals(d("2026-11-28"), planned[0].date)
        assertEquals(TxKind.INCOME, planned[0].kind)
        assertEquals(Schedule.PLANNED_ID, planned[0].id)

        // After booking November (nextIndex = 1) only December onwards is planned.
        val rest = Schedule.planned(listOf(salary.copy(nextIndex = 1)), d("2026-11-01"), d("2026-12-31"))
        assertEquals(listOf(d("2026-12-28")), rest.map { it.date })

        val s = MonthSummaryCalculator.calculate(java.time.YearMonth.of(2026, 11), planned, DefaultData.expenseTypes, DefaultData.categories)
        assertEquals(224728L, s.incomeTotal)
    }

    @Test
    fun `money passing through a pot is counted once`() {
        fun tx(kind: TxKind, cents: Long, type: Long? = null, pot: Long? = null) = TransactionEntity(
            date = d("2026-11-10"), amountCents = cents, kind = kind, title = "t", expenseTypeId = type, potId = pot,
            incomeType = if (kind == TxKind.INCOME) IncomeType.OTHER else null,
        )
        // Other income -> pot -> back to the account -> invested (amounts from a real month).
        val list = listOf(
            tx(TxKind.INCOME, 425486),
            tx(TxKind.TO_POT, 689904, pot = 1),
            tx(TxKind.FROM_POT, 398338, pot = 1),
            tx(TxKind.EXPENSE, 398338, DefaultData.TYPE_INVEST),
            tx(TxKind.EXPENSE, 899, DefaultData.TYPE_BUDGET),
        )
        val data = SankeyBuilder.build(list, DefaultData.expenseTypes, emptyList(), false)
        assertTrue(data.nodes.none { it.key == "in:pots" })
        assertEquals(291566L, data.value("saving"))
        assertEquals(265317L, data.value("in:deficit"))
        assertEquals(690803L, data.value("total"))

        // Complete round trip: the pot does not show up at all.
        val round = SankeyBuilder.build(
            listOf(tx(TxKind.INCOME, 1000), tx(TxKind.TO_POT, 1000, pot = 1), tx(TxKind.FROM_POT, 1000, pot = 1), tx(TxKind.EXPENSE, 1000, DefaultData.TYPE_INVEST)),
            DefaultData.expenseTypes, emptyList(), false,
        )
        assertEquals(1000L, round.value("total"))
        assertTrue(round.nodes.none { it.key == "in:pots" || it.key == "saving" })

        // From one pot into another: stays visible on both sides.
        val between = SankeyBuilder.build(
            listOf(tx(TxKind.FROM_POT, 500, pot = 1), tx(TxKind.TO_POT, 500, pot = 2)), DefaultData.expenseTypes, emptyList(), false,
        )
        assertEquals(500L, between.value("in:pots"))
        assertEquals(500L, between.value("saving"))
    }

    @Test
    fun `with categories, savings are split by pot`() {
        fun tx(kind: TxKind, cents: Long, type: Long? = null, cat: Long? = null, pot: Long? = null) =
            TransactionEntity(date = d("2026-11-10"), amountCents = cents, kind = kind, title = "t", expenseTypeId = type, categoryId = cat, potId = pot)
        val categories = DefaultData.categories.mapIndexed { i, c -> c.copy(id = i + 1L) }
        val pots = listOf("Urlaub", "Auto", "Leer").mapIndexed { i, n -> PotEntity(id = i + 1L, name = n, kind = PotKind.SAVINGS) }
        val list = listOf(
            tx(TxKind.INCOME, 500000),
            tx(TxKind.TO_POT, 10000, pot = 1), tx(TxKind.TO_POT, 40000, pot = 2),
            tx(TxKind.TO_POT, 5000, pot = 3), tx(TxKind.FROM_POT, 5000, pot = 3), // only passed through
            tx(TxKind.EXPENSE, 80000, DefaultData.TYPE_FIXED, 1), tx(TxKind.EXPENSE, 100, DefaultData.TYPE_FIXED, 2),
            tx(TxKind.EXPENSE, 30000, DefaultData.TYPE_BUDGET, 2), tx(TxKind.EXPENSE, 90000, DefaultData.TYPE_BUDGET, 3),
            tx(TxKind.EXPENSE, 70000, DefaultData.TYPE_INVEST),
        )
        fun flow(byCategory: Boolean) = SankeyBuilder.build(list, DefaultData.expenseTypes, categories, byCategory, pots = pots)
        val data = flow(true)
        assertEquals(listOf("cat:3", "cat:2", "cat:1", "pot:2", "pot:1"), data.nodes.filter { it.column == 3 }.map { it.key })
        assertEquals(listOf("Auto", "Urlaub"), data.nodes.filter { it.role == SankeyRole.POT }.map { it.label })
        assertEquals(50000L, data.links.filter { it.from == "saving" }.sumOf { it.value })
        assertEquals(70000L, data.value("type:${DefaultData.TYPE_INVEST}"))
        assertTrue(flow(false).nodes.none { it.column == 3 })
    }

    @Test
    fun `sankey labels never overlap`() {
        val slots = listOf(
            listOf(SankeyLayout.Slot("a", 1_000_000, 30f)),
            listOf(900_000L, 90_000L, 9_000L, 900L, 100L).mapIndexed { i, v -> SankeyLayout.Slot("b$i", v, 30f) },
        )
        val scale = SankeyLayout.scale(slots, 400f, 10f)
        val tops = SankeyLayout.tops(slots, 400f, 10f, scale)
        val centers = slots[1].map { tops.getValue(it.key) + SankeyLayout.barHeight(it.value, scale) / 2 }
        centers.zipWithNext { a, b -> assertTrue(b - a >= 39.9f) }
        assertTrue(centers.first() - 900_000 * scale / 2 >= -0.1)
        assertTrue(centers.last() + 15 <= 400.1f)
        // The space is used: the big one takes what the small labels leave.
        assertEquals(400.0 - 4 * 40, 900_000 * scale, 0.5)
    }

    @Test
    fun `sankey balances inflow and outflow`() {
        val day = d("2026-11-10")
        fun tx(kind: TxKind, cents: Long, type: Long? = null, cat: Long? = null) =
            TransactionEntity(date = day, amountCents = cents, kind = kind, title = "t", expenseTypeId = type, categoryId = cat, incomeType = if (kind == TxKind.INCOME) IncomeType.REGULAR else null, potId = if (kind == TxKind.TO_POT) 1 else null)
        val categories = DefaultData.categories.mapIndexed { i, c -> c.copy(id = i + 1L) }
        val list = listOf(
            tx(TxKind.INCOME, 200000),
            tx(TxKind.EXPENSE, 80000, DefaultData.TYPE_FIXED, 1),
            tx(TxKind.EXPENSE, 30000, DefaultData.TYPE_BUDGET, 2),
            tx(TxKind.TO_POT, 50000),
        )
        val data = SankeyBuilder.build(list, DefaultData.expenseTypes, categories, byCategory = true)
        assertEquals(200000L, data.value("total"))
        assertEquals(40000L, data.value("rest"))
        assertEquals(50000L, data.value("saving"))
        assertEquals(80000L, data.value("cat:1"))
        assertTrue(data.nodes.none { it.key == "in:deficit" })

        // More out than in: the gap comes "from the account".
        val deficit = SankeyBuilder.build(list + tx(TxKind.EXPENSE, 100000, DefaultData.TYPE_SPECIAL), DefaultData.expenseTypes, categories, false)
        assertEquals(60000L, deficit.value("in:deficit"))
        assertTrue(deficit.nodes.none { it.key == "rest" })
    }
}
