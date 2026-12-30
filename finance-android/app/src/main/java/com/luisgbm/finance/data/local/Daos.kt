package com.luisgbm.finance.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.luisgbm.finance.domain.AccountArrangement
import com.luisgbm.finance.domain.model.Account
import com.luisgbm.finance.domain.model.AccountGroup
import com.luisgbm.finance.domain.model.Category
import com.luisgbm.finance.domain.model.LedgerEntry
import com.luisgbm.finance.domain.model.ScheduledTransaction
import com.luisgbm.finance.domain.model.Transaction as TransactionModel
import com.luisgbm.finance.domain.model.Transfer
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    /** Balances are never stored: opening balance + income - expenses - transfers out + transfers in, without pending ones. */
    @Query(
        """
        SELECT a.id, a.name, a.group_id AS groupId, a.opening_balance AS openingBalance,
            a.opening_balance
            + COALESCE((SELECT SUM(CASE c.categorytype WHEN 'income' THEN t.value ELSE -t.value END)
                FROM transactions t JOIN categories c ON c.id = t.category WHERE t.account = a.id AND NOT t.pending), 0)
            - COALESCE((SELECT SUM(value) FROM transfers WHERE origin_account = a.id AND NOT pending), 0)
            + COALESCE((SELECT SUM(value) FROM transfers WHERE destination_account = a.id AND NOT pending), 0) AS balance
        FROM accounts a
        ORDER BY a.position, a.name COLLATE NOCASE, a.id
        """
    )
    fun observeAll(): Flow<List<Account>>

    @Query("SELECT id, name FROM account_groups ORDER BY position, id")
    fun observeGroups(): Flow<List<AccountGroup>>

    /** Adds an ungrouped account after all others. */
    @Query(
        """
        INSERT INTO accounts (name, opening_balance, position)
        VALUES (:name, :openingBalance, (SELECT COALESCE(MAX(position), 0) + 1 FROM accounts))
        """
    )
    suspend fun insert(name: String, openingBalance: Long): Long

    /** Leaves its place among the other accounts alone. */
    @Query("UPDATE accounts SET name = :name, opening_balance = :openingBalance WHERE id = :id")
    suspend fun update(id: Long, name: String, openingBalance: Long): Int

    @Query("DELETE FROM accounts WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("INSERT INTO account_groups (name, position) VALUES (:name, (SELECT COALESCE(MAX(position), 0) + 1 FROM account_groups))")
    suspend fun insertGroup(name: String): Long

    @Query("UPDATE account_groups SET name = :name WHERE id = :id")
    suspend fun renameGroup(id: Long, name: String): Int

    @Query("DELETE FROM account_groups WHERE id = :id")
    suspend fun deleteGroup(id: Long)

    @Query("UPDATE accounts SET group_id = :groupId, position = :position WHERE id = :id")
    suspend fun place(id: Long, groupId: Long?, position: Int)

    @Query("UPDATE account_groups SET position = :position WHERE id = :id")
    suspend fun placeGroup(id: Long, position: Int)

    @Transaction
    suspend fun arrange(arrangement: AccountArrangement) {
        arrangement.sections.mapNotNull { it.group }.forEachIndexed { index, group -> placeGroup(group.id, index + 1) }
        arrangement.sections.flatMap { section -> section.accounts.map { it.id to section.group?.id } }
            .forEachIndexed { index, (id, groupId) -> place(id, groupId, index + 1) }
    }
}

@Dao
interface CategoryDao {
    @Query("SELECT id, categorytype AS type, name FROM categories ORDER BY name COLLATE NOCASE, id")
    fun observeAll(): Flow<List<Category>>

    @Insert
    suspend fun insert(category: CategoryEntity): Long

