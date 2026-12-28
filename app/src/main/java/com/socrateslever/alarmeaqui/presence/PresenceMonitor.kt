package com.socrateslever.alarmeaqui.presence

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.socrateslever.alarmeaqui.GeoAlarmApplication
import com.socrateslever.alarmeaqui.MainActivity
import com.socrateslever.alarmeaqui.R
import com.socrateslever.alarmeaqui.data.BleDevice
import com.socrateslever.alarmeaqui.data.HomeWifi
import com.socrateslever.alarmeaqui.data.NetworkDevice
import com.socrateslever.alarmeaqui.data.PresenceAlertMode
import com.socrateslever.alarmeaqui.receiver.PresenceCheckReceiver
import com.socrateslever.alarmeaqui.service.RingingService
import com.socrateslever.alarmeaqui.util.ExactAlarmPermissionHelper
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Monitor de presença em rajadas econômicas: nada de busca contínua.
 * Um alarme do sistema acorda o app a cada poucos minutos só quando há
 * algo ligado para vigiar; cada conferência faz uma rajada curta de
 * Bluetooth (6s), lê o Wi-Fi atual e, no máximo a cada 15 min estando
 * na rede de casa, sonda a rede local. Sem GPS contínuo.
 */
object PresenceMonitor {
    private const val TAG = "PresenceMonitor"
    const val ACTION_CHECK = "com.socrateslever.alarmeaqui.ACTION_PRESENCE_CHECK"
    private const val REQUEST_CODE = 7317
    private const val CHANNEL_ID = "presence_alerts"
    private const val PREFS = "presence_state"
    private const val KEY_LAST_SSID = "last_ssid"
    private const val KEY_HAS_BASELINE = "has_ssid_baseline"

    const val CHECK_INTERVAL_MILLIS = 2 * 60_000L
    const val BLE_BURST_MILLIS = 6_000L
    const val SWEEP_INTERVAL_MILLIS = 15 * 60_000L

