package com.fishintuition.core.water

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class LatLng(val lat: Double, val lon: Double)

object Geo {
    private const val EARTH_MI = 3958.8

    fun miles(a: LatLng, b: LatLng): Double {
        val r = PI / 180
        val dLat = (b.lat - a.lat) * r
        val dLon = (b.lon - a.lon) * r
        val h = sin(dLat / 2).let { it * it } + cos(a.lat * r) * cos(b.lat * r) * sin(dLon / 2).let { it * it }
        return 2 * EARTH_MI * asin(sqrt(h))
    }

    /** Ray casting; [ring] may or may not repeat its first point. */
    fun inRing(p: LatLng, ring: List<LatLng>): Boolean {
        var inside = false
        var j = ring.size - 1
        for (i in ring.indices) {
            val a = ring[i]
            val b = ring[j]
            if ((a.lat > p.lat) != (b.lat > p.lat) &&
                p.lon < (b.lon - a.lon) * (p.lat - a.lat) / (b.lat - a.lat) + a.lon
            ) inside = !inside
            j = i
        }
        return inside
    }

    /**
     * Closest point to [p] on a chain of points (a shoreline or a creek).
     * Uses a flat local projection, which is accurate to a few feet at these distances.
     */
    fun nearestOn(p: LatLng, pts: List<LatLng>, closed: Boolean): LatLng? {
        if (pts.isEmpty()) return null
        if (pts.size == 1) return pts[0]
        val kx = cos(p.lat * PI / 180)
        var best: LatLng? = null
        var bestD = Double.MAX_VALUE
        val n = if (closed) pts.size else pts.size - 1
        for (i in 0 until n) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            val ax = (a.lon - p.lon) * kx; val ay = a.lat - p.lat
            val bx = (b.lon - p.lon) * kx; val by = b.lat - p.lat
            val dx = bx - ax; val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
            val cx = ax + t * dx; val cy = ay + t * dy
            val d = cx * cx + cy * cy
            if (d < bestD) {
                bestD = d
                best = LatLng(a.lat + t * (b.lat - a.lat), a.lon + t * (b.lon - a.lon))
            }
        }
        return best
    }
}
