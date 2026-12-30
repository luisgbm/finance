package com.luisgbm.finance.domain

import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.MovementKind
import com.luisgbm.finance.domain.model.RepeatFrequency
import com.luisgbm.finance.domain.model.ScheduledTransaction
import java.time.LocalDateTime

fun dt(text: String): LocalDateTime = LocalDateTime.parse(text)

/** A schedule with [paid] occurrences behind it. Repeats if [frequency] is given, forever if [total] is null. */
fun schedule(
    first: String,
    value: Long = 1_000,
    type: CategoryType = CategoryType.EXPENSE,
    account: Long = 1,
    transferTo: Long? = null,
    frequency: RepeatFrequency? = null,
    interval: Int = 1,
    total: Int? = null,
    paid: Int = 0,
): ScheduledTransaction {
    val transfer = transferTo != null
    return ScheduledTransaction(
        id = 1,
        kind = if (transfer) MovementKind.TRANSFER else MovementKind.TRANSACTION,
        value = value,
        description = "",
        createdDate = dt(first),
        accountId = account.takeIf { !transfer },
        accountName = null,
        categoryId = if (transfer) null else 1,
        categoryType = type.takeIf { !transfer },
        categoryName = "Category".takeIf { !transfer },
        originAccountId = account.takeIf { transfer },
        originAccountName = null,
        destinationAccountId = transferTo,
        destinationAccountName = null,
        repeat = frequency != null,
        repeatFrequency = frequency,
        repeatInterval = interval.takeIf { frequency != null },
        infiniteRepeat = (total == null).takeIf { frequency != null },
        endAfterRepeats = total,
        currentRepeatCount = paid.takeIf { frequency != null },
        nextDate = if (frequency == null) dt(first)
        else ScheduleCalculator.occurrence(dt(first), frequency, interval, paid),
    )
}
