package com.moddingforge.ezplanner.domain

import com.moddingforge.ezplanner.data.db.HoldingEntity
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Currency

/** A holding with what follows from its bookings. Amounts are in the base currency. */
data class Position(
    val holding: HoldingEntity,
    val quantity: Double,
    /** Paid for what is still owned (average price); null if it was not entered. */
    val cost: Long?,
    /** Profit or loss of what was sold. */
    val realized: Long,
    /** Null without a price or exchange rate. */
    val value: Long?,
) {
    val gain: Long? get() = if (value != null && cost != null) value - cost else null
    val gainPercent: Double? get() = gain?.let { g -> cost?.takeIf { it > 0 }?.let { g * 100.0 / it } }
    val isSold: Boolean get() = quantity <= 0.0
}

/** All positions together. Positions without a price or purchase price are left out where they cannot be counted. */
data class DepotTotal(val value: Long, val cost: Long, val gain: Long, val withoutPrice: Int) {
    val gainPercent: Double? get() = if (cost > 0) gain * 100.0 / cost else null
}

/**
 * Shares, ETFs and crypto. Quantities are never stored but follow from the bookings, like all balances
 * (see [Ledger]). Gains are only shown here: they are neither income nor part of an account.
 */
object Depot {
    fun position(holding: HoldingEntity, all: List<TransactionEntity>, asOf: LocalDate, fx: Fx = Fx.current): Position {
        var quantity = holding.initialQuantity.big()
        var cost: BigDecimal? = holding.initialCostCents?.let(BigDecimal::valueOf) ?: BigDecimal.ZERO.takeIf { quantity.signum() == 0 }
        var realized = BigDecimal.ZERO
        val trades = all.filter { it.holdingId == holding.id && !it.date.isAfter(asOf) }.sortedWith(compareBy({ it.date }, { it.kind == TxKind.FROM_DEPOT }, { it.id }))
        for (tx in trades) {
            val count = (tx.quantity ?: 0.0).big()
            val amount = BigDecimal.valueOf(fx.toBase(tx))
            when (tx.kind) {
                TxKind.EXPENSE -> {
                    quantity += count
                    cost = cost?.add(amount)
                }
                TxKind.FROM_DEPOT -> if (quantity.signum() > 0) {
                    val left = (quantity - count).max(BigDecimal.ZERO)
                    cost = cost?.let { c ->
                        val rest = c.multiply(left).divide(quantity, MathContext.DECIMAL64)
                        realized += amount - (c - rest)
                        rest
                    }
                    quantity = left
                }
                else -> Unit
            }
            // Everything sold: a purchase price that was missing before no longer matters.
            if (quantity.signum() == 0 && cost == null) cost = BigDecimal.ZERO
        }
        return Position(
            holding = holding,
            quantity = quantity.toDouble(),
            cost = cost?.cents(),
            realized = realized.cents(),
            value = if (quantity.signum() == 0) 0 else value(holding, quantity, asOf, fx),
        )
    }

    private fun value(holding: HoldingEntity, quantity: BigDecimal, date: LocalDate, fx: Fx): Long? {
        val price = holding.price ?: return null
        if (!fx.canConvert(holding.currency)) return null
        val own = quantity.multiply(price.big()).movePointRight(Money.digits(holding.currency)).cents()
        return fx.toBase(own, holding.currency, date)
    }

    /** Biggest position first, sold ones last. */
    fun sorted(positions: List<Position>): List<Position> =
        positions.sortedWith(compareBy<Position> { it.isSold }.thenByDescending { it.value ?: 0L })

    fun total(positions: List<Position>): DepotTotal {
        val counted = positions.filter { it.gain != null }
        return DepotTotal(
            value = positions.sumOf { it.value ?: 0 },
            cost = counted.sumOf { it.cost ?: 0 },
            gain = counted.sumOf { it.gain ?: 0 },
            withoutPrice = positions.count { it.value == null },
        )
    }

