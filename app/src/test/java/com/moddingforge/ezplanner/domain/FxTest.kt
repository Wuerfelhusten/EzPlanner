package com.moddingforge.ezplanner.domain

import com.moddingforge.ezplanner.data.db.AccountEntity
import com.moddingforge.ezplanner.data.db.ExpenseTypeEntity
import com.moddingforge.ezplanner.data.db.PotEntity
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import com.moddingforge.ezplanner.data.rates.EcbRates
import com.moddingforge.ezplanner.ui.i18n.RegionFormats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class FxTest {
    private fun d(s: String) = LocalDate.parse(s)

    // 1 EUR = 1.10 USD on the 2nd, 1.20 USD from the 4th; 1 EUR = 160 JPY.
    private val rates = RateTable(
        mapOf(
            "USD" to mapOf(d("2026-11-02") to 1.10, d("2026-11-04") to 1.20),
            "JPY" to mapOf(d("2026-11-02") to 160.0),
        ),
    )
    private val usdAccount = AccountEntity(2, "US", 1, currency = "USD")
    private val fx = Fx("EUR", mapOf(1L to "EUR", 2L to "USD", 3L to "JPY"), rates)

    private fun tx(kind: TxKind, cents: Long, date: String, account: Long, to: Long? = null, type: Long? = null, pot: Long? = null) =
        TransactionEntity(date = d(date), amountCents = cents, kind = kind, title = "t", accountId = account, toAccountId = to, expenseTypeId = type, potId = pot)

    @Test
    fun `rate of the day, last one before it, or the first after it`() {
        assertEquals(1.10, rates.perEur("USD", d("2026-11-03"))!!, 0.0)
        assertEquals(1.20, rates.perEur("USD", d("2026-11-30"))!!, 0.0)
        assertEquals(1.10, rates.perEur("USD", d("2026-10-01"))!!, 0.0)
        assertEquals(1.0, rates.perEur("EUR", d("2026-10-01"))!!, 0.0)
        assertEquals(null, rates.perEur("CHF", d("2026-10-01")))
    }

    @Test
    fun `conversion respects the minor units of each currency`() {
        // 110.00 USD -> 100.00 EUR
        assertEquals(10000L, fx.convert(11000, "USD", "EUR", d("2026-11-02")))
        // 100.00 EUR -> 16000 JPY (no decimals)
        assertEquals(16000L, fx.convert(10000, "EUR", "JPY", d("2026-11-02")))
        // 16000 JPY -> 110.00 USD via EUR
        assertEquals(11000L, fx.convert(16000, "JPY", "USD", d("2026-11-02")))
        // No rate: unchanged
        assertEquals(500L, fx.convert(500, "CHF", "EUR", d("2026-11-02")))
    }

    @Test
    fun `bookings count in the base currency at their day's rate`() {
        val budget = ExpenseTypeEntity(2, "Budget", countsTowardBudget = true)
        val all = listOf(
            tx(TxKind.EXPENSE, 11000, "2026-11-02", 2, type = 2), // 100 EUR
            tx(TxKind.EXPENSE, 12000, "2026-11-05", 2, type = 2), // 100 EUR
            tx(TxKind.EXPENSE, 5000, "2026-11-05", 1, type = 2), // 50 EUR
        )
        val s = MonthSummaryCalculator.calculate(java.time.YearMonth.of(2026, 11), all, listOf(budget), emptyList(), fx)
        assertEquals(25000L, s.budgetUsed)
        assertEquals(25000L, s.expensesTotal)
    }

    @Test
    fun `account balance in its own currency, total at the rate of the day`() {
        val all = listOf(
            tx(TxKind.INCOME, 100000, "2026-11-01", 1),
            tx(TxKind.INCOME, 11000, "2026-11-02", 2),
            // 100 EUR from the euro account arrive as 110 USD (rate of the 2nd).
            tx(TxKind.TRANSFER, 10000, "2026-11-02", 1, to = 2),
        )
        val day = d("2026-11-03")
        val balances = Ledger.accountBalances(all, listOf(DefaultEur, usdAccount), day, fx)
        assertEquals(90000L, balances[1L])
        assertEquals(22000L, balances[2L])
        // 900 EUR + 220 USD / 1.10 = 1100 EUR
        assertEquals(110000L, Ledger.accountBalance(all, day, fx))
        // A later rate changes the total, not the bookings: 220 USD / 1.20 = 183.33 EUR
        assertEquals(90000L + 18333L, Ledger.accountBalance(all, d("2026-11-04"), fx))
    }

    @Test
    fun `balance carried over plus the month gives the balance at month end`() {
        val one = Fx("EUR", mapOf(1L to "EUR"), RateTable.EMPTY)
        val all = listOf(
            tx(TxKind.INCOME, 200000, "2026-10-01", 1),
            tx(TxKind.EXPENSE, 50000, "2026-10-31", 1),
            tx(TxKind.INCOME, 100000, "2026-11-01", 1),
            tx(TxKind.EXPENSE, 30000, "2026-11-30", 1),
            tx(TxKind.TO_POT, 20000, "2026-11-10", 1, pot = 7),
            tx(TxKind.POT_ADJUSTMENT, 999, "2026-11-10", 1, pot = 7),
            tx(TxKind.ADJUSTMENT, -1000, "2026-11-12", 1),
            tx(TxKind.INCOME, 77700, "2026-12-01", 1),
        )
        val november = java.time.YearMonth.of(2026, 11)
        assertEquals(BalanceCarry(150000, 50000, -1000, 0, 199000), BalanceCarry.of(november, all, one))
        assertEquals(MonthSummaryCalculator.calculate(november, all, emptyList(), emptyList(), one).net, 50000L)
        // The end of one month is what the next one takes over; the first month starts at 0.
        assertEquals(199000L, BalanceCarry.of(november.plusMonths(1), all, one).carriedOver)
        assertEquals(0L, BalanceCarry.of(november.minusMonths(1), all, one).carriedOver)
    }

    @Test
    fun `rate changes of a foreign account are shown separately`() {
        val all = listOf(
            tx(TxKind.INCOME, 13200, "2026-11-02", 2), // 120 EUR at 1.10, 110 EUR at 1.20
            tx(TxKind.TRANSFER, 10000, "2026-11-02", 1, to = 2), // 110 USD: 100 EUR, later 91.67 EUR
        )
        val c = BalanceCarry.of(java.time.YearMonth.of(2026, 11), all, fx)
        assertEquals(12000L, c.net)
        assertEquals(c.end, c.carriedOver + c.net + c.adjustments + c.exchange)
        assertEquals(-1833L, c.exchange)
    }

    @Test
    fun `entered received amount wins over the rate`() {
        val t = tx(TxKind.TRANSFER, 10000, "2026-11-02", 1, to = 2).copy(toAmountCents = 10800)
        assertEquals(10800L, Ledger.accountDeltaFor(t, 2, fx))
        assertEquals(-10000L, Ledger.accountDeltaFor(t, 1, fx))
    }

    @Test
    fun `pots are kept in the base currency`() {
        val pot = PotEntity(7, "Reise", PotKind.SAVINGS)
        val all = listOf(
            tx(TxKind.TO_POT, 11000, "2026-11-02", 2, pot = 7),
            tx(TxKind.POT_ADJUSTMENT, 500, "2026-11-02", 2, pot = 7),
        )
        assertEquals(10500L, Ledger.potBalances(all, listOf(pot), d("2026-11-10"), fx)[7L])
    }

    @Test
    fun `single currency needs no rates`() {
        val one = Fx("EUR", mapOf(1L to "EUR"), RateTable.EMPTY)
        assertTrue(one.single)
        assertTrue(one.missingRates.isEmpty())
        assertEquals(setOf("USD"), Fx("EUR", mapOf(1L to "EUR", 2L to "USD"), RateTable.EMPTY).missingRates)
    }

    @Test
    fun `ecb xml is parsed per day`() {
        val xml = """
            <gesmes:Envelope><Cube>
              <Cube time='2026-11-30'><Cube currency='USD' rate='1.0512'/><Cube currency='JPY' rate='158.2'/></Cube>
              <Cube time="2026-11-27"><Cube currency="USD" rate="1.0498"/></Cube>
            </Cube></gesmes:Envelope>
        """.trimIndent()
        val list = EcbRates.parse(xml)
        assertEquals(3, list.size)
        assertEquals(d("2026-11-30"), list[0].date)
        assertEquals("JPY", list[1].currency)
        assertEquals(1.0498, list[2].perEur, 0.0)
        assertEquals(d("2026-11-27"), list[2].date)
    }

    @Test
    fun `automatic date format follows the language`() {
        assertEquals("dd.MM.yyyy", RegionFormats.autoDatePattern(Locale.GERMANY))
        assertEquals("dd/MM/yyyy", RegionFormats.autoDatePattern(Locale.FRANCE))
        assertEquals("MM/dd/yyyy", RegionFormats.autoDatePattern(Locale.US))
        assertEquals("dd/MM/yyyy", RegionFormats.autoDatePattern(Locale.UK))
        assertEquals("31.12.2026", RegionFormats.sampleDate("", Locale.GERMANY))
        assertEquals("2026-12-31", RegionFormats.sampleDate("yyyy-MM-dd", Locale.US))
    }

    @Test
    fun `amounts in english format`() {
        val before = Formats.numberLocale
        try {
            Formats.numberLocale = Locale.US
            assertEquals("$1,234.56", Money.format(123456, "USD"))
            assertEquals("¥1,235", Money.format(1235, "JPY"))
            assertEquals(123456L, Money.parse("1,234.56", "USD"))
            assertEquals(1250L, Money.parse("12.5", "USD"))
            assertEquals(null, Money.parse("1.234", "USD"))
        } finally {
            Formats.numberLocale = before
        }
    }

    private companion object {
        val DefaultEur = AccountEntity(1, "Giro", 0)
    }
}
