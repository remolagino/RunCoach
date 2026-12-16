package com.fitbitruncoach.model

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class AppStateSnapshot(
    val settings: CoachSettings = CoachSettings(),
    val programs: List<TrainingProgram> = DefaultPrograms.create(),
    val selectedProgramId: String = "prog-0-to-5k",
    val selectedPlanId: String = "lvl-1",
    // Legacy field kept for seamless migration from v1.0/v1.1 saves
    val plans: List<WorkoutPlan>? = null
) {
    val activeProgram: TrainingProgram
        get() = programs.firstOrNull { it.id == selectedProgramId } ?: programs.first()

    val activePlan: WorkoutPlan
        get() {
            val program = activeProgram
            return program.plans.firstOrNull { it.id == selectedPlanId }
                ?: program.plans.firstOrNull()
                ?: DefaultPlans.create().first()
        }
}

class AppRepository(context: Context) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val storageFile = File(context.filesDir, "fitbit_run_coach_state.json")

    private val _state = MutableStateFlow(loadInitial())
    val state: StateFlow<AppStateSnapshot> = _state.asStateFlow()

    private fun loadInitial(): AppStateSnapshot {
        val loaded = runCatching {
            if (storageFile.exists()) {
                json.decodeFromString<AppStateSnapshot>(storageFile.readText())
            } else {
                AppStateSnapshot()
            }
        }.getOrElse { AppStateSnapshot() }

        return migrateIfNeeded(loaded)
    }

    private fun migrateIfNeeded(snapshot: AppStateSnapshot): AppStateSnapshot {
        val legacyPlans = snapshot.plans
        val hasRealPrograms = snapshot.programs.isNotEmpty()
        val base = if (legacyPlans != null && legacyPlans.isNotEmpty()) {
            val builtPrograms = DefaultPrograms.create(primaryPlans = legacyPlans)
            snapshot.copy(
                programs = builtPrograms,
                selectedProgramId = builtPrograms.first().id,
                selectedPlanId = legacyPlans.firstOrNull { it.id == snapshot.selectedPlanId }?.id
                    ?: legacyPlans.first().id,
                plans = null
            )
        } else if (!hasRealPrograms) {
            val fresh = DefaultPrograms.create()
            snapshot.copy(
                programs = fresh,
                selectedProgramId = fresh.first().id,
                selectedPlanId = fresh.first().plans.first().id,
                plans = null
            )
        } else {
            snapshot
        }

        // Rename any saved "Palier" labels to "Séance"
        var renamed = false
        val cleanedPrograms = base.programs.map { prog ->
            val newDesc = prog.description
                .replace("paliers progressifs", "séances progressives", ignoreCase = true)
                .replace("paliers", "séances", ignoreCase = true)
                .replace("palier", "séance", ignoreCase = true)
            val newPlans = prog.plans.map { plan ->
                val newName = plan.name
                    .replace("Palier ", "Séance ")
                    .replace("palier ", "séance ")
                if (newName != plan.name) renamed = true
                plan.copy(name = newName)
            }
            if (newDesc != prog.description) renamed = true
            prog.copy(description = newDesc, plans = newPlans)
        }

        val finalSnapshot = if (renamed) base.copy(programs = cleanedPrograms) else base
        if (finalSnapshot != snapshot) {
            runCatching { storageFile.writeText(json.encodeToString(finalSnapshot)) }
        }
        return finalSnapshot
    }

    private fun persist(snapshot: AppStateSnapshot) {
        _state.value = snapshot
        runCatching {
            storageFile.writeText(json.encodeToString(snapshot))
        }
    }

    fun updateSettings(transform: (CoachSettings) -> CoachSettings) {
        val current = _state.value
        persist(current.copy(settings = transform(current.settings)))
    }

    // --- Program CRUD ---

    fun selectProgram(programId: String) {
        val current = _state.value
        val target = current.programs.firstOrNull { it.id == programId } ?: return
        val firstPlanId = target.plans.firstOrNull()?.id ?: current.selectedPlanId
        persist(current.copy(selectedProgramId = target.id, selectedPlanId = firstPlanId))
    }

    fun createProgramFromScratch(name: String, description: String) {
        val current = _state.value
        val starterPlan = WorkoutPlan(
            id = UUID.randomUUID().toString(),
            name = "Séance 1 · 30s / 1min",
            level = 1,
            minTotalDurationSec = current.settings.defaultMinSessionMinutes * 60
        )
        val newProgram = TrainingProgram(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { "Mon programme" },
            description = description.ifBlank { "Programme personnalisé" },
            isBuiltIn = false,
            plans = listOf(starterPlan)
        )
        persist(
            current.copy(
                programs = current.programs + newProgram,
                selectedProgramId = newProgram.id,
                selectedPlanId = starterPlan.id
            )
        )
    }

    fun cloneProgram(source: TrainingProgram, newName: String) {
        val current = _state.value
        val clonedPlans = source.plans.map { plan ->
            plan.copy(id = UUID.randomUUID().toString(), completedCount = 0)
        }.ifEmpty {
            listOf(
                WorkoutPlan(
                    id = UUID.randomUUID().toString(),
                    name = "Séance 1",
                    level = 1,
                    minTotalDurationSec = current.settings.defaultMinSessionMinutes * 60
                )
            )
        }
        val cloned = TrainingProgram(
            id = UUID.randomUUID().toString(),
            name = newName.ifBlank { "${source.name} (copie)" },
            description = source.description,
            isBuiltIn = false,
            plans = clonedPlans
        )
        persist(
            current.copy(
                programs = current.programs + cloned,
                selectedProgramId = cloned.id,
                selectedPlanId = clonedPlans.first().id
            )
        )
    }

    fun renameProgram(programId: String, newName: String, newDescription: String) {
        val current = _state.value
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return
        val updated = current.programs.map { prog ->
            if (prog.id == programId) prog.copy(name = cleanName, description = newDescription.trim()) else prog
        }
        persist(current.copy(programs = updated))
    }

    fun deleteProgram(programId: String) {
        val current = _state.value
        if (current.programs.size <= 1) return
        val remaining = current.programs.filterNot { it.id == programId }
        val nextProgram = if (current.selectedProgramId == programId) remaining.first() else current.activeProgram
        val nextPlanId = nextProgram.plans.firstOrNull { it.id == current.selectedPlanId }?.id
            ?: nextProgram.plans.firstOrNull()?.id
            ?: ""
        persist(
            current.copy(
                programs = remaining,
                selectedProgramId = nextProgram.id,
                selectedPlanId = nextPlanId
            )
        )
    }

    // --- Plans inside a specific program ---

    private fun updateProgramPlans(
        programId: String,
        activateProgram: Boolean = false,
        transform: (List<WorkoutPlan>) -> Pair<List<WorkoutPlan>, String?>
    ) {
        val current = _state.value
        val target = current.programs.firstOrNull { it.id == programId } ?: return
        val (newPlans, preferredSelectedPlanId) = transform(target.plans)
        val updatedPrograms = current.programs.map { prog ->
            if (prog.id == target.id) prog.copy(plans = newPlans) else prog
        }
        val nextProgramId = if (activateProgram) target.id else current.selectedProgramId
        val nextPlanId = if (nextProgramId == target.id) {
            preferredSelectedPlanId
                ?: newPlans.firstOrNull { it.id == current.selectedPlanId }?.id
                ?: newPlans.firstOrNull()?.id
                ?: ""
        } else {
            current.selectedPlanId
        }
        persist(
            current.copy(
                programs = updatedPrograms,
                selectedProgramId = nextProgramId,
                selectedPlanId = nextPlanId
            )
        )
    }

    fun selectProgramAndPlan(programId: String, planId: String) {
        val current = _state.value
        val target = current.programs.firstOrNull { it.id == programId } ?: return
        if (target.plans.any { it.id == planId }) {
            persist(current.copy(selectedProgramId = target.id, selectedPlanId = planId))
        }
    }

    fun upsertPlan(programId: String, plan: WorkoutPlan) {
        updateProgramPlans(programId) { plans ->
            val idx = plans.indexOfFirst { it.id == plan.id }
            val updated = if (idx >= 0) {
                plans.toMutableList().apply { set(idx, plan) }
            } else {
                plans + plan
            }
            updated to plan.id
        }
    }

    fun duplicatePlan(programId: String, plan: WorkoutPlan) {
        updateProgramPlans(programId) { plans ->
            val nextLevel = (plans.maxOfOrNull { it.level } ?: 0) + 1
            val copy = plan.copy(
                id = UUID.randomUUID().toString(),
                name = "${plan.name} (copie)",
                level = nextLevel,
                completedCount = 0
            )
            (plans + copy) to copy.id
        }
    }

    fun deletePlan(programId: String, planId: String) {
        updateProgramPlans(programId) { plans ->
            if (plans.size <= 1) return@updateProgramPlans plans to null
            val remaining = plans.filterNot { it.id == planId }
            remaining to null
        }
    }

    fun markPlanCompleted(planId: String, advanceToNext: Boolean) {
        val current = _state.value
        updateProgramPlans(current.selectedProgramId, activateProgram = true) { plans ->
            val updated = plans.map {
                if (it.id == planId) it.copy(completedCount = it.completedCount + 1) else it
            }
            val idx = updated.indexOfFirst { it.id == planId }
            val nextId = if (advanceToNext && idx >= 0 && idx + 1 < updated.size) {
                updated[idx + 1].id
            } else {
                planId
            }
            updated to nextId
        }
    }
}
