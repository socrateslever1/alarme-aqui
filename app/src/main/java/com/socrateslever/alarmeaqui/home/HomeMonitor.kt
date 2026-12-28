package com.socrateslever.alarmeaqui.home

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.socrateslever.alarmeaqui.GeoAlarmApplication
import com.socrateslever.alarmeaqui.MainActivity
import com.socrateslever.alarmeaqui.R
import com.socrateslever.alarmeaqui.data.toTuyaDevice
import com.socrateslever.alarmeaqui.receiver.HomeCheckReceiver
import com.socrateslever.alarmeaqui.service.RingingService
import com.socrateslever.alarmeaqui.util.ExactAlarmPermissionHelper

/**
 * Vigia do "ligado tempo demais": conferência espaçada (5 min) só
 * dos aparelhos que têm regra ligada, só com a conta conectada.
 * Nada de busca contínua; sem regra ou sem credencial, não agenda.
 */
object HomeMonitor {
    const val ACTION_CHECK = "com.socrateslever.alarmeaqui.ACTION_HOME_CHECK"
    const val CHECK_INTERVAL_MILLIS = 5 * 60_000L
    private const val REQUEST_CODE = 7418
    private const val CHANNEL_ID = "home_alerts"

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, HomeCheckReceiver::class.java).apply {
            action = ACTION_CHECK
        }
        return PendingIntent.getBroadcast(
            context, REQUEST_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    suspend fun ensureScheduled(context: Context) {
        val app = context.applicationContext as GeoAlarmApplication
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val hasTempoRule = app.homeRepository.enabledRealRules()
            .any { it.kind == HomeRuleKind.TEMPO_LIGADO.name }
        val connected = TuyaCredentialStore(context).hasCredentials()
        if (!hasTempoRule || !connected) {
            alarmManager.cancel(pendingIntent(context))
            return
        }
        val triggerAt = System.currentTimeMillis() + CHECK_INTERVAL_MILLIS
        if (ExactAlarmPermissionHelper.canScheduleExactAlarms(context)) {
            runCatching {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent(context),
                )
            }.onFailure {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent(context),
                )
            }
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent(context),
            )
        }
    }

    suspend fun runCheck(context: Context) {
        val app = context.applicationContext as GeoAlarmApplication
        val repository = app.homeRepository
        val credentials = TuyaCredentialStore(context).load() ?: return
        val rules = repository.enabledRealRules()
            .filter { it.kind == HomeRuleKind.TEMPO_LIGADO.name }
        if (rules.isEmpty()) return
        val client = TuyaClient(credentials)
        val now = System.currentTimeMillis()
        for (rule in rules) {
            val stored = repository.getDevice(rule.deviceId) ?: continue
            val fresh = runCatching { client.refreshDeviceState(stored.toTuyaDevice()) }
                .getOrNull() ?: continue
            val previousIsOn = when (stored.isOn) {
                1 -> true
                0 -> false
                else -> null
            }
            val onSince = nextOnSinceMillis(
                previousIsOn, stored.onSinceMillis, fresh.isOn, now,
            )
            var updated = stored.copy(
                online = fresh.online,
                switchCode = fresh.switchCode.orEmpty(),
                isOn = when (fresh.isOn) {
                    true -> 1
                    false -> 0
                    null -> stored.isOn
                },
                onSinceMillis = onSince,
                lastCheckedAtMillis = now,
            )
            if (shouldAlertOnTooLong(
                    isOn = fresh.isOn,
                    onSinceMillis = onSince,
                    nowMillis = now,
                    limitMinutes = rule.limitMinutes,
                    lastAlertedOnSinceMillis = stored.lastAlertedOnSinceMillis,
                )
            ) {
                updated = updated.copy(lastAlertedOnSinceMillis = onSince)
                val title = context.getString(
                    R.string.home_too_long_title, stored.name,
                )
                val text = context.getString(
                    R.string.home_too_long_text, rule.limitMinutes,
                )
                repository.addHistory(title)
                alert(context, rule.id, rule.alertMode, title, text)
            }
            repository.updateDevice(updated)
        }
    }

    fun alert(
        context: Context,
        id: String,
        alertMode: String,
        title: String,
        text: String,
    ) {
        if (alertMode == HomeAlertMode.ALARME.name) {
            val intent = Intent(context, RingingService::class.java).apply {
                action = RingingService.ACTION_RING
                putExtra(RingingService.EXTRA_KIND, RingingService.KIND_HOME)
                putExtra(RingingService.EXTRA_ID, id)
                putExtra(RingingService.EXTRA_TITLE, title)
                putExtra(RingingService.EXTRA_SUBTITLE, text)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { notifyHome(context, id.hashCode(), title, text) }
        } else {
            notifyHome(context, id.hashCode(), title, text)
        }
    }

    fun notifyHome(context: Context, id: Int, title: String, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.home_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.home_channel_desc)
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
        val openIntent = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .setVibrate(longArrayOf(0, 250, 150, 250))
            .build()
        runCatching { manager.notify(id, notification) }
    }
}
