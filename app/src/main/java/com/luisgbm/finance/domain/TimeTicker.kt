package com.luisgbm.finance.domain

import java.time.Clock
import java.time.LocalDateTime
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Emits the current time every minute, so what is due stays right while the app is open. */
class TimeTicker @Inject constructor(private val clock: Clock) {
    val now: Flow<LocalDateTime> = flow {
        while (true) {
            emit(LocalDateTime.now(clock))
            delay(60_000)
        }
    }
}
