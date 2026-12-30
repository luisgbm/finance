package com.luisgbm.finance.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.luisgbm.finance.data.local.FinanceDatabase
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
        Room.databaseBuilder(context, FinanceDatabase::class.java, "finance.db").build()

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

@Module
@InstallIn(SingletonComponent::class)
object DaoModule {
    @Provides
    fun accountDao(database: FinanceDatabase) = database.accountDao()

    @Provides
    fun categoryDao(database: FinanceDatabase) = database.categoryDao()

    @Provides
    fun ledgerDao(database: FinanceDatabase) = database.ledgerDao()

    @Provides
    fun scheduledTransactionDao(database: FinanceDatabase) = database.scheduledTransactionDao()
}
