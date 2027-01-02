package com.luisgbm.finance.domain

import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Period

/** How far ahead the Schedule tab's title adds up expenses. */
enum class UpcomingPeriod(val label: String, private val length: Period) {
    DAYS_30("30 days", Period.ofDays(30)),
    DAYS_60("60 days", Period.ofDays(60)),
    DAYS_90("90 days", Period.ofDays(90)),
    DAYS_180("180 days", Period.ofDays(180)),
    YEAR_1("1 year", Period.ofYears(1));

    /** The end of its last day. */
    fun end(now: LocalDateTime): LocalDateTime = now.toLocalDate().plus(length).atTime(LocalTime.MAX)
}
