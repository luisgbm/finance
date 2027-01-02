package com.luisgbm.finance.domain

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
    fun `interval multiplies the frequency`() {
        assertEquals(
            listOf("2024-01-01T00:00", "2026-01-01T00:00"),
            schedule("2024-01-01T00:00", frequency = RepeatFrequency.YEARS, interval = 2)
                .between("2024-01-01T00:00", "2027-01-01T00:00"),
        )
    }
}
