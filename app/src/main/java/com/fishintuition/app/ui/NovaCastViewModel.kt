package com.fishintuition.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fishintuition.app.data.db.NovaCastDatabase
import com.fishintuition.app.data.local.VoiceCommandPreferences
import com.fishintuition.core.model.*
import com.fishintuition.app.data.repository.NovaCastRepository
import com.fishintuition.app.voice.VoiceAssistantManager
import com.fishintuition.app.data.location.DeviceLocation
import com.fishintuition.app.data.location.LocationFix
import com.fishintuition.app.data.location.LocationResult
import com.fishintuition.app.data.location.PlaceSearch
import com.fishintuition.app.data.weather.OkHttpGet
import com.fishintuition.core.conditions.Astro
import com.fishintuition.core.conditions.DaySlots
import com.fishintuition.core.conditions.MoonInfo
import com.fishintuition.core.conditions.SeasonGuide
import com.fishintuition.core.conditions.SeasonNow
import com.fishintuition.core.conditions.WeatherReading
import com.fishintuition.core.conditions.WeatherResult
import com.fishintuition.core.conditions.WeatherService
import com.fishintuition.core.engine.UserLocationAnchor
import com.fishintuition.app.data.db.SavedSpot
import com.fishintuition.app.data.water.ReconRepository
import com.fishintuition.app.data.water.SearchOutcome
import com.fishintuition.app.data.water.TodaysWater
import com.fishintuition.app.data.water.TodaysWaterStore
import com.fishintuition.app.data.water.WaterSearch
import com.fishintuition.app.data.water.toWaterBody
import com.fishintuition.core.water.AccessInfo
import com.fishintuition.core.water.FoundWater
import com.fishintuition.core.water.Geo
import com.fishintuition.core.water.LatLng
import com.fishintuition.core.water.WaterKind
import com.fishintuition.core.water.WaterSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.TimeZone

enum class NavigationTab(val label: String) {
    INTELLIGENCE("Intelligence"),
    ON_THE_BANK("On the Bank"),
    DISCOVERY("Discovery"),
    TACKLE_BOX("Tackle Box"),
    GAME_PLAN("Game Plan"),
    CATCH_LOG("Catch Log")
}

/** Where the angler is searching from: their phone's position, or a place they typed. */
data class SearchArea(
    val anchor: UserLocationAnchor,
    /** Set only when [anchor] came from the phone's location. */
    val fix: LocationFix? = null
)

/** Sun, moon and season for the search area, computed on the phone. */
data class SkyToday(
    val slots: DaySlots,
    val moon: MoonInfo,
    val season: SeasonNow,
    val zone: TimeZone
)

/** Everything the Recon map shows. */
data class ReconUi(
    val loading: Boolean = false,
    val search: WaterSearch? = null,
    val error: String? = null,
    /** Public-land answer per water id. Missing = not checked yet; null value = the check failed. */
    val access: Map<String, AccessInfo?> = emptyMap(),
    /** Water ids still waiting on the slower OpenStreetMap check (piers, ramps). */
    val osmPending: Set<String> = emptySet(),
    /** "off Durango Ct, Fenton" for unnamed water, by id. */
    val streets: Map<String, String> = emptyMap(),
    val selectedId: String? = null,
    /** A spot the angler long-pressed on the map. */
    val picked: FoundWater? = null
) {
    fun water(id: String?): FoundWater? = when {
        id == null -> null
        picked?.id == id -> picked
        else -> search?.waters?.firstOrNull { it.id == id }
    }?.let { w -> streets[w.id]?.let { w.copy(streetLabel = it) } ?: w }

    val selected: FoundWater? get() = water(selectedId)
}

sealed class WeatherUi {
    object Idle : WeatherUi()
    object Loading : WeatherUi()
    data class Ready(val reading: WeatherReading, val fetchedAtMs: Long) : WeatherUi()
    data class Failed(val message: String) : WeatherUi()
}

