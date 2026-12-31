package com.luisgbm.finance.ui.accounts

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.luisgbm.finance.data.repository.AccountRepository
import com.luisgbm.finance.domain.AccountArrangement
import com.luisgbm.finance.domain.AccountSection
import com.luisgbm.finance.domain.CurrencyRates
import com.luisgbm.finance.domain.Money
import com.luisgbm.finance.domain.formatMoney
import com.luisgbm.finance.domain.model.Account
import com.luisgbm.finance.ui.components.EmptyMessage
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.ScreenList
import com.luisgbm.finance.ui.theme.LocalFinanceColors
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class AccountsViewModel @Inject constructor(private val repository: AccountRepository) : ViewModel() {
    /** Null until loaded. */
    val arrangement: StateFlow<AccountArrangement?> =
        repository.arrangement.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun arrange(arrangement: AccountArrangement) {
        viewModelScope.launch {
            try {
                repository.arrange(arrangement)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Finance", "Could not save the order of accounts", e)
            }
        }
    }
}

@Composable
fun AccountsScreen(
    onOpen: (Long) -> Unit,
    onAddAccount: () -> Unit,
    onAddGroup: () -> Unit,
    onEditAccount: (Long) -> Unit,
    onEditGroup: (Long) -> Unit,
    viewModel: AccountsViewModel = hiltViewModel(),
) {
    val arrangement by viewModel.arrangement.collectAsStateWithLifecycle()
    var wantsEditing by rememberSaveable { mutableStateOf(false) }
    val current = arrangement
    // There is nothing to edit once the last account and group are gone.
    val editing = wantsEditing && current?.isEmpty != true
    BackHandler(enabled = editing) { wantsEditing = false }

    FinanceScaffold(
        title = current?.let { it.netWorth?.let(::formatMoney) ?: UNKNOWN_AMOUNT }.orEmpty(),
        overline = if (current != null && current.netWorth == null) "Net worth (exchange rates needed)" else "Net worth",
        actions = {
            if (editing) {
                IconButton(onClick = { wantsEditing = false }) {
                    Icon(Icons.Filled.Done, contentDescription = "Finish editing")
                }
            } else {
                if (current?.isEmpty == false) {
                    IconButton(onClick = { wantsEditing = true }) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit accounts and groups")
                    }
                }
                AddMenu(onAddAccount, onAddGroup)
            }
        },
    ) { padding ->
        when {
            current == null -> Unit
            editing -> ArrangeAccounts(
                current, padding,
                onArrange = viewModel::arrange,
                onEditAccount = onEditAccount,
                onEditGroup = onEditGroup,
            )
            else -> ScreenList(padding) {
                if (current.isEmpty) item { EmptyMessage("No accounts yet. Tap + to add your first one.") }
                val visible = current.sections.filter { it.group != null || it.accounts.isNotEmpty() }
                items(visible, key = { it.group?.id ?: "ungrouped" }) { SectionCard(it, current.rates, onOpen) }
            }
        }
    }
}

@Composable
private fun AddMenu(onAddAccount: () -> Unit, onAddGroup: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.Add, contentDescription = "Add") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("New account") },
                leadingIcon = { Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null) },
                onClick = {
                    open = false
                    onAddAccount()
                },
            )
            DropdownMenuItem(
                text = { Text("New group") },
                leadingIcon = { Icon(Icons.Filled.Folder, contentDescription = null) },
                onClick = {
                    open = false
                    onAddGroup()
                },
            )
        }
    }
}

@Composable
private fun SectionCard(section: AccountSection, rates: CurrencyRates, onOpen: (Long) -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        if (section.group != null) {
            ListItem(
                leadingContent = {
                    Icon(Icons.Filled.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                },
                headlineContent = {
                    Text(section.group.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                },
                supportingContent = { Balance(section.total(rates), FontWeight.Bold) },
            )
            HorizontalDivider()
            if (section.accounts.isEmpty()) {
                Text(
                    "No accounts in this group. Tap the pencil above to move some here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        section.accounts.forEach { AccountRow(it, onOpen = { onOpen(it.id) }) }
    }
}

@Composable
private fun AccountRow(account: Account, onOpen: () -> Unit) {
    ListItem(
        headlineContent = { Text(account.name) },
        supportingContent = { Balance(Money(account.balance, account.currency)) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        modifier = Modifier.clickable(onClick = onOpen),
    )
}

@Composable
internal fun Balance(money: Money?, fontWeight: FontWeight? = null) {
    Text(
        money?.let(::formatMoney) ?: UNKNOWN_AMOUNT,
        color = LocalFinanceColors.current.amount(money?.cents ?: 0),
        fontWeight = fontWeight,
    )
}

/** Shown for a total that needs an exchange rate which has never been looked up. */
private const val UNKNOWN_AMOUNT = "—"
