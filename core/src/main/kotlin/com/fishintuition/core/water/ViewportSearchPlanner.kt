package com.fishintuition.core.water

import kotlin.math.ceil

/**
 * Builds a bounded set of point searches for a visible map rectangle.
 *
 * The current water endpoint searches a fixed radius around one coordinate.
 * Sampling a wide viewport at evenly spaced centers lets Recon cover the
 * visible map without requesting every pixel or issuing an unbounded grid.
 */
object ViewportSearchPlanner {
    private const val MAX_SAMPLES = 9
    private const val TARGET_SPACING_MILES = 12.0

    fun centers(southwest: LatLng, northeast: LatLng): List<LatLng> {
        val south = minOf(southwest.lat, northeast.lat)
        val north = maxOf(southwest.lat, northeast.lat)
        val west = minOf(southwest.lon, northeast.lon)
        val east = maxOf(southwest.lon, northeast.lon)
        val center = LatLng((south + north) / 2.0, (west + east) / 2.0)

        val verticalMiles = Geo.miles(LatLng(south, center.lon), LatLng(north, center.lon))
        val horizontalMiles = Geo.miles(LatLng(center.lat, west), LatLng(center.lat, east))
        val columns = ceil(horizontalMiles / TARGET_SPACING_MILES).toInt().coerceIn(1, 3)
        val rows = ceil(verticalMiles / TARGET_SPACING_MILES).toInt().coerceIn(1, 3)

        val points = LinkedHashMap<String, LatLng>()
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                val lat = if (rows == 1) center.lat else south + (row + 0.5) * (north - south) / rows
                val lon = if (columns == 1) center.lon else west + (column + 0.5) * (east - west) / columns
                val point = LatLng(lat, lon)
                points[key(point)] = point
            }
        }
        points[key(center)] = center
        return points.values.take(MAX_SAMPLES)
    }

    private fun key(point: LatLng) = "${"%.5f".format(java.util.Locale.US, point.lat)},${"%.5f".format(java.util.Locale.US, point.lon)}"
}
