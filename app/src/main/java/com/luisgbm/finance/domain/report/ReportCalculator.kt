package com.luisgbm.finance.domain.report

import com.luisgbm.finance.domain.ScheduleCalculator
import com.luisgbm.finance.domain.model.EntryType
import com.luisgbm.finance.domain.model.LedgerEntry
import com.luisgbm.finance.domain.model.MovementKind
import com.luisgbm.finance.domain.model.ScheduledTransaction
import com.luisgbm.finance.domain.model.toEntryType
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.roundToLong

/** One amount to aggregate: a recorded ledger entry, or a projected occurrence of a schedule. */
data class ReportItem(
    val id: Long,
    val date: LocalDateTime,
    val type: EntryType,
    val categoryId: Long?,
    val categoryName: String?,
    val value: Long,
) {
    val effect: Long get() = type.sign * value
}

fun LedgerEntry.toReportItem() = ReportItem(id, date, type, categoryId, categoryName, value)

data class CashflowBucket(val label: String, val income: Long, val expense: Long)
data class TimeBucket(val label: String, val value: Long)
data class CategoryTotal(val categoryId: Long?, val name: String, val value: Long)

data class Averages(val total: Long, val daily: Long, val monthly: Long, val yearly: Long)

data class Statistics(
    val expenses: Averages,
    val incomes: Averages,
    val topExpenseCategories: List<CategoryTotal>,
    val topIncomeCategories: List<CategoryTotal>,
    val currentNetWorth: Long,
    val highestNetWorth: Long,
    val lowestNetWorth: Long,
    val expenseCount: Int,
    val incomeCount: Int,
    val transferCount: Int,
    val periodStart: LocalDate,
    val periodEnd: LocalDate,
)

/**
 * The aggregations behind every report. Historical reports feed in ledger entries and forecasts feed
 * in [project]ed schedules; everything after that is shared.
 */
object ReportCalculator {

    private const val DAYS_PER_YEAR = 365.25
    private const val TOP_CATEGORIES = 5

    /**
     * Expands scheduled income and expenses into items dated from [now] to [end], where overdue ones count
     * as happening now. Transfers are internal and excluded.
     */
    fun project(schedules: List<ScheduledTransaction>, now: LocalDateTime, end: LocalDateTime): List<ReportItem> =
        schedules.flatMap { schedule ->
            val type = schedule.categoryType
            if (schedule.kind != MovementKind.TRANSACTION || type == null) return@flatMap emptyList()
            ScheduleCalculator.forecast(schedule, now, end).map { date ->
                ReportItem(
                    schedule.id, date, type.toEntryType(), schedule.categoryId, schedule.categoryName, schedule.value,
                )
            }
        }

    fun cashflow(items: List<ReportItem>, breakdown: Breakdown, range: DateRange): List<CashflowBucket> {
        val counted = items.filter { !it.type.isTransfer && it.date in range }
        val byBucket = counted.groupBy { breakdown.bucketStart(it.date.toLocalDate()) }
        return axis(counted, breakdown, range).map { start ->
            val bucket = byBucket[start].orEmpty()
            CashflowBucket(
                label = breakdown.label(start),
                income = bucket.filter { it.type == EntryType.INCOME }.sumOf { it.value },
                expense = bucket.filter { it.type == EntryType.EXPENSE }.sumOf { it.value },
            )
        }
    }

    fun overTime(
        items: List<ReportItem>,
        type: EntryType,
        breakdown: Breakdown,
        range: DateRange,
    ): List<TimeBucket> {
        val counted = items.filter { it.type == type && it.date in range }
        val totals = counted.groupBy { breakdown.bucketStart(it.date.toLocalDate()) }
            .mapValues { (_, bucket) -> bucket.sumOf { it.value } }
        return axis(counted, breakdown, range).map { TimeBucket(breakdown.label(it), totals[it] ?: 0) }
    }

    private fun axis(items: List<ReportItem>, breakdown: Breakdown, range: DateRange): List<LocalDate> {
        val start = range.start ?: items.minOfOrNull { it.date } ?: return emptyList()
        return breakdown.buckets(start.toLocalDate(), range.end.toLocalDate())
    }

    /** Totals per category, largest first, leaving out categories with nothing in the range. */
    fun byCategory(items: List<ReportItem>, type: EntryType, range: DateRange): List<CategoryTotal> =
        items.filter { it.type == type && it.date in range }
            .groupBy { it.categoryId }
            .map { (id, group) ->
                CategoryTotal(id, group.first().categoryName ?: "Uncategorized", group.sumOf { it.value })
            }
            .filter { it.value > 0 }
            .sortedByDescending { it.value }

