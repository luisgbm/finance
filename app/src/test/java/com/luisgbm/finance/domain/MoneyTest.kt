package com.luisgbm.finance.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {
    @Test
    fun `formats cents as currency`() {
        assertEquals("$1,234.56", formatMoney(123_456, "USD"))
        assertEquals("-$0.05", formatMoney(-5, "USD"))
        assertEquals("$0.00", formatMoney(0, "USD"))
    }

    @Test
    fun `formats each currency with its symbol`() {
        assertEquals("R$1,234.56", formatMoney(123_456, "BRL"))
        assertEquals("-€0.05", formatMoney(-5, "EUR"))
        assertEquals("no symbol", "ARS\u00A010.00", formatMoney(1_000, "ARS"))
        assertEquals("no cents", "¥1,500", formatMoney(150_000, "JPY"))
        assertEquals("-R$1.5K", formatMoneyCompact(-150_000, "BRL"))
    }

    @Test
    fun `formats compactly for chart axes`() {
        assertEquals("$0", formatMoneyCompact(0, "USD"))
        assertEquals("$250", formatMoneyCompact(25_000, "USD"))
        assertEquals("$1.5K", formatMoneyCompact(150_000, "USD"))
        assertEquals("$2M", formatMoneyCompact(200_000_000, "USD"))
    }

    @Test
    fun `parses either decimal separator`() {
        assertEquals(1250L, parseMoney("12.5"))
        assertEquals(1250L, parseMoney("12,50"))
        assertEquals(50L, parseMoney(".5"))
        assertEquals(1000L, parseMoney(" 10. "))
        assertEquals("rounds half a cent up", 101L, parseMoney("1.005"))
    }

    @Test
    fun `rejects anything that is not a plain amount`() {
        listOf("", ".", "abc", "-5", "1,234.56", "1e9", "99999999999999999999").forEach {
            assertNull("'$it'", parseMoney(it))
        }
    }

    @Test
    fun `an amount survives being edited`() {
        listOf(1L, 10L, 123_456L).forEach { assertEquals(it, parseMoney(centsToInput(it))) }
    }

    @Test
    fun `signed amounts may be negative`() {
        assertEquals(-1250L, parseSignedMoney(" -12,5 "))
        assertEquals(1250L, parseSignedMoney("12.5"))
        assertEquals(-967542L, parseSignedMoney(centsToInput(-967542)))
        listOf("-", "--1", "1-", "").forEach { assertNull("'$it'", parseSignedMoney(it)) }
    }
}
