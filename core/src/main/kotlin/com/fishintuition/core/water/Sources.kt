package com.fishintuition.core.water

import java.util.Locale

/** FishINtuition's water search server (the NovaCast Cloud Function). */
object NearbyWater {
    const val BASE = "https://us-central1-novacast-26e4c.cloudfunctions.net/nearbyWater"
    private fun ll(p: LatLng) = "lat=${"%.5f".format(Locale.US, p.lat)}&lon=${"%.5f".format(Locale.US, p.lon)}"

    fun lakesUrl(at: LatLng) = "$BASE?${ll(at)}"
    fun streamsUrl(at: LatLng) = "$BASE?op=streams&${ll(at)}"
    fun osmUrl(kind: String, at: LatLng, radiusM: Int? = null) =
        "$BASE?op=osm&kind=$kind&${ll(at)}" + (radiusM?.let { "&r=$it" } ?: "")

    private val SKIP_TYPES = Regex("swamp|marsh|playa|ice", RegexOption.IGNORE_CASE)

    /** Lakes and ponds. Null when the server sent an error or nothing readable. */
    fun parseLakes(json: String): List<FoundWater>? {
        val root = Json.obj(json) ?: return null
        if (root["error"] != null) return null
        val src = when ((root["source"] as? String)?.lowercase()) {
            "nhd" -> WaterSource.USGS_NHD
            else -> WaterSource.USGS_3DHP
        }
        return Json.list(root["features"]).mapIndexedNotNull { i, f ->
            val m = Json.map(f) ?: return@mapIndexedNotNull null
            val type = Json.str(m["featureType"]) ?: "Water"
            if (SKIP_TYPES.containsMatchIn(type)) return@mapIndexedNotNull null
            val lat = Json.num(m["lat"]) ?: return@mapIndexedNotNull null
            val lon = Json.num(m["lon"]) ?: return@mapIndexedNotNull null
            val acres = Json.num(m["areaAcres"])
            val g = Json.map(m["geometry"])
            val rings = when (g?.get("type")) {
                "Polygon" -> Json.list(g["coordinates"]).take(1).map { Json.ring(it) }
                "MultiPolygon" -> Json.list(g["coordinates"]).mapNotNull { Json.list(it).firstOrNull()?.let(Json::ring) }
                else -> emptyList()
            }.filter { it.size >= 3 }
            val name = if (m["isNamed"] == false) null else Json.str(m["name"])
            FoundWater(
                id = "lake:${"%.5f".format(Locale.US, lat)},${"%.5f".format(Locale.US, lon)}:$i",
                kind = if ((acres ?: 0.0) >= 10.0 || type.contains("Reservoir")) WaterKind.LAKE else WaterKind.POND,
                center = LatLng(lat, lon),
                source = Json.str(m["source"])?.let { if (it.lowercase() == "nhd") WaterSource.USGS_NHD else src } ?: src,
                name = name,
                acres = acres,
                rings = rings
            )
        }
    }

    fun parseStreams(json: String): List<FoundWater>? {
        val root = Json.obj(json) ?: return null
        if (root["error"] != null) return null
        return Json.list(root["streams"]).mapNotNull { s ->
            val m = Json.map(s) ?: return@mapNotNull null
            val name = Json.str(m["name"]) ?: return@mapNotNull null
            val lat = Json.num(m["lat"]) ?: return@mapNotNull null
            val lon = Json.num(m["lon"]) ?: return@mapNotNull null
            val g = Json.map(m["geometry"])
            val lines = when (g?.get("type")) {
                "LineString" -> listOf(Json.ring(g["coordinates"]))
                "MultiLineString" -> Json.list(g["coordinates"]).map { Json.ring(it) }
                else -> emptyList()
            }.filter { it.size >= 2 }
            FoundWater(
                id = "stream:$name",
                kind = if (Json.str(m["kind"]) == "River") WaterKind.RIVER else WaterKind.CREEK,
                center = LatLng(lat, lon),
                source = WaterSource.USGS_NHD,
                name = name,
                lines = lines,
                lengthMi = Json.num(m["lengthMi"])
            )
        }
    }
}

