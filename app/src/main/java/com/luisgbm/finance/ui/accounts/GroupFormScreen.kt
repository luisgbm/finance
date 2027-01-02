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
import com.luisgbm.finance.ui.navigation.GroupFormRoute
import com.luisgbm.finance.ui.navigation.NEW_ID
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GroupFormUiState(val isNew: Boolean, val name: String = "", val nameError: String? = null)

@HiltViewModel
class GroupFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: AccountRepository,
) : SubmitViewModel() {
    private val id = savedStateHandle.toRoute<GroupFormRoute>().id
    private val _state = MutableStateFlow(GroupFormUiState(isNew = id == NEW_ID))
    val state: StateFlow<GroupFormUiState> = _state.asStateFlow()

    init {
        if (id != NEW_ID) {
            viewModelScope.launch {
                val group = repository.groups.first().find { it.id == id }
                if (group == null) close() else _state.update { it.copy(name = group.name) }
            }
        }
    }

    fun setName(name: String) = _state.update { it.copy(name = name, nameError = null) }

    fun save() {
        val name = _state.value.name.trim()
        if (name.isEmpty()) {
            _state.update { it.copy(nameError = "Group name is required") }
            return
        }
        submit {
            if (id == NEW_ID) repository.createGroup(name) else repository.renameGroup(id, name)
        }
    }

    fun delete() = submit { repository.deleteGroup(id) }
}

@Composable
fun GroupFormScreen(onBack: () -> Unit, viewModel: GroupFormViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    SubmitEffects(status, onDone = onBack, onDismissError = viewModel::dismissError)

    FinanceScaffold(
        title = if (state.isNew) "New Group" else "Edit Group",
        onBack = onBack,
        actions = { SaveAction(status, viewModel::save) },
    ) { padding ->
        FormColumn(padding) {
            FormTextField("Group Name", state.name, viewModel::setName, error = state.nameError)
            if (!state.isNew) {
                DeleteButton(
                    title = "Delete this group?",
                    consequence = "The accounts in it are kept, outside any group.",
                    onDelete = viewModel::delete,
                )
            }
        }
    }
}
