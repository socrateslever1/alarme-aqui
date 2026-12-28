package com.socrateslever.alarmeaqui.utils

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.util.Log

/**
 * Audio utility class
 */
object AudioUtils {
    private const val TAG = "AudioUtils"

    // Audio focus request for pausing other apps
    private var audioFocusRequest: AudioFocusRequest? = null

    // Alarm volume before we raised it, restored when the alarm stops.
    private var previousAlarmVolume: Int? = null

    /** Alarm stream: rings even when the phone is on silent/vibrate. */
    fun alarmAudioAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    /**
     * Raise the alarm volume to an audible level if it is too low.
     * Returns the volume to apply, or null when it is already audible.
     */
    fun targetAlarmVolume(current: Int, max: Int): Int? {
        if (max <= 0) return null
        val audible = (max * 7 + 9) / 10 // at least 70% of max, rounded up
        return if (current < audible) audible else null
    }

    private fun ensureAudibleAlarmVolume(context: Context) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        val current = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        val target = targetAlarmVolume(current, max) ?: return
        if (previousAlarmVolume == null) previousAlarmVolume = current
        runCatching {
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, target, 0)
        }.onFailure { Log.e(TAG, "Failed to raise alarm volume", it) }
    }

    fun restoreAlarmVolume(context: Context) {
        val previous = previousAlarmVolume ?: return
        previousAlarmVolume = null
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        runCatching {
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, previous, 0)
        }.onFailure { Log.e(TAG, "Failed to restore alarm volume", it) }
    }

    // Headphone device types
    private val HEADPHONE_TYPES = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_USB_HEADSET,
    ).let { types ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            types + AudioDeviceInfo.TYPE_BLE_HEADSET + AudioDeviceInfo.TYPE_BLE_SPEAKER
        } else {
            types
        }
    }

    /**
     * Check if headphones are connected (Bluetooth or wired)
     */
    fun isHeadphoneConnected(context: Context): Boolean {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        val connected = devices.any { device ->
            device.type in HEADPHONE_TYPES
        }

        Log.d(TAG, "Headphone connected: $connected, devices: ${devices.map { it.type }}")
        return connected
    }

    /**
     * Get the ringtone display name
     */
    fun getRingtoneName(context: Context, uriString: String?): String? {
        if (uriString == null) return null
        return try {
            val uri = Uri.parse(uriString)
            val ringtone = RingtoneManager.getRingtone(context, uri)
            ringtone?.getTitle(context)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get ringtone name", e)
            null
        }
    }

    /**
     * Request audio focus (pauses other music)
     */
    private fun requestAudioFocus(context: Context): Boolean {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        
        val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(alarmAudioAttributes())
            .build()
        
        audioFocusRequest = focusRequest
        val result = audioManager.requestAudioFocus(focusRequest)
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    /**
     * Abandon audio focus (resumes other music)
     */
    fun abandonAudioFocus(context: Context) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioFocusRequest?.let {
            audioManager.abandonAudioFocusRequest(it)
            audioFocusRequest = null
        }
        restoreAlarmVolume(context)
    }

    /**
     * Play the arrival alarm on the alarm stream, so it rings even when the
     * phone is on silent/vibrate, with or without headphones.
     * @param uriString Ringtone URI, null means use default alarm sound
     * @return MediaPlayer instance, caller is responsible for stop() and release()
     */
    fun playRingtoneViaMedia(context: Context, uriString: String? = null): MediaPlayer? {
        return try {
            val ringtoneUri = if (uriString != null) {
                Uri.parse(uriString)
            } else {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: return null
            }

            ensureAudibleAlarmVolume(context)
            requestAudioFocus(context)

            MediaPlayer().apply {
                setDataSource(context, ringtoneUri)
                setAudioAttributes(alarmAudioAttributes())
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to play alarm sound", e)
            null
        }
    }

    private var dangerToneGenerator: ToneGenerator? = null

    /**
     * Aviso de perigo: três apitos secos no canal de alarme (toca no
     * silencioso), bem diferente do toque contínuo da chegada.
     * Quem chama agenda as repetições; [stopDangerTone] corta na hora.
     */
    fun playDangerTone(context: Context) {
        ensureAudibleAlarmVolume(context)
        requestAudioFocus(context)
        runCatching {
            if (dangerToneGenerator == null) {
                dangerToneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, 100)
            }
            dangerToneGenerator?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 700)
        }.onFailure { Log.e(TAG, "Failed to play danger tone", it) }
    }

    fun stopDangerTone() {
        runCatching { dangerToneGenerator?.stopTone() }
    }

    /**
     * Play preview (non-looping)
     */
    fun playPreview(context: Context, uriString: String? = null): MediaPlayer? {
        return try {
            val ringtoneUri = if (uriString != null) {
                Uri.parse(uriString)
            } else {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: return null
            }

            ensureAudibleAlarmVolume(context)
            requestAudioFocus(context)

            MediaPlayer().apply {
                setDataSource(context, ringtoneUri)
                setAudioAttributes(alarmAudioAttributes())
                isLooping = false
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to play preview", e)
            null
        }
    }
}
