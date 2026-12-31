package com.luisgbm.finance.domain

import com.luisgbm.finance.data.remote.FrankfurterRates
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CurrenciesTest {
    private val rates = CurrencyRates("BRL", mapOf("BRL" to 5.0, "EUR" to 0.8))

    @Test
    fun `converts through the dollar`() {
        assertEquals(500L, rates.convert(100, "USD", "BRL"))
        assertEquals(16L, rates.convert(100, "BRL", "EUR"))
        assertEquals(-20L, rates.convert(-100, "BRL", "USD"))
        assertNull(rates.convert(100, "BRL", "JPY"))
        assertEquals("needs no rate", 100L, rates.convert(100, "JPY", "JPY"))
        assertEquals("needs no rate", 0L, rates.convert(0, "JPY", "USD"))
    }

    @Test
    fun `totals stay in a shared currency, and otherwise use the main one`() {
        assertEquals(Money(300, "JPY"), rates.total(listOf(Money(100, "JPY"), Money(200, "JPY"))))
        assertEquals(Money(1_100, "BRL"), rates.total(listOf(Money(100, "USD"), Money(600, "BRL"))))
        assertEquals(Money(0, "BRL"), rates.total(emptyList()))
        assertNull("a missing rate must not look like a total", rates.total(listOf(Money(1, "USD"), Money(1, "JPY"))))
    }

    @Test
    fun `amounts are exchanged to what exists in the currency`() {
        assertEquals("the example in the screenshot", 175L, exchange(1_000, 0.17468775, "USD"))
        assertEquals("yen have no cents", 154_300L, exchange(1_000, 154.321, "JPY"))
        assertNull("too large", parseMoney(centsToInput(exchange(999_999_999_999, 1e12, "USD"))))
    }

    @Test
    fun `rates are positive numbers with either separator`() {
        assertEquals(0.17468775, parseRate(" 0,17468775 ")!!, 0.0)
        listOf("", "0", "0.000", "-1", "1e5", "abc", "9".repeat(20)).forEach { assertNull("'$it'", parseRate(it)) }
        assertEquals("0.17468775", rateToInput(0.17468775))
        assertEquals("0.3333333333", rateToInput(1 / 3.0))
        assertEquals("150", rateToInput(150.0))
        assertEquals("0.000038501", rateToInput(0.000038501))
    }

    @Test
    fun `reads the service's answer`() {
        val body = """[{"date":"2026-12-31","base":"USD","quote":"ARS","rate":1628.62},{"date":"2026-12-31","base":"USD","quote":"BRL","rate":5}]"""
        assertEquals(mapOf("ARS" to 1628.62, "BRL" to 5.0), FrankfurterRates.parse(body))
        listOf("", "<html>", "{}", """{"status":422}""", "[1]", """[{"quote":"BRL"}]""", """[{"quote":"BRL","rate":"x"}]""").forEach {
            assertTrue("'$it'", runCatching { FrankfurterRates.parse(it) }.exceptionOrNull() is IOException)
        }
    }

    @Test
    fun `the currencies in the screenshots are supported`() {
        assertTrue(SUPPORTED_CURRENCIES.containsAll(listOf("BRL", "ARS", "CAD", "EUR", "GBP", "RUB", "USD")))
        assertEquals("BRL (Brazilian Real)", currencyLabel("BRL"))
        assertTrue(SUPPORTED_CURRENCIES.size > 140)
    }
}
