package com.securitysystem.v2.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

/**
 * Plays a full-volume USAGE_ALARM siren and strong repeating vibration pattern
 * capable of breaking through Silent / Do-Not-Disturb modes.
 */
object AlarmAudioController {
    private const val TAG = "AlarmAudioController"

    @Volatile
    private var isPlaying = false
    private var mediaPlayer: MediaPlayer? = null
    private var toneGenerator: ToneGenerator? = null
    private var vibrator: Vibrator? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private var previousAlarmVolume: Int? = null

    @Synchronized
    fun start(context: Context, maxVolumeOverride: Boolean) {
        if (isPlaying) return
        isPlaying = true
        val appCtx = context.applicationContext
        audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

        // Request exclusive transient audio focus on USAGE_ALARM
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        runCatching {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(false)
                .build()
            focusRequest = req
            audioManager?.requestAudioFocus(req)
        }

        // Optionally push STREAM_ALARM to maximum volume and save prior volume to restore on stop
        if (maxVolumeOverride) {
            runCatching {
                audioManager?.let { am ->
                    previousAlarmVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
                    val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                    am.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0)
                }
            }.onFailure { Log.w(TAG, "Could not raise STREAM_ALARM volume", it) }
        }

        // Start alarm sound via MediaPlayer, with ToneGenerator fallback if device has no ringtone URI
        val startedMp = runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: return@runCatching false

            val mp = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(appCtx, uri)
                isLooping = true
                prepare()
                start()
            }
            mediaPlayer = mp
            true
        }.getOrElse {
            Log.w(TAG, "MediaPlayer alarm failed, falling back to ToneGenerator", it)
            false
        }

        if (!startedMp) {
            runCatching {
                val tg = ToneGenerator(AudioManager.STREAM_ALARM, 100)
                tg.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK)
                toneGenerator = tg
            }
        }

        // Strong repeating emergency vibration
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (appCtx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appCtx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator = vib
            val pattern = longArrayOf(0, 650, 220, 650, 220, 950, 300)
            val effect = VibrationEffect.createWaveform(pattern, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val vAttrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                vib.vibrate(effect, vAttrs)
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(effect, attrs)
            }
        }
    }

    @Synchronized
    fun stop() {
        isPlaying = false
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null

        runCatching {
            toneGenerator?.stopTone()
            toneGenerator?.release()
        }
        toneGenerator = null

        runCatching {
            vibrator?.cancel()
        }
        vibrator = null

        // Restore prior alarm volume
        previousAlarmVolume?.let { prev ->
            runCatching {
                audioManager?.setStreamVolume(AudioManager.STREAM_ALARM, prev, 0)
            }
        }
        previousAlarmVolume = null

        focusRequest?.let { req ->
            runCatching { audioManager?.abandonAudioFocusRequest(req) }
        }
        focusRequest = null
    }
}
