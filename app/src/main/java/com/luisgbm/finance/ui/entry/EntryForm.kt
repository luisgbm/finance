package com.luisgbm.finance.ui.entry

import com.luisgbm.finance.domain.CurrencyPair
import com.luisgbm.finance.domain.Money
import com.luisgbm.finance.domain.centsToInput
import com.luisgbm.finance.domain.exchange
import com.luisgbm.finance.domain.model.Account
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
import com.luisgbm.finance.domain.parseRate
import com.luisgbm.finance.domain.rateToInput
import java.time.LocalDateTime

enum class EntryField { VALUE, RATE, CONVERTED, TYPE, CATEGORY, ACCOUNT, TO, FROM, FREQUENCY, INTERVAL, END_AFTER }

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
    /** For transactions: a currency other than the account's, or null to use the account's. */
    val currency: String? = null,
    /** Set while the amount has to be exchanged; the next three fields only matter then. */
    val exchange: CurrencyPair? = null,
    val rate: String = "",
    /** [value] in the currency exchanged to. */
    val converted: String = "",
    /** The user gave [converted], so [rate] follows from the two amounts instead of the other way around. */
    val isConvertedGiven: Boolean = false,
    /** The schedule being edited, as it was saved. */
    val saved: ScheduledTransaction? = null,
) {
    /** Occurrences of the schedule being edited that have been paid or skipped. */
    private val paid: Int get() = saved?.currentRepeatCount ?: 0

    /** Saving would forget the payments already made, because the schedule's dates change. */
    val startsOver: Boolean
        get() = saved != null && paid > 0 && repeat && (
            date != saved.createdDate || frequency != saved.repeatFrequency ||
                interval.trim().toIntOrNull() != saved.repeatInterval
            )

    fun withValue(value: String): EntryForm = copy(value = value).balanced()

    fun withRate(rate: String): EntryForm = copy(rate = rate, isConvertedGiven = false).balanced()

    fun withConverted(converted: String): EntryForm = copy(converted = converted, isConvertedGiven = true).balanced()

    /** Works out whichever of the rate and the converted amount the user hasn't given, if it can be. */
    private fun balanced(): EntryForm {
        val to = exchange?.to ?: return this
        val cents = parseMoney(value)?.takeIf { it > 0 } ?: return this
        if (isConvertedGiven) {
            val given = parseMoney(converted)?.takeIf { it > 0 } ?: return this
            return copy(rate = rateToInput(given / cents.toDouble()))
        }
        val rate = parseRate(rate) ?: return this
        return copy(converted = centsToInput(exchange(cents, rate, to)))
    }

    /** What has to be exchanged given the currencies of [accounts], or null if nothing. */
    private fun exchangeIn(accounts: List<Account>): CurrencyPair? {
        fun currencyOf(id: Long?) = accounts.find { it.id == id }?.currency
        val (from, to) = when (kind) {
            MovementKind.TRANSACTION -> currencyOf(accountId).let { (currency ?: it) to it }
            MovementKind.TRANSFER -> currencyOf(fromAccountId) to currencyOf(toAccountId)
        }
        return if (from == null || to == null || from == to) null else CurrencyPair(from, to)
    }

    /** Brings [exchange] up to date. A rate for other currencies is of no use, so it is cleared. */
    fun updatedFor(accounts: List<Account>): EntryForm {
        val new = exchangeIn(accounts)
        if (new == exchange) return this
        return copy(exchange = new, rate = "", converted = "", isConvertedGiven = false)
    }

    /** For a form that has just been filled in with what was saved, which is kept. */
    fun openedFor(accounts: List<Account>): EntryForm {
        val exchange = exchangeIn(accounts)
        // The account may have been given the currency the transaction was made in.
        val counted = if (exchange == null && currency != null) converted else value
        return copy(exchange = exchange, value = counted, currency = currency.takeIf { exchange != null })
    }

    fun validate(): Map<EntryField, String> = buildMap {
        val cents = parseMoney(value)
        when {
            value.isBlank() -> put(EntryField.VALUE, "Value is required")
            cents == null -> put(EntryField.VALUE, "Enter a valid value")
            cents <= 0 -> put(EntryField.VALUE, "Value must be greater than 0")
        }
        if (exchange != null) {
            if (parseRate(rate) == null) put(EntryField.RATE, "Enter a valid exchange rate")
            val convertedCents = parseMoney(converted)
            when {
                convertedCents == null -> put(EntryField.CONVERTED, "Enter a valid value")
                convertedCents <= 0 -> put(EntryField.CONVERTED, "Value must be greater than 0")
            }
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
            if (!infinite) {
                validateCount(EntryField.END_AFTER, "End After Repetitions", endAfter)
                val total = endAfter.trim().toIntOrNull()
                if (total != null && total in 1..paid && !startsOver) {
                    put(EntryField.END_AFTER, "Must be more than the $paid already paid or skipped")
                }
            }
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
    fun toDraft(): EntryDraft {
        val entered = checkNotNull(parseMoney(value))
        val exchanged = exchange?.let { checkNotNull(parseMoney(converted)) }
        return EntryDraft(
            value = if (kind == MovementKind.TRANSACTION) exchanged ?: entered else entered,
            description = description.trim(),
            date = date,
            movement = when (kind) {
                MovementKind.TRANSACTION -> Movement.Transaction(
                    checkNotNull(accountId), checkNotNull(categoryId), original = exchange?.let { Money(entered, it.from) },
                )
                MovementKind.TRANSFER -> Movement.Transfer(
                    checkNotNull(fromAccountId), checkNotNull(toAccountId), destinationValue = exchanged,
                )
            },
            pending = pending,
            exchangeRate = exchange?.let { checkNotNull(parseRate(rate)) },
        )
    }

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
            value = centsToInput(transaction.originalValue ?: transaction.value),
            currency = transaction.originalCurrency,
            rate = rateToInput(transaction.exchangeRate ?: 1.0),
            converted = centsToInput(transaction.value),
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
            rate = rateToInput(transfer.exchangeRate ?: 1.0),
            converted = centsToInput(transfer.destinationValue ?: transfer.value),
            description = transfer.description,
            toAccountId = transfer.destinationAccountId,
            fromAccountId = transfer.originAccountId,
            pending = transfer.pending,
        )

        /** The next occurrence of [schedule] as a one-off entry, ready to be paid. */
        fun payment(schedule: ScheduledTransaction) = EntryForm(
            kind = schedule.kind,
            date = schedule.nextDate,
            value = centsToInput(schedule.originalValue ?: schedule.value),
            currency = schedule.originalCurrency,
            rate = rateToInput(schedule.exchangeRate ?: 1.0),
            converted = centsToInput(schedule.receivedValue),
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
            saved = schedule,
        )
    }
}
