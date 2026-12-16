package com.fitbitruncoach.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.KeyboardDoubleArrowDown
import androidx.compose.material.icons.filled.KeyboardDoubleArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fitbitruncoach.model.CoachSettings
import com.fitbitruncoach.model.PhaseType
import com.fitbitruncoach.model.WorkoutPlan
import com.fitbitruncoach.model.formatDistance
import com.fitbitruncoach.model.formatDuration
import com.fitbitruncoach.service.BleConnectionState
import com.fitbitruncoach.service.HrGuidance
import com.fitbitruncoach.service.ScannedHrDevice
import com.fitbitruncoach.service.WorkoutSessionState

@Composable
fun WorkoutScreen(
    programName: String,
    selectedPlan: WorkoutPlan,
    settings: CoachSettings,
    sessionState: WorkoutSessionState,
    bleState: BleConnectionState,
    discoveredDevices: List<ScannedHrDevice>,
    onStartScan: () -> Unit,
    onConnectDevice: (ScannedHrDevice) -> Unit,
    onDisconnectBle: () -> Unit,
    onSimulatedBpmChange: (Int) -> Unit,
    onAddSimulatedDistance: (Float) -> Unit,
    onStartWorkout: () -> Unit,
    onTogglePause: () -> Unit,
    onStopWorkout: () -> Unit,
    onCompleteAndAdvance: (Boolean) -> Unit
) {
    val isBleLive = bleState is BleConnectionState.Connected && sessionState.currentBpm != null
    var bleExpanded by remember { mutableStateOf(!isBleLive) }

    // Auto-collapse once watch is connected & HR is received; auto-reopen on disconnect/loss
    LaunchedEffect(isBleLive) {
        bleExpanded = !isBleLive
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // BLE Fitbit Charge 6 auto-collapsing status bar / full connection card
        if (!settings.simulateHrMode) {
            BleConnectionPanel(
                bleState = bleState,
                liveBpm = sessionState.currentBpm,
                discoveredDevices = discoveredDevices,
                expanded = bleExpanded,
                onToggleExpanded = { bleExpanded = !bleExpanded },
                onStartScan = onStartScan,
                onConnectDevice = onConnectDevice,
                onDisconnectBle = onDisconnectBle
            )
        }

        // Bold Hero Heart Rate Card
        val (guidanceColor, guidanceIcon, guidanceLabel) = when (sessionState.hrGuidance) {
            HrGuidance.IN_ZONE -> Triple(CoachPalette.VoltGreen, Icons.Default.CheckCircle, "DANS LA ZONE")
            HrGuidance.TOO_HIGH -> Triple(CoachPalette.CrimsonPulse, Icons.Default.KeyboardDoubleArrowDown, "RALENTIS · TROP HAUT")
            HrGuidance.TOO_LOW -> Triple(CoachPalette.ElectricSky, Icons.Default.KeyboardDoubleArrowUp, "ACCÉLÈRE UN PEU")
            HrGuidance.NO_SIGNAL -> Triple(CoachPalette.TextSecondary, Icons.AutoMirrored.Filled.BluetoothSearching, "EN ATTENTE CARDIO")
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.5.dp, guidanceColor.copy(alpha = 0.55f)),
            colors = CardDefaults.cardColors(containerColor = Color.Transparent)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                guidanceColor.copy(alpha = 0.16f),
                                CoachPalette.CardSurface
                            )
                        )
                    )
                    .padding(vertical = 24.dp, horizontal = 20.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        IconBadge(
                            icon = Icons.Default.Favorite,
                            tint = guidanceColor,
                            sizeDp = 46
                        )
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = sessionState.currentBpm?.let { "$it" } ?: "--",
                                style = TextStyle(
                                    fontSize = 64.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFeatureSettings = "tnum",
                                    color = guidanceColor
                                )
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "BPM",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.sp,
                                color = guidanceColor.copy(alpha = 0.8f),
                                modifier = Modifier.padding(bottom = 12.dp)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(guidanceColor.copy(alpha = 0.18f))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = guidanceIcon,
                            contentDescription = null,
                            tint = guidanceColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = guidanceLabel,
                            style = MaterialTheme.typography.labelLarge,
                            letterSpacing = 1.sp,
                            color = guidanceColor,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        // Simulator card right below the Heart Rate card when simulator mode is enabled
        if (settings.simulateHrMode) {
            var sliderValue by remember { mutableFloatStateOf((sessionState.currentBpm ?: 135).toFloat()) }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, CoachPalette.CardBorder),
                colors = CardDefaults.cardColors(containerColor = CoachPalette.CardSurface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconBadge(icon = Icons.Default.Tune, tint = CoachPalette.VoltGreen, sizeDp = 34)
                        Column {
                            Text("Mode Simulateur Cardio", fontWeight = FontWeight.Bold)
                            Text(
                                text = "Simulation Fitbit Charge 6 : ${sliderValue.toInt()} bpm",
                                style = MaterialTheme.typography.bodySmall,
                                color = CoachPalette.TextSecondary
                            )
                        }
                    }
                    Slider(
                        value = sliderValue,
                        onValueChange = {
                            sliderValue = it
                            onSimulatedBpmChange(it.toInt())
                        },
                        valueRange = 80f..190f
                    )
                    if (sessionState.isRunning && sessionState.currentSegment?.isDistanceBased == true) {
                        OutlinedButton(
                            onClick = { onAddSimulatedDistance(50f) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Simuler +50 m parcourus (GPS test)", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Active Workout Progress Card
        if (sessionState.isRunning || sessionState.isCompleted) {
            val seg = sessionState.currentSegment
            val accentColor = seg?.let { phaseStyle(it.type).second } ?: CoachPalette.VoltGreen
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.5.dp, accentColor.copy(alpha = 0.5f)),
                colors = CardDefaults.cardColors(containerColor = CoachPalette.CardSurface)
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (sessionState.isCompleted) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            IconBadge(
                                icon = Icons.Default.Flag,
                                tint = CoachPalette.VoltGreen,
                                sizeDp = 46
                            )
                            Column {
                                Text(
                                    text = "SÉANCE TERMINÉE",
                                    style = MaterialTheme.typography.labelMedium,
                                    letterSpacing = 1.2.sp,
                                    color = CoachPalette.VoltGreen,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = "${sessionState.percentInZone}% en zone cible",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                        Text(
                            text = if (sessionState.readyForNextLevel) {
                                "Super gestion du cardio ! Tu es prêt pour la séance suivante."
                            } else {
                                "Je te conseille de refaire cette séance une fois pour stabiliser ton cardio."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = CoachPalette.TextSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onCompleteAndAdvance(true) }) {
                                Text("Séance suivante", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(onClick = { onCompleteAndAdvance(false) }) {
                                Text("Rester ici")
                            }
                        }
                    } else if (seg != null) {
                        val (phaseIcon, phaseColor) = phaseStyle(seg.type)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            IconBadge(icon = phaseIcon, tint = phaseColor, sizeDp = 46)
                            Column {
                                Text(
                                    text = seg.type.label.uppercase(),
                                    style = MaterialTheme.typography.labelMedium,
                                    letterSpacing = 1.2.sp,
                                    color = phaseColor,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = seg.label,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Text(
                                text = if (seg.isDistanceBased) {
                                    formatDistance(sessionState.segmentRemainingMeters)
                                } else {
                                    formatDuration(sessionState.segmentRemainingSec)
                                },
                                style = TextStyle(
                                    fontSize = 52.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFeatureSettings = "tnum",
                                    color = phaseColor
                                )
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = phaseColor.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "${seg.targetBpmRange.first}–${seg.targetBpmRange.last} bpm",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = phaseColor,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                        val progress = if (seg.isDistanceBased) {
                            val target = (seg.targetDistanceMeters ?: 1).toFloat()
                            (sessionState.segmentDistanceMeters / target).coerceIn(0f, 1f)
                        } else if (sessionState.totalDurationSec > 0) {
                            sessionState.totalElapsedSec.toFloat() / sessionState.totalDurationSec.toFloat()
                        } else 0f
                        LinearProgressIndicator(
                            progress = { progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp)),
                            color = phaseColor,
                            trackColor = CoachPalette.CardBorder
                        )
                        Text(
                            text = if (seg.isDistanceBased) {
                                "Parcouru : ${formatDistance(sessionState.segmentDistanceMeters.toInt())} / ${formatDistance(seg.targetDistanceMeters ?: 0)} · Écoulé : ${formatDuration(sessionState.totalElapsedSec)}"
                            } else {
                                "Écoulé : ${formatDuration(sessionState.totalElapsedSec)} / ${formatDuration(sessionState.totalDurationSec)}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = CoachPalette.TextSecondary
                        )
                    }
                }
            }
        }

        // Bold Start / Pause / Stop buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!sessionState.isRunning) {
                Button(
                    onClick = onStartWorkout,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "DÉMARRER LA SÉANCE",
                        fontSize = 15.sp,
                        letterSpacing = 1.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            } else {
                FilledTonalButton(
                    onClick = onTogglePause,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp)
                ) {
                    Icon(
                        if (sessionState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (sessionState.isPaused) "REPRENDRE" else "PAUSE",
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp
                    )
                }
                Button(
                    onClick = onStopWorkout,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CoachPalette.CrimsonPulse,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp)
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("ARRÊTER", fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
                }
            }
        }

        // Active Plan Summary Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, CoachPalette.CardBorder),
            colors = CardDefaults.cardColors(containerColor = CoachPalette.CardSurface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = programName.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 1.2.sp,
                    color = CoachPalette.VoltGreen,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = selectedPlan.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold
                )
                PlanStructureBlock(plan = selectedPlan)

                val targetRange = selectedPlan.targetBpmRangeForRun(settings)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    MetricPill(
                        icon = Icons.Default.Timer,
                        label = "~${formatDuration(selectedPlan.totalDurationSec)}",
                        tint = CoachPalette.VoltGreen
                    )
                    MetricPill(
                        icon = Icons.AutoMirrored.Filled.DirectionsRun,
                        label = if (selectedPlan.runByDistance) {
                            "${formatDistance(selectedPlan.totalRunDistanceMeters)} course"
                        } else {
                            "${formatDuration(selectedPlan.totalRunSec)} course"
                        },
                        tint = CoachPalette.ElectricSky
                    )
                    MetricPill(
                        icon = Icons.Default.FavoriteBorder,
                        label = "${targetRange.first}–${targetRange.last} bpm",
                        tint = CoachPalette.CrimsonPulse
                    )
                }
            }
        }
    }
}

