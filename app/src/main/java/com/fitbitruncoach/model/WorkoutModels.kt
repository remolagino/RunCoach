package com.fitbitruncoach.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class PhaseType(val label: String) {
    WARMUP("Échauffement"),
    RUN("Course"),
    WALK("Marche"),
    EXTENDED_WALK("Marche de fin"),
    COOLDOWN("Retour au calme")
}

@Serializable
data class WorkoutPlan(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val level: Int,
    val warmupSec: Int = 300,
    val runSec: Int = 30,
    val runByDistance: Boolean = false,
    val runDistanceMeters: Int = 200,
    val walkSec: Int = 60,
    val repetitions: Int = 10,
    val cooldownSec: Int = 300,
    val minTotalDurationSec: Int = 1800,
    val runTargetZone: HeartRateZone = HeartRateZone.ZONE_2,
    val customRunBpmMin: Int? = null,
    val customRunBpmMax: Int? = null,
    val completedCount: Int = 0
) {
    /** Estimated run segment seconds for total-duration planning when distance mode is active (~7:30/km easy pace). */
    val estimatedRunSecPerRep: Int
        get() = if (runByDistance) ((runDistanceMeters * 0.45).toInt()).coerceAtLeast(15) else runSec

    val coreDurationSec: Int
        get() = warmupSec + repetitions * (estimatedRunSecPerRep + walkSec) + cooldownSec

    val extraWalkSec: Int
        get() = (minTotalDurationSec - coreDurationSec).coerceAtLeast(0)

    val totalFinishWalkSec: Int
        get() = extraWalkSec + cooldownSec

    val totalDurationSec: Int
        get() = coreDurationSec + extraWalkSec

    val totalRunSec: Int
        get() = repetitions * estimatedRunSecPerRep

    val totalRunDistanceMeters: Int
        get() = if (runByDistance) repetitions * runDistanceMeters else 0

    fun targetBpmRangeForRun(settings: CoachSettings): IntRange {
        if (customRunBpmMin != null && customRunBpmMax != null && customRunBpmMin < customRunBpmMax) {
            return customRunBpmMin..customRunBpmMax
        }
        return settings.bpmRangeFor(runTargetZone)
    }

    fun buildTimeline(settings: CoachSettings): List<WorkoutSegment> {
        val segments = mutableListOf<WorkoutSegment>()
        val walkRange = settings.bpmRangeFor(HeartRateZone.ZONE_1)
        val runRange = targetBpmRangeForRun(settings)

        if (warmupSec > 0) {
            segments += WorkoutSegment(
                type = PhaseType.WARMUP,
                label = "Début · Marche",
                durationSec = warmupSec,
                targetBpmRange = walkRange
            )
        }

        for (i in 1..repetitions) {
            if (runByDistance && runDistanceMeters > 0) {
                segments += WorkoutSegment(
                    type = PhaseType.RUN,
                    label = if (repetitions > 1) "Course $i/$repetitions (${formatDistance(runDistanceMeters)})" else "Course ${formatDistance(runDistanceMeters)}",
                    durationSec = 0,
                    targetDistanceMeters = runDistanceMeters,
                    targetBpmRange = runRange,
                    repIndex = i,
                    totalReps = repetitions
                )
            } else if (!runByDistance && runSec > 0) {
                segments += WorkoutSegment(
                    type = PhaseType.RUN,
                    label = if (repetitions > 1) "Course $i/$repetitions" else "Course continue",
                    durationSec = runSec,
                    targetBpmRange = runRange,
                    repIndex = i,
                    totalReps = repetitions
                )
            }
            if (walkSec > 0) {
                segments += WorkoutSegment(
                    type = PhaseType.WALK,
                    label = if (repetitions > 1) "Marche active $i/$repetitions" else "Marche active",
                    durationSec = walkSec,
                    targetBpmRange = walkRange,
                    repIndex = i,
                    totalReps = repetitions
                )
            }
        }

        if (extraWalkSec > 0) {
            segments += WorkoutSegment(
                type = PhaseType.EXTENDED_WALK,
                label = "Marche calme (objectif ${minTotalDurationSec / 60} min)",
                durationSec = extraWalkSec,
                targetBpmRange = walkRange
            )
        }

        if (cooldownSec > 0) {
            segments += WorkoutSegment(
                type = PhaseType.COOLDOWN,
                label = "Fin · Marche calme",
                durationSec = cooldownSec,
                targetBpmRange = walkRange
            )
        }

        return segments
    }
}

