package com.socrateslever.alarmeaqui.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.maps.model.LatLng
import com.socrateslever.alarmeaqui.R
import com.socrateslever.alarmeaqui.data.ClockAlarm
import com.socrateslever.alarmeaqui.data.ForgotItem
import com.socrateslever.alarmeaqui.time.TimeLogic
import com.socrateslever.alarmeaqui.ui.viewmodel.TimeViewModel
import com.socrateslever.alarmeaqui.util.ExactAlarmPermissionHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val TIMER_PRESETS = listOf(5, 10, 15, 30)
private val SNOOZE_OPTIONS = listOf(5, 10, 15)
private val FORGOT_TIMER_OPTIONS = listOf(0, 15, 30, 60)
private val FORGOT_RADIUS_OPTIONS = listOf(100.0, 200.0, 500.0, 1_000.0)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeScreen(
    isLandscape: Boolean = false,
    viewModel: TimeViewModel = hiltViewModel(),
) {
    val clockAlarms by viewModel.clockAlarms.collectAsStateWithLifecycle()
    val countdowns by viewModel.countdowns.collectAsStateWithLifecycle()
    val forgotItems by viewModel.forgotItems.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var editingClock by remember { mutableStateOf<ClockAlarm?>(null) }
    var showClockEditor by remember { mutableStateOf(false) }
    var editingForgot by remember { mutableStateOf<ForgotItem?>(null) }
    var showForgotEditor by remember { mutableStateOf(false) }
    var timerName by remember { mutableStateOf("") }
    var customMinutes by remember { mutableStateOf("") }
    val defaultTimerName = stringResource(R.string.time_timer_default_name)

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(countdowns.isNotEmpty()) {
        while (countdowns.isNotEmpty()) {
            nowMillis = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.time_title),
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
            if (!ExactAlarmPermissionHelper.canScheduleExactAlarms(context)) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.time_exact_alarm_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(10.dp))
                            Button(onClick = {
                                runCatching {
                                    context.startActivity(
                                        ExactAlarmPermissionHelper
                                            .createRequestExactAlarmIntent(context)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }) {
                                Text(stringResource(R.string.time_exact_alarm_button))
                            }
                        }
                    }
                }
            }

            // ---------------------------------------------------------
            // Alarme de horário
            // ---------------------------------------------------------
            item { SectionTitle(Icons.Filled.Alarm, R.string.time_clock_section) }
            if (clockAlarms.isEmpty()) {
                item { EmptyHint(stringResource(R.string.time_clock_empty)) }
            }
            items(clockAlarms, key = { "clock_" + it.id }) { alarm ->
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
                                "%02d:%02d".format(alarm.hour, alarm.minute),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (alarm.isEnabled) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Text(
                                listOf(
                                    alarm.name,
                                    daysLabel(alarm.daysMask),
                                ).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = {
                            editingClock = alarm
                            showClockEditor = true
                        }) {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = stringResource(R.string.common_edit),
                            )
                        }
                        IconButton(onClick = { viewModel.deleteClockAlarm(alarm) }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = stringResource(
                                    R.string.time_clock_delete
                                ),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                        Switch(
                            checked = alarm.isEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.toggleClockAlarm(alarm, enabled)
                            },
                        )
                    }
                }
            }
            item {
                OutlinedButton(
                    onClick = {
                        editingClock = null
                        showClockEditor = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.time_clock_new))
                }
            }

            // ---------------------------------------------------------
            // Temporizador
            // ---------------------------------------------------------
            item { SectionTitle(Icons.Filled.Timer, R.string.time_timer_section) }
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
                            stringResource(R.string.time_timer_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = timerName,
                            onValueChange = { timerName = it },
                            label = { Text(stringResource(R.string.time_timer_name)) },
                            placeholder = { Text(defaultTimerName) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TIMER_PRESETS.forEach { minutes ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        viewModel.startTimer(
                                            timerName.ifBlank { defaultTimerName },
                                            minutes,
                                        )
                                    },
                                    label = { Text("$minutes min") },
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = customMinutes,
                                onValueChange = { value ->
                                    customMinutes = value.filter { it.isDigit() }
                                        .take(4)
                                },
                                label = {
                                    Text(stringResource(R.string.time_timer_custom))
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = {
                                    val minutes = customMinutes.toIntOrNull() ?: 0
                                    if (minutes > 0) {
                                        viewModel.startTimer(
                                            timerName.ifBlank { defaultTimerName },
                                            minutes,
                                        )
                                        customMinutes = ""
                                    }
                                },
                                enabled = (customMinutes.toIntOrNull() ?: 0) > 0,
                            ) {
                                Text(stringResource(R.string.time_timer_start))
                            }
                        }
                    }
                }
            }
            items(countdowns, key = { "count_" + it.id }) { countdown ->
                val remaining = countdown.endsAtMillis - nowMillis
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
                        Icon(Icons.Filled.Timer, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                countdown.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                stringResource(
                                    R.string.time_timer_remaining,
                                    TimeLogic.countdownText(remaining),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        OutlinedButton(
                            onClick = { viewModel.cancelCountdown(countdown) }
                        ) {
                            Text(stringResource(R.string.common_cancel))
                        }
                    }
                }
            }

            // ---------------------------------------------------------
            // Esqueci ligado
            // ---------------------------------------------------------
            item {
                SectionTitle(Icons.Filled.PowerSettingsNew, R.string.forgot_section)
            }
            item {
                Text(
                    stringResource(R.string.forgot_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(forgotItems, key = { "forgot_" + it.id }) { item ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (item.isOn) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        contentColor = if (item.isOn) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.PowerSettingsNew,
                            contentDescription = null,
                            tint = if (item.isOn) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                item.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                listOf(
                                    stringResource(
                                        if (item.isOn) R.string.forgot_is_on
                                        else R.string.forgot_is_off
                                    ),
                                    radiusLabel(item.exitRadiusMeters),
                                    if (item.timerMinutes > 0) {
                                        "${item.timerMinutes} min"
                                    } else {
                                        ""
                                    },
                                ).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = {
                            editingForgot = item
                            showForgotEditor = true
                        }) {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = stringResource(R.string.common_edit),
                            )
                        }
                        IconButton(onClick = { viewModel.deleteForgotItem(item) }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = stringResource(
                                    R.string.forgot_delete
                                ),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                        Switch(
                            checked = item.isOn,
                            onCheckedChange = { on ->
                                viewModel.toggleForgotItem(item, on)
                            },
                        )
                    }
                }
            }
            item {
                OutlinedButton(
                    onClick = {
                        editingForgot = null
                        showForgotEditor = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.forgot_new))
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showClockEditor) {
        ClockAlarmEditor(
            initial = editingClock,
            onDismiss = { showClockEditor = false },
            onSave = { alarm ->
                viewModel.saveClockAlarm(alarm)
                showClockEditor = false
            },
        )
    }
    if (showForgotEditor) {
        ForgotItemEditor(
            initial = editingForgot,
            viewModel = viewModel,
            onDismiss = { showForgotEditor = false },
            onSave = { item ->
                viewModel.saveForgotItem(item)
                showForgotEditor = false
            },
        )
    }
}

