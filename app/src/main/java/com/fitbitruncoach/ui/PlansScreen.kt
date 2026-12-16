package com.fitbitruncoach.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.fitbitruncoach.model.CoachSettings
import com.fitbitruncoach.model.TrainingProgram
import com.fitbitruncoach.model.WorkoutPlan
import com.fitbitruncoach.model.formatDuration
import com.fitbitruncoach.model.formatDurationShort

private enum class ProgramDialogMode {
    CREATE,
    CLONE,
    RENAME
}

@Composable
fun PlansScreen(
    programs: List<TrainingProgram>,
    activeProgramId: String,
    selectedPlanId: String,
    settings: CoachSettings,
    onSelectProgram: (String) -> Unit,
    onCreateProgram: (name: String, description: String) -> Unit,
    onCloneProgram: (source: TrainingProgram, newName: String) -> Unit,
    onRenameProgram: (programId: String, newName: String, newDescription: String) -> Unit,
    onDeleteProgram: (String) -> Unit,
    onSelectProgramAndPlan: (programId: String, planId: String) -> Unit,
    onSavePlan: (programId: String, plan: WorkoutPlan) -> Unit,
    onDuplicatePlan: (programId: String, plan: WorkoutPlan) -> Unit,
    onDeletePlan: (programId: String, planId: String) -> Unit
) {
    // null = list of program cards; non-null = detail view (séances) of that program
    var openedProgramId by remember { mutableStateOf<String?>(null) }
    val openedProgram = programs.firstOrNull { it.id == openedProgramId }

    var dialogTargetProgram by remember { mutableStateOf<TrainingProgram?>(null) }
    var programDialogMode by remember { mutableStateOf<ProgramDialogMode?>(null) }
    var deleteCandidateProgram by remember { mutableStateOf<TrainingProgram?>(null) }
    var editingPlan by remember { mutableStateOf<WorkoutPlan?>(null) }

    // Android hardware/gesture Back returns from program detail to program cards list
    BackHandler(enabled = openedProgram != null) {
        openedProgramId = null
    }

    Scaffold(
        containerColor = CoachPalette.ObsidianBg,
        floatingActionButton = {
            FloatingActionButton(
                containerColor = CoachPalette.VoltGreen,
                contentColor = CoachPalette.VoltDark,
                onClick = {
                    if (openedProgram == null) {
                        // On program cards screen: "+" creates a new program from scratch
                        dialogTargetProgram = null
                        programDialogMode = ProgramDialogMode.CREATE
                    } else {
                        // Inside a program's detail screen: "+" adds a new interval session
                        val nextLevel = (openedProgram.plans.maxOfOrNull { it.level } ?: 0) + 1
                        editingPlan = WorkoutPlan(
                            name = "Séance $nextLevel",
                            level = nextLevel,
                            minTotalDurationSec = settings.defaultMinSessionMinutes * 60
                        )
                    }
                }
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = if (openedProgram == null) "Nouveau programme" else "Nouvelle séance"
                )
            }
        }
    ) { innerPadding ->
        if (openedProgram == null) {
            ProgramCardsList(
                programs = programs,
                activeProgramId = activeProgramId,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                onSelectProgram = { prog -> onSelectProgram(prog.id) },
                onOpenProgram = { prog -> openedProgramId = prog.id },
                onCloneProgram = { prog ->
                    dialogTargetProgram = prog
                    programDialogMode = ProgramDialogMode.CLONE
                },
                onRenameProgram = { prog ->
                    dialogTargetProgram = prog
                    programDialogMode = ProgramDialogMode.RENAME
                },
                onDeleteProgram = { prog -> deleteCandidateProgram = prog }
            )
        } else {
            ProgramDetailView(
                program = openedProgram,
                isActiveProgram = openedProgram.id == activeProgramId,
                selectedPlanId = selectedPlanId,
                canDeleteProgram = programs.size > 1,
                settings = settings,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                onBack = { openedProgramId = null },
                onActivateProgram = { onSelectProgram(openedProgram.id) },
                onCloneProgram = {
                    dialogTargetProgram = openedProgram
                    programDialogMode = ProgramDialogMode.CLONE
                },
                onRenameProgram = {
                    dialogTargetProgram = openedProgram
                    programDialogMode = ProgramDialogMode.RENAME
                },
                onDeleteProgram = { deleteCandidateProgram = openedProgram },
                onSelectPlan = { planId -> onSelectProgramAndPlan(openedProgram.id, planId) },
                onEditPlan = { plan -> editingPlan = plan },
                onDuplicatePlan = { plan -> onDuplicatePlan(openedProgram.id, plan) },
                onDeletePlan = { planId -> onDeletePlan(openedProgram.id, planId) }
            )
        }
    }

    // Create / Clone / Rename Program dialog
    programDialogMode?.let { mode ->
        ProgramEditDialog(
            mode = mode,
            targetProgram = dialogTargetProgram,
            onDismiss = {
                programDialogMode = null
                dialogTargetProgram = null
            },
            onConfirm = { name, desc ->
                when (mode) {
                    ProgramDialogMode.CREATE -> onCreateProgram(name, desc)
                    ProgramDialogMode.CLONE -> dialogTargetProgram?.let { onCloneProgram(it, name) }
                    ProgramDialogMode.RENAME -> dialogTargetProgram?.let { onRenameProgram(it.id, name, desc) }
                }
                programDialogMode = null
                dialogTargetProgram = null
            }
        )
    }

    // Confirm Delete Program dialog
    deleteCandidateProgram?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCandidateProgram = null },
            title = { Text("Supprimer ce programme ?") },
            text = { Text("Le programme « ${target.name} » et ses ${target.plans.size} séances seront supprimés.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CoachPalette.CrimsonPulse,
                        contentColor = Color.White
                    ),
                    onClick = {
                        if (openedProgramId == target.id) openedProgramId = null
                        onDeleteProgram(target.id)
                        deleteCandidateProgram = null
                    }
                ) {
                    Text("Supprimer", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidateProgram = null }) { Text("Annuler") }
            }
        )
    }

    // Edit / Add Interval Plan dialog (only inside openedProgram)
    if (editingPlan != null && openedProgram != null) {
        EditPlanDialog(
            plan = editingPlan!!,
            onDismiss = { editingPlan = null },
            onSave = { updated ->
                onSavePlan(openedProgram.id, updated)
                editingPlan = null
            }
        )
    }
}

