package com.veildns.app.di

import com.veildns.app.vpn.BootstrapDns
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideBootstrapDns(): BootstrapDns = BootstrapDns()

    @Provides
    @Singleton
    @Named("latency")
    fun provideLatencyOkHttpClient(bootstrapDns: BootstrapDns): OkHttpClient =
        OkHttpClient.Builder()
            .dns(bootstrapDns)
            .connectTimeout(2500, TimeUnit.MILLISECONDS)
            .readTimeout(2500, TimeUnit.MILLISECONDS)
            .writeTimeout(2500, TimeUnit.MILLISECONDS)
            .connectionPool(ConnectionPool(8, 2, TimeUnit.MINUTES))
            .retryOnConnectionFailure(false)
            .build()
}
