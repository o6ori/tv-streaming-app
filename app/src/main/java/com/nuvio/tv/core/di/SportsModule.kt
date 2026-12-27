package com.nuvio.tv.core.di

import android.content.Context
import com.nuvio.tv.core.calendar.CalendarZoneProvider
import com.nuvio.tv.core.secret.SecretBox
import com.nuvio.tv.core.sports.Highlightly
import com.nuvio.tv.core.sports.ScoreSettings
import com.nuvio.tv.core.sports.SportsSchedule
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object SportsModule {
    @Provides
    @Singleton
    fun settings(@ApplicationContext context: Context): ScoreSettings = ScoreSettings(context, SecretBox.device)

    @Provides
    @Singleton
    fun service(@ApplicationContext context: Context, client: OkHttpClient, settings: ScoreSettings): Highlightly =
        Highlightly(client, settings, context, Highlightly.BASE.toHttpUrl(), System::currentTimeMillis)

    @Provides
    @Singleton
    fun schedule(@ApplicationContext context: Context, service: Highlightly, settings: ScoreSettings, zones: CalendarZoneProvider): SportsSchedule =
        SportsSchedule(context, service, settings, zones::zone, System::currentTimeMillis)
}
