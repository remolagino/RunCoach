package com.fitbitruncoach.model

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
enum class HeartRateZone(
    val number: Int,
    val label: String,
    val shortLabel: String,
    val minPct: Double,
    val maxPct: Double
) {
    ZONE_1(1, "Zone 1 · Récupération / Marche", "Z1", 0.50, 0.65),
    ZONE_2(2, "Zone 2 · Endurance fondamentale", "Z2", 0.65, 0.75),
    ZONE_3(3, "Zone 3 · Tempo / Aérobie", "Z3", 0.75, 0.85),
    ZONE_4(4, "Zone 4 · Seuil", "Z4", 0.85, 0.92),
    ZONE_5(5, "Zone 5 · Max", "Z5", 0.92, 1.00)
}

@Serializable
data class CoachSettings(
    val age: Int = 35,
    val restingHr: Int = 60,
    val manualMaxHr: Int? = null,
    val useKarvonen: Boolean = true,
    val audioEnabled: Boolean = true,
    val audioDuckingEnabled: Boolean = true,
    val ttsSpeechRate: Float = 0.95f,
    val ttsBoostDb: Int = 8,
    val ttsVoiceName: String? = null,
    val phoneVibrationEnabled: Boolean = true,
    val watchNotificationEnabled: Boolean = true,
    val hrAlertCooldownSec: Int = 20,
    val hrHysteresisBpm: Int = 3,
    val defaultMinSessionMinutes: Int = 30,
    val simulateHrMode: Boolean = false
) {
    /** Tanaka formula: 208 - 0.7 * age, unless user overrides manually. */
    val effectiveMaxHr: Int
        get() = manualMaxHr ?: (208.0 - 0.7 * age).roundToInt()

    fun bpmRangeFor(zone: HeartRateZone): IntRange {
        val maxHr = effectiveMaxHr
        return if (useKarvonen) {
            val reserve = (maxHr - restingHr).coerceAtLeast(40)
            val low = (restingHr + zone.minPct * reserve).roundToInt()
            val high = (restingHr + zone.maxPct * reserve).roundToInt()
            low..high
        } else {
            val low = (maxHr * zone.minPct).roundToInt()
            val high = (maxHr * zone.maxPct).roundToInt()
            low..high
        }
    }

    fun zoneForBpm(bpm: Int): HeartRateZone? {
        return HeartRateZone.entries.firstOrNull { bpm in bpmRangeFor(it) }
            ?: if (bpm < bpmRangeFor(HeartRateZone.ZONE_1).first) HeartRateZone.ZONE_1
            else HeartRateZone.ZONE_5
    }
}
