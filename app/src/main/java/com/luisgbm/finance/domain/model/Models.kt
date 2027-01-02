package com.luisgbm.finance.domain.model

import androidx.annotation.Keep
import com.luisgbm.finance.domain.DEFAULT_CURRENCY
import com.luisgbm.finance.domain.Money
import java.time.LocalDateTime

/** [Keep]: navigation looks up enum route arguments by class name. */
@Keep
enum class CategoryType(val label: String) {
    EXPENSE("Expense"),
    INCOME("Income"),
}

/** How a ledger row affects the account it is shown in. */
enum class EntryType(val isTransfer: Boolean, val sign: Int) {
    EXPENSE(false, -1),
    INCOME(false, 1),
    TRANSFER_EXPENSE(true, -1),
    TRANSFER_INCOME(true, 1),
}

fun CategoryType.toEntryType(): EntryType = when (this) {
    CategoryType.EXPENSE -> EntryType.EXPENSE
    CategoryType.INCOME -> EntryType.INCOME
}

@Keep
enum class MovementKind { TRANSACTION, TRANSFER }

enum class RepeatFrequency(val label: String) {
    DAYS("Days"),
    WEEKS("Weeks"),
    MONTHS("Months"),
    YEARS("Years"),
}

/** All money in the app is integer cents, in the currency of the account it is in. */
data class Account(
    val id: Long,
    val name: String,
    /** Includes [openingBalance]. */
    val balance: Long,
    val groupId: Long? = null,
    val openingBalance: Long = 0,
    val currency: String = DEFAULT_CURRENCY,
)

data class AccountGroup(val id: Long, val name: String)

data class Category(val id: Long, val type: CategoryType, val name: String)

/**
 * A row of an account's ledger: a transaction, or one leg of a transfer. A transfer between two
 * accounts yields two entries with the same [id], one per account.
 */
data class LedgerEntry(
    val id: Long,
    val value: Long,
    val description: String,
    val date: LocalDateTime,
    val type: EntryType,
    val categoryId: Long?,
    val categoryName: String?,
    val accountId: Long,
    val accountName: String,
    /** For transfers, the account at the other end. */
    val counterpartName: String?,
    /** Recorded, but not counted in balances or reports until it is cleared. */
    val pending: Boolean,
    /** The account's. */
    val currency: String = DEFAULT_CURRENCY,
    /**
     * Set if currencies were exchanged. For a transaction, what was paid or received in the other currency;
     * for a transfer, the amount at the other end.
     */
    val otherValue: Long? = null,
    val otherCurrency: String? = null,
) {
    /** Null unless it is in a currency other than the account's. */
    val other: Money? get() = if (otherValue == null || otherCurrency == null || otherCurrency == currency) null else Money(otherValue, otherCurrency)
}

data class Transaction(
    val id: Long,
    val value: Long,
    val description: String,
    val date: LocalDateTime,
    val accountId: Long,
    val categoryId: Long,
    val categoryType: CategoryType,
    val pending: Boolean,
    val originalValue: Long?,
    val originalCurrency: String?,
    val exchangeRate: Double?,
)

data class Transfer(
    val id: Long,
    val value: Long,
    val description: String,
    val date: LocalDateTime,
    val originAccountId: Long,
    val destinationAccountId: Long,
    val pending: Boolean,
    val destinationValue: Long?,
    val exchangeRate: Double?,
)

data class ScheduledTransaction(
    val id: Long,
    val kind: MovementKind,
    val value: Long,
    val description: String,
    /** Date of the first occurrence; later ones are computed from it. */
    val createdDate: LocalDateTime,
    val accountId: Long?,
    val accountName: String?,
    val categoryId: Long?,
    val categoryType: CategoryType?,
    val categoryName: String?,
    val originAccountId: Long?,
    val originAccountName: String?,
    val destinationAccountId: Long?,
    val destinationAccountName: String?,
    val repeat: Boolean,
    val repeatFrequency: RepeatFrequency?,
    val repeatInterval: Int?,
    val infiniteRepeat: Boolean?,
    val endAfterRepeats: Int?,
    /** Occurrences already paid or skipped. */
    val currentRepeatCount: Int?,
    val nextDate: LocalDateTime,
    /** That of the account, or of the one a transfer comes from. */
    val currency: String = DEFAULT_CURRENCY,
    val destinationCurrency: String? = null,
    val originalValue: Long? = null,
    val originalCurrency: String? = null,
    val destinationValue: Long? = null,
    val exchangeRate: Double? = null,
) {
    /** Nothing is left of it after the next occurrence. */
    val isLast: Boolean
        get() = !repeat || (infiniteRepeat != true && (currentRepeatCount ?: 0) + 1 >= (endAfterRepeats ?: 0))

    /** What a transfer adds to the account it goes to, in that account's currency. */
    val receivedValue: Long get() = destinationValue ?: value

    /** The amount in the other currency, if there is one: see [LedgerEntry.otherValue]. */
    val other: Money? get() = when (kind) {
        MovementKind.TRANSACTION -> originalCurrency?.let { Money(originalValue ?: value, it) }
        MovementKind.TRANSFER -> destinationCurrency?.let { Money(receivedValue, it) }
    }?.takeIf { it.currency != currency }
}

/** What a transaction or transfer moves, independent of whether it is being saved, scheduled or paid. */
sealed interface Movement {
    /** [original] is the amount in the currency it was made in, if that isn't the account's. */
    data class Transaction(val accountId: Long, val categoryId: Long, val original: Money? = null) : Movement

    /** [destinationValue] is what arrives, if the accounts have different currencies. */
    data class Transfer(
        val originAccountId: Long,
        val destinationAccountId: Long,
        val destinationValue: Long? = null,
    ) : Movement
}

data class EntryDraft(
    /** In the currency of the account, or of the one a transfer comes from. */
    val value: Long,
    val description: String,
    val date: LocalDateTime,
    val movement: Movement,
    /** Has no meaning for schedules. */
    val pending: Boolean = false,
    /** From the original currency to the account's, or from a transfer's origin to its destination. */
    val exchangeRate: Double? = null,
)

data class RepeatRule(
    val frequency: RepeatFrequency,
    val interval: Int,
    /** Total number of occurrences, or null to repeat forever. */
    val endAfter: Int?,
)