    /**
     * [items] must be the full history of the selected accounts, because net worth is reconstructed
     * by replaying it against the accounts' current balances.
     */
    fun historicalStatistics(items: List<ReportItem>, range: DateRange, currentNetWorth: Long): Statistics {
        val inRange = items.filter { it.date in range }
        val start = range.start ?: inRange.minOfOrNull { it.date } ?: range.end
        val effects = items.map { it.date to it.effect }
        val initial = currentNetWorth - effects.sumOf { it.second }
        val (highest, lowest) = netWorthExtremes(effects, initial, start, range.end)
        return statistics(
            items = inRange,
            // Both legs of a transfer between selected accounts share an id; count it once.
            transferCount = inRange.filter { it.type.isTransfer }.distinctBy { it.id }.size,
            start = start,
            end = range.end,
            currentNetWorth = currentNetWorth,
            highestNetWorth = highest,
            lowestNetWorth = lowest,
        )
    }

    /** The highest and lowest net worth from [start] to [end], replaying dated [effects] on top of [initial]. */
    private fun netWorthExtremes(
        effects: List<Pair<LocalDateTime, Long>>,
        initial: Long,
        start: LocalDateTime,
        end: LocalDateTime,
    ): Pair<Long, Long> {
        var running = initial
        var atStart = running
        val inWindow = mutableListOf<Long>()
        // Entries sharing a timestamp are applied together, so the two legs of a transfer never
        // show up as a momentary dip in net worth.
        for ((date, group) in effects.groupBy { it.first }.toSortedMap()) {
            running += group.sumOf { it.second }
            if (date <= start) atStart = running else if (date <= end) inWindow += running
        }
        val values = inWindow + atStart
        return values.max() to values.min()
    }

    /**
     * Everything covers [range]. Net worth at its start already includes what is scheduled between [now]
     * and then. A null [accountIds] means all accounts.
     */
    fun forecastStatistics(
        schedules: List<ScheduledTransaction>,
        range: DateRange,
        accountIds: Set<Long>?,
        currentNetWorth: Long,
        now: LocalDateTime,
    ): Statistics {
        fun selected(id: Long?) = id != null && (accountIds == null || id in accountIds)
        fun effect(s: ScheduledTransaction): Long = when (s.kind) {
            MovementKind.TRANSACTION -> (s.categoryType?.toEntryType()?.sign ?: 0) * s.value
            MovementKind.TRANSFER ->
                (if (selected(s.destinationAccountId)) s.receivedValue else 0) -
                    (if (selected(s.originAccountId)) s.value else 0)
        }

        val start = range.start ?: now
        val relevant = schedules.filter {
            selected(it.accountId) || selected(it.originAccountId) || selected(it.destinationAccountId)
        }
        val occurrences = relevant.flatMap { schedule ->
            ScheduleCalculator.forecast(schedule, now, range.end).map { it to schedule }
        }
        val (highest, lowest) = netWorthExtremes(
            occurrences.map { (date, schedule) -> date to effect(schedule) }, currentNetWorth, start, range.end,
        )

        return statistics(
            items = project(relevant, now, range.end).filter { it.date in range },
            transferCount = occurrences.count { (date, schedule) ->
                schedule.kind == MovementKind.TRANSFER && date in range
            },
            start = start,
            end = range.end,
            currentNetWorth = currentNetWorth,
            highestNetWorth = highest,
            lowestNetWorth = lowest,
        )
    }

    private fun statistics(
        items: List<ReportItem>,
        transferCount: Int,
        start: LocalDateTime,
        end: LocalDateTime,
        currentNetWorth: Long,
        highestNetWorth: Long,
        lowestNetWorth: Long,
    ): Statistics {
        val range = DateRange(start, end)
        val days = (ChronoUnit.DAYS.between(start, end) + 1).coerceAtLeast(1)
        val expenses = items.filter { it.type == EntryType.EXPENSE }
        val incomes = items.filter { it.type == EntryType.INCOME }
        return Statistics(
            expenses = averages(expenses.sumOf { it.value }, days),
            incomes = averages(incomes.sumOf { it.value }, days),
            topExpenseCategories = byCategory(items, EntryType.EXPENSE, range).take(TOP_CATEGORIES),
            topIncomeCategories = byCategory(items, EntryType.INCOME, range).take(TOP_CATEGORIES),
            currentNetWorth = currentNetWorth,
            highestNetWorth = highestNetWorth,
            lowestNetWorth = lowestNetWorth,
            expenseCount = expenses.size,
            incomeCount = incomes.size,
            transferCount = transferCount,
            periodStart = start.toLocalDate(),
            periodEnd = end.toLocalDate(),
        )
    }

    private fun averages(total: Long, days: Long) = Averages(
        total = total,
        daily = (total / days.toDouble()).roundToLong(),
        monthly = (total / (days / (DAYS_PER_YEAR / 12))).roundToLong(),
        yearly = (total / (days / DAYS_PER_YEAR)).roundToLong(),
    )
}
