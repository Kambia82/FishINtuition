package com.fishintuition.core.engine

import com.fishintuition.core.model.WaterBody
import kotlin.math.*

data class UserLocationAnchor(
    val label: String,
    val lat: Double,
    val lng: Double,
    val zipCodeOrCity: String = ""
)

data class DiscoveredWater(
    val waterBody: WaterBody,
    val distanceMiles: Double
)

object WaterDiscoveryEngine {

    // Small built-in list of real city/ZIP center points. Searching anything
    // else returns null (no made-up location). A real geocoder comes with the
    // location phase.
    private val cityZipDatabase: Map<String, UserLocationAnchor> = mapOf(
        // Missouri & Metro
        "63101" to UserLocationAnchor("St. Louis Downtown (63101)", 38.6270, -90.1994, "63101"),
        "63301" to UserLocationAnchor("St. Charles, MO (63301)", 38.7839, -90.4812, "63301"),
        "63043" to UserLocationAnchor("Maryland Heights / Creve Coeur (63043)", 38.7137, -90.4687, "63043"),
        "63026" to UserLocationAnchor("Fenton / Valley Park (63026)", 38.5303, -90.4398, "63026"),
        "64101" to UserLocationAnchor("Kansas City, MO (64101)", 39.1029, -94.5831, "64101"),
        "65801" to UserLocationAnchor("Springfield / Ozarks, MO (65801)", 37.2090, -93.2923, "65801"),
        "65049" to UserLocationAnchor("Lake Ozark / Osage Beach, MO (65049)", 38.2045, -92.6416, "65049"),

        // Texas
        "75001" to UserLocationAnchor("Dallas / Addison, TX (75001)", 32.9618, -96.8292, "75001"),
        "76101" to UserLocationAnchor("Fort Worth, TX (76101)", 32.7555, -97.3308, "76101"),
        "78701" to UserLocationAnchor("Austin, TX (78701)", 30.2672, -97.7431, "78701"),
        "77001" to UserLocationAnchor("Houston, TX (77001)", 29.7604, -95.3698, "77001"),

        // Southeast
        "30301" to UserLocationAnchor("Atlanta, GA (30301)", 33.7490, -84.3880, "30301"),
        "37201" to UserLocationAnchor("Nashville, TN (37201)", 36.1627, -86.7816, "37201"),
        "35801" to UserLocationAnchor("Huntsville / Guntersville, AL (35801)", 34.7304, -86.5861, "35801"),
        "33601" to UserLocationAnchor("Tampa Bay, FL (33601)", 27.9506, -82.4572, "33601"),
        "32801" to UserLocationAnchor("Orlando, FL (32801)", 28.5383, -81.3792, "32801"),

        // Midwest & North
        "60601" to UserLocationAnchor("Chicago, IL (60601)", 41.8781, -87.6298, "60601"),
        "55401" to UserLocationAnchor("Minneapolis, MN (55401)", 44.9778, -93.2650, "55401"),
        "46201" to UserLocationAnchor("Indianapolis, IN (46201)", 39.7684, -86.1581, "46201"),

        // West
        "80201" to UserLocationAnchor("Denver, CO (80201)", 39.7392, -104.9903, "80201"),
        "85001" to UserLocationAnchor("Phoenix, AZ (85001)", 33.4484, -112.0740, "85001")
    )

    /**
     * Resolves user input (ZIP code or city name) to a known point, or null
     * when the app doesn't know that place.
     */
    fun resolveLocation(input: String): UserLocationAnchor? {
        val query = input.trim().lowercase()
        if (query.isEmpty()) return null
        cityZipDatabase[query]?.let { return it }
        return cityZipDatabase.values.find {
            it.label.lowercase().contains(query) || it.zipCodeOrCity.lowercase().contains(query)
        }
    }

    /** Places the built-in search knows, for the "try one of these" hint. */
    val knownPlaces: List<UserLocationAnchor> get() = cityZipDatabase.values.toList()

    /**
     * Haversine formula to compute great-circle distance in miles.
     */
    fun calculateDistanceMiles(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val earthRadiusMiles = 3958.8
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        val distance = earthRadiusMiles * c
        return (distance * 10).roundToInt() / 10.0 // 1 decimal place
    }

    /**
     * Ranks the known waters that have a map position by distance. Returns an
     * empty list when none are within the radius: the app never invents waters
     * to fill the screen.
     */
    fun findNearbyWaters(
        location: UserLocationAnchor,
        allKnownWaters: List<WaterBody>,
        radiusMiles: Double = 50.0
    ): List<DiscoveredWater> =
        allKnownWaters.mapNotNull { water ->
            val lat = water.lat ?: return@mapNotNull null
            val lng = water.lng ?: return@mapNotNull null
            DiscoveredWater(water, calculateDistanceMiles(location.lat, location.lng, lat, lng))
        }.filter { it.distanceMiles <= radiusMiles }
            .sortedBy { it.distanceMiles }
}
