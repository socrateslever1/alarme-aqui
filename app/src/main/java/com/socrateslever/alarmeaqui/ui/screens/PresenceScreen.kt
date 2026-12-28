package com.socrateslever.alarmeaqui.ui.screens

import android.Manifest
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socrateslever.alarmeaqui.R
import com.socrateslever.alarmeaqui.data.BleDevice
import com.socrateslever.alarmeaqui.data.HomeWifi
import com.socrateslever.alarmeaqui.data.NetworkDevice
import com.socrateslever.alarmeaqui.data.PresenceAlertMode
import com.socrateslever.alarmeaqui.presence.NetworkDeviceStatus
import com.socrateslever.alarmeaqui.presence.PresenceMonitor
import com.socrateslever.alarmeaqui.presence.PresenceRange
import com.socrateslever.alarmeaqui.presence.PresenceState
import com.socrateslever.alarmeaqui.presence.SignalStrength
import com.socrateslever.alarmeaqui.presence.normalizeSsid
import com.socrateslever.alarmeaqui.presence.signalStrength
import com.socrateslever.alarmeaqui.ui.viewmodel.PresenceViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Aba Presença: Bluetooth por perto, Wi-Fi de casa e aparelhos na rede
 * local. Textos curtos e honestos sobre os limites de cada vigia.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PresenceScreen(
    isLandscape: Boolean = false,
    onOpenCasa: () -> Unit = {},
    viewModel: PresenceViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val bleDevices by viewModel.bleDevices.collectAsStateWithLifecycle()
    val homeWifi by viewModel.homeWifi.collectAsStateWithLifecycle()
    val networkDevices by viewModel.networkDevices.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val foundDevices by viewModel.foundDevices.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val scanFinishedEmpty by viewModel.scanFinishedEmpty.collectAsStateWithLifecycle()
    val isSweeping by viewModel.isSweeping.collectAsStateWithLifecycle()
    val currentSsid by viewModel.currentSsid.collectAsStateWithLifecycle()

    var hasScanPermission by remember {
        mutableStateOf(PresenceMonitor.hasBluetoothScanPermission(context))
    }
    var bluetoothOn by remember { mutableStateOf(PresenceMonitor.isBluetoothOn(context)) }
    LaunchedEffect(Unit) {
        hasScanPermission = PresenceMonitor.hasBluetoothScanPermission(context)
        bluetoothOn = PresenceMonitor.isBluetoothOn(context)
        viewModel.refreshWifi()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasScanPermission = granted
        if (granted) viewModel.startScan()
    }

    var editingDevice by remember { mutableStateOf<BleDevice?>(null) }
    var registeringFound by remember { mutableStateOf<PresenceMonitor.FoundDevice?>(null) }
    var deletingDevice by remember { mutableStateOf<BleDevice?>(null) }
    var showWifiChooser by remember { mutableStateOf(false) }
    var renamingNetwork by remember { mutableStateOf<NetworkDevice?>(null) }

    val home = homeWifi ?: HomeWifi()
    val atHome = home.ssid.isNotBlank() &&
        normalizeSsid(currentSsid) == normalizeSsid(home.ssid)
    val watchingCount = bleDevices.count { it.isEnabled } +
        if (home.isEnabled && home.ssid.isNotBlank()) 1 else 0

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.presence_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = if (isLandscape) 24.dp else 110.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                StatusCard(
                    watchingCount = watchingCount,
                    homeSet = home.ssid.isNotBlank(),
                    atHome = atHome,
                )
            }

            // Casa inteligente (Tuya): entrada para a tela da Casa.
            item {
                Card(
                    onClick = onOpenCasa,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.Home,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.home_entry_title),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                stringResource(R.string.home_entry_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            "›",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // ---------------------------------------------------------
            // Bluetooth por perto
            // ---------------------------------------------------------
            item { SectionTitle(Icons.Filled.Bluetooth, R.string.presence_ble_title) }
            item {
                Text(
                    stringResource(R.string.presence_ble_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (bleDevices.isEmpty()) {
                item { EmptyHint(stringResource(R.string.presence_ble_empty)) }
            }
            items(bleDevices, key = { "ble_" + it.id }) { device ->
                BleDeviceCard(
                    device = device,
                    onToggle = { enabled -> viewModel.toggleBleDevice(device, enabled) },
                    onEdit = { editingDevice = device },
                )
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            stringResource(R.string.presence_ble_honest),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        when {
                            !hasScanPermission -> {
                                Text(
                                    stringResource(R.string.presence_ble_permission),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Spacer(Modifier.height(10.dp))
                                Button(onClick = {
                                    permissionLauncher.launch(
                                        Manifest.permission.BLUETOOTH_SCAN
                                    )
                                }) {
                                    Text(
                                        stringResource(
                                            R.string.presence_ble_permission_button
                                        )
                                    )
                                }
                            }
                            !bluetoothOn -> {
                                Text(
                                    stringResource(R.string.presence_ble_off),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Spacer(Modifier.height(10.dp))
                                OutlinedButton(onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                                        )
                                    }
                                    bluetoothOn = PresenceMonitor.isBluetoothOn(context)
                                }) {
                                    Icon(Icons.Filled.Bluetooth, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.presence_ble_search))
                                }
                            }
                            isScanning -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        stringResource(R.string.presence_ble_searching),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = { viewModel.stopScan() }) {
                                        Text(stringResource(R.string.presence_ble_stop))
                                    }
                                }
                            }
                            else -> {
                                OutlinedButton(
                                    onClick = { viewModel.startScan() },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.Filled.Search, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.presence_ble_search))
                                }
                                if (scanFinishedEmpty && foundDevices.isEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        stringResource(R.string.presence_ble_none_found),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        if (foundDevices.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            foundDevices.forEachIndexed { index, found ->
                                if (index > 0) HorizontalDivider()
                                val registered = bleDevices.any {
                                    it.address.equals(found.address, ignoreCase = true)
                                }
                                FoundDeviceRow(
                                    found = found,
                                    registered = registered,
                                    onClick = {
                                        if (!registered) registeringFound = found
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // ---------------------------------------------------------
            // Wi-Fi de casa
            // ---------------------------------------------------------
            item { SectionTitle(Icons.Filled.Wifi, R.string.presence_wifi_title) }
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            stringResource(R.string.presence_wifi_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            when {
                                currentSsid != null -> stringResource(
                                    R.string.presence_wifi_current, currentSsid!!,
                                )
                                PresenceMonitor.isOnWifi(context) -> stringResource(
                                    R.string.presence_wifi_current_hidden
                                )
                                else -> stringResource(
                                    R.string.presence_wifi_current_none
                                )
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            if (home.ssid.isNotBlank()) {
                                stringResource(R.string.presence_wifi_home, home.ssid)
                            } else {
                                stringResource(R.string.presence_wifi_not_set)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    currentSsid?.let { ssid ->
                                        viewModel.saveHomeWifi(ssid)
                                        Toast.makeText(
                                            context,
                                            context.getString(
                                                R.string.presence_wifi_saved, ssid,
                                            ),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                },
                                enabled = currentSsid != null,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                            ) {
                                Icon(
                                    Icons.Filled.Home,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    stringResource(R.string.presence_wifi_use_current),
                                    maxLines = 1,
                                )
                            }
                            OutlinedButton(
                                onClick = { showWifiChooser = true },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                            ) {
                                Text(
                                    stringResource(R.string.presence_wifi_choose),
                                    maxLines = 1,
                                )
                            }
                        }
                        if (home.ssid.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            SwitchRow(
                                label = stringResource(R.string.presence_wifi_enabled),
                                checked = home.isEnabled,
                                onCheckedChange = { enabled ->
                                    viewModel.updateHomeWifi {
                                        it.copy(isEnabled = enabled)
                                    }
                                },
                            )
                            SwitchRow(
                                label = stringResource(R.string.presence_wifi_arrive),
                                checked = home.alertOnArrive,
                                onCheckedChange = { value ->
                                    viewModel.updateHomeWifi {
                                        it.copy(alertOnArrive = value)
                                    }
                                },
                            )
                            SwitchRow(
                                label = stringResource(R.string.presence_wifi_leave),
                                checked = home.alertOnLeave,
                                onCheckedChange = { value ->
                                    viewModel.updateHomeWifi {
                                        it.copy(alertOnLeave = value)
                                    }
                                },
                            )
                        }
                    }
                }
            }

            // ---------------------------------------------------------
            // Aparelhos na rede de casa
            // ---------------------------------------------------------
            item { SectionTitle(Icons.Filled.Router, R.string.presence_network_title) }
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            stringResource(R.string.presence_network_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        SwitchRow(
                            label = stringResource(R.string.presence_network_watch),
                            checked = home.watchStrangers,
                            onCheckedChange = { value ->
                                viewModel.updateHomeWifi {
                                    it.copy(watchStrangers = value)
                                }
                            },
                        )
                        when {
                            home.ssid.isBlank() -> Text(
                                stringResource(R.string.presence_network_need_home),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            !atHome -> Text(
                                stringResource(R.string.presence_network_not_home),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            else -> OutlinedButton(
                                onClick = { viewModel.sweepNow() },
                                enabled = !isSweeping,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (isSweeping) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        stringResource(
                                            R.string.presence_network_sweeping
                                        )
                                    )
                                } else {
                                    Icon(Icons.Filled.Search, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        stringResource(R.string.presence_network_sweep)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            stringResource(R.string.presence_network_limits),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (networkDevices.isEmpty()) {
                item { EmptyHint(stringResource(R.string.presence_network_empty)) }
            } else {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                            val sorted = networkDevices.sortedWith(
                                compareBy<NetworkDevice> {
                                    when (it.status) {
                                        NetworkDeviceStatus.ESTRANHO.name -> 0
                                        NetworkDeviceStatus.CONHECIDO.name -> 1
                                        else -> 2
                                    }
                                }.thenByDescending { it.lastSeenAtMillis }
                            )
                            sorted.forEachIndexed { index, device ->
                                if (index > 0) HorizontalDivider()
                                NetworkDeviceRow(
                                    device = device,
                                    onRename = { renamingNetwork = device },
                                    onToggleIgnored = {
                                        viewModel.setNetworkDeviceStatus(
                                            device,
                                            if (device.status ==
                                                NetworkDeviceStatus.IGNORADO.name
                                            ) {
                                                NetworkDeviceStatus.CONHECIDO
                                            } else {
                                                NetworkDeviceStatus.IGNORADO
                                            },
                                        )
                                    },
                                    onKnow = {
                                        viewModel.setNetworkDeviceStatus(
                                            device, NetworkDeviceStatus.CONHECIDO,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // ---------------------------------------------------------
            // Últimos avisos + bateria
            // ---------------------------------------------------------
            if (history.isNotEmpty()) {
                item { SectionTitle(Icons.Filled.Sensors, R.string.presence_history_title) }
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                            history.take(8).forEachIndexed { index, entry ->
                                if (index > 0) HorizontalDivider()
                                Row(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        entry.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        formatDayTime(entry.atMillis),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    stringResource(R.string.presence_battery),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
        }
    }

    registeringFound?.let { found ->
        BleDeviceDialog(
            initial = BleDevice(
                name = found.name.orEmpty(),
                address = found.address,
                advertisedName = found.name.orEmpty(),
            ),
            isNew = true,
            onDismiss = { registeringFound = null },
            onSave = { device ->
                viewModel.saveBleDevice(device)
                registeringFound = null
                Toast.makeText(
                    context,
                    context.getString(R.string.presence_device_saved),
                    Toast.LENGTH_LONG,
                ).show()
            },
        )
    }
    editingDevice?.let { device ->
        BleDeviceDialog(
            initial = device,
            isNew = false,
            onDismiss = { editingDevice = null },
            onSave = { updated ->
                viewModel.saveBleDevice(updated)
                editingDevice = null
            },
            onDelete = {
                deletingDevice = device
                editingDevice = null
            },
        )
    }
    deletingDevice?.let { device ->
        AlertDialog(
            onDismissRequest = { deletingDevice = null },
            title = { Text(stringResource(R.string.presence_device_delete)) },
            text = {
                Text(
                    stringResource(
                        R.string.presence_device_delete_confirm, device.name,
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteBleDevice(device)
                    deletingDevice = null
                }) {
                    Text(
                        stringResource(R.string.presence_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingDevice = null }) {
                    Text(stringResource(R.string.presence_cancel))
                }
            },
        )
    }
    if (showWifiChooser) {
        WifiChooserDialog(
            knownSsids = remember { PresenceMonitor.knownSsids(context) },
            initial = home.ssid,
            onDismiss = { showWifiChooser = false },
            onSave = { ssid ->
                viewModel.saveHomeWifi(ssid)
                showWifiChooser = false
            },
        )
    }
    renamingNetwork?.let { device ->
        RenameNetworkDialog(
            device = device,
            onDismiss = { renamingNetwork = null },
            onSave = { name ->
                viewModel.renameNetworkDevice(device, name)
                renamingNetwork = null
            },
        )
    }
}

@Composable
private fun StatusCard(watchingCount: Int, homeSet: Boolean, atHome: Boolean) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.Sensors,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    if (watchingCount > 0) {
                        pluralStringResource(
                            R.plurals.presence_status_watching,
                            watchingCount, watchingCount,
                        )
                    } else {
                        stringResource(R.string.presence_status_idle)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                if (homeSet) {
                    Text(
                        stringResource(
                            if (atHome) {
                                R.string.presence_status_home
                            } else {
                                R.string.presence_status_away
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun BleDeviceCard(
    device: BleDevice,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    device.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val state = runCatching {
                    PresenceState.valueOf(device.lastState)
                }.getOrDefault(PresenceState.UNKNOWN)
                val stateText = when {
                    !device.isEnabled -> stringResource(R.string.presence_state_away)
                    state == PresenceState.NEAR ->
                        stringResource(R.string.presence_state_near)
                    state == PresenceState.AWAY ->
                        stringResource(R.string.presence_state_away)
                    else -> stringResource(R.string.presence_state_unknown)
                }
                val detail = listOfNotNull(
                    stateText,
                    if (device.lastSeenAtMillis > 0L) {
                        stringResource(
                            R.string.presence_last_seen,
                            formatTime(device.lastSeenAtMillis),
                        )
                    } else {
                        null
                    },
                ).joinToString(" · ")
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (device.isEnabled && state == PresenceState.NEAR) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onEdit) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = stringResource(R.string.common_edit),
                )
            }
            Switch(checked = device.isEnabled, onCheckedChange = onToggle)
        }
    }
}

@Composable
private fun FoundDeviceRow(
    found: PresenceMonitor.FoundDevice,
    registered: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !registered, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.Bluetooth,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                found.name ?: stringResource(R.string.presence_ble_no_name),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                found.address,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                stringResource(
                    R.string.presence_signal_dbm,
                    signalLabel(found.rssi),
                    found.rssi,
                ),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (registered) {
                Text(
                    stringResource(R.string.presence_ble_registered),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun signalLabel(rssi: Int): String = stringResource(
    when (signalStrength(rssi)) {
        SignalStrength.FORTE -> R.string.presence_signal_strong
        SignalStrength.BOM -> R.string.presence_signal_good
        SignalStrength.FRACO -> R.string.presence_signal_weak
    }
)

@Composable
private fun NetworkDeviceRow(
    device: NetworkDevice,
    onRename: () -> Unit,
    onToggleIgnored: () -> Unit,
    onKnow: () -> Unit,
) {
    val status = runCatching {
        NetworkDeviceStatus.valueOf(device.status)
    }.getOrDefault(NetworkDeviceStatus.ESTRANHO)
    Column(modifier = Modifier.padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    device.name.ifBlank {
                        device.hostname.ifBlank { device.lastIp }
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOf(
                        device.lastIp.takeIf {
                            device.name.isNotBlank() || device.hostname.isNotBlank()
                        }.orEmpty(),
                        stringResource(
                            R.string.presence_network_first_seen,
                            formatDayTime(device.firstSeenAtMillis),
                        ),
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = when (status) {
                    NetworkDeviceStatus.ESTRANHO ->
                        MaterialTheme.colorScheme.errorContainer
                    NetworkDeviceStatus.CONHECIDO ->
                        MaterialTheme.colorScheme.primaryContainer
                    NetworkDeviceStatus.IGNORADO ->
                        MaterialTheme.colorScheme.surfaceVariant
                },
                contentColor = when (status) {
                    NetworkDeviceStatus.ESTRANHO ->
                        MaterialTheme.colorScheme.onErrorContainer
                    NetworkDeviceStatus.CONHECIDO ->
                        MaterialTheme.colorScheme.onPrimaryContainer
                    NetworkDeviceStatus.IGNORADO ->
                        MaterialTheme.colorScheme.onSurfaceVariant
                },
            ) {
                Text(
                    stringResource(
                        when (status) {
                            NetworkDeviceStatus.ESTRANHO ->
                                R.string.presence_network_stranger
                            NetworkDeviceStatus.CONHECIDO ->
                                R.string.presence_network_known
                            NetworkDeviceStatus.IGNORADO ->
                                R.string.presence_network_ignored
                        }
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onRename) {
                Text(stringResource(R.string.presence_network_name_action))
            }
            if (status == NetworkDeviceStatus.ESTRANHO) {
                TextButton(onClick = onKnow) {
                    Text(stringResource(R.string.presence_network_know_action))
                }
            }
            TextButton(onClick = onToggleIgnored) {
                Text(
                    stringResource(
                        if (status == NetworkDeviceStatus.IGNORADO) {
                            R.string.presence_network_know_action
                        } else {
                            R.string.presence_network_ignore_action
                        }
                    )
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BleDeviceDialog(
    initial: BleDevice,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (BleDevice) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var name by remember(initial.id, initial.address) { mutableStateOf(initial.name) }
    var range by remember(initial.id) {
        mutableStateOf(
            PresenceRange.fromThresholds(initial.enterRssi, initial.exitRssi)
        )
    }
    var alertOnArrive by remember(initial.id) { mutableStateOf(initial.alertOnArrive) }
    var alertOnLeave by remember(initial.id) { mutableStateOf(initial.alertOnLeave) }
    var alertMode by remember(initial.id) { mutableStateOf(initial.alertMode) }
    var nameError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (isNew) {
                        R.string.presence_device_new
                    } else {
                        R.string.presence_device_edit
                    }
                )
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        nameError = false
                    },
                    label = { Text(stringResource(R.string.presence_device_name)) },
                    isError = nameError,
                    supportingText = if (nameError) {
                        { Text(stringResource(R.string.presence_device_name_error)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    initial.address,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.presence_device_range),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PresenceRange.entries.forEach { option ->
                        FilterChip(
                            selected = range == option,
                            onClick = { range = option },
                            label = {
                                Text(
                                    stringResource(
                                        when (option) {
                                            PresenceRange.PERTO ->
                                                R.string.presence_range_perto
                                            PresenceRange.NORMAL ->
                                                R.string.presence_range_normal
                                            PresenceRange.LONGE ->
                                                R.string.presence_range_longe
                                        }
                                    )
                                )
                            },
                        )
                    }
                }
                Text(
                    stringResource(R.string.presence_range_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SwitchRow(
                    label = stringResource(R.string.presence_alert_arrive),
                    checked = alertOnArrive,
                    onCheckedChange = { alertOnArrive = it },
                )
                SwitchRow(
                    label = stringResource(R.string.presence_alert_leave),
                    checked = alertOnLeave,
                    onCheckedChange = { alertOnLeave = it },
                )
                Text(
                    stringResource(R.string.presence_alert_sound),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = alertMode == PresenceAlertMode.NOTIFICACAO.name,
                        onClick = { alertMode = PresenceAlertMode.NOTIFICACAO.name },
                        label = {
                            Text(stringResource(R.string.presence_alert_notification))
                        },
                    )
                    FilterChip(
                        selected = alertMode == PresenceAlertMode.ALARME.name,
                        onClick = { alertMode = PresenceAlertMode.ALARME.name },
                        label = {
                            Text(stringResource(R.string.presence_alert_alarm))
                        },
                    )
                }
                if (alertMode == PresenceAlertMode.ALARME.name) {
                    Text(
                        stringResource(R.string.presence_alert_alarm_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    stringResource(R.string.presence_ble_honest),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.presence_device_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isBlank()) {
                    nameError = true
                } else {
                    onSave(
                        initial.copy(
                            name = name.trim(),
                            enterRssi = range.enterRssi,
                            exitRssi = range.exitRssi,
                            alertOnArrive = alertOnArrive,
                            alertOnLeave = alertOnLeave,
                            alertMode = alertMode,
                            isEnabled = true,
                        )
                    )
                }
            }) {
                Text(stringResource(R.string.presence_device_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.presence_cancel))
            }
        },
    )
}

@Composable
private fun WifiChooserDialog(
    knownSsids: List<String>,
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.presence_wifi_choose)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                knownSsids.forEach { ssid ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { name = ssid }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.Wifi,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            ssid,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (ssid == name) {
                                FontWeight.Bold
                            } else {
                                FontWeight.Normal
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.presence_wifi_type_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onSave(name.trim()) },
                enabled = name.isNotBlank(),
            ) {
                Text(stringResource(R.string.presence_device_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.presence_cancel))
            }
        },
    )
}

@Composable
private fun RenameNetworkDialog(
    device: NetworkDevice,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by remember(device.key) {
        mutableStateOf(device.name.ifBlank { device.hostname })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.presence_network_name_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.presence_network_name_title)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(name) }) {
                Text(stringResource(R.string.presence_device_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.presence_cancel))
            }
        },
    )
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SectionTitle(icon: ImageVector, titleRes: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 8.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(titleRes),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun EmptyHint(text: String) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(16.dp),
        )
    }
}

private fun formatTime(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(Date(millis))

private fun formatDayTime(millis: Long): String =
    SimpleDateFormat("dd/MM HH:mm", Locale("pt", "BR")).format(Date(millis))
