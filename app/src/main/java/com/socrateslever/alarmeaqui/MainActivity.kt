package com.socrateslever.alarmeaqui

import android.content.Intent
import android.app.KeyguardManager
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.socrateslever.alarmeaqui.appactions.AlarmTurnOffUseCase
import com.socrateslever.alarmeaqui.appactions.AppActionContract
import com.socrateslever.alarmeaqui.appactions.AppActionParsers
import com.socrateslever.alarmeaqui.appactions.AppActionResult
import com.socrateslever.alarmeaqui.appactions.CreateGeoAlarmUseCase
import com.socrateslever.alarmeaqui.appactions.CreateScheduleUseCase
import com.socrateslever.alarmeaqui.appactions.StartAlarmUseCase
import com.socrateslever.alarmeaqui.navigation.AppRoutes
import androidx.navigation.compose.rememberNavController
import com.socrateslever.alarmeaqui.data.OnboardingRepository
import com.socrateslever.alarmeaqui.data.SettingsRepository
import com.socrateslever.alarmeaqui.data.AppTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.socrateslever.alarmeaqui.data.location.CurrentLocationRepository
import com.socrateslever.alarmeaqui.navigation.AppNavHost
import com.socrateslever.alarmeaqui.service.GeoAlarmService
import com.socrateslever.alarmeaqui.share.SharedPlaceParser
import com.socrateslever.alarmeaqui.ui.theme.GeoAlarmTheme
import com.socrateslever.alarmeaqui.update.UpdateOverlay
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.socrateslever.alarmeaqui.ui.viewmodel.HomeAction
import com.socrateslever.alarmeaqui.ui.viewmodel.HomeViewModel
import com.socrateslever.alarmeaqui.widget.GeoAlarmGlanceWidget
import com.socrateslever.alarmeaqui.util.InAppReviewLauncher
import com.socrateslever.alarmeaqui.util.ReviewPromptCoordinator
import com.socrateslever.alarmeaqui.util.ReviewPromptLaunchConditions
import com.socrateslever.alarmeaqui.util.shouldLaunchPendingReview
import com.socrateslever.alarmeaqui.data.ReviewPromptStore
import androidx.glance.appwidget.updateAll
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    companion object {
        private const val TAG = "MainActivity"
        const val ACTION_ENABLE_ALARM_FROM_WIDGET = "ENABLE_ALARM_FROM_WIDGET"
        const val ACTION_OPEN_PLACE_REMINDER = "OPEN_PLACE_REMINDER"
        const val ACTION_OPEN_PLACE_REMINDER_PREVIEW = "OPEN_PLACE_REMINDER_PREVIEW"
        const val EXTRA_WIDGET_ALARM_ID = "WIDGET_ALARM_ID"
        const val EXTRA_PLACE_REMINDER_ID = "PLACE_REMINDER_ID"
    }

    @Inject
    lateinit var onboardingRepository: OnboardingRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var alarmTurnOffUseCase: AlarmTurnOffUseCase

    @Inject
    lateinit var inAppReviewLauncher: InAppReviewLauncher

    @Inject
    lateinit var reviewPromptCoordinator: ReviewPromptCoordinator

    @Inject
    lateinit var reviewPromptStore: ReviewPromptStore

    @Inject
    lateinit var createGeoAlarmUseCase: CreateGeoAlarmUseCase

    @Inject
    lateinit var createScheduleUseCase: CreateScheduleUseCase

    @Inject
    lateinit var startAlarmUseCase: StartAlarmUseCase

    @Inject
    lateinit var currentLocationRepository: CurrentLocationRepository

    private val homeViewModel: HomeViewModel by viewModels()
    private var isReviewHostReady = false
    private var reviewClaimJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        logSharedText(intent)

        val hasSeenOnboarding = runBlocking {
            onboardingRepository.hasSeenLocationOnboarding()
        }
        val requestedRoute = resolveRequestedRoute(intent)
        val startDestination = resolveStartDestination(hasSeenOnboarding)

        setContent {
            val appTheme by settingsRepository.appThemeFlow
                .collectAsState(initial = AppTheme.AUTOMATICO)
            GeoAlarmTheme(appTheme = appTheme) {
                val navController = rememberNavController()
                Box(modifier = Modifier.fillMaxSize()) {
                AppNavHost(
                    navController = navController,
                    startDestination = startDestination,
                    requestedDestination = requestedRoute,
                    onReviewHostReadyChanged = { ready ->
                        isReviewHostReady = ready
                        if (ready) tryLaunchPendingInAppReview()
                    },
                )
                UpdateOverlay()
                }

            }
        }

        if (savedInstanceState == null) {
            handleIntent(intent)
        }

        lifecycleScope.launch {
            currentLocationRepository.warmUp()
        }
        restoreActiveAlarmMonitoring()
    }

    /**
     * If an alarm is still enabled but the monitoring service died (reboot,
     * app update, process kill), ask it to restore. No-op when nothing is
     * enabled or the service is already monitoring.
     */
    private fun restoreActiveAlarmMonitoring() {
        val serviceIntent = Intent(this, GeoAlarmService::class.java).apply {
            action = GeoAlarmService.ACTION_RESTORE
        }
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        logSharedText(intent)
        if (resolveRequestedRoute(intent) != null) {
            recreate()
            return
        }
        handleIntent(intent)
    }

    override fun onPostResume() {
        super.onPostResume()
        tryLaunchPendingInAppReview()
    }

    private fun handleIntent(intent: Intent) {
        if (intent.action == GeoAlarmService.ACTION_CANCEL_ALARM) {
            val alarmId = intent.getStringExtra(GeoAlarmService.EXTRA_ALARM_ID)
            val isArrivedTurnOff = intent.getStringExtra(GeoAlarmService.EXTRA_CANCEL_SOURCE) ==
                GeoAlarmService.CANCEL_SOURCE_ARRIVAL_TURN_OFF
            if (!alarmId.isNullOrEmpty()) {
                lifecycleScope.launch {
                    val result = alarmTurnOffUseCase(alarmId, isArrivedTurnOff)
                    if (result.shouldRequestInAppReview) {
                        reviewPromptCoordinator.markPending()
                        tryLaunchPendingInAppReview()
                    }
                }
            }
        } else if (intent.action == ACTION_OPEN_PLACE_REMINDER) {
            recreate()
            return
        } else if (intent.action == ACTION_OPEN_PLACE_REMINDER_PREVIEW) {
            return
        } else if (intent.action == AppActionContract.ACTION_CREATE_GEO_ALARM) {
            handleCreateGeoAlarmIntent(intent)
        } else if (intent.action == AppActionContract.ACTION_CREATE_SCHEDULE) {
            handleCreateScheduleIntent(intent)
        } else if (intent.action == AppActionContract.ACTION_START_ALARM) {
            handleStartAlarmIntent(intent)
        } else if (intent.action == "ENABLE_ALARM_FROM_SCHEDULE") {
            val alarmId = intent.getStringExtra("ALARM_ID")
            if (!alarmId.isNullOrEmpty()) {
                homeViewModel.onAction(HomeAction.ScheduleIntentHandled(alarmId))
            }
        } else if (intent.action == ACTION_ENABLE_ALARM_FROM_WIDGET) {
            val alarmId = intent.getStringExtra(EXTRA_WIDGET_ALARM_ID)
            if (!alarmId.isNullOrEmpty()) {
                homeViewModel.onAction(HomeAction.ScheduleIntentHandled(alarmId))
                CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { GeoAlarmGlanceWidget().updateAll(this@MainActivity) }
            }
        } else if (intent.action == Intent.ACTION_SEND &&
            intent.type?.startsWith("text/plain") == true &&
            parseSharedPlace(intent) == null
        ) {
            logAndNotify("INVALID_SHARED_PLACE", getString(R.string.invalid_shared_place))
        }
    }

    private fun tryLaunchPendingInAppReview() {
        if (!canLaunchPendingInAppReview()) {
            return
        }
        reviewClaimJob = lifecycleScope.launch {
            if (!isReviewSurfaceAvailable() || !reviewPromptCoordinator.consumePending()) {
                return@launch
            }
            if (reviewPromptStore.reservePromptAttemptIfEligible()) {
                if (BuildConfig.DEBUG) {
                    Toast.makeText(
                        this@MainActivity,
                        R.string.debug_review_prompt_attempt,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                inAppReviewLauncher.launch(this@MainActivity)
            }
        }
    }

    private fun canLaunchPendingInAppReview(): Boolean {
        return shouldLaunchPendingReview(
            ReviewPromptLaunchConditions(
                isActivityResumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
                isDeviceLocked = getSystemService(KeyguardManager::class.java).isDeviceLocked,
                isHomeListReady = isReviewHostReady,
                hasPendingPrompt = reviewPromptCoordinator.hasPending(),
                isClaimInProgress = reviewClaimJob?.isActive == true,
            )
        )
    }

    private fun isReviewSurfaceAvailable(): Boolean =
        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            isReviewHostReady &&
            !getSystemService(KeyguardManager::class.java).isDeviceLocked

    private fun handleCreateGeoAlarmIntent(intent: Intent) {
        val name = intent.getStringExtra(AppActionContract.EXTRA_NAME)?.trim().orEmpty()
        val locationQuery = intent.getStringExtra(AppActionContract.EXTRA_LOCATION_QUERY)?.trim().orEmpty()
        val radius = intent.getDoubleExtra(AppActionContract.EXTRA_RADIUS_METERS, -1.0)
            .takeIf { it > 0 }

        CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val result = createGeoAlarmUseCase(
                CreateGeoAlarmUseCase.Request(
                    name = name,
                    locationQuery = locationQuery,
                    radiusMeters = radius
                )
            )
            runOnUiThread {
                when (result) {
                    is AppActionResult.Success -> {
                        logAndNotify("APP_ACTION_CREATE_GEO_ALARM_SUCCESS", getString(R.string.alarm_created_message, result.value.name))
                    }

                    is AppActionResult.Error -> {
                        logAndNotify(result.code, localizedAppActionMessage(result.code, result.message))
                    }
                }
            }
        }
    }

    private fun handleCreateScheduleIntent(intent: Intent) {
        val alarmName = intent.getStringExtra(AppActionContract.EXTRA_ALARM_NAME)?.trim().orEmpty()
        val daysFromArray = intent.getStringArrayListExtra(AppActionContract.EXTRA_DAYS_OF_WEEK).orEmpty()
        val daysFromString = AppActionParsers.parseDays(intent.getStringExtra(AppActionContract.EXTRA_DAYS_OF_WEEK))
        val parsedDays = AppActionParsers.parseDays(daysFromArray) + daysFromString
        val parsedTime = AppActionParsers.parseTime(intent.getStringExtra(AppActionContract.EXTRA_TIME))

        if (parsedTime == null) {
            logAndNotify("ERR_INVALID_TIME", getString(R.string.invalid_time_format))
            return
        }

        CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val result = createScheduleUseCase(
                CreateScheduleUseCase.Request(
                    alarmName = alarmName,
                    daysOfWeek = parsedDays,
                    time = parsedTime
                )
            )
            runOnUiThread {
                when (result) {
                    is AppActionResult.Success -> {
                        logAndNotify("APP_ACTION_CREATE_SCHEDULE_SUCCESS", getString(R.string.schedule_created_message, alarmName))
                    }

                    is AppActionResult.Error -> {
                        logAndNotify(result.code, localizedAppActionMessage(result.code, result.message))
                    }
                }
            }
        }
    }

    private fun localizedAppActionMessage(code: String, fallback: String): String {
        val resId = when (code) {
            "ERR_MISSING_PARAMS" -> R.string.app_action_missing_params
            "ERR_GEOCODE_FAILED" -> R.string.app_action_unable_resolve_location
            "ERR_DUPLICATE_ALARM" -> R.string.app_action_alarm_already_exists
            "ERR_ALARM_NOT_FOUND" -> R.string.app_action_alarm_not_found
            "ERR_ALARM_AMBIGUOUS" -> R.string.app_action_multiple_alarms
            "ERR_DUPLICATE_SCHEDULE" -> R.string.app_action_schedule_already_exists
            "ERR_EXACT_ALARM_PERMISSION_REQUIRED" -> R.string.app_action_exact_alarm_permission
            "ERR_PRECISE_LOCATION_PERMISSION_REQUIRED" -> R.string.app_action_precise_location_permission
            "ERR_BACKGROUND_LOCATION_PERMISSION_REQUIRED" -> R.string.app_action_background_location_permission
            else -> null
        }
        return resId?.let { getString(it) } ?: fallback
    }

    private fun logAndNotify(code: String, message: String) {
        Log.i(TAG, "AppActionResult[$code]: $message")
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun handleStartAlarmIntent(intent: Intent) {
        val alarmName = intent.getStringExtra(AppActionContract.EXTRA_ALARM_NAME)?.trim().orEmpty()

        CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val result = startAlarmUseCase(StartAlarmUseCase.Request(alarmName))
            runOnUiThread {
                when (result) {
                    is AppActionResult.Success -> {
                        logAndNotify("APP_ACTION_START_ALARM_SUCCESS", getString(R.string.alarm_started_message, result.value.name))
                        CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { GeoAlarmGlanceWidget().updateAll(this@MainActivity) }
                    }

                    is AppActionResult.Error -> {
                        logAndNotify(result.code, localizedAppActionMessage(result.code, result.message))
                    }
                }
            }
        }
    }

    private fun resolveStartDestination(hasSeenOnboarding: Boolean): AppRoutes {
        if (!hasSeenOnboarding) return AppRoutes.Onboarding
        return AppRoutes.Main
    }

    private fun resolveRequestedRoute(intent: Intent): AppRoutes? {
        if (intent.action == ACTION_OPEN_PLACE_REMINDER) {
            val reminderId = intent.getStringExtra(EXTRA_PLACE_REMINDER_ID)
            if (!reminderId.isNullOrBlank()) return AppRoutes.PlaceReminderDetail(reminderId)
        }
        if (intent.action == ACTION_OPEN_PLACE_REMINDER_PREVIEW) {
            val reminderId = intent.getStringExtra(EXTRA_PLACE_REMINDER_ID)
            if (!reminderId.isNullOrBlank()) return AppRoutes.PlaceReminderEdit(reminderId)
        }
        resolveSharedPlaceRoute(intent)?.let { return it }

        val data = intent.data ?: return null
        if (!isShortcutDeepLink(data)) return null

        return when (data.path) {
            "/add-alarm" -> AppRoutes.AlarmEdit()
            "/add-schedule" -> AppRoutes.ScheduleEdit()
            else -> null
        }
    }

    private fun resolveSharedPlaceRoute(intent: Intent): AppRoutes.AlarmEdit? {
        if (intent.action != Intent.ACTION_SEND || intent.type?.startsWith("text/plain") != true) {
            return null
        }
        val sharedPlace = parseSharedPlace(intent) ?: return null
        return AppRoutes.AlarmEdit(
            sharedPlaceQuery = sharedPlace.query,
            sharedPlaceSource = sharedPlace.source
        )
    }

    private fun parseSharedPlace(intent: Intent) =
        SharedPlaceParser.parse(sharedTextCandidates(intent))

    private fun sharedTextCandidates(intent: Intent): List<String> = buildList {
        intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.let(::add)
        intent.getCharSequenceExtra(Intent.EXTRA_TITLE)?.toString()?.let(::add)
        intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()?.let(::add)
        intent.clipData?.let { clipData ->
            for (index in 0 until clipData.itemCount) {
                clipData.getItemAt(index).text?.toString()?.let(::add)
            }
        }
    }.map(String::trim).filter(String::isNotEmpty).distinct()

    private fun logSharedText(intent: Intent) {
        if (
            BuildConfig.DEBUG &&
            intent.action == Intent.ACTION_SEND &&
            intent.type?.startsWith("text/plain") == true
        ) {
            Log.d(
                TAG,
                "Received share: type=${intent.type}, " +
                    "text=${intent.getCharSequenceExtra(Intent.EXTRA_TEXT)}, " +
                    "title=${intent.getCharSequenceExtra(Intent.EXTRA_TITLE)}, " +
                    "subject=${intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)}, " +
                    "clipItems=${intent.clipData?.itemCount ?: 0}, " +
                    "allText=${sharedTextCandidates(intent)}"
            )
        }
    }

    private fun isShortcutDeepLink(uri: Uri): Boolean {
        return uri.scheme == "geoalarm" && uri.host == "shortcut"
    }
}
