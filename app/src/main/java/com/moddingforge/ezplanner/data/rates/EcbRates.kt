package com.moddingforge.ezplanner.data.rates

import com.moddingforge.ezplanner.data.db.ExchangeRateEntity

import java.time.LocalDate

/**
 * Euro reference rates of the European Central Bank (published on working days around 16:00 CET).
 * Free, no key, no personal data is sent.
 */
object EcbRates {
    private const val DAILY = "https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml"
    private const val LAST_90_DAYS = "https://www.ecb.europa.eu/stats/eurofxref/eurofxref-hist-90d.xml"

    /** Today's rates, or the last 90 days when [history] is set (first use, to cover older bookings). */
    fun fetch(history: Boolean): List<ExchangeRateEntity> = parse(Http.get(if (history) LAST_90_DAYS else DAILY))

    private val token = Regex("""time=['"](\d{4}-\d{2}-\d{2})['"]|currency=['"]([A-Z]{3})['"]\s+rate=['"]([0-9.]+)['"]""")

    /** Reads `<Cube time='2026-11-30'><Cube currency='USD' rate='1.0512'/>…</Cube>` blocks. */
    fun parse(xml: String): List<ExchangeRateEntity> {
        val result = mutableListOf<ExchangeRateEntity>()
        var date: LocalDate? = null
        for (m in token.findAll(xml)) {
            val time = m.groupValues[1]
            if (time.isNotEmpty()) {
                date = LocalDate.parse(time)
                continue
            }
            val d = date ?: continue
            val rate = m.groupValues[3].toDoubleOrNull() ?: continue
            if (rate > 0) result += ExchangeRateEntity(d, m.groupValues[2], rate)
        }
        return result
    }
}