    // ---- Agendamento ----

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, PresenceCheckReceiver::class.java).apply {
            action = ACTION_CHECK
        }
        return PendingIntent.getBroadcast(
            context, REQUEST_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * Agenda a próxima conferência se houver algo para vigiar; senão
     * cancela e o app não acorda à toa.
     */
    suspend fun ensureScheduled(context: Context) {
        val app = context.applicationContext as GeoAlarmApplication
        val repository = app.presenceRepository
        val hasBle = repository.enabledBleDevices().isNotEmpty()
        val home = repository.getHomeWifi()
        val hasWifi = home != null && home.isEnabled && home.ssid.isNotBlank()
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        if (!hasBle && !hasWifi) {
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

    // ---- Conferência completa ----

    suspend fun runCheck(context: Context, manualSweep: Boolean = false) {
        val app = context.applicationContext as GeoAlarmApplication
        val repository = app.presenceRepository
        val home = repository.getHomeWifi()
        val now = System.currentTimeMillis()

        // Wi-Fi de casa: leitura instantânea, sem GPS.
        var atHome = false
        if (home != null && home.ssid.isNotBlank()) {
            val currentSsid = currentSsid(context)
            atHome = normalizeSsid(currentSsid) == normalizeSsid(home.ssid)
            if (home.isEnabled) {
                checkHomeWifiTransition(context, home, currentSsid)
            } else {
                rememberSsid(context, currentSsid)
            }
        }

        // Rede local: só em casa, no máximo a cada 15 min (ou manual).
        val sweepDue = home != null && atHome &&
            (manualSweep ||
                (home.watchStrangers &&
                    now - home.lastSweepAtMillis >= SWEEP_INTERVAL_MILLIS))
        var sweepRan = false
        if (sweepDue) {
            runNetworkSweep(context, home!!)
            sweepRan = true
        }

        // Bluetooth: rajada curta filtrada nos aparelhos cadastrados.
        // No ciclo da varredura a rajada espera o próximo: conferência
        // curta não segura o aparelho acordado à toa.
        val devices = repository.enabledBleDevices()
        if (devices.isNotEmpty() && !sweepRan) {
            checkBleDevices(context, devices)
        }

        ensureScheduled(context)
    }

    // ---- Wi-Fi de casa ----

    fun currentSsid(context: Context): String? {
        val wifiManager = context.applicationContext
            .getSystemService(WifiManager::class.java) ?: return null
        @Suppress("DEPRECATION")
        val info = runCatching { wifiManager.connectionInfo }.getOrNull()
        return normalizeSsid(info?.ssid)
    }

    /** Redes já vistas pelo aparelho (cache do sistema), para escolher. */
    fun knownSsids(context: Context): List<String> {
        val wifiManager = context.applicationContext
            .getSystemService(WifiManager::class.java) ?: return emptyList()
        @Suppress("DEPRECATION")
        val results = runCatching { wifiManager.scanResults }.getOrNull().orEmpty()
        return results.mapNotNull { normalizeSsid(it.SSID) }.distinct().sorted()
    }

    fun isOnWifi(context: Context): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
            ?: return false
        val network = connectivity.activeNetwork ?: return false
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun rememberSsid(context: Context, ssid: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_LAST_SSID, ssid)
            .putBoolean(KEY_HAS_BASELINE, true)
            .apply()
    }

    /** Ao cadastrar/trocar a rede de casa, a base passa a ser agora. */
    fun resetWifiBaseline(context: Context) {
        rememberSsid(context, currentSsid(context))
    }

    private suspend fun checkHomeWifiTransition(
        context: Context,
        home: HomeWifi,
        currentSsid: String?,
    ) {
        // Conectado no Wi-Fi mas sem conseguir ler o nome (permissão de
        // localização revogada, por exemplo): não é "saiu de casa".
        if (currentSsid == null && isOnWifi(context)) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val hasBaseline = prefs.getBoolean(KEY_HAS_BASELINE, false)
        val previous = if (hasBaseline) prefs.getString(KEY_LAST_SSID, null) else null
        val event = if (hasBaseline) {
            homeWifiEvent(previous, currentSsid, home.ssid)
        } else {
            null
        }
        rememberSsid(context, currentSsid)
        if (event == null) return
        val app = context.applicationContext as GeoAlarmApplication
        when (event) {
            PresenceEvent.ARRIVED -> {
                val title = context.getString(R.string.presence_wifi_arrived_title)
                app.presenceRepository.addHistory("WIFI_CHEGOU", title)
                if (home.alertOnArrive) {
                    notifyPresence(
                        context,
                        id = 7401,
                        title = title,
                        text = context.getString(
                            R.string.presence_wifi_arrived_text, home.ssid,
                        ),
                    )
                }
            }
            PresenceEvent.LEFT -> {
                val title = context.getString(R.string.presence_wifi_left_title)
                app.presenceRepository.addHistory("WIFI_SAIU", title)
                if (home.alertOnLeave) {
                    notifyPresence(
                        context,
                        id = 7402,
                        title = title,
                        text = context.getString(
                            R.string.presence_wifi_left_text, home.ssid,
                        ),
                    )
                }
            }
        }
    }

    // ---- Bluetooth ----

    fun hasBluetoothScanPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.BLUETOOTH_SCAN,
        ) == PackageManager.PERMISSION_GRANTED

    fun isBluetoothOn(context: Context): Boolean {
        val manager = context.getSystemService(BluetoothManager::class.java)
        return manager?.adapter?.isEnabled == true
    }

    data class FoundDevice(
        val address: String,
        val name: String?,
        val rssi: Int,
    )

    /**
     * Rajada de busca. Com [onlyAddresses] filtra nos cadastrados
     * (monitoramento); sem filtro é a busca da tela de cadastro.
     * Devolve o sinal mais forte visto de cada endereço.
     */
    suspend fun scanBle(
        context: Context,
        durationMillis: Long,
        onlyAddresses: Set<String>? = null,
        onFound: ((FoundDevice) -> Unit)? = null,
    ): Map<String, FoundDevice> {
        if (!hasBluetoothScanPermission(context)) return emptyMap()
        val manager = context.getSystemService(BluetoothManager::class.java)
        val scanner = manager?.adapter?.takeIf { it.isEnabled }
            ?.bluetoothLeScanner ?: return emptyMap()
        val found = linkedMapOf<String, FoundDevice>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val address = result.device?.address ?: return
                val name = result.scanRecord?.deviceName?.takeIf { it.isNotBlank() }
                val previous = found[address]
                val best = FoundDevice(
                    address = address,
                    name = name ?: previous?.name,
                    rssi = maxOf(result.rssi, previous?.rssi ?: result.rssi),
                )
                found[address] = best
                onFound?.invoke(best)
            }

            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "Busca Bluetooth falhou: $errorCode")
            }
        }
        val filters = onlyAddresses?.map { address ->
            ScanFilter.Builder().setDeviceAddress(address).build()
        }
        val settings = ScanSettings.Builder()
            .setScanMode(
                if (onlyAddresses == null) {
                    ScanSettings.SCAN_MODE_LOW_LATENCY
                } else {
                    ScanSettings.SCAN_MODE_BALANCED
                }
            )
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()
        val started = runCatching {
            scanner.startScan(filters, settings, callback)
        }.isSuccess
        if (!started) return emptyMap()
        try {
            delay(durationMillis)
        } finally {
            runCatching { scanner.stopScan(callback) }
        }
        return found
    }

    private suspend fun checkBleDevices(context: Context, devices: List<BleDevice>) {
        // Bluetooth desligado ou permissão revogada não é "saiu de perto":
        // sem poder procurar, a conferência simplesmente não acontece.
        if (!hasBluetoothScanPermission(context) || !isBluetoothOn(context)) return
        val app = context.applicationContext as GeoAlarmApplication
        val repository = app.presenceRepository
        val found = scanBle(
            context,
            BLE_BURST_MILLIS,
            onlyAddresses = devices.map { it.address.uppercase() }.toSet(),
        )
        val now = System.currentTimeMillis()
        for (device in devices) {
            val seen = found[device.address.uppercase()]
            val config = HysteresisConfig(
                enterRssi = device.enterRssi,
                exitRssi = device.exitRssi,
            )
            val state = runCatching {
                PresenceState.valueOf(device.lastState)
            }.getOrDefault(PresenceState.UNKNOWN)
            val result = hysteresisStep(
                state = state,
                pendingSinceMillis = device.pendingSinceMillis,
                rssi = seen?.rssi,
                nowMillis = now,
                config = config,
            )
            repository.updateBleDevice(
                device.copy(
                    lastState = result.state.name,
                    pendingSinceMillis = result.pendingSinceMillis,
                    lastSeenAtMillis = if (seen != null) now else device.lastSeenAtMillis,
                    lastRssi = seen?.rssi ?: device.lastRssi,
                )
            )
            when (result.event) {
                PresenceEvent.ARRIVED -> {
                    val title = context.getString(
                        R.string.presence_arrived_title, device.name,
                    )
                    repository.addHistory("BLE_CHEGOU", title)
                    if (device.alertOnArrive) {
                        alertDevice(
                            context, device, title,
                            context.getString(R.string.presence_arrived_text),
                        )
                    }
                }
                PresenceEvent.LEFT -> {
                    val title = context.getString(
                        R.string.presence_left_title, device.name,
                    )
                    repository.addHistory("BLE_SAIU", title)
                    if (device.alertOnLeave) {
                        alertDevice(
                            context, device, title,
                            context.getString(R.string.presence_left_text),
                        )
                    }
                }
                null -> Unit
            }
        }
    }

    private fun alertDevice(
        context: Context,
        device: BleDevice,
        title: String,
        text: String,
    ) {
        if (device.alertMode == PresenceAlertMode.ALARME.name) {
            val intent = Intent(context, RingingService::class.java).apply {
                action = RingingService.ACTION_RING
                putExtra(RingingService.EXTRA_KIND, RingingService.KIND_PRESENCE)
                putExtra(RingingService.EXTRA_ID, device.id)
                putExtra(RingingService.EXTRA_TITLE, title)
                putExtra(RingingService.EXTRA_SUBTITLE, text)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure {
                    // Sem poder tocar como alarme agora, avisa forte mesmo assim.
                    notifyPresence(context, device.id.hashCode(), title, text)
                }
        } else {
            notifyPresence(context, device.id.hashCode(), title, text)
        }
    }

    // ---- Rede local ----

    /** IP local na rede Wi-Fi, quando houver. */
    fun localIpv4(context: Context): String? {
        val wifiManager = context.applicationContext
            .getSystemService(WifiManager::class.java)
        @Suppress("DEPRECATION")
        val wifiIp = wifiManager?.connectionInfo?.ipAddress ?: 0
        if (wifiIp != 0) {
            val ip = listOf(
                wifiIp and 0xFF,
                wifiIp shr 8 and 0xFF,
                wifiIp shr 16 and 0xFF,
                wifiIp shr 24 and 0xFF,
            ).joinToString(".")
            if (isPrivateIpv4(ip)) return ip
        }
        return runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .mapNotNull { it.hostAddress }
                .firstOrNull { isPrivateIpv4(it) }
        }.getOrNull()
    }

    /**
     * Varredura econômica da rede de casa: sondagem da sub-rede /24
     * (ping/TCP curto, em paralelo com teto) + nomes anunciados por
     * mDNS. Sem root e sem ler tabela ARP — por isso a identidade é
     * nome anunciado ou IP, e nem todo aparelho responde.
     */
    suspend fun runNetworkSweep(context: Context, home: HomeWifi): Int {
        val app = context.applicationContext as GeoAlarmApplication
        val repository = app.presenceRepository
        val ownIp = localIpv4(context) ?: return 0
        val discovered = discoverNetworkDevices(context, ownIp)

        val existing = repository.networkDevicesOnce()
        val existingByKey = existing.associateBy { it.key }
        val baseline = home.lastSweepAtMillis == 0L
        val classification = classifyNetworkDevices(
            discovered = discovered,
            existingStatusByKey = existingByKey.mapValues {
                runCatching { NetworkDeviceStatus.valueOf(it.value.status) }
                    .getOrDefault(NetworkDeviceStatus.ESTRANHO)
            },
            baseline = baseline,
        )
        val now = System.currentTimeMillis()
        val rows = discovered.map { device ->
            val old = existingByKey[device.key]
            NetworkDevice(
                key = device.key,
                name = old?.name.orEmpty(),
                hostname = device.hostname ?: old?.hostname.orEmpty(),
                lastIp = device.ip,
                status = (classification.statusByKey[device.key]
                    ?: NetworkDeviceStatus.ESTRANHO).name,
                firstSeenAtMillis = old?.firstSeenAtMillis ?: now,
                lastSeenAtMillis = now,
            )
        }
        repository.saveNetworkDevices(rows)
        repository.saveHomeWifi(home.copy(lastSweepAtMillis = now))

        for (stranger in classification.strangersToAlert) {
            val label = stranger.hostname ?: stranger.ip
            val title = context.getString(R.string.presence_stranger_title)
            repository.addHistory("REDE_ESTRANHO", "$title: $label")
            if (!home.watchStrangers) continue
            notifyPresence(
                context,
                id = stranger.key.hashCode(),
                title = title,
                text = context.getString(R.string.presence_stranger_text, label),
            )
        }
        return discovered.size
    }

    private suspend fun discoverNetworkDevices(
        context: Context,
        ownIp: String,
    ): List<DiscoveredDevice> {
        val hosts = subnetHosts(ownIp)
        val semaphore = Semaphore(48)
        // mDNS e sondagem ao mesmo tempo: varredura curta, sem segurar
        // o aparelho acordado.
        val (mdnsNamesByIp, reachable) = coroutineScope {
            val mdns = async { discoverMdnsNames(context) }
            val probed = hosts.map { host ->
                async {
                    semaphore.withPermit {
                        if (isHostReachable(host)) host else null
                    }
                }
            }.awaitAll().filterNotNull()
            mdns.await() to probed
        }
        val ips = (reachable + mdnsNamesByIp.keys).distinct()
        return ips.map { ip ->
            val hostname = mdnsNamesByIp[ip]
            DiscoveredDevice(
                key = networkDeviceKey(hostname, ip),
                ip = ip,
                hostname = hostname,
            )
        }
    }

    private fun isHostReachable(host: String): Boolean {
        val address = runCatching { InetAddress.getByName(host) }.getOrNull()
            ?: return false
        if (runCatching { address.isReachable(300) }.getOrDefault(false)) return true
        // Muita TV/roteador ignora ping, mas responde na porta web.
        for (port in intArrayOf(80, 443)) {
            val ok = runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(address, port), 200)
                    true
                }
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    /** Nomes anunciados na rede (TV, Chromecast, impressora…) via mDNS. */
    private suspend fun discoverMdnsNames(context: Context): Map<String, String> {
        val nsdManager = context.getSystemService(NsdManager::class.java)
            ?: return emptyMap()
        val wifiManager = context.applicationContext
            .getSystemService(WifiManager::class.java)
        val multicastLock = wifiManager?.createMulticastLock("alarme-aqui-presenca")
            ?.apply { setReferenceCounted(false) }
        runCatching { multicastLock?.acquire() }

        val found = linkedMapOf<String, NsdServiceInfo>()
        val serviceTypes = listOf(
            "_googlecast._tcp", "_airplay._tcp", "_http._tcp",
            "_smb._tcp", "_ipp._tcp", "_raop._tcp",
        )
        val listeners = serviceTypes.map { type ->
            object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    synchronized(found) {
                        found["${serviceInfo.serviceName}|${serviceInfo.serviceType}"] =
                            serviceInfo
                    }
                }
            }.also { listener ->
                runCatching {
                    nsdManager.discoverServices(
                        type, NsdManager.PROTOCOL_DNS_SD, listener,
                    )
                }
            }
        }
        delay(2_500L)
        listeners.forEach { runCatching { nsdManager.stopServiceDiscovery(it) } }

        val namesByIp = mutableMapOf<String, String>()
        val services = synchronized(found) { found.values.toList() }
        for (service in services.take(10)) {
            val resolved = withTimeoutOrNull(700L) {
                resolveService(nsdManager, service)
            } ?: continue
            @Suppress("DEPRECATION")
            val ip = resolved.host?.hostAddress ?: continue
            val name = resolved.serviceName?.takeIf { it.isNotBlank() } ?: continue
            if (isPrivateIpv4(ip)) namesByIp.putIfAbsent(ip, name)
        }
        runCatching { multicastLock?.release() }
        return namesByIp
    }

    private suspend fun resolveService(
        nsdManager: NsdManager,
        service: NsdServiceInfo,
    ): NsdServiceInfo? = kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
        @Suppress("DEPRECATION")
        nsdManager.resolveService(
            service,
            object : NsdManager.ResolveListener {
                override fun onResolveFailed(
                    serviceInfo: NsdServiceInfo,
                    errorCode: Int,
                ) {
                    if (continuation.isActive) continuation.resumeWith(Result.success(null))
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    if (continuation.isActive) {
                        continuation.resumeWith(Result.success(serviceInfo))
                    }
                }
            },
        )
    }

    // ---- Aviso forte (sem virar alarme) ----

    private fun notifyPresence(context: Context, id: Int, title: String, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.presence_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.presence_channel_desc)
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
