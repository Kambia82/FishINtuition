package com.fishintuition.core.water

import kotlin.math.max
import kotlin.math.roundToInt

enum class WaterKind(val label: String) {
    POND("Pond"), LAKE("Lake"), RIVER("River"), CREEK("Creek");
    val isStream get() = this == RIVER || this == CREEK
}

/** Where a water's outline or line came from. */
enum class WaterSource(val label: String) {
    USGS_3DHP("USGS 3DHP"),
    USGS_NHD("USGS NHD"),
    OPENSTREETMAP("OpenStreetMap"),
    /** Picked by the angler on the map: no outline, a point only. */
    PICKED("Picked on the map")
}

/** Where the name shown came from. Names are never made up. */
enum class NameSource(val label: String) {
    OFFICIAL("Official name (USGS)"),
    CURATED("FishINtuition list"),
    OSM("OpenStreetMap"),
    STREET("Nearest street"),
    NONE("No official name")
}

data class CuratedInfo(val name: String, val species: List<String>, val specialRegs: String?)

data class FoundWater(
    val id: String,
    val kind: WaterKind,
    val center: LatLng,
    val source: WaterSource,
    /** Name and where it came from; null name means none known yet. */
    val name: String? = null,
    val nameSource: NameSource = if (name != null) NameSource.OFFICIAL else NameSource.NONE,
    val acres: Double? = null,
    /** Outline rings (lakes and ponds). */
    val rings: List<List<LatLng>> = emptyList(),
    /** Center lines (rivers and creeks). */
    val lines: List<List<LatLng>> = emptyList(),
    /** Miles of the stream within the search area. */
    val lengthMi: Double? = null,
    /** "off Durango Ct, Fenton": where an unnamed water is. */
    val streetLabel: String? = null,
    val curated: CuratedInfo? = null
) {
    val displayName: String
        get() = name ?: when (kind) {
            WaterKind.POND -> streetLabel?.let { "Pond $it" } ?: "Pond (no official name)"
            WaterKind.LAKE -> streetLabel?.let { "Lake $it" } ?: "Lake (no official name)"
            WaterKind.RIVER -> "River (no official name)"
            WaterKind.CREEK -> streetLabel?.let { "Creek $it" } ?: "Creek (no official name)"
        }

    val hasRealName: Boolean get() = name != null

    /**
     * The best place to drive to: the point of shoreline (or creek bank)
     * closest to [from]. Not the middle of the lake (NovaCast NC-D3).
     */
    fun shoreTarget(from: LatLng?): LatLng {
        if (from == null) return center
        val pts = rings.mapNotNull { Geo.nearestOn(from, it, closed = true) } +
            lines.mapNotNull { Geo.nearestOn(from, it, closed = false) }
        return pts.minByOrNull { Geo.miles(from, it) } ?: center
    }

    /** Miles from [from] to the nearest shore (or the center when there's no outline). */
    fun milesFrom(from: LatLng): Double = Geo.miles(from, shoreTarget(from))

    fun contains(p: LatLng): Boolean = rings.any { Geo.inRing(p, it) }
}

object WaterWords {
    /** "Pond · 4 acres (about 3 football fields)" */
    fun size(w: FoundWater): String {
        if (w.kind.isStream) {
            return w.kind.label + (w.lengthMi?.let { " · ${"%.1f".format(it)} mi nearby" } ?: "")
        }
        val a = w.acres ?: return w.kind.label
        val fields = max(1, (a / 1.32).roundToInt())
        val kind = when {
            a >= 20 -> "Lake"
            a >= 5 -> "Small lake"
            a >= 1 -> "Pond"
            else -> "Small pond"
        }
        val acres = if (a < 1) "%.1f".format(a) else a.roundToInt().toString()
        return "$kind · $acres acres (about $fields football field${if (fields > 1) "s" else ""})"
    }

    fun distance(mi: Double): String = when {
        mi < 0.1 -> "${(mi * 5280).roundToInt()} ft"
        mi < 10 -> "${"%.1f".format(mi)} mi"
        else -> "${mi.roundToInt()} mi"
    }
}
