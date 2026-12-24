package com.moddingforge.ezplanner.data.rates

import com.moddingforge.ezplanner.data.db.PriceSource
import com.moddingforge.ezplanner.domain.Fx
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A coin or security found by the search. */
data class PriceMatch(
    val source: PriceSource,
    /** Id at the service: "bitcoin", "VWCE.XETRA". */
    val symbol: String,
    val name: String,
    /** Short form for display: "BTC", "VWCE.XETRA". */
    val ticker: String,
    val currency: String,
    /** Quoted price times this = price in [currency] (London quotes in pence). */
    val factor: Double = 1.0,
)

data class Quote(val price: Double, val date: LocalDate)

private fun JsonObject.text(key: String): String? = (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull

/** Crypto prices. Free and without a key, but only for a few requests per minute; must be credited. */
object CoinGecko {
    private const val API = "https://api.coingecko.com/api/v3"

    /** Main currencies of the app that CoinGecko does not quote in. */
    private val unsupported = setOf("RON", "ISK")

    fun currencyFor(base: String): String = if (base in unsupported) "EUR" else base

    fun search(query: String, base: String): List<PriceMatch> =
        parseSearch(Http.get("$API/search?query=${Http.encode(query)}"), currencyFor(base))

    fun parseSearch(json: String, currency: String): List<PriceMatch> =
        Json.parseToJsonElement(json).jsonObject["coins"]!!.jsonArray.mapNotNull { e ->
            val o = e.jsonObject
            val id = o.text("id") ?: return@mapNotNull null
            PriceMatch(PriceSource.COINGECKO, id, o.text("name") ?: id, o.text("symbol").orEmpty().uppercase(), currency)
        }.take(8)

    /** Prices of several coins with one request; ids without a price are missing in the result. */
    fun quotes(ids: Collection<String>, currency: String): Map<String, Quote> = parseQuotes(
        Http.get(
            "$API/simple/price?ids=${ids.joinToString(",") { Http.encode(it) }}&vs_currencies=${currency.lowercase()}" +
                "&include_last_updated_at=true&precision=full",
        ),
        currency,
    )

    fun parseQuotes(json: String, currency: String, zone: ZoneId = ZoneId.systemDefault()): Map<String, Quote> =
        Json.parseToJsonElement(json).jsonObject.mapNotNull { (id, e) ->
            val price = e.jsonObject[currency.lowercase()]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            val at = e.jsonObject["last_updated_at"]?.jsonPrimitive?.longOrNull
            id to Quote(price, at?.let { Instant.ofEpochSecond(it).atZone(zone).toLocalDate() } ?: LocalDate.now(zone))
        }.toMap()
}

/** Closing prices of shares and ETFs with the user's own key (free: 20 requests a day). */
object Eodhd {
    private const val API = "https://eodhd.com/api"

    /** "VWCE.XETRA": can be used without searching for it. */
    private val symbolPattern = Regex("""[A-Za-z0-9-]+\.[A-Za-z]{1,6}""")

    /** Currency by exchange, for a symbol typed in directly. */
    private val exchangeCurrency = listOf("XETRA", "F", "STU", "MU", "BE", "DU", "HM", "HA", "PA", "AS", "BR", "MI", "MC", "VI", "LS", "IR", "HE")
        .associateWith { "EUR" } + mapOf("US" to "USD", "SW" to "CHF", "TO" to "CAD", "AU" to "AUD", "ST" to "SEK", "OL" to "NOK", "CO" to "DKK", "WAR" to "PLN")

    /** Throws [HttpException] if the key is not accepted. Does not use up a request. */
    fun check(key: String) {
        Http.get("$API/user?api_token=${Http.encode(key)}&fmt=json")
    }

    fun search(query: String, key: String): List<PriceMatch> {
        if (symbolPattern.matches(query)) {
            val symbol = query.uppercase()
            quote(symbol, key) ?: return emptyList()
            return listOf(PriceMatch(PriceSource.EODHD, symbol, symbol, symbol, exchangeCurrency[symbol.substringAfterLast('.')] ?: "EUR"))
        }
        return parseSearch(Http.get("$API/search/${Http.encode(query)}?api_token=${Http.encode(key)}&fmt=json&limit=15"))
    }

    fun parseSearch(json: String): List<PriceMatch> = Json.parseToJsonElement(json).jsonArray.mapNotNull { e: JsonElement ->
        val o = e.jsonObject
        val symbol = "${o.text("Code") ?: return@mapNotNull null}.${o.text("Exchange") ?: return@mapNotNull null}"
        val (currency, factor) = when (val c = o.text("Currency").orEmpty()) {
            "GBX", "GBp" -> "GBP" to 0.01
            "ILA" -> "ILS" to 0.01
            "ZAC" -> "ZAR" to 0.01
            else -> c to 1.0
        }
        // Without an exchange rate for it, its value could not be shown.
        if (currency !in Fx.currencies) return@mapNotNull null
        PriceMatch(PriceSource.EODHD, symbol, o.text("Name") ?: symbol, symbol, currency, factor)
    }

    /** Last closing price; null if there was none in the last days. */
    fun quote(symbol: String, key: String, today: LocalDate = LocalDate.now()): Quote? =
        parseQuote(Http.get("$API/eod/${Http.encode(symbol)}?api_token=${Http.encode(key)}&fmt=json&order=d&from=${today.minusDays(14)}"))

    fun parseQuote(json: String): Quote? = Json.parseToJsonElement(json).jsonArray.mapNotNull { e ->
        val o = e.jsonObject
        val close = (o["close"] as? kotlinx.serialization.json.JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
        val date = o.text("date") ?: return@mapNotNull null
        Quote(close, LocalDate.parse(date))
    }.maxByOrNull { it.date }
}
