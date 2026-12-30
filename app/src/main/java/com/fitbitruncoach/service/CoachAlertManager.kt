package com.fitbitruncoach.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.core.app.NotificationCompat
import com.fitbitruncoach.R
import com.fitbitruncoach.model.CoachSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.sin

enum class AlertKind {
    PHASE_RUN,
    PHASE_WALK,
    HR_TOO_HIGH,
    HR_TOO_LOW,
    HR_BACK_IN_ZONE,
    MILESTONE,
    WORKOUT_DONE
}

data class TtsVoiceOption(
    val name: String,
    val displayLabel: String,
    val qualityLabel: String,
    val isNetwork: Boolean,
    val qualityScore: Int
)

private data class PendingSpeech(
    val file: File,
    val duckMusic: Boolean,
    val boostDb: Int,
    val fallbackText: String,
    val speechRate: Float,
    val holdDucking: Boolean,
    val earliestStartUptimeMs: Long
)

/**
 * Handles:
 * 1. High-quality French TTS with automatic best fr-FR voice selection (plus user override),
 *    pre-ducking delay, seamless ducking hold across 3-2-1 countdowns, crisp sports TOP chime,
 *    and software loudness boost (LoudnessEnhancer).
 * 2. Phone vibrations with distinct patterns.
 * 3. High-priority local notifications relayed to Fitbit Charge 6.
 */
class CoachAlertManager(private val context: Context) {

