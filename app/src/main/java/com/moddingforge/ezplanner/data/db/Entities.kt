package com.moddingforge.ezplanner.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate

/**
 * Kind of a booking. Amounts are stored positive; the kind decides the sign
 * (see [com.moddingforge.ezplanner.domain.Ledger]). Only [ADJUSTMENT] and
 * [POT_ADJUSTMENT] carry a signed amount.
 */
enum class TxKind {
    /** Money comes in (salary, refunds, ...). */
    INCOME,
    /** Money goes out; classified by an expense type. */
    EXPENSE,
    /** Account -> pot (saving, lending money, repaying a debt I owe). */
    TO_POT,
    /** Pot -> account (withdrawing savings, getting repaid, borrowing). */
    FROM_POT,
    /** Manual correction of the account balance ("Kontostand setzen"). Signed. */
    ADJUSTMENT,
    /** Pot-only change without touching the account (interest, correction). Signed. */
    POT_ADJUSTMENT,
    /** Between two own accounts (accountId -> toAccountId). Neither income nor expense. */
    TRANSFER,
    /** Between two savings pots (potId -> toPotId). The accounts are not touched. */
    POT_TRANSFER,
    /** Depot -> account: shares, ETF or crypto sold. Money that was saved before, so not income. */
    FROM_DEPOT;

    /** Only changes pots; the amount is in the base currency, whatever the account. */
    val potsOnly: Boolean get() = this == POT_ADJUSTMENT || this == POT_TRANSFER
}

/** What happens when a booking by hand would take a savings pot or an account below zero. */
enum class Overdraft { ALLOW, ASK, BLOCK }

enum class IncomeType { REGULAR, OTHER }

enum class PotKind { SAVINGS, DEBT }

/** Direction of a debt pot. */
enum class DebtDirection {
    /** Somebody owes me money (I lent it). */
    OWES_ME,
    /** I owe somebody money (I borrowed it). */
    I_OWE,
}

enum class Interval(val months: Long) {
    MONTHLY(1),
    QUARTERLY(3),
    HALF_YEARLY(6),
    YEARLY(12),
}

enum class HoldingKind { STOCK, ETF, CRYPTO, OTHER }

/** Where the price of a holding comes from. */
enum class PriceSource { MANUAL, COINGECKO, EODHD }

/** A share, ETF or coin in the depot. What was bought and sold is on the bookings ([TransactionEntity.holdingId]). */
@Entity(tableName = "holdings")
data class HoldingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: HoldingKind,
    val source: PriceSource = PriceSource.MANUAL,
    /** Id at [source], e.g. "bitcoin" or "VWCE.XETRA". */
    val symbol: String? = null,
    /** Short form for display, e.g. "BTC". */
    val ticker: String = "",
    /** Currency of [price]. */
    val currency: String = "EUR",
    /** Last known price of one share. */
    val price: Double? = null,
    /** Quoted price times this = [price] (London quotes in pence). */
    val priceFactor: Double = 1.0,
    /** Day [price] is from. */
    val priceDate: LocalDate? = null,
    /** When it was loaded (epoch millis); null if entered by hand. */
    val priceAt: Long? = null,
    /** Already owned before the first booking. */
    val initialQuantity: Double = 0.0,
    /** Paid for [initialQuantity], in the base currency; null = unknown. */
    val initialCostCents: Long? = null,
)

/** A bank account (Girokonto, Tagesgeld, Urlaubskonto ...). There is always the main account. */
@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sortOrder: Int = 0,
    /** Hidden from selection; its bookings stay. */
    val archived: Boolean = false,
    /** ISO 4217 code. All amounts booked on this account are in this currency. */
    @ColumnInfo(defaultValue = "EUR") val currency: String = "EUR",
    @ColumnInfo(defaultValue = "ALLOW") val overdraft: Overdraft = Overdraft.ALLOW,
)

/** ECB reference rate: [perEur] units of [currency] for 1 EUR on [date]. */
@Entity(tableName = "exchange_rates", primaryKeys = ["date", "currency"])
data class ExchangeRateEntity(
    val date: LocalDate,
    val currency: String,
    val perEur: Double,
)

@Entity(tableName = "expense_types")
data class ExpenseTypeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Expenses of this type are deducted from the monthly budget. */
    val countsTowardBudget: Boolean,
    val sortOrder: Int = 0,
    /** Built-in types can be renamed but not deleted. */
    val builtin: Boolean = false,
    /** Money of this type is saved/invested (e.g. ETF): counts as saving, not as expense. */
    @ColumnInfo(defaultValue = "0") val countsAsSaving: Boolean = false,
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** ARGB color used in charts and chips. */
    val color: Long,
    val sortOrder: Int = 0,
)

