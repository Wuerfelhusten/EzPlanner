package com.moddingforge.ezplanner.domain

import com.moddingforge.ezplanner.data.db.DefaultData
import com.moddingforge.ezplanner.data.db.HoldingEntity
import com.moddingforge.ezplanner.data.db.HoldingKind
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import com.moddingforge.ezplanner.data.rates.CoinGecko
import com.moddingforge.ezplanner.data.rates.Eodhd
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.Locale

class DepotTest {
    private val today = LocalDate.parse("2026-12-24")
    private val fx = Fx.IDENTITY
    private val etf = HoldingEntity(1, "All-World", HoldingKind.ETF, price = 170.36)

    private fun buy(cents: Long, count: Double, date: String = "2026-12-01", id: Long = 0) = TransactionEntity(
        id = id, date = LocalDate.parse(date), amountCents = cents, kind = TxKind.EXPENSE, title = "",
        expenseTypeId = DefaultData.TYPE_INVEST, holdingId = 1, quantity = count,
    )

    private fun sell(cents: Long, count: Double, date: String = "2026-12-10", id: Long = 0) =
        buy(cents, count, date, id).copy(kind = TxKind.FROM_DEPOT, expenseTypeId = null)

    private fun position(h: HoldingEntity, vararg tx: TransactionEntity, fx: Fx = this.fx) = Depot.position(h, tx.toList(), today, fx)

    @After fun reset() { Formats.numberLocale = Locale.GERMANY }

    @Test fun `value and gain of what was owned before and bought since`() {
        val p = position(etf.copy(initialQuantity = 10.0, initialCostCents = 150000), buy(100000, 5.8697))
        assertEquals(15.8697, p.quantity, 1e-9)
        assertEquals(250000L, p.cost)
        assertEquals(270356L, p.value) // 15.8697 x 170.36 = 2703.562...
        assertEquals(20356L, p.gain)
        assertEquals(8.14, p.gainPercent!!, 0.01)
    }

    @Test fun `quantities add up without rounding errors`() {
        val p = position(etf, *Array(10) { buy(100, 0.1, id = it + 1L) })
        assertEquals(1.0, p.quantity, 0.0)
        assertTrue(position(etf, buy(300, 0.3), sell(300, 0.1, id = 1), sell(300, 0.2, id = 2)).isSold)
    }

    @Test fun `selling keeps the average price of the rest`() {
        val p = position(etf, buy(100000, 10.0), sell(60000, 4.0))
        assertEquals(6.0, p.quantity, 0.0)
        assertEquals(60000L, p.cost)
        assertEquals(20000L, p.realized)
        val gone = position(etf, buy(100000, 10.0), sell(90000, 10.0))
        assertEquals(listOf(0L, 0L, -10000L), listOf(gone.value, gone.cost, gone.realized))
    }

    @Test fun `without price or purchase price nothing is made up`() {
        assertNull(position(etf.copy(price = null), buy(100000, 1.0)).value)
        val unknown = position(etf.copy(initialQuantity = 2.0), buy(10000, 1.0))
        assertNull(unknown.cost)
        assertNull(unknown.gain)
        assertEquals(51108L, unknown.value)
        val total = Depot.total(listOf(unknown, position(etf, buy(10000, 1.0)), position(etf.copy(price = null), buy(500, 1.0))))
        assertEquals(DepotTotal(value = 68144, cost = 10000, gain = 7036, withoutPrice = 1), total)
    }

    @Test fun `biggest first, without price and sold last`() {
        fun p(id: Long, value: Long?, count: Double = 1.0) = Position(etf.copy(id = id), count, 0, 0, value)
        val list = listOf(p(1, 0, 0.0), p(2, null), p(3, 500), p(4, 9000))
        assertEquals(listOf(4L, 3L, 2L, 1L), Depot.sorted(list).map { it.holding.id })
    }

    @Test fun `prices in another currency need a rate`() {
        val usd = etf.copy(currency = "USD", price = 110.0, initialQuantity = 1.0, initialCostCents = 9000)
        assertNull(position(usd).value)
        val rates = RateTable(mapOf("USD" to mapOf(today to 1.1)))
        assertEquals(10000L, position(usd, fx = Fx("EUR", emptyMap(), rates)).value)
        // Yen have no decimals.
        val yen = usd.copy(currency = "JPY", price = 16000.0)
        assertEquals(10000L, position(yen, fx = Fx("EUR", emptyMap(), RateTable(mapOf("JPY" to mapOf(today to 160.0))))).value)
    }

