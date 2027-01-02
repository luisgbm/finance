package com.luisgbm.finance.ui.accounts

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.luisgbm.finance.data.repository.AccountRepository
import com.luisgbm.finance.data.repository.CollapsedGroupsRepository
import com.luisgbm.finance.domain.AccountArrangement
import com.luisgbm.finance.domain.AccountSection
import com.luisgbm.finance.domain.CurrencyRates
import com.luisgbm.finance.domain.Money
import com.luisgbm.finance.domain.formatMoney
import com.luisgbm.finance.ui.components.EmptyMessage
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.ScreenList
import com.luisgbm.finance.ui.components.UNKNOWN_AMOUNT
import com.luisgbm.finance.ui.theme.LocalFinanceColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class AccountsViewModel @Inject constructor(
    private val repository: AccountRepository,
    private val collapsedGroups: CollapsedGroupsRepository,
) : ViewModel() {
    /** Null until loaded. */
    val arrangement: StateFlow<AccountArrangement?> =
        repository.arrangement.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Ids of the groups that only show their header. Null until loaded. */
    val collapsed: StateFlow<Set<Long>?> =
        collapsedGroups.collapsed.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun toggle(groupId: Long) {
        viewModelScope.launch {
            try {
                collapsedGroups.toggle(groupId)
            } catch (e: IOException) {
                Log.e("Finance", "Could not save the collapsed groups", e)
            }
        }
    }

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
    val collapsed by viewModel.collapsed.collectAsStateWithLifecycle()
    var wantsEditing by rememberSaveable { mutableStateOf(false) }
    val current = arrangement
    // There is nothing to edit once the last account and group are gone.
    val isEmpty = current?.isEmpty == true
    LaunchedEffect(isEmpty) { if (isEmpty) wantsEditing = false }
    val editing = wantsEditing && !isEmpty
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
            // Waiting avoids showing collapsed groups open at first.
            collapsed == null -> Unit
            else -> ScreenList(padding, spacing = 8.dp) {
                if (current.isEmpty) item { EmptyMessage("No accounts yet. Tap + to add your first one.") }
                val visible = current.sections.filter { it.group != null || it.accounts.isNotEmpty() }
                items(visible, key = { it.group?.id ?: "ungrouped" }) { section ->
                    SectionCard(
                        section, current.rates,
                        isCollapsed = section.group != null && section.group.id in collapsed.orEmpty(),
                        onToggle = viewModel::toggle,
                        onOpen = onOpen,
                    )
                }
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
private fun SectionCard(
    section: AccountSection,
    rates: CurrencyRates,
    isCollapsed: Boolean,
    onToggle: (groupId: Long) -> Unit,
    onOpen: (accountId: Long) -> Unit,
) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        if (section.group != null) {
            GroupHeader(section.group.name, section.total(rates), isCollapsed, onClick = { onToggle(section.group.id) })
        }
        AnimatedVisibility(!isCollapsed) {
            Column {
                if (section.group != null) HorizontalDivider()
                if (section.group != null && section.accounts.isEmpty()) {
                    Text(
                        "No accounts in this group. Tap the pencil above to move some here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
                section.accounts.forEach { account ->
                    CompactRow(
                        account.name,
                        Money(account.balance, account.currency),
                        modifier = Modifier.clickable { onOpen(account.id) },
                    )
                }
            }
        }
    }
}

/** Tapping it shows or hides the group's accounts. */
@Composable
private fun GroupHeader(name: String, total: Money?, isCollapsed: Boolean, onClick: () -> Unit) {
    val rotation by animateFloatAsState(if (isCollapsed) -90f else 0f, label = "arrow")
    CompactRow(
        name, total, FontWeight.Bold,
        modifier = Modifier
            .clickable(onClickLabel = if (isCollapsed) "Expand" else "Collapse", onClick = onClick)
            .semantics { stateDescription = if (isCollapsed) "Collapsed" else "Expanded" },
    ) {
        Icon(
            Icons.Filled.Folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Icon(
            Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp).size(20.dp).graphicsLayer { rotationZ = rotation },
        )
    }
}

/** A name and its balance on one line, no taller than is comfortable to tap. */
@Composable
private fun CompactRow(
    name: String,
    balance: Money?,
    fontWeight: FontWeight? = null,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Text(name, Modifier.weight(1f).padding(end = 12.dp), fontWeight = fontWeight)
        Balance(balance, fontWeight)
    }
}

@Composable
internal fun Balance(money: Money?, fontWeight: FontWeight? = null) {
    Text(
        money?.let(::formatMoney) ?: UNKNOWN_AMOUNT,
        color = LocalFinanceColors.current.amount(money?.cents ?: 0),
        fontWeight = fontWeight,
    )
}
