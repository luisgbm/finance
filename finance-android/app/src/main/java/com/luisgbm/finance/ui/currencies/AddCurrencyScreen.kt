package com.luisgbm.finance.ui.currencies

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.luisgbm.finance.data.repository.CurrencyRepository
import com.luisgbm.finance.domain.SUPPORTED_CURRENCIES
import com.luisgbm.finance.domain.currencyLabel
import com.luisgbm.finance.ui.components.EmptyMessage
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.FormTextField
import com.luisgbm.finance.ui.components.ScreenList
import com.luisgbm.finance.ui.components.SubmitEffects
import com.luisgbm.finance.ui.components.SubmitViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class AddCurrencyViewModel @Inject constructor(private val repository: CurrencyRepository) : SubmitViewModel() {
    /** Codes of those not added yet; null until loaded. */
    val available: StateFlow<List<String>?> =
        repository.currencies.map { added -> SUPPORTED_CURRENCIES - added.map { it.code }.toSet() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun add(code: String) = submit { repository.add(code) }
}

@Composable
fun AddCurrencyScreen(onBack: () -> Unit, viewModel: AddCurrencyViewModel = hiltViewModel()) {
    val available by viewModel.available.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    SubmitEffects(status, onDone = onBack, onDismissError = viewModel::dismissError)

    FinanceScaffold(title = "Add Currency", onBack = onBack) { padding ->
        val shown = available?.filter { currencyLabel(it).contains(query.trim(), ignoreCase = true) }
        ScreenList(padding) {
            item(key = "search") { FormTextField("Search", query, onValueChange = { query = it }) }
            if (shown?.isEmpty() == true) item { EmptyMessage("No matches.") }
            items(shown.orEmpty(), key = { it }) { code ->
                OutlinedCard(onClick = { viewModel.add(code) }, modifier = Modifier.fillMaxWidth()) {
                    ListItem(headlineContent = { Text(currencyLabel(code)) })
                }
            }
        }
    }
}