@Composable
private fun BleConnectionPanel(
    bleState: BleConnectionState,
    liveBpm: Int?,
    discoveredDevices: List<ScannedHrDevice>,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onStartScan: () -> Unit,
    onConnectDevice: (ScannedHrDevice) -> Unit,
    onDisconnectBle: () -> Unit
) {
    val (bleIcon, bleTint, headerTitle, subtitle) = when (bleState) {
        is BleConnectionState.Connected -> Quad(
            Icons.Default.BluetoothConnected,
            CoachPalette.VoltGreen,
            bleState.deviceName,
            if (liveBpm != null) "Connecté · Signal cardio actif ($liveBpm bpm)" else "Connecté · En attente du rythme cardiaque..."
        )
        is BleConnectionState.Scanning -> Quad(
            Icons.AutoMirrored.Filled.BluetoothSearching,
            CoachPalette.ElectricSky,
            "Fitbit Charge 6 · BLE",
            "Recherche des capteurs cardio..."
        )
        is BleConnectionState.Connecting -> Quad(
            Icons.AutoMirrored.Filled.BluetoothSearching,
            CoachPalette.ElectricSky,
            bleState.deviceName,
            "Connexion en cours..."
        )
        is BleConnectionState.Error -> Quad(
            Icons.Default.Bluetooth,
            CoachPalette.CrimsonPulse,
            "Fitbit Charge 6 · BLE",
            "Erreur : ${bleState.message}"
        )
        is BleConnectionState.Disconnected -> Quad(
            Icons.Default.Bluetooth,
            CoachPalette.AmberWarm,
            "Fitbit Charge 6 · Déconnecté",
            "Active « Fréquence cardiaque sur équipement » sur le bracelet"
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (bleState is BleConnectionState.Connected) CoachPalette.VoltGreen.copy(alpha = 0.45f) else CoachPalette.CardBorder
        ),
        colors = CardDefaults.cardColors(containerColor = CoachPalette.CardSurface)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Always-visible compact header row (clickable to expand/collapse)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconBadge(icon = bleIcon, tint = bleTint, sizeDp = 34)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = headerTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (bleState is BleConnectionState.Connected && liveBpm != null) {
                            CoachPalette.VoltGreen
                        } else {
                            CoachPalette.TextSecondary
                        }
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Réduire" else "Déplier",
                    tint = CoachPalette.TextSecondary
                )
            }

            // Expandable body (auto-hidden once connected + BPM received, auto-shown on disconnect)
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (bleState is BleConnectionState.Connected) {
                            OutlinedButton(onClick = onDisconnectBle) {
                                Text("Déconnecter", fontWeight = FontWeight.Bold)
                            }
                        } else {
                            Button(onClick = onStartScan) {
                                Text("Scanner BLE", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    discoveredDevices.forEach { device ->
                        OutlinedButton(
                            onClick = { onConnectDevice(device) },
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(1.dp, CoachPalette.VoltGreen.copy(alpha = 0.6f))
                        ) {
                            Text("Connecter : ${device.name} (${device.address})", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun IconBadge(
    icon: ImageVector,
    tint: Color,
    sizeDp: Int
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size((sizeDp * 0.56f).dp)
        )
    }
}

@Composable
private fun MetricPill(
    icon: ImageVector,
    label: String,
    tint: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold
        )
    }
}

private fun phaseStyle(type: PhaseType): Pair<ImageVector, Color> = when (type) {
    PhaseType.RUN -> Icons.AutoMirrored.Filled.DirectionsRun to CoachPalette.VoltGreen
    PhaseType.WALK -> Icons.AutoMirrored.Filled.DirectionsWalk to CoachPalette.ElectricSky
    PhaseType.WARMUP -> Icons.AutoMirrored.Filled.DirectionsWalk to CoachPalette.AmberWarm
    PhaseType.EXTENDED_WALK -> Icons.AutoMirrored.Filled.DirectionsWalk to CoachPalette.ElectricSky
    PhaseType.COOLDOWN -> Icons.Default.SelfImprovement to CoachPalette.IndigoCalm
}
