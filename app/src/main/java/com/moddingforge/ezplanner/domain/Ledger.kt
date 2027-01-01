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

    /**
     * Effect of a booking on its account, in the account's currency (a transfer between own
     * accounts is 0 here; see [accountDeltaFor]).
     */
    fun accountDelta(tx: TransactionEntity): Long = when (tx.kind) {
        TxKind.INCOME, TxKind.FROM_POT, TxKind.FROM_DEPOT -> tx.amountCents
        TxKind.EXPENSE, TxKind.TO_POT -> -tx.amountCents
        TxKind.ADJUSTMENT -> tx.amountCents
        TxKind.POT_ADJUSTMENT, TxKind.TRANSFER, TxKind.POT_TRANSFER -> 0
    }

    /** Same as [accountDelta], in the base currency at the booking day's rate. */
    fun baseDelta(tx: TransactionEntity, fx: Fx = Fx.current): Long = when (tx.kind) {
        TxKind.INCOME, TxKind.FROM_POT, TxKind.FROM_DEPOT, TxKind.ADJUSTMENT -> fx.toBase(tx)
        TxKind.EXPENSE, TxKind.TO_POT -> -fx.toBase(tx)
        TxKind.POT_ADJUSTMENT, TxKind.TRANSFER, TxKind.POT_TRANSFER -> 0
    }

    /** Effect of a booking on one account, in that account's currency. */
    fun accountDeltaFor(tx: TransactionEntity, accountId: Long, fx: Fx = Fx.current): Long = when {
        tx.kind == TxKind.TRANSFER -> when (accountId) {
            tx.toAccountId -> fx.received(tx)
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
    fun potDelta(tx: TransactionEntity, pot: PotEntity, fx: Fx = Fx.current): Long {
        val iOwe = pot.direction == DebtDirection.I_OWE
        // Pots are kept in the base currency.
        val amount = fx.toBase(tx)
        return when (tx.kind) {
            TxKind.TO_POT -> if (iOwe) -amount else amount
            TxKind.FROM_POT -> if (iOwe) amount else -amount
            TxKind.POT_ADJUSTMENT -> tx.amountCents
            TxKind.POT_TRANSFER -> if (pot.id == tx.toPotId) amount else -amount
            else -> 0
        }
    }

    /** Ids of the debt pots among [pots]. Money moved there is neither saved nor taken out of savings. */
    fun debtIds(pots: List<PotEntity>): Set<Long> = pots.filter { it.kind == PotKind.DEBT }.map { it.id }.toSet()

    /** The pot transfer that reduces a debt pot: repaying what I owe, or receiving what I am owed. */
    fun repaymentKind(pot: PotEntity): TxKind? = when {
        pot.kind != PotKind.DEBT -> null
        pot.direction == DebtDirection.I_OWE -> TxKind.TO_POT
        else -> TxKind.FROM_POT
    }

    /**
     * Balance of all accounts together on [asOf] (end of that day), in the base currency. Bookings
     * dated later are planned and do not count yet, e.g. an expense entered today for the 1st of
     * next month. Accounts in other currencies are converted at the rate of [asOf].
     */
    fun accountBalance(all: List<TransactionEntity>, asOf: LocalDate, fx: Fx = Fx.current): Long {
        val until = all.filter { !it.date.isAfter(asOf) }
        if (fx.single) return until.sumOf(::accountDelta)
        val ids = until.flatMap { listOfNotNull(it.accountId, it.toAccountId) }.toSet()
        return ids.sumOf { id -> fx.toBase(until.sumOf { accountDeltaFor(it, id, fx) }, fx.currencyOf(id), asOf) }
    }

    fun accountBalanceFor(all: List<TransactionEntity>, accountId: Long, asOf: LocalDate, fx: Fx = Fx.current): Long =
        all.filter { !it.date.isAfter(asOf) }.sumOf { accountDeltaFor(it, accountId, fx) }

    fun accountBalances(all: List<TransactionEntity>, accounts: List<AccountEntity>, asOf: LocalDate, fx: Fx = Fx.current): Map<Long, Long> =
        accounts.associate { a -> a.id to accountBalanceFor(all, a.id, asOf, fx) }

    /** Correction that brings [pot] to [targetCents] on [date] without touching the account; null if it already matches. */
    fun potCorrection(all: List<TransactionEntity>, pot: PotEntity, targetCents: Long, date: LocalDate, fx: Fx = Fx.current): TransactionEntity? {
        val diff = targetCents - potBalances(all, listOf(pot), date, fx).getValue(pot.id)
        if (diff == 0L) return null
        return TransactionEntity(
            date = date, amountCents = diff, kind = TxKind.POT_ADJUSTMENT, title = "Stand angepasst", potId = pot.id,
        )
    }

    fun potBalances(all: List<TransactionEntity>, pots: List<PotEntity>, asOf: LocalDate, fx: Fx = Fx.current): Map<Long, Long> {
        val byId = pots.associateBy { it.id }
        val result = pots.associate { it.id to 0L }.toMutableMap()
        for (tx in all) {
            if (tx.date.isAfter(asOf)) continue
            for (id in listOfNotNull(tx.potId, tx.toPotId)) {
                val pot = byId[id] ?: continue
                result[pot.id] = result.getValue(pot.id) + potDelta(tx, pot, fx)
            }
        }
        return result
    }

    /**
     * Before [pot] is deleted with its bookings: transfers with other pots become corrections of the
     * other pot, so that its balance stays as it is.
     */
    fun detachTransfers(all: List<TransactionEntity>, pot: PotEntity): List<TransactionEntity> =
        all.filter { it.kind == TxKind.POT_TRANSFER }.mapNotNull { tx ->
            when (pot.id) {
                tx.potId -> tx.copy(kind = TxKind.POT_ADJUSTMENT, potId = tx.toPotId, toPotId = null)
                tx.toPotId -> tx.copy(kind = TxKind.POT_ADJUSTMENT, toPotId = null, amountCents = -tx.amountCents)
                else -> null
            }
        }
}