@Composable
private fun ProgramCardsList(
    programs: List<TrainingProgram>,
    activeProgramId: String,
    modifier: Modifier = Modifier,
    onSelectProgram: (TrainingProgram) -> Unit,
    onOpenProgram: (TrainingProgram) -> Unit,
    onCloneProgram: (TrainingProgram) -> Unit,
    onRenameProgram: (TrainingProgram) -> Unit,
    onDeleteProgram: (TrainingProgram) -> Unit
) {
    LazyColumn(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "PROGRAMMES D'ENTRAÎNEMENT",
                    style = MaterialTheme.typography.labelMedium,
                    letterSpacing = 1.2.sp,
                    color = CoachPalette.VoltGreen,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Touche une carte pour activer un programme, ou « Voir les séances » pour le détailler.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CoachPalette.TextSecondary
                )
            }
        }

        items(programs, key = { it.id }) { program ->
            val isActive = program.id == activeProgramId
            var menuExpanded by remember { mutableStateOf(false) }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectProgram(program) },
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(
                    width = if (isActive) 1.8.dp else 1.dp,
                    color = if (isActive) CoachPalette.VoltGreen else CoachPalette.CardBorder
                ),
                colors = CardDefaults.cardColors(
                    containerColor = if (isActive) CoachPalette.CardHighlight else CoachPalette.CardSurface
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (program.isBuiltIn) {
                                    CoachPalette.ElectricSky.copy(alpha = 0.16f)
                                } else {
                                    CoachPalette.AmberWarm.copy(alpha = 0.16f)
                                }
                            ) {
                                Text(
                                    text = if (program.isBuiltIn) "PRÉ-CONÇU" else "PERSO",
                                    style = MaterialTheme.typography.labelSmall,
                                    letterSpacing = 0.8.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (program.isBuiltIn) CoachPalette.ElectricSky else CoachPalette.AmberWarm,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            if (isActive) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = CoachPalette.VoltGreen.copy(alpha = 0.18f)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = CoachPalette.VoltGreen,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "ACTIF",
                                            style = MaterialTheme.typography.labelSmall,
                                            letterSpacing = 0.8.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = CoachPalette.VoltGreen
                                        )
                                    }
                                }
                            }
                        }

                        Box {
                            IconButton(onClick = { menuExpanded = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "Options du programme")
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Cloner ce programme") },
                                    leadingIcon = { Icon(Icons.Default.LibraryAdd, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onCloneProgram(program)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Renommer") },
                                    leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onRenameProgram(program)
                                    }
                                )
                                if (programs.size > 1) {
                                    DropdownMenuItem(
                                        text = { Text("Supprimer", color = CoachPalette.CrimsonPulse) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = null,
                                                tint = CoachPalette.CrimsonPulse
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            onDeleteProgram(program)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = program.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )

                    if (program.description.isNotBlank()) {
                        Text(
                            text = program.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CoachPalette.TextSecondary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val completedTotal = program.plans.sumOf { it.completedCount }
                        Text(
                            text = "${program.plans.size} séances · $completedTotal réalisées",
                            style = MaterialTheme.typography.labelMedium,
                            color = CoachPalette.VoltGreen,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CoachPalette.CardBorder.copy(alpha = 0.55f),
                            modifier = Modifier.clickable { onOpenProgram(program) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Voir les séances",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CoachPalette.TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = CoachPalette.VoltGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgramDetailView(
    program: TrainingProgram,
    isActiveProgram: Boolean,
    selectedPlanId: String,
    canDeleteProgram: Boolean,
    settings: CoachSettings,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onActivateProgram: () -> Unit,
    onCloneProgram: () -> Unit,
    onRenameProgram: () -> Unit,
    onDeleteProgram: () -> Unit,
    onSelectPlan: (String) -> Unit,
    onEditPlan: (WorkoutPlan) -> Unit,
    onDuplicatePlan: (WorkoutPlan) -> Unit,
    onDeletePlan: (String) -> Unit
) {
    LazyColumn(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header with Back button + program summary + CRUD actions
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.5.dp, CoachPalette.VoltGreen.copy(alpha = 0.45f)),
                colors = CardDefaults.cardColors(containerColor = CoachPalette.CardSurface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Programmes", fontWeight = FontWeight.ExtraBold)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilledTonalIconButton(onClick = onCloneProgram) {
                                Icon(Icons.Default.LibraryAdd, contentDescription = "Cloner ce programme")
                            }
                            FilledTonalIconButton(onClick = onRenameProgram) {
                                Icon(Icons.Default.DriveFileRenameOutline, contentDescription = "Renommer ce programme")
                            }
                            if (canDeleteProgram) {
                                FilledTonalIconButton(onClick = onDeleteProgram) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Supprimer ce programme",
                                        tint = CoachPalette.CrimsonPulse
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = program.name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black
                    )
                    if (program.description.isNotBlank()) {
                        Text(
                            text = program.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CoachPalette.TextSecondary
                        )
                    }

                    if (!isActiveProgram) {
                        Button(
                            onClick = onActivateProgram,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("UTILISER CE PROGRAMME", fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "SÉANCES DU PROGRAMME (${program.plans.size})",
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 1.2.sp,
                color = CoachPalette.TextSecondary,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(top = 4.dp, start = 4.dp)
            )
        }

        items(program.plans, key = { it.id }) { plan ->
            val isSelected = isActiveProgram && plan.id == selectedPlanId
            val range = plan.targetBpmRangeForRun(settings)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(
                    width = if (isSelected) 1.8.dp else 1.dp,
                    color = if (isSelected) CoachPalette.VoltGreen else CoachPalette.CardBorder
                ),
                colors = CardDefaults.cardColors(
                    containerColor = if (isSelected) CoachPalette.CardHighlight else CoachPalette.CardSurface
                )
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = plan.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.weight(1f)
                        )
                        Row {
                            IconButton(onClick = { onEditPlan(plan) }) {
                                Icon(Icons.Default.Edit, contentDescription = "Modifier")
                            }
                            IconButton(onClick = { onDuplicatePlan(plan) }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Dupliquer")
                            }
                            if (program.plans.size > 1) {
                                IconButton(onClick = { onDeletePlan(plan.id) }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Supprimer",
                                        tint = CoachPalette.CrimsonPulse
                                    )
                                }
                            }
                        }
                    }

                    PlanStructureBlock(plan = plan)

                    Text(
                        text = "Total ~${formatDuration(plan.totalDurationSec)} · Cible ${range.first}–${range.last} bpm · Réalisée ${plan.completedCount}×",
                        style = MaterialTheme.typography.bodySmall,
                        color = CoachPalette.TextSecondary
                    )

                    if (!isSelected) {
                        OutlinedButton(
                            onClick = { onSelectPlan(plan.id) },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Choisir cette séance", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = CoachPalette.VoltGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "SÉANCE ACTIVE",
                                style = MaterialTheme.typography.labelLarge,
                                letterSpacing = 0.8.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = CoachPalette.VoltGreen
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgramEditDialog(
    mode: ProgramDialogMode,
    targetProgram: TrainingProgram?,
    onDismiss: () -> Unit,
    onConfirm: (name: String, description: String) -> Unit
) {
    var name by remember(mode, targetProgram?.id) {
        mutableStateOf(
            when (mode) {
                ProgramDialogMode.CREATE -> ""
                ProgramDialogMode.CLONE -> "${targetProgram?.name ?: "Programme"} (perso)"
                ProgramDialogMode.RENAME -> targetProgram?.name ?: ""
            }
        )
    }
    var description by remember(mode, targetProgram?.id) {
        mutableStateOf(
            when (mode) {
                ProgramDialogMode.CREATE -> ""
                ProgramDialogMode.CLONE -> targetProgram?.description ?: ""
                ProgramDialogMode.RENAME -> targetProgram?.description ?: ""
            }
        )
    }

    val title = when (mode) {
        ProgramDialogMode.CREATE -> "Nouveau programme"
        ProgramDialogMode.CLONE -> "Cloner « ${targetProgram?.name ?: ""} »"
        ProgramDialogMode.RENAME -> "Renommer le programme"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nom du programme") },
                    placeholder = { Text("Ex. Prépa 5 km printemps") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (mode != ProgramDialogMode.CLONE) {
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Courte présentation (optionnel)") },
                        placeholder = { Text("Objectif, rythme...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = { onConfirm(name.trim(), description.trim()) }
            ) {
                Text(
                    when (mode) {
                        ProgramDialogMode.CREATE -> "Créer"
                        ProgramDialogMode.CLONE -> "Cloner"
                        ProgramDialogMode.RENAME -> "Enregistrer"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}

@Composable
private fun EditPlanDialog(
    plan: WorkoutPlan,
    onDismiss: () -> Unit,
    onSave: (WorkoutPlan) -> Unit
) {
    var name by remember { mutableStateOf(plan.name) }
    var warmupMin by remember { mutableStateOf((plan.warmupSec / 60).toString()) }
    var runByDistance by remember { mutableStateOf(plan.runByDistance) }
    var runSec by remember { mutableStateOf(plan.runSec.toString()) }
    var runDistanceMeters by remember { mutableStateOf(plan.runDistanceMeters.toString()) }
    var walkSec by remember { mutableStateOf(plan.walkSec.toString()) }
    var reps by remember { mutableStateOf(plan.repetitions.toString()) }
    var cooldownMin by remember { mutableStateOf((plan.cooldownSec / 60).toString()) }
    var minTotalMin by remember { mutableStateOf((plan.minTotalDurationSec / 60).toString()) }
    var customMinBpm by remember { mutableStateOf(plan.customRunBpmMin?.toString() ?: "") }
    var customMaxBpm by remember { mutableStateOf(plan.customRunBpmMax?.toString() ?: "") }

    val draftPlan = plan.copy(
        name = name.ifBlank { plan.name },
        warmupSec = (warmupMin.toIntOrNull() ?: 0) * 60,
        runByDistance = runByDistance,
        runSec = (runSec.toIntOrNull() ?: 30).coerceAtLeast(10),
        runDistanceMeters = (runDistanceMeters.toIntOrNull() ?: 200).coerceAtLeast(50),
        walkSec = (walkSec.toIntOrNull() ?: 0).coerceAtLeast(0),
        repetitions = (reps.toIntOrNull() ?: 1).coerceAtLeast(1),
        cooldownSec = (cooldownMin.toIntOrNull() ?: 0) * 60,
        minTotalDurationSec = (minTotalMin.toIntOrNull() ?: 30) * 60,
        customRunBpmMin = customMinBpm.toIntOrNull(),
        customRunBpmMax = customMaxBpm.toIntOrNull()
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 680.dp),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.5.dp, CoachPalette.VoltGreen.copy(alpha = 0.45f)),
            colors = CardDefaults.cardColors(containerColor = CoachPalette.SurfaceDark)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 14.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "CONFIGURATION DE LA SÉANCE",
                            style = MaterialTheme.typography.labelMedium,
                            letterSpacing = 1.2.sp,
                            color = CoachPalette.VoltGreen,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Ordre chronologique de la séance",
                            style = MaterialTheme.typography.bodySmall,
                            color = CoachPalette.TextSecondary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Fermer")
                    }
                }

                // Scrollable chronological sections
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nom de la séance") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // 1. DÉBUT : MARCHE
                    EditSectionCard(
                        stepNumber = "1",
                        title = "DÉBUT · MARCHE",
                        subtitle = "Échauffement avant la course",
                        icon = Icons.AutoMirrored.Filled.DirectionsWalk,
                        tint = CoachPalette.AmberWarm
                    ) {
                        OutlinedTextField(
                            value = warmupMin,
                            onValueChange = { warmupMin = it.filter(Char::isDigit).take(3) },
                            label = { Text("Durée marche d'échauffement (min)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // 2. ALTERNANCE : OCCURRENCES COURSE / MARCHE ACTIVE
                    EditSectionCard(
                        stepNumber = "2",
                        title = "ALTERNANCE · OCCURRENCES",
                        subtitle = "Répétitions course puis marche active",
                        icon = Icons.Default.Repeat,
                        tint = CoachPalette.VoltGreen
                    ) {
                        OutlinedTextField(
                            value = reps,
                            onValueChange = { reps = it.filter(Char::isDigit).take(3) },
                            label = { Text("Nombre d'occurrences (×)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Toggle Course: Temps vs Distance
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!runByDistance) {
                                Button(
                                    onClick = { runByDistance = false },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) { Text("Temps (sec)", fontWeight = FontWeight.Bold) }
                                OutlinedButton(
                                    onClick = { runByDistance = true },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) { Text("Distance (m)") }
                            } else {
                                OutlinedButton(
                                    onClick = { runByDistance = false },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) { Text("Temps (sec)") }
                                Button(
                                    onClick = { runByDistance = true },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) { Text("Distance (m)", fontWeight = FontWeight.Bold) }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (runByDistance) {
                                OutlinedTextField(
                                    value = runDistanceMeters,
                                    onValueChange = { runDistanceMeters = it.filter(Char::isDigit).take(5) },
                                    label = { Text("Course (m)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f),
                                    singleLine = true
                                )
                            } else {
                                OutlinedTextField(
                                    value = runSec,
                                    onValueChange = { runSec = it.filter(Char::isDigit).take(4) },
                                    label = { Text("Course (sec)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f),
                                    singleLine = true
                                )
                            }
                            OutlinedTextField(
                                value = walkSec,
                                onValueChange = { walkSec = it.filter(Char::isDigit).take(4) },
                                label = { Text("Marche active (s)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                        }
                    }

                    // 3. FIN DE SÉANCE : MARCHE CALME
                    EditSectionCard(
                        stepNumber = "3",
                        title = "FIN DE SÉANCE · MARCHE CALME",
                        subtitle = "Retour au calme + durée minimale garantie",
                        icon = Icons.Default.SelfImprovement,
                        tint = CoachPalette.IndigoCalm
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = cooldownMin,
                                onValueChange = { cooldownMin = it.filter(Char::isDigit).take(3) },
                                label = { Text("Marche calme (m)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = minTotalMin,
                                onValueChange = { minTotalMin = it.filter(Char::isDigit).take(3) },
                                label = { Text("Durée min (min)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CoachPalette.IndigoCalm.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val autoInfo = if (draftPlan.extraWalkSec > 0) {
                                " · dont +${formatDurationShort(draftPlan.extraWalkSec)} de marche calme auto"
                            } else {
                                ""
                            }
                            Text(
                                text = "Total séance : ~${formatDurationShort(draftPlan.totalDurationSec)}$autoInfo",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = CoachPalette.IndigoCalm,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }

                    // 4. ZONE CARDIO CIBLE (OPTIONNEL)
                    EditSectionCard(
                        stepNumber = "4",
                        title = "ZONE CARDIO COURSE (OPTIONNEL)",
                        subtitle = "Vide = calcul automatique depuis tes réglages",
                        icon = Icons.Default.FavoriteBorder,
                        tint = CoachPalette.CrimsonPulse
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = customMinBpm,
                                onValueChange = { customMinBpm = it.filter(Char::isDigit).take(3) },
                                label = { Text("BPM min") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = customMaxBpm,
                                onValueChange = { customMaxBpm = it.filter(Char::isDigit).take(3) },
                                label = { Text("BPM max") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                        }
                    }
                }

                // Bottom action bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Annuler", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { onSave(draftPlan) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.3f).height(48.dp)
                    ) {
                        Text("ENREGISTRER", fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun EditSectionCard(
    stepNumber: String,
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
        color = CoachPalette.CardSurface
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(tint.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$stepNumber · $title",
                        style = MaterialTheme.typography.labelMedium,
                        letterSpacing = 0.9.sp,
                        color = tint,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = CoachPalette.TextSecondary
                    )
                }
            }
            content()
        }
    }
}
