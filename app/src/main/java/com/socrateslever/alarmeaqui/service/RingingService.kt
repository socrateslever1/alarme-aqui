package com.socrateslever.alarmeaqui.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.socrateslever.alarmeaqui.GeoAlarmApplication
import com.socrateslever.alarmeaqui.R
import com.socrateslever.alarmeaqui.RingActivity
import com.socrateslever.alarmeaqui.time.TimeLogic
import com.socrateslever.alarmeaqui.time.TimeScheduler
import com.socrateslever.alarmeaqui.utils.AudioUtils
import com.socrateslever.alarmeaqui.utils.WakeLocker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Toque do alarme de horário, temporizador e "esqueci ligado".
 * Mesmo canal de alarme da chegada: toca no silencioso, com vibração,
 * tela cheia e, no temporizador, escalada se ninguém desligar.
 */
class RingingService : Service() {

    companion object {
        const val ACTION_RING = "ACTION_RING"
        const val ACTION_RING_STOP = "ACTION_RING_STOP"
        const val ACTION_RING_SNOOZE = "ACTION_RING_SNOOZE"
        const val EXTRA_KIND = "EXTRA_RING_KIND"
        const val EXTRA_ID = "EXTRA_RING_ID"
        const val EXTRA_TITLE = "EXTRA_RING_TITLE"
        const val EXTRA_SUBTITLE = "EXTRA_RING_SUBTITLE"

        const val KIND_CLOCK = "clock"
        const val KIND_TIMER = "timer"
        const val KIND_FORGOT = "forgot"
        const val KIND_PRESENCE = "presence"
        const val KIND_HOME = "home"

        private const val NOTIFICATION_ID = 42
        private const val CHANNEL_ID = "time_alarm_channel"
    }

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var scope = CoroutineScope(Dispatchers.Main + Job())
    private var escalationJob: Job? = null
    private var ringKind: String = KIND_TIMER
    private var ringId: String = ""
    private var ringTitle: String = ""
    private var ringSubtitle: String = ""
    private var startedAtMillis: Long = 0L

    override fun onCreate() {
        super.onCreate()
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager)
                .defaultVibrator
        } else {
            @Suppress("DEPRECATION") getSystemService(VIBRATOR_SERVICE) as Vibrator
        }
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RING_STOP -> {
                stopRinging()
                stopSelf()
            }
            ACTION_RING_SNOOZE -> {
                val alarmId = intent.getStringExtra(EXTRA_ID) ?: ringId
                scope.launch {
                    val repository = (application as GeoAlarmApplication).timeRepository
                    val alarm = repository.getClockAlarm(alarmId)
                    TimeScheduler(this@RingingService).scheduleSnooze(
                        alarmId, alarm?.snoozeMinutes ?: 10,
                    )
                    stopRinging()
                    stopSelf()
                }
            }
            else -> {
                ringKind = intent?.getStringExtra(EXTRA_KIND) ?: KIND_TIMER
                ringId = intent?.getStringExtra(EXTRA_ID).orEmpty()
                ringTitle = intent?.getStringExtra(EXTRA_TITLE).orEmpty()
                ringSubtitle = intent?.getStringExtra(EXTRA_SUBTITLE).orEmpty()
                startedAtMillis = System.currentTimeMillis()
                startForegroundWith(buildNotification())
                WakeLocker.acquire(this)
                startSoundAndVibration()
                startEscalationIfTimer()
            }
        }
        return START_STICKY
    }

    private fun startForegroundWith(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startSoundAndVibration() {
        scope.launch {
            val settings = (application as GeoAlarmApplication).settingsRepository
            val ringtone = settings.ringtoneSettingsFlow.first()
            if (ringtone.enabled && mediaPlayer == null) {
                mediaPlayer = AudioUtils.playRingtoneViaMedia(
                    this@RingingService, ringtone.ringtoneUri,
                )
            }
        }
        vibrateStep(0)
    }

    private fun vibrateStep(step: Int) {
        val pattern = if (ringKind == KIND_TIMER) {
            TimeLogic.vibrationPatternForStep(step)
        } else {
            TimeLogic.ARRIVAL_VIBRATION
        }
        vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
    }

    /**
     * Comida no fogo: se não desligar, repete mais forte a cada degrau
     * e para sozinho no teto, para não drenar a bateria.
     */
    private fun startEscalationIfTimer() {
        escalationJob?.cancel()
        if (ringKind == KIND_PRESENCE || ringKind == KIND_HOME) {
            // Presença/Casa tocando como alarme para sozinha em 30s: avisa
            // forte, sem virar sirene esquecida.
            escalationJob = scope.launch {
                delay(30_000L)
                stopRinging()
                stopSelf()
            }
            return
        }
        if (ringKind != KIND_TIMER) return
        escalationJob = scope.launch {
            var currentStep = 0
            while (true) {
                delay(5_000L)
                val elapsed = System.currentTimeMillis() - startedAtMillis
                if (TimeLogic.timerRingExpired(elapsed)) {
                    Log.d("RingingService", "Temporizador parou no teto de toque")
                    stopRinging()
                    stopSelf()
                    return@launch
                }
                val step = TimeLogic.timerEscalationStep(elapsed)
                if (step != currentStep) {
                    currentStep = step
                    vibrateStep(step)
                    val manager = getSystemService(NotificationManager::class.java)
                    manager.notify(NOTIFICATION_ID, buildNotification())
                }
            }
        }
    }

    private fun stopRinging() {
        escalationJob?.cancel()
        vibrator?.cancel()
        mediaPlayer?.apply {
            if (isPlaying) stop()
            release()
        }
        mediaPlayer = null
        AudioUtils.abandonAudioFocus(this)
        WakeLocker.release()
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.time_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = getString(R.string.time_channel_desc)
            setBypassDnd(true)
        }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val fullScreenIntent = Intent(this, RingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_KIND, ringKind)
            putExtra(EXTRA_ID, ringId)
            putExtra(EXTRA_TITLE, ringTitle)
            putExtra(EXTRA_SUBTITLE, ringSubtitle)
        }
        val fullScreenPending = PendingIntent.getActivity(
            this, 7, fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = Intent(this, RingingService::class.java).apply {
            action = ACTION_RING_STOP
        }
        val stopPending = PendingIntent.getService(
            this, 8, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(ringTitle.ifBlank { getString(R.string.time_ring_title) })
            .setContentText(ringSubtitle)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(fullScreenPending)
            .setFullScreenIntent(fullScreenPending, true)
            .addAction(0, getString(R.string.time_ring_stop), stopPending)
        if (ringKind == KIND_CLOCK) {
            val snoozeIntent = Intent(this, RingingService::class.java).apply {
                action = ACTION_RING_SNOOZE
                putExtra(EXTRA_ID, ringId)
            }
            val snoozePending = PendingIntent.getService(
                this, 9, snoozeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, getString(R.string.time_snooze), snoozePending)
        }
        return builder.build()
    }

    override fun onDestroy() {
        stopRinging()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
