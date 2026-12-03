package com.fishintuition.app.ui.map

import com.fishintuition.app.data.weather.OkHttpGet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * The three looks for the Recon map. All free, no keys:
 * - Satellite: USGS National Map imagery (public domain) with street and place
 *   names from OpenFreeMap drawn on top.
 * - Map: OpenFreeMap "Liberty" (OpenStreetMap data), a Google-like street map.
 * - Topo: USGS topo raster (contours, boat ramps, parks).
 */
enum class MapLook(val label: String) { SATELLITE("Satellite"), MAP("Map"), TOPO("Topo") }

object MapStyles {
    const val LIBERTY = "https://tiles.openfreemap.org/styles/liberty"
    const val GLYPHS = "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf"
    const val FONT = "Noto Sans Regular"
    private const val IMAGERY = "https://basemap.nationalmap.gov/arcgis/rest/services/USGSImageryOnly/MapServer/tile/{z}/{y}/{x}"
    private const val TOPO = "https://basemap.nationalmap.gov/arcgis/rest/services/USGSTopo/MapServer/tile/{z}/{y}/{x}"

    private var libertyCache: String? = null

    /** A style made of one raster layer; glyphs are set so our own labels still draw. */
    fun raster(tiles: String, attribution: String, maxZoom: Int = 16): String = JSONObject()
        .put("version", 8)
        .put("glyphs", GLYPHS)
        .put("sources", JSONObject().put("base", rasterSource(tiles, attribution, maxZoom)))
        .put("layers", JSONArray().put(JSONObject().put("id", "base").put("type", "raster").put("source", "base")))
        .toString()

    private fun rasterSource(tiles: String, attribution: String, maxZoom: Int) = JSONObject()
        .put("type", "raster")
        .put("tiles", JSONArray().put(tiles))
        .put("tileSize", 256)
        .put("maxzoom", maxZoom)
        .put("attribution", attribution)

    /**
     * Liberty cut down to road lines and labels, recolored to read on photos,
     * over USGS imagery. Kept in sync with the NovaCast web version.
     */
    fun satelliteHybrid(liberty: String): String {
        val style = JSONObject(liberty)
        style.getJSONObject("sources").put("usgs-imagery", rasterSource(IMAGERY, "USGS The National Map", 16))
        val old = style.getJSONArray("layers")
        val kept = JSONArray().put(JSONObject().put("id", "usgs-imagery").put("type", "raster").put("source", "usgs-imagery"))
        for (i in 0 until old.length()) {
            val l = old.getJSONObject(i)
            val id = l.optString("id")
            val type = l.optString("type")
            if (id.startsWith("poi")) continue
            when {
                type == "symbol" -> {
                    val paint = l.optJSONObject("paint") ?: JSONObject().also { l.put("paint", it) }
                    paint.put("text-color", "#ffffff")
                    paint.put("text-halo-color", "rgba(0,0,0,0.85)")
                    paint.put("text-halo-width", 1.4)
                    paint.remove("icon-opacity")
                    kept.put(l)
                }
                type == "line" && (id.contains("road") || id.contains("highway") || id.contains("bridge") || id.contains("tunnel")) -> {
                    val paint = l.optJSONObject("paint") ?: JSONObject().also { l.put("paint", it) }
                    paint.put("line-opacity", 0.55)
                    kept.put(l)
                }
            }
        }
        style.put("layers", kept)
        return style.toString()
    }

    /** Style JSON for [look]. Falls back to plain imagery or OSM raster if the vector style can't load. */
    suspend fun json(look: MapLook): String = when (look) {
        MapLook.TOPO -> raster(TOPO, "USGS The National Map")
        MapLook.SATELLITE -> liberty()?.let { runCatching { satelliteHybrid(it) }.getOrNull() }
            ?: raster(IMAGERY, "USGS The National Map")
        MapLook.MAP -> liberty()
            ?: raster("https://tile.openstreetmap.org/{z}/{x}/{y}.png", "© OpenStreetMap contributors", 19)
    }

    private suspend fun liberty(): String? = libertyCache ?: withContext(Dispatchers.IO) {
        runCatching { OkHttpGet(10).get(LIBERTY, emptyMap()) }.getOrNull()?.also { libertyCache = it }
    }
}
