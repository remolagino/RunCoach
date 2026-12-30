package com.fitbitruncoach.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.fitbitruncoach.MainActivity
import com.fitbitruncoach.R
import com.fitbitruncoach.model.CoachSettings
import com.fitbitruncoach.model.PhaseType
import com.fitbitruncoach.model.WorkoutPlan
import com.fitbitruncoach.model.WorkoutSegment
import com.fitbitruncoach.model.formatDistance
import com.fitbitruncoach.model.formatDuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class HrGuidance {
    NO_SIGNAL,
    IN_ZONE,
    TOO_HIGH,
    TOO_LOW
}

data class WorkoutSessionState(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val isCompleted: Boolean = false,
    val planId: String? = null,
    val planName: String = "",
    val segments: List<WorkoutSegment> = emptyList(),
    val currentSegmentIndex: Int = 0,
    val segmentRemainingSec: Int = 0,
    val segmentDistanceMeters: Float = 0f,
    val totalDistanceMeters: Float = 0f,
    val totalElapsedSec: Int = 0,
    val totalDurationSec: Int = 0,
    val currentBpm: Int? = null,
    val hrGuidance: HrGuidance = HrGuidance.NO_SIGNAL,
    val runSecondsTracked: Int = 0,
    val runSecondsInZone: Int = 0
) {
    val currentSegment: WorkoutSegment?
        get() = segments.getOrNull(currentSegmentIndex)

    val segmentRemainingMeters: Int
        get() {
            val target = currentSegment?.targetDistanceMeters ?: return 0
            return (target - segmentDistanceMeters.roundToInt()).coerceAtLeast(0)
        }

    val percentInZone: Int
        get() = if (runSecondsTracked > 0) (runSecondsInZone * 100) / runSecondsTracked else 100

    val readyForNextLevel: Boolean
        get() = isCompleted && percentInZone >= 80
}

class WorkoutForegroundService : Service() {

    companion object {
        private const val FOREGROUND_CHANNEL_ID = "coach_foreground_service"
        private const val FOREGROUND_NOTIFICATION_ID = 1001
        private const val HR_PHASE_GRACE_SEC = 15
        private const val HR_PRE_END_QUIET_SEC = 7
        private const val HR_BACK_IN_ZONE_STABLE_SEC = 4
    }

