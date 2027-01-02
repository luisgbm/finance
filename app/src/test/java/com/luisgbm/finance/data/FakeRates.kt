package com.luisgbm.finance.data

import com.luisgbm.finance.data.remote.ExchangeRates
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred

/** Fixed rates, rounded like the real service's: 5 BRL or 0.8 EUR to the dollar. */
class FakeRates : ExchangeRates {
    var offline = false
    var perUsd = mapOf("USD" to 1.0, "BRL" to 5.0, "EUR" to 0.8, "JPY" to 150.0)

    /** While set, answers wait for it. */
    @Volatile var gate: CompletableDeferred<Unit>? = null
    val requests = mutableListOf<String>()

    override suspend fun latest(base: String, quotes: Set<String>): Map<String, Double> {
        requests += "$base>${quotes.sorted().joinToString(",")}"
        gate?.await()
        if (offline) throw IOException("offline")
        return quotes.filter { it in perUsd }.associateWith {
            Math.round(perUsd.getValue(it) / perUsd.getValue(base) * 1_000) / 1_000.0
        }
    }
}
