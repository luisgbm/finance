package com.luisgbm.finance.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.luisgbm.finance.data.local.FinanceDatabase
import com.luisgbm.finance.data.remote.ExchangeRates
import com.luisgbm.finance.data.remote.FrankfurterRates
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import javax.inject.Singleton

/** Where data lives and what time it is; tests replace this whole module. */
@Module
@InstallIn(SingletonComponent::class)
object StorageModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): FinanceDatabase =
        FinanceDatabase.open(context, "finance.db")

    @Provides
    @Singleton
    fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("report_options") }

    @Provides
    fun clock(): Clock = DeviceClock
}

/** The system clock, following the device if its time zone changes while the app is running. */
private object DeviceClock : Clock() {
    override fun getZone(): ZoneId = ZoneId.systemDefault()
    override fun withZone(zone: ZoneId): Clock = system(zone)
    override fun instant(): Instant = Instant.now()
}

/** The only thing that needs the internet; tests replace it. */
@Module
@InstallIn(SingletonComponent::class)
interface NetworkModule {
    @Binds
    fun exchangeRates(service: FrankfurterRates): ExchangeRates
}

@Module
@InstallIn(SingletonComponent::class)
object DaoModule {
    @Provides
    fun accountDao(database: FinanceDatabase) = database.accountDao()

    @Provides
    fun currencyDao(database: FinanceDatabase) = database.currencyDao()

    @Provides
    fun categoryDao(database: FinanceDatabase) = database.categoryDao()

    @Provides
    fun ledgerDao(database: FinanceDatabase) = database.ledgerDao()

    @Provides
    fun scheduledTransactionDao(database: FinanceDatabase) = database.scheduledTransactionDao()
}
