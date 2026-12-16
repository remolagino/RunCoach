package com.fitbitruncoach.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fitbitruncoach.model.WorkoutPlan
import com.fitbitruncoach.model.formatDistance
import com.fitbitruncoach.model.formatDurationShort

/**
 * Displays a workout session as a clear 3-step sequence:
 * 1. Début : Marche
 * 2. Alternance : N × Course (temps ou distance) / Marche active (temps)
 * 3. Fin de séance : Marche calme
 */
@Composable
fun PlanStructureBlock(
    plan: WorkoutPlan,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = CoachPalette.ObsidianBg.copy(alpha = 0.65f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. Début · Marche
            val warmupValue = if (plan.warmupSec > 0) {
                "Marche · ${formatDurationShort(plan.warmupSec)}"
            } else {
                "Sans échauffement"
            }
            PlanStepRow(
                icon = Icons.AutoMirrored.Filled.DirectionsWalk,
                tint = CoachPalette.AmberWarm,
                stepLabel = "DÉBUT",
                detail = warmupValue
            )

            // 2. Alternance · N × Course (temps ou distance) / Marche active (temps)
            val runGoalText = if (plan.runByDistance) {
                formatDistance(plan.runDistanceMeters)
            } else {
                formatDurationShort(plan.runSec)
            }
            val alternationValue = if (plan.repetitions == 1 && plan.walkSec == 0) {
                "Course continue · $runGoalText"
            } else if (plan.walkSec > 0) {
                "${plan.repetitions}×  Course $runGoalText  /  Marche active ${formatDurationShort(plan.walkSec)}"
            } else {
                "${plan.repetitions}×  Course $runGoalText"
            }
            PlanStepRow(
                icon = Icons.AutoMirrored.Filled.DirectionsRun,
                tint = CoachPalette.VoltGreen,
                stepLabel = "ALTERNANCE",
                detail = alternationValue,
                highlightDetail = true
            )

            // 3. Fin de séance · Marche calme
            val finishSec = plan.totalFinishWalkSec
            val finishValue = when {
                finishSec <= 0 -> "Sans marche de fin"
                plan.extraWalkSec > 0 && plan.cooldownSec > 0 ->
                    "Marche calme · ${formatDurationShort(finishSec)} (dont ${formatDurationShort(plan.extraWalkSec)} auto)"
                plan.extraWalkSec > 0 ->
                    "Marche calme · ${formatDurationShort(finishSec)} (auto ${plan.minTotalDurationSec / 60} min)"
                else ->
                    "Marche calme · ${formatDurationShort(finishSec)}"
            }
            PlanStepRow(
                icon = Icons.Default.SelfImprovement,
                tint = CoachPalette.IndigoCalm,
                stepLabel = "FIN DE SÉANCE",
                detail = finishValue
            )
        }
    }
}

@Composable
private fun PlanStepRow(
    icon: ImageVector,
    tint: Color,
    stepLabel: String,
    detail: String,
    highlightDetail: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stepLabel,
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 0.9.sp,
                color = tint,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (highlightDetail) FontWeight.Bold else FontWeight.Medium,
                color = if (highlightDetail) CoachPalette.TextPrimary else CoachPalette.TextSecondary
            )
        }
    }
}
