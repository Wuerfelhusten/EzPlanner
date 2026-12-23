package com.moddingforge.ezplanner.domain

import com.moddingforge.ezplanner.data.db.AccountEntity
import com.moddingforge.ezplanner.data.db.Overdraft
import com.moddingforge.ezplanner.data.db.PotEntity
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import java.time.LocalDate

/** A pot or account a booking would take below zero. */
data class Shortfall(
    val name: String,
    val currency: String,
    /** Balance before saving. */
    val available: Long,
    /** Balance with it, below zero. */
    val after: Long,
    val overdraft: Overdraft,
)

object OverdraftCheck {
    /**
     * Pots and accounts that saving [tx] would push (further) below zero and that do not simply
     * allow it. An existing booking with the same id is replaced by [tx], so an edit that improves
     * the balance is never questioned. Debt pots have no limit, and "Kontostand setzen" states a fact.
     */
    fun of(
        tx: TransactionEntity,
        all: List<TransactionEntity>,
        pots: List<PotEntity>,
        accounts: List<AccountEntity>,
        today: LocalDate = LocalDate.now(),
        fx: Fx = Fx.current,
    ): List<Shortfall> {
        if (tx.kind == TxKind.ADJUSTMENT) return emptyList()
        val old = all.firstOrNull { tx.id != 0L && it.id == tx.id }
        val rest = all.filter { it !== old }
        // A planned booking is measured against what is there on its day.
        val asOf = maxOf(today, tx.date)

        fun check(name: String, currency: String, overdraft: Overdraft, balance: (List<TransactionEntity>) -> Long): Shortfall? {
            val after = balance(rest + tx)
            val now = balance(all)
            return if (after < 0 && after < now) Shortfall(name, currency, now, after, overdraft) else null
        }

        val potIds = setOfNotNull(tx.potId, tx.toPotId, old?.potId, old?.toPotId)
        val accountIds = setOfNotNull(tx.accountId, tx.toAccountId, old?.accountId, old?.toAccountId)
        return pots.filter { it.id in potIds && it.kind == PotKind.SAVINGS && it.overdraft != Overdraft.ALLOW }.mapNotNull { p ->
            check(p.name, fx.base, p.overdraft) { Ledger.potBalances(it, listOf(p), asOf, fx).getValue(p.id) }
        } + accounts.filter { it.id in accountIds && it.overdraft != Overdraft.ALLOW }.mapNotNull { a ->
            check(a.name, a.currency, a.overdraft) { Ledger.accountBalanceFor(it, a.id, asOf, fx) }
        }
    }
}