    /** How many shares [cents] of [currency] buy at the last price; null without price or rate. */
    fun quantityFor(holding: HoldingEntity, cents: Long, currency: String, date: LocalDate, fx: Fx = Fx.current): Double? {
        val price = holding.price?.takeIf { it > 0 } ?: return null
        if (!fx.canConvert(holding.currency) || !fx.canConvert(currency)) return null
        val own = BigDecimal.valueOf(fx.convert(cents, currency, holding.currency, date), Money.digits(holding.currency))
        return own.divide(price.big(), MathContext.DECIMAL64).setScale(6, RoundingMode.HALF_UP).toDouble().takeIf { it > 0 }
    }

    /** True if [tx] would sell more than is owned at some point. */
    fun sellsTooMuch(holding: HoldingEntity, all: List<TransactionEntity>, tx: TransactionEntity): Boolean {
        var quantity = holding.initialQuantity.big()
        return (all.filter { it.id != tx.id || tx.id == 0L } + tx)
            .filter { it.holdingId == holding.id }
            .sortedWith(compareBy({ it.date }, { it.kind == TxKind.FROM_DEPOT }))
            .any {
                val count = (it.quantity ?: 0.0).big()
                quantity = if (it.kind == TxKind.FROM_DEPOT) quantity - count else quantity + count
                quantity.signum() < 0
            }
    }

    private fun Double.big(): BigDecimal = BigDecimal.valueOf(this)
    private fun BigDecimal.cents(): Long = setScale(0, RoundingMode.HALF_UP).toLong()
}

/** Quantities and prices per share: numbers with many decimals, unlike [Money]. */
object Decimals {
    /** 0.00123400 -> "0,001234" */
    fun format(value: Double): String = NumberFormat.getNumberInstance(Formats.numberLocale)
        .apply { maximumFractionDigits = 8 }.format(value)

    /** "170,36 €"; small prices keep four significant digits ("0,00000367 €"). */
    fun price(value: Double, currency: String): String {
        val digits = if (value >= 100) 2 else if (value >= 1 || value <= 0) 4 else (4 - BigDecimal.valueOf(value).let { it.precision() - it.scale() }).coerceIn(4, 12)
        return NumberFormat.getCurrencyInstance(Formats.numberLocale).apply {
            runCatching { this.currency = Currency.getInstance(currency) }
            minimumFractionDigits = 2
            maximumFractionDigits = digits
        }.format(value)
    }

    fun percent(value: Double): String = (if (value > 0) "+" else "") + NumberFormat.getNumberInstance(Formats.numberLocale)
        .apply { minimumFractionDigits = 1; maximumFractionDigits = 1 }.format(value) + " %"

    fun toInput(value: Double): String = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
        .replace('.', DecimalFormatSymbols.getInstance(Formats.numberLocale).decimalSeparator)

    /**
     * Unlike amounts of money, a single "," or "." always is the decimal separator: "1.234" shares
     * are more likely 1,234 than 1234. Null for anything that is not a positive number (or 0).
     */
    fun parse(input: String): Double? {
        val s = input.filterNot { it.isWhitespace() || it == '\u00A0' || it == '\u202F' || it == '\'' }
        val decimal = if (s.lastIndexOf(',') > s.lastIndexOf('.')) ',' else '.'
        val both = ',' in s && '.' in s
        val plain = when {
            both -> s.replace(if (decimal == ',') "." else ",", "")
            s.count { it == decimal } > 1 -> return parseGrouped(s, decimal)
            else -> s
        }.replace(decimal, '.')
        if (!plain.matches(Regex("""\d{1,15}(\.\d*)?|\.\d+"""))) return null
        return plain.toDoubleOrNull()
    }

    /** "1.234.567" */
    private fun parseGrouped(s: String, separator: Char): Double? {
        val parts = s.split(separator)
        return if (parts[0].isNotEmpty() && parts.drop(1).all { it.length == 3 }) parts.joinToString("").toDoubleOrNull() else null
    }
}