@Serializable
data class TrainingProgram(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val isBuiltIn: Boolean = false,
    val plans: List<WorkoutPlan> = emptyList()
)

data class WorkoutSegment(
    val type: PhaseType,
    val label: String,
    val durationSec: Int,
    val targetDistanceMeters: Int? = null,
    val targetBpmRange: IntRange,
    val repIndex: Int = 0,
    val totalReps: Int = 0
) {
    val isDistanceBased: Boolean
        get() = targetDistanceMeters != null && targetDistanceMeters > 0
}

object DefaultPlans {
    fun create(): List<WorkoutPlan> = listOf(
        WorkoutPlan(id = "lvl-1", name = "Séance 1 · 30s / 1min", level = 1, runSec = 30, walkSec = 60, repetitions = 10),
        WorkoutPlan(id = "lvl-2", name = "Séance 2 · 45s / 1min", level = 2, runSec = 45, walkSec = 60, repetitions = 10),
        WorkoutPlan(id = "lvl-3", name = "Séance 3 · 1min / 1min", level = 3, runSec = 60, walkSec = 60, repetitions = 10),
        WorkoutPlan(id = "lvl-4", name = "Séance 4 · 2min / 1min", level = 4, runSec = 120, walkSec = 60, repetitions = 8),
        WorkoutPlan(id = "lvl-5", name = "Séance 5 · 3min / 1min", level = 5, runSec = 180, walkSec = 60, repetitions = 6),
        WorkoutPlan(id = "lvl-6", name = "Séance 6 · 5min / 1min", level = 6, runSec = 300, walkSec = 60, repetitions = 5),
        WorkoutPlan(id = "lvl-7", name = "Séance 7 · 8min / 1min", level = 7, runSec = 480, walkSec = 60, repetitions = 3),
        WorkoutPlan(id = "lvl-8", name = "Séance 8 · 12min / 1min", level = 8, runSec = 720, walkSec = 60, repetitions = 2),
        WorkoutPlan(id = "lvl-9", name = "Séance 9 · 20 min continu", level = 9, runSec = 1200, walkSec = 0, repetitions = 1),
        WorkoutPlan(id = "lvl-10", name = "Séance 10 · 30 min continu (~5 km)", level = 10, runSec = 1800, walkSec = 0, repetitions = 1)
    )
}

