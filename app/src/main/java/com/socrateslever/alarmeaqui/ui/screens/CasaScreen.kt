package com.socrateslever.alarmeaqui.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Outlet
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.location.LocationServices
import com.socrateslever.alarmeaqui.R
import com.socrateslever.alarmeaqui.data.HomeDevice
import com.socrateslever.alarmeaqui.data.HomeRule
import com.socrateslever.alarmeaqui.home.HomeAlertMode
import com.socrateslever.alarmeaqui.home.HomeRuleKind
import com.socrateslever.alarmeaqui.home.NearbyHomeDevice
import com.socrateslever.alarmeaqui.home.NearbyKind
import com.socrateslever.alarmeaqui.home.TuyaRegion
import com.socrateslever.alarmeaqui.ui.viewmodel.CasaConnection
import com.socrateslever.alarmeaqui.ui.viewmodel.CasaViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Casa inteligente: reconhecer aparelhos por perto na rede local,
 * conectar a conta com as chaves do próprio usuário, ligar/desligar
 * e regras de alerta e de chegar/sair. Simulação sempre rotulada.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CasaScreen(
    isLandscape: Boolean = false,
    onBack: () -> Unit = {},
    viewModel: CasaViewModel = hiltViewModel(),
) {
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val maskedAccessId by viewModel.maskedAccessId.collectAsStateWithLifecycle()
    val nearby by viewModel.nearby.collectAsStateWithLifecycle()
    val isSearchingNearby by viewModel.isSearchingNearby.collectAsStateWithLifecycle()
    val connectedRegion by viewModel.region.collectAsStateWithLifecycle()

    var ruleDevice by remember { mutableStateOf<HomeDevice?>(null) }
    var deletingRule by remember { mutableStateOf<HomeRule?>(null) }
    var confirmDisconnect by remember { mutableStateOf(false) }

    val visibleDevices = when (connection) {
        CasaConnection.SIMULACAO -> devices.filter { it.simulated }
        CasaConnection.CONECTADO -> devices.filter { !it.simulated }
        CasaConnection.DESCONECTADO -> emptyList()
    }
    val visibleRules = when (connection) {
        CasaConnection.SIMULACAO -> rules.filter { it.simulated }
        CasaConnection.CONECTADO -> rules.filter { !it.simulated }
        CasaConnection.DESCONECTADO -> rules
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.casa_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.home_rule_cancel),
                        )
                    }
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
                    connection = connection,
                    maskedAccessId = maskedAccessId,
                    region = connectedRegion,
                )
            }
            if (error != null) {
                item { FeedbackCard(error!!, isError = true) }
            }
            if (message != null) {
                item { FeedbackCard(message!!, isError = false) }
            }

            item {
                NearbyCard(
                    connection = connection,
                    nearby = nearby,
                    isSearching = isSearchingNearby,
                    onSearch = viewModel::searchNearby,
                )
            }

            when (connection) {
                CasaConnection.DESCONECTADO -> {
                    item {
                        ConnectCard(
                            isBusy = isBusy,
                            onConnect = viewModel::connect,
                            onSimulation = viewModel::enterSimulation,
                        )
                    }
                }
                CasaConnection.SIMULACAO -> {
                    item {
                        OutlinedButton(
                            onClick = viewModel::exitSimulation,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.home_simulation_exit))
                        }
                    }
                }
                CasaConnection.CONECTADO -> {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = viewModel::refreshDevices,
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f),
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                } else {
                                    Icon(
                                        Icons.Filled.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(
                                    stringResource(R.string.home_refresh),
                                    maxLines = 1,
                                )
                            }
                            OutlinedButton(
                                onClick = { confirmDisconnect = true },
                            ) {
                                Text(stringResource(R.string.home_disconnect))
                            }
                        }
                    }
                }
            }

            if (connection != CasaConnection.DESCONECTADO) {
                item { SectionTitle(Icons.Filled.Power, R.string.home_devices_title) }
                if (visibleDevices.isEmpty()) {
                    item { EmptyHint(stringResource(R.string.home_devices_empty)) }
                }
                items(visibleDevices, key = { "dev_" + it.id }) { device ->
                    DeviceCard(
                        device = device,
                        onToggle = { on -> viewModel.toggleDevice(device, on) },
                        onNewRule = { ruleDevice = device },
                    )
                }

                item { SectionTitle(Icons.AutoMirrored.Filled.Rule, R.string.home_rules_title) }
                if (visibleRules.isEmpty()) {
                    item { EmptyHint(stringResource(R.string.home_rules_empty)) }
                }
                items(visibleRules, key = { "rule_" + it.id }) { rule ->
                    RuleCard(
                        rule = rule,
                        onToggle = { enabled -> viewModel.toggleRule(rule, enabled) },
                        onDelete = { deletingRule = rule },
                    )
                }
            } else if (visibleRules.isNotEmpty()) {
                item { SectionTitle(Icons.AutoMirrored.Filled.Rule, R.string.home_rules_title) }
                items(visibleRules, key = { "rule_" + it.id }) { rule ->
                    RuleCard(
                        rule = rule,
                        onToggle = { enabled -> viewModel.toggleRule(rule, enabled) },
                        onDelete = { deletingRule = rule },
                    )
                }
            }

            if (history.isNotEmpty()) {
                item { SectionTitle(Icons.Filled.Sensors, R.string.home_history_title) }
                items(history, key = { "hist_" + it.id }) { entry ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            entry.title,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            formatDayTime(entry.atMillis),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                Text(
                    stringResource(R.string.home_privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    ruleDevice?.let { device ->
        RuleEditorDialog(
            device = device,
            onDismiss = { ruleDevice = null },
            onSave = { rule ->
                viewModel.saveRule(rule)
                ruleDevice = null
            },
        )
    }
    deletingRule?.let { rule ->
        AlertDialog(
            onDismissRequest = { deletingRule = null },
            title = { Text(stringResource(R.string.home_rule_delete)) },
            text = { Text(rule.deviceName + " — " + ruleDescription(rule)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteRule(rule)
                    deletingRule = null
                }) {
                    Text(stringResource(R.string.home_rule_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingRule = null }) {
                    Text(stringResource(R.string.home_rule_cancel))
                }
            },
        )
    }
    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text(stringResource(R.string.home_disconnect_title)) },
            text = { Text(stringResource(R.string.home_disconnect_text)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.disconnect()
                    confirmDisconnect = false
                }) {
                    Text(stringResource(R.string.home_disconnect))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDisconnect = false }) {
                    Text(stringResource(R.string.home_rule_cancel))
                }
            },
        )
    }
}

