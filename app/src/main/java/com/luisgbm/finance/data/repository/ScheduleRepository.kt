package com.luisgbm.finance.data.repository

import androidx.room.withTransaction
import com.luisgbm.finance.data.local.FinanceDatabase
import com.luisgbm.finance.data.local.ScheduledTransactionDao
import com.luisgbm.finance.data.local.ScheduledTransactionEntity
import com.luisgbm.finance.domain.ScheduleCalculator
import com.luisgbm.finance.domain.model.EntryDraft
import com.luisgbm.finance.domain.model.Movement
import com.luisgbm.finance.domain.model.MovementKind
import com.luisgbm.finance.domain.model.RepeatRule
import com.luisgbm.finance.domain.model.ScheduledTransaction
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class ScheduleRepository @Inject constructor(
    private val database: FinanceDatabase,
    private val dao: ScheduledTransactionDao,
    private val ledger: LedgerRepository,
) {
    /** Ordered by next due date. */
    val schedules: Flow<List<ScheduledTransaction>> = dao.observeAll()

    suspend fun create(draft: EntryDraft, rule: RepeatRule?): Long = dao.insert(newEntity(0, draft, rule))

    /**
     * Replaces the schedule. Occurrences already paid or skipped still count, unless its first date, frequency or interval
     * changes: then its dates are different ones, and it starts over. If it no longer repeats, only the next
     * occurrence is left.
     */
    suspend fun update(id: Long, draft: EntryDraft, rule: RepeatRule?) = database.withTransaction {
        val old = checkNotNull(dao.get(id)) { "Schedule $id not found" }
        val new = newEntity(id, draft, rule)
        val updated = when {
            !old.repeat || new.createdDate != old.createdDate -> new
            rule == null -> new.copy(createdDate = old.nextDate, nextDate = old.nextDate)
            rule.frequency != old.repeatFrequency || rule.interval != old.repeatInterval -> new
            else -> {
                val paid = old.currentRepeatCount ?: 0
                require(rule.endAfter == null || rule.endAfter > paid) { "Nothing would be left of schedule $id" }
                new.copy(currentRepeatCount = paid, nextDate = old.nextDate)
            }
        }
        dao.update(updated)
        Unit
    }

    suspend fun delete(id: Long) = dao.delete(id)

    /**
     * Records [payment] in the ledger and advances the schedule to its next occurrence, or removes it
     * if none are left. Both happen in one database transaction so an occurrence can't be paid twice.
     */
    suspend fun pay(id: Long, payment: EntryDraft) = database.withTransaction {
        val schedule = checkNotNull(dao.get(id)) { "Schedule $id not found" }
        require((schedule.kind == MovementKind.TRANSFER) == (payment.movement is Movement.Transfer)) {
            "Payment does not match the kind of schedule $id"
        }
        ledger.create(payment)
        advance(schedule)
    }

    /**
     * Like [pay], but records nothing. Does nothing if the next occurrence is no longer the one on [date], so
     * that a double tap can't skip two.
     */
    suspend fun skip(id: Long, date: LocalDateTime) = database.withTransaction {
        val schedule = dao.get(id)
        if (schedule?.nextDate == date) advance(schedule)
    }

    private suspend fun advance(schedule: ScheduledTransactionEntity) {
        val next = schedule.advanced()
        if (next == null) dao.delete(schedule.id) else dao.update(next)
    }

    private fun ScheduledTransactionEntity.advanced(): ScheduledTransactionEntity? {
        if (!repeat) return null
        val count = checkNotNull(currentRepeatCount) + 1
        if (infiniteRepeat != true && count >= checkNotNull(endAfterRepeats)) return null
        return copy(
            currentRepeatCount = count,
            nextDate = ScheduleCalculator.occurrence(
                createdDate, checkNotNull(repeatFrequency), checkNotNull(repeatInterval), count,
            ),
        )
    }

    private fun newEntity(id: Long, draft: EntryDraft, rule: RepeatRule?): ScheduledTransactionEntity {
        val transaction = draft.movement as? Movement.Transaction
        val transfer = draft.movement as? Movement.Transfer
        require(transfer == null || transfer.originAccountId != transfer.destinationAccountId) {
            "Transfer to the same account"
        }
        return ScheduledTransactionEntity(
            id = id,
            kind = if (transfer != null) MovementKind.TRANSFER else MovementKind.TRANSACTION,
            value = draft.value,
            description = draft.description,
            createdDate = draft.date,
            accountId = transaction?.accountId,
            categoryId = transaction?.categoryId,
            originAccountId = transfer?.originAccountId,
            destinationAccountId = transfer?.destinationAccountId,
            repeat = rule != null,
            repeatFrequency = rule?.frequency,
            repeatInterval = rule?.interval,
            infiniteRepeat = rule?.let { it.endAfter == null },
            endAfterRepeats = rule?.endAfter,
            currentRepeatCount = rule?.let { 0 },
            nextDate = draft.date,
            originalValue = transaction?.original?.cents,
            originalCurrency = transaction?.original?.currency,
            destinationValue = transfer?.destinationValue,
            exchangeRate = draft.exchangeRate,
        )
    }
}