object DefaultPrograms {
    fun create(primaryPlans: List<WorkoutPlan> = DefaultPlans.create()): List<TrainingProgram> = listOf(
        TrainingProgram(
            id = "prog-0-to-5k",
            name = "Reprise 0 → 5 km",
            description = "10 séances progressives · minimum 30 min par séance",
            isBuiltIn = true,
            plans = primaryPlans
        ),
        TrainingProgram(
            id = "prog-gentle-z2",
            name = "Reprise ultra-douce (Zone 2)",
            description = "Démarrage très progressif axé endurance cardiaque",
            isBuiltIn = true,
            plans = listOf(
                WorkoutPlan(id = "gz-1", name = "Séance 1 · 15s / 1m30", level = 1, runSec = 15, walkSec = 90, repetitions = 10),
                WorkoutPlan(id = "gz-2", name = "Séance 2 · 20s / 1m30", level = 2, runSec = 20, walkSec = 90, repetitions = 10),
                WorkoutPlan(id = "gz-3", name = "Séance 3 · 30s / 1m30", level = 3, runSec = 30, walkSec = 90, repetitions = 10),
                WorkoutPlan(id = "gz-4", name = "Séance 4 · 45s / 1m15", level = 4, runSec = 45, walkSec = 75, repetitions = 10),
                WorkoutPlan(id = "gz-5", name = "Séance 5 · 1min / 1m15", level = 5, runSec = 60, walkSec = 75, repetitions = 10),
                WorkoutPlan(id = "gz-6", name = "Séance 6 · 1m30 / 1min", level = 6, runSec = 90, walkSec = 60, repetitions = 8),
                WorkoutPlan(id = "gz-7", name = "Séance 7 · 2min / 1min", level = 7, runSec = 120, walkSec = 60, repetitions = 7),
                WorkoutPlan(id = "gz-8", name = "Séance 8 · 3min / 1min", level = 8, runSec = 180, walkSec = 60, repetitions = 6)
            )
        ),
        TrainingProgram(
            id = "prog-5k-to-10k",
            name = "Endurance 5 km → 10 km",
            description = "Allonger la durée continue jusqu'à 60 min en Zone 2",
            isBuiltIn = true,
            plans = listOf(
                WorkoutPlan(id = "10k-1", name = "Séance 1 · 3 × 10 min", level = 1, runSec = 600, walkSec = 60, repetitions = 3, minTotalDurationSec = 2400),
                WorkoutPlan(id = "10k-2", name = "Séance 2 · 2 × 15 min", level = 2, runSec = 900, walkSec = 60, repetitions = 2, minTotalDurationSec = 2400),
                WorkoutPlan(id = "10k-3", name = "Séance 3 · 2 × 20 min", level = 3, runSec = 1200, walkSec = 60, repetitions = 2, minTotalDurationSec = 2700),
                WorkoutPlan(id = "10k-4", name = "Séance 4 · 35 min continu", level = 4, runSec = 2100, walkSec = 0, repetitions = 1, minTotalDurationSec = 2700),
                WorkoutPlan(id = "10k-5", name = "Séance 5 · 45 min continu", level = 5, runSec = 2700, walkSec = 0, repetitions = 1, minTotalDurationSec = 3000),
                WorkoutPlan(id = "10k-6", name = "Séance 6 · 60 min (~10 km)", level = 6, runSec = 3600, walkSec = 0, repetitions = 1, minTotalDurationSec = 3600)
            )
        ),
        TrainingProgram(
            id = "prog-intervals-tempo",
            name = "Fractionné Cardio & Tempo",
            description = "Dynamiser son cœur en Zone 3 et Zone 4 (après 5 km)",
            isBuiltIn = true,
            plans = listOf(
                WorkoutPlan(id = "fr-1", name = "30/30 dynamique (Z4)", level = 1, runSec = 30, walkSec = 30, repetitions = 12, runTargetZone = HeartRateZone.ZONE_4),
                WorkoutPlan(id = "fr-2", name = "1 min / 1 min Tempo (Z3)", level = 2, runSec = 60, walkSec = 60, repetitions = 10, runTargetZone = HeartRateZone.ZONE_3),
                WorkoutPlan(id = "fr-3", name = "6 × 3 min Tempo (Z3)", level = 3, runSec = 180, walkSec = 90, repetitions = 6, runTargetZone = HeartRateZone.ZONE_3),
                WorkoutPlan(id = "fr-4", name = "4 × 5 min Tempo (Z3)", level = 4, runSec = 300, walkSec = 120, repetitions = 4, runTargetZone = HeartRateZone.ZONE_3),
                WorkoutPlan(id = "fr-5", name = "Sortie récupération 30 min (Z2)", level = 5, runSec = 1800, walkSec = 0, repetitions = 1, runTargetZone = HeartRateZone.ZONE_2)
            )
        )
    )
}

fun formatDuration(totalSeconds: Int): String {
    val s = totalSeconds.coerceAtLeast(0)
    val min = s / 60
    val sec = s % 60
    return "%02d:%02d".format(min, sec)
}

fun formatDurationShort(totalSeconds: Int): String {
    val s = totalSeconds.coerceAtLeast(0)
    val min = s / 60
    val sec = s % 60
    return when {
        min == 0 -> "${sec}s"
        sec == 0 -> "$min min"
        else -> "${min}m${"%02d".format(sec)}"
    }
}

fun formatDistance(meters: Int): String {
    val m = meters.coerceAtLeast(0)
    return if (m >= 1000 && m % 1000 == 0) {
        "${m / 1000} km"
    } else if (m >= 1000) {
        "%.2f km".format(m / 1000.0).replace('.', ',')
    } else {
        "$m m"
    }
}