    @Test fun `planned bookings do not count yet, later sales are checked`() {
        assertEquals(1.0, position(etf, buy(100, 1.0), buy(100, 1.0, "2027-01-01")).quantity, 0.0)
        val all = listOf(buy(100, 2.0, id = 1), sell(100, 1.0, id = 2))
        assertFalse(Depot.sellsTooMuch(etf, all, sell(100, 1.0)))
        assertTrue(Depot.sellsTooMuch(etf, all, sell(100, 1.5)))
        assertTrue(Depot.sellsTooMuch(etf, all, sell(100, 1.0, "2026-11-30")))
        // Editing the purchase itself.
        assertTrue(Depot.sellsTooMuch(etf, all, buy(100, 0.5, id = 1)))
    }

    @Test fun `a sale is neither income nor an expense`() {
        val dec = YearMonth.of(2026, 12)
        val income = buy(200000, 0.0).copy(kind = TxKind.INCOME, holdingId = null, quantity = null, expenseTypeId = null)
        val all = listOf(income, buy(100000, 10.0), sell(60000, 4.0))
        val s = MonthSummaryCalculator.calculate(dec, all, DefaultData.expenseTypes, emptyList(), fx)
        assertEquals(listOf(200000L, 0L, 100000L, 60000L, 40000L, 160000L), listOf(s.incomeTotal, s.expensesTotal, s.setAside, s.fromDepot, s.savedNet, s.net))
        assertEquals(160000L, Ledger.accountBalance(all, today, fx))
        val carry = BalanceCarry.of(dec, all, fx)
        assertEquals(listOf(160000L, 160000L, 0L), listOf(carry.net, carry.end, carry.exchange))
        val flow = SankeyBuilder.build(all, DefaultData.expenseTypes, emptyList(), false, fx)
        assertEquals(60000L, flow.value("in:depot"))
        assertEquals(160000L, flow.value("rest"))
    }

    @Test fun `suggested quantity`() {
        assertEquals(5.869923, Depot.quantityFor(etf, 100000, "EUR", today, fx)!!, 1e-9)
        assertNull(Depot.quantityFor(etf.copy(price = null), 100000, "EUR", today, fx))
    }

    @Test fun `decimal input and output`() {
        assertEquals(listOf(0.00123456, 1.234, 1234.5, 1234.5, 1234567.0, 0.5), listOf("0,00123456", "1.234", "1.234,5", "1,234.5", "1.234.567", ",5").map(Decimals::parse))
        listOf("", "abc", "-1", "1,2,3", ",").forEach { assertNull(it, Decimals.parse(it)) }
        assertEquals("0,001234", Decimals.format(0.001234))
        assertEquals("0,001234", Decimals.toInput(0.001234))
        assertEquals("10", Decimals.toInput(10.0))
        assertEquals("0,000003670 €".replace("70 ", "7 "), Decimals.price(3.67e-6, "EUR").replace('\u00A0', ' '))
        assertEquals("44.962,31 €", Decimals.price(44962.309910779244, "EUR").replace('\u00A0', ' '))
        assertEquals("170,36 €", Decimals.price(170.36, "EUR").replace('\u00A0', ' '))
    }

    @Test fun `answers of the price services`() {
        val quotes = CoinGecko.parseQuotes("""{"bitcoin":{"eur":44962.3,"last_updated_at":1798102459},"pepe":{"eur":3.67e-06,"last_updated_at":1798102474},"gone":{}}""", "EUR", ZoneOffset.UTC)
        assertEquals(setOf("bitcoin", "pepe"), quotes.keys)
        assertEquals(LocalDate.parse("2026-12-24"), quotes.getValue("bitcoin").date)
        assertEquals("SOL", CoinGecko.parseSearch("""{"coins":[{"id":"solana","name":"Solana","symbol":"SOL"}]}""", "EUR").single().ticker)

        val quote = Eodhd.parseQuote("""[{"date":"2026-12-22","close":341.54},{"date":"2026-12-23","close":342.43},{"date":"2026-12-24","close":null}]""")!!
        assertEquals(342.43, quote.price, 0.0)
        assertEquals(LocalDate.parse("2026-12-23"), quote.date)
        assertNull(Eodhd.parseQuote("[]"))
        val found = Eodhd.parseSearch(
            """[{"Code":"VWCE","Exchange":"XETRA","Name":"Vanguard","Currency":"EUR"},{"Code":"VOD","Exchange":"LSE","Name":"Vodafone","Currency":"GBX"},{"Code":"X","Exchange":"Y","Name":"Z","Currency":"XXX"}]""",
        )
        assertEquals(listOf("VWCE.XETRA" to 1.0, "VOD.LSE" to 0.01), found.map { it.symbol to it.factor })
        assertEquals("GBP", found[1].currency)
    }
}
