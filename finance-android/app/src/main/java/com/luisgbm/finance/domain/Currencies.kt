package com.luisgbm.finance.domain

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDateTime
import java.util.Currency
import java.util.Locale

/** What amounts are in unless something else is said, as they were before accounts had a currency. */
const val DEFAULT_CURRENCY = "USD"

/** A currency the user has added in Settings. */
data class UserCurrency(
    val code: String,
    /** The one totals across several currencies are shown in. Exactly one currency is the main one. */
    val isMain: Boolean,
    /** How many units one US dollar buys; null until known. */
    val perUsd: Double?,
    /** When [perUsd] was last looked up. */
    val ratesAt: LocalDateTime?,
)

/** An amount in a currency. */
data class Money(val cents: Long, val currency: String)

/** The currency amounts are converted [from] and [to]. */
data class CurrencyPair(val from: String, val to: String)

/** The latest known exchange rates, for totals; what was recorded keeps the rate it was recorded with. */
data class CurrencyRates(val main: String = DEFAULT_CURRENCY, private val perUsd: Map<String, Double> = emptyMap()) {
    /** Null if a rate it needs is not known. */
    fun convert(cents: Long, from: String, to: String): Long? {
        if (from == to || cents == 0L) return cents
        val fromRate = rate(from) ?: return null
        val toRate = rate(to) ?: return null
        return BigDecimal(cents).multiply(BigDecimal(toRate)).divide(BigDecimal(fromRate), 0, RoundingMode.HALF_UP).toLong()
    }

    /** Adds amounts up in their own currency if they share one, or else in [target]. Null if a rate is missing. */
    fun total(amounts: List<Money>, target: String = common(amounts.map { it.currency })): Money? {
        val converted = amounts.map { convert(it.cents, it.currency, target) ?: return null }
        return Money(converted.sum(), target)
    }

    /** The currency they all are, or else the main one. */
    fun common(currencies: List<String>): String = currencies.distinct().singleOrNull() ?: main

    private fun rate(code: String): Double? = if (code == "USD") 1.0 else perUsd[code]?.takeIf { it > 0 }

    companion object {
        fun of(currencies: List<UserCurrency>) = CurrencyRates(
            main = currencies.find { it.isMain }?.code ?: DEFAULT_CURRENCY,
            perUsd = currencies.mapNotNull { currency -> currency.perUsd?.let { currency.code to it } }.toMap(),
        )
    }
}

/** Everything the exchange rate service (Frankfurter) has current rates for, as far as this device knows them. */
val SUPPORTED_CURRENCIES: List<String> by lazy {
    CODES.split(' ').filter { code -> code.isNotEmpty() && isKnownCurrency(code) }
}

private const val CODES =
    "AED AFN ALL AMD ANG AOA ARS AUD AWG AZN BAM BBD BDT BHD BIF BMD BND BOB BRL BSD " +
    "BTN BWP BYN BZD CAD CDF CHF CLP CMD CNH CNY COP CRC CUP CVE CZK DJF DKK DOP DZD " +
    "EGP ERN ETB EUR FJD FKP GBP GEL GHS GIP GMD GNF GTQ GYD HKD HNL HTG HUF IDR ILS " +
    "INR IQD IRR ISK JMD JOD JPY KES KGS KHR KMF KPW KRW KWD KYD KZT LAK LBP LKR LRD " +
    "LSL LYD MAD MDL MGA MKD MMK MNT MOP MRU MUR MVR MWK MXN MYR MZN NAD NGN NIO NOK " +
    "NPR NZD OMR PAB PEN PGK PHP PKR PLN PYG QAR RON RSD RUB RWF SAR SBD SCR SDG SEK " +
    "SGD SHP SLE SOS SRD SSP STN SVC SYP SZL THB TJS TMT TND TOP TRY TTD TWD TZS UAH " +
    "UGX USD UYU UZS VES VND VUV WST XAF XCD XCG XOF XPF YER ZAR ZMW ZWG " +
    ""

fun isKnownCurrency(code: String): Boolean = currencyOf(code) != null

internal fun currencyOf(code: String): Currency? = try {
    Currency.getInstance(code)
} catch (_: IllegalArgumentException) {
    null
}

/** For example `BRL (Brazilian Real)`. */
fun currencyLabel(code: String): String = "$code (${currencyOf(code)?.getDisplayName(Locale.US) ?: code})"

/** Cents never have a fraction, but some currencies have no cents: their amounts are whole units. */
private fun decimals(code: String): Int = currencyOf(code)?.defaultFractionDigits?.coerceIn(0, 2) ?: 2

private val MAX_RATE = BigDecimal("1000000000000")
private val RATE_PRECISION = MathContext(10, RoundingMode.HALF_UP)

/** Accepts `.` or `,` as the decimal separator. Null unless it is a positive number of a sensible size. */
fun parseRate(input: String): Double? {
    val text = input.trim().replace(',', '.')
    if (!text.matches(Regex("""\d+\.?\d*|\.\d+"""))) return null
    val rate = text.toBigDecimal()
    if (rate.signum() == 0 || rate > MAX_RATE) return null
    return rate.toDouble().takeIf { it > 0 }
}

/** The plain decimal text of a rate, to at most 10 significant digits. */
fun rateToInput(rate: Double): String =
    BigDecimal(rate).round(RATE_PRECISION).stripTrailingZeros().toPlainString()

/** What [cents] are worth in [currency] at [rate], rounded to what exists in that currency. */
fun exchange(cents: Long, rate: Double, currency: String): Long =
    BigDecimal.valueOf(cents, 2).multiply(BigDecimal(rateToInput(rate)))
        .setScale(decimals(currency), RoundingMode.HALF_UP)
        .movePointRight(2)
        // Far more than any amount may be, so that it is refused instead of overflowing.
        .min(BigDecimal(Long.MAX_VALUE / 2)).toLong()
