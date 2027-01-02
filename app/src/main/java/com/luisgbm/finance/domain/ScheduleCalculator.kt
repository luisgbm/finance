package com.luisgbm.finance.domain

import com.luisgbm.finance.domain.model.RepeatFrequency
import com.luisgbm.finance.domain.model.ScheduledTransaction
import java.time.LocalDateTime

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
}
