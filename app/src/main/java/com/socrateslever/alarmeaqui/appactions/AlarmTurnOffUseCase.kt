package com.socrateslever.alarmeaqui.appactions

import android.content.Context
import com.socrateslever.alarmeaqui.data.AlarmDataRepository
import com.socrateslever.alarmeaqui.data.SettingsRepository
import com.socrateslever.alarmeaqui.data.ReviewPromptStore
import com.socrateslever.alarmeaqui.service.GeoAlarmContract
import com.socrateslever.alarmeaqui.utils.PaymentShortcutNotifier
import com.socrateslever.alarmeaqui.widget.WidgetUpdater
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class AlarmTurnOffResult(
    val shouldRequestInAppReview: Boolean = false,
)

@Singleton
class AlarmTurnOffUseCase @Inject constructor(
    private val repository: AlarmDataRepository,
    private val effects: AlarmTurnOffEffects,
    private val reviewPromptStore: ReviewPromptStore,
) {
    private val turnOffMutex = Mutex()

    suspend operator fun invoke(
        alarmId: String,
        trackArrivedTurnOff: Boolean,
    ): AlarmTurnOffResult = turnOffMutex.withLock {
        var wasEnabled = alarmId == GeoAlarmContract.TEST_ALARM_ID
        var shouldEvaluateReviewPrompt = false
        var cleanupConfirmed = false

        try {
            if (alarmId != GeoAlarmContract.TEST_ALARM_ID) {
                repository.getAlarm(alarmId)?.let { alarm ->
                    wasEnabled = alarm.isEnabled
                    if (alarm.isEnabled) {
                        repository.update(alarm.copy(isEnabled = false))
                    }
                }
            }

            if (trackArrivedTurnOff && wasEnabled) {
                effects.onArrivedTurnOff()
                shouldEvaluateReviewPrompt = alarmId != GeoAlarmContract.TEST_ALARM_ID
            }
        } finally {
            try {
                cleanupConfirmed = effects.stopCurrentAlarm(alarmId)
            } finally {
                effects.refreshWidgets()
            }
        }

        val shouldRequestInAppReview = shouldEvaluateReviewPrompt && cleanupConfirmed && runCatching {
            reviewPromptStore.recordSuccessfulArrivalAndCheckEligibility()
        }.getOrDefault(false)

        AlarmTurnOffResult(shouldRequestInAppReview)
    }
}

interface AlarmTurnOffEffects {
    suspend fun onArrivedTurnOff()
    suspend fun stopCurrentAlarm(alarmId: String): Boolean
    suspend fun refreshWidgets()
}

class AndroidAlarmTurnOffEffects @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val alarmServiceStarter: AlarmServiceStarter,
    private val widgetUpdater: WidgetUpdater,
) : AlarmTurnOffEffects {
    override suspend fun onArrivedTurnOff() {
        settingsRepository.paymentShortcutFlow.first()
            ?.let { PaymentShortcutNotifier.show(context, it) }
    }

    override suspend fun stopCurrentAlarm(alarmId: String): Boolean =
        alarmServiceStarter.stopCurrentAlarm(alarmId)

    override suspend fun refreshWidgets() {
        widgetUpdater.refreshAll()
    }
}
