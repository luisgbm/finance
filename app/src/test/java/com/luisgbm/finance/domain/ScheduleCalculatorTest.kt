package com.luisgbm.finance.domain

import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.RepeatFrequency
import com.luisgbm.finance.domain.model.ScheduledTransaction
import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduleCalculatorTest {
    private fun ScheduledTransaction.between(start: String, end: String) =
        ScheduleCalculator.projectOccurrences(this, dt(start), dt(end)).map { it.toString() }

    @Test
    fun `month-end schedules return to the last day after a short month`() {
        assertEquals(
            listOf("2024-01-31T09:00", "2024-02-29T09:00", "2024-03-31T09:00"),
            schedule("2024-01-31T09:00", frequency = RepeatFrequency.MONTHS)
                .between("2024-01-01T00:00", "2024-03-31T23:59"),
        )
    }

    @Test
    fun `finite schedules only project what is left to pay`() {
        assertEquals(
            listOf("2024-01-15T00:00", "2024-01-22T00:00"),
            schedule("2024-01-01T00:00", frequency = RepeatFrequency.WEEKS, total = 4, paid = 2)
                .between("2024-01-01T00:00", "2024-12-31T00:00"),
        )
    }

    @Test
    fun `one-off schedules project once and only inside the range`() {
        val once = schedule("2024-05-10T12:00")
        assertEquals(listOf("2024-05-10T12:00"), once.between("2024-05-01T00:00", "2024-05-31T00:00"))
        assertEquals(emptyList<String>(), once.between("2024-06-01T00:00", "2024-06-30T00:00"))
    }

    @Test
    fun `the expense forecast covers what is unpaid within 30 days, without income or transfers`() {
        val now = dt("2024-06-15T12:00")
        fun expenses(vararg schedules: ScheduledTransaction, rates: CurrencyRates = CurrencyRates()) =
            ScheduleCalculator.expenseForecast(schedules.toList(), rates, now, UpcomingPeriod.DAYS_30)
        val dollars = arrayOf(
            schedule("2024-05-10T00:00", 100, frequency = RepeatFrequency.MONTHS),
            schedule("2024-07-15T23:59", 1_000, CategoryType.INCOME),
            schedule("2024-07-16T00:00", 7_777),
            schedule("2024-06-20T00:00", 5_000, transferTo = 2),
        )
        assertEquals("May, June and July are unpaid", Money(300, "USD"), expenses(*dollars))
        assertEquals(Money(0, "USD"), expenses())
        val reais = schedule("2024-06-20T00:00", 500).copy(currency = "BRL")
        assertEquals(Money(500, "BRL"), expenses(reais))
        assertEquals(null, expenses(*dollars, reais))
        assertEquals(Money(400, "USD"), expenses(*dollars, reais, rates = CurrencyRates("USD", mapOf("BRL" to 5.0))))
    }

    @Test
    fun `the expense forecast follows the chosen period`() {
        val monthly = listOf(schedule("2024-07-01T00:00", 100, frequency = RepeatFrequency.MONTHS))
        assertEquals(
            listOf(1, 2, 3, 6, 12).map { Money(it * 100L, "USD") },
            UpcomingPeriod.entries.map {
                ScheduleCalculator.expenseForecast(monthly, CurrencyRates(), dt("2024-06-15T12:00"), it)
            },
        )
    }

    @Test
    fun `interval multiplies the frequency`() {
        assertEquals(
            listOf("2024-01-01T00:00", "2026-01-01T00:00"),
            schedule("2024-01-01T00:00", frequency = RepeatFrequency.YEARS, interval = 2)
                .between("2024-01-01T00:00", "2027-01-01T00:00"),
        )
    }
}
