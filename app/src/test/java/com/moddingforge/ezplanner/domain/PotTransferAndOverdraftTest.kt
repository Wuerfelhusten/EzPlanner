package com.moddingforge.ezplanner.domain

import com.moddingforge.ezplanner.data.db.AccountEntity
import com.moddingforge.ezplanner.data.db.DebtDirection
import com.moddingforge.ezplanner.data.db.DefaultData
import com.moddingforge.ezplanner.data.db.Overdraft
import com.moddingforge.ezplanner.data.db.PotEntity
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class PotTransferAndOverdraftTest {
    private val today = LocalDate.parse("2026-12-20")
    private val a = PotEntity(1, "A", PotKind.SAVINGS, overdraft = Overdraft.ASK)
    private val b = PotEntity(2, "B", PotKind.SAVINGS, overdraft = Overdraft.BLOCK)
    private val account = AccountEntity(1, "Giro", overdraft = Overdraft.ALLOW)

    private fun tx(kind: TxKind, cents: Long, pot: Long? = null, to: Long? = null, date: LocalDate = today, id: Long = 0) =
        TransactionEntity(id = id, date = date, amountCents = cents, kind = kind, title = "", potId = pot, toPotId = to)

    private fun balances(all: List<TransactionEntity>) = Ledger.potBalances(all, listOf(a, b), today).values.toList()
    private fun check(tx: TransactionEntity, all: List<TransactionEntity>, accounts: List<AccountEntity> = listOf(account), pots: List<PotEntity> = listOf(a, b)) =
        OverdraftCheck.of(tx, all, pots, accounts, today).map { Triple(it.name, it.available, it.after) }

    @Test
    fun `moving money between pots leaves account and month alone`() {
        val all = listOf(tx(TxKind.TO_POT, 30000, 1))
        val moved = all + tx(TxKind.POT_TRANSFER, 10000, 1, 2)
        assertEquals(listOf(20000L, 10000L), balances(moved))
        assertEquals(Ledger.accountBalance(all, today), Ledger.accountBalance(moved, today))
        val month = YearMonth.from(today)
        fun summary(l: List<TransactionEntity>) = MonthSummaryCalculator.calculate(month, l, DefaultData.expenseTypes, emptyList())
        assertEquals(summary(all), summary(moved))
        assertEquals(BalanceCarry.of(month, all), BalanceCarry.of(month, moved))
        fun flow(l: List<TransactionEntity>) = SankeyBuilder.build(l, DefaultData.expenseTypes, emptyList(), false)
        assertEquals(flow(all), flow(moved))
    }

    @Test
    fun `amount is in the base currency even with a foreign account`() {
        val fx = Fx("EUR", mapOf(1L to "USD"), RateTable.EMPTY)
        val t = tx(TxKind.POT_TRANSFER, 10000, 1, 2)
        assertEquals(10000L, fx.toBase(t))
        assertEquals(listOf(-10000L, 10000L), Ledger.potBalances(listOf(t), listOf(a, b), today, fx).values.toList())
    }

    @Test
    fun `deleting a pot keeps the balance of the other one`() {
        val all = listOf(tx(TxKind.TO_POT, 30000, 1), tx(TxKind.POT_TRANSFER, 10000, 1, 2, id = 5), tx(TxKind.POT_TRANSFER, 4000, 2, 1, id = 6))
        for (gone in listOf(a, b)) {
            val other = if (gone == a) b else a
            val before = Ledger.potBalances(all, listOf(other), today).getValue(other.id)
            val changed = Ledger.detachTransfers(all, gone).associateBy { it.id }
            val left = all.map { if (it.id != 0L) changed.getValue(it.id) else it }.filter { it.potId != gone.id }
            assertEquals(before, Ledger.potBalances(left, listOf(other), today).getValue(other.id))
        }
    }

    @Test
    fun `only bookings below zero are questioned`() {
        val all = listOf(tx(TxKind.TO_POT, 5000, 1, id = 1))
        assertEquals(emptyList<Any>(), check(tx(TxKind.FROM_POT, 5000, 1), all))
        assertEquals(listOf(Triple("A", 5000L, -15000L)), check(tx(TxKind.FROM_POT, 20000, 1), all))
        assertEquals(listOf(Triple("A", 5000L, -1000L)), check(tx(TxKind.POT_TRANSFER, 6000, 1, 2), all))
        // Allowed for A: no question.
        assertEquals(emptyList<Any>(), check(tx(TxKind.FROM_POT, 20000, 1), all, pots = listOf(a.copy(overdraft = Overdraft.ALLOW), b)))
        // Lowering an earlier deposit counts as well.
        val spent = all + tx(TxKind.FROM_POT, 5000, 1, id = 2)
        assertEquals(listOf(Triple("A", 0L, -2000L)), check(tx(TxKind.TO_POT, 3000, 1, id = 1), spent))
    }

    @Test
    fun `editing an overdrawn booking is fine unless it gets worse`() {
        val all = listOf(tx(TxKind.FROM_POT, 5000, 2, id = 1))
        assertEquals(emptyList<Any>(), check(all[0].copy(title = "neu"), all))
        assertEquals(emptyList<Any>(), check(all[0].copy(amountCents = 4000), all))
        assertEquals(1, check(all[0].copy(amountCents = 6000), all).size)
    }

    @Test
    fun `salary of the setup starts with the next payday`() {
        fun next(date: String) = com.moddingforge.ezplanner.data.SetupChoices("EUR", 0, 1, "", LocalDate.parse(date), 0, Overdraft.ASK).nextPayday(today).toString()
        assertEquals("2026-12-28", next("2026-12-28"))
        assertEquals("2027-01-20", next("2026-12-20"))
        assertEquals("2026-12-31", next("2026-10-31"))
    }

    @Test
    fun `accounts, planned bookings and debts`() {
        val strict = listOf(account.copy(overdraft = Overdraft.BLOCK))
        val later = today.plusDays(10)
        val all = listOf(tx(TxKind.INCOME, 1000), tx(TxKind.INCOME, 9000, date = later))
        assertEquals(listOf(Triple("Giro", 1000L, -4000L)), check(tx(TxKind.EXPENSE, 5000), all, strict))
        // On the 30th the income is there.
        assertEquals(emptyList<Any>(), check(tx(TxKind.EXPENSE, 5000, date = later), all, strict))
        // Setting the balance states a fact.
        assertEquals(emptyList<Any>(), check(tx(TxKind.ADJUSTMENT, -5000), all, strict))
        // Borrowing money is not overdrawing a pot.
        val debt = PotEntity(3, "Max", PotKind.DEBT, direction = DebtDirection.OWES_ME, overdraft = Overdraft.BLOCK)
        assertEquals(emptyList<Any>(), check(tx(TxKind.FROM_POT, 5000, 3), all, strict, listOf(debt)))
    }
}
