package com.socrateslever.alarmeaqui.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.socrateslever.alarmeaqui.presence.PresenceMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Acorda a conferência de presença: rajada Bluetooth, Wi-Fi de casa e
 * varredura econômica da rede. Também religa o agendamento depois de
 * reiniciar o aparelho ou atualizar o app.
 */
class PresenceCheckReceiver : BroadcastReceiver() {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        scope.launch {
            runCatching {
                when (intent.action) {
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_MY_PACKAGE_REPLACED,
                    -> PresenceMonitor.ensureScheduled(context)
                    else -> PresenceMonitor.runCheck(context)
                }
            }
            pending.finish()
        }
    }
}
