package com.moddingforge.ezplanner.domain

import com.moddingforge.ezplanner.data.db.AccountEntity
import com.moddingforge.ezplanner.data.db.DebtDirection
import com.moddingforge.ezplanner.data.db.PotEntity
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import java.time.LocalDate

/**
 * Balances are never stored; they are always the sum of all bookings. That keeps everything
 * consistent when a booking is edited or deleted.
 */
object Ledger {

    /** Effect of a booking on the total of all accounts (a transfer between own accounts is 0). */
    fun accountDelta(tx: TransactionEntity): Long = when (tx.kind) {
        TxKind.INCOME, TxKind.FROM_POT -> tx.amountCents
        TxKind.EXPENSE, TxKind.TO_POT -> -tx.amountCents
        TxKind.ADJUSTMENT -> tx.amountCents
        TxKind.POT_ADJUSTMENT, TxKind.TRANSFER -> 0
    }

    /** Effect of a booking on one account. */
    fun accountDeltaFor(tx: TransactionEntity, accountId: Long): Long = when {
        tx.kind == TxKind.TRANSFER -> when (accountId) {
            tx.toAccountId -> tx.amountCents
            tx.accountId -> -tx.amountCents
            else -> 0
        }
        tx.accountId == accountId -> accountDelta(tx)
        else -> 0
    }

    /**
     * Effect of a booking on a pot's balance.
     *
     * Savings pots and "owes me" debt pots grow when money goes from the account into them.
     * An "I owe" debt pot is the amount I still owe: borrowing (pot -> account) raises it,
     * repaying (account -> pot) lowers it.
     */
    fun potDelta(tx: TransactionEntity, pot: PotEntity): Long {
        val iOwe = pot.direction == DebtDirection.I_OWE
        return when (tx.kind) {
            TxKind.TO_POT -> if (iOwe) -tx.amountCents else tx.amountCents
            TxKind.FROM_POT -> if (iOwe) tx.amountCents else -tx.amountCents
            TxKind.POT_ADJUSTMENT -> tx.amountCents
            else -> 0
        }
    }

    /** The pot transfer that reduces a debt pot: repaying what I owe, or receiving what I am owed. */
    fun repaymentKind(pot: PotEntity): TxKind? = when {
        pot.kind != PotKind.DEBT -> null
        pot.direction == DebtDirection.I_OWE -> TxKind.TO_POT
        else -> TxKind.FROM_POT
    }

    /**
     * Balance of all accounts together on [asOf] (end of that day). Bookings dated later are
     * planned and do not count yet, e.g. an expense entered today for the 1st of next month.
     */
    fun accountBalance(all: List<TransactionEntity>, asOf: LocalDate): Long =
        all.filter { !it.date.isAfter(asOf) }.sumOf(::accountDelta)

    fun accountBalanceFor(all: List<TransactionEntity>, accountId: Long, asOf: LocalDate): Long =
        all.filter { !it.date.isAfter(asOf) }.sumOf { accountDeltaFor(it, accountId) }

    fun accountBalances(all: List<TransactionEntity>, accounts: List<AccountEntity>, asOf: LocalDate): Map<Long, Long> =
        accounts.associate { a -> a.id to accountBalanceFor(all, a.id, asOf) }

    /** Correction that brings [pot] to [targetCents] on [date] without touching the account; null if it already matches. */
    fun potCorrection(all: List<TransactionEntity>, pot: PotEntity, targetCents: Long, date: LocalDate): TransactionEntity? {
        val diff = targetCents - potBalances(all, listOf(pot), date).getValue(pot.id)
        if (diff == 0L) return null
        return TransactionEntity(
            date = date, amountCents = diff, kind = TxKind.POT_ADJUSTMENT, title = "Stand angepasst", potId = pot.id,
        )
    }

    fun potBalances(all: List<TransactionEntity>, pots: List<PotEntity>, asOf: LocalDate): Map<Long, Long> {
        val byId = pots.associateBy { it.id }
        val result = pots.associate { it.id to 0L }.toMutableMap()
        for (tx in all) {
            if (tx.date.isAfter(asOf)) continue
            val pot = tx.potId?.let(byId::get) ?: continue
            result[pot.id] = result.getValue(pot.id) + potDelta(tx, pot)
        }
        return result
    }
}