    inner class LocalBinder : Binder() {
        fun getService(): WorkoutForegroundService = this@WorkoutForegroundService
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var bleManager: BleHeartRateManager
        private set
    private lateinit var alertManager: CoachAlertManager
    private var wakeLock: PowerManager.WakeLock? = null
    private var locationManager: LocationManager? = null
    private var locationListener: LocationListener? = null
    private var lastLocation: Location? = null

    private var timerJob: Job? = null
    private var currentSettings: CoachSettings = CoachSettings()
    private var lastHrAlertEpochSec: Long = 0L

    // Per-session coaching state
    private var segmentElapsedSec: Int = 0
    private var halfwayAnnounced: Boolean = false
    private var threeMinLeftAnnounced: Boolean = false
    private var wasOutOfZoneAlerted: Boolean = false
    private var inZoneStableSec: Int = 0
    private var hrAlertVariantCounter: Int = 0

    private val _sessionState = MutableStateFlow(WorkoutSessionState())
    val sessionState: StateFlow<WorkoutSessionState> = _sessionState.asStateFlow()

    val availableFrenchVoices: StateFlow<List<TtsVoiceOption>>
        get() = alertManager.availableFrenchVoices

    val activeVoiceLabel: StateFlow<String>
        get() = alertManager.activeVoiceLabel

    override fun onCreate() {
        super.onCreate()
        bleManager = BleHeartRateManager(this)
        alertManager = CoachAlertManager(this)
        locationManager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        createForegroundChannel()

        serviceScope.launch {
            bleManager.liveBpm.collect { bpm ->
                val state = _sessionState.value
                val guidance = evaluateGuidance(bpm, state.currentSegment, currentSettings)
                _sessionState.value = state.copy(currentBpm = bpm, hrGuidance = guidance)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    fun updateSettings(settings: CoachSettings) {
        currentSettings = settings
        alertManager.updatePreferredVoice(settings.ttsVoiceName)
    }

    fun refreshVoices() {
        alertManager.refreshVoices(currentSettings.ttsVoiceName)
    }

    fun testVoice(settings: CoachSettings) {
        currentSettings = settings
        alertManager.testVoice(settings)
    }

    fun addSimulatedDistance(meters: Float) {
        val state = _sessionState.value
        if (!state.isRunning || state.isPaused || state.isCompleted) return
        val seg = state.currentSegment ?: return
        if (!seg.isDistanceBased) return
        applyDistanceDelta(meters)
    }

    fun startWorkout(plan: WorkoutPlan, settings: CoachSettings) {
        currentSettings = settings
        alertManager.updatePreferredVoice(settings.ttsVoiceName)
        val timeline = plan.buildTimeline(settings)
        if (timeline.isEmpty()) return

        lastHrAlertEpochSec = 0L
        segmentElapsedSec = 0
        halfwayAnnounced = false
        threeMinLeftAnnounced = false
        wasOutOfZoneAlerted = false
        inZoneStableSec = 0
        hrAlertVariantCounter = 0

        acquireWakeLock()

        val needsGps = timeline.any { it.isDistanceBased }
        val hasLocationPerm = hasLocationPermission()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var mask = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            if (needsGps && hasLocationPerm) {
                mask = mask or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            }
            mask
        } else {
            0
        }

        val initialNotif = buildForegroundNotification(plan.name, timeline.first())
        ServiceCompat.startForeground(this, FOREGROUND_NOTIFICATION_ID, initialNotif, fgsType)

        if (needsGps && hasLocationPerm) {
            startLocationTracking()
        } else {
            stopLocationTracking()
        }

        val estimatedTotal = timeline.sumOf { seg ->
            if (seg.isDistanceBased) ((seg.targetDistanceMeters ?: 0) * 0.45).toInt().coerceAtLeast(15)
            else seg.durationSec
        }

        val initialState = WorkoutSessionState(
            isRunning = true,
            isPaused = false,
            isCompleted = false,
            planId = plan.id,
            planName = plan.name,
            segments = timeline,
            currentSegmentIndex = 0,
            segmentRemainingSec = timeline.first().durationSec,
            segmentDistanceMeters = 0f,
            totalDistanceMeters = 0f,
            totalElapsedSec = 0,
            totalDurationSec = estimatedTotal,
            currentBpm = bleManager.liveBpm.value,
            hrGuidance = evaluateGuidance(bleManager.liveBpm.value, timeline.first(), settings)
        )
        _sessionState.value = initialState

        announceSegmentStart(
            segment = timeline.first(),
            hasRunSegments = timeline.any { it.type == PhaseType.RUN },
            withTopChime = false
        )
        startTicker()
    }

    fun togglePause() {
        val state = _sessionState.value
        if (!state.isRunning) return
        lastLocation = null
        val nowPaused = !state.isPaused
        if (nowPaused) {
            alertManager.cancelAudioSequence()
        }
        _sessionState.value = state.copy(isPaused = nowPaused)
    }

    fun stopWorkout() {
        timerJob?.cancel()
        timerJob = null
        alertManager.cancelAudioSequence()
        stopLocationTracking()
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        _sessionState.value = WorkoutSessionState(currentBpm = bleManager.liveBpm.value)
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    private fun startLocationTracking() {
        stopLocationTracking()
        val lm = locationManager ?: return
        val listener = LocationListener { location ->
            if (location.hasAccuracy() && location.accuracy > 35f) return@LocationListener
            val prev = lastLocation
            lastLocation = location
            if (prev == null) return@LocationListener
            val delta = prev.distanceTo(location)
            // Ignore GPS noise jitter (< 1m) and unrealistic teleport spikes (> 50m per update)
            if (delta in 1.0f..50.0f) {
                applyDistanceDelta(delta)
            }
        }
        locationListener = listener
        runCatching {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1f, listener)
            } else if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 1000L, 1f, listener)
            }
        }
    }

    private fun stopLocationTracking() {
        locationListener?.let { listener ->
            runCatching { locationManager?.removeUpdates(listener) }
        }
        locationListener = null
        lastLocation = null
    }

