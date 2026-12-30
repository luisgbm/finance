package com.luisgbm.finance.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.RepeatFrequency
import com.luisgbm.finance.domain.model.MovementKind
import java.time.LocalDateTime

@Entity(tableName = "account_groups")
data class AccountGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val position: Int,
)

@Entity(
    tableName = "accounts",
    foreignKeys = [
        ForeignKey(AccountGroupEntity::class, ["id"], ["group_id"], onDelete = ForeignKey.SET_NULL),
    ],
)
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "group_id", index = true) val groupId: Long?,
    /** Order among all accounts. Ties, as in data from before accounts could be ordered, go by name. */
    @ColumnInfo(defaultValue = "0") val position: Int,
    /** What was in the account before its first entry; negative for a debt. */
    @ColumnInfo(name = "opening_balance", defaultValue = "0") val openingBalance: Long,
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "categorytype") val type: CategoryType,
    val name: String,
)

/** Id source shared by transactions and transfers, so an id is unique across both. */
@Entity(tableName = "seq_tx_tr")
data class LedgerSequenceEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0)

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(AccountEntity::class, ["id"], ["account"], onDelete = ForeignKey.CASCADE),
        ForeignKey(CategoryEntity::class, ["id"], ["category"], onDelete = ForeignKey.CASCADE),
    ],
)
data class TransactionEntity(
    @PrimaryKey val id: Long,
    val value: Long,
    val description: String,
    val date: LocalDateTime,
    @ColumnInfo(name = "account", index = true) val accountId: Long,
    @ColumnInfo(name = "category", index = true) val categoryId: Long,
    @ColumnInfo(defaultValue = "0") val pending: Boolean,
)

@Entity(
    tableName = "transfers",
    foreignKeys = [
        ForeignKey(AccountEntity::class, ["id"], ["origin_account"], onDelete = ForeignKey.CASCADE),
        ForeignKey(AccountEntity::class, ["id"], ["destination_account"], onDelete = ForeignKey.CASCADE),
    ],
)
data class TransferEntity(
    @PrimaryKey val id: Long,
    @ColumnInfo(name = "origin_account", index = true) val originAccountId: Long,
    @ColumnInfo(name = "destination_account", index = true) val destinationAccountId: Long,
    val value: Long,
    val description: String,
    val date: LocalDateTime,
    @ColumnInfo(defaultValue = "0") val pending: Boolean,
)

@Entity(
    tableName = "scheduled_transactions",
    foreignKeys = [
        ForeignKey(AccountEntity::class, ["id"], ["account_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(CategoryEntity::class, ["id"], ["category_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(AccountEntity::class, ["id"], ["origin_account_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(AccountEntity::class, ["id"], ["destination_account_id"], onDelete = ForeignKey.CASCADE),
    ],
)
data class ScheduledTransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: MovementKind,
    val value: Long,
    val description: String,
    @ColumnInfo(name = "created_date") val createdDate: LocalDateTime,
    @ColumnInfo(name = "account_id", index = true) val accountId: Long?,
    @ColumnInfo(name = "category_id", index = true) val categoryId: Long?,
    @ColumnInfo(name = "origin_account_id", index = true) val originAccountId: Long?,
    @ColumnInfo(name = "destination_account_id", index = true) val destinationAccountId: Long?,
    val repeat: Boolean,
    @ColumnInfo(name = "repeat_freq") val repeatFrequency: RepeatFrequency?,
    @ColumnInfo(name = "repeat_interval") val repeatInterval: Int?,
    @ColumnInfo(name = "infinite_repeat") val infiniteRepeat: Boolean?,
    @ColumnInfo(name = "end_after_repeats") val endAfterRepeats: Int?,
    @ColumnInfo(name = "current_repeat_count") val currentRepeatCount: Int?,
    @ColumnInfo(name = "next_date") val nextDate: LocalDateTime,
)
