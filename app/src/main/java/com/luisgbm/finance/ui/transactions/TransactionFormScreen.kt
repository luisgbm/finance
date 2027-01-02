package com.luisgbm.finance.ui.transactions

import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.toRoute
import com.luisgbm.finance.data.repository.AccountRepository
import com.luisgbm.finance.data.repository.CategoryRepository
import com.luisgbm.finance.data.repository.CurrencyRepository
import com.luisgbm.finance.data.repository.LedgerRepository
import com.luisgbm.finance.domain.model.MovementKind
import com.luisgbm.finance.ui.entry.EntryForm
import com.luisgbm.finance.ui.entry.EntryFormScreen
import com.luisgbm.finance.ui.entry.EntryFormViewModel
import com.luisgbm.finance.ui.navigation.EntryFormRoute
import com.luisgbm.finance.ui.navigation.NEW_ID
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDateTime
import javax.inject.Inject

@HiltViewModel
class TransactionFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val ledger: LedgerRepository,
    accounts: AccountRepository,
    categories: CategoryRepository,
    currencies: CurrencyRepository,
    clock: Clock,
) : EntryFormViewModel(accounts, categories, currencies) {
    private val route = savedStateHandle.toRoute<EntryFormRoute>()
    val isNew = route.id == NEW_ID

    init {
        load {
            when {
                isNew -> EntryForm(
                    kind = route.kind,
                    date = LocalDateTime.now(clock),
                    accountId = route.accountId,
                    fromAccountId = route.accountId,
                )
                route.kind == MovementKind.TRANSACTION -> ledger.getTransaction(route.id)?.let(EntryForm::of)
                else -> ledger.getTransfer(route.id)?.let(EntryForm::of)
            }
        }
    }

    override suspend fun persist(form: EntryForm) {
        if (isNew) ledger.create(form.toDraft()) else ledger.update(route.id, form.toDraft())
    }

    fun delete() = submit {
        when (route.kind) {
            MovementKind.TRANSACTION -> ledger.deleteTransaction(route.id)
            MovementKind.TRANSFER -> ledger.deleteTransfer(route.id)
        }
    }
}

@Composable
fun TransactionFormScreen(onBack: () -> Unit, viewModel: TransactionFormViewModel = hiltViewModel()) {
    EntryFormScreen(
        title = { kind ->
            when {
                viewModel.isNew -> "New Transaction"
                kind == MovementKind.TRANSFER -> "Edit Transfer"
                else -> "Edit Transaction"
            }
        },
        viewModel = viewModel,
        onBack = onBack,
        canChangeKind = viewModel.isNew,
        onDelete = if (viewModel.isNew) null else viewModel::delete,
    )
}
