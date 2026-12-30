package com.luisgbm.finance.data.repository

import com.luisgbm.finance.data.local.AccountDao
import com.luisgbm.finance.data.local.AccountEntity
import com.luisgbm.finance.domain.model.Account
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class AccountRepository @Inject constructor(private val dao: AccountDao) {
    val accounts: Flow<List<Account>> = dao.observeAll()

    suspend fun create(name: String): Long = dao.insert(AccountEntity(name = name))

    suspend fun rename(id: Long, name: String) {
        check(dao.update(AccountEntity(id, name)) == 1) { "Account $id not found" }
    }

    /** Also deletes everything recorded or scheduled in the account. */
    suspend fun delete(id: Long) = dao.delete(id)
}
