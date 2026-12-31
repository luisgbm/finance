package com.luisgbm.finance.data.remote

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

interface ExchangeRates {
    /**
     * How much one unit of [base] is worth today in each of [quotes]. Those without a rate are left out.
     * Throws [IOException] if the rates can't be fetched.
     */
    suspend fun latest(base: String, quotes: Set<String>): Map<String, Double>
}

/** The free service at https://frankfurter.dev. It is sent currency codes and nothing else. */
class FrankfurterRates @Inject constructor() : ExchangeRates {
    override suspend fun latest(base: String, quotes: Set<String>): Map<String, Double> = withContext(Dispatchers.IO) {
        val url = URL("https://api.frankfurter.dev/v2/rates?base=$base&quotes=${quotes.joinToString(",")}")
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("Exchange rates: HTTP ${connection.responseCode}")
            }
            parse(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val TIMEOUT_MS = 10_000

        /** Reads `[{"date":"2026-12-31","base":"USD","quote":"BRL","rate":5.6827}]`. */
        internal fun parse(body: String): Map<String, Double> = try {
            Json.parseToJsonElement(body).jsonArray.map { it.jsonObject }.associate {
                it.getValue("quote").jsonPrimitive.content to it.getValue("rate").jsonPrimitive.double
            }.filterValues { it > 0 && it.isFinite() }
        } catch (e: SerializationException) {
            throw IOException("Unexpected answer", e)
        } catch (e: IllegalArgumentException) {
            throw IOException("Unexpected answer", e)
        } catch (e: NoSuchElementException) {
            throw IOException("Unexpected answer", e)
        }
    }
}
