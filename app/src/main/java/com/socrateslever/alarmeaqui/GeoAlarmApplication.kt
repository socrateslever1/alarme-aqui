package com.socrateslever.alarmeaqui

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.util.Log
import androidx.appfunctions.service.AppFunctionConfiguration
import androidx.glance.appwidget.updateAll
import com.socrateslever.alarmeaqui.appfunctions.AppFunctionsEntryPoint
import com.socrateslever.alarmeaqui.appfunctions.GeoAlarmFunctions
import com.socrateslever.alarmeaqui.data.AppDatabase
import com.socrateslever.alarmeaqui.data.AlarmRepository
import com.socrateslever.alarmeaqui.data.LocalPlaceReminderAttachmentStore
import com.socrateslever.alarmeaqui.data.PlaceReminderRepository
import com.socrateslever.alarmeaqui.data.SettingsRepository
import com.socrateslever.alarmeaqui.data.TimeRepository
import com.socrateslever.alarmeaqui.data.PresenceRepository
import com.socrateslever.alarmeaqui.data.HomeRepository
import com.socrateslever.alarmeaqui.home.HomeGeofenceManager
import com.socrateslever.alarmeaqui.home.HomeMonitor
import com.socrateslever.alarmeaqui.presence.PresenceMonitor
import com.socrateslever.alarmeaqui.data.TripRepository
import com.socrateslever.alarmeaqui.service.ForgotGeofenceManager
import com.socrateslever.alarmeaqui.time.TimeScheduler
import com.socrateslever.alarmeaqui.service.PlaceReminderGeofenceManager
import dagger.hilt.android.EntryPointAccessors
import com.google.android.libraries.places.api.Places
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.socrateslever.alarmeaqui.widget.GeoAlarmGlanceWidget
import dagger.hilt.android.HiltAndroidApp
import kotlin.getValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

@HiltAndroidApp
class GeoAlarmApplication : Application(), AppFunctionConfiguration.Provider {
    companion object {
        private const val TAG = "GeoAlarmApplication"
    }
    val database by lazy { AppDatabase.getDatabase(this) }
    val repository by lazy { AlarmRepository(database.alarmDao(), database.scheduleDao()) }
    val placeReminderRepository by lazy {
        PlaceReminderRepository(database.placeReminderDao(), LocalPlaceReminderAttachmentStore(this))
    }
    val settingsRepository by lazy { SettingsRepository(this) }
    val tripRepository by lazy {
        TripRepository(
            database.itineraryDao(), database.dangerDao(),
            com.socrateslever.alarmeaqui.data.SharedDangerClient(this),
        )
    }
    val timeRepository by lazy { TimeRepository(database.timeDao()) }
    val presenceRepository by lazy { PresenceRepository(database.presenceDao()) }
    val homeRepository by lazy { HomeRepository(database.homeDao()) }
    private val appScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    override val appFunctionConfiguration: AppFunctionConfiguration by lazy {
        val entryPoint = EntryPointAccessors.fromApplication(this, AppFunctionsEntryPoint::class.java)
        AppFunctionConfiguration.Builder()
            .addEnclosingClassFactory(GeoAlarmFunctions::class.java) {
                GeoAlarmFunctions(entryPoint.startAlarmUseCase())
            }
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        applyDefaultLanguageOnce()

        // Initialize Places SDK only when a key is configured: the SDK throws
        // IllegalArgumentException on an empty key, which crashed the app on open
        // in builds without a Google Maps key. Search/autocomplete degrade to
        // empty results instead (see data/places services).
        if (BuildConfig.GOOGLE_MAPS_API_KEY.isNotBlank() && !Places.isInitialized()) {
            Places.initializeWithNewPlacesApiEnabled(
                this,
                BuildConfig.GOOGLE_MAPS_API_KEY,
                resources.configuration.locales[0],
            )
        }

        createNotificationChannel()
        PlaceReminderGeofenceManager(this, placeReminderRepository).syncEnabledReminders()
        // Alarme de horário, temporizadores e "esqueci ligado" voltam
        // a valer depois de reiniciar/atualizar o app.
        appScope.launch {
            runCatching { TimeScheduler(this@GeoAlarmApplication).rescheduleAll() }
            runCatching { ForgotGeofenceManager(this@GeoAlarmApplication).syncAll() }
            // Presença: religa as conferências em rajada se houver algo ligado.
            runCatching { PresenceMonitor.ensureScheduled(this@GeoAlarmApplication) }
            // Casa/Tuya: religa vigia de tempo ligado e cercas, se houver regra.
            runCatching { HomeMonitor.ensureScheduled(this@GeoAlarmApplication) }
            runCatching { HomeGeofenceManager(this@GeoAlarmApplication).syncAll() }
        }
        observeAlarmChangesAndRefreshWidgets()
    }

    /**
     * Alarme Aqui is a Brazilian app: Portuguese (Brazil) is the default.
     * Applied once; a language the user picks later in Settings is kept.
     */
    private fun applyDefaultLanguageOnce() {
        val prefs = getSharedPreferences("language_default", MODE_PRIVATE)
        if (prefs.getBoolean("pt_br_default_applied", false)) return
        prefs.edit().putBoolean("pt_br_default_applied", true).apply()
        val current = AppCompatDelegate.getApplicationLocales()
        val currentTag = if (current.isEmpty) "" else current.toLanguageTags()
        if (!currentTag.startsWith("pt", ignoreCase = true)) {
            AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags("pt-BR")
            )
        }
    }

    private fun observeAlarmChangesAndRefreshWidgets() {
        appScope.launch {
            repository.allAlarms
                .drop(1) // Skip initial load; only refresh on actual data change.
                .collect { alarms ->
                    Log.d(
                        TAG,
                        "Alarm flow changed count=${alarms.size} " +
                            "alarms=${alarms.joinToString(prefix = "[", postfix = "]") { "${it.id}:${it.iconKey}:${it.name}" }}"
                    )
                    GeoAlarmGlanceWidget().updateAll(this@GeoAlarmApplication)
                }
        }
    }

    private fun createNotificationChannel() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "geo_alarm_channel",
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = getString(R.string.notification_channel_desc)
                // Arrival alarm may bypass Do Not Disturb when the user
                // grants notification policy access; harmless otherwise.
                setBypassDnd(true)
            }
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }
}
