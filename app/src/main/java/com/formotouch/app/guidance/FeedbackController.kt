package com.formotouch.app.guidance

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.util.Log
import com.formotouch.app.R
import com.formotouch.app.model.AudioRoutingMode
import java.util.Locale

/**
 * 100% offline multimodal feedback controller:
 *  - TextToSpeech (Traditional Chinese zh-TW, prefers offline voice)
 *  - SoundPool (low-latency radar proximity beep & crisp lock chime from res/raw/)
 *  - VibrationEffect (gentle single pulse, escalating short pulses, double strong confirm)
 */
class FeedbackController(context: Context) {

    companion object {
        private const val TAG = "FormoTouch.Feedback"
        private val LOCALE_ZH_TW = Locale("zh", "TW")
    }

    private val appContext = context.applicationContext

    private var tts: TextToSpeech? = null
    @Volatile
    private var isTtsReady = false

    private val soundPool: SoundPool
    private var beepSoundId: Int = 0
    private var dingSoundId: Int = 0
    @Volatile
    private var beepLoaded = false
    @Volatile
    private var dingLoaded = false

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Volatile
    var routingMode: AudioRoutingMode = AudioRoutingMode.AUTO_SMART

    fun isHeadsetConnected(): Boolean {
        val manager = audioManager ?: return false
        val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return outputs.any { dev ->
            when (dev.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_HEARING_AID -> true
                else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        dev.type == AudioDeviceInfo.TYPE_BLE_BROADCAST)
            }
        }
    }

    private fun audioAllowed(): Boolean = when (routingMode) {
        AudioRoutingMode.AUTO_SMART -> true
        AudioRoutingMode.HAPTIC_ONLY -> false
        AudioRoutingMode.SPEAKER_ALLOWED -> true
        AudioRoutingMode.EARPIECE_FIRST -> isHeadsetConnected()
    }

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    init {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        soundPool = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(audioAttributes)
            .build()

        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                if (sampleId == beepSoundId) beepLoaded = true
                if (sampleId == dingSoundId) dingLoaded = true
            }
        }

        beepSoundId = soundPool.load(appContext, R.raw.beep_radar, 1)
        dingSoundId = soundPool.load(appContext, R.raw.ding_lock, 1)

        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                configureOfflineChineseTts()
            } else {
                Log.w(TAG, "TextToSpeech init failed with status=$status")
            }
        }
    }

    private fun configureOfflineChineseTts() {
        val engine = tts ?: return
        val result = engine.setLanguage(LOCALE_ZH_TW)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.TRADITIONAL_CHINESE)
        }

        // Prefer a locally installed offline Traditional Chinese voice so Airplane Mode never stalls
        try {
            val offlineVoice = engine.voices
                ?.filter { !it.isNetworkConnectionRequired }
                ?.firstOrNull { voice ->
                    voice.locale.language == "zh" &&
                        (voice.locale.country.equals("TW", ignoreCase = true) ||
                            voice.locale.script.equals("Hant", ignoreCase = true))
                }
                ?: engine.voices?.firstOrNull {
                    !it.isNetworkConnectionRequired && it.locale.language == "zh"
                }
            if (offlineVoice != null) {
                if (engine.setVoice(offlineVoice) != TextToSpeech.SUCCESS) return
                Log.i(TAG, "Selected offline zh-TW TTS voice: ${offlineVoice.name}")
            } else return
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to enumerate offline TTS voices: ${t.message}")
            return
        }

        engine.setSpeechRate(1.18f)
        engine.setPitch(1.0f)
        isTtsReady = true
    }

    val voiceReady get() = isTtsReady
    private var stream = 0

    fun execute(commands: List<FeedbackCommand>) {
        for (cmd in commands) {
            when (cmd) {
                is FeedbackCommand.SpeakDirection -> {
                    if (audioAllowed()) {
                        speak(cmd.phrase, flush = true)
                    } else {
                        // Prevent zero-feedback dead zone in FAR zone when audio is muted/headset absent
                        vibrateOneShot(durationMs = 45L, amplitude = 90)
                    }
                }
                is FeedbackCommand.SpeakPauseRealign -> {
                    if (audioAllowed()) speak(cmd.phrase, flush = true)
                    else vibrateOneShot(durationMs = 60L, amplitude = 110)
                }
                is FeedbackCommand.StopSpeech -> stopAll()
                is FeedbackCommand.PlayRadarPulse -> {
                    playRadarBeep(cmd.playbackRate, cmd.volume)
                    vibrateOneShot(cmd.vibrationDurationMs, cmd.vibrationAmplitude)
                }
                is FeedbackCommand.PlayLockConfirmation -> {
                    playLockChime()
                    vibrateDoubleConfirm()
                    speak(cmd.voicePhrase, flush = true)
                }
            }
        }
    }

    fun speakAnnouncement(text: String) {
        speak(text, flush = true)
    }

    fun stopAll() {
        stopSpeech()
        vibrator?.cancel()
        if (stream != 0) soundPool.stop(stream)
    }

    private fun speak(text: String, flush: Boolean) {
        if (!isTtsReady || text.isBlank() || !audioAllowed()) return
        val queueMode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        tts?.speak(text, queueMode, null, "formotouch_${System.nanoTime()}")
    }

    private fun stopSpeech() {
        if (isTtsReady) {
            tts?.stop()
        }
    }

    private fun playRadarBeep(rate: Float, volume: Float) {
        if (!beepLoaded || beepSoundId == 0 || !audioAllowed()) return
        val safeRate = rate.coerceIn(0.5f, 2.0f)
        val safeVol = volume.coerceIn(0.1f, 1.0f)
        stream = soundPool.play(beepSoundId, safeVol, safeVol, 1, 0, safeRate)
    }

    private fun playLockChime() {
        if (!dingLoaded || dingSoundId == 0 || !audioAllowed()) return
        stream = soundPool.play(dingSoundId, 1.0f, 1.0f, 2, 0, 1.0f)
    }

    private fun vibrateOneShot(durationMs: Long, amplitude: Int) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        val resolvedAmp = if (vib.hasAmplitudeControl()) {
            amplitude.coerceIn(1, 255)
        } else {
            VibrationEffect.DEFAULT_AMPLITUDE
        }
        vib.vibrate(VibrationEffect.createOneShot(durationMs.coerceAtLeast(15L), resolvedAmp))
    }

    private fun vibrateDoubleConfirm() {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        val timings = longArrayOf(0L, 95L, 70L, 150L)
        val effect = if (vib.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(timings, intArrayOf(0, 255, 0, 255), -1)
        } else {
            VibrationEffect.createWaveform(timings, -1)
        }
        vib.vibrate(effect)
    }

    fun release() {
        stopAll()
        try {
            tts?.shutdown()
        } catch (t: Throwable) {
            Log.w(TAG, "TTS shutdown failed: ${t.message}")
        } finally {
            tts = null
            isTtsReady = false
        }
        try {
            soundPool.release()
        } catch (t: Throwable) {
            Log.w(TAG, "SoundPool release failed: ${t.message}")
        }
    }
}