    private fun applyDistanceDelta(deltaMeters: Float) {
        val state = _sessionState.value
        if (!state.isRunning || state.isPaused || state.isCompleted) return
        val seg = state.currentSegment ?: return
        val nextTotalDist = state.totalDistanceMeters + deltaMeters
        if (!seg.isDistanceBased) {
            _sessionState.value = state.copy(totalDistanceMeters = nextTotalDist)
            return
        }

        val target = seg.targetDistanceMeters ?: return
        val nextSegDist = state.segmentDistanceMeters + deltaMeters
        if (nextSegDist >= target) {
            advanceToNextSegment(
                state = state.copy(
                    segmentDistanceMeters = nextSegDist,
                    totalDistanceMeters = nextTotalDist
                ),
                cameFromTimedCountdown = false
            )
        } else {
            val updated = state.copy(
                segmentDistanceMeters = nextSegDist,
                totalDistanceMeters = nextTotalDist
            )
            _sessionState.value = updated
            updateForegroundNotification(updated.planName, seg, updated.segmentRemainingSec, updated.segmentRemainingMeters, updated.currentBpm)
        }
    }

    private fun startTicker() {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            while (true) {
                delay(1000L)
                val state = _sessionState.value
                if (!state.isRunning || state.isCompleted) break
                if (state.isPaused) continue

                val segment = state.currentSegment ?: break
                val bpm = bleManager.liveBpm.value
                val guidance = evaluateGuidance(bpm, segment, currentSettings)

                segmentElapsedSec += 1
                var tracked = state.runSecondsTracked
                var inZone = state.runSecondsInZone
                if (segment.type == PhaseType.RUN && bpm != null) {
                    tracked += 1
                    if (guidance == HrGuidance.IN_ZONE) inZone += 1
                }

                val nextElapsed = state.totalElapsedSec + 1

                if (segment.isDistanceBased) {
                    val updated = state.copy(
                        totalElapsedSec = nextElapsed,
                        currentBpm = bpm,
                        hrGuidance = guidance,
                        runSecondsTracked = tracked,
                        runSecondsInZone = inZone
                    )
                    _sessionState.value = updated
                    updateForegroundNotification(updated.planName, segment, 0, updated.segmentRemainingMeters, bpm)

                    val milestoneSpoken = maybeTriggerMilestones(updated, segment, nextRemaining = -1)
                    if (!milestoneSpoken) {
                        maybeTriggerHrAlert(segment, bpm, guidance, segmentElapsedSec, remainingSec = -1)
                    }
                } else {
                    val nextRemaining = state.segmentRemainingSec - 1
                    if (nextRemaining > 0) {
                        val updated = state.copy(
                            segmentRemainingSec = nextRemaining,
                            totalElapsedSec = nextElapsed,
                            currentBpm = bpm,
                            hrGuidance = guidance,
                            runSecondsTracked = tracked,
                            runSecondsInZone = inZone
                        )
                        _sessionState.value = updated
                        updateForegroundNotification(state.planName, segment, nextRemaining, 0, bpm)

                        val countdownSpoken = maybeTriggerPreRunCountdown(updated, segment, nextRemaining)
                        val milestoneSpoken = if (!countdownSpoken) {
                            maybeTriggerMilestones(updated, segment, nextRemaining)
                        } else {
                            false
                        }
                        if (!countdownSpoken && !milestoneSpoken) {
                            maybeTriggerHrAlert(segment, bpm, guidance, segmentElapsedSec, remainingSec = nextRemaining)
                        }
                    } else {
                        val nextSeg = state.segments.getOrNull(state.currentSegmentIndex + 1)
                        val hadCountdown = nextSeg?.type == PhaseType.RUN && segment.durationSec >= 4
                        advanceToNextSegment(
                            state = state.copy(
                                totalElapsedSec = nextElapsed,
                                currentBpm = bpm,
                                runSecondsTracked = tracked,
                                runSecondsInZone = inZone
                            ),
                            cameFromTimedCountdown = hadCountdown
                        )
                    }
                }
            }
        }
    }

    private fun maybeTriggerPreRunCountdown(
        state: WorkoutSessionState,
        currentSeg: WorkoutSegment,
        nextRemaining: Int
    ): Boolean {
        val nextSeg = state.segments.getOrNull(state.currentSegmentIndex + 1) ?: return false
        if (nextSeg.type != PhaseType.RUN) return false

        return when {
            nextRemaining == 5 && currentSeg.durationSec >= 10 -> {
                val cue = when {
                    nextSeg.totalReps <= 1 -> "Prépare-toi, course dans cinq secondes."
                    nextSeg.repIndex == 1 -> "Prépare-toi, première course dans cinq secondes."
                    nextSeg.repIndex == nextSeg.totalReps -> "Dernière course dans cinq secondes."
                    nextSeg.repIndex % 2 == 0 -> "On reprend dans cinq secondes."
                    else -> "Prépare-toi, on repart dans cinq secondes."
                }
                alertManager.speakCountdownCue(currentSettings, cue, holdDucking = true)
                true
            }
            nextRemaining == 3 && currentSeg.durationSec >= 6 -> {
                alertManager.speakCountdownCue(currentSettings, "Trois", holdDucking = true)
                true
            }
            nextRemaining == 2 && currentSeg.durationSec >= 5 -> {
                alertManager.speakCountdownCue(currentSettings, "Deux", holdDucking = true)
                true
            }
            nextRemaining == 1 && currentSeg.durationSec >= 4 -> {
                alertManager.speakCountdownCue(currentSettings, "Un", holdDucking = true)
                true
            }
            else -> false
        }
    }

    private fun maybeTriggerMilestones(
        state: WorkoutSessionState,
        segment: WorkoutSegment,
        nextRemaining: Int
    ): Boolean {
        val safeFromStart = segmentElapsedSec >= 5
        val safeBeforeEnd = segment.isDistanceBased || nextRemaining > 8
        if (!safeFromStart || !safeBeforeEnd) return false

        // 1. 3 minutes before end of session
        if (!threeMinLeftAnnounced && state.totalDurationSec >= 360 && !segment.isDistanceBased) {
            val upcoming = state.segments.drop(state.currentSegmentIndex + 1)
            val allRemainingTimed = upcoming.none { it.isDistanceBased }
            if (allRemainingTimed) {
                val totalRemainingSec = nextRemaining + upcoming.sumOf { it.durationSec }
                if (totalRemainingSec in 177..180) {
                    threeMinLeftAnnounced = true
                    alertManager.dispatchAlert(
                        settings = currentSettings,
                        kind = AlertKind.MILESTONE,
                        spokenText = "Encore trois minutes avant la fin de la séance.",
                        watchTitle = "Encore 3 min",
                        watchBody = "Dernière ligne droite"
                    )
                    return true
                }
            }
        }

        // 2. Halfway through the session
        if (!halfwayAnnounced && state.totalDurationSec >= 300) {
            val halfwaySec = state.totalDurationSec / 2
            if (state.totalElapsedSec >= halfwaySec) {
                halfwayAnnounced = true
                alertManager.dispatchAlert(
                    settings = currentSettings,
                    kind = AlertKind.MILESTONE,
                    spokenText = "Tu es à la moitié de la séance, continue comme ça !",
                    watchTitle = "Mi-séance",
                    watchBody = "50% accompli · Continue !"
                )
                return true
            }
        }

        return false
    }

    private fun advanceToNextSegment(state: WorkoutSessionState, cameFromTimedCountdown: Boolean) {
        segmentElapsedSec = 0
        wasOutOfZoneAlerted = false
        inZoneStableSec = 0

        val nextIndex = state.currentSegmentIndex + 1
        if (nextIndex < state.segments.size) {
            val nextSeg = state.segments[nextIndex]
            val bpm = bleManager.liveBpm.value
            val updated = state.copy(
                currentSegmentIndex = nextIndex,
                segmentRemainingSec = nextSeg.durationSec,
                segmentDistanceMeters = 0f,
                currentBpm = bpm,
                hrGuidance = evaluateGuidance(bpm, nextSeg, currentSettings)
            )
            _sessionState.value = updated
            announceSegmentStart(
                segment = nextSeg,
                hasRunSegments = updated.segments.any { it.type == PhaseType.RUN },
                withTopChime = cameFromTimedCountdown && nextSeg.type == PhaseType.RUN
            )
            updateForegroundNotification(updated.planName, nextSeg, nextSeg.durationSec, nextSeg.targetDistanceMeters ?: 0, bpm)
        } else {
            val completedState = state.copy(
                isRunning = false,
                isCompleted = true,
                segmentRemainingSec = 0,
                currentBpm = bleManager.liveBpm.value
            )
            _sessionState.value = completedState
            alertManager.dispatchAlert(
                settings = currentSettings,
                kind = AlertKind.WORKOUT_DONE,
                spokenText = "Séance terminée ! Bravo, tu as passé ${completedState.percentInZone} pour cent du temps dans ta zone cible. N'oublie pas d'arrêter l'exercice sur ton Fitbit.",
                watchTitle = "Séance terminée · Stop Fitbit",
                watchBody = "${completedState.percentInZone}% en zone · Pense à arrêter l'exercice"
            )
            stopLocationTracking()
            releaseWakeLock()
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    private fun announceSegmentStart(
        segment: WorkoutSegment,
        hasRunSegments: Boolean,
        withTopChime: Boolean
    ) {
        val kind = if (segment.type == PhaseType.RUN) AlertKind.PHASE_RUN else AlertKind.PHASE_WALK

        val goalSpoken = if (segment.isDistanceBased) {
            spokenDistance(segment.targetDistanceMeters ?: 0)
        } else {
            spokenDuration(segment.durationSec)
        }

        val goalCompact = if (segment.isDistanceBased) {
            formatDistance(segment.targetDistanceMeters ?: 0)
        } else {
            formatDuration(segment.durationSec)
        }

        val spoken = when (segment.type) {
            PhaseType.WARMUP -> "Début de séance, marche pendant $goalSpoken."
            PhaseType.RUN -> buildRunAnnouncement(segment, goalSpoken)
            PhaseType.WALK -> buildWalkAnnouncement(segment, goalSpoken)
            PhaseType.EXTENDED_WALK, PhaseType.COOLDOWN -> {
                if (hasRunSegments) {
                    "Fin de l'alternance. Marche calme pendant $goalSpoken pour terminer la séance."
                } else {
                    "Fin de séance, marche calme pendant $goalSpoken."
                }
            }
        }
        alertManager.dispatchAlert(
            settings = currentSettings,
            kind = kind,
            spokenText = spoken,
            watchTitle = segment.label,
            watchBody = "$goalCompact · Cible ${segment.targetBpmRange.first}-${segment.targetBpmRange.last} bpm",
            withTopChime = withTopChime
        )
    }

    private fun buildRunAnnouncement(segment: WorkoutSegment, goalSpoken: String): String {
        val rep = segment.repIndex
        val total = segment.totalReps
        val zonePrompt = "Zone cible ${segment.targetBpmRange.first} à ${segment.targetBpmRange.last} battements."

        // Continuous run (single block)
        if (total <= 1) {
            return "C'est parti pour $goalSpoken de course. $zonePrompt"
        }

        // First iteration: announce duration/distance AND target HR zone (once per session)
        if (rep <= 1) {
            return "Course une, pour $goalSpoken. $zonePrompt"
        }

        // Mention duration/distance 1 time out of 3 (reps 1, 4, 7, 10...)
        val mentionGoal = (rep % 3 == 1)
        val remainingReps = (total - rep + 1).coerceAtLeast(1)
        val pastHalfway = total >= 4 && rep > (total / 2)

        // Last iteration
        if (rep >= total) {
            return if (mentionGoal) {
                "Dernière course, $goalSpoken. On donne tout !"
            } else {
                "Dernière course, lâche rien !"
            }
        }

        // Second half: highlight remaining iterations
        if (pastHalfway) {
            val remWord = spokenSmallCount(remainingReps)
            val goalSuffix = if (mentionGoal) " $goalSpoken." else ""
            return when (rep % 3) {
                0 -> "Course $rep, plus que $remWord courses.$goalSuffix"
                1 -> "Plus que $remWord courses, garde le rythme.$goalSuffix"
                else -> "Allez, encore $remWord courses.$goalSuffix"
            }
        }

        // First half: vary phrasing with iteration number
        return when (rep % 3) {
            0 -> "Course $rep, garde une foulée souple."
            1 -> "Course $rep, $goalSpoken, c'est parti !"
            else -> "Allez, course $rep."
        }
    }

    private fun buildWalkAnnouncement(segment: WorkoutSegment, goalSpoken: String): String {
        val rep = segment.repIndex
        if (rep <= 1) {
            return "Marche active, $goalSpoken. Récupère tranquillement."
        }
        return when (rep % 3) {
            1 -> "Marche active, $goalSpoken."
            2 -> "Récupération, marche."
            else -> "Marche active, souffle bien."
        }
    }

    private fun spokenSmallCount(count: Int): String = when (count) {
        1 -> "une"
        2 -> "deux"
        3 -> "trois"
        4 -> "quatre"
        5 -> "cinq"
        6 -> "six"
        7 -> "sept"
        8 -> "huit"
        9 -> "neuf"
        10 -> "dix"
        else -> count.toString()
    }

    private fun spokenFeminineUnit(value: Int, singular: String, plural: String): String = when (value) {
        1 -> "une $singular"
        21 -> "vingt-et-une $plural"
        31 -> "trente-et-une $plural"
        41 -> "quarante-et-une $plural"
        51 -> "cinquante-et-une $plural"
        else -> "$value $plural"
    }

    private fun spokenMasculineUnit(value: Int, singular: String, plural: String): String = when (value) {
        1 -> "un $singular"
        else -> "$value $plural"
    }

    private fun spokenDuration(seconds: Int): String {
        val safeSec = seconds.coerceAtLeast(0)
        val minutes = safeSec / 60
        val rem = safeSec % 60
        val minPart = if (minutes > 0) spokenFeminineUnit(minutes, "minute", "minutes") else ""
        val secPart = if (rem > 0) spokenFeminineUnit(rem, "seconde", "secondes") else ""
        return when {
            minutes > 0 && rem == 0 -> minPart
            minutes > 0 && rem == 30 -> "$minPart trente"
            minutes > 0 && rem == 1 -> "$minPart et une seconde"
            minutes > 0 -> "$minPart $secPart"
            rem > 0 -> secPart
            else -> "zéro seconde"
        }
    }

    private fun spokenDistance(meters: Int): String {
        val safeM = meters.coerceAtLeast(0)
        val km = safeM / 1000
        val rem = safeM % 1000
        val kmPart = if (km > 0) spokenMasculineUnit(km, "kilomètre", "kilomètres") else ""
        val mPart = if (rem > 0) spokenMasculineUnit(rem, "mètre", "mètres") else ""
        return when {
            km > 0 && rem == 0 -> kmPart
            km > 0 && rem == 500 -> "$kmPart cinq cents"
            km > 0 && rem == 1 -> "$kmPart et un mètre"
            km > 0 -> "$kmPart $mPart"
            rem > 0 -> mPart
            else -> "zéro mètre"
        }
    }

    private fun maybeTriggerHrAlert(
        segment: WorkoutSegment,
        bpm: Int?,
        guidance: HrGuidance,
        elapsedInSegment: Int,
        remainingSec: Int
    ) {
        if (bpm == null || segment.type != PhaseType.RUN) return

        // Grace period at start of a run segment so HR has time to settle and voice doesn't collide
        if (elapsedInSegment < HR_PHASE_GRACE_SEC) {
            inZoneStableSec = 0
            return
        }

        // Quiet window right before a timed transition/countdown
        if (!segment.isDistanceBased && remainingSec in 1..HR_PRE_END_QUIET_SEC) {
            return
        }

        val nowSec = System.currentTimeMillis() / 1000L

        if (guidance == HrGuidance.IN_ZONE) {
            if (wasOutOfZoneAlerted) {
                inZoneStableSec += 1
                if (inZoneStableSec >= HR_BACK_IN_ZONE_STABLE_SEC) {
                    wasOutOfZoneAlerted = false
                    inZoneStableSec = 0
                    lastHrAlertEpochSec = nowSec
                    val spoken = if (hrAlertVariantCounter++ % 2 == 0) {
                        "Parfait, tu es de retour dans ta zone cible à $bpm battements."
                    } else {
                        "Bien joué, ton cœur est revenu dans la zone à $bpm battements."
                    }
                    alertManager.dispatchAlert(
                        settings = currentSettings,
                        kind = AlertKind.HR_BACK_IN_ZONE,
                        spokenText = spoken,
                        watchTitle = "En zone · $bpm bpm",
                        watchBody = "Retour dans la zone cible"
                    )
                }
            }
            return
        }

        if (guidance != HrGuidance.TOO_HIGH && guidance != HrGuidance.TOO_LOW) return
        inZoneStableSec = 0

        if (nowSec - lastHrAlertEpochSec < currentSettings.hrAlertCooldownSec) return
        lastHrAlertEpochSec = nowSec
        wasOutOfZoneAlerted = true

        val variant = hrAlertVariantCounter++ % 2
        when (guidance) {
            HrGuidance.TOO_HIGH -> alertManager.dispatchAlert(
                settings = currentSettings,
                kind = AlertKind.HR_TOO_HIGH,
                spokenText = if (variant == 0) {
                    "Ralentis un peu, ton cœur est à $bpm battements."
                } else {
                    "Lève un peu le pied, tu es à $bpm battements."
                },
                watchTitle = "Ralentis · $bpm bpm",
                watchBody = "Cible max : ${segment.targetBpmRange.last} bpm"
            )
            HrGuidance.TOO_LOW -> alertManager.dispatchAlert(
                settings = currentSettings,
                kind = AlertKind.HR_TOO_LOW,
                spokenText = if (variant == 0) {
                    "Tu peux accélérer légèrement, tu es à $bpm battements."
                } else {
                    "Augmente un peu l'allure, tu es à $bpm battements."
                },
                watchTitle = "Accélère · $bpm bpm",
                watchBody = "Cible min : ${segment.targetBpmRange.first} bpm"
            )
            else -> Unit
        }
    }

    private fun evaluateGuidance(bpm: Int?, segment: WorkoutSegment?, settings: CoachSettings): HrGuidance {
        if (bpm == null || segment == null) return HrGuidance.NO_SIGNAL
        val h = settings.hrHysteresisBpm
        return when {
            bpm > segment.targetBpmRange.last + h -> HrGuidance.TOO_HIGH
            bpm < segment.targetBpmRange.first - h -> HrGuidance.TOO_LOW
            else -> HrGuidance.IN_ZONE
        }
    }

    private fun createForegroundChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            FOREGROUND_CHANNEL_ID,
            "Séance en cours",
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)
    }

    private fun buildForegroundNotification(
        planName: String,
        segment: WorkoutSegment,
        remainingSec: Int = segment.durationSec,
        remainingMeters: Int = segment.targetDistanceMeters ?: 0,
        bpm: Int? = null
    ): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openIntent = PendingIntent.getActivity(
            this,
            FOREGROUND_NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val progressText = if (segment.isDistanceBased) {
            "Reste ${formatDistance(remainingMeters)}"
        } else {
            "Reste ${formatDuration(remainingSec)}"
        }
        val bpmText = bpm?.let { " · $it bpm" } ?: ""
        return NotificationCompat.Builder(this, FOREGROUND_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_coach)
            .setContentTitle("$planName · ${segment.label}")
            .setContentText("$progressText$bpmText")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    private fun updateForegroundNotification(
        planName: String,
        segment: WorkoutSegment,
        remainingSec: Int,
        remainingMeters: Int,
        bpm: Int?
    ) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(
            FOREGROUND_NOTIFICATION_ID,
            buildForegroundNotification(planName, segment, remainingSec, remainingMeters, bpm)
        )
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (wakeLock == null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FitbitRunCoach::WorkoutWakeLock")
        }
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire(3 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
    }

    override fun onDestroy() {
        timerJob?.cancel()
        stopLocationTracking()
        releaseWakeLock()
        bleManager.disconnect()
        alertManager.release()
        serviceScope.cancel()
        super.onDestroy()
    }
}
