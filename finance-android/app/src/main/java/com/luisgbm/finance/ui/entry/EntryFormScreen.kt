package com.luisgbm.finance.ui.entry

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luisgbm.finance.domain.model.Account
import com.luisgbm.finance.domain.model.Category
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.MovementKind
import com.luisgbm.finance.domain.model.RepeatFrequency
import com.luisgbm.finance.ui.components.DateTimeField
import com.luisgbm.finance.ui.components.DeleteButton
import com.luisgbm.finance.ui.components.DropdownField
import com.luisgbm.finance.ui.components.FinanceScaffold
import com.luisgbm.finance.ui.components.FormColumn
import com.luisgbm.finance.ui.components.FormTextField
import com.luisgbm.finance.ui.components.IntegerKeyboard
import com.luisgbm.finance.ui.components.MoneyKeyboard
import com.luisgbm.finance.ui.components.SaveAction
import com.luisgbm.finance.ui.components.SubmitEffects
import com.luisgbm.finance.ui.components.TabSpec

/** The screen behind every new/edit/pay form for transactions, transfers and schedules. */
@Composable
fun EntryFormScreen(
    title: (MovementKind) -> String,
    viewModel: EntryFormViewModel,
    onBack: () -> Unit,
    canChangeKind: Boolean = false,
    canRepeat: Boolean = false,
    onDelete: (() -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    SubmitEffects(status, onDone = onBack, onDismissError = viewModel::dismissError)

    val form = state.form
    FinanceScaffold(
        title = form?.let { title(it.kind) }.orEmpty(),
        onBack = onBack,
        actions = { SaveAction(status, viewModel::save) },
        tabs = if (canChangeKind) {
            listOf(TabSpec("Regular", Icons.Filled.AttachMoney), TabSpec("Transfer", Icons.Filled.Autorenew))
        } else {
            emptyList()
        },
        selectedTab = form?.kind?.ordinal ?: 0,
        onSelectTab = { index -> viewModel.edit { it.copy(kind = MovementKind.entries[index]) } },
    ) { padding ->
        if (form == null) return@FinanceScaffold
        FormColumn(padding) {
            FormTextField(
                "Value", form.value,
                onValueChange = { value -> viewModel.edit { it.copy(value = value) } },
                error = state.errors[EntryField.VALUE],
                keyboardOptions = MoneyKeyboard,
            )
            when (form.kind) {
                MovementKind.TRANSACTION -> TransactionFields(state, form, viewModel::edit)
                MovementKind.TRANSFER -> TransferFields(state, form, viewModel::edit)
            }
            DateTimeField("Date/Time", form.date, onChange = { date -> viewModel.edit { it.copy(date = date) } })
            FormTextField(
                "Description", form.description,
                onValueChange = { text -> viewModel.edit { it.copy(description = text) } },
            )
            if (canRepeat) {
                RepeatFields(state, form, viewModel::edit)
            } else {
                SwitchRow("Pending", form.pending, hint = "Not counted in the balance until you clear it") { checked ->
                    viewModel.edit { it.copy(pending = checked) }
                }
            }
            if (onDelete != null) {
                DeleteButton(
                    title = if (canRepeat) "Delete this schedule?" else "Delete this ${form.kind.name.lowercase()}?",
                    consequence = "This can't be undone.",
                    onDelete = onDelete,
                )
            }
        }
    }
}

@Composable
private fun TransactionFields(state: EntryFormUiState, form: EntryForm, edit: ((EntryForm) -> EntryForm) -> Unit) {
    DropdownField(
        "Type", CategoryType.entries, form.categoryType, CategoryType::label,
        onSelect = { type ->
            edit { if (it.categoryType == type) it else it.copy(categoryType = type, categoryId = null) }
        },
        error = state.errors[EntryField.TYPE],
    )
    DropdownField(
        "Category", state.categories, state.categories.find { it.id == form.categoryId }, Category::name,
        onSelect = { category -> edit { it.copy(categoryId = category.id) } },
        error = state.errors[EntryField.CATEGORY],
        enabled = form.categoryType != null,
    )
    AccountField("Account", state, form.accountId, EntryField.ACCOUNT) { id -> edit { it.copy(accountId = id) } }
}

@Composable
private fun TransferFields(state: EntryFormUiState, form: EntryForm, edit: ((EntryForm) -> EntryForm) -> Unit) {
    AccountField("To", state, form.toAccountId, EntryField.TO) { id -> edit { it.copy(toAccountId = id) } }
    AccountField("From", state, form.fromAccountId, EntryField.FROM) { id -> edit { it.copy(fromAccountId = id) } }
}

@Composable
private fun AccountField(
    label: String,
    state: EntryFormUiState,
    selectedId: Long?,
    field: EntryField,
    onSelect: (Long) -> Unit,
) {
    DropdownField(
        label, state.accounts, state.accounts.find { it.id == selectedId }, Account::name,
        onSelect = { onSelect(it.id) },
        error = state.errors[field],
    )
}

@Composable
private fun RepeatFields(state: EntryFormUiState, form: EntryForm, edit: ((EntryForm) -> EntryForm) -> Unit) {
    SwitchRow("Repeat", form.repeat) { checked -> edit { it.copy(repeat = checked) } }
    if (!form.repeat) return
    DropdownField(
        "Frequency", RepeatFrequency.entries, form.frequency, RepeatFrequency::label,
        onSelect = { frequency -> edit { it.copy(frequency = frequency) } },
        error = state.errors[EntryField.FREQUENCY],
    )
    FormTextField(
        "Interval", form.interval,
        onValueChange = { text -> edit { it.copy(interval = text) } },
        error = state.errors[EntryField.INTERVAL],
        keyboardOptions = IntegerKeyboard,
    )
    SwitchRow("Infinite Repeat", form.infinite) { checked -> edit { it.copy(infinite = checked) } }
    if (!form.infinite) {
        FormTextField(
            "End After Repetitions", form.endAfter,
            onValueChange = { text -> edit { it.copy(endAfter = text) } },
            error = state.errors[EntryField.END_AFTER],
            keyboardOptions = IntegerKeyboard,
        )
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, hint: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label)
            if (hint != null) {
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
