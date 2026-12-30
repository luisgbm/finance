package com.luisgbm.finance.ui.accounts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.luisgbm.finance.data.repository.AccountRepository
import com.luisgbm.finance.ui.components.DeleteButton
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.FormColumn
import com.luisgbm.finance.ui.components.FormTextField
import com.luisgbm.finance.ui.components.SaveAction
import com.luisgbm.finance.ui.components.SubmitEffects
import com.luisgbm.finance.ui.components.SubmitViewModel
import com.luisgbm.finance.ui.navigation.AccountFormRoute
import com.luisgbm.finance.ui.navigation.NEW_ID
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AccountFormUiState(val isNew: Boolean, val name: String = "", val nameError: String? = null)

@HiltViewModel
class AccountFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: AccountRepository,
) : SubmitViewModel() {
    private val id = savedStateHandle.toRoute<AccountFormRoute>().id
    private val _state = MutableStateFlow(AccountFormUiState(isNew = id == NEW_ID))
    val state: StateFlow<AccountFormUiState> = _state.asStateFlow()

    init {
        if (id != NEW_ID) {
            viewModelScope.launch {
                val account = repository.accounts.first().find { it.id == id }
                if (account == null) close() else _state.update { it.copy(name = account.name) }
            }
        }
    }

    fun setName(name: String) = _state.update { it.copy(name = name, nameError = null) }

    fun save() {
        val name = _state.value.name.trim()
        if (name.isEmpty()) {
            _state.update { it.copy(nameError = "Account name is required") }
            return
        }
        submit {
            if (id == NEW_ID) repository.create(name) else repository.rename(id, name)
        }
    }

    fun delete() = submit { repository.delete(id) }
}

@Composable
fun AccountFormScreen(onBack: () -> Unit, viewModel: AccountFormViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    SubmitEffects(status, onDone = onBack, onDismissError = viewModel::dismissError)

    FinanceScaffold(
        title = if (state.isNew) "New Account" else "Edit Account",
        onBack = onBack,
        actions = { SaveAction(status, viewModel::save) },
    ) { padding ->
        FormColumn(padding) {
            FormTextField("Account Name", state.name, viewModel::setName, error = state.nameError)
            if (!state.isNew) {
                DeleteButton(
                    title = "Delete this account?",
                    consequence = "Every transaction, transfer and scheduled transaction in it is deleted too. " +
                        "This can't be undone.",
                    onDelete = viewModel::delete,
                )
            }
        }
    }
}