/** OpenStreetMap answers in Overpass format, from the server or straight from Overpass. */
object Osm {
    val OVERPASS_SERVERS = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
        "https://overpass.private.coffee/api/interpreter"
    )

    private fun ll(p: LatLng) = "${"%.5f".format(Locale.US, p.lat)},${"%.5f".format(Locale.US, p.lon)}"

    /** Same query shape the server uses for "names". */
    fun namesQuery(at: LatLng): String {
        val a = "(around:24000,${ll(at)})"
        return "[out:json][timeout:25];(way[\"natural\"=\"water\"][\"name\"]$a;relation[\"natural\"=\"water\"][\"name\"]$a;" +
            "way[\"water\"][\"name\"]$a;way[\"waterway\"=\"riverbank\"][\"name\"]$a;);out tags center;"
    }

    /** Same query shape the server uses for "access". */
    fun accessQuery(at: LatLng, radiusM: Int): String {
        val p = ll(at)
        val near = "(around:$radiusM,$p)"
        return "[out:json][timeout:25];is_in($p)->.a;" +
            "(area.a[\"leisure\"~\"^(park|nature_reserve)$\"][\"name\"];area.a[\"boundary\"=\"protected_area\"][\"name\"];" +
            "area.a[\"landuse\"=\"recreation_ground\"][\"name\"];)->.p;.p out tags;" +
            "(nwr[\"leisure\"=\"fishing\"]$near;nwr[\"man_made\"=\"pier\"]$near;nwr[\"leisure\"=\"slipway\"]$near;)->.f;.f out tags;"
    }

    /** Backup lake search when the server can't answer: water outlines within ~15 mi. */
    fun watersQuery(at: LatLng): String {
        val a = "(around:24000,${ll(at)})"
        return "[out:json][timeout:25];(way[\"natural\"=\"water\"]$a;way[\"water\"~\"lake|pond|reservoir\"]$a;);out body;>;out skel qt;"
    }

    data class NamedPoint(val name: String, val at: LatLng)

    fun parseNames(json: String): List<NamedPoint>? {
        val root = Json.obj(json) ?: return null
        if (root["error"] != null) return null
        return Json.list(root["elements"]).mapNotNull { e ->
            val m = Json.map(e) ?: return@mapNotNull null
            val tags = Json.map(m["tags"]) ?: return@mapNotNull null
            val name = Json.str(tags["name"]) ?: Json.str(tags["name:en"]) ?: return@mapNotNull null
            val c = Json.map(m["center"]) ?: return@mapNotNull null
            val lat = Json.num(c["lat"]) ?: return@mapNotNull null
            val lon = Json.num(c["lon"]) ?: return@mapNotNull null
            NamedPoint(name, LatLng(lat, lon))
        }
    }

    private val PRIVATE = Regex("^(private|no|customers|members)$")

    fun parseAccess(json: String): AccessInfo? {
        val root = Json.obj(json) ?: return null
        if (root["error"] != null) return null
        val areas = mutableListOf<PublicArea>()
        val facilities = linkedSetOf<String>()
        for (e in Json.list(root["elements"])) {
            val m = Json.map(e) ?: continue
            val t = Json.map(m["tags"]) ?: continue
            if (m["type"] == "area") {
                val name = Json.str(t["name"]) ?: continue
                val kind = when {
                    t["leisure"] == "nature_reserve" -> "Nature reserve"
                    t["boundary"] == "protected_area" -> "Conservation / protected area"
                    t["landuse"] == "recreation_ground" -> "Recreation area"
                    else -> "Park"
                }
                val closed = PRIVATE.matches((t["access"] as? String).orEmpty())
                if (areas.none { it.name == name }) {
                    areas += PublicArea(name, kind, Json.str(t["operator"]), if (closed) AccessLevel.CLOSED else AccessLevel.OPEN)
                }
            } else when {
                t["leisure"] == "slipway" -> facilities += "Boat ramp"
                t["man_made"] == "pier" -> facilities += if (t["fishing"] == "no") "Pier (no fishing posted)" else "Pier / dock"
                t["leisure"] == "fishing" -> facilities += if (t["access"] == "private") "Fishing spot (private)" else "Marked fishing spot"
            }
        }
        return AccessInfo(areas.sortedBy { it.level.ordinal }, facilities = facilities.toList(), sources = listOf("OpenStreetMap"))
    }

    /** Overpass "out body; >; out skel" answer → water outlines (ways only). */
    fun parseWaters(json: String, from: LatLng): List<FoundWater>? {
        val root = Json.obj(json) ?: return null
        val els = Json.list(root["elements"]).mapNotNull { Json.map(it) }
        val nodes = HashMap<Long, LatLng>()
        for (e in els) if (e["type"] == "node") {
            val id = Json.num(e["id"])?.toLong() ?: continue
            val lat = Json.num(e["lat"]) ?: continue
            val lon = Json.num(e["lon"]) ?: continue
            nodes[id] = LatLng(lat, lon)
        }
        return els.filter { it["type"] == "way" && it["tags"] != null }.mapNotNull { w ->
            val ring = Json.list(w["nodes"]).mapNotNull { n -> Json.num(n)?.toLong()?.let { nodes[it] } }
            if (ring.size < 3) return@mapNotNull null
            val tags = Json.map(w["tags"])!!
            val center = LatLng(ring.map { it.lat }.average(), ring.map { it.lon }.average())
            val acres = Area.acres(ring)
            FoundWater(
                id = "osm:${Json.num(w["id"])?.toLong()}",
                kind = if (acres >= 10 || tags["water"] == "reservoir") WaterKind.LAKE else WaterKind.POND,
                center = center,
                source = WaterSource.OPENSTREETMAP,
                name = Json.str(tags["name"]) ?: Json.str(tags["name:en"]),
                nameSource = if (tags["name"] != null || tags["name:en"] != null) NameSource.OSM else NameSource.NONE,
                acres = acres,
                rings = listOf(ring)
            )
        }.sortedBy { Geo.miles(from, it.center) }.take(60)
    }
}

