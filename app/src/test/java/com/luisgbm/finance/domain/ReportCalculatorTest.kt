package com.luisgbm.finance.domain

import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.EntryType
import com.luisgbm.finance.domain.model.RepeatFrequency
import com.luisgbm.finance.domain.report.Breakdown
import com.luisgbm.finance.domain.report.CashflowBucket
import com.luisgbm.finance.domain.report.DateRange
import com.luisgbm.finance.domain.report.Period
import com.luisgbm.finance.domain.report.PeriodSelection
import com.luisgbm.finance.domain.report.ReportCalculator
import com.luisgbm.finance.domain.report.ReportItem
import com.luisgbm.finance.domain.report.bucketStart
import com.luisgbm.finance.domain.report.label
import com.luisgbm.finance.domain.report.toRange
import java.time.LocalDate
import com.luisgbm.finance.domain.report.buckets
import org.junit.Assert.assertEquals
import org.junit.Test

class ReportCalculatorTest {
    private val today = LocalDate.parse("2024-03-15")
    private var nextId = 1L

    private fun item(date: String, type: EntryType, value: Long, category: Long? = 1, id: Long = nextId++) =
        ReportItem(id, dt(date), type, category, category?.let { "C$it" }, value)

    private fun range(period: Period, forecast: Boolean = false): Pair<String?, String> =
        PeriodSelection(period).toRange(forecast, today)
            .let { it.start?.toLocalDate()?.toString() to it.end.toLocalDate().toString() }

    @Test
    fun `periods resolve to calendar ranges`() {
        assertEquals("2024-03-01" to "2024-03-15", range(Period.THIS_MONTH))
        assertEquals("2024-02-01" to "2024-02-29", range(Period.LAST_MONTH))
        assertEquals("2023-10-01" to "2024-03-15", range(Period.LAST_6_MONTHS))
        assertEquals("2023-01-01" to "2023-12-31", range(Period.LAST_YEAR))
        assertEquals(null to "2024-03-15", range(Period.ALL_TIME))
    }

    @Test
    fun `forecasts never start before today`() {
        assertEquals("2024-03-15" to "2024-03-31", range(Period.THIS_MONTH, forecast = true))
        assertEquals("2024-04-01" to "2024-04-30", range(Period.NEXT_MONTH, forecast = true))
        assertEquals("2024-03-15" to "2024-05-31", range(Period.NEXT_3_MONTHS, forecast = true))
        assertEquals("2024-03-15" to "2024-12-31", range(Period.THIS_YEAR, forecast = true))
        val custom = PeriodSelection(Period.CUSTOM, "2024-03-01", "2024-04-10").toRange(true, today)
        assertEquals("2024-03-15" to "2024-04-10", "${custom.start?.toLocalDate()}" to "${custom.end.toLocalDate()}")
    }

    @Test
    fun `buckets snap to their first day`() {
        assertEquals("2024-03-11", Breakdown.WEEKS.bucketStart(today).toString())
        assertEquals("2024-01-01", Breakdown.QUARTERS.bucketStart(today).toString())
        assertEquals("Q1 2024", Breakdown.QUARTERS.label(LocalDate.parse("2024-01-01")))
        assertEquals("Mar 2024", Breakdown.MONTHS.label(LocalDate.parse("2024-03-01")))
    }

    @Test
    fun `cashflow keeps empty months and ignores transfers`() {
        val items = listOf(
            item("2024-01-10T10:00", EntryType.INCOME, 500),
            item("2024-03-10T10:00", EntryType.EXPENSE, 200),
            item("2024-03-11T10:00", EntryType.EXPENSE, 100),
            item("2024-03-12T10:00", EntryType.TRANSFER_EXPENSE, 999, category = null),
            item("2023-12-31T23:59", EntryType.INCOME, 777),
        )
        val result = ReportCalculator.cashflow(
            items, Breakdown.MONTHS, PeriodSelection(Period.LAST_3_MONTHS).toRange(false, today),
        )
        assertEquals(
            listOf(
                CashflowBucket("Jan 2024", 500, 0),
                CashflowBucket("Feb 2024", 0, 0),
                CashflowBucket("Mar 2024", 0, 300),
            ),
            result,
        )
    }

    @Test
    fun `all time starts at the first entry, and is empty without any`() {
        val allTime = PeriodSelection(Period.ALL_TIME).toRange(false, today)
        val items = listOf(item("2022-06-01T00:00", EntryType.INCOME, 1))
        assertEquals(3, ReportCalculator.cashflow(items, Breakdown.YEARS, allTime).size)
        assertEquals(emptyList<CashflowBucket>(), ReportCalculator.cashflow(emptyList(), Breakdown.YEARS, allTime))
    }

    @Test
    fun `long daily charts reach the last day`() {
        val end = LocalDate.parse("2024-03-15")
        assertEquals(end, Breakdown.DAYS.buckets(LocalDate.parse("1980-01-01"), end).last())
    }