@Composable
private fun StatusCard(
    connection: CasaConnection,
    maskedAccessId: String,
    region: TuyaRegion,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (connection == CasaConnection.SIMULACAO) {
                MaterialTheme.colorScheme.tertiaryContainer
            } else {
                MaterialTheme.colorScheme.primaryContainer
            },
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Home,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(
                        when (connection) {
                            CasaConnection.DESCONECTADO -> R.string.home_status_disconnected
                            CasaConnection.SIMULACAO -> R.string.home_status_simulation
                            CasaConnection.CONECTADO -> R.string.home_status_connected
                        },
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                when (connection) {
                    CasaConnection.DESCONECTADO ->
                        stringResource(R.string.home_entry_subtitle)
                    CasaConnection.SIMULACAO ->
                        stringResource(R.string.home_simulation_note)
                    CasaConnection.CONECTADO -> stringResource(
                        R.string.home_masked_id,
                        maskedAccessId,
                        regionLabel(region),
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun regionLabel(region: TuyaRegion): String = stringResource(
    when (region) {
        TuyaRegion.AMERICA_OESTE -> R.string.home_region_us
        TuyaRegion.AMERICA_LESTE -> R.string.home_region_us_e
        TuyaRegion.EUROPA_CENTRAL -> R.string.home_region_eu
        TuyaRegion.EUROPA_OESTE -> R.string.home_region_eu_w
        TuyaRegion.CHINA -> R.string.home_region_cn
        TuyaRegion.INDIA -> R.string.home_region_in
        TuyaRegion.SINGAPURA -> R.string.home_region_sg
    },
)

@Composable
private fun FeedbackCard(text: String, isError: Boolean) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isError) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            },
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(14.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConnectCard(
    isBusy: Boolean,
    onConnect: (String, String, TuyaRegion) -> Unit,
    onSimulation: () -> Unit,
) {
    var accessId by remember { mutableStateOf("") }
    var accessSecret by remember { mutableStateOf("") }
    var showSecret by remember { mutableStateOf(false) }
    var region by remember { mutableStateOf(TuyaRegion.AMERICA_OESTE) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.home_steps_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            listOf(
                R.string.home_step_1,
                R.string.home_step_2,
                R.string.home_step_3,
                R.string.home_step_4,
                R.string.home_step_5,
            ).forEach { step ->
                Text(
                    stringResource(step),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            val context = LocalContext.current
            OutlinedButton(
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://iot.tuya.com"),
                            ),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.home_open_signup))
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = accessId,
                onValueChange = { accessId = it },
                label = { Text(stringResource(R.string.home_access_id)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = accessSecret,
                onValueChange = { accessSecret = it },
                label = { Text(stringResource(R.string.home_access_secret)) },
                singleLine = true,
                visualTransformation = if (showSecret) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    TextButton(onClick = { showSecret = !showSecret }) {
                        Text(
                            stringResource(
                                if (showSecret) {
                                    R.string.home_secret_hide
                                } else {
                                    R.string.home_secret_show
                                },
                            ),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.home_region_label),
                style = MaterialTheme.typography.labelLarge,
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TuyaRegion.entries.forEach { option ->
                    FilterChip(
                        selected = region == option,
                        onClick = { region = option },
                        label = { Text(regionLabel(option)) },
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = { onConnect(accessId, accessSecret, region) },
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.home_connecting))
                } else {
                    Text(stringResource(R.string.home_connect))
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onSimulation,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.home_simulation_enter))
            }
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.home_compat_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}


@Composable
private fun NearbyCard(
    connection: CasaConnection,
    nearby: List<NearbyHomeDevice>?,
    isSearching: Boolean,
    onSearch: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Sensors,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.home_nearby_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.home_nearby_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onSearch,
                enabled = !isSearching,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (isSearching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.home_nearby_searching))
                } else {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.home_nearby_search))
                }
            }
            if (nearby != null && !isSearching) {
                Spacer(Modifier.height(12.dp))
                if (nearby.isEmpty()) {
                    Text(
                        stringResource(R.string.home_nearby_empty),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text(
                        stringResource(R.string.home_nearby_found, nearby.size),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    nearby.forEach { device ->
                        NearbyDeviceRow(device)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(
                        if (connection == CasaConnection.CONECTADO) {
                            R.string.home_nearby_honesty_connected
                        } else {
                            R.string.home_nearby_honesty
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun NearbyDeviceRow(device: NearbyHomeDevice) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Icon(
            when (device.kind) {
                NearbyKind.LAMPADA -> Icons.Filled.Lightbulb
                NearbyKind.INTERRUPTOR -> Icons.Filled.Power
                NearbyKind.TOMADA -> Icons.Filled.Outlet
                NearbyKind.TV_MIDIA -> Icons.Filled.Tv
                NearbyKind.CAIXA_DE_SOM -> Icons.Filled.Speaker
                NearbyKind.OUTRO -> Icons.Filled.Sensors
            },
            contentDescription = null,
            tint = if (device.isOn == true) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                device.name.ifBlank {
                    stringResource(R.string.home_nearby_name_unknown)
                },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                nearbySubtitle(device),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            stringResource(
                when (device.isOn) {
                    true -> R.string.home_device_on
                    false -> R.string.home_device_off
                    null -> R.string.home_nearby_state_unknown
                },
            ),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (device.isOn == true) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun nearbySubtitle(device: NearbyHomeDevice): String {
    val kind = stringResource(
        when (device.kind) {
            NearbyKind.LAMPADA -> R.string.home_nearby_kind_light
            NearbyKind.INTERRUPTOR -> R.string.home_nearby_kind_switch
            NearbyKind.TOMADA -> R.string.home_nearby_kind_socket
            NearbyKind.TV_MIDIA -> R.string.home_nearby_kind_tv
            NearbyKind.CAIXA_DE_SOM -> R.string.home_nearby_kind_speaker
            NearbyKind.OUTRO -> R.string.home_nearby_kind_other
        },
    )
    val parts = mutableListOf(kind)
    if (device.ip.isNotBlank()) parts.add(device.ip)
    if (device.example) parts.add(stringResource(R.string.home_nearby_example))
    return parts.joinToString(" · ")
}

@Composable
private fun DeviceCard(
    device: HomeDevice,
    onToggle: (Boolean) -> Unit,
    onNewRule: () -> Unit,
) {
    val controllable = device.switchCode.isNotBlank()
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (device.category in setOf("dj", "dd", "xdd", "dc")) {
                        Icons.Filled.Lightbulb
                    } else {
                        Icons.Filled.Power
                    },
                    contentDescription = null,
                    tint = if (device.isOn == 1) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        device.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        deviceSubtitle(device),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (controllable) {
                    Switch(
                        checked = device.isOn == 1,
                        onCheckedChange = onToggle,
                        enabled = device.online || device.simulated,
                    )
                }
            }
            if (controllable) {
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = onNewRule) {
                        Icon(
                            Icons.AutoMirrored.Filled.Rule,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.home_rule_new))
                    }
                }
            }
        }
    }
}

@Composable
private fun deviceSubtitle(device: HomeDevice): String {
    val category = stringResource(
        when (device.category) {
            "dj", "dd", "xdd", "dc" -> R.string.home_category_light
            "kg", "tdq", "tgq" -> R.string.home_category_switch
            "cz", "pc" -> R.string.home_category_socket
            else -> R.string.home_category_other
        },
    )
    val state = when {
        !device.online && !device.simulated -> stringResource(R.string.home_device_offline)
        device.switchCode.isBlank() -> stringResource(R.string.home_device_read_only)
        device.isOn == 1 -> {
            val onSince = device.onSinceMillis
            if (onSince > 0L) {
                val minutes = ((System.currentTimeMillis() - onSince) / 60_000L)
                    .coerceAtLeast(0L)
                val duration = if (minutes < 60) {
                    stringResource(R.string.home_on_since_minutes, minutes.toInt())
                } else {
                    stringResource(
                        R.string.home_on_since_hours,
                        (minutes / 60).toInt(),
                        (minutes % 60).toInt(),
                    )
                }
                stringResource(R.string.home_device_on_since, duration)
            } else {
                stringResource(R.string.home_device_on)
            }
        }
        device.isOn == 0 -> stringResource(R.string.home_device_off)
        else -> stringResource(R.string.home_device_unknown)
    }
    val simulation = if (device.simulated) {
        " · " + stringResource(R.string.home_rule_simulated)
    } else {
        ""
    }
    return "$category · $state$simulation"
}

@Composable
private fun RuleCard(
    rule: HomeRule,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    Card(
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    rule.deviceName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    ruleDescription(rule) +
                        if (rule.simulated) {
                            " · " + stringResource(R.string.home_rule_simulated)
                        } else {
                            ""
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = rule.isEnabled,
                onCheckedChange = onToggle,
            )
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.home_rule_delete),
                )
            }
        }
    }
}

