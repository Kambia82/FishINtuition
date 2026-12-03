package com.fishintuition.core.water

import com.squareup.moshi.Moshi

/** Small helpers over Moshi's untyped parsing (maps, lists, doubles). */
internal object Json {
    private val adapter = Moshi.Builder().build().adapter(Any::class.java)

    fun obj(json: String): Map<*, *>? = try { adapter.fromJson(json) as? Map<*, *> } catch (e: Exception) { null }
    fun map(v: Any?): Map<*, *>? = v as? Map<*, *>
    fun list(v: Any?): List<*> = v as? List<*> ?: emptyList<Any>()
    fun num(v: Any?): Double? = (v as? Number)?.toDouble() ?: (v as? String)?.toDoubleOrNull()
    fun str(v: Any?): String? = (v as? String)?.trim()?.takeIf { it.isNotEmpty() && it != "None" && it != "null" }

    /** GeoJSON [lon, lat] list → LatLng list. */
    fun ring(v: Any?): List<LatLng> = list(v).mapNotNull { p ->
        val c = list(p)
        val lon = num(c.getOrNull(0)); val lat = num(c.getOrNull(1))
        if (lat != null && lon != null) LatLng(lat, lon) else null
    }
}
