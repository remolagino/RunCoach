package com.fitbitruncoach.ui

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SettingsVoice
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fitbitruncoach.model.CoachSettings
import com.fitbitruncoach.model.HeartRateZone
import com.fitbitruncoach.service.TtsVoiceOption
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: CoachSettings,
    availableVoices: List<TtsVoiceOption>,
    activeVoiceLabel: String,
    onUpdateSettings: ((CoachSettings) -> CoachSettings) -> Unit,
    onTestVoice: () -> Unit,
    onRefreshVoices: () -> Unit
) {
    val context = LocalContext.current
    var voiceMenuExpanded by remember { mutableStateOf(false) }
    var ageText by remember { mutableStateOf(settings.age.toString()) }
    var restingHrText by remember { mutableStateOf(settings.restingHr.toString()) }
    var manualMaxHrText by remember { mutableStateOf(settings.manualMaxHr?.toString() ?: "") }
    var cooldownText by remember { mutableStateOf(settings.hrAlertCooldownSec.toString()) }

    val ageValue = ageText.toIntOrNull()
    val ageValid = ageValue != null && ageValue in 15..95
    val restingHrValue = restingHrText.toIntOrNull()
    val restingHrValid = restingHrValue != null && restingHrValue in 35..110
    val manualMaxValue = manualMaxHrText.toIntOrNull()
    val manualMaxValid = manualMaxHrText.isEmpty() || (manualMaxValue != null && manualMaxValue in 100..230)
    val cooldownValue = cooldownText.toIntOrNull()
    val cooldownValid = cooldownValue != null && cooldownValue in 5..120

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Heart Rate Profile
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, CoachPalette.CardBorder),
            colors = CardDefaults.cardColors(containerColor = CoachPalette.CardSurface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(icon = Icons.Default.Favorite, title = "PROFIL CARDIO (TANAKA / KARVONEN)")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ageText,
                        onValueChange = { v ->
                            val cleaned = v.filter(Char::isDigit).take(3)
                            ageText = cleaned
                            cleaned.toIntOrNull()?.takeIf { it in 15..95 }?.let { validAge ->
                                onUpdateSettings { it.copy(age = validAge) }
                            }
                        },
                        label = { Text("Âge") },
                        isError = !ageValid,
                        supportingText = if (!ageValid) {
                            { Text("15 à 95 ans") }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = restingHrText,
                        onValueChange = { v ->
                            val cleaned = v.filter(Char::isDigit).take(3)
                            restingHrText = cleaned
                            cleaned.toIntOrNull()?.takeIf { it in 35..110 }?.let { validRhr ->
                                onUpdateSettings { it.copy(restingHr = validRhr) }
                            }
                        },
                        label = { Text("FC repos (Fitbit)") },
                        isError = !restingHrValid,
                        supportingText = if (!restingHrValid) {
                            { Text("35 à 110 bpm") }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
                OutlinedTextField(
                    value = manualMaxHrText,
                    onValueChange = { v ->
                        val cleaned = v.filter(Char::isDigit).take(3)
                        manualMaxHrText = cleaned
                        if (cleaned.isEmpty()) {
                            onUpdateSettings { it.copy(manualMaxHr = null) }
                        } else {
                            cleaned.toIntOrNull()?.takeIf { it in 100..230 }?.let { validMax ->
                                onUpdateSettings { it.copy(manualMaxHr = validMax) }
                            }
                        }
                    },
                    label = { Text("FC max manuelle (vide = auto Tanaka : ${settings.effectiveMaxHr} bpm)") },
                    isError = !manualMaxValid,
                    supportingText = if (!manualMaxValid) {
                        { Text("100 à 230 bpm (ou vide pour Tanaka)") }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                SettingSwitchRow(
                    title = "Méthode Karvonen (FC de réserve)",
                    subtitle = "Utilise ta FC au repos pour des zones plus précises",
                    checked = settings.useKarvonen,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(useKarvonen = checked) } }
                )

                Text(
                    text = "Zones calculées (FC max : ${settings.effectiveMaxHr} bpm)",
                    fontWeight = FontWeight.Bold,
                    color = CoachPalette.VoltGreen
                )
                HeartRateZone.entries.forEach { zone ->
                    val range = settings.bpmRangeFor(zone)
                    Text(
                        text = "${zone.label} : ${range.first}–${range.last} bpm",
                        style = MaterialTheme.typography.bodySmall,
                        color = CoachPalette.TextSecondary
                    )
                }
            }
        }

        // Audio & Vibration Alerts
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, CoachPalette.CardBorder),
            colors = CardDefaults.cardColors(containerColor = CoachPalette.CardSurface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(icon = Icons.Default.RecordVoiceOver, title = "VOIX, AUDIO & VIBRATIONS")
                SettingSwitchRow(
                    title = "Messages vocaux (écouteurs)",
                    subtitle = "Annonce les phases et les consignes cardio en français",
                    checked = settings.audioEnabled,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(audioEnabled = checked) } }
                )
                SettingSwitchRow(
                    title = "Audio ducking (baisser la musique)",
                    subtitle = "Baisse la musique 200 ms avant la voix puis la remonte en douceur",
                    checked = settings.audioDuckingEnabled,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(audioDuckingEnabled = checked) } }
                )

                // Voice selector (best French voice auto + manual override)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = CoachPalette.VoltGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Voix française (${availableVoices.size} détectées)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        IconButton(onClick = onRefreshVoices, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Actualiser les voix",
                                tint = CoachPalette.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    val selectedDisplay = if (settings.ttsVoiceName == null) {
                        "Automatique (meilleure voix FR)"
                    } else {
                        availableVoices.firstOrNull { it.name == settings.ttsVoiceName }?.displayLabel
                            ?: "Automatique (meilleure voix FR)"
                    }

                    ExposedDropdownMenuBox(
                        expanded = voiceMenuExpanded,
                        onExpandedChange = { voiceMenuExpanded = !voiceMenuExpanded },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = selectedDisplay,
                            onValueChange = {},
                            readOnly = true,
                            singleLine = true,
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = voiceMenuExpanded)
                            },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = voiceMenuExpanded,
                            onDismissRequest = { voiceMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            "Automatique (meilleure voix FR)",
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            "Sélectionne la voix fr-FR la plus qualitative",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = CoachPalette.TextSecondary
                                        )
                                    }
                                },
                                onClick = {
                                    voiceMenuExpanded = false
                                    onUpdateSettings { it.copy(ttsVoiceName = null) }
                                }
                            )
                            availableVoices.forEach { voice ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                voice.displayLabel,
                                                fontWeight = if (voice.name == settings.ttsVoiceName) FontWeight.Bold else FontWeight.Normal
                                            )
                                            Text(
                                                voice.name,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = CoachPalette.TextSecondary
                                            )
                                        }
                                    },
                                    onClick = {
                                        voiceMenuExpanded = false
                                        onUpdateSettings { it.copy(ttsVoiceName = voice.name) }
                                    }
                                )
                            }
                        }
                    }

                    Text(
                        text = "Voix active : $activeVoiceLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = CoachPalette.TextSecondary
                    )

                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val intent = Intent("com.android.settings.TTS_SETTINGS").apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.SettingsVoice,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Installer d'autres voix FR (Paramètres Android)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val clampedRate = settings.ttsSpeechRate.coerceIn(0.90f, 1.30f)
                    Text(
                        text = "Vitesse de la voix : ${(clampedRate * 100f).roundToInt()} %",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Slider(
                        value = clampedRate,
                        onValueChange = { rate ->
                            val rounded = (rate * 20f).roundToInt() / 20f
                            onUpdateSettings { it.copy(ttsSpeechRate = rounded.coerceIn(0.90f, 1.30f)) }
                        },
                        valueRange = 0.90f..1.30f,
                        steps = 7
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Amplification de la voix : +${settings.ttsBoostDb} dB",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Renforce le niveau vocal pour bien se détacher de ta musique",
                        style = MaterialTheme.typography.bodySmall,
                        color = CoachPalette.TextSecondary
                    )
                    Slider(
                        value = settings.ttsBoostDb.toFloat(),
                        onValueChange = { db ->
                            onUpdateSettings { it.copy(ttsBoostDb = db.roundToInt().coerceIn(0, 12)) }
                        },
                        valueRange = 0f..12f,
                        steps = 11
                    )
                }

                FilledTonalButton(
                    onClick = onTestVoice,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("TESTER LA VOIX MAINTENANT", fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp)
                }

                SettingSwitchRow(
                    title = "Vibrations sur le téléphone",
                    subtitle = "Motifs de vibration distincts course / marche / cardio",
                    checked = settings.phoneVibrationEnabled,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(phoneVibrationEnabled = checked) } }
                )
                SettingSwitchRow(
                    title = "Vibrations sur le Fitbit Charge 6",
                    subtitle = "Envoie une notification locale (à autoriser dans l'appli Fitbit)",
                    checked = settings.watchNotificationEnabled,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(watchNotificationEnabled = checked) } }
                )
                OutlinedTextField(
                    value = cooldownText,
                    onValueChange = { v ->
                        val cleaned = v.filter(Char::isDigit).take(3)
                        cooldownText = cleaned
                        cleaned.toIntOrNull()?.takeIf { it in 5..120 }?.let { sec ->
                            onUpdateSettings { it.copy(hrAlertCooldownSec = sec) }
                        }
                    },
                    label = { Text("Délai anti-spam alertes cardio (secondes)") },
                    isError = !cooldownValid,
                    supportingText = if (!cooldownValid) {
                        { Text("5 à 120 secondes") }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        }

        // Testing / Simulator
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, CoachPalette.CardBorder),
            colors = CardDefaults.cardColors(containerColor = CoachPalette.CardSurface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(icon = Icons.Default.Tune, title = "MODE TEST")
                SettingSwitchRow(
                    title = "Mode Simulateur Cardio",
                    subtitle = "Simule un capteur BLE avec un curseur pour tester sans la montre",
                    checked = settings.simulateHrMode,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(simulateHrMode = checked) } }
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(icon: ImageVector, title: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = CoachPalette.VoltGreen,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            letterSpacing = 1.sp,
            color = CoachPalette.VoltGreen,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = CoachPalette.TextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
