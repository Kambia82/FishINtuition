package com.fishintuition.app.data.water

import com.fishintuition.core.model.AccessStatus
import com.fishintuition.core.model.DataSourceOrigin
import com.fishintuition.core.model.WaterBody
import com.fishintuition.core.model.WaterCategory
import com.fishintuition.core.water.AccessInfo
import com.fishintuition.core.water.AccessLevel
import com.fishintuition.core.water.FoundWater
import com.fishintuition.core.water.WaterKind
import com.fishintuition.core.water.WaterSource
import com.fishintuition.core.water.WaterWords

/** Curated species words → the app's species ids. Unknown words are dropped, not guessed. */
private val SPECIES_WORDS = listOf(
    "smallmouth" to "smallmouth_bass", "striped" to "striped_bass", "bass" to "largemouth_bass",
    "crappie" to "black_crappie", "bluegill" to "bluegill", "sunfish" to "bluegill", "catfish" to "channel_catfish",
    "brown trout" to "brown_trout", "trout" to "rainbow_trout", "walleye" to "walleye", "pike" to "northern_pike",
    "muskie" to "muskie", "perch" to "yellow_perch", "carp" to "common_carp"
)

fun speciesIds(words: List<String>): List<String> = words.mapNotNull { w ->
    val lw = w.lowercase()
    if (SPECIES_WORDS.any { it.second == lw }) lw else SPECIES_WORDS.firstOrNull { lw.contains(it.first) }?.second
}.distinct()

/** A water found on the map, in the shape the rest of the app (plans, Cast, coach) uses. */
fun FoundWater.toWaterBody(access: AccessInfo?): WaterBody = WaterBody(
    id = id,
    name = displayName,
    location = streetLabel?.removePrefix("off ")?.removePrefix("near ") ?: "",
    category = when (kind) {
        WaterKind.POND -> WaterCategory.URBAN_POND
        WaterKind.LAKE -> WaterCategory.RESERVOIR
        WaterKind.RIVER -> WaterCategory.RIVER
        WaterKind.CREEK -> WaterCategory.MOUNTAIN_STREAM
    },
    surfaceArea = WaterWords.size(this),
    maxDepthFt = null,
    primarySpecies = speciesIds(curated?.species.orEmpty()),
    structures = emptyList(),
    accessType = access?.summary() ?: "Access not checked yet",
    description = curated?.specialRegs?.let { "Special rules on file: $it" } ?: "",
    lat = center.lat,
    lng = center.lon,
    dataOrigin = when (source) {
        WaterSource.USGS_3DHP, WaterSource.USGS_NHD -> DataSourceOrigin.USGS
        WaterSource.OPENSTREETMAP -> DataSourceOrigin.OPENSTREETMAP
        WaterSource.PICKED -> DataSourceOrigin.PICKED_ON_MAP
    },
    accessStatus = when (access?.level) {
        AccessLevel.OPEN -> AccessStatus.VERIFIED_PUBLIC
        AccessLevel.LIMITED -> AccessStatus.LIMITED_PUBLIC
        AccessLevel.CLOSED -> AccessStatus.RESTRICTED_OR_PRIVATE
        null -> AccessStatus.UNKNOWN_ACCESS
    }
)
