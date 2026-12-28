package com.socrateslever.alarmeaqui.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.socrateslever.alarmeaqui.GeoAlarmApplication
import com.socrateslever.alarmeaqui.R
import com.socrateslever.alarmeaqui.data.toTuyaDevice
import com.socrateslever.alarmeaqui.home.HomeGeofenceManager
import com.socrateslever.alarmeaqui.home.HomeMonitor
import com.socrateslever.alarmeaqui.home.HomeRuleKind
import com.socrateslever.alarmeaqui.home.TuyaClient
import com.socrateslever.alarmeaqui.home.TuyaCredentialStore
import com.socrateslever.alarmeaqui.home.geofenceActionOn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Acorda a conferência de "ligado tempo demais" e religa os
 * agendamentos da Casa depois de reiniciar/atualizar o app.
 */
class HomeCheckReceiver : BroadcastReceiver() {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        scope.launch {
            runCatching {
                when (intent.action) {
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_MY_PACKAGE_REPLACED,
                    -> {
                        HomeMonitor.ensureScheduled(context)
                        HomeGeofenceManager(context).syncAll()
                    }
                    else -> {
                        HomeMonitor.runCheck(context)
                        HomeMonitor.ensureScheduled(context)
                    }
                }
            }
            pending.finish()
        }
    }
}

/** Chegou/saiu do raio: comanda o aparelho da regra e registra. */
class HomeGeofenceReceiver : BroadcastReceiver() {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return
        val transition = event.geofenceTransition
        if (transition != Geofence.GEOFENCE_TRANSITION_ENTER &&
            transition != Geofence.GEOFENCE_TRANSITION_EXIT
        ) {
            return
        }
        val ids = event.triggeringGeofences
            ?.mapNotNull { HomeGeofenceManager.ruleIdFromRequestId(it.requestId) }
            .orEmpty()
        if (ids.isEmpty()) return
        val pending = goAsync()
        scope.launch {
            runCatching { execute(context, ids, transition) }
            pending.finish()
        }
    }

    private suspend fun execute(context: Context, ruleIds: List<String>, transition: Int) {
        val app = context.applicationContext as GeoAlarmApplication
        val repository = app.homeRepository
        val credentials = TuyaCredentialStore(context).load() ?: return
        val client = TuyaClient(credentials)
        for (ruleId in ruleIds) {
            val rule = repository.getRule(ruleId) ?: continue
            if (!rule.isEnabled || rule.simulated) continue
            val kind = runCatching { HomeRuleKind.valueOf(rule.kind) }.getOrNull()
                ?: continue
            val expectedTransition = when (kind) {
                HomeRuleKind.AO_CHEGAR -> Geofence.GEOFENCE_TRANSITION_ENTER
                HomeRuleKind.AO_SAIR -> Geofence.GEOFENCE_TRANSITION_EXIT
                HomeRuleKind.TEMPO_LIGADO -> continue
            }
            if (transition != expectedTransition) continue
            val turnOn = geofenceActionOn(kind, rule.turnOn) ?: continue
            val stored = repository.getDevice(rule.deviceId)
            val device = stored?.toTuyaDevice()?.copy(
                switchCode = rule.switchCode.takeIf { it.isNotBlank() }
                    ?: stored.switchCode.takeIf { it.isNotBlank() },
                // A cerca não pode falhar por um "offline" velho no
                // cache: quem decide é a resposta da Tuya agora.
                online = true,
            ) ?: continue
            val result = runCatching { client.setDeviceOn(device, turnOn) }
            if (result.isSuccess) {
                val title = context.getString(
                    if (turnOn) R.string.home_rule_turned_on else R.string.home_rule_turned_off,
                    rule.deviceName,
                )
                repository.addHistory(title)
                if (stored != null) {
                    repository.updateDevice(
                        stored.copy(
                            isOn = if (turnOn) 1 else 0,
                            onSinceMillis = if (turnOn) {
                                System.currentTimeMillis()
                            } else {
                                0L
                            },
                            lastCheckedAtMillis = System.currentTimeMillis(),
                        ),
                    )
                }
                HomeMonitor.notifyHome(
                    context, rule.id.hashCode(), title,
                    context.getString(
                        if (kind == HomeRuleKind.AO_CHEGAR) {
                            R.string.home_rule_arrived_text
                        } else {
                            R.string.home_rule_left_text
                        },
                    ),
                )
            } else {
                val title = context.getString(
                    R.string.home_rule_failed_title, rule.deviceName,
                )
                repository.addHistory(title)
                HomeMonitor.notifyHome(
                    context, rule.id.hashCode(), title,
                    context.getString(R.string.home_rule_failed_text),
                )
            }
        }
    }
}
