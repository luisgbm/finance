package com.luisgbm.finance.ui.entry

import androidx.lifecycle.viewModelScope
import com.luisgbm.finance.data.repository.AccountRepository
import com.luisgbm.finance.data.repository.CategoryRepository
import com.luisgbm.finance.domain.model.Account
import com.luisgbm.finance.domain.model.Category
import com.luisgbm.finance.ui.components.SubmitViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EntryFormUiState(
    /** Null until loaded. */
    val form: EntryForm? = null,
    /** Empty until the user first tries to save. */
    val errors: Map<EntryField, String> = emptyMap(),
    val accounts: List<Account> = emptyList(),
    val categories: List<Category> = emptyList(),
)

/** Holds an [EntryForm]; subclasses decide where it is loaded from and what saving it does. */
abstract class EntryFormViewModel(
    accounts: AccountRepository,
    categories: CategoryRepository,
) : SubmitViewModel() {
    private val form = MutableStateFlow<EntryForm?>(null)
    private val showErrors = MutableStateFlow(false)

    val state: StateFlow<EntryFormUiState> =
        combine(form, showErrors, accounts.accounts, categories.categories) { form, showErrors, accounts, categories ->
            EntryFormUiState(
                form = form,
                errors = if (showErrors) form?.validate().orEmpty() else emptyMap(),
                accounts = accounts,
                categories = categories.filter { it.type == form?.categoryType },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EntryFormUiState())

    /** Fills in the form, or closes the screen if there is nothing to edit any more. */
    protected fun load(source: suspend () -> EntryForm?) {
        viewModelScope.launch { source()?.let { form.value = it } ?: close() }
    }

    fun edit(transform: (EntryForm) -> EntryForm) = form.update { it?.let(transform) }

    fun save() {
        val current = form.value ?: return
        showErrors.value = true
        if (current.validate().isEmpty()) submit { persist(current) }
    }

    protected abstract suspend fun persist(form: EntryForm)
}
