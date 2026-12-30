package com.luisgbm.finance.domain.model

import androidx.annotation.Keep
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

@Keep
enum class MovementKind { TRANSACTION, TRANSFER }

enum class RepeatFrequency(val label: String) {
    DAYS("Days"),
    WEEKS("Weeks"),
    MONTHS("Months"),
    YEARS("Years"),
}

/** All money in the app is integer cents. */
data class Account(
    val id: Long,
    val name: String,
    /** Includes [openingBalance]. */
    val balance: Long,
    val groupId: Long? = null,
    val openingBalance: Long = 0,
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
)

data class Transaction(
    val id: Long,
    val value: Long,
    val description: String,
    val date: LocalDateTime,
    val accountId: Long,
    val categoryId: Long,
    val categoryType: CategoryType,
    val pending: Boolean,
)

data class Transfer(
    val id: Long,
    val value: Long,
    val description: String,
    val date: LocalDateTime,
    val originAccountId: Long,
    val destinationAccountId: Long,
    val pending: Boolean,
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
    /** Occurrences already paid. */
    val currentRepeatCount: Int?,
    val nextDate: LocalDateTime,
)

/** What a transaction or transfer moves, independent of whether it is being saved, scheduled or paid. */
sealed interface Movement {
    data class Transaction(val accountId: Long, val categoryId: Long) : Movement
    data class Transfer(val originAccountId: Long, val destinationAccountId: Long) : Movement
}

data class EntryDraft(
    val value: Long,
    val description: String,
    val date: LocalDateTime,
    val movement: Movement,
    /** Has no meaning for schedules. */
    val pending: Boolean = false,
)

data class RepeatRule(
    val frequency: RepeatFrequency,
    val interval: Int,
    /** Total number of occurrences, or null to repeat forever. */
    val endAfter: Int?,
)