@Entity(tableName = "pots")
data class PotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: PotKind,
    /** Debt pots: the other person. */
    val person: String? = null,
    /** Debt pots: who owes whom. */
    val direction: DebtDirection? = null,
    /** Savings pots: optional goal. */
    val targetCents: Long? = null,
    val note: String = "",
    val archived: Boolean = false,
    @ColumnInfo(defaultValue = "0") val sortOrder: Int = 0,
    /** Savings pots: archive automatically once the goal is reached (off = the pot just stays). */
    @ColumnInfo(defaultValue = "0") val archiveOnGoal: Boolean = false,
    /** Pot managed by the app itself, e.g. [DefaultData.SYSTEM_BUDGET_DEBT]. */
    val system: String? = null,
    /** Savings pots only. */
    @ColumnInfo(defaultValue = "ALLOW") val overdraft: Overdraft = Overdraft.ALLOW,
)

@Entity(
    tableName = "standing_orders",
    foreignKeys = [
        ForeignKey(ExpenseTypeEntity::class, ["id"], ["expenseTypeId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(CategoryEntity::class, ["id"], ["categoryId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(PotEntity::class, ["id"], ["potId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("expenseTypeId"), Index("categoryId"), Index("potId")],
)
data class StandingOrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val amountCents: Long,
    /** INCOME, EXPENSE, TO_POT, FROM_POT or TRANSFER. */
    val kind: TxKind,
    val interval: Interval,
    /** First due date. Further dates are computed from it (31st stays 31st where possible). */
    val startDate: LocalDate,
    val endDate: LocalDate? = null,
    /** Index of the next occurrence that has not been booked yet. */
    val nextIndex: Int = 0,
    val expenseTypeId: Long? = null,
    val categoryId: Long? = null,
    val incomeType: IncomeType? = null,
    val potId: Long? = null,
    val active: Boolean = true,
    val note: String = "",
    @ColumnInfo(defaultValue = "1") val accountId: Long = DefaultData.MAIN_ACCOUNT,
    /** TRANSFER only: target account. */
    val toAccountId: Long? = null,
)

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(ExpenseTypeEntity::class, ["id"], ["expenseTypeId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(CategoryEntity::class, ["id"], ["categoryId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(PotEntity::class, ["id"], ["potId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(StandingOrderEntity::class, ["id"], ["standingOrderId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [
        Index("date"),
        Index("expenseTypeId"),
        Index("categoryId"),
        Index("potId"),
        // One booking per standing order and due date, so the scheduler can never book twice.
        Index(value = ["standingOrderId", "dueDate"], unique = true),
    ],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Booking date (day only, no time). */
    val date: LocalDate,
    val amountCents: Long,
    val kind: TxKind,
    val title: String,
    val note: String = "",
    val expenseTypeId: Long? = null,
    val categoryId: Long? = null,
    val incomeType: IncomeType? = null,
    val potId: Long? = null,
    val standingOrderId: Long? = null,
    /** Due date of the standing order occurrence this booking came from. */
    val dueDate: LocalDate? = null,
    /** Account the money moves on (TRANSFER: the source account). */
    @ColumnInfo(defaultValue = "1") val accountId: Long = DefaultData.MAIN_ACCOUNT,
    /** TRANSFER only: target account. */
    val toAccountId: Long? = null,
    /** Set on bookings the app maintains itself (e.g. "budget-debt:2026-11"); rewritten on every sync. */
    val autoKey: String? = null,
    /**
     * TRANSFER between accounts of different currencies: amount credited to the target account
     * (its currency). Null = converted at the booking day's rate.
     */
    val toAmountCents: Long? = null,
    /**
     * Money carried from one month into the next. FROM_POT: taken out for the next month, counts there.
     * EXPENSE, TO_POT: paid from what was carried over, not from this month's money.
     */
    @ColumnInfo(defaultValue = "0") val carryOver: Boolean = false,
    /** POT_TRANSFER only: target pot. */
    val toPotId: Long? = null,
    /** EXPENSE (bought) and FROM_DEPOT (sold): the holding ... */
    val holdingId: Long? = null,
    /** ... and how many shares of it. */
    val quantity: Double? = null,
)
