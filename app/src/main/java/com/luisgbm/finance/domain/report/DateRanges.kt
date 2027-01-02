package com.luisgbm.finance.domain.report

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** An inclusive range. A null [start] means "from the beginning of the data". */
data class DateRange(val start: LocalDateTime?, val end: LocalDateTime) {
    operator fun contains(date: LocalDateTime): Boolean = (start == null || date >= start) && date <= end
}

private fun LocalDate.endOfDay(): LocalDateTime = atTime(LocalTime.MAX)

private fun months(first: YearMonth, last: YearMonth) =
    DateRange(first.atDay(1).atStartOfDay(), last.atEndOfMonth().endOfDay())

/**
 * Resolves a period against [today]. "Last/next N months" always includes the current month, so a
 * monthly breakdown yields exactly N buckets.
 *
 * A forecast never starts before today: what is already recorded isn't part of it, so counting the
 * days behind us would make its averages too low.
 */
fun PeriodSelection.toRange(forecast: Boolean, today: LocalDate): DateRange {
    val month = YearMonth.from(today)
    val endOfToday = today.endOfDay()
    fun lastMonths(n: Long) = DateRange(month.minusMonths(n - 1).atDay(1).atStartOfDay(), endOfToday)
    fun nextMonths(n: Long) = months(month, month.plusMonths(n - 1))

    val range = when (period) {
        Period.THIS_MONTH -> if (forecast) nextMonths(1) else lastMonths(1)
        Period.LAST_MONTH -> month.minusMonths(1).let { months(it, it) }
        Period.LAST_3_MONTHS -> lastMonths(3)
        Period.LAST_6_MONTHS -> lastMonths(6)
        Period.LAST_12_MONTHS -> lastMonths(12)
        Period.NEXT_MONTH -> month.plusMonths(1).let { months(it, it) }
        Period.NEXT_3_MONTHS -> nextMonths(3)
        Period.NEXT_6_MONTHS -> nextMonths(6)
        Period.NEXT_12_MONTHS -> nextMonths(12)
        Period.THIS_YEAR -> DateRange(
            today.withDayOfYear(1).atStartOfDay(),
            if (forecast) YearMonth.of(today.year, 12).atEndOfMonth().endOfDay() else endOfToday,
        )
        Period.LAST_YEAR -> months(YearMonth.of(today.year - 1, 1), YearMonth.of(today.year - 1, 12))
        Period.ALL_TIME -> DateRange(null, endOfToday)
        Period.CUSTOM -> DateRange(startDate?.atStartOfDay(), (endDate ?: today).endOfDay())
    }
    val startOfToday = today.atStartOfDay()
    return if (forecast && range.end >= startOfToday) {
        range.copy(start = maxOf(range.start ?: startOfToday, startOfToday))
    } else {
        range
    }
}

private val dayLabel = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.US)
private val monthLabel = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)

/** First day of the bucket [date] falls into; also serves as the bucket's key. */
fun Breakdown.bucketStart(date: LocalDate): LocalDate = when (this) {
    Breakdown.DAYS -> date
    Breakdown.WEEKS -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    Breakdown.MONTHS -> date.withDayOfMonth(1)
    Breakdown.QUARTERS -> date.with(IsoFields.DAY_OF_QUARTER, 1)
    Breakdown.YEARS -> date.withDayOfYear(1)
}

private fun Breakdown.next(start: LocalDate): LocalDate = when (this) {
    Breakdown.DAYS -> start.plusDays(1)
    Breakdown.WEEKS -> start.plusWeeks(1)
    Breakdown.MONTHS -> start.plusMonths(1)
    Breakdown.QUARTERS -> start.plusMonths(3)
    Breakdown.YEARS -> start.plusYears(1)
}

fun Breakdown.label(start: LocalDate): String = when (this) {
    Breakdown.DAYS, Breakdown.WEEKS -> dayLabel.format(start)
    Breakdown.MONTHS -> monthLabel.format(start)
    Breakdown.QUARTERS -> "Q${start.get(IsoFields.QUARTER_OF_YEAR)} ${start.year}"
    Breakdown.YEARS -> start.year.toString()
}

/** Safety limit on chart length, in case of absurd dates: over 270 years of daily buckets. */
private const val MAX_BUCKETS = 100_000

/** Every bucket from [start] to [end], so charts show empty periods as zero instead of skipping them. */
fun Breakdown.buckets(start: LocalDate, end: LocalDate): List<LocalDate> =
    generateSequence(bucketStart(start)) { next(it) }
        .takeWhile { it <= end }
        .take(MAX_BUCKETS)
        .toList()