object Area {
    /** Area of a lat/lon ring in acres (flat local projection; fine for lakes). */
    fun acres(ring: List<LatLng>): Double {
        if (ring.size < 3) return 0.0
        val lat0 = ring.map { it.lat }.average() * Math.PI / 180
        val mPerDegLat = 111_132.0
        val mPerDegLon = 111_320.0 * Math.cos(lat0)
        var s = 0.0
        for (i in ring.indices) {
            val a = ring[i]; val b = ring[(i + 1) % ring.size]
            s += (a.lon * mPerDegLon) * (b.lat * mPerDegLat) - (b.lon * mPerDegLon) * (a.lat * mPerDegLat)
        }
        return Math.abs(s) / 2 / 4046.86
    }
}

/** Puts names on unnamed water from the FishINtuition list and OpenStreetMap. Never invents one. */
object Naming {
    private const val NEAR_MI = 0.3

    data class Curated(val name: String, val at: LatLng, val species: List<String> = emptyList(), val specialRegs: String? = null)

    fun apply(waters: List<FoundWater>, curated: List<Curated>, osm: List<Osm.NamedPoint>): List<FoundWater> = waters.map { w ->
        if (w.kind.isStream) return@map w
        fun near(p: LatLng) = w.contains(p) || Geo.miles(p, w.center) <= NEAR_MI
        val c = curated.filter { near(it.at) }.minByOrNull { Geo.miles(it.at, w.center) }
        val withCurated = if (c != null) w.copy(curated = CuratedInfo(c.name, c.species, c.specialRegs)) else w
        when {
            w.name != null -> withCurated
            c != null -> withCurated.copy(name = c.name, nameSource = NameSource.CURATED)
            else -> osm.filter { near(it.at) }.minByOrNull { Geo.miles(it.at, w.center) }
                ?.let { withCurated.copy(name = it.name, nameSource = NameSource.OSM) } ?: withCurated
        }
    }
}

/** What to show in the list and on the map. */
object ReconList {
    enum class Filter(val label: String) {
        ALL("All water"), LAKES("Lakes & ponds"), STREAMS("Rivers & creeks"), PUBLIC("Public land"), NAMED("Has a name"), SAVED("My spots")
    }

    /** Unnamed ponds under an acre are folded behind "Show small ponds" (still drawn on the map). */
    fun isSmallUnnamed(w: FoundWater) = !w.kind.isStream && w.name == null && (w.acres ?: 0.0) < 1.0

    fun matches(w: FoundWater, f: Filter, access: AccessLevel?, saved: Boolean, query: String): Boolean {
        val okFilter = when (f) {
            Filter.ALL -> true
            Filter.LAKES -> !w.kind.isStream
            Filter.STREAMS -> w.kind.isStream
            Filter.PUBLIC -> access == AccessLevel.OPEN || access == AccessLevel.LIMITED
            Filter.NAMED -> w.hasRealName
            Filter.SAVED -> saved
        }
        return okFilter && (query.isBlank() || w.displayName.contains(query.trim(), ignoreCase = true))
    }

    /** Lakes from two sources can overlap: drop an OpenStreetMap outline whose center is inside a USGS one. */
    fun dedupe(waters: List<FoundWater>): List<FoundWater> {
        val usgs = waters.filter { it.source != WaterSource.OPENSTREETMAP && !it.kind.isStream }
        val noOsmDupes = waters.filter { w -> w.source != WaterSource.OPENSTREETMAP || usgs.none { it.contains(w.center) } }
        // USGS sometimes stores one lake as two overlapping outlines: keep the bigger one.
        return noOsmDupes.filter { w ->
            w.kind.isStream || noOsmDupes.none { o ->
                o !== w && !o.kind.isStream && (o.acres ?: 0.0) > (w.acres ?: 0.0) &&
                    (o.contains(w.center) || w.contains(o.center)) &&
                    (w.name == null || o.name == null || w.name == o.name)
            }
        }
    }
}
