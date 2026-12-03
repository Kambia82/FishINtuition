package com.fishintuition.app.data.repository

import com.fishintuition.app.data.db.NovaCastDatabase
import com.fishintuition.core.conditions.WeatherReading
import com.fishintuition.core.engine.FishingIntelligenceEngine
import com.fishintuition.core.model.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine

class NovaCastRepository(
    private val database: NovaCastDatabase
) {
    private val intelligenceEngine = FishingIntelligenceEngine()

    // All available water bodies (presets + user added)
    private val _waterBodies = MutableStateFlow(WaterCatalog.presetWaters)
    val waterBodies: StateFlow<List<WaterBody>> = _waterBodies.asStateFlow()

    // Selected water body
    private val _selectedWaterBody = MutableStateFlow(WaterCatalog.presetWaters.first())
    val selectedWaterBody: StateFlow<WaterBody> = _selectedWaterBody.asStateFlow()

    // Selected fish species (ANY species supported!)
    private val _selectedSpecies = MutableStateFlow(SpeciesCatalog.allSpecies.first())
    val selectedSpecies: StateFlow<FishSpecies> = _selectedSpecies.asStateFlow()

    // Conditions the angler has entered. Starts empty ("Not set"); time of day comes from the clock.
    private val _conditions = MutableStateFlow(EnvironmentalConditions())
    val conditions: StateFlow<EnvironmentalConditions> = _conditions.asStateFlow()

    // Room DB Flows
    val allTackle: Flow<List<TackleItem>> = database.tackleDao().getAllTackle()
    val allCatches: Flow<List<CatchLog>> = database.catchDao().getAllCatches()
    val allGamePlans: Flow<List<GamePlan>> = database.gamePlanDao().getAllGamePlans()

    // Reactive recommendation combined with tackle box matches
    val currentRecommendation: Flow<FishingRecommendation> = combine(
        selectedSpecies,
        selectedWaterBody,
        conditions,
        allTackle
    ) { species, water, envConditions, tackleBox ->
        intelligenceEngine.generateRecommendation(
            species = species,
            waterBody = water,
            conditions = envConditions,
            userTackleBox = tackleBox
        )
    }

    fun selectWaterBody(waterBody: WaterBody) {
        _selectedWaterBody.value = waterBody
        // Picking a water never changes the angler's conditions: the app has no
        // measured temperature or clarity for any water.
        // If current species isn't in this water, suggest the primary dominant species
        val matchedSpeciesId = waterBody.primarySpecies.firstOrNull()
        if (matchedSpeciesId != null) {
            val species = SpeciesCatalog.allSpecies.find { it.id == matchedSpeciesId }
            if (species != null && !_selectedSpecies.value.id.equals(matchedSpeciesId)) {
                _selectedSpecies.value = species
            }
        }
    }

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
        val newBody = WaterBody(
            id = "custom_${System.currentTimeMillis()}",
            name = name,
            location = location,
            category = category,
            surfaceArea = surfaceArea,
            maxDepthFt = maxDepth,
            primarySpecies = speciesIds,
            structures = structures,
            accessType = access,
            description = description,
            // No map position: the add form doesn't ask for one yet, so this water
            // won't appear in distance-ranked search results.
            lat = null,
            lng = null,
            dataOrigin = DataSourceOrigin.USER_CUSTOM_SPOT,
            accessStatus = AccessStatus.UNKNOWN_ACCESS
        )
        _waterBodies.value = listOf(newBody) + _waterBodies.value
        selectWaterBody(newBody)
    }

    fun selectSpecies(species: FishSpecies) {
        _selectedSpecies.value = species
    }

    fun selectSpeciesById(speciesId: String) {
        val found = SpeciesCatalog.allSpecies.find { it.id == speciesId }
        if (found != null) {
            _selectedSpecies.value = found
        }
    }

    fun updateConditions(newConditions: EnvironmentalConditions) {
        _conditions.value = newConditions
    }

    fun updateWaterTemp(tempF: Int, source: WaterTempSource = WaterTempSource.MEASURED) {
        _conditions.value = _conditions.value.copy(waterTempF = tempF, waterTempSource = source)
    }

    /**
     * Fills air, wind, sky and pressure from a weather reading. Values the
     * service didn't send become "Not set", not a leftover or a default.
     * Water temperature and clarity are never touched: weather can't see them.
     */
    fun applyWeather(reading: WeatherReading) {
        val time = reading.observedAtMs?.let {
            java.text.SimpleDateFormat("h:mm a", java.util.Locale.US).format(java.util.Date(it))
        }
        _conditions.value = _conditions.value.copy(
            airTempF = reading.airTempF,
            windSpeedMph = reading.windMph,
            windFrom = reading.windFrom,
            skyCover = reading.sky?.label,
            barometerInHg = reading.pressureInHg,
            pressureTrend = reading.pressureTrend,
            weatherSource = listOfNotNull(reading.source.label + (reading.stationName?.let { " ($it)" } ?: ""), time).joinToString(", ")
        )
    }

    fun updatePressure(barometer: Double, trend: PressureTrend) {
        _conditions.value = _conditions.value.copy(
            barometerInHg = barometer,
            pressureTrend = trend
        )
    }

    fun updateClarity(clarity: WaterClarity) {
        _conditions.value = _conditions.value.copy(waterClarity = clarity)
    }

    fun updateTimeOfDay(time: TimeOfDay) {
        _conditions.value = _conditions.value.copy(timeOfDay = time)
    }

    fun updateSeason(season: Season?) {
        _conditions.value = _conditions.value.copy(season = season)
    }

    // Tackle Box operations
    suspend fun addTackleItem(item: TackleItem): Long {
        return database.tackleDao().insertTackle(item)
    }

    suspend fun updateTackleItem(item: TackleItem) {
        database.tackleDao().updateTackle(item)
    }

    suspend fun deleteTackleItem(item: TackleItem) {
        database.tackleDao().deleteTackle(item)
    }

    // Catch log operations
    suspend fun logCatch(catchLog: CatchLog): Long {
        return database.catchDao().insertCatch(catchLog)
    }

    suspend fun deleteCatch(catchLog: CatchLog) {
        database.catchDao().deleteCatch(catchLog)
    }

    // Game plan operations
    suspend fun saveGamePlan(plan: GamePlan): Long {
        return database.gamePlanDao().insertPlan(plan)
    }

    suspend fun deleteGamePlan(plan: GamePlan) {
        database.gamePlanDao().deletePlan(plan)
    }

    fun getTacticalAdaptations(): List<TacticalAdaptation> {
        return intelligenceEngine.getTacticalAdaptations()
    }
}
