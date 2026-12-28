package com.socrateslever.alarmeaqui.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.socrateslever.alarmeaqui.GeoAlarmApplication
import com.socrateslever.alarmeaqui.R
import com.socrateslever.alarmeaqui.data.CountdownKind
import com.socrateslever.alarmeaqui.service.ForgotGeofenceManager
import com.socrateslever.alarmeaqui.service.RingingService
import com.socrateslever.alarmeaqui.time.TimeLogic
import com.socrateslever.alarmeaqui.time.TimeScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Disparo do alarme de horário, da soneca e dos temporizadores.
 * Quem toca é o RingingService (canal de alarme, tela cheia).
 */
class TimeAlarmReceiver : BroadcastReceiver() {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            val pending = goAsync()
            scope.launch {
                runCatching { TimeScheduler(context).rescheduleAll() }
                runCatching { ForgotGeofenceManager(context).syncAll() }
                pending.finish()
            }
            return
        }
        if (intent.action != TimeScheduler.ACTION_TIME_TRIGGER) return
        val kind = intent.getStringExtra(TimeScheduler.EXTRA_KIND) ?: return
        val id = intent.getStringExtra(TimeScheduler.EXTRA_ID) ?: return
        val pending = goAsync()
        scope.launch {
            runCatching { handle(context, kind, id) }
            pending.finish()
        }
    }

    private suspend fun handle(context: Context, kind: String, id: String) {
        val app = context.applicationContext as GeoAlarmApplication
        val repository = app.timeRepository
        val scheduler = TimeScheduler(context)
        when (kind) {
            TimeScheduler.KIND_CLOCK, TimeScheduler.KIND_SNOOZE -> {
                val alarm = repository.getClockAlarm(id) ?: return
                if (kind == TimeScheduler.KIND_CLOCK && !alarm.isEnabled) return
                startRinging(
                    context,
                    RingingService.KIND_CLOCK,
                    alarm.id,
                    alarm.name.ifBlank { context.getString(R.string.time_clock_title) },
                    context.getString(
                        R.string.time_clock_subtitle,
                        "%02d:%02d".format(alarm.hour, alarm.minute),
                    ),
                )
                if (kind == TimeScheduler.KIND_CLOCK) {
                    if (TimeLogic.staysEnabledAfterRing(alarm.daysMask)) {
                        // Semanal: já agenda a próxima ocorrência.
                        scheduler.scheduleClockAlarm(
                            alarm, System.currentTimeMillis() + 60_000L,
                        )
                    } else {
                        repository.updateClockAlarm(alarm.copy(isEnabled = false))
                    }
                }
            }
            TimeScheduler.KIND_COUNTDOWN -> {
                val countdown = repository.getCountdown(id) ?: return
                if (!countdown.isRunning) return
                repository.updateCountdown(countdown.copy(isRunning = false))
                val isForgot = countdown.kind == CountdownKind.ESQUECI.name
                startRinging(
                    context,
                    if (isForgot) RingingService.KIND_FORGOT else RingingService.KIND_TIMER,
                    countdown.id,
                    countdown.name,
                    context.getString(
                        if (isForgot) R.string.forgot_timer_done
                        else R.string.time_timer_done,
                    ),
                )
            }
        }
    }

    companion object {
        fun startRinging(
            context: Context,
            kind: String,
            id: String,
            title: String,
            subtitle: String,
        ) {
            val intent = Intent(context, RingingService::class.java).apply {
                action = RingingService.ACTION_RING
                putExtra(RingingService.EXTRA_KIND, kind)
                putExtra(RingingService.EXTRA_ID, id)
                putExtra(RingingService.EXTRA_TITLE, title)
                putExtra(RingingService.EXTRA_SUBTITLE, subtitle)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
