package com.luisgbm.finance.domain

import com.luisgbm.finance.domain.model.Account
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.EntryType
import com.luisgbm.finance.domain.model.LedgerEntry
import com.luisgbm.finance.domain.model.MovementKind
import com.luisgbm.finance.domain.model.ScheduledTransaction
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

/** How much an account's view takes into account; each step adds to the ones before it. */
enum class LedgerView(val label: String) {
    CLEARED("Cleared"),
    PENDING("Pending"),
    FORECAST("Forecast"),
}

const val FORECAST_DAYS = 30L

/** What an account shows for [view]. Every list is newest first. */
data class AccountLedger(
    val account: Account,
    val view: LedgerView,
    /** The account's balance including everything shown. */
    val total: Long,
    /** Empty unless [view] includes them. */
    val forecast: List<LedgerEntry>,
    val pending: List<LedgerEntry>,
    val cleared: Map<YearMonth, List<LedgerEntry>>,
    val currentMonth: YearMonth,
    /** What the lists have been narrowed down to. [total] always covers everything. */
    val filter: EntryFilter = EntryFilter(),
) {
    val isEmpty: Boolean get() = forecast.isEmpty() && pending.isEmpty() && cleared.isEmpty()

    fun narrow(filter: EntryFilter): AccountLedger = copy(
        forecast = forecast.filter(filter::matches),
        pending = pending.filter(filter::matches),
        cleared = cleared.mapValues { (_, entries) -> entries.filter(filter::matches) }.filterValues { it.isNotEmpty() },
        filter = filter,
    )

    companion object {
        /** [entries] are the account's own, newest first; [schedules] may belong to any account. */
        fun of(
            account: Account,
            entries: List<LedgerEntry>,
            schedules: List<ScheduledTransaction>,
            view: LedgerView,
            now: LocalDateTime,
        ): AccountLedger {
            val (allPending, cleared) = entries.partition { it.pending }
            val pending = if (view >= LedgerView.PENDING) allPending else emptyList()
            val forecast = if (view >= LedgerView.FORECAST) forecast(schedules, account, now) else emptyList()
            return AccountLedger(
                account = account,
                view = view,
                total = account.balance + (pending + forecast).sumOf { it.value * it.type.sign },
                forecast = forecast,
                pending = pending,
                cleared = cleared.groupBy { YearMonth.from(it.date) },
                currentMonth = YearMonth.from(now),
            )
        }

        /** Unpaid occurrences up to the end of the last day, overdue ones included: they are still to be paid. */
        private fun forecast(
            schedules: List<ScheduledTransaction>,
            account: Account,
            now: LocalDateTime,
        ): List<LedgerEntry> {
            val end = now.toLocalDate().plusDays(FORECAST_DAYS).atTime(LocalTime.MAX)
            return schedules.flatMap { schedule ->
                val entry = schedule.asEntryOf(account) ?: return@flatMap emptyList()
                ScheduleCalculator.projectOccurrences(schedule, LocalDateTime.MIN, end).map { entry.copy(date = it) }
            }.sortedByDescending { it.date }
        }

        /** This schedule as it would appear in [account], or null if it doesn't touch it. */
        private fun ScheduledTransaction.asEntryOf(account: Account): LedgerEntry? {
            val type = when (kind) {
                MovementKind.TRANSACTION -> when {
                    accountId != account.id -> return null
                    categoryType == CategoryType.INCOME -> EntryType.INCOME
                    else -> EntryType.EXPENSE
                }
                MovementKind.TRANSFER -> when (account.id) {
                    originAccountId -> EntryType.TRANSFER_EXPENSE
                    destinationAccountId -> EntryType.TRANSFER_INCOME
                    else -> return null
                }
            }
            return LedgerEntry(
                id = id,
                value = if (type == EntryType.TRANSFER_INCOME) receivedValue else value,
                description = description,
                date = nextDate,
                type = type,
                categoryId = categoryId,
                categoryName = categoryName,
                accountId = account.id,
                accountName = account.name,
                counterpartName = when (type) {
                    EntryType.TRANSFER_EXPENSE -> destinationAccountName
                    EntryType.TRANSFER_INCOME -> originAccountName
                    else -> null
                },
                pending = false,
                currency = account.currency,
                otherValue = if (type == EntryType.TRANSFER_INCOME) value else other?.cents,
                otherCurrency = if (type == EntryType.TRANSFER_INCOME) currency else other?.currency,
            )
        }
    }
}