class NovaCastViewModel(application: Application) : AndroidViewModel(application) {

    private val database = NovaCastDatabase.getDatabase(application)
    val repository = NovaCastRepository(database)
    val voiceAssistant = VoiceAssistantManager(application)
    private val voicePreferences = VoiceCommandPreferences(application)

    // Customizable Voice Commands
    val customVoiceTriggers: StateFlow<List<CustomVoiceTrigger>> = voicePreferences.triggersFlow

    // Repository Flows exposed
    val waterBodies = repository.waterBodies
    val selectedWaterBody = repository.selectedWaterBody
    val selectedSpecies = repository.selectedSpecies
    val conditions = repository.conditions
    val allTackle = repository.allTackle
    val allCatches = repository.allCatches
    val allGamePlans = repository.allGamePlans
    val recommendation = repository.currentRecommendation.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        null
    )

    // ---------------------------------------------------------------
    // Location and live conditions (Phase 3)
    // ---------------------------------------------------------------
    private val _searchArea = MutableStateFlow<SearchArea?>(null)
    val searchArea: StateFlow<SearchArea?> = _searchArea.asStateFlow()

    private val _locating = MutableStateFlow(false)
    val locating: StateFlow<Boolean> = _locating.asStateFlow()

    /** Plain-words problem with location or place search, shown under the search box. */
    private val _locationMessage = MutableStateFlow<String?>(null)
    val locationMessage: StateFlow<String?> = _locationMessage.asStateFlow()

    private val _weather = MutableStateFlow<WeatherUi>(WeatherUi.Idle)
    val weather: StateFlow<WeatherUi> = _weather.asStateFlow()

    private val _skyToday = MutableStateFlow<SkyToday?>(null)
    val skyToday: StateFlow<SkyToday?> = _skyToday.asStateFlow()

    private val weatherService = WeatherService(OkHttpGet())

    // ---------------------------------------------------------------
    // Real water (Phase 4)
    // ---------------------------------------------------------------
    private val recon = ReconRepository(application)
    private val todaysStore = TodaysWaterStore(application)
    private val _recon = MutableStateFlow(ReconUi())
    val reconUi: StateFlow<ReconUi> = _recon.asStateFlow()
    val savedSpots: StateFlow<List<SavedSpot>> = database.savedSpotDao().all()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val _todaysWater = MutableStateFlow(todaysStore.get())
    val todaysWater: StateFlow<TodaysWater?> = _todaysWater.asStateFlow()
    private var searchJob: Job? = null
    private var enrichJob: Job? = null

    init {
        // Android may close the app while the angler is in Google Maps: come back to the same water.
        if (_todaysWater.value != null) resumeTodaysWater()
    }

    /** Where distances and Directions are measured from: the phone if known, else the searched place. */
    fun origin(): LatLng? = _searchArea.value?.let { a -> a.fix?.let { LatLng(it.lat, it.lng) } ?: LatLng(a.anchor.lat, a.anchor.lng) }

    fun searchWater(force: Boolean = false) {
        val a = _searchArea.value?.anchor ?: return
        val at = LatLng(a.lat, a.lng)
        searchJob?.cancel(); enrichJob?.cancel()
        searchJob = viewModelScope.launch {
            _recon.value = _recon.value.copy(loading = true, error = null, selectedId = null)
            when (val r = recon.search(at, force)) {
                is SearchOutcome.Found -> {
                    _recon.value = _recon.value.copy(loading = false, search = r.search)
                    enrich(r.search)
                }
                is SearchOutcome.Failed -> _recon.value = _recon.value.copy(loading = false, error = r.message)
            }
        }
    }

    private var lastViewportCenter: LatLng? = null

    /** Called only after a completed user map-pan gesture, never during the drag itself. */
    fun searchMapViewport(southwest: LatLng, northeast: LatLng) {
        val center = LatLng(
            (southwest.lat + northeast.lat) / 2.0,
            (southwest.lon + northeast.lon) / 2.0
        )
        val previous = lastViewportCenter
        if (previous != null && com.fishintuition.core.water.Geo.miles(previous, center) < 1.5) return
        lastViewportCenter = center
        searchJob?.cancel()
        enrichJob?.cancel()
        searchJob = viewModelScope.launch {
            _recon.value = _recon.value.copy(loading = true, error = null, selectedId = null)
            when (val result = recon.searchViewport(southwest, northeast)) {
                is SearchOutcome.Found -> {
                    _recon.value = _recon.value.copy(loading = false, search = result.search)
                    enrich(result.search)
                }
                is SearchOutcome.Failed -> {
                    _recon.value = _recon.value.copy(loading = false, error = result.message)
                }
            }
        }
    }

    /** Public land for the nearest 25 waters and street labels for the nearest 15 unnamed ones, in the background. */
    private fun enrich(search: WaterSearch) {
        enrichJob = viewModelScope.launch {
            val near = search.waters.take(25)
            near.chunked(4).forEach { group ->
                val answers = group.map { w -> w.id to async { recon.publicLand(w) } }
                    .map { (id, d) -> id to d.await() }
                _recon.value = _recon.value.copy(access = _recon.value.access + answers)
            }
            search.waters.filter { it.name == null && !it.kind.isStream }.take(15).forEach { w ->
                if (_recon.value.streets[w.id] == null) {
                    recon.streetLabel(w.center)?.let { _recon.value = _recon.value.copy(streets = _recon.value.streets + (w.id to it)) }
                }
            }
        }
    }

    fun selectWater(id: String?) {
        _recon.value = _recon.value.copy(selectedId = id)
        val w = _recon.value.water(id) ?: return
        viewModelScope.launch {
            if (!_recon.value.access.containsKey(w.id)) {
                val pad = recon.publicLand(w)
                _recon.value = _recon.value.copy(access = _recon.value.access + (w.id to pad))
            }
            if (w.name == null && _recon.value.streets[w.id] == null) {
                recon.streetLabel(w.center)?.let { _recon.value = _recon.value.copy(streets = _recon.value.streets + (w.id to it)) }
            }
        }
        viewModelScope.launch {
            _recon.value = _recon.value.copy(osmPending = _recon.value.osmPending + w.id)
            val osm = recon.osmAccess(w)
            val cur = _recon.value.access[w.id]
            val merged = when {
                cur != null -> cur.merge(osm)
                osm != null -> osm
                else -> null
            }
            _recon.value = _recon.value.copy(
                osmPending = _recon.value.osmPending - w.id,
                access = if (merged != null) _recon.value.access + (w.id to merged) else _recon.value.access
            )
        }
    }

    /** Long-press on the map: water the databases don't have. */
    fun pickOnMap(at: LatLng) {
        val w = ReconRepository.picked(at)
        _recon.value = _recon.value.copy(picked = w)
        selectWater(w.id)
    }

    fun openSpot(s: SavedSpot) {
        val inSearch = _recon.value.search?.waters?.any { it.id == s.id } == true
        if (!inSearch) _recon.value = _recon.value.copy(picked = spotAsWater(s))
        selectWater(s.id)
    }

    fun saveSpot(w: FoundWater) = viewModelScope.launch {
        database.savedSpotDao().save(
            SavedSpot(w.id, w.displayName, w.kind.name, w.center.lat, w.center.lon, w.acres, w.source.label)
        )
    }

    fun removeSpot(id: String) = viewModelScope.launch { database.savedSpotDao().remove(id) }

    fun setSpotNote(id: String, note: String) = viewModelScope.launch { database.savedSpotDao().setNote(id, note) }

    /** A saved spot as a map water (no outline is stored, just the point). */
    fun spotAsWater(s: SavedSpot): FoundWater = FoundWater(
        id = s.id, kind = runCatching { WaterKind.valueOf(s.kind) }.getOrDefault(WaterKind.POND),
        center = LatLng(s.lat, s.lon), source = WaterSource.PICKED, name = s.name,
        nameSource = com.fishintuition.core.water.NameSource.OFFICIAL, acres = s.acres
    )

    private fun rememberToday(w: FoundWater) {
        val t = TodaysWater(w.id, w.displayName, w.kind.name, w.center.lat, w.center.lon, w.acres, w.source.label, System.currentTimeMillis())
        todaysStore.set(t); _todaysWater.value = t
    }

    /** Google Maps link to the nearest shore point, and remembers today's water. */
    fun directionsUrl(w: FoundWater): String {
        rememberToday(w)
        val t = w.shoreTarget(origin())
        return "https://www.google.com/maps/dir/?api=1&destination=${"%.6f".format(java.util.Locale.US, t.lat)},${"%.6f".format(java.util.Locale.US, t.lon)}&travelmode=driving"
    }

    /** Make this the water the rest of the app (Cast, plans, coach) works with. */
    fun fishHere(w: FoundWater) {
        rememberToday(w)
        repository.selectWaterBody(w.toWaterBody(_recon.value.access[w.id]))
        if (_searchArea.value == null || origin()?.let { com.fishintuition.core.water.Geo.miles(it, w.center) > 1.0 } == true) {
            setArea(SearchArea(UserLocationAnchor(w.displayName, w.center.lat, w.center.lon), _searchArea.value?.fix))
        }
    }

    fun resumeTodaysWater() {
        val t = _todaysWater.value ?: return
        repository.selectWaterBody(todaysAsWater(t).toWaterBody(null))
    }

    fun clearTodaysWater() { todaysStore.clear(); _todaysWater.value = null }

    private fun todaysAsWater(t: TodaysWater) = FoundWater(
        id = t.id, kind = runCatching { WaterKind.valueOf(t.kind) }.getOrDefault(WaterKind.POND),
        center = LatLng(t.lat, t.lon), source = WaterSource.PICKED, name = t.name,
        nameSource = com.fishintuition.core.water.NameSource.OFFICIAL, acres = t.acres
    )
    private var locationJob: Job? = null
    private var weatherJob: Job? = null

    init {
        // Sun, moon and season need no network; show them right away (approximate until a place is known).
        refreshSky()
    }

    fun hasLocationPermission(): Boolean = DeviceLocation.hasPermission(getApplication())

    /** Call after the location permission prompt. Never falls back to a fixed point. */
    fun useMyLocation() {
        locationJob?.cancel()
        locationJob = viewModelScope.launch {
            _locating.value = true
            _locationMessage.value = null
            when (val r = DeviceLocation.current(getApplication())) {
                is LocationResult.Ok -> {
                    val fix = r.fix
                    setArea(SearchArea(UserLocationAnchor("Your location", fix.lat, fix.lng), fix))
                    if (fix.isRough) {
                        _locationMessage.value = "Your phone's position is rough (${fix.accuracyText}). Turn on precise location, or step outside, and tap again."
                    } else if (fix.lastKnown) {
                        _locationMessage.value = "Using your phone's last saved position (${fix.ageMs / 60_000} min old). Tap again for a fresh one."
                    }
                }
                LocationResult.NoPermission ->
                    _locationMessage.value = "Location is off for FishINtuition. Search a city or ZIP instead, or allow location in your phone's settings."
                LocationResult.Unavailable ->
                    _locationMessage.value = "Couldn't get your position. Check that location is on, or search a city or ZIP instead."
            }
            _locating.value = false
        }
    }

    fun searchPlace(query: String) {
        if (query.isBlank()) return
        locationJob?.cancel()
        locationJob = viewModelScope.launch {
            _locating.value = true
            _locationMessage.value = null
            val anchor = withContext(Dispatchers.IO) { PlaceSearch.search(getApplication(), query) }
            if (anchor == null) {
                _locationMessage.value = "Couldn't find \"${query.trim()}\" in the U.S. Try a city and state, or a ZIP code."
            } else {
                setArea(SearchArea(anchor))
            }
            _locating.value = false
        }
    }

    private fun setArea(area: SearchArea) {
        val moved = _searchArea.value?.anchor?.let { old ->
            com.fishintuition.core.water.Geo.miles(LatLng(old.lat, old.lng), LatLng(area.anchor.lat, area.anchor.lng)) > 0.3
        } ?: true
        _searchArea.value = area
        refreshSky()
        refreshWeather()
        if (moved) searchWater()
    }

    /** Sun, moon, season and the time-of-day slot for the search area. */
    fun refreshSky() {
        val anchor = _searchArea.value?.anchor
        val zone = TimeZone.getDefault()
        val now = System.currentTimeMillis()
        val slots = Astro.daySlots(now, anchor?.lat, anchor?.lng, zone)
        val month = Calendar.getInstance(zone).get(Calendar.MONTH) + 1
        _skyToday.value = SkyToday(slots, Astro.moon(now), SeasonGuide.seasonNow(month, anchor?.lat), zone)
        val c = conditions.value
        repository.updateConditions(
            c.copy(
                timeOfDay = slots.slotAt(now),
                timeOfDayFromSun = !slots.approximate,
                // Fill the season only if the angler hasn't picked one.
                season = if (c.season == null || c.seasonIsEstimate) SeasonGuide.estimateStage(month, anchor?.lat) else c.season,
                seasonIsEstimate = c.season == null || c.seasonIsEstimate
            )
        )
    }

    fun refreshWeather() {
        val anchor = _searchArea.value?.anchor ?: return
        weatherJob?.cancel()
        weatherJob = viewModelScope.launch {
            _weather.value = WeatherUi.Loading
            when (val r = withContext(Dispatchers.IO) { weatherService.fetch(anchor.lat, anchor.lng) }) {
                is WeatherResult.Ok -> {
                    _weather.value = WeatherUi.Ready(r.reading, System.currentTimeMillis())
                    repository.applyWeather(r.reading)
                }
                is WeatherResult.Failed -> _weather.value = WeatherUi.Failed(r.message)
            }
        }
    }

    /** The angler accepts the labeled water-temperature estimate. */
    fun useWaterTempEstimate() {
        val est = (weather.value as? WeatherUi.Ready)?.reading?.waterTempEstimateF ?: return
        repository.updateConditions(conditions.value.copy(waterTempF = est, waterTempSource = WaterTempSource.ESTIMATE))
    }

    // UI Dialog & Sheet States
    private val _showSpeciesPicker = MutableStateFlow(false)
    val showSpeciesPicker: StateFlow<Boolean> = _showSpeciesPicker.asStateFlow()

    private val _showConditionsEditor = MutableStateFlow(false)
    val showConditionsEditor: StateFlow<Boolean> = _showConditionsEditor.asStateFlow()

    private val _showAddTackleDialog = MutableStateFlow(false)
    val showAddTackleDialog: StateFlow<Boolean> = _showAddTackleDialog.asStateFlow()

    private val _showLogCatchDialog = MutableStateFlow(false)
    val showLogCatchDialog: StateFlow<Boolean> = _showLogCatchDialog.asStateFlow()

    private val _showCreatePlanDialog = MutableStateFlow(false)
    val showCreatePlanDialog: StateFlow<Boolean> = _showCreatePlanDialog.asStateFlow()

    private val _showAddWaterDialog = MutableStateFlow(false)
    val showAddWaterDialog: StateFlow<Boolean> = _showAddWaterDialog.asStateFlow()

    private val _showVoiceSettingsDialog = MutableStateFlow(false)
    val showVoiceSettingsDialog: StateFlow<Boolean> = _showVoiceSettingsDialog.asStateFlow()

    // Voice & Audio Retrieve Coach State
    val isSpeaking = voiceAssistant.isSpeaking
    val isListening = voiceAssistant.isListening
    val lastRecognizedVoiceQuery = voiceAssistant.lastRecognizedQuery
    val lastSpokenResponse = voiceAssistant.lastSpokenResponse
    val activeCadenceCoach = voiceAssistant.activeCadenceCoachText

    fun selectWaterBody(waterBody: WaterBody) {
        repository.selectWaterBody(waterBody)
    }

    fun selectSpecies(species: FishSpecies) {
        repository.selectSpecies(species)
        _showSpeciesPicker.value = false
    }

    fun selectSpeciesById(speciesId: String) {
        repository.selectSpeciesById(speciesId)
        _showSpeciesPicker.value = false
    }

    fun updateConditions(conditions: EnvironmentalConditions) {
        repository.updateConditions(conditions)
        _showConditionsEditor.value = false
    }

    fun updateWaterTemp(temp: Int) {
        repository.updateWaterTemp(temp, WaterTempSource.MEASURED)
    }

    fun updatePressure(barometer: Double, trend: PressureTrend) {
        repository.updatePressure(barometer, trend)
    }

    fun updateClarity(clarity: WaterClarity) {
        repository.updateClarity(clarity)
    }

    fun setShowSpeciesPicker(show: Boolean) {
        _showSpeciesPicker.value = show
    }

    fun setShowConditionsEditor(show: Boolean) {
        _showConditionsEditor.value = show
    }

    fun setShowAddTackleDialog(show: Boolean) {
        _showAddTackleDialog.value = show
    }

    fun setShowLogCatchDialog(show: Boolean) {
        _showLogCatchDialog.value = show
    }

    fun setShowCreatePlanDialog(show: Boolean) {
        _showCreatePlanDialog.value = show
    }

    fun setShowAddWaterDialog(show: Boolean) {
        _showAddWaterDialog.value = show
    }

    fun setShowVoiceSettingsDialog(show: Boolean) {
        _showVoiceSettingsDialog.value = show
    }

    fun addCustomVoicePhrase(intent: VoiceActionIntent, phrase: String) {
        voicePreferences.addPhrase(intent, phrase)
    }

    fun removeCustomVoicePhrase(intent: VoiceActionIntent, phrase: String) {
        voicePreferences.removePhrase(intent, phrase)
    }

    fun setPrimaryVoicePhrase(intent: VoiceActionIntent, phrase: String) {
        voicePreferences.setPrimaryPhrase(intent, phrase)
    }

    fun resetVoiceTriggersToDefaults() {
        voicePreferences.resetToDefaults()
    }

    // Voice triggers & Hands-Free Audio
    fun triggerVoiceCommand(customQuery: String) {
        val currentRec = recommendation.value
        val topMatch = currentRec?.matchedTackleFromBox?.firstOrNull()?.name
        val recommendedLure = currentRec?.primaryLureName
        val altLure = currentRec?.alternateLureName
        val waterName = selectedWaterBody.value.name
        val targetSpeciesName = selectedSpecies.value.commonName
        val waterTemp = conditions.value.waterTempF
        val barometer = conditions.value.barometerInHg
        val trend = conditions.value.pressureTrend?.label

        voiceAssistant.processCustomVoiceCommand(
            query = customQuery,
            targetSpeciesName = targetSpeciesName,
            waterName = waterName,
            recommendedLure = recommendedLure,
            alternateLure = altLure,
            topTackleMatched = topMatch,
            waterTemp = waterTemp,
            barometer = barometer,
            pressureTrend = trend,
            customTriggers = voicePreferences.getTriggers(),
            onLogCatchRequested = {
                _showLogCatchDialog.value = true
            },
            onSpeciesChangeRequested = { speciesId ->
                selectSpeciesById(speciesId)
                val newSpecies = SpeciesCatalog.allSpecies.find { it.id == speciesId }
                voiceAssistant.speak("Switched target species to ${newSpecies?.commonName ?: speciesId}. Generating updated lure and cadence plan.")
            }
        )
    }

    fun startHandsFreeVoiceRecognition() {
        val promptSuggestion = voicePreferences.getTriggers()
            .find { it.intent == VoiceActionIntent.LURE_RECOMMENDATION }?.primaryPhrase ?: "What are they biting?"
        voiceAssistant.startListening(promptSuggestion) { recognizedText ->
            triggerVoiceCommand(recognizedText)
        }
    }

    fun stopSpeaking() {
        voiceAssistant.stopSpeaking()
    }

    // Tackle Box Actions
    fun addTackleItem(
        name: String,
        category: String,
        brand: String,
        color: String,
        weight: String,
        targetSpecies: String,
        clarity: String,
        depth: String,
        style: String,
        notes: String
    ) {
        viewModelScope.launch {
            repository.addTackleItem(
                TackleItem(
                    name = name,
                    category = category,
                    brand = brand,
                    color = color,
                    weightOz = weight,
                    targetSpeciesSummary = targetSpecies,
                    bestWaterClarity = clarity,
                    optimalDepthRange = depth,
                    presentationStyle = style,
                    notes = notes,
                    isFavorite = false
                )
            )
            _showAddTackleDialog.value = false
        }
    }

    fun toggleTackleFavorite(item: TackleItem) {
        viewModelScope.launch {
            repository.updateTackleItem(item.copy(isFavorite = !item.isFavorite))
        }
    }

    fun deleteTackleItem(item: TackleItem) {
        viewModelScope.launch {
            repository.deleteTackleItem(item)
        }
    }

    // Catch Log Actions
    fun logCatch(
        species: String,
        weight: Float?,
        length: Float?,
        lure: String,
        color: String,
        waterBody: String,
        notes: String
    ) {
        viewModelScope.launch {
            val cond = conditions.value
            repository.logCatch(
                CatchLog(
                    speciesName = species,
                    weightLbs = weight,
                    lengthInches = length,
                    lureUsed = lure,
                    lureColor = color,
                    waterBodyName = waterBody,
                    waterTempF = cond.waterTempF,
                    barometricPressureInHg = cond.barometerInHg,
                    waterClarity = cond.waterClarity?.label,
                    timeOfDay = cond.timeOfDay.label,
                    notes = notes
                )
            )
            _showLogCatchDialog.value = false
        }
    }

    fun deleteCatch(catchLog: CatchLog) {
        viewModelScope.launch {
            repository.deleteCatch(catchLog)
        }
    }

    // Game Plan Actions
    fun saveGamePlan(
        title: String,
        waterBody: String,
        species: String,
        date: String,
        planA: String,
        planB: String,
        planC: String,
        rigging: String,
        window: String,
        notes: String
    ) {
        viewModelScope.launch {
            repository.saveGamePlan(
                GamePlan(
                    title = title,
                    waterBodyName = waterBody,
                    targetSpecies = species,
                    plannedDate = date,
                    primaryPlanA = planA,
                    secondaryPlanB = planB,
                    emergencyFailsafePlanC = planC,
                    riggingChecklist = rigging,
                    feedingWindowTarget = window,
                    notes = notes
                )
            )
            _showCreatePlanDialog.value = false
        }
    }

    fun deleteGamePlan(plan: GamePlan) {
        viewModelScope.launch {
            repository.deleteGamePlan(plan)
        }
    }

    // Custom Water Body
    fun addCustomWaterBody(
        name: String,
        location: String,
        category: WaterCategory,
        surfaceArea: String,
        maxDepth: Int?,
        speciesIds: List<String>,
        structures: List<String>,
        access: String,
        description: String
    ) {
        repository.addCustomWaterBody(
            name, location, category, surfaceArea, maxDepth,
            speciesIds, structures, access, description
        )
        _showAddWaterDialog.value = false
    }

    fun getTacticalAdaptations(): List<TacticalAdaptation> {
        return repository.getTacticalAdaptations()
    }

    override fun onCleared() {
        super.onCleared()
        voiceAssistant.release()
    }
}
