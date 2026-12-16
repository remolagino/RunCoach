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

    private val _sessionState = MutableStateFlow(WorkoutSessionState())
    val sessionState: StateFlow<WorkoutSessionState> = _sessionState.asStateFlow()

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
        val timeline = plan.buildTimeline(settings)
        if (timeline.isEmpty()) return

        lastHrAlertEpochSec = 0L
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

        _sessionState.value = WorkoutSessionState(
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

        announceSegmentStart(timeline.first())
        startTicker()
    }

    fun togglePause() {
        val state = _sessionState.value
        if (!state.isRunning) return
        lastLocation = null
        _sessionState.value = state.copy(isPaused = !state.isPaused)
    }

    fun stopWorkout() {
        timerJob?.cancel()
        timerJob = null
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
                state.copy(
                    segmentDistanceMeters = nextSegDist,
                    totalDistanceMeters = nextTotalDist
                )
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

                var tracked = state.runSecondsTracked
                var inZone = state.runSecondsInZone
                if (segment.type == PhaseType.RUN && bpm != null) {
                    tracked += 1
                    if (guidance == HrGuidance.IN_ZONE) inZone += 1
                }

                maybeTriggerHrAlert(segment, bpm, guidance)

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
                } else {
                    val nextRemaining = state.segmentRemainingSec - 1
                    if (nextRemaining > 0) {
                        _sessionState.value = state.copy(
                            segmentRemainingSec = nextRemaining,
                            totalElapsedSec = nextElapsed,
                            currentBpm = bpm,
                            hrGuidance = guidance,
                            runSecondsTracked = tracked,
                            runSecondsInZone = inZone
                        )
                        updateForegroundNotification(state.planName, segment, nextRemaining, 0, bpm)
                    } else {
                        advanceToNextSegment(
                            state.copy(
                                totalElapsedSec = nextElapsed,
                                currentBpm = bpm,
                                runSecondsTracked = tracked,
                                runSecondsInZone = inZone
                            )
                        )
                    }
                }
            }
        }
    }

    private fun advanceToNextSegment(state: WorkoutSessionState) {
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
            announceSegmentStart(nextSeg)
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

    private fun announceSegmentStart(segment: WorkoutSegment) {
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
            PhaseType.RUN -> "C'est parti, cours $goalSpoken. Zone cible ${segment.targetBpmRange.first} à ${segment.targetBpmRange.last} battements."
            PhaseType.WALK -> "Marche active, $goalSpoken."
            PhaseType.EXTENDED_WALK -> "Fin de l'alternance. Continue en marche calme pendant $goalSpoken."
            PhaseType.COOLDOWN -> "Fin de séance, marche calme pendant $goalSpoken."
        }
        alertManager.dispatchAlert(
            settings = currentSettings,
            kind = kind,
            spokenText = spoken,
            watchTitle = segment.label,
            watchBody = "$goalCompact · Cible ${segment.targetBpmRange.first}-${segment.targetBpmRange.last} bpm"
        )
    }

    private fun spokenDuration(seconds: Int): String = when {
        seconds >= 60 && seconds % 60 == 0 -> "${seconds / 60} minutes"
        seconds >= 60 -> "${seconds / 60} minutes ${seconds % 60} secondes"
        else -> "$seconds secondes"
    }

    private fun spokenDistance(meters: Int): String = when {
        meters >= 1000 && meters % 1000 == 0 -> "${meters / 1000} kilomètres"
        meters >= 1000 -> "${meters / 1000} kilomètres ${meters % 1000} mètres"
        else -> "$meters mètres"
    }

    private fun maybeTriggerHrAlert(segment: WorkoutSegment, bpm: Int?, guidance: HrGuidance) {
        if (bpm == null || segment.type != PhaseType.RUN) return
        if (guidance != HrGuidance.TOO_HIGH && guidance != HrGuidance.TOO_LOW) return

        val nowSec = System.currentTimeMillis() / 1000L
        if (nowSec - lastHrAlertEpochSec < currentSettings.hrAlertCooldownSec) return
        lastHrAlertEpochSec = nowSec

        when (guidance) {
            HrGuidance.TOO_HIGH -> alertManager.dispatchAlert(
                settings = currentSettings,
                kind = AlertKind.HR_TOO_HIGH,
                spokenText = "Ralentis un peu, ton cœur est à $bpm battements.",
                watchTitle = "Ralentis · $bpm bpm",
                watchBody = "Cible max : ${segment.targetBpmRange.last} bpm"
            )
            HrGuidance.TOO_LOW -> alertManager.dispatchAlert(
                settings = currentSettings,
                kind = AlertKind.HR_TOO_LOW,
                spokenText = "Tu peux accélérer légèrement, tu es à $bpm battements.",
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
