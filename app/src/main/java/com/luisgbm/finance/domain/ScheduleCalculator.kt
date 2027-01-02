package com.luisgbm.finance.domain

import com.luisgbm.finance.domain.model.RepeatFrequency
import com.luisgbm.finance.domain.model.ScheduledTransaction
import com.luisgbm.finance.domain.model.toEntryType
import java.time.LocalDateTime
import java.time.LocalTime

/** How far ahead the Forecast view of an account and the Schedule tab look. */
const val FORECAST_DAYS = 30L

/** The end of the last of the next [FORECAST_DAYS] days. */
fun forecastEnd(now: LocalDateTime): LocalDateTime = now.toLocalDate().plusDays(FORECAST_DAYS).atTime(LocalTime.MAX)

object ScheduleCalculator {

    /**
     * Date of the [index]-th occurrence (0-based). Always measured from the first date, so a schedule
     * created on the 31st returns to the 31st after passing through a shorter month.
     */
    fun occurrence(first: LocalDateTime, frequency: RepeatFrequency, interval: Int, index: Int): LocalDateTime {
        val amount = index.toLong() * interval
        return when (frequency) {
            RepeatFrequency.DAYS -> first.plusDays(amount)
            RepeatFrequency.WEEKS -> first.plusWeeks(amount)
            RepeatFrequency.MONTHS -> first.plusMonths(amount)
            RepeatFrequency.YEARS -> first.plusYears(amount)
        }
    }

    /** The unpaid occurrences of [schedule] that fall within [start]..[end], inclusive. */
    fun projectOccurrences(
        schedule: ScheduledTransaction,
        start: LocalDateTime,
        end: LocalDateTime,
    ): List<LocalDateTime> {
        val frequency = schedule.repeatFrequency
        if (!schedule.repeat || frequency == null) {
            return listOf(schedule.nextDate).filter { it in start..end }
        }
        val interval = schedule.repeatInterval?.takeIf { it > 0 } ?: 1
        val paid = schedule.currentRepeatCount ?: 0
        val total = if (schedule.infiniteRepeat == true) Int.MAX_VALUE else schedule.endAfterRepeats ?: 0

        return generateSequence(paid) { it + 1 }
            .takeWhile { it < total }
            .map { occurrence(schedule.createdDate, frequency, interval, it) }
            .takeWhile { it <= end }
            .filter { it >= start }
            .toList()
    }

    /**
     * When the unpaid occurrences up to [end] can be paid. Overdue ones are still owed but no longer fit in
     * the past, so they all count as happening [now].
     */
    fun forecast(schedule: ScheduledTransaction, now: LocalDateTime, end: LocalDateTime): List<LocalDateTime> =
        projectOccurrences(schedule, LocalDateTime.MIN, end).map { maxOf(it, now) }

    /**
     * What everything scheduled for the next [FORECAST_DAYS] days adds up to, overdue occurrences included.
     * Transfers only move money around and don't count. Null if an exchange rate is missing.
     */
    fun netForecast(schedules: List<ScheduledTransaction>, rates: CurrencyRates, now: LocalDateTime): Money? =
        rates.total(
            schedules.mapNotNull { schedule ->
                val sign = schedule.categoryType?.toEntryType()?.sign ?: return@mapNotNull null
                val count = projectOccurrences(schedule, LocalDateTime.MIN, forecastEnd(now)).size
                Money(sign * count * schedule.value, schedule.currency).takeIf { count > 0 }
            },
        )
}