    @Update
    suspend fun update(category: CategoryEntity): Int

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface LedgerDao {
    /** Transactions and both legs of transfers, as seen from each account they touch. */
    @Query(
        """
        SELECT t.id AS id, t.value AS value, t.description AS description, t.date AS date,
            c.categorytype AS type, c.id AS categoryId, c.name AS categoryName,
            a.id AS accountId, a.name AS accountName, NULL AS counterpartName,
            t.pending AS pending
        FROM transactions t
        JOIN categories c ON c.id = t.category
        JOIN accounts a ON a.id = t.account
        WHERE :accountId IS NULL OR t.account = :accountId
        UNION ALL
        SELECT tr.id, tr.value, tr.description, tr.date, 'transfer_expense', NULL, NULL, o.id, o.name, d.name,
            tr.pending
        FROM transfers tr
        JOIN accounts o ON o.id = tr.origin_account
        JOIN accounts d ON d.id = tr.destination_account
        WHERE :accountId IS NULL OR tr.origin_account = :accountId
        UNION ALL
        SELECT tr.id, tr.value, tr.description, tr.date, 'transfer_income', NULL, NULL, d.id, d.name, o.name,
            tr.pending
        FROM transfers tr
        JOIN accounts o ON o.id = tr.origin_account
        JOIN accounts d ON d.id = tr.destination_account
        WHERE :accountId IS NULL OR tr.destination_account = :accountId
        ORDER BY date DESC, id DESC
        """
    )
    fun observeEntries(accountId: Long?): Flow<List<LedgerEntry>>

    @Query(
        """
        SELECT t.id, t.value, t.description, t.date, t.account AS accountId, t.category AS categoryId,
            c.categorytype AS categoryType, t.pending
        FROM transactions t JOIN categories c ON c.id = t.category
        WHERE t.id = :id
        """
    )
    suspend fun getTransaction(id: Long): TransactionModel?

    @Query(
        """
        SELECT id, value, description, date, origin_account AS originAccountId,
            destination_account AS destinationAccountId, pending
        FROM transfers WHERE id = :id
        """
    )
    suspend fun getTransfer(id: Long): Transfer?

    @Insert
    suspend fun nextId(sequence: LedgerSequenceEntity = LedgerSequenceEntity()): Long

    @Insert
    suspend fun insert(transaction: TransactionEntity)

    @Insert
    suspend fun insert(transfer: TransferEntity)

    @Update
    suspend fun update(transaction: TransactionEntity): Int

    @Update
    suspend fun update(transfer: TransferEntity): Int

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteTransaction(id: Long)

    @Query("DELETE FROM transfers WHERE id = :id")
    suspend fun deleteTransfer(id: Long)
}

@Dao
interface ScheduledTransactionDao {
    @Query(
        """
        SELECT s.id, s.kind, s.value, s.description, s.created_date AS createdDate,
            s.account_id AS accountId, a.name AS accountName,
            s.category_id AS categoryId, c.categorytype AS categoryType, c.name AS categoryName,
            s.origin_account_id AS originAccountId, o.name AS originAccountName,
            s.destination_account_id AS destinationAccountId, d.name AS destinationAccountName,
            s.repeat, s.repeat_freq AS repeatFrequency, s.repeat_interval AS repeatInterval,
            s.infinite_repeat AS infiniteRepeat, s.end_after_repeats AS endAfterRepeats,
            s.current_repeat_count AS currentRepeatCount, s.next_date AS nextDate
        FROM scheduled_transactions s
        LEFT JOIN accounts a ON a.id = s.account_id
        LEFT JOIN categories c ON c.id = s.category_id
        LEFT JOIN accounts o ON o.id = s.origin_account_id
        LEFT JOIN accounts d ON d.id = s.destination_account_id
        ORDER BY s.next_date, s.id
        """
    )
    fun observeAll(): Flow<List<ScheduledTransaction>>

    @Query("SELECT * FROM scheduled_transactions WHERE id = :id")
    suspend fun get(id: Long): ScheduledTransactionEntity?

    @Insert
    suspend fun insert(schedule: ScheduledTransactionEntity): Long

    @Update
    suspend fun update(schedule: ScheduledTransactionEntity): Int

    @Query("DELETE FROM scheduled_transactions WHERE id = :id")
    suspend fun delete(id: Long)
}
