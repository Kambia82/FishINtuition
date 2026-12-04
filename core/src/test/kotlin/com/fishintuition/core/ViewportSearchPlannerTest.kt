package com.fishintuition.core

import com.fishintuition.core.water.LatLng
import com.fishintuition.core.water.ViewportSearchPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewportSearchPlannerTest {
    @Test
    fun smallViewportUsesOneSearchAtItsCenter() {
        val points = ViewportSearchPlanner.centers(
            LatLng(38.70, -90.50),
            LatLng(38.72, -90.46)
        )
        assertEquals(1, points.size)
        assertEquals(38.71, points.single().lat, 1e-6)
        assertEquals(-90.48, points.single().lon, 1e-6)
    }

    @Test
    fun wideViewportUsesBoundedCoverageAndIncludesCenter() {
        val southwest = LatLng(38.0, -91.0)
        val northeast = LatLng(39.0, -89.0)
        val points = ViewportSearchPlanner.centers(southwest, northeast)
        assertTrue(points.size in 2..9)
        assertTrue(points.any { kotlin.math.abs(it.lat - 38.5) < 1e-6 && kotlin.math.abs(it.lon + 90.0) < 1e-6 })
    }

    @Test
    fun reversedCornersProduceSameCoverage() {
        val a = ViewportSearchPlanner.centers(LatLng(38.0, -91.0), LatLng(39.0, -89.0))
        val b = ViewportSearchPlanner.centers(LatLng(39.0, -89.0), LatLng(38.0, -91.0))
        assertEquals(a.toSet(), b.toSet())
    }
}
