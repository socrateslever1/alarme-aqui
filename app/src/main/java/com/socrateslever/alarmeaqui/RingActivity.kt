package com.socrateslever.alarmeaqui

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.socrateslever.alarmeaqui.data.AppTheme
import com.socrateslever.alarmeaqui.data.SettingsRepository
import com.socrateslever.alarmeaqui.service.GeoAlarmService
import com.socrateslever.alarmeaqui.service.RingingService
import com.socrateslever.alarmeaqui.ui.theme.GeoAlarmTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Tela cheia de toque: alarme de horário, temporizador, "esqueci
 * ligado" e aviso de perigo. Texto claro e curto, botão alcançável,
 * nada gigante ocupando a tela toda.
 */
@AndroidEntryPoint
class RingActivity : AppCompatActivity() {
    @Inject
    lateinit var settingsRepository: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        enableEdgeToEdge()

        val kind = intent.getStringExtra(RingingService.EXTRA_KIND)
            ?: RingingService.KIND_TIMER
        val id = intent.getStringExtra(RingingService.EXTRA_ID).orEmpty()
        val title = intent.getStringExtra(RingingService.EXTRA_TITLE).orEmpty()
        val subtitle = intent.getStringExtra(RingingService.EXTRA_SUBTITLE).orEmpty()

        setContent {
            val appTheme by settingsRepository.appThemeFlow
                .collectAsState(initial = AppTheme.AUTOMATICO)
            GeoAlarmTheme(appTheme = appTheme) {
                RingContent(
                    kind = kind,
                    title = title,
                    subtitle = subtitle,
                    onStop = {
                        when (kind) {
                            KIND_DANGER -> sendServiceAction(
                                GeoAlarmService.ACTION_SILENCE_DANGER, id,
                            )
                            else -> sendServiceAction(
                                RingingService.ACTION_RING_STOP, id,
                                target = RingingService::class.java,
                            )
                        }
                        finish()
                    },
                    onSnooze = {
                        sendServiceAction(
                            RingingService.ACTION_RING_SNOOZE, id,
                            target = RingingService::class.java,
                        )
                        finish()
                    },
                    onClose = { finish() },
                )
            }
        }
    }

    private fun sendServiceAction(
        action: String,
        id: String,
        target: Class<*> = GeoAlarmService::class.java,
    ) {
        val intent = Intent(this, target).apply {
            this.action = action
            putExtra(RingingService.EXTRA_ID, id)
            putExtra(GeoAlarmService.EXTRA_DANGER_ID, id)
        }
        runCatching { startService(intent) }
    }

    companion object {
        const val KIND_DANGER = "danger"
    }
}

@Composable
fun RingContent(
    kind: String,
    title: String,
    subtitle: String,
    onStop: () -> Unit,
    onSnooze: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    val isDanger = kind == RingActivity.KIND_DANGER
    val icon = when (kind) {
        RingActivity.KIND_DANGER -> Icons.Filled.WarningAmber
        RingingService.KIND_CLOCK -> Icons.Filled.Alarm
        RingingService.KIND_FORGOT -> Icons.Filled.PowerSettingsNew
        RingingService.KIND_PRESENCE -> Icons.Filled.Sensors
        RingingService.KIND_HOME -> Icons.Filled.Home
        else -> Icons.Filled.Timer
    }
    val headline = title.ifBlank {
        stringResource(
            when (kind) {
                RingActivity.KIND_DANGER -> R.string.danger_ahead_title
                RingingService.KIND_CLOCK -> R.string.time_clock_title
                RingingService.KIND_FORGOT -> R.string.forgot_title
                RingingService.KIND_PRESENCE -> R.string.presence_title
                RingingService.KIND_HOME -> R.string.casa_title
                else -> R.string.time_timer_done
            }
        )
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (isDanger) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.background
                }
            )
            .padding(horizontal = 24.dp, vertical = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = if (isDanger) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
                contentColor = if (isDanger) {
                    MaterialTheme.colorScheme.onError
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                },
                modifier = Modifier.size(72.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                text = headline,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = if (isDanger) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onBackground
                },
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    color = if (isDanger) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Spacer(Modifier.height(28.dp))
            if (kind == RingingService.KIND_CLOCK) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedButton(
                        onClick = onSnooze,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = RoundedCornerShape(percent = 50),
                    ) {
                        Text(
                            stringResource(R.string.time_snooze),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Button(
                        onClick = onStop,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = RoundedCornerShape(percent = 50),
                    ) {
                        Text(
                            stringResource(R.string.time_ring_stop),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            } else {
                Button(
                    onClick = onStop,
                    modifier = Modifier
                        .widthIn(min = 200.dp, max = 300.dp)
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(percent = 50),
                    colors = if (isDanger) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                ) {
                    Text(
                        text = stringResource(
                            if (isDanger) {
                                R.string.danger_silence_this
                            } else {
                                R.string.time_ring_stop
                            }
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (isDanger) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onClose,
                        modifier = Modifier
                            .widthIn(min = 200.dp, max = 300.dp)
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(percent = 50),
                    ) {
                        Text(stringResource(R.string.danger_keep_warning))
                    }
                }
            }
        }
    }
}

@Preview(name = "Perigo", widthDp = 360, heightDp = 740, showBackground = true)
@Composable
private fun RingDangerPreview() {
    GeoAlarmTheme(appTheme = AppTheme.NOITE) {
        RingContent(
            kind = RingActivity.KIND_DANGER,
            title = "Trecho de perigo à frente",
            subtitle = "Curva perigosa, a 1,0 km",
            onStop = {},
        )
    }
}

@Preview(name = "Temporizador", widthDp = 360, heightDp = 740, showBackground = true)
@Composable
private fun RingTimerPreview() {
    GeoAlarmTheme(appTheme = AppTheme.AMANHECER) {
        RingContent(
            kind = RingingService.KIND_TIMER,
            title = "Comida no fogo",
            subtitle = "Temporizador terminou",
            onStop = {},
        )
    }
}
