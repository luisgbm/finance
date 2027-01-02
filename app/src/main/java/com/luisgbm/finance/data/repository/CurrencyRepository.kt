package com.luisgbm.finance.data.repository

import com.luisgbm.finance.data.local.CurrencyDao
import com.luisgbm.finance.data.remote.ExchangeRates
import com.luisgbm.finance.domain.CurrencyPair
import com.luisgbm.finance.domain.CurrencyRates
import com.luisgbm.finance.domain.UserCurrency
import java.io.IOException
import java.time.Clock
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** The currencies the user has added, and what they are worth. */
@Singleton
class CurrencyRepository @Inject constructor(
    private val dao: CurrencyDao,
    private val service: ExchangeRates,
    private val clock: Clock,
) {
    /** The main one first. */
    val currencies: Flow<List<UserCurrency>> = dao.observeAll()

    /** The latest known rates, which work offline too. */
    val rates: Flow<CurrencyRates> = currencies.map(CurrencyRates::of)

    suspend fun add(code: String) = dao.insert(code)

    suspend fun setMain(code: String) = dao.setMain(code)

    /** Returns false if it is still needed, as the main currency or by an account. */
    suspend fun remove(code: String): Boolean = dao.delete(code) == 1

    /** Fetches today's rate. Throws [IOException] if that fails. */
    suspend fun todaysRate(pair: CurrencyPair): Double {
        val rate = fetch(pair.from, pair.to)
        if (rate >= 1) return rate
        // The service rounds small rates to few digits, but the opposite one is then large and more exact.
        return 1 / fetch(pair.to, pair.from)
    }

    private suspend fun fetch(from: String, to: String): Double =
        service.latest(from, setOf(to))[to] ?: throw IOException("No rate from $from to $to")

    /** Looks up the rates behind totals, at most once a day. Only needed with several currencies. */
    suspend fun refreshRates() {
        val current = currencies.first()
        val now = LocalDateTime.now(clock)
        val codes = current.map { it.code }.toSet()
        if (codes.size < 2 || current.all { it.ratesAt?.toLocalDate() == now.toLocalDate() }) return
        val others = codes - "USD"
        val latest = service.latest("USD", others)
        dao.setRates(codes.associateWith { if (it == "USD") 1.0 else latest[it] }, now)
    }
}
