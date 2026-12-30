package com.luisgbm.finance.data.repository

import com.luisgbm.finance.data.local.AccountDao
import com.luisgbm.finance.domain.AccountArrangement
import com.luisgbm.finance.domain.model.Account
import com.luisgbm.finance.domain.model.AccountGroup
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Accounts and the groups they are arranged in. */
@Singleton
class AccountRepository @Inject constructor(private val dao: AccountDao) {
    /** In the user's order. */
    val accounts: Flow<List<Account>> = dao.observeAll()

    val groups: Flow<List<AccountGroup>> = dao.observeGroups()

    val arrangement: Flow<AccountArrangement> = combine(groups, accounts, AccountArrangement::of)

    suspend fun create(name: String, openingBalance: Long = 0): Long = dao.insert(name, openingBalance)

    suspend fun update(id: Long, name: String, openingBalance: Long) {
        check(dao.update(id, name, openingBalance) == 1) { "Account $id not found" }
    }

    /** Also deletes everything recorded or scheduled in the account. */
    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun createGroup(name: String): Long = dao.insertGroup(name)

    suspend fun renameGroup(id: Long, name: String) {
        check(dao.renameGroup(id, name) == 1) { "Group $id not found" }
    }

    /** Its accounts are kept, outside any group. */
    suspend fun deleteGroup(id: Long) = dao.deleteGroup(id)

    suspend fun arrange(arrangement: AccountArrangement) = dao.arrange(arrangement)
}
