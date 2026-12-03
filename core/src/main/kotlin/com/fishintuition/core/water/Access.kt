package com.fishintuition.core.water

enum class AccessLevel(val label: String) {
    OPEN("Public land"),
    LIMITED("Public land, limited access"),
    CLOSED("Closed or private")
}

data class PublicArea(val name: String, val kind: String, val manager: String?, val level: AccessLevel)

/**
 * What the public-land databases say about a water. An empty [areas] list
 * means none were found, which is not the same as "private": it's unknown.
 */
data class AccessInfo(
    val areas: List<PublicArea>,
    /** Public land within about half a mile, not necessarily this water. */
    val nearbyPublic: List<String> = emptyList(),
    /** Piers, boat ramps, marked fishing spots (OpenStreetMap). */
    val facilities: List<String> = emptyList(),
    val sources: List<String> = listOf("USGS PAD-US")
) {
    /** The most open area this water sits in, or null when none is mapped. */
    val level: AccessLevel? get() = areas.minByOrNull { it.level.ordinal }?.level

    fun merge(osm: AccessInfo?): AccessInfo {
        if (osm == null) return this
        val names = areas.map { it.name.lowercase() }.toMutableSet()
        val extra = osm.areas.filter { names.add(it.name.lowercase()) }
        return copy(
            areas = (areas + extra).sortedBy { it.level.ordinal },
            facilities = (facilities + osm.facilities).distinct(),
            sources = (sources + osm.sources).distinct()
        )
    }

    /** One plain sentence for the card. */
    fun summary(): String {
        val best = areas.minByOrNull { it.level.ordinal }
        return when (best?.level) {
            AccessLevel.OPEN -> "Inside ${best.name} (${best.kind.lowercase()}${best.manager?.let { ", $it" } ?: ""})."
            AccessLevel.LIMITED -> "Inside ${best.name}, which has limited public access."
            AccessLevel.CLOSED -> "Inside ${best.name}, which is mapped as closed or private."
            null -> "Not inside any mapped public park or conservation area. It could be private. Check signs before fishing."
        }
    }
}

object PadUs {
    const val URL = "https://services.arcgis.com/v01gqwM5QqNysAAi/ArcGIS/rest/services/Public_Access/FeatureServer/0/query"

    private val KIND = mapOf(
        "SP" to "State park", "LP" to "Local park", "SCA" to "Conservation area", "SREC" to "State recreation area",
        "LREC" to "Recreation area", "NWR" to "National wildlife refuge", "NF" to "National forest", "NP" to "National park",
        "NRA" to "National recreation area", "SW" to "State wildlife area", "SHCA" to "State conservation area",
        "LCA" to "Conservation area", "LOTH" to "Public land", "SOTH" to "State land", "FOTH" to "Federal land",
        "REC" to "Recreation area", "PUB" to "Public land", "ACC" to "Public access area", "WA" to "Wildlife area"
    )
    private val MANAGER = mapOf(
        "CITY" to "city", "CNTY" to "county", "OTHS" to "state", "SDC" to "state conservation dept.", "SPR" to "state parks",
        "SFW" to "state fish & wildlife", "USFS" to "U.S. Forest Service", "FWS" to "U.S. Fish & Wildlife Service",
        "NPS" to "National Park Service", "USACE" to "U.S. Army Corps of Engineers", "BLM" to "Bureau of Land Management",
        "TVA" to "TVA", "REG" to "regional agency", "JNT" to "joint"
    )

    fun url(at: LatLng, radiusM: Int): String =
        "$URL?geometry=${"%.5f".format(java.util.Locale.US, at.lon)}%2C${"%.5f".format(java.util.Locale.US, at.lat)}" +
            "&geometryType=esriGeometryPoint&inSR=4326&spatialRel=esriSpatialRelIntersects" +
            "&distance=$radiusM&units=esriSRUnit_Meter&outFields=Unit_Nm%2CPub_Access%2CMang_Name%2CDes_Tp" +
            "&returnGeometry=false&f=json"

    /** Search radius for "at this water": bigger lakes reach farther, capped at 150 m. */
    fun radiusFor(acres: Double?): Int =
        minOf(150, maxOf(60, kotlin.math.sqrt(maxOf(acres ?: 1.0, 1.0) * 4047).toInt()))

    private fun expand(n: String) = n
        .replace(Regex("\\bSp\\b"), "State Park")
        .replace(Regex("\\bCa\\b"), "Conservation Area")
        .replace(Regex("\\bNwr\\b"), "National Wildlife Refuge")

    /** Null when the service answered with an error or something unreadable. */
    fun parse(json: String): List<PublicArea>? {
        val root = Json.obj(json) ?: return null
        if (root["error"] != null) return null
        val out = mutableListOf<PublicArea>()
        for (f in Json.list(root["features"])) {
            val a = Json.map((f as? Map<*, *>)?.get("attributes")) ?: continue
            val name = expand((a["Unit_Nm"] as? String)?.trim().orEmpty())
            if (name.isEmpty() || out.any { it.name == name }) continue
            val level = when (a["Pub_Access"]) {
                "XA" -> AccessLevel.CLOSED
                "RA" -> AccessLevel.LIMITED
                "OA" -> AccessLevel.OPEN
                else -> continue // "UK": unknown access says nothing either way
            }
            out += PublicArea(name, KIND[a["Des_Tp"]] ?: "Public land", MANAGER[a["Mang_Name"]], level)
        }
        return out.sortedBy { it.level.ordinal }
    }
}
