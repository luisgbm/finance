package com.luisgbm.finance.ui.transactions

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.luisgbm.finance.data.repository.AccountRepository
import com.luisgbm.finance.data.repository.LedgerRepository
import com.luisgbm.finance.domain.formatMoney
import com.luisgbm.finance.domain.model.Account
import com.luisgbm.finance.domain.model.EntryType
import com.luisgbm.finance.domain.model.LedgerEntry
import com.luisgbm.finance.ui.components.EmptyMessage
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.LabeledLines
import com.luisgbm.finance.ui.components.ScreenList
import com.luisgbm.finance.ui.components.display
import com.luisgbm.finance.ui.navigation.LedgerRoute
import com.luisgbm.finance.ui.theme.LocalFinanceColors
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class LedgerUiState(
    val account: Account? = null,
    /** Null until loaded. */
    val entries: List<LedgerEntry>? = null,
)

@HiltViewModel
class LedgerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    accounts: AccountRepository,
    ledger: LedgerRepository,
) : ViewModel() {
    val accountId = savedStateHandle.toRoute<LedgerRoute>().accountId

    val state: StateFlow<LedgerUiState> =
        combine(accounts.accounts, ledger.entries(accountId)) { all, entries ->
            LedgerUiState(all.find { it.id == accountId }, entries)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LedgerUiState())
}

@Composable
fun LedgerScreen(
    onBack: () -> Unit,
    onAdd: (accountId: Long) -> Unit,
    onEdit: (accountId: Long, entry: LedgerEntry) -> Unit,
    viewModel: LedgerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    FinanceScaffold(
        title = state.account?.name.orEmpty(),
        onBack = onBack,
        actions = {
            state.account?.let { account ->
                Surface(shape = CircleShape) {
                    Text(
                        formatMoney(account.balance),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            IconButton(onClick = { onAdd(viewModel.accountId) }) {
                Icon(Icons.Filled.Add, contentDescription = "New transaction")
            }
        },
    ) { padding ->
        ScreenList(padding) {
            if (state.entries?.isEmpty() == true) {
                item { EmptyMessage("No transactions yet. Tap + to add one.") }
            }
            items(state.entries.orEmpty(), key = { it.id }) { entry ->
                EntryCard(entry, onClick = { onEdit(viewModel.accountId, entry) })
            }
        }
    }
}

@Composable
private fun EntryCard(entry: LedgerEntry, onClick: () -> Unit) {
    val colors = LocalFinanceColors.current
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = {
                Text(
                    formatMoney(entry.value),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.amount(entry.type.sign.toLong()),
                )
            },
            supportingContent = {
                LabeledLines(
                    buildList {
                        if (entry.description.isNotEmpty()) add("Description" to entry.description)
                        add(
                            when (entry.type) {
                                EntryType.EXPENSE -> "Category" to "${entry.categoryName} (Expense)"
                                EntryType.INCOME -> "Category" to "${entry.categoryName} (Income)"
                                EntryType.TRANSFER_EXPENSE -> "Transfer to" to entry.counterpartName.orEmpty()
                                EntryType.TRANSFER_INCOME -> "Transfer from" to entry.counterpartName.orEmpty()
                            },
                        )
                        add("Date" to entry.date.display())
                    },
                )
            },
            trailingContent = { Icon(Icons.Filled.Edit, contentDescription = "Edit") },
        )
    }
}
