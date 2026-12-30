package com.luisgbm.finance.ui.categories

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.luisgbm.finance.data.repository.CategoryRepository
import com.luisgbm.finance.domain.model.Category
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.ui.components.DeleteButton
import com.luisgbm.finance.ui.components.DropdownField
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.FormColumn
import com.luisgbm.finance.ui.components.FormTextField
import com.luisgbm.finance.ui.components.SaveAction
import com.luisgbm.finance.ui.components.SubmitEffects
import com.luisgbm.finance.ui.components.SubmitViewModel
import com.luisgbm.finance.ui.navigation.CategoryFormRoute
import com.luisgbm.finance.ui.navigation.NEW_ID
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CategoryFormUiState(
    val isNew: Boolean,
    val type: CategoryType,
    val name: String = "",
    val nameError: String? = null,
)

@HiltViewModel
class CategoryFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: CategoryRepository,
) : SubmitViewModel() {
    private val route = savedStateHandle.toRoute<CategoryFormRoute>()
    private val _state = MutableStateFlow(CategoryFormUiState(isNew = route.id == NEW_ID, type = route.type))
    val state: StateFlow<CategoryFormUiState> = _state.asStateFlow()

    init {
        if (route.id != NEW_ID) {
            viewModelScope.launch {
                val category = repository.categories.first().find { it.id == route.id }
                if (category == null) {
                    close()
                } else {
                    _state.update { it.copy(name = category.name, type = category.type) }
                }
            }
        }
    }

    fun setName(name: String) = _state.update { it.copy(name = name, nameError = null) }

    fun setType(type: CategoryType) = _state.update { it.copy(type = type) }

    fun save() {
        val name = _state.value.name.trim()
        val type = _state.value.type
        if (name.isEmpty()) {
            _state.update { it.copy(nameError = "Category name is required") }
            return
        }
        submit {
            if (route.id == NEW_ID) {
                repository.create(name, type)
            } else {
                repository.update(Category(route.id, type, name))
            }
        }
    }

    fun delete() = submit { repository.delete(route.id) }
}

@Composable
fun CategoryFormScreen(onBack: () -> Unit, viewModel: CategoryFormViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    SubmitEffects(status, onDone = onBack, onDismissError = viewModel::dismissError)

    FinanceScaffold(
        title = if (state.isNew) "New Category" else "Edit Category",
        onBack = onBack,
        actions = { SaveAction(status, viewModel::save) },
    ) { padding ->
        FormColumn(padding) {
            FormTextField("Category Name", state.name, viewModel::setName, error = state.nameError)
            DropdownField(
                "Category Type", CategoryType.entries, state.type, CategoryType::label, viewModel::setType,
            )
            if (!state.isNew) {
                DeleteButton(
                    title = "Delete this category?",
                    consequence = "Every transaction and scheduled transaction in it is deleted too, " +
                        "which changes your account balances. This can't be undone.",
                    onDelete = viewModel::delete,
                )
            }
        }
    }
}
