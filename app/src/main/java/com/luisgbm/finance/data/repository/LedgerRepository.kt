package com.luisgbm.finance.data.repository

import androidx.room.withTransaction
import com.luisgbm.finance.data.local.FinanceDatabase
import com.luisgbm.finance.data.local.LedgerDao
import com.luisgbm.finance.data.local.TransactionEntity
import com.luisgbm.finance.data.local.TransferEntity
import com.luisgbm.finance.domain.model.EntryDraft
import com.luisgbm.finance.domain.model.LedgerEntry
import com.luisgbm.finance.domain.model.Movement
import com.luisgbm.finance.domain.model.Transaction
import com.luisgbm.finance.domain.model.Transfer
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/** Recorded transactions and transfers. */
@Singleton
class LedgerRepository @Inject constructor(
    private val database: FinanceDatabase,
    private val dao: LedgerDao,
) {
    fun entries(accountId: Long): Flow<List<LedgerEntry>> = dao.observeEntries(accountId)

    fun allEntries(): Flow<List<LedgerEntry>> = dao.observeEntries(null)

    suspend fun getTransaction(id: Long): Transaction? = dao.getTransaction(id)

    suspend fun getTransfer(id: Long): Transfer? = dao.getTransfer(id)

    /** Joins the caller's database transaction if there is one. */
    suspend fun create(draft: EntryDraft): Long = database.withTransaction {
        val id = dao.nextId()
        when (val movement = draft.movement) {
            is Movement.Transaction -> dao.insert(draft.toTransaction(id, movement))
            is Movement.Transfer -> dao.insert(draft.toTransfer(id, movement))
        }
        id
    }

    /** Updates the transaction or transfer [id]; the draft must be of the same kind. */
    suspend fun update(id: Long, draft: EntryDraft) {
        val updated = when (val movement = draft.movement) {
            is Movement.Transaction -> dao.update(draft.toTransaction(id, movement))
            is Movement.Transfer -> dao.update(draft.toTransfer(id, movement))
        }
        check(updated == 1) { "Ledger entry $id not found" }
    }

    suspend fun deleteTransaction(id: Long) = dao.deleteTransaction(id)

    suspend fun deleteTransfer(id: Long) = dao.deleteTransfer(id)

    private fun EntryDraft.toTransaction(id: Long, movement: Movement.Transaction) =
        TransactionEntity(
            id, value, description, date, movement.accountId, movement.categoryId, pending,
            originalValue = movement.original?.cents,
            originalCurrency = movement.original?.currency,
            exchangeRate = exchangeRate,
        )

    private fun EntryDraft.toTransfer(id: Long, movement: Movement.Transfer): TransferEntity {
        require(movement.originAccountId != movement.destinationAccountId) { "Transfer to the same account" }
        return TransferEntity(
            id, movement.originAccountId, movement.destinationAccountId, value, description, date, pending,
            destinationValue = movement.destinationValue,
            exchangeRate = exchangeRate,
        )
    }
}
