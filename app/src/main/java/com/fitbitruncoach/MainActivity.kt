package com.fitbitruncoach

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.fitbitruncoach.model.AppRepository
import com.fitbitruncoach.service.BleConnectionState
import com.fitbitruncoach.service.WorkoutForegroundService
import com.fitbitruncoach.service.WorkoutSessionState
import com.fitbitruncoach.ui.BoldCoachColorScheme
import com.fitbitruncoach.ui.CoachPalette
import com.fitbitruncoach.ui.CoachSplashScreen
import com.fitbitruncoach.ui.PlansScreen
import com.fitbitruncoach.ui.SettingsScreen
import com.fitbitruncoach.ui.WorkoutScreen

class MainActivity : ComponentActivity() {

    private lateinit var repository: AppRepository
    private var workoutService by mutableStateOf<WorkoutForegroundService?>(null)
    private var isBound = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? WorkoutForegroundService.LocalBinder ?: return
            val boundService = binder.getService()
            boundService.updateSettings(repository.state.value.settings)
            boundService.refreshVoices()
            workoutService = boundService
            isBound = true
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            workoutService = null
            isBound = false
        }
    }

    override fun onResume() {
        super.onResume()
        workoutService?.refreshVoices()
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Permissions handled gracefully by BLE/Notification calls */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = AppRepository(applicationContext)
        requestRuntimePermissions()

        val intent = Intent(this, WorkoutForegroundService::class.java)
        startService(intent)
        bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)

        setContent {
            MaterialTheme(colorScheme = BoldCoachColorScheme) {
                var showSplash by rememberSaveable { mutableStateOf(true) }
                Box(modifier = Modifier.fillMaxSize()) {
                    FitbitRunCoachApp(
                        repository = repository,
                        service = workoutService
                    )
                    AnimatedVisibility(
                        visible = showSplash,
                        exit = fadeOut(animationSpec = tween(durationMillis = 380))
                    ) {
                        CoachSplashScreen(onFinished = { showSplash = false })
                    }
                }
            }
        }
    }

    private fun requestRuntimePermissions() {
        val permissions = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions += Manifest.permission.BLUETOOTH_SCAN
            permissions += Manifest.permission.BLUETOOTH_CONNECT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions += Manifest.permission.POST_NOTIFICATIONS
        }
        if (permissions.isNotEmpty()) {
            permissionLauncher.launch(permissions.toTypedArray())
        }
    }

    override fun onDestroy() {
        if (isBound) {
            unbindService(serviceConnection)
            isBound = false
        }
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FitbitRunCoachApp(
    repository: AppRepository,
    service: WorkoutForegroundService?
) {
    val appState by repository.state.collectAsState()
    val sessionState by (service?.sessionState?.collectAsState() ?: remember { mutableStateOf(WorkoutSessionState()) })
    val bleState by (service?.bleManager?.connectionState?.collectAsState() ?: remember { mutableStateOf<BleConnectionState>(BleConnectionState.Disconnected) })
    val discoveredDevices by (service?.bleManager?.discoveredDevices?.collectAsState() ?: remember { mutableStateOf(emptyList()) })
    val availableVoices by (service?.availableFrenchVoices?.collectAsState() ?: remember { mutableStateOf(emptyList()) })
    val activeVoiceLabel by (service?.activeVoiceLabel?.collectAsState() ?: remember { mutableStateOf("Automatique (meilleure voix FR)") })

    val activeProgram = appState.activeProgram
    val selectedPlan = appState.activePlan
    var selectedTab by remember { mutableIntStateOf(0) }

    Scaffold(
        containerColor = CoachPalette.ObsidianBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = CoachPalette.ObsidianBg,
                    titleContentColor = CoachPalette.TextPrimary
                ),
                title = {
                    Text(
                        text = "FITBIT RUN COACH",
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.4.sp,
                        fontSize = 18.sp
                    )
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = CoachPalette.SurfaceDark) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.AutoMirrored.Filled.DirectionsRun, contentDescription = null) },
                    label = { Text("Séance", fontWeight = FontWeight.Bold) }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = null) },
                    label = { Text("Programme", fontWeight = FontWeight.Bold) }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Réglages", fontWeight = FontWeight.Bold) }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                0 -> WorkoutScreen(
                    programName = activeProgram.name,
                    selectedPlan = selectedPlan,
                    settings = appState.settings,
                    sessionState = sessionState,
                    bleState = bleState,
                    discoveredDevices = discoveredDevices,
                    onStartScan = { service?.bleManager?.startScan() },
                    onConnectDevice = { device -> service?.bleManager?.connect(device.address, device.name) },
                    onDisconnectBle = { service?.bleManager?.disconnect() },
                    onSimulatedBpmChange = { bpm -> service?.bleManager?.setSimulatedBpm(bpm) },
                    onAddSimulatedDistance = { meters -> service?.addSimulatedDistance(meters) },
                    onStartWorkout = { service?.startWorkout(selectedPlan, appState.settings) },
                    onTogglePause = { service?.togglePause() },
                    onStopWorkout = { service?.stopWorkout() },
                    onCompleteAndAdvance = { advance ->
                        repository.markPlanCompleted(selectedPlan.id, advance)
                        service?.stopWorkout()
                    }
                )
                1 -> PlansScreen(
                    programs = appState.programs,
                    activeProgramId = activeProgram.id,
                    selectedPlanId = selectedPlan.id,
                    settings = appState.settings,
                    onSelectProgram = { repository.selectProgram(it) },
                    onCreateProgram = { name, desc -> repository.createProgramFromScratch(name, desc) },
                    onCloneProgram = { source, newName -> repository.cloneProgram(source, newName) },
                    onRenameProgram = { id, name, desc -> repository.renameProgram(id, name, desc) },
                    onDeleteProgram = { repository.deleteProgram(it) },
                    onSelectProgramAndPlan = { progId, planId -> repository.selectProgramAndPlan(progId, planId) },
                    onSavePlan = { progId, plan -> repository.upsertPlan(progId, plan) },
                    onDuplicatePlan = { progId, plan -> repository.duplicatePlan(progId, plan) },
                    onDeletePlan = { progId, planId -> repository.deletePlan(progId, planId) }
                )
                2 -> SettingsScreen(
                    settings = appState.settings,
                    availableVoices = availableVoices,
                    activeVoiceLabel = activeVoiceLabel,
                    onUpdateSettings = { transform ->
                        repository.updateSettings(transform)
                        service?.updateSettings(repository.state.value.settings)
                    },
                    onTestVoice = {
                        service?.testVoice(appState.settings)
                    },
                    onRefreshVoices = {
                        service?.refreshVoices()
                    }
                )
            }
        }
    }
}