@Composable
private fun SectionTitle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    titleRes: Int,
) {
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

@Composable
private fun daysLabel(daysMask: Int): String {
    val days = TimeLogic.daysFromMask(daysMask)
    return when {
        days.isEmpty() -> stringResource(R.string.time_clock_once)
        days.size == 7 -> stringResource(R.string.time_clock_every_day)
        else -> {
            val letters = listOf(
                R.string.day_sun, R.string.day_mon, R.string.day_tue,
                R.string.day_wed, R.string.day_thu, R.string.day_fri,
                R.string.day_sat,
            )
            val letterTexts = letters.map { stringResource(it) }
            days.sorted().joinToString(" ") { day -> letterTexts[day - 1] }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClockAlarmEditor(
    initial: ClockAlarm?,
    onDismiss: () -> Unit,
    onSave: (ClockAlarm) -> Unit,
) {
    val timeState = rememberTimePickerState(
        initialHour = initial?.hour ?: 7,
        initialMinute = initial?.minute ?: 0,
        is24Hour = true,
    )
    var name by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var days by remember(initial?.id) {
        mutableStateOf(TimeLogic.daysFromMask(initial?.daysMask ?: 0))
    }
    var snooze by remember(initial?.id) {
        mutableStateOf(initial?.snoozeMinutes ?: 10)
    }
    val dayLetters = listOf(
        R.string.day_sun, R.string.day_mon, R.string.day_tue,
        R.string.day_wed, R.string.day_thu, R.string.day_fri,
        R.string.day_sat,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (initial == null) R.string.time_clock_new
                    else R.string.common_edit
                )
            )
        },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TimePicker(state = timeState)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.time_clock_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.time_clock_days),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (1..7).forEach { day ->
                        FilterChip(
                            selected = day in days,
                            onClick = {
                                days = if (day in days) days - day else days + day
                            },
                            label = { Text(stringResource(dayLetters[day - 1])) },
                        )
                    }
                }
                Text(
                    if (days.isEmpty()) {
                        stringResource(R.string.time_clock_once)
                    } else {
                        daysLabel(TimeLogic.daysMask(days))
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(R.string.time_clock_snooze),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    SNOOZE_OPTIONS.forEach { option ->
                        FilterChip(
                            selected = snooze == option,
                            onClick = { snooze = option },
                            label = { Text("$option min") },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    (initial ?: ClockAlarm(hour = 7, minute = 0)).copy(
                        name = name.trim(),
                        hour = timeState.hour,
                        minute = timeState.minute,
                        daysMask = TimeLogic.daysMask(days),
                        isEnabled = true,
                        snoozeMinutes = snooze,
                    )
                )
            }) {
                Text(stringResource(R.string.time_clock_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@Composable
private fun ForgotItemEditor(
    initial: ForgotItem?,
    viewModel: TimeViewModel,
    onDismiss: () -> Unit,
    onSave: (ForgotItem) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var home by remember(initial?.id) {
        mutableStateOf(
            initial?.let { LatLng(it.homeLatitude, it.homeLongitude) }
        )
    }
    var radius by remember(initial?.id) {
        mutableStateOf(initial?.exitRadiusMeters ?: 200.0)
    }
    var timerMinutes by remember(initial?.id) {
        mutableStateOf(initial?.timerMinutes ?: 0)
    }
    val needHome = stringResource(R.string.forgot_need_home)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (initial == null) R.string.forgot_new
                    else R.string.common_edit
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.forgot_name)) },
                    placeholder = { Text(stringResource(R.string.forgot_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val position = viewModel.currentPosition()
                            if (position != null) {
                                home = position
                            } else {
                                Toast.makeText(
                                    context,
                                    R.string.danger_no_location,
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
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
                    Text(
                        stringResource(
                            if (home != null) R.string.forgot_home_set
                            else R.string.forgot_home_here
                        )
                    )
                }
                Text(
                    stringResource(R.string.forgot_exit_radius),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FORGOT_RADIUS_OPTIONS.forEach { option ->
                        FilterChip(
                            selected = radius == option,
                            onClick = { radius = option },
                            label = { Text(radiusLabel(option)) },
                        )
                    }
                }
                Text(
                    stringResource(R.string.forgot_timer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FORGOT_TIMER_OPTIONS.forEach { option ->
                        FilterChip(
                            selected = timerMinutes == option,
                            onClick = { timerMinutes = option },
                            label = {
                                Text(
                                    if (option == 0) {
                                        stringResource(R.string.forgot_timer_none)
                                    } else {
                                        "$option min"
                                    }
                                )
                            },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val homePosition = home
                    if (homePosition == null) {
                        Toast.makeText(context, needHome, Toast.LENGTH_LONG).show()
                    } else {
                        onSave(
                            (initial ?: ForgotItem(
                                name = "",
                                homeLatitude = homePosition.latitude,
                                homeLongitude = homePosition.longitude,
                            )).copy(
                                name = name.trim(),
                                homeLatitude = homePosition.latitude,
                                homeLongitude = homePosition.longitude,
                                exitRadiusMeters = radius,
                                timerMinutes = timerMinutes,
                            )
                        )
                    }
                },
                enabled = name.isNotBlank(),
            ) {
                Text(stringResource(R.string.forgot_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}
