package com.luisgbm.finance.data.repository

import com.luisgbm.finance.domain.CurrencyRates
import com.luisgbm.finance.domain.model.LedgerEntry
import com.luisgbm.finance.domain.model.MovementKind
import com.luisgbm.finance.domain.model.ScheduledTransaction
import com.luisgbm.finance.domain.model.toEntryType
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
import com.luisgbm.finance.domain.report.toRange
import com.luisgbm.finance.domain.report.toReportItem
import java.time.Clock
import java.time.LocalDateTime
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** A report needs an exchange rate that has never been looked up. */
class MissingRatesException : Exception()

/** [isConverted] if amounts in other currencies were converted to [currency], at the latest rates. */
data class Report(val result: ReportResult, val currency: String, val isConverted: Boolean)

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
    private val currencies: CurrencyRepository,
    private val clock: Clock,
) {
    suspend fun build(kind: ReportKind, options: ReportOptions): Report = withContext(Dispatchers.Default) {
        // Those of the selected accounts, or of all if the report is about categories.
        val involved = accounts.accounts.first().filter { kind.categoryType != null || options.includes(it.id) }
            .map { it.currency }.distinct()
        val rates = currencies.rates.first()
        val converter = Converter(rates, rates.common(involved))
        Report(converter.build(kind, options), converter.target, isConverted = involved.any { it != converter.target })
    }

    /** Brings everything a report adds up to one currency. */
    private class Converter(private val rates: CurrencyRates, val target: String) {
        fun convert(cents: Long, currency: String): Long =
            rates.convert(cents, currency, target) ?: throw MissingRatesException()

        /** [counts] tells which accounts do. Amounts in others become zero, as their rates may not be known. */
        fun convert(schedule: ScheduledTransaction, counts: (Long?) -> Boolean): ScheduledTransaction = schedule.copy(
            value = if (counts(schedule.accountId ?: schedule.originAccountId)) {
                convert(schedule.value, schedule.currency)
            } else {
                0
            },
            destinationValue = schedule.destinationCurrency?.let {
                if (counts(schedule.destinationAccountId)) convert(schedule.receivedValue, it) else 0
            },
        )
    }

    private suspend fun Converter.build(kind: ReportKind, options: ReportOptions): ReportResult {
        val now = LocalDateTime.now(clock)
        val range = options.period.toRange(options.forecast, now.toLocalDate())

        if (kind == ReportKind.STATISTICS) {
            return ReportResult.Stats(statistics(options, range, now))
        }

        val items = if (options.forecast) {
            val selected = schedules.schedules.first()
                .filter { it.kind == MovementKind.TRANSACTION && options.includes(kind, it) }
                .map { schedule -> convert(schedule) { true } }
            ReportCalculator.project(selected, now, range.end)
        } else {
            entries { options.includes(kind, it) }
        }
        val entryType = kind.categoryType?.toEntryType()
        return when {
            entryType == null ->
                ReportResult.Cashflow(ReportCalculator.cashflow(items, options.breakdown, range))
            kind.hasChartType ->
                ReportResult.Categories(ReportCalculator.byCategory(items, entryType, range), options.chartType)
            else ->
                ReportResult.OverTime(ReportCalculator.overTime(items, entryType, options.breakdown, range))
        }
    }

    private suspend fun Converter.statistics(options: ReportOptions, range: DateRange, now: LocalDateTime): Statistics {
        val ids = options.selectedIds
        val netWorth = accounts.accounts.first().filter { ids == null || it.id in ids }
            .sumOf { convert(it.balance, it.currency) }
        return if (options.forecast) {
            ReportCalculator.forecastStatistics(
                schedules.schedules.first().map { schedule -> convert(schedule) { ids == null || it in ids } },
                range, ids, netWorth, now,
            )
        } else {
            val history = entries { ids == null || it.accountId in ids }
            ReportCalculator.historicalStatistics(history, range, netWorth)
        }
    }

    /** Leaves out pending entries, as balances do. */
    private suspend fun Converter.entries(filter: (LedgerEntry) -> Boolean): List<ReportItem> =
        ledger.allEntries().first().filter { !it.pending && filter(it) }
            .map { it.copy(value = convert(it.value, it.currency)).toReportItem() }

    private fun ReportOptions.includes(kind: ReportKind, entry: LedgerEntry) =
        includes(if (kind.categoryType != null) entry.categoryId else entry.accountId)

    private fun ReportOptions.includes(kind: ReportKind, schedule: ScheduledTransaction) =
        includes(if (kind.categoryType != null) schedule.categoryId else schedule.accountId)

    private fun ReportOptions.includes(id: Long?): Boolean {
        val ids = selectedIds ?: return true
        return id != null && id in ids
    }
}
