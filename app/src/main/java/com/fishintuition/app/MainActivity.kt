package com.fishintuition.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.fishintuition.app.ui.NavigationDestination
import com.fishintuition.app.ui.NovaCastViewModel
import com.fishintuition.app.ui.components.AudibleVoiceResponseBanner
import com.fishintuition.app.ui.components.TopTacticalBar
import com.fishintuition.app.ui.dialogs.*
import com.fishintuition.app.ui.screens.*
import com.fishintuition.app.ui.theme.*

class MainActivity : ComponentActivity() {

    private val viewModel: NovaCastViewModel by viewModels()

    private val requestRecordAudioLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.startHandsFreeVoiceRecognition()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            MyApplicationTheme {
                NovaCastApp(
                    viewModel = viewModel,
                    onRequestRecordAudio = {
                        val hasPerm = ContextCompat.checkSelfPermission(
                            this,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasPerm) {
                            viewModel.startHandsFreeVoiceRecognition()
                        } else {
                            requestRecordAudioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun NovaCastApp(
    viewModel: NovaCastViewModel,
    onRequestRecordAudio: () -> Unit
) {
    // Navigation Compose: real back stack, system Back works on every screen.
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination?.route
        ?.let { route -> NavigationDestination.entries.firstOrNull { it.name == route } }
        ?: NavigationDestination.HOME_DASHBOARD
    val navigateTo: (NavigationDestination) -> Unit = { target ->
        navController.navigate(target.name) {
            // Home is the hub: Back from any screen returns there, like before.
            popUpTo(NavigationDestination.HOME_DASHBOARD.name) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val waterBody by viewModel.selectedWaterBody.collectAsStateWithLifecycle()
    val waterBodies by viewModel.waterBodies.collectAsStateWithLifecycle()
    val species by viewModel.selectedSpecies.collectAsStateWithLifecycle()
    val conditions by viewModel.conditions.collectAsStateWithLifecycle()
    val recommendation by viewModel.recommendation.collectAsStateWithLifecycle()
    val tackleItems by viewModel.allTackle.collectAsStateWithLifecycle(emptyList())
    val catches by viewModel.allCatches.collectAsStateWithLifecycle(emptyList())
    val gamePlans by viewModel.allGamePlans.collectAsStateWithLifecycle(emptyList())

    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val lastRecognizedVoiceQuery by viewModel.lastRecognizedVoiceQuery.collectAsStateWithLifecycle()
    val lastSpokenResponse by viewModel.lastSpokenResponse.collectAsStateWithLifecycle()
    val activeCadenceCoach by viewModel.activeCadenceCoach.collectAsStateWithLifecycle()

    // Dialog state
    val showSpeciesPicker by viewModel.showSpeciesPicker.collectAsStateWithLifecycle()
    val showConditionsEditor by viewModel.showConditionsEditor.collectAsStateWithLifecycle()
    val showAddTackleDialog by viewModel.showAddTackleDialog.collectAsStateWithLifecycle()
    val showLogCatchDialog by viewModel.showLogCatchDialog.collectAsStateWithLifecycle()
    val showCreatePlanDialog by viewModel.showCreatePlanDialog.collectAsStateWithLifecycle()
    val showAddWaterDialog by viewModel.showAddWaterDialog.collectAsStateWithLifecycle()
    val showVoiceSettingsDialog by viewModel.showVoiceSettingsDialog.collectAsStateWithLifecycle()
    val customVoiceTriggers by viewModel.customVoiceTriggers.collectAsStateWithLifecycle()
    val searchArea by viewModel.searchArea.collectAsStateWithLifecycle()
    val locating by viewModel.locating.collectAsStateWithLifecycle()
    val locationMessage by viewModel.locationMessage.collectAsStateWithLifecycle()
    val weather by viewModel.weather.collectAsStateWithLifecycle()
    val skyToday by viewModel.skyToday.collectAsStateWithLifecycle()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = NcBg,
        topBar = {
            TopTacticalBar(
                currentDestination = destination,
                waterBody = waterBody,
                species = species,
                conditions = conditions,
                isSpeaking = isSpeaking,
                isListening = isListening,
                onHomeClick = { navigateTo(NavigationDestination.HOME_DASHBOARD) },
                onWaterClick = { navigateTo(NavigationDestination.RECON) },
                onSpeciesClick = { viewModel.setShowSpeciesPicker(true) },
                onConditionsClick = { viewModel.setShowConditionsEditor(true) },
                onVoiceClick = {
                    navigateTo(NavigationDestination.HANDS_FREE_AI)
                    onRequestRecordAudio()
                },
                onStopSpeaking = { viewModel.stopSpeaking() }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = NcCard,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 8.dp,
                windowInsets = WindowInsets.navigationBars
            ) {
                // Navigation items corresponding to the core 6-tile journey
                NavigationBarItem(
                    selected = destination == NavigationDestination.HOME_DASHBOARD,
                    onClick = { navigateTo(NavigationDestination.HOME_DASHBOARD) },
                    icon = { Icon(Icons.Default.Dashboard, contentDescription = "Dashboard") },
                    label = { Text("Home", fontSize = 10.sp, fontWeight = if (destination == NavigationDestination.HOME_DASHBOARD) FontWeight.Bold else FontWeight.Normal) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = NcBg,
                        indicatorColor = NcLime,
                        selectedTextColor = NcLime,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )

                NavigationBarItem(
                    selected = destination == NavigationDestination.RECON,
                    onClick = { navigateTo(NavigationDestination.RECON) },
                    icon = { Icon(Icons.Default.Explore, contentDescription = "Recon") },
                    label = { Text("Recon", fontSize = 10.sp, fontWeight = if (destination == NavigationDestination.RECON) FontWeight.Bold else FontWeight.Normal) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = NcBg,
                        indicatorColor = NcLime,
                        selectedTextColor = NcLime,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )

                NavigationBarItem(
                    selected = destination == NavigationDestination.GAME_PLAN,
                    onClick = { navigateTo(NavigationDestination.GAME_PLAN) },
                    icon = { Icon(Icons.Default.Assignment, contentDescription = "Plan") },
                    label = { Text("Plan", fontSize = 10.sp, fontWeight = if (destination == NavigationDestination.GAME_PLAN) FontWeight.Bold else FontWeight.Normal) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = NcBg,
                        indicatorColor = NcLime,
                        selectedTextColor = NcLime,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )

                NavigationBarItem(
                    selected = destination == NavigationDestination.ON_THE_BANK,
                    onClick = { navigateTo(NavigationDestination.ON_THE_BANK) },
                    icon = { Icon(Icons.Default.RecordVoiceOver, contentDescription = "On the Bank") },
                    label = { Text("Bank", fontSize = 10.sp, fontWeight = if (destination == NavigationDestination.ON_THE_BANK) FontWeight.Bold else FontWeight.Normal) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = NcBg,
                        indicatorColor = NcLime,
                        selectedTextColor = NcLime,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )

                NavigationBarItem(
                    selected = destination == NavigationDestination.TACKLEBOX,
                    onClick = { navigateTo(NavigationDestination.TACKLEBOX) },
                    icon = { Icon(Icons.Default.Inventory2, contentDescription = "Tacklebox") },
                    label = { Text("Tackle", fontSize = 10.sp, fontWeight = if (destination == NavigationDestination.TACKLEBOX) FontWeight.Bold else FontWeight.Normal) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = NcBg,
                        indicatorColor = NcLime,
                        selectedTextColor = NcLime,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )

                NavigationBarItem(
                    selected = destination == NavigationDestination.LEARN_AND_FUN,
                    onClick = { navigateTo(NavigationDestination.LEARN_AND_FUN) },
                    icon = { Icon(Icons.Default.School, contentDescription = "Learn") },
                    label = { Text("Learn", fontSize = 10.sp, fontWeight = if (destination == NavigationDestination.LEARN_AND_FUN) FontWeight.Bold else FontWeight.Normal) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = NcBg,
                        indicatorColor = NcLime,
                        selectedTextColor = NcLime,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Audible Voice Response Display if active
            AudibleVoiceResponseBanner(
                text = lastSpokenResponse,
                isSpeaking = isSpeaking,
                onDismiss = { viewModel.stopSpeaking() }
            )

            NavHost(
                navController = navController,
                startDestination = NavigationDestination.HOME_DASHBOARD.name,
                modifier = Modifier.weight(1f)
            ) {
                composable(NavigationDestination.HOME_DASHBOARD.name) {
                    val todaysWater by viewModel.todaysWater.collectAsStateWithLifecycle()
                    HomeDashboardScreen(
                        onNavigate = { dest -> navigateTo(dest) },
                        todaysWaterName = todaysWater?.name,
                        onResumeTodaysWater = {
                            viewModel.resumeTodaysWater()
                            navigateTo(NavigationDestination.ON_THE_BANK)
                        },
                        onNotToday = { viewModel.clearTodaysWater() }
                    )
                }

                composable(NavigationDestination.RECON.name) {
                    val reconUi by viewModel.reconUi.collectAsStateWithLifecycle()
                    val savedSpots by viewModel.savedSpots.collectAsStateWithLifecycle()
                    ReconMapScreen(
                        recon = reconUi,
                        searchArea = searchArea,
                        origin = viewModel.origin(),
                        savedSpots = savedSpots,
                        locating = locating,
                        locationMessage = locationMessage,
                        hasLocationPermission = { viewModel.hasLocationPermission() },
                        onUseMyLocation = { viewModel.useMyLocation() },
                        onSearchPlace = { q -> viewModel.searchPlace(q) },
                        onRetry = { viewModel.searchWater(force = true) },
                        onSelect = { id -> viewModel.selectWater(id) },
                        onPick = { at -> viewModel.pickOnMap(at) },
                        onOpenSpot = { s -> viewModel.openSpot(s) },
                        onSave = { w -> viewModel.saveSpot(w) },
                        onRemoveSpot = { id -> viewModel.removeSpot(id) },
                        onSetNote = { id, note -> viewModel.setSpotNote(id, note) },
                        directionsUrl = { w -> viewModel.directionsUrl(w) },
                        onFishHere = { w ->
                            viewModel.fishHere(w)
                            navigateTo(NavigationDestination.ON_THE_BANK)
                        },
                        onGamePlan = { w ->
                            viewModel.fishHere(w)
                            navigateTo(NavigationDestination.GAME_PLAN)
                        },
                        onViewportChanged = { southwest, northeast -> viewModel.searchMapViewport(southwest, northeast) },
                        onAddCustomWater = { viewModel.setShowAddWaterDialog(true) }
                    )
                }

                composable(NavigationDestination.GAME_PLAN.name) {
                    IntelligenceScreen(
                        species = species,
                        conditions = conditions,
                        recommendation = recommendation,
                        onSpeciesClick = { viewModel.setShowSpeciesPicker(true) },
                        onConditionsClick = { viewModel.setShowConditionsEditor(true) },
                        onAskAudioCoach = { command -> viewModel.triggerVoiceCommand(command) },
                        onNavigateToTackleBox = { navigateTo(NavigationDestination.TACKLEBOX) },
                        onSelectSpecies = { s -> viewModel.selectSpecies(s) }
                    )
                }

                composable(NavigationDestination.ON_THE_BANK.name) {
                    OnTheBankScreen(
                        waterBody = waterBody,
                        species = species,
                        conditions = conditions,
                        recommendation = recommendation,
                        tackleBoxCount = tackleItems.size,
                        isSpeaking = isSpeaking,
                        isListening = isListening,
                        activeCadenceCoach = activeCadenceCoach,
                        lastRecognizedQuery = lastRecognizedVoiceQuery,
                        lastSpokenResponse = lastSpokenResponse,
                        adaptations = viewModel.getTacticalAdaptations(),
                        onVoiceCommand = { cmd -> viewModel.triggerVoiceCommand(cmd) },
                        onStartHandsFreeListening = { onRequestRecordAudio() },
                        onStopSpeaking = { viewModel.stopSpeaking() },
                        onNavigateToGamePlan = { navigateTo(NavigationDestination.GAME_PLAN) },
                        onLogCatchClick = { viewModel.setShowLogCatchDialog(true) },
                        onOpenHandsFreeAi = { navigateTo(NavigationDestination.HANDS_FREE_AI) },
                        allWaterBodies = waterBodies,
                        onSelectWaterBody = { w -> viewModel.selectWaterBody(w) },
                        onUpdateClarity = { c -> viewModel.updateClarity(c) },
                        customTriggers = customVoiceTriggers,
                        onOpenVoiceSettings = { viewModel.setShowVoiceSettingsDialog(true) },
                        weather = weather,
                        skyToday = skyToday,
                        hasSearchArea = searchArea != null,
                        hasLocationPermission = { viewModel.hasLocationPermission() },
                        onGetWeather = { viewModel.refreshWeather() },
                        onUseMyLocation = { viewModel.useMyLocation() },
                        onUseWaterEstimate = { viewModel.useWaterTempEstimate() }
                    )
                }

                composable(NavigationDestination.HANDS_FREE_AI.name) {
                    HandsFreeAiScreen(
                        waterBody = waterBody,
                        species = species,
                        conditions = conditions,
                        recommendation = recommendation,
                        tackleBoxCount = tackleItems.size,
                        isSpeaking = isSpeaking,
                        isListening = isListening,
                        activeCadenceCoach = activeCadenceCoach,
                        lastRecognizedQuery = lastRecognizedVoiceQuery,
                        lastSpokenResponse = lastSpokenResponse,
                        onVoiceCommand = { cmd -> viewModel.triggerVoiceCommand(cmd) },
                        onStartHandsFreeListening = { onRequestRecordAudio() },
                        onStopSpeaking = { viewModel.stopSpeaking() },
                        onLogCatchClick = { viewModel.setShowLogCatchDialog(true) },
                        onNavigateToBank = { navigateTo(NavigationDestination.ON_THE_BANK) },
                        customTriggers = customVoiceTriggers,
                        onOpenVoiceSettings = { viewModel.setShowVoiceSettingsDialog(true) }
                    )
                }

                composable(NavigationDestination.TACKLEBOX.name) {
                    TackleboxScreen(
                        tackleItems = tackleItems,
                        species = species,
                        conditions = conditions,
                        onAddTackleClick = { viewModel.setShowAddTackleDialog(true) },
                        onToggleFavorite = { item -> viewModel.toggleTackleFavorite(item) },
                        onDeleteTackle = { item -> viewModel.deleteTackleItem(item) }
                    )
                }

                composable(NavigationDestination.LEARN_AND_FUN.name) {
                    LearnAndFunScreen(
                        onBack = { navigateTo(NavigationDestination.HOME_DASHBOARD) }
                    )
                }

                composable(NavigationDestination.WALMART_RUN.name) {
                    WalmartRunScreen(
                        onBack = { navigateTo(NavigationDestination.HOME_DASHBOARD) },
                        onAddToTackleBox = { item ->
                            viewModel.addTackleItem(
                                name = item.name,
                                category = item.category,
                                brand = item.recommendedBrand,
                                color = "Standard / Natural",
                                weight = "Standard",
                                targetSpecies = "All Gamefish",
                                clarity = "Any",
                                depth = "All Column",
                                style = "Standard",
                                notes = "Added from Walmart Run: ${item.whyNeeded}"
                            )
                        }
                    )
                }

                composable(NavigationDestination.CATCH_LOG.name) {
                    CatchLogScreen(
                        catches = catches,
                        onLogCatchClick = { viewModel.setShowLogCatchDialog(true) },
                        onDeleteCatch = { catchLog -> viewModel.deleteCatch(catchLog) }
                    )
                }
            }
        }
    }

    // Modal Dialogs
    if (showSpeciesPicker) {
        SpeciesPickerDialog(
            currentSpecies = species,
            onSpeciesSelected = { newSpecies -> viewModel.selectSpecies(newSpecies) },
            onDismiss = { viewModel.setShowSpeciesPicker(false) }
        )
    }

    if (showConditionsEditor) {
        ConditionsEditorDialog(
            initialConditions = conditions,
            onSave = { newCond -> viewModel.updateConditions(newCond) },
            onDismiss = { viewModel.setShowConditionsEditor(false) }
        )
    }

    if (showAddTackleDialog) {
        AddTackleDialog(
            onAdd = { name, category, brand, color, weight, sp, clarity, depth, style, notes ->
                viewModel.addTackleItem(name, category, brand, color, weight, sp, clarity, depth, style, notes)
            },
            onDismiss = { viewModel.setShowAddTackleDialog(false) }
        )
    }

    if (showLogCatchDialog) {
        LogCatchDialog(
            currentSpeciesName = species.commonName,
            currentWaterName = waterBody.name,
            currentTemp = conditions.waterTempF,
            currentBarometer = conditions.barometerInHg,
            onSaveCatch = { sp, weight, len, lure, color, water, notes ->
                viewModel.logCatch(sp, weight, len, lure, color, water, notes)
            },
            onDismiss = { viewModel.setShowLogCatchDialog(false) }
        )
    }

    if (showCreatePlanDialog) {
        CreatePlanDialog(
            currentWaterName = waterBody.name,
            currentSpeciesName = species.commonName,
            onSave = { title, water, sp, date, planA, planB, planC, rigging, window, notes ->
                viewModel.saveGamePlan(title, water, sp, date, planA, planB, planC, rigging, window, notes)
            },
            onDismiss = { viewModel.setShowCreatePlanDialog(false) }
        )
    }

    if (showAddWaterDialog) {
        AddWaterDialog(
            onAddWater = { name, location, cat, area, depth, spIds, struct, access, desc ->
                viewModel.addCustomWaterBody(name, location, cat, area, depth, spIds, struct, access, desc)
            },
            onDismiss = { viewModel.setShowAddWaterDialog(false) }
        )
    }

    if (showVoiceSettingsDialog) {
        VoiceCommandsCustomizerDialog(
            triggers = customVoiceTriggers,
            onAddPhrase = { intent, phrase -> viewModel.addCustomVoicePhrase(intent, phrase) },
            onRemovePhrase = { intent, phrase -> viewModel.removeCustomVoicePhrase(intent, phrase) },
            onSetPrimaryPhrase = { intent, phrase -> viewModel.setPrimaryVoicePhrase(intent, phrase) },
            onResetDefaults = { viewModel.resetVoiceTriggersToDefaults() },
            onDismiss = { viewModel.setShowVoiceSettingsDialog(false) }
        )
    }
}
