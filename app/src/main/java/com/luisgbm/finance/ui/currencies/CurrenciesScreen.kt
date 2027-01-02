package com.luisgbm.finance.ui.currencies

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.luisgbm.finance.data.repository.CurrencyRepository
import com.luisgbm.finance.domain.UserCurrency
import com.luisgbm.finance.domain.currencyLabel
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.MessageDialog
import com.luisgbm.finance.ui.components.ScreenList
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class CurrenciesViewModel @Inject constructor(private val repository: CurrencyRepository) : ViewModel() {
    val currencies: StateFlow<List<UserCurrency>> =
        repository.currencies.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The currency that could not be removed because an account uses it. */
    private val _inUse = MutableStateFlow<String?>(null)
    val inUse: StateFlow<String?> = _inUse.asStateFlow()

    fun setMain(code: String) {
        viewModelScope.launch { repository.setMain(code) }
    }

    fun remove(code: String) {
        viewModelScope.launch { if (!repository.remove(code)) _inUse.value = code }
    }

    fun dismissMessage() {
        _inUse.value = null
    }
}

@Composable
fun CurrenciesScreen(onBack: () -> Unit, onAdd: () -> Unit, viewModel: CurrenciesViewModel = hiltViewModel()) {
    val currencies by viewModel.currencies.collectAsStateWithLifecycle()
    val inUse by viewModel.inUse.collectAsStateWithLifecycle()
    inUse?.let { MessageDialog("$it can't be removed because an account uses it.", viewModel::dismissMessage) }

    FinanceScaffold(
        title = "Currencies",
        onBack = onBack,
        actions = { IconButton(onClick = onAdd) { Icon(Icons.Filled.Add, contentDescription = "Add currency") } },
    ) { padding ->
        ScreenList(padding) {
            items(currencies, key = { it.code }) { currency ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    ListItem(
                        headlineContent = { Text(currencyLabel(currency.code)) },
                        supportingContent = if (currency.isMain) ({ Text("Main currency") }) else null,
                        trailingContent = if (currency.isMain) {
                            null
                        } else {
                            {
                                CurrencyMenu(
                                    currency.code,
                                    onSetMain = { viewModel.setMain(currency.code) },
                                    onRemove = { viewModel.remove(currency.code) },
                                )
                            }
                        },
                    )
                }
            }
            item {
                Text(
                    "Net worth, and other totals that mix currencies, are shown in the main one. " +
                        "Exchange rates come from frankfurter.dev, which is only told which currencies you use.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CurrencyMenu(code: String, onSetMain: () -> Unit, onRemove: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = "Options for $code")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Make main currency") },
                leadingIcon = { Icon(Icons.Filled.Star, contentDescription = null) },
                onClick = {
                    open = false
                    onSetMain()
                },
            )
            DropdownMenuItem(
                text = { Text("Remove") },
                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                onClick = {
                    open = false
                    onRemove()
                },
            )
        }
    }
}