    @Test
    fun `categories are totalled and sorted`() {
        val items = listOf(
            item("2024-03-01T00:00", EntryType.EXPENSE, 100, category = 1),
            item("2024-03-02T00:00", EntryType.EXPENSE, 300, category = 2),
            item("2024-03-03T00:00", EntryType.EXPENSE, 150, category = 1),
            item("2024-03-03T00:00", EntryType.INCOME, 900, category = 3),
        )
        val totals = ReportCalculator.byCategory(items, EntryType.EXPENSE, DateRange(null, dt("2024-03-31T00:00")))
        assertEquals(listOf("C2" to 300L, "C1" to 250L), totals.map { it.name to it.value })
    }

    @Test
    fun `historical statistics replay net worth and count internal transfers once`() {
        val items = listOf(
            item("2024-02-01T00:00", EntryType.INCOME, 1_000),
            item("2024-03-05T00:00", EntryType.EXPENSE, 700),
            item("2024-03-06T00:00", EntryType.TRANSFER_EXPENSE, 200, category = null, id = 50),
            item("2024-03-06T00:00", EntryType.TRANSFER_INCOME, 200, category = null, id = 50),
            item("2024-03-10T00:00", EntryType.INCOME, 400),
        )
        val stats = ReportCalculator.historicalStatistics(
            items, PeriodSelection(Period.THIS_MONTH).toRange(false, today), currentNetWorth = 700,
        )
        assertEquals(1_000, stats.highestNetWorth)
        assertEquals("the transfer must not look like a dip to 100", 300, stats.lowestNetWorth)
        assertEquals(listOf(1, 1, 1), listOf(stats.expenseCount, stats.incomeCount, stats.transferCount))
        assertEquals(700, stats.expenses.total)
        assertEquals("700 over 15 days", 47, stats.expenses.daily)
    }

    @Test
    fun `forecast statistics project net worth from now`() {
        val stats = ReportCalculator.forecastStatistics(
            schedules = listOf(
                schedule("2024-03-01T00:00", 100, frequency = RepeatFrequency.MONTHS),
                schedule("2024-04-15T00:00", 1_000, CategoryType.INCOME),
                schedule("2024-04-20T00:00", 50, transferTo = 2),
                schedule("2024-04-20T00:00", 9_999, account = 3),
            ),
            range = PeriodSelection(Period.NEXT_3_MONTHS).toRange(true, today),
            accountIds = setOf(1),
            currentNetWorth = 500,
            now = dt("2024-03-15T12:00"),
        )
        assertEquals("March, April and May", 300, stats.expenses.total)
        assertEquals(1, stats.transferCount)
        assertEquals("after the overdue March payment and April's", 300, stats.lowestNetWorth)
        assertEquals(1_300, stats.highestNetWorth)
        assertEquals("300 over the 78 days from today", 4, stats.expenses.daily)
    }

    private val now = dt("2024-03-15T12:00")

    @Test
    fun `overdue occurrences count as happening today, however old`() {
        val schedules = listOf(schedule("2024-01-10T00:00", 100, frequency = RepeatFrequency.MONTHS))
        fun cashflow(period: Period): List<CashflowBucket> {
            val range = PeriodSelection(period).toRange(true, today)
            return ReportCalculator.cashflow(
                ReportCalculator.project(schedules, now, range.end), Breakdown.MONTHS, range,
            )
        }
        assertEquals(
            "January, February and March are still to be paid",
            listOf(CashflowBucket("Mar 2024", 0, 300), CashflowBucket("Apr 2024", 0, 100), CashflowBucket("May 2024", 0, 100)),
            cashflow(Period.NEXT_3_MONTHS),
        )
        assertEquals(listOf(CashflowBucket("Apr 2024", 0, 100)), cashflow(Period.NEXT_MONTH))
    }

    @Test
    fun `a forecast of a later period starts from the net worth expected by then`() {
        val stats = ReportCalculator.forecastStatistics(
            schedules = listOf(
                schedule("2024-02-20T00:00", 50, transferTo = 2),
                schedule("2024-03-20T00:00", 400),
                schedule("2024-04-10T00:00", 30, CategoryType.INCOME),
                schedule("2024-04-20T00:00", 20, transferTo = 2),
            ),
            range = PeriodSelection(Period.NEXT_MONTH).toRange(true, today),
            accountIds = setOf(1),
            currentNetWorth = 1_000,
            now = now,
        )
        assertEquals(1_000, stats.currentNetWorth)
        assertEquals("1000 - 50 - 400", 550, stats.lowestNetWorth)
        assertEquals(580, stats.highestNetWorth)
        assertEquals(listOf(0, 1, 1), listOf(stats.expenseCount, stats.incomeCount, stats.transferCount))
    }
}
