package com.luisgbm.finance.ui.schedules

import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.toRoute
import com.luisgbm.finance.data.repository.AccountRepository
import com.luisgbm.finance.data.repository.CategoryRepository
import com.luisgbm.finance.data.repository.CurrencyRepository
import com.luisgbm.finance.data.repository.ScheduleRepository
import com.luisgbm.finance.domain.model.MovementKind
import com.luisgbm.finance.ui.entry.EntryForm
import com.luisgbm.finance.ui.entry.EntryFormScreen
import com.luisgbm.finance.ui.entry.EntryFormViewModel
import com.luisgbm.finance.ui.navigation.NEW_ID
import com.luisgbm.finance.ui.navigation.PayScheduleRoute
import com.luisgbm.finance.ui.navigation.ScheduleFormRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDateTime
import javax.inject.Inject
import kotlinx.coroutines.flow.first

@HiltViewModel
class ScheduleFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val schedules: ScheduleRepository,
    accounts: AccountRepository,
    categories: CategoryRepository,
    currencies: CurrencyRepository,
    clock: Clock,
) : EntryFormViewModel(accounts, categories, currencies) {
    private val id = savedStateHandle.toRoute<ScheduleFormRoute>().id
    val isNew = id == NEW_ID

    init {
        load {
            if (isNew) {
                EntryForm(kind = MovementKind.TRANSACTION, date = LocalDateTime.now(clock))
            } else {
                schedules.schedules.first().find { it.id == id }?.let(EntryForm::of)
            }
        }
    }

    override suspend fun persist(form: EntryForm) {
        if (isNew) {
            schedules.create(form.toDraft(), form.toRepeatRule())
        } else {
            schedules.update(id, form.toDraft(), form.toRepeatRule())
        }
    }

    fun delete() = submit { schedules.delete(id) }
}

@Composable
fun ScheduleFormScreen(onBack: () -> Unit, viewModel: ScheduleFormViewModel = hiltViewModel()) {
    EntryFormScreen(
        title = { kind ->
            when {
                viewModel.isNew -> "New Scheduled Transaction"
                kind == MovementKind.TRANSFER -> "Edit Scheduled Transfer"
                else -> "Edit Scheduled Transaction"
            }
        },
        viewModel = viewModel,
        onBack = onBack,
        canChangeKind = viewModel.isNew,
        canRepeat = true,
        onDelete = if (viewModel.isNew) null else viewModel::delete,
    )
}

@HiltViewModel
class PayScheduleViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val schedules: ScheduleRepository,
    accounts: AccountRepository,
    categories: CategoryRepository,
    currencies: CurrencyRepository,
) : EntryFormViewModel(accounts, categories, currencies) {
    private val id = savedStateHandle.toRoute<PayScheduleRoute>().id

    init {
        // The rate may have changed since it was scheduled.
        load(useTodaysRate = true) { schedules.schedules.first().find { it.id == id }?.let(EntryForm::payment) }
    }

    override suspend fun persist(form: EntryForm) = schedules.pay(id, form.toDraft())
}

@Composable
fun PayScheduleScreen(onBack: () -> Unit, viewModel: PayScheduleViewModel = hiltViewModel()) {
    EntryFormScreen(
        title = { kind ->
            if (kind == MovementKind.TRANSFER) "Pay Scheduled Transfer" else "Pay Scheduled Transaction"
        },
        viewModel = viewModel,
        onBack = onBack,
    )
}
