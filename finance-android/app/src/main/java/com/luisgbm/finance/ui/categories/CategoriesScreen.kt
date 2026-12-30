package com.luisgbm.finance.ui.categories

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.luisgbm.finance.data.repository.CategoryRepository
import com.luisgbm.finance.domain.model.Category
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.ui.components.EmptyMessage
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.ScreenList
import com.luisgbm.finance.ui.components.TabSpec
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class CategoriesViewModel @Inject constructor(repository: CategoryRepository) : ViewModel() {
    /** Null until loaded. */
    val categories: StateFlow<List<Category>?> =
        repository.categories.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun CategoriesScreen(
    onBack: () -> Unit,
    onAdd: (CategoryType) -> Unit,
    onEdit: (Category) -> Unit,
    viewModel: CategoriesViewModel = hiltViewModel(),
) {
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    var type by rememberSaveable { mutableStateOf(CategoryType.EXPENSE) }
    FinanceScaffold(
        title = "Categories",
        onBack = onBack,
        actions = {
            IconButton(onClick = { onAdd(type) }) { Icon(Icons.Filled.Add, contentDescription = "New category") }
        },
        tabs = listOf(TabSpec("Expenses", Icons.Filled.ThumbDown), TabSpec("Incomes", Icons.Filled.ThumbUp)),
        selectedTab = type.ordinal,
        onSelectTab = { type = CategoryType.entries[it] },
    ) { padding ->
        val shown = categories?.filter { it.type == type }
        ScreenList(padding) {
            if (shown?.isEmpty() == true) {
                item { EmptyMessage("No ${type.label.lowercase()} categories yet. Tap + to add one.") }
            }
            items(shown.orEmpty(), key = { it.id }) { category ->
                OutlinedCard(onClick = { onEdit(category) }, modifier = Modifier.fillMaxWidth()) {
                    ListItem(
                        headlineContent = { Text(category.name) },
                        trailingContent = { Icon(Icons.Filled.Edit, contentDescription = "Edit") },
                    )
                }
            }
        }
    }
}
