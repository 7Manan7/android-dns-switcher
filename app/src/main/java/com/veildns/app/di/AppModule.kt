package com.veildns.app.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.veildns.app.data.local.AppDatabase
import com.veildns.app.data.local.CustomDnsDao
import com.veildns.app.data.local.QueryLogDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "veildns_prefs")

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        context.dataStore

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            "veildns.db",
        ).fallbackToDestructiveMigration().build()

    @Provides
    fun provideCustomDnsDao(db: AppDatabase): CustomDnsDao = db.customDnsDao()

    @Provides
    fun provideQueryLogDao(db: AppDatabase): QueryLogDao = db.queryLogDao()
}
