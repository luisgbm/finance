package com.luisgbm.finance.data.repository

import com.luisgbm.finance.domain.model.LedgerEntry
import com.luisgbm.finance.domain.model.ScheduledTransaction
import com.luisgbm.finance.domain.report.CashflowBucket
import com.luisgbm.finance.domain.report.CategoryTotal
import com.luisgbm.finance.domain.report.ChartType
import com.luisgbm.finance.domain.report.DateRange
import com.luisgbm.finance.domain.report.ReportCalculator
import com.luisgbm.finance.domain.report.ReportItem
import com.luisgbm.finance.domain.report.ReportKind
import com.luisgbm.finance.domain.report.ReportOptions
import com.luisgbm.finance.domain.report.Statistics
import com.luisgbm.finance.domain.report.TimeBucket
import com.luisgbm.finance.domain.report.toEntryType
import com.luisgbm.finance.domain.report.toRange
import com.luisgbm.finance.domain.report.toReportItem
import java.time.Clock
import java.time.LocalDateTime
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

sealed interface ReportResult {
    data class Cashflow(val buckets: List<CashflowBucket>) : ReportResult
    data class Categories(val totals: List<CategoryTotal>, val chartType: ChartType) : ReportResult
    data class OverTime(val buckets: List<TimeBucket>) : ReportResult
    data class Stats(val statistics: Statistics) : ReportResult
}

/** Loads the data a report needs and runs the calculation for the chosen options. */
class ReportRepository @Inject constructor(
    private val accounts: AccountRepository,
    private val ledger: LedgerRepository,
    private val schedules: ScheduleRepository,
    private val clock: Clock,
) {
    suspend fun build(kind: ReportKind, options: ReportOptions): ReportResult = withContext(Dispatchers.Default) {
        val now = LocalDateTime.now(clock)
        val range = options.period.toRange(options.forecast, now.toLocalDate())

        if (kind == ReportKind.STATISTICS) {
            return@withContext ReportResult.Stats(statistics(options, range, now))
        }

        val items = if (options.forecast) {
            val selected = schedules.schedules.first().filter { options.includes(kind, it) }
            ReportCalculator.project(selected, range.start ?: now, range.end)
        } else {
            entries { options.includes(kind, it) }
        }
        val entryType = kind.categoryType?.toEntryType()
        when {
            entryType == null ->
                ReportResult.Cashflow(ReportCalculator.cashflow(items, options.breakdown, range))
            kind.hasChartType ->
                ReportResult.Categories(ReportCalculator.byCategory(items, entryType, range), options.chartType)
            else ->
                ReportResult.OverTime(ReportCalculator.overTime(items, entryType, options.breakdown, range))
        }
    }

    private suspend fun statistics(options: ReportOptions, range: DateRange, now: LocalDateTime): Statistics {
        val ids = options.selectedIds
        val netWorth = accounts.accounts.first().filter { ids == null || it.id in ids }.sumOf { it.balance }
        return if (options.forecast) {
            ReportCalculator.forecastStatistics(schedules.schedules.first(), range, ids, netWorth, now)
        } else {
            val history = entries { ids == null || it.accountId in ids }
            ReportCalculator.historicalStatistics(history, range, netWorth)
        }
    }

    /** Leaves out pending entries, as balances do. */
    private suspend fun entries(filter: (LedgerEntry) -> Boolean): List<ReportItem> =
        ledger.allEntries().first().filter { !it.pending && filter(it) }.map { it.toReportItem() }

    private fun ReportOptions.includes(kind: ReportKind, entry: LedgerEntry) =
        includes(if (kind.categoryType != null) entry.categoryId else entry.accountId)

    private fun ReportOptions.includes(kind: ReportKind, schedule: ScheduledTransaction) =
        includes(if (kind.categoryType != null) schedule.categoryId else schedule.accountId)

    private fun ReportOptions.includes(id: Long?): Boolean {
        val ids = selectedIds ?: return true
        return id != null && id in ids
    }
}
