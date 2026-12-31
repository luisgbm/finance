package com.luisgbm.finance.ui.entry

import android.util.Log
import androidx.lifecycle.viewModelScope
import com.luisgbm.finance.data.repository.AccountRepository
import com.luisgbm.finance.data.repository.CategoryRepository
import com.luisgbm.finance.data.repository.CurrencyRepository
import com.luisgbm.finance.domain.model.Account
import com.luisgbm.finance.domain.model.Category
import com.luisgbm.finance.domain.rateToInput
import com.luisgbm.finance.ui.components.SubmitViewModel
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** How looking up today's exchange rate is going. */
enum class RateLookup { IDLE, WORKING, FAILED }

data class EntryFormUiState(
    /** Null until loaded. */
    val form: EntryForm? = null,
    /** Empty until the user first tries to save. */
    val errors: Map<EntryField, String> = emptyMap(),
    val accounts: List<Account> = emptyList(),
    val categories: List<Category> = emptyList(),
    /** Codes to choose from for a transaction. */
    val currencies: List<String> = emptyList(),
    val rateLookup: RateLookup = RateLookup.IDLE,
)

/** Holds an [EntryForm]; subclasses decide where it is loaded from and what saving it does. */
abstract class EntryFormViewModel(
    accounts: AccountRepository,
    categories: CategoryRepository,
    private val currencies: CurrencyRepository,
) : SubmitViewModel() {
    private val form = MutableStateFlow<EntryForm?>(null)
    private val showErrors = MutableStateFlow(false)
    private val rateLookup = MutableStateFlow(RateLookup.IDLE)
    private var lookupJob: Job? = null

    /** Null until loaded. */
    private val accounts: StateFlow<List<Account>?> =
        accounts.accounts.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val state: StateFlow<EntryFormUiState> =
        combine(
            combine(form, showErrors, rateLookup, ::Triple), this.accounts, categories.categories, currencies.currencies,
        ) { (form, showErrors, rateLookup), accounts, categories, currencies ->
            EntryFormUiState(
                form = form,
                errors = if (showErrors) form?.validate().orEmpty() else emptyMap(),
                accounts = accounts.orEmpty(),
                categories = categories.filter { it.type == form?.categoryType },
                currencies = currencies.map { it.code },
                rateLookup = rateLookup,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EntryFormUiState())

    init {
        // An account's currency may be changed in another tab while this form is open.
        viewModelScope.launch { this@EntryFormViewModel.accounts.collect { edit { form -> form } } }
    }

    /**
     * Fills in the form, or closes the screen if there is nothing to edit any more. A saved exchange rate is
     * kept, unless [useTodaysRate].
     */
    protected fun load(useTodaysRate: Boolean = false, source: suspend () -> EntryForm?) {
        viewModelScope.launch {
            val loaded = source() ?: return@launch close()
            form.value = loaded.openedFor(accounts.filterNotNull().first())
            if (useTodaysRate) fetchRate()
        }
    }

    fun edit(transform: (EntryForm) -> EntryForm) {
        val old = form.value ?: return
        val new = transform(old).let { edited -> accounts.value?.let(edited::updatedFor) ?: edited }
        form.value = new
        if (new.exchange != old.exchange) fetchRate()
    }

    /** Looks up today's rate for the currencies in the form, if it needs one. */
    fun fetchRate() {
        cancelRateLookup()
        val pair = form.value?.exchange ?: return
        rateLookup.value = RateLookup.WORKING
        lookupJob = viewModelScope.launch {
            rateLookup.value = try {
                val rate = currencies.todaysRate(pair)
                form.update { if (it?.exchange == pair) it.withRate(rateToInput(rate)) else it }
                RateLookup.IDLE
            } catch (e: IOException) {
                Log.w("Finance", "Could not get the exchange rate", e)
                RateLookup.FAILED
            }
        }
    }

    /** Stops looking, or dismisses the message that it failed. The user can still fill in the rate. */
    fun cancelRateLookup() {
        lookupJob?.cancel()
        rateLookup.value = RateLookup.IDLE
    }

    fun save() {
        val current = form.value ?: return
        showErrors.value = true
        if (current.validate().isEmpty()) submit { persist(current) }
    }

    protected abstract suspend fun persist(form: EntryForm)
}
