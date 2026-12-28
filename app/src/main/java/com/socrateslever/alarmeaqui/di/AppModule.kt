package com.socrateslever.alarmeaqui.di

import android.content.Context
import com.socrateslever.alarmeaqui.appactions.AlarmManagerScheduleGateway
import com.socrateslever.alarmeaqui.appactions.AlarmServiceStarter
import com.socrateslever.alarmeaqui.appactions.AlarmTurnOffEffects
import com.socrateslever.alarmeaqui.appactions.AndroidAlarmTurnOffEffects
import com.socrateslever.alarmeaqui.appactions.AndroidAlarmServiceStarter
import com.socrateslever.alarmeaqui.appactions.AndroidGeocodingService
import com.socrateslever.alarmeaqui.appactions.GeocodingService
import com.socrateslever.alarmeaqui.appactions.ScheduleGateway
import com.socrateslever.alarmeaqui.data.AlarmDao
import com.socrateslever.alarmeaqui.data.AlarmDataRepository
import com.socrateslever.alarmeaqui.data.AlarmRepository
import com.socrateslever.alarmeaqui.data.AppDatabase
import com.socrateslever.alarmeaqui.data.PlaceHistoryRepository
import com.socrateslever.alarmeaqui.data.PlaceHistoryStore
import com.socrateslever.alarmeaqui.data.PlaceReminderDao
import com.socrateslever.alarmeaqui.data.PlaceReminderDataRepository
import com.socrateslever.alarmeaqui.data.PlaceReminderAttachmentStore
import com.socrateslever.alarmeaqui.data.PlaceReminderRepository
import com.socrateslever.alarmeaqui.data.LocalPlaceReminderAttachmentStore
import com.socrateslever.alarmeaqui.data.ScheduleDao
import com.socrateslever.alarmeaqui.data.DangerDao
import com.socrateslever.alarmeaqui.data.ItineraryDao
import com.socrateslever.alarmeaqui.data.TimeDao
import com.socrateslever.alarmeaqui.data.PresenceDao
import com.socrateslever.alarmeaqui.data.HomeDao
import com.socrateslever.alarmeaqui.data.ReviewPromptRepository
import com.socrateslever.alarmeaqui.data.ReviewPromptStore
import com.socrateslever.alarmeaqui.data.location.AndroidCurrentLocationClient
import com.socrateslever.alarmeaqui.data.location.AndroidAlarmActivationPermissionChecker
import com.socrateslever.alarmeaqui.data.location.AndroidLocationPermissionChecker
import com.socrateslever.alarmeaqui.data.location.AlarmActivationPermissionChecker
import com.socrateslever.alarmeaqui.data.location.CurrentLocationClient
import com.socrateslever.alarmeaqui.data.location.CurrentLocationRepository
import com.socrateslever.alarmeaqui.data.location.DefaultCurrentLocationRepository
import com.socrateslever.alarmeaqui.data.location.ElapsedRealtimeNanosProvider
import com.socrateslever.alarmeaqui.data.location.LocationPermissionChecker
import com.socrateslever.alarmeaqui.data.location.SystemElapsedRealtimeNanosProvider
import com.socrateslever.alarmeaqui.data.places.AndroidPlaceSearchService
import com.socrateslever.alarmeaqui.data.places.AndroidPlaceAutocompleteService
import com.socrateslever.alarmeaqui.data.places.PlaceAutocompleteService
import com.socrateslever.alarmeaqui.data.places.PlaceSearchService
import com.socrateslever.alarmeaqui.widget.AppWidgetUpdater
import com.socrateslever.alarmeaqui.widget.WidgetUpdater
import com.socrateslever.alarmeaqui.util.PlayReviewManagerProvider
import com.socrateslever.alarmeaqui.util.ReviewManagerProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideClock(): Clock = Clock.systemUTC()

    @Provides
    @Singleton
    fun provideAppDatabase(@ApplicationContext context: Context): AppDatabase {
        return AppDatabase.getDatabase(context)
    }

    @Provides
    fun provideAlarmDao(database: AppDatabase): AlarmDao = database.alarmDao()

    @Provides
    fun provideScheduleDao(database: AppDatabase): ScheduleDao = database.scheduleDao()

    @Provides
    fun providePlaceReminderDao(database: AppDatabase): PlaceReminderDao = database.placeReminderDao()

    @Provides
    fun provideItineraryDao(database: AppDatabase): ItineraryDao = database.itineraryDao()

    @Provides
    fun provideDangerDao(database: AppDatabase): DangerDao = database.dangerDao()

    @Provides
    fun provideTimeDao(database: AppDatabase): TimeDao = database.timeDao()

    @Provides
    fun providePresenceDao(database: AppDatabase): PresenceDao = database.presenceDao()

    @Provides
    fun provideHomeDao(database: AppDatabase): HomeDao = database.homeDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds
    @Singleton
    abstract fun bindPlaceHistoryStore(
        repository: PlaceHistoryRepository
    ): PlaceHistoryStore

    @Binds
    @Singleton
    abstract fun bindAlarmDataRepository(
        repository: AlarmRepository
    ): AlarmDataRepository

    @Binds
    @Singleton
    abstract fun bindPlaceReminderDataRepository(
        repository: PlaceReminderRepository
    ): PlaceReminderDataRepository

    @Binds
    @Singleton
    abstract fun bindPlaceReminderAttachmentStore(
        store: LocalPlaceReminderAttachmentStore
    ): PlaceReminderAttachmentStore

    @Binds
    @Singleton
    abstract fun bindGeocodingService(
        geocodingService: AndroidGeocodingService
    ): GeocodingService

    @Binds
    @Singleton
    abstract fun bindScheduleGateway(
        scheduleGateway: AlarmManagerScheduleGateway
    ): ScheduleGateway

    @Binds
    @Singleton
    abstract fun bindAlarmServiceStarter(
        alarmServiceStarter: AndroidAlarmServiceStarter
    ): AlarmServiceStarter

    @Binds
    @Singleton
    abstract fun bindAlarmTurnOffEffects(
        effects: AndroidAlarmTurnOffEffects
    ): AlarmTurnOffEffects

    @Binds
    @Singleton
    abstract fun bindWidgetUpdater(
        widgetUpdater: AppWidgetUpdater
    ): WidgetUpdater

    @Binds
    @Singleton
    abstract fun bindReviewPromptStore(
        repository: ReviewPromptRepository
    ): ReviewPromptStore

    @Binds
    @Singleton
    abstract fun bindReviewManagerProvider(
        provider: PlayReviewManagerProvider
    ): ReviewManagerProvider

    @Binds
    @Singleton
    abstract fun bindCurrentLocationRepository(
        repository: DefaultCurrentLocationRepository
    ): CurrentLocationRepository

    @Binds
    @Singleton
    abstract fun bindCurrentLocationClient(
        client: AndroidCurrentLocationClient
    ): CurrentLocationClient

    @Binds
    @Singleton
    abstract fun bindLocationPermissionChecker(
        checker: AndroidLocationPermissionChecker
    ): LocationPermissionChecker

    @Binds
    @Singleton
    abstract fun bindAlarmActivationPermissionChecker(
        checker: AndroidAlarmActivationPermissionChecker
    ): AlarmActivationPermissionChecker

    @Binds
    @Singleton
    abstract fun bindElapsedRealtimeNanosProvider(
        provider: SystemElapsedRealtimeNanosProvider
    ): ElapsedRealtimeNanosProvider

    @Binds
    @Singleton
    abstract fun bindPlaceSearchService(
        service: AndroidPlaceSearchService
    ): PlaceSearchService

    @Binds
    @Singleton
    abstract fun bindPlaceAutocompleteService(
        service: AndroidPlaceAutocompleteService
    ): PlaceAutocompleteService
}
