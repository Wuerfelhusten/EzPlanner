package com.moddingforge.ezplanner.domain

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.util.TreeMap

/** Daily reference rates: units of a currency per 1 EUR (as published by the ECB). */
class RateTable(rates: Map<String, Map<LocalDate, Double>>) {
    private val byCurrency: Map<String, TreeMap<LocalDate, Double>> = rates.mapValues { TreeMap(it.value) }

    /** Rate on [date]; the last published one before it (weekends, holidays) or, failing that, the first after it. */
    fun perEur(currency: String, date: LocalDate): Double? {
        if (currency == EUR) return 1.0
        val m = byCurrency[currency] ?: return null
        return (m.floorEntry(date) ?: m.ceilingEntry(date))?.value
    }

    fun has(currency: String) = currency == EUR || byCurrency[currency]?.isNotEmpty() == true

    /** Newest day with rates, null if there are none. */
    val latest: LocalDate? = byCurrency.values.mapNotNull { it.lastEntry()?.key }.maxOrNull()

    val isEmpty: Boolean get() = byCurrency.isEmpty()

    companion object {
        const val EUR = "EUR"
        val EMPTY = RateTable(emptyMap())
    }
}

/**
 * Currency conversion. Every account has its own currency; budget, pots, analytics and totals
 * are in the [base] currency. A booking is converted at the rate of its booking day, totals of
 * account balances at the rate of the day they are shown for.
 */
class Fx(
    val base: String,
    private val accountCurrency: Map<Long, String>,
    private val rates: RateTable,
) {
    fun currencyOf(accountId: Long?): String = accountId?.let(accountCurrency::get) ?: base

    /** All accounts use the base currency: no conversion anywhere. */
    val single: Boolean = accountCurrency.values.all { it == base }

    /** Currencies of the accounts that have no rate yet. */
    val missingRates: Set<String> = accountCurrency.values.filter { it != base && (!rates.has(it) || !rates.has(base)) }.toSet()

    /** Amounts in [currency] can be shown in the base currency. */
    fun canConvert(currency: String): Boolean = currency == base || (rates.has(currency) && rates.has(base))

    /** [cents] (minor units of [from]) in minor units of [to]. Without a rate the amount is taken as it is. */
    fun convert(cents: Long, from: String, to: String, date: LocalDate): Long {
        if (from == to || cents == 0L) return cents
        val rFrom = rates.perEur(from, date) ?: return cents
        val rTo = rates.perEur(to, date) ?: return cents
        val value = BigDecimal.valueOf(cents, Money.digits(from))
            .divide(BigDecimal.valueOf(rFrom), MathContext.DECIMAL64)
            .multiply(BigDecimal.valueOf(rTo))
        return value.setScale(Money.digits(to), RoundingMode.HALF_UP).unscaledValue().toLong()
    }

    /** Amount of a booking in the base currency, at the rate of its booking day. Pot corrections are already in it. */
    fun toBase(tx: TransactionEntity): Long =
        if (single || tx.kind.potsOnly) tx.amountCents
        else convert(tx.amountCents, currencyOf(tx.accountId), base, tx.date)

    /** TRANSFER: amount credited to the target account, in its currency. */
    fun received(tx: TransactionEntity): Long =
        tx.toAmountCents ?: convert(tx.amountCents, currencyOf(tx.accountId), currencyOf(tx.toAccountId), tx.date)

    fun toBase(cents: Long, currency: String, date: LocalDate): Long = convert(cents, currency, base, date)

    companion object {
        val IDENTITY = Fx(RateTable.EUR, emptyMap(), RateTable.EMPTY)

        /** The conversion the UI works with; kept up to date from the database (see MainActivity). */
        var current: Fx by mutableStateOf(IDENTITY)

        /** Currencies the app offers: those the ECB publishes reference rates for, plus EUR. */
        val currencies = listOf(
            "EUR", "USD", "GBP", "CHF", "JPY", "PLN", "CZK", "DKK", "SEK", "NOK", "HUF", "RON", "TRY",
            "AUD", "CAD", "NZD", "CNY", "HKD", "SGD", "KRW", "INR", "IDR", "MYR", "PHP", "THB", "BRL",
            "MXN", "ZAR", "ILS", "ISK",
        )
    }
}
