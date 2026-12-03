package com.fishintuition.core

import com.fishintuition.core.water.AccessInfo
import com.fishintuition.core.water.AccessLevel
import com.fishintuition.core.water.Area
import com.fishintuition.core.water.FoundWater
import com.fishintuition.core.water.Geo
import com.fishintuition.core.water.LatLng
import com.fishintuition.core.water.NameSource
import com.fishintuition.core.water.Naming
import com.fishintuition.core.water.NearbyWater
import com.fishintuition.core.water.Osm
import com.fishintuition.core.water.PadUs
import com.fishintuition.core.water.ReconList
import com.fishintuition.core.water.WaterKind
import com.fishintuition.core.water.WaterSource
import com.fishintuition.core.water.WaterWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterTest {
    private fun fixture(n: String) = javaClass.getResource("/water/$n")!!.readText()
    private val searchPoint = LatLng(38.7135, -90.4815)

    // A 200 m × 200 m square "pond" centered on (38.0, -90.0).
    private val dLat = 100.0 / 111_132
    private val dLon = 100.0 / (111_320 * Math.cos(Math.toRadians(38.0)))
    private val square = listOf(
        LatLng(38.0 - dLat, -90.0 - dLon), LatLng(38.0 - dLat, -90.0 + dLon),
        LatLng(38.0 + dLat, -90.0 + dLon), LatLng(38.0 + dLat, -90.0 - dLon)
    )
    private val pond = FoundWater("p", WaterKind.POND, LatLng(38.0, -90.0), WaterSource.USGS_3DHP, acres = 9.9, rings = listOf(square))

    @Test
    fun parsesRealLakesFromTheServer() {
        val lakes = NearbyWater.parseLakes(fixture("nearby_creve_coeur.json"))!!
        assertEquals(30, lakes.size)
        assertTrue(lakes.all { it.rings.isNotEmpty() && it.source == WaterSource.USGS_3DHP })
        val creve = lakes.filter { it.name == "Creve Coeur Lake" }
        assertEquals(2, creve.size)
        assertTrue(creve.all { it.kind == WaterKind.LAKE })
        // Unnamed water stays unnamed and says so.
        val unnamed = lakes.first { it.name == null }
        assertTrue(unnamed.displayName.contains("no official name"))
    }

    @Test
    fun dedupeKeepsOneCreveCoeurLake() {
        val lakes = ReconList.dedupe(NearbyWater.parseLakes(fixture("nearby_creve_coeur.json"))!!)
        val creve = lakes.filter { it.name == "Creve Coeur Lake" }
        assertEquals(1, creve.size)
        assertEquals(327.7, creve[0].acres!!, 0.1)
    }

    @Test
    fun serverErrorIsNullNotEmpty() {
        assertNull(NearbyWater.parseLakes("""{"error":"service_unreachable"}"""))
        assertNull(NearbyWater.parseStreams("""{"error":"service_unreachable"}"""))
        assertNull(NearbyWater.parseLakes("<html>"))
    }

    @Test
    fun parsesRealStreams() {
        val s = NearbyWater.parseStreams(fixture("streams_creve_coeur.json"))!!
        assertEquals(listOf("Creve Coeur Creek", "Louiselle Creek", "Missouri River", "Taylor Branch"), s.map { it.name })
        assertEquals(WaterKind.RIVER, s.first { it.name == "Missouri River" }.kind)
        assertEquals(WaterKind.CREEK, s.first().kind)
        assertTrue(s.all { it.lines.isNotEmpty() })
    }

    @Test
    fun padUsRealAnswer() {
        val areas = PadUs.parse(fixture("padus_creve_coeur.json"))!!
        assertEquals("Creve Coeur Lake Memorial Park", areas[0].name)
        assertEquals(AccessLevel.OPEN, areas[0].level)
        assertEquals("Local park", areas[0].kind)
        assertEquals("county", areas[0].manager)
        assertEquals(AccessLevel.OPEN, AccessInfo(areas).level)
    }

    @Test
    fun padUsUnknownAccessIsNotPublic() {
        val json = """{"features":[{"attributes":{"Unit_Nm":"Somewhere","Pub_Access":"UK","Des_Tp":"LP"}}]}"""
        val info = AccessInfo(PadUs.parse(json)!!)
        assertNull(info.level)
        assertTrue(info.summary().contains("could be private"))
        assertNull(PadUs.parse("""{"error":{"code":400}}"""))
    }

    @Test
    fun osmAccessParksAndPiers() {
        val json = """{"elements":[
          {"type":"area","tags":{"leisure":"park","name":"Lone Elk County Park","operator":"St. Louis County"}},
          {"type":"area","tags":{"leisure":"park","name":"Members Club","access":"members"}},
          {"type":"node","tags":{"leisure":"slipway"}},
          {"type":"way","tags":{"man_made":"pier"}},
          {"type":"node","tags":{"leisure":"fishing"}}]}"""
        val info = Osm.parseAccess(json)!!
        assertEquals(AccessLevel.OPEN, info.level)
        assertEquals(AccessLevel.CLOSED, info.areas.last().level)
        assertEquals(listOf("Boat ramp", "Pier / dock", "Marked fishing spot"), info.facilities)
    }

    @Test
    fun namingUsesCuratedThenOsmAndNeverInvents() {
        val osmJson = """{"elements":[{"type":"way","tags":{"name":"Durango Pond"},"center":{"lat":38.0001,"lon":-90.0001}},
            {"type":"way","tags":{"name":"Far Lake"},"center":{"lat":38.2,"lon":-90.2}}]}"""
        val osm = Osm.parseNames(osmJson)!!
        val far = FoundWater("f", WaterKind.POND, LatLng(38.5, -90.5), WaterSource.USGS_3DHP, acres = 0.4)
        val named = Naming.apply(listOf(pond, far), emptyList(), osm)
        assertEquals("Durango Pond", named[0].name)
        assertEquals(NameSource.OSM, named[0].nameSource)
        assertNull(named[1].name)
        assertEquals("Pond (no official name)", named[1].displayName)

        val curated = listOf(Naming.Curated("Busch Lake 33", LatLng(38.0, -90.0), listOf("largemouth_bass"), "Daily limit 4"))
        val c = Naming.apply(listOf(pond), curated, osm)[0]
        assertEquals("Busch Lake 33", c.name)
        assertEquals(NameSource.CURATED, c.nameSource)
        assertEquals("Daily limit 4", c.curated!!.specialRegs)
    }

    @Test
    fun directionsGoToTheNearestShoreNotTheMiddle_NC_D3() {
        val from = LatLng(38.0, -89.99) // east of the pond
        val target = pond.shoreTarget(from)
        assertEquals(38.0, target.lat, 1e-6)
        assertEquals(-90.0 + dLon, target.lon, 1e-6) // the east bank
        assertTrue(pond.milesFrom(from) < Geo.miles(from, pond.center))
        assertEquals(pond.center, pond.shoreTarget(null))
    }

    @Test
    fun creekDirectionsGoToTheClosestPointOnTheCreek() {
        val creek = FoundWater("c", WaterKind.CREEK, LatLng(38.0, -90.0), WaterSource.USGS_NHD, name = "Test Creek",
            lines = listOf(listOf(LatLng(38.0, -90.1), LatLng(38.0, -89.9))))
        val t = creek.shoreTarget(LatLng(38.01, -90.05))
        assertEquals(38.0, t.lat, 1e-9)
        assertEquals(-90.05, t.lon, 1e-6)
    }

    @Test
    fun geometryHelpers() {
        assertTrue(pond.contains(LatLng(38.0, -90.0)))
        assertFalse(pond.contains(LatLng(38.01, -90.0)))
        assertEquals(9.88, Area.acres(square), 0.05) // 200 m × 200 m = 9.88 acres
        assertEquals(0.0, Geo.miles(searchPoint, searchPoint), 1e-9)
    }

    @Test
    fun overpassBackupSearch() {
        val json = """{"elements":[
          {"type":"way","id":7,"nodes":[1,2,3,4],"tags":{"natural":"water","name":"Backup Pond"}},
          {"type":"node","id":1,"lat":${square[0].lat},"lon":${square[0].lon}},
          {"type":"node","id":2,"lat":${square[1].lat},"lon":${square[1].lon}},
          {"type":"node","id":3,"lat":${square[2].lat},"lon":${square[2].lon}},
          {"type":"node","id":4,"lat":${square[3].lat},"lon":${square[3].lon}}]}"""
        val w = Osm.parseWaters(json, LatLng(38.0, -90.0))!!.single()
        assertEquals("Backup Pond", w.name)
        assertEquals(WaterSource.OPENSTREETMAP, w.source)
        assertEquals(9.9, w.acres!!, 0.1)
    }

    @Test
    fun filtersAndWords() {
        val small = pond.copy(id = "s", acres = 0.4)
        assertTrue(ReconList.isSmallUnnamed(small))
        assertTrue(ReconList.matches(pond, ReconList.Filter.LAKES, null, false, ""))
        assertFalse(ReconList.matches(pond, ReconList.Filter.PUBLIC, null, false, ""))
        assertTrue(ReconList.matches(pond, ReconList.Filter.PUBLIC, AccessLevel.LIMITED, false, ""))
        assertFalse(ReconList.matches(pond, ReconList.Filter.NAMED, null, false, ""))
        assertEquals("Small lake · 10 acres (about 8 football fields)", WaterWords.size(pond))
        assertEquals("Small pond · 0.4 acres (about 1 football field)", WaterWords.size(small))
        assertEquals("528 ft", WaterWords.distance(0.09999))
        assertNotNull(NearbyWater.lakesUrl(searchPoint))
    }
}