@Composable
private fun ruleDescription(rule: HomeRule): String = when (rule.kind) {
    HomeRuleKind.TEMPO_LIGADO.name ->
        stringResource(R.string.home_rule_desc_tempo, rule.limitMinutes)
    HomeRuleKind.AO_CHEGAR.name -> stringResource(
        if (rule.turnOn) {
            R.string.home_rule_desc_chegar_on
        } else {
            R.string.home_rule_desc_chegar_off
        },
        rule.radiusMeters.toInt(),
    )
    else -> stringResource(
        if (rule.turnOn) {
            R.string.home_rule_desc_sair_on
        } else {
            R.string.home_rule_desc_sair_off
        },
        rule.radiusMeters.toInt(),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleEditorDialog(
    device: HomeDevice,
    onDismiss: () -> Unit,
    onSave: (HomeRule) -> Unit,
) {
    val context = LocalContext.current
    var kind by remember { mutableStateOf(HomeRuleKind.TEMPO_LIGADO) }
    var limitMinutes by remember { mutableStateOf(60) }
    var alertMode by remember { mutableStateOf(HomeAlertMode.NOTIFICACAO_FORTE) }
    var turnOn by remember { mutableStateOf(true) }
    var radius by remember { mutableStateOf(200.0) }
    var latitude by remember { mutableStateOf(0.0) }
    var longitude by remember { mutableStateOf(0.0) }
    var locationError by remember { mutableStateOf(false) }

    fun captureLocation() {
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            locationError = true
            return
        }
        locationError = false
        try {
            LocationServices.getFusedLocationProviderClient(context)
                .lastLocation
                .addOnSuccessListener { location ->
                    if (location != null) {
                        latitude = location.latitude
                        longitude = location.longitude
                    } else {
                        locationError = true
                    }
                }
                .addOnFailureListener { locationError = true }
        } catch (_: SecurityException) {
            locationError = true
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) captureLocation() else locationError = true
    }

    val needsLocation = kind != HomeRuleKind.TEMPO_LIGADO
    val locationSet = latitude != 0.0 || longitude != 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(R.string.home_rule_title, device.name),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = kind == HomeRuleKind.TEMPO_LIGADO,
                        onClick = { kind = HomeRuleKind.TEMPO_LIGADO },
                        label = { Text(stringResource(R.string.home_rule_kind_tempo)) },
                    )
                    FilterChip(
                        selected = kind == HomeRuleKind.AO_CHEGAR,
                        onClick = { kind = HomeRuleKind.AO_CHEGAR },
                        label = { Text(stringResource(R.string.home_rule_kind_chegar)) },
                    )
                    FilterChip(
                        selected = kind == HomeRuleKind.AO_SAIR,
                        onClick = { kind = HomeRuleKind.AO_SAIR },
                        label = { Text(stringResource(R.string.home_rule_kind_sair)) },
                    )
                }
                Spacer(Modifier.height(14.dp))
                if (kind == HomeRuleKind.TEMPO_LIGADO) {
                    Text(
                        stringResource(R.string.home_rule_limit),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(15, 30, 60, 120, 240).forEach { option ->
                            FilterChip(
                                selected = limitMinutes == option,
                                onClick = { limitMinutes = option },
                                label = {
                                    Text(
                                        stringResource(
                                            R.string.home_rule_limit_value, option,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.home_rule_alert_mode),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = alertMode == HomeAlertMode.NOTIFICACAO_FORTE,
                            onClick = { alertMode = HomeAlertMode.NOTIFICACAO_FORTE },
                            label = {
                                Text(stringResource(R.string.home_rule_alert_strong))
                            },
                        )
                        FilterChip(
                            selected = alertMode == HomeAlertMode.ALARME,
                            onClick = { alertMode = HomeAlertMode.ALARME },
                            label = {
                                Text(stringResource(R.string.home_rule_alert_alarm))
                            },
                        )
                    }
                } else {
                    Text(
                        stringResource(R.string.home_rule_action),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = turnOn,
                            onClick = { turnOn = true },
                            label = {
                                Text(stringResource(R.string.home_rule_turn_on_action))
                            },
                        )
                        FilterChip(
                            selected = !turnOn,
                            onClick = { turnOn = false },
                            label = {
                                Text(stringResource(R.string.home_rule_turn_off_action))
                            },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.home_rule_radius),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(100.0, 200.0, 500.0, 1_000.0).forEach { option ->
                            FilterChip(
                                selected = radius == option,
                                onClick = { radius = option },
                                label = {
                                    Text(
                                        stringResource(
                                            R.string.home_rule_radius_value,
                                            option.toInt(),
                                        ),
                                    )
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context, Manifest.permission.ACCESS_FINE_LOCATION,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                captureLocation()
                            } else {
                                permissionLauncher.launch(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            Icons.Filled.MyLocation,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.home_rule_use_location))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(
                            when {
                                locationError -> R.string.home_rule_location_permission
                                locationSet -> R.string.home_rule_location_set
                                else -> R.string.home_rule_location_missing
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.home_rule_background_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (device.simulated) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.home_status_simulation),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        HomeRule(
                            deviceId = device.id,
                            deviceName = device.name,
                            switchCode = device.switchCode,
                            kind = kind.name,
                            limitMinutes = limitMinutes,
                            turnOn = turnOn,
                            latitude = latitude,
                            longitude = longitude,
                            radiusMeters = radius,
                            alertMode = alertMode.name,
                            simulated = device.simulated,
                        ),
                    )
                },
                enabled = !needsLocation || locationSet || device.simulated,
            ) {
                Text(stringResource(R.string.home_rule_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.home_rule_cancel))
            }
        },
    )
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

private fun formatDayTime(millis: Long): String =
    SimpleDateFormat("dd/MM HH:mm", Locale.forLanguageTag("pt-BR")).format(Date(millis))
