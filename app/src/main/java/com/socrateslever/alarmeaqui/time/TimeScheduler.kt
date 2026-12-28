package com.socrateslever.alarmeaqui.time

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.socrateslever.alarmeaqui.GeoAlarmApplication
import com.socrateslever.alarmeaqui.MainActivity
import com.socrateslever.alarmeaqui.data.ClockAlarm
import com.socrateslever.alarmeaqui.data.Countdown
import com.socrateslever.alarmeaqui.receiver.TimeAlarmReceiver
import com.socrateslever.alarmeaqui.util.ExactAlarmPermissionHelper

/**
 * Agenda alarme de horário (setAlarmClock, o mesmo do relógio do
 * sistema), temporizadores e soneca. Sem permissão de alarme exato,
 * cai para janela de 10 minutos em vez de falhar calado.
 */
class TimeScheduler(private val context: Context) {
    private val appContext = context.applicationContext
    private val alarmManager =
        appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val repository
        get() = (appContext as GeoAlarmApplication).timeRepository

    companion object {
        const val ACTION_TIME_TRIGGER =
            "com.socrateslever.alarmeaqui.ACTION_TIME_TRIGGER"
        const val EXTRA_KIND = "extra_kind"
        const val EXTRA_ID = "extra_id"
        const val KIND_CLOCK = "clock"
        const val KIND_COUNTDOWN = "countdown"
        const val KIND_SNOOZE = "snooze"
    }

    private fun pendingIntent(kind: String, id: String): PendingIntent {
        val intent = Intent(appContext, TimeAlarmReceiver::class.java).apply {
            action = ACTION_TIME_TRIGGER
            putExtra(EXTRA_KIND, kind)
            putExtra(EXTRA_ID, id)
        }
        return PendingIntent.getBroadcast(
            appContext,
            (kind + id).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun scheduleExact(triggerAtMillis: Long, kind: String, id: String) {
        val pending = pendingIntent(kind, id)
        if (ExactAlarmPermissionHelper.canScheduleExactAlarms(appContext)) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP, triggerAtMillis, pending,
            )
        } else {
            Log.w("TimeScheduler", "Sem alarme exato: janela de 10 min para $kind/$id")
            alarmManager.setWindow(
                AlarmManager.RTC_WAKEUP, triggerAtMillis, 10 * 60_000L, pending,
            )
        }
    }

    /** Agenda (ou cancela) o próximo disparo do alarme de horário. */
    fun scheduleClockAlarm(alarm: ClockAlarm, nowMillis: Long = System.currentTimeMillis()) {
        if (!alarm.isEnabled) {
            cancelClockAlarm(alarm.id)
            return
        }
        val trigger = TimeLogic.nextClockTriggerMillis(
            alarm.hour, alarm.minute, alarm.daysMask, nowMillis,
        ) ?: return
        val showIntent = PendingIntent.getActivity(
            appContext,
            ("show" + alarm.id).hashCode(),
            Intent(appContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (ExactAlarmPermissionHelper.canScheduleExactAlarms(appContext)) {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(trigger, showIntent),
                pendingIntent(KIND_CLOCK, alarm.id),
            )
        } else {
            scheduleExact(trigger, KIND_CLOCK, alarm.id)
        }
    }

    fun cancelClockAlarm(id: String) {
        alarmManager.cancel(pendingIntent(KIND_CLOCK, id))
        alarmManager.cancel(pendingIntent(KIND_SNOOZE, id))
    }

    fun scheduleSnooze(alarmId: String, snoozeMinutes: Int) {
        scheduleExact(
            TimeLogic.snoozeTriggerMillis(System.currentTimeMillis(), snoozeMinutes),
            KIND_SNOOZE,
            alarmId,
        )
    }

    fun scheduleCountdown(countdown: Countdown) {
        if (!countdown.isRunning) {
            cancelCountdown(countdown.id)
            return
        }
        scheduleExact(countdown.endsAtMillis, KIND_COUNTDOWN, countdown.id)
    }

    fun cancelCountdown(id: String) {
        alarmManager.cancel(pendingIntent(KIND_COUNTDOWN, id))
    }

    /** Depois de reiniciar/atualizar: reagenda tudo que estava valendo. */
    suspend fun rescheduleAll() {
        repository.enabledClockAlarms().forEach { scheduleClockAlarm(it) }
        val now = System.currentTimeMillis()
        repository.runningCountdownsOnce().forEach { countdown ->
            if (countdown.endsAtMillis > now) {
                scheduleCountdown(countdown)
            }
            // Vencido com o aparelho desligado: o receiver trata ao abrir
            // o app pela tela Tempo (contagem zerada continua visível).
        }
    }
}
