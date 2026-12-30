package com.luisgbm.finance.ui.entry

import com.luisgbm.finance.domain.centsToInput
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.EntryDraft
import com.luisgbm.finance.domain.model.Movement
import com.luisgbm.finance.domain.model.MovementKind
import com.luisgbm.finance.domain.model.RepeatFrequency
import com.luisgbm.finance.domain.model.RepeatRule
import com.luisgbm.finance.domain.model.ScheduledTransaction
import com.luisgbm.finance.domain.model.Transaction
import com.luisgbm.finance.domain.model.Transfer
import com.luisgbm.finance.domain.parseMoney
import java.time.LocalDateTime

enum class EntryField { VALUE, TYPE, CATEGORY, ACCOUNT, TO, FROM, FREQUENCY, INTERVAL, END_AFTER }

/** The raw contents of the form shared by transactions, transfers, schedules and payments. */
data class EntryForm(
    val kind: MovementKind,
    val date: LocalDateTime,
    val value: String = "",
    val description: String = "",
    val categoryType: CategoryType? = null,
    val categoryId: Long? = null,
    val accountId: Long? = null,
    val toAccountId: Long? = null,
    val fromAccountId: Long? = null,
    val pending: Boolean = false,
    val repeat: Boolean = false,
    val frequency: RepeatFrequency? = null,
    val interval: String = "",
    val infinite: Boolean = false,
    val endAfter: String = "",
) {
    fun validate(): Map<EntryField, String> = buildMap {
        val cents = parseMoney(value)
        when {
            value.isBlank() -> put(EntryField.VALUE, "Value is required")
            cents == null -> put(EntryField.VALUE, "Enter a valid value")
            cents <= 0 -> put(EntryField.VALUE, "Value must be greater than 0")
        }
        when (kind) {
            MovementKind.TRANSACTION -> {
                if (categoryType == null) put(EntryField.TYPE, "Type is required")
                if (categoryId == null) put(EntryField.CATEGORY, "Category is required")
                if (accountId == null) put(EntryField.ACCOUNT, "Account is required")
            }
            MovementKind.TRANSFER -> {
                if (fromAccountId == null) put(EntryField.FROM, "From account is required")
                when (toAccountId) {
                    null -> put(EntryField.TO, "To account is required")
                    fromAccountId -> put(EntryField.TO, "To and From must be different")
                }
            }
        }
        if (repeat) {
            if (frequency == null) put(EntryField.FREQUENCY, "Frequency is required")
            validateCount(EntryField.INTERVAL, "Interval", interval)
            if (!infinite) validateCount(EntryField.END_AFTER, "End After Repetitions", endAfter)
        }
    }

    private fun MutableMap<EntryField, String>.validateCount(field: EntryField, label: String, text: String) {
        val number = text.trim().toIntOrNull()
        when {
            text.isBlank() -> put(field, "$label is required")
            number == null || number > MAX_COUNT -> put(field, "Enter a whole number up to $MAX_COUNT")
            number <= 0 -> put(field, "$label must be greater than 0")
        }
    }

    /** Only call on a form that passes [validate]. */
    fun toDraft() = EntryDraft(
        value = checkNotNull(parseMoney(value)),
        description = description.trim(),
        date = date,
        movement = when (kind) {
            MovementKind.TRANSACTION -> Movement.Transaction(checkNotNull(accountId), checkNotNull(categoryId))
            MovementKind.TRANSFER -> Movement.Transfer(checkNotNull(fromAccountId), checkNotNull(toAccountId))
        },
        pending = pending,
    )

    /** Only call on a form that passes [validate]. */
    fun toRepeatRule(): RepeatRule? = if (!repeat) null else RepeatRule(
        frequency = checkNotNull(frequency),
        interval = interval.trim().toInt(),
        endAfter = if (infinite) null else endAfter.trim().toInt(),
    )

    companion object {
        private const val MAX_COUNT = 9999

        fun of(transaction: Transaction) = EntryForm(
            kind = MovementKind.TRANSACTION,
            date = transaction.date,
            value = centsToInput(transaction.value),
            description = transaction.description,
            categoryType = transaction.categoryType,
            categoryId = transaction.categoryId,
            accountId = transaction.accountId,
            pending = transaction.pending,
        )

        fun of(transfer: Transfer) = EntryForm(
            kind = MovementKind.TRANSFER,
            date = transfer.date,
            value = centsToInput(transfer.value),
            description = transfer.description,
            toAccountId = transfer.destinationAccountId,
            fromAccountId = transfer.originAccountId,
            pending = transfer.pending,
        )

        /** The next occurrence of [schedule] as a one-off entry, ready to be paid. */
        fun payment(schedule: ScheduledTransaction) = EntryForm(
            kind = schedule.kind,
            date = schedule.nextDate,
            value = centsToInput(schedule.value),
            description = schedule.description,
            categoryType = schedule.categoryType,
            categoryId = schedule.categoryId,
            accountId = schedule.accountId,
            toAccountId = schedule.destinationAccountId,
            fromAccountId = schedule.originAccountId,
        )

        fun of(schedule: ScheduledTransaction) = payment(schedule).copy(
            date = schedule.createdDate,
            repeat = schedule.repeat,
            frequency = schedule.repeatFrequency,
            interval = schedule.repeatInterval?.toString().orEmpty(),
            infinite = schedule.infiniteRepeat == true,
            endAfter = schedule.endAfterRepeats?.toString().orEmpty(),
        )
    }
}
