package com.fishintuition.app.data.location

import android.content.Context
import android.location.Geocoder
import com.fishintuition.core.engine.UserLocationAnchor
import com.fishintuition.core.engine.WaterDiscoveryEngine
import java.util.Locale

/**
 * City / ZIP / place search. Uses the phone's own geocoder (free, works for
 * any U.S. place), limited to the U.S. Falls back to the app's small built-in
 * list only when the phone has no geocoder. Returns null when nothing is
 * found: never a stand-in location.
 */
object PlaceSearch {
    // Box around the U.S., Alaska and Hawaii included.
    private const val SOUTH = 18.0
    private const val WEST = -180.0
    private const val NORTH = 72.0
    private const val EAST = -65.0

    /** Blocking: call off the main thread. */
    @Suppress("DEPRECATION")
    fun search(context: Context, query: String): UserLocationAnchor? {
        val q = query.trim()
        if (q.isEmpty()) return null
        if (Geocoder.isPresent()) {
            try {
                val hit = Geocoder(context, Locale.US)
                    .getFromLocationName(q, 1, SOUTH, WEST, NORTH, EAST)
                    ?.firstOrNull { it.countryCode == null || it.countryCode == "US" }
                if (hit != null) {
                    val label = listOfNotNull(
                        hit.locality ?: hit.subAdminArea ?: hit.featureName,
                        hit.adminArea
                    ).distinct().joinToString(", ").ifBlank { q }
                    return UserLocationAnchor(label, hit.latitude, hit.longitude, q)
                }
                return null
            } catch (e: Exception) {
                // Geocoder service down or offline: try the built-in list below.
            }
        }
        return WaterDiscoveryEngine.resolveLocation(q)
    }
}
