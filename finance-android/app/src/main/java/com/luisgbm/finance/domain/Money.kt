package com.luisgbm.finance.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

private val MAX_AMOUNT = BigDecimal("9999999999.99")

fun formatMoney(cents: Long, currency: String): String {
    val info = currencyOf(currency)
    val number = NumberFormat.getNumberInstance(Locale.US).apply {
        // Currencies without cents show them only if there are some after all.
        val digits = if (info?.defaultFractionDigits == 0 && cents % 100 == 0L) 0 else 2
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }
    return (if (cents < 0) "-" else "") + symbol(currency) + number.format(BigDecimal.valueOf(cents, 2).abs())
}

fun formatMoney(money: Money): String = formatMoney(money.cents, money.currency)

/** For example `$`, `R$` or, without a symbol of its own, `ARS` and a space. */
private fun symbol(currency: String): String {
    val symbol = currencyOf(currency)?.getSymbol(Locale.US) ?: currency
    return if (symbol.last().isLetter()) "$symbol\u00A0" else symbol
}

/** Short label for chart axes, e.g. `$1.5K`. */
fun formatMoneyCompact(cents: Long, currency: String): String {
    val units = cents / 100.0
    val (scaled, suffix) = when {
        abs(units) >= 1e9 -> units / 1e9 to "B"
        abs(units) >= 1e6 -> units / 1e6 to "M"
        abs(units) >= 1e3 -> units / 1e3 to "K"
        else -> units to ""
    }
    val number = String.format(Locale.US, "%.1f", abs(scaled)).removeSuffix(".0")
    return (if (cents < 0) "-" else "") + symbol(currency) + number + suffix
}

/** The plain decimal text shown in an amount field. */
fun centsToInput(cents: Long): String = BigDecimal.valueOf(cents, 2).toPlainString()

/**
 * Parses user input into cents, accepting either `.` or `,` as the decimal separator. Returns null
 * for anything that is not a plain number or is too large to be a real amount.
 */
fun parseMoney(input: String): Long? {
    val text = input.trim().replace(',', '.')
    if (!text.matches(Regex("""\d+\.?\d*|\.\d+"""))) return null
    val amount = text.toBigDecimal().setScale(2, RoundingMode.HALF_UP)
    if (amount > MAX_AMOUNT) return null
    return amount.movePointRight(2).toLong()
}

/** Like [parseMoney], but also accepts a negative amount. */
fun parseSignedMoney(input: String): Long? {
    val text = input.trim()
    return if (text.startsWith('-')) parseMoney(text.drop(1))?.let { -it } else parseMoney(text)
}
