package com.moddingforge.ezplanner.domain

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/**
 * How numbers, dates and the main currency are shown. Set from the settings and the app
 * language (see MainActivity); snapshot state, so the UI updates when it changes.
 */
object Formats {
    /** Locale for number formatting ("1.234,56" / "1,234.56" / "1 234,56"). */
    var numberLocale: Locale by mutableStateOf(Locale.GERMANY)

    /** Locale for month and weekday names. */
    var dateLocale: Locale by mutableStateOf(Locale.GERMANY)

    /** Pattern for dates like "31.12.2026". */
    var datePattern: String by mutableStateOf("dd.MM.yyyy")

    /** ISO code of the main currency: budget, pots, analytics and totals. */
    var baseCurrency: String by mutableStateOf("EUR")
}

/** Money is always handled as Long minor units (cents) of a currency. */
object Money {

    /** Minor-unit digits of a currency: 2 for EUR, 0 for JPY. */
    fun digits(currency: String): Int =
        runCatching { Currency.getInstance(currency).defaultFractionDigits }.getOrDefault(2).coerceAtLeast(0)

    /** 123456 -> "1.234,56 €" (German) / "€1,234.56" (English); -500 -> "-5,00 €". */
    fun format(cents: Long, currency: String = Formats.baseCurrency): String {
        val d = digits(currency)
        val nf = NumberFormat.getCurrencyInstance(Formats.numberLocale).apply {
            runCatching { this.currency = Currency.getInstance(currency) }
            minimumFractionDigits = d
            maximumFractionDigits = d
        }
        return nf.format(BigDecimal.valueOf(cents, d))
    }

    /** Like [format] but with an explicit "+" for positive amounts. */
    fun formatSigned(cents: Long, currency: String = Formats.baseCurrency): String =
        (if (cents > 0) "+" else "") + format(cents, currency)

    /** Symbol for an input field suffix: "€", "$", "CHF". */
    fun symbol(currency: String = Formats.baseCurrency): String =
        runCatching { Currency.getInstance(currency).getSymbol(Formats.numberLocale) }.getOrDefault(currency)

    /** Value for an input field: 123456 -> "1234,56" (decimal separator of the number locale), 0 -> "". */
    fun toInput(cents: Long, currency: String = Formats.baseCurrency): String {
        if (cents == 0L) return ""
        val plain = BigDecimal.valueOf(cents, digits(currency)).toPlainString()
        return plain.replace('.', decimalSeparator())
    }

    private fun decimalSeparator(): Char = DecimalFormatSymbols.getInstance(Formats.numberLocale).decimalSeparator

    /**
     * Parses user input such as "12", "12,5", "1.234,56", "1,234.56", "1 234,56" or "-20" into
     * minor units. If both "," and "." appear, the last one is the decimal separator. A single
     * kind of separator followed by exactly three digits (once or repeated) is a thousands
     * separator, unless it is the decimal separator of the number locale and appears only once.
     * Returns null for anything that is not a valid amount.
     */
    fun parse(input: String, currency: String = Formats.baseCurrency): Long? {
        val d = digits(currency)
        var s = input.trim().filterNot { it.isWhitespace() || it == ' ' || it == ' ' || it == '\'' }
        s = s.filter { it.isDigit() || it == ',' || it == '.' || it == '-' || it == '+' }
        if (s.isEmpty()) return null
        val negative = s.startsWith("-")
        if (negative || s.startsWith("+")) s = s.substring(1)
        if (s.isEmpty() || s.any { it == '-' || it == '+' }) return null

        val commas = s.count { it == ',' }
        val dots = s.count { it == '.' }
        val normalized = when {
            commas > 0 && dots > 0 -> {
                val decimal = if (s.lastIndexOf(',') > s.lastIndexOf('.')) ',' else '.'
                val group = if (decimal == ',') '.' else ','
                if (s.count { it == decimal } > 1) return null
                s.replace(group.toString(), "").replace(decimal, '.')
            }
            commas + dots == 0 -> s
            else -> {
                val sep = if (commas > 0) ',' else '.'
                val parts = s.split(sep)
                val looksGrouped = parts.size > 1 && parts.drop(1).all { it.length == 3 } && parts[0].isNotEmpty()
                val isDecimal = when {
                    // Several separators of one kind: only valid as thousands groups ("1.234.567").
                    parts.size > 2 -> if (looksGrouped) false else return null
                    !looksGrouped -> true
                    // "1,234" in German: decimal separator with three digits - ambiguous, rejected.
                    sep == decimalSeparator() -> if (d >= 3) true else return null
                    // "1.234" in German / "1,234" in English: thousands.
                    else -> false
                }
                if (isDecimal) s.replace(sep, '.') else s.replace(sep.toString(), "")
            }
        }
        if (!normalized.matches(Regex("""\d+(\.\d{0,$d})?""")) || normalized.isEmpty()) return null
        val value = BigDecimal(normalized).movePointRight(d).longValueExact()
        return if (negative) -value else value
    }
}
