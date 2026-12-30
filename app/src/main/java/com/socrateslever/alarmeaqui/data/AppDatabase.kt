package com.socrateslever.alarmeaqui.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.AutoMigration

@Database(
    entities = [
        Alarm::class,
        AlarmSchedule::class,
        PlaceReminder::class,
        PlaceReminderItem::class,
        PlaceReminderAttachment::class,
        Itinerary::class,
        ItineraryStop::class,
        DangerPoint::class,
        ClockAlarm::class,
        Countdown::class,
        ForgotItem::class,
        BleDevice::class,
        HomeWifi::class,
        NetworkDevice::class,
        PresenceHistoryEntry::class,
        HomeDevice::class,
        HomeRule::class,
        HomeHistoryEntry::class
    ],
    version = 8,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8)
    ]
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun alarmDao(): AlarmDao
    abstract fun scheduleDao(): ScheduleDao
    abstract fun placeReminderDao(): PlaceReminderDao
    abstract fun itineraryDao(): ItineraryDao
    abstract fun dangerDao(): DangerDao
    abstract fun timeDao(): TimeDao
    abstract fun presenceDao(): PresenceDao
    abstract fun homeDao(): HomeDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "geo_alarm_database"
                )
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
