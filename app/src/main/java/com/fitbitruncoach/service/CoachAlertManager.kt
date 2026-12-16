package com.fitbitruncoach.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import com.fitbitruncoach.R
import com.fitbitruncoach.model.CoachSettings
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class AlertKind {
    PHASE_RUN,
    PHASE_WALK,
    HR_TOO_HIGH,
    HR_TOO_LOW,
    WORKOUT_DONE
}

private data class PendingSpeech(
    val file: File,
    val duckMusic: Boolean,
    val boostDb: Int,
    val fallbackText: String,
    val speechRate: Float
)

/**
 * Handles:
 * 1. French TTS with slower natural cadence, pre-ducking delay (so music lowers before speech starts),
 *    and software loudness boost (LoudnessEnhancer) so voice clearly cuts through music.
 * 2. Phone vibrations with distinct patterns.
 * 3. High-priority local notifications relayed to Fitbit Charge 6.
 */
class CoachAlertManager(private val context: Context) {

    companion object {
        const val WATCH_ALERT_CHANNEL_ID = "coach_watch_alerts"
        private const val WATCH_ALERT_NOTIFICATION_ID = 2001
        private const val DUCK_LEAD_DELAY_MS = 220L
        private const val DUCK_TAIL_DELAY_MS = 160L
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val speechAudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var activeFocusRequest: AudioFocusRequest? = null
    private var activePlayer: MediaPlayer? = null
    private var activeEnhancer: LoudnessEnhancer? = null
    private val pendingSpeeches = ConcurrentHashMap<String, PendingSpeech>()

    init {
        createWatchNotificationChannel()
        initTts()
    }

    private fun createWatchNotificationChannel() {
        val channel = NotificationChannel(
            WATCH_ALERT_CHANNEL_ID,
            "Alertes Coach (Montre Fitbit)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifications relayées sur le Fitbit Charge 6 pour les changements de phase et le cardio"
            enableVibration(true)
            setSound(null, null)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun initTts() {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.FRANCE
                tts?.setAudioAttributes(speechAudioAttributes)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit

                    override fun onDone(utteranceId: String?) {
                        val pending = utteranceId?.let { pendingSpeeches.remove(it) }
                        if (pending != null) {
                            mainHandler.post { playSynthesizedFile(pending) }
                        } else {
                            mainHandler.postDelayed({ abandonAudioFocus() }, DUCK_TAIL_DELAY_MS)
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        handleUtteranceError(utteranceId)
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        handleUtteranceError(utteranceId)
                    }
                })
                ttsReady = true
            }
        }
    }

    private fun handleUtteranceError(utteranceId: String?) {
        val pending = utteranceId?.let { pendingSpeeches.remove(it) }
        if (pending != null) {
            runCatching { pending.file.delete() }
            mainHandler.post {
                speakDirectFallback(pending.fallbackText, pending.duckMusic, pending.speechRate)
            }
        } else {
            mainHandler.post { abandonAudioFocus() }
        }
    }

    fun dispatchAlert(
        settings: CoachSettings,
        kind: AlertKind,
        spokenText: String,
        watchTitle: String,
        watchBody: String
    ) {
        if (settings.audioEnabled) {
            speakWithDuckingAndBoost(spokenText, settings)
        }
        if (settings.phoneVibrationEnabled) {
            vibratePhone(kind)
        }
        if (settings.watchNotificationEnabled) {
            sendWatchNotification(watchTitle, watchBody)
        }
    }

    fun testVoice(settings: CoachSettings) {
        speakWithDuckingAndBoost(
            "Test de la voix du coach. Cours trente secondes, reste dans ta zone cible.",
            settings
        )
    }

    private fun speakWithDuckingAndBoost(text: String, settings: CoachSettings) {
        val engine = tts
        if (!ttsReady || engine == null) return

        val rate = settings.ttsSpeechRate.coerceIn(0.90f, 1.30f)
        engine.setSpeechRate(rate)
        engine.setPitch(1.0f)

        val utteranceId = "coach_${UUID.randomUUID()}"
        val outFile = File(context.cacheDir, "$utteranceId.wav")
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }

        pendingSpeeches[utteranceId] = PendingSpeech(
            file = outFile,
            duckMusic = settings.audioDuckingEnabled,
            boostDb = settings.ttsBoostDb.coerceIn(0, 12),
            fallbackText = text,
            speechRate = rate
        )