    companion object {
        const val WATCH_ALERT_CHANNEL_ID = "coach_watch_alerts"
        private const val WATCH_ALERT_NOTIFICATION_ID = 2001
        private const val DUCK_LEAD_DELAY_MS = 220L
        private const val DUCK_TAIL_DELAY_MS = 160L
        private const val HOLD_FOCUS_SAFETY_TIMEOUT_MS = 7000L
        private const val TOP_CHIME_DURATION_MS = 150
        private const val TOP_CHIME_SAMPLE_RATE = 22050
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
    private var preferredVoiceName: String? = null
    private var installedFrenchVoices: List<Voice> = emptyList()
    private var activeVoice: Voice? = null

    private val _availableFrenchVoices = MutableStateFlow<List<TtsVoiceOption>>(emptyList())
    val availableFrenchVoices: StateFlow<List<TtsVoiceOption>> = _availableFrenchVoices.asStateFlow()

    private val _activeVoiceLabel = MutableStateFlow("Chargement de la voix...")
    val activeVoiceLabel: StateFlow<String> = _activeVoiceLabel.asStateFlow()

    private var activeFocusRequest: AudioFocusRequest? = null
    private var focusHeldForSequence = false
    private val focusSafetyRunnable = Runnable {
        focusHeldForSequence = false
        abandonAudioFocus()
    }
    private val abandonFocusRunnable = Runnable {
        if (!focusHeldForSequence) {
            abandonAudioFocus()
        }
    }

    private var activePlayer: MediaPlayer? = null
    private var activeEnhancer: LoudnessEnhancer? = null
    private var activeChimeTrack: AudioTrack? = null
    private val pendingSpeeches = ConcurrentHashMap<String, PendingSpeech>()
    private val pendingDirectHold = ConcurrentHashMap<String, Boolean>()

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
                            val hold = utteranceId?.let { pendingDirectHold.remove(it) } ?: false
                            if (!hold) {
                                mainHandler.post {
                                    focusHeldForSequence = false
                                    scheduleAbandonFocus()
                                }
                            }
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
                refreshVoices(preferredVoiceName)
            } else {
                _activeVoiceLabel.value = "Moteur TTS indisponible"
            }
        }
    }

    fun refreshVoices(voiceName: String? = preferredVoiceName) {
        preferredVoiceName = voiceName
        val engine = tts
        if (!ttsReady || engine == null) return

        val voices = runCatching { engine.voices.orEmpty() }.getOrDefault(emptySet())
        val french = voices
            .filter { voice ->
                val locale = voice.locale
                val isFrench = locale != null && locale.language.equals("fr", ignoreCase = true)
                val notInstalled = voice.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
                isFrench && !notInstalled
            }
            .sortedWith(
                compareByDescending<Voice> { it.locale?.country.equals("FR", ignoreCase = true) }
                    .thenByDescending { it.quality }
                    .thenBy { it.isNetworkConnectionRequired }
                    .thenBy { it.name }
            )

        installedFrenchVoices = french

        val options = french.mapIndexed { index, voice ->
            val region = voice.locale?.country?.uppercase(Locale.ROOT).orEmpty()
            val regionTag = if (region.isNotEmpty() && region != "FR") " ($region)" else ""
            val shortCode = extractVoiceShortCode(voice.name)
            val codeSuffix = if (shortCode != null) " $shortCode" else ""
            val qualityLabel = voiceQualityLabel(voice.quality)
            val modeLabel = if (voice.isNetworkConnectionRequired) "En ligne" else "Hors-ligne"
            TtsVoiceOption(
                name = voice.name,
                displayLabel = "Voix ${index + 1}$codeSuffix$regionTag · $qualityLabel · $modeLabel",
                qualityLabel = qualityLabel,
                isNetwork = voice.isNetworkConnectionRequired,
                qualityScore = voice.quality
            )
        }
        _availableFrenchVoices.value = options

        applyVoiceInternal(engine, preferredVoiceName)
    }

    fun updatePreferredVoice(voiceName: String?) {
        preferredVoiceName = voiceName
        val engine = tts
        if (!ttsReady || engine == null) return
        if (installedFrenchVoices.isEmpty()) {
            refreshVoices(voiceName)
        } else {
            applyVoiceInternal(engine, voiceName)
        }
    }

    private fun applyVoiceInternal(engine: TextToSpeech, voiceName: String?) {
        val chosen = if (!voiceName.isNullOrBlank()) {
            installedFrenchVoices.firstOrNull { it.name == voiceName }
                ?: installedFrenchVoices.firstOrNull()
        } else {
            installedFrenchVoices.firstOrNull()
        }

        if (chosen != null) {
            val applied = runCatching { engine.voice = chosen; true }.getOrDefault(false)
            if (applied) {
                activeVoice = chosen
                val option = _availableFrenchVoices.value.firstOrNull { it.name == chosen.name }
                _activeVoiceLabel.value = option?.displayLabel ?: "${voiceQualityLabel(chosen.quality)} (${chosen.name})"
                return
            }
        }

        activeVoice = null
        runCatching { engine.language = Locale.FRANCE }
        _activeVoiceLabel.value = "Voix système française par défaut"
    }

    private fun extractVoiceShortCode(voiceName: String): String? {
        val parts = voiceName.split('-', '_').filter { it.isNotBlank() }
        // Google TTS pattern: fr-fr-x-frd-local -> FRD
        val xIndex = parts.indexOfFirst { it.equals("x", ignoreCase = true) }
        if (xIndex >= 0 && xIndex + 1 < parts.size) {
            return parts[xIndex + 1].uppercase(Locale.ROOT)
        }
        return null
    }

    private fun voiceQualityLabel(quality: Int): String = when {
        quality >= Voice.QUALITY_VERY_HIGH -> "Très haute qualité"
        quality >= Voice.QUALITY_HIGH -> "Haute qualité"
        quality >= Voice.QUALITY_NORMAL -> "Qualité standard"
        else -> "Qualité basique"
    }

    private fun handleUtteranceError(utteranceId: String?) {
        val pending = utteranceId?.let { pendingSpeeches.remove(it) }
        if (pending != null) {
            runCatching { pending.file.delete() }
            mainHandler.post {
                speakDirectFallback(
                    text = pending.fallbackText,
                    duckMusic = pending.duckMusic,
                    speechRate = pending.speechRate,
                    holdDucking = pending.holdDucking
                )
            }
        } else {
            val hold = utteranceId?.let { pendingDirectHold.remove(it) } ?: false
            if (!hold) {
                mainHandler.post {
                    focusHeldForSequence = false
                    abandonAudioFocus()
                }
            }
        }
    }

    fun dispatchAlert(
        settings: CoachSettings,
        kind: AlertKind,
        spokenText: String,
        watchTitle: String,
        watchBody: String,
        withTopChime: Boolean = false
    ) {
        if (settings.phoneVibrationEnabled) {
            vibratePhone(kind)
        }
        if (settings.watchNotificationEnabled) {
            sendWatchNotification(watchTitle, watchBody)
        }
        if (settings.audioEnabled) {
            val extraDelayMs = if (withTopChime) {
                playTopChime(settings)
                TOP_CHIME_DURATION_MS + 35L
            } else {
                0L
            }
            speakWithDuckingAndBoost(
                text = spokenText,
                settings = settings,
                holdDucking = false,
                minDelayMs = extraDelayMs
            )
        } else {
            cancelAudioSequence()
        }
    }

    /**
     * Speaks a short pre-transition / countdown cue (e.g., "On reprend dans cinq secondes", "Trois", "Deux", "Un")
     * while holding music ducking seamlessly until the upcoming phase starts.
     */
    fun speakCountdownCue(settings: CoachSettings, spokenText: String, holdDucking: Boolean = true) {
        if (!settings.audioEnabled) return
        speakWithDuckingAndBoost(
            text = spokenText,
            settings = settings,
            holdDucking = holdDucking,
            minDelayMs = 0L
        )
    }

    fun cancelAudioSequence() {
        mainHandler.removeCallbacks(focusSafetyRunnable)
        mainHandler.removeCallbacks(abandonFocusRunnable)
        focusHeldForSequence = false
        releaseActivePlayer()
        releaseActiveChime()
        pendingSpeeches.values.forEach { runCatching { it.file.delete() } }
        pendingSpeeches.clear()
        pendingDirectHold.clear()
        runCatching { tts?.stop() }
        abandonAudioFocus()
    }

    fun testVoice(settings: CoachSettings) {
        updatePreferredVoice(settings.ttsVoiceName)
        speakWithDuckingAndBoost(
            text = "Test de la voix du coach. On reprend dans cinq secondes. Course une, une minute trente, reste dans ta zone cible.",
            settings = settings,
            holdDucking = false,
            minDelayMs = 0L
        )
    }

    private fun playTopChime(settings: CoachSettings) {
        if (settings.audioDuckingEnabled && activeFocusRequest == null) {
            requestDuckingFocus()
        }
        releaseActiveChime()
        runCatching {
            val totalSamples = (TOP_CHIME_SAMPLE_RATE * TOP_CHIME_DURATION_MS) / 1000
            val fadeSamples = (TOP_CHIME_SAMPLE_RATE * 12) / 1000
            val pcm = ShortArray(totalSamples)
            // Crisp ascending two-tone sports "TOP" cue (880 Hz -> 1318.5 Hz)
            val splitSample = totalSamples / 3
            for (i in 0 until totalSamples) {
                val freq = if (i < splitSample) 880.0 else 1318.5
                val phase = 2.0 * PI * freq * i / TOP_CHIME_SAMPLE_RATE
                val env = when {
                    i < fadeSamples -> i.toDouble() / fadeSamples
                    i > totalSamples - fadeSamples -> (totalSamples - i).toDouble() / fadeSamples
                    else -> 1.0
                }
                pcm[i] = (sin(phase) * env * 0.65 * Short.MAX_VALUE).toInt().toShort()
            }
            val bufferBytes = pcm.size * 2
            val track = AudioTrack.Builder()
                .setAudioAttributes(speechAudioAttributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(TOP_CHIME_SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(pcm, 0, pcm.size)
            activeChimeTrack = track
            track.play()
            mainHandler.postDelayed({
                if (activeChimeTrack === track) {
                    releaseActiveChime()
                }
            }, TOP_CHIME_DURATION_MS + 80L)
        }
    }

    private fun releaseActiveChime() {
        runCatching {
            activeChimeTrack?.stop()
            activeChimeTrack?.release()
        }
        activeChimeTrack = null
    }

    private fun speakWithDuckingAndBoost(
        text: String,
        settings: CoachSettings,
        holdDucking: Boolean,
        minDelayMs: Long
    ) {
        val engine = tts
        if (!ttsReady || engine == null) return

        if (settings.ttsVoiceName != preferredVoiceName) {
            updatePreferredVoice(settings.ttsVoiceName)
        }

        val rate = settings.ttsSpeechRate.coerceIn(0.90f, 1.30f)
        val boostDb = settings.ttsBoostDb.coerceIn(0, 12)
        engine.setSpeechRate(rate)
        engine.setPitch(1.0f)

        mainHandler.removeCallbacks(abandonFocusRunnable)
        if (holdDucking) {
            focusHeldForSequence = true
            resetFocusSafetyTimeout()
        } else {
            mainHandler.removeCallbacks(focusSafetyRunnable)
        }

        val alreadyDucked = activeFocusRequest != null
        val duckDelayMs = if (settings.audioDuckingEnabled && !alreadyDucked) DUCK_LEAD_DELAY_MS else 0L
        if (settings.audioDuckingEnabled && !alreadyDucked) {
            requestDuckingFocus()
        }
        val earliestStart = SystemClock.uptimeMillis() + maxOf(duckDelayMs, minDelayMs)

        // If the user explicitly picked a network voice and doesn't need loudness boost,
        // direct tts.speak avoids some OEM engines downgrading synthesizeToFile to a local fallback.
        val useDirectForNetworkVoice = activeVoice?.isNetworkConnectionRequired == true && boostDb == 0
        if (useDirectForNetworkVoice) {
            val delayNow = (earliestStart - SystemClock.uptimeMillis()).coerceAtLeast(0L)
            mainHandler.postDelayed({
                speakDirectFallback(text, settings.audioDuckingEnabled, rate, holdDucking)
            }, delayNow)
            return
        }

        val utteranceId = "coach_${UUID.randomUUID()}"
        val outFile = File(context.cacheDir, "$utteranceId.wav")
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }

        pendingSpeeches[utteranceId] = PendingSpeech(
            file = outFile,
            duckMusic = settings.audioDuckingEnabled,
            boostDb = boostDb,
            fallbackText = text,
            speechRate = rate,
            holdDucking = holdDucking,
            earliestStartUptimeMs = earliestStart
        )

        val result = runCatching {
            engine.synthesizeToFile(text, params, outFile, utteranceId)
        }.getOrElse { TextToSpeech.ERROR }

        if (result != TextToSpeech.SUCCESS) {
            pendingSpeeches.remove(utteranceId)
            runCatching { outFile.delete() }
            speakDirectFallback(text, settings.audioDuckingEnabled, rate, holdDucking)
        }
    }

    private fun playSynthesizedFile(speech: PendingSpeech) {
        if (!speech.file.exists() || speech.file.length() == 0L) {
            runCatching { speech.file.delete() }
            speakDirectFallback(speech.fallbackText, speech.duckMusic, speech.speechRate, speech.holdDucking)
            return
        }

        releaseActivePlayer()

        if (speech.duckMusic && activeFocusRequest == null) {
            requestDuckingFocus()
        }

        val remainingDelay = (speech.earliestStartUptimeMs - SystemClock.uptimeMillis()).coerceAtLeast(0L)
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
                    if (speech.holdDucking) {
                        resetFocusSafetyTimeout()
                    } else {
                        focusHeldForSequence = false
                        scheduleAbandonFocus()
                    }
                }
                player.setOnErrorListener { _, _, _ ->
                    releaseActivePlayer()
                    runCatching { speech.file.delete() }
                    if (!speech.holdDucking) {
                        focusHeldForSequence = false
                        abandonAudioFocus()
                    }
                    true
                }
                player.start()
            }.onFailure {
                releaseActivePlayer()
                runCatching { speech.file.delete() }
                speakDirectFallback(speech.fallbackText, speech.duckMusic, speech.speechRate, speech.holdDucking)
            }
        }, remainingDelay)
    }

    private fun speakDirectFallback(
        text: String,
        duckMusic: Boolean,
        speechRate: Float,
        holdDucking: Boolean
    ) {
        val engine = tts
        if (!ttsReady || engine == null) return
        engine.setSpeechRate(speechRate)
        val alreadyDucked = activeFocusRequest != null
        if (duckMusic && !alreadyDucked) {
            requestDuckingFocus()
            engine.playSilentUtterance(DUCK_LEAD_DELAY_MS, TextToSpeech.QUEUE_FLUSH, "lead_${UUID.randomUUID()}")
        }
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val utteranceId = "direct_${UUID.randomUUID()}"
        pendingDirectHold[utteranceId] = holdDucking
        val mode = if (duckMusic && !alreadyDucked) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH
        engine.speak(text, mode, params, utteranceId)
    }

    private fun requestDuckingFocus() {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(speechAudioAttributes)
            .setWillPauseWhenDucked(false)
            .build()
        activeFocusRequest = request
        audioManager.requestAudioFocus(request)
    }

    private fun scheduleAbandonFocus() {
        mainHandler.removeCallbacks(abandonFocusRunnable)
        mainHandler.postDelayed(abandonFocusRunnable, DUCK_TAIL_DELAY_MS)
    }

    private fun resetFocusSafetyTimeout() {
        mainHandler.removeCallbacks(focusSafetyRunnable)
        mainHandler.postDelayed(focusSafetyRunnable, HOLD_FOCUS_SAFETY_TIMEOUT_MS)
    }

    private fun abandonAudioFocus() {
        mainHandler.removeCallbacks(abandonFocusRunnable)
        mainHandler.removeCallbacks(focusSafetyRunnable)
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
            AlertKind.HR_BACK_IN_ZONE -> longArrayOf(0, 90, 70, 130)
            AlertKind.MILESTONE -> longArrayOf(0, 140)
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
        focusHeldForSequence = false
        releaseActivePlayer()
        releaseActiveChime()
        pendingSpeeches.values.forEach { runCatching { it.file.delete() } }
        pendingSpeeches.clear()
        pendingDirectHold.clear()
        abandonAudioFocus()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
