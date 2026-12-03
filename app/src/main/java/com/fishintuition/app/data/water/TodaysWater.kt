package com.fishintuition.app.data.water

import android.content.Context
import org.json.JSONObject

/**
 * The water the angler is heading to or fishing today. Saved when they tap
 * Directions or Fish here, so the app reopens to it after a trip to the maps
 * app (Android may close the app meanwhile). Forgotten after 18 hours.
 */
data class TodaysWater(
    val id: String,
    val name: String,
    val kind: String,
    val lat: Double,
    val lon: Double,
    val acres: Double?,
    val source: String,
    val savedAtMillis: Long
)

class TodaysWaterStore(context: Context) {
    private val prefs = context.getSharedPreferences("todays_water", Context.MODE_PRIVATE)

    fun get(now: Long = System.currentTimeMillis()): TodaysWater? {
        val raw = prefs.getString(KEY, null) ?: return null
        return try {
            val o = JSONObject(raw)
            val w = TodaysWater(
                o.getString("id"), o.getString("name"), o.getString("kind"), o.getDouble("lat"), o.getDouble("lon"),
                if (o.isNull("acres")) null else o.getDouble("acres"), o.getString("source"), o.getLong("savedAt")
            )
            if (now - w.savedAtMillis > MAX_AGE_MS) { clear(); null } else w
        } catch (e: Exception) {
            clear(); null
        }
    }

    fun set(w: TodaysWater) {
        val o = JSONObject()
            .put("id", w.id).put("name", w.name).put("kind", w.kind).put("lat", w.lat).put("lon", w.lon)
            .put("acres", w.acres ?: JSONObject.NULL).put("source", w.source).put("savedAt", w.savedAtMillis)
        prefs.edit().putString(KEY, o.toString()).apply()
    }

    fun clear() { prefs.edit().remove(KEY).apply() }

    companion object {
        private const val KEY = "water"
        const val MAX_AGE_MS = 18 * 60 * 60 * 1000L
    }
}