        val result = runCatching {
            engine.synthesizeToFile(text, params, outFile, utteranceId)
        }.getOrElse { TextToSpeech.ERROR }

        if (result != TextToSpeech.SUCCESS) {
            pendingSpeeches.remove(utteranceId)
            runCatching { outFile.delete() }
            speakDirectFallback(text, settings.audioDuckingEnabled, rate)
        }
    }

    private fun playSynthesizedFile(speech: PendingSpeech) {
        if (!speech.file.exists() || speech.file.length() == 0L) {
            runCatching { speech.file.delete() }
            speakDirectFallback(speech.fallbackText, speech.duckMusic, speech.speechRate)
            return
        }

        releaseActivePlayer()

        if (speech.duckMusic) {
            requestDuckingFocus()
        }

        val startDelay = if (speech.duckMusic) DUCK_LEAD_DELAY_MS else 0L
        mainHandler.postDelayed({
            runCatching {
                val player = MediaPlayer().apply {
                    setAudioAttributes(speechAudioAttributes)
                    setDataSource(speech.file.absolutePath)
                    setVolume(1.0f, 1.0f)
                    prepare()
                }
                activePlayer = player

                if (speech.boostDb > 0) {
                    runCatching {
                        val enhancer = LoudnessEnhancer(player.audioSessionId).apply {
                            setTargetGain(speech.boostDb * 100) // dB -> millibels
                            enabled = true
                        }
                        activeEnhancer = enhancer
                    }
                }

                player.setOnCompletionListener {
                    releaseActivePlayer()
                    runCatching { speech.file.delete() }
                    mainHandler.postDelayed({ abandonAudioFocus() }, DUCK_TAIL_DELAY_MS)
                }
                player.setOnErrorListener { _, _, _ ->
                    releaseActivePlayer()
                    runCatching { speech.file.delete() }
                    abandonAudioFocus()
                    true
                }
                player.start()
            }.onFailure {
                releaseActivePlayer()
                runCatching { speech.file.delete() }
                speakDirectFallback(speech.fallbackText, speech.duckMusic, speech.speechRate)
            }
        }, startDelay)
    }

    private fun speakDirectFallback(text: String, duckMusic: Boolean, speechRate: Float) {
        val engine = tts
        if (!ttsReady || engine == null) return
        engine.setSpeechRate(speechRate)
        if (duckMusic) {
            requestDuckingFocus()
            engine.playSilentUtterance(DUCK_LEAD_DELAY_MS, TextToSpeech.QUEUE_FLUSH, "lead_${UUID.randomUUID()}")
        }
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val mode = if (duckMusic) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH
        engine.speak(text, mode, params, "direct_${UUID.randomUUID()}")
    }

    private fun requestDuckingFocus() {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(speechAudioAttributes)
            .setWillPauseWhenDucked(false)
            .build()
        activeFocusRequest = request
        audioManager.requestAudioFocus(request)
    }

    private fun abandonAudioFocus() {
        activeFocusRequest?.let {
            audioManager.abandonAudioFocusRequest(it)
            activeFocusRequest = null
        }
    }

    private fun releaseActivePlayer() {
        runCatching { activeEnhancer?.release() }
        activeEnhancer = null
        runCatching {
            activePlayer?.stop()
            activePlayer?.release()
        }
        activePlayer = null
    }

    private fun vibratePhone(kind: AlertKind) {
        val vib = vibrator ?: return
        val pattern = when (kind) {
            AlertKind.PHASE_RUN -> longArrayOf(0, 200, 100, 200)
            AlertKind.PHASE_WALK -> longArrayOf(0, 450)
            AlertKind.HR_TOO_HIGH -> longArrayOf(0, 120, 80, 120, 80, 120)
            AlertKind.HR_TOO_LOW -> longArrayOf(0, 150, 100, 150)
            AlertKind.WORKOUT_DONE -> longArrayOf(0, 300, 120, 300, 120, 500)
        }
        vib.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    private fun sendWatchNotification(title: String, body: String) {
        val launchIntent = Intent(context, com.fitbitruncoach.MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            WATCH_ALERT_NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, WATCH_ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_coach)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .build()
        runCatching {
            notificationManager.notify(WATCH_ALERT_NOTIFICATION_ID, notification)
        }
    }

    fun release() {
        mainHandler.removeCallbacksAndMessages(null)
        releaseActivePlayer()
        pendingSpeeches.values.forEach { runCatching { it.file.delete() } }
        pendingSpeeches.clear()
        abandonAudioFocus()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
