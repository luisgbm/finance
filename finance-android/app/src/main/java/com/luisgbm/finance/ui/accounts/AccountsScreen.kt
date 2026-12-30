package com.luisgbm.finance.ui.accounts

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.luisgbm.finance.data.repository.AccountRepository
import com.luisgbm.finance.domain.formatMoney
import com.luisgbm.finance.domain.model.Account
import com.luisgbm.finance.ui.components.EmptyMessage
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.ScreenList
import com.luisgbm.finance.ui.theme.LocalFinanceColors
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class AccountsViewModel @Inject constructor(repository: AccountRepository) : ViewModel() {
    /** Null until loaded. */
    val accounts: StateFlow<List<Account>?> =
        repository.accounts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun AccountsScreen(
    onOpen: (Long) -> Unit,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    viewModel: AccountsViewModel = hiltViewModel(),
) {
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    FinanceScaffold(
        title = "Accounts",
        actions = {
            IconButton(onClick = onAdd) { Icon(Icons.Filled.Add, contentDescription = "New account") }
        },
    ) { padding ->
        ScreenList(padding) {
            if (accounts?.isEmpty() == true) {
                item { EmptyMessage("No accounts yet. Tap + to add your first one.") }
            }
            items(accounts.orEmpty(), key = { it.id }) { account ->
                AccountCard(account, onOpen = { onOpen(account.id) }, onEdit = { onEdit(account.id) })
            }
        }
    }
}

@Composable
private fun AccountCard(account: Account, onOpen: () -> Unit, onEdit: () -> Unit) {
    OutlinedCard(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = { Text(account.name, style = MaterialTheme.typography.titleLarge) },
            supportingContent = {
                Row {
                    Text("Balance: ")
                    Text(formatMoney(account.balance), color = LocalFinanceColors.current.amount(account.balance))
                }
            },
            trailingContent = {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit ${account.name}")
                }
            },
        )
    }
}
