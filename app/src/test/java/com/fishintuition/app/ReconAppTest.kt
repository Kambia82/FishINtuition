package com.fishintuition.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishintuition.app.data.water.TodaysWater
import com.fishintuition.app.data.water.TodaysWaterStore
import com.fishintuition.app.data.water.speciesIds
import com.fishintuition.app.data.water.toWaterBody
import com.fishintuition.app.ui.map.MapStyles
import com.fishintuition.core.model.AccessStatus
import com.fishintuition.core.model.DataSourceOrigin
import com.fishintuition.core.model.WaterCategory
import com.fishintuition.core.water.AccessInfo
import com.fishintuition.core.water.AccessLevel
import com.fishintuition.core.water.CuratedInfo
import com.fishintuition.core.water.FoundWater
import com.fishintuition.core.water.LatLng
import com.fishintuition.core.water.PublicArea
import com.fishintuition.core.water.WaterKind
import com.fishintuition.core.water.WaterSource
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReconAppTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `today's water survives a reopen and is forgotten after 18 hours`() {
        val store = TodaysWaterStore(context)
        val t0 = 1_000_000_000L
        store.set(TodaysWater("w1", "Pond off Durango Ct, Fenton", "POND", 38.5, -90.4, null, "USGS 3DHP", t0))
        // A fresh store = the app reopened after Android closed it.
        val again = TodaysWaterStore(context).get(now = t0 + 17 * 3_600_000L)
        assertEquals("Pond off Durango Ct, Fenton", again?.name)
        assertNull(again?.acres)
        assertNull(TodaysWaterStore(context).get(now = t0 + 19 * 3_600_000L))
        assertNull("expired entry is cleared", TodaysWaterStore(context).get(now = t0))
    }

    @Test
    fun `found water becomes the app's water body without invented facts`() {
        val w = FoundWater(
            id = "x", kind = WaterKind.LAKE, center = LatLng(38.7, -90.47), source = WaterSource.USGS_3DHP,
            name = "Creve Coeur Lake", acres = 327.7,
            curated = CuratedInfo("Creve Coeur Lake", listOf("Largemouth Bass", "Crappie", "Channel Catfish"), "15-inch bass minimum")
        )
        val open = AccessInfo(listOf(PublicArea("Creve Coeur Park", "Local park", "county", AccessLevel.OPEN)))
        val b = w.toWaterBody(open)
        assertEquals("Creve Coeur Lake", b.name)
        assertEquals(WaterCategory.RESERVOIR, b.category)
        assertEquals(DataSourceOrigin.USGS, b.dataOrigin)
        assertEquals(AccessStatus.VERIFIED_PUBLIC, b.accessStatus)
        assertEquals(listOf("largemouth_bass", "black_crappie", "channel_catfish"), b.primarySpecies)
        assertNull(b.maxDepthFt)

        val pond = FoundWater("p", WaterKind.POND, LatLng(38.5, -90.4), WaterSource.USGS_NHD, acres = 0.6)
        val pb = pond.toWaterBody(null)
        assertEquals("Pond (no official name)", pb.name)
        assertEquals(AccessStatus.UNKNOWN_ACCESS, pb.accessStatus)
        assertTrue(pb.primarySpecies.isEmpty())
        // "Not mapped as public" is not "private".
        assertEquals(AccessStatus.UNKNOWN_ACCESS, pond.toWaterBody(AccessInfo(emptyList())).accessStatus)
        assertEquals(listOf("smallmouth_bass", "rainbow_trout"), speciesIds(listOf("Smallmouth", "Trout")))
    }

    @Test
    fun `satellite look keeps road names and drops fills and shop icons`() {
        val liberty = """{"version":8,"sources":{"openmaptiles":{"type":"vector","url":"x"}},"glyphs":"g","layers":[
            {"id":"background","type":"background"},
            {"id":"park","type":"fill","source":"openmaptiles"},
            {"id":"highway_major","type":"line","source":"openmaptiles","paint":{"line-color":"#fff"}},
            {"id":"waterway","type":"line","source":"openmaptiles"},
            {"id":"poi_r1","type":"symbol","source":"openmaptiles"},
            {"id":"highway-name-major","type":"symbol","source":"openmaptiles","paint":{"text-color":"#333"}}]}"""
        val out = JSONObject(MapStyles.satelliteHybrid(liberty))
        val layers = out.getJSONArray("layers")
        val ids = (0 until layers.length()).map { layers.getJSONObject(it).getString("id") }
        assertEquals(listOf("usgs-imagery", "highway_major", "highway-name-major"), ids)
        assertEquals("#ffffff", layers.getJSONObject(2).getJSONObject("paint").getString("text-color"))
        assertTrue(out.getJSONObject("sources").has("usgs-imagery"))
        // Plain raster looks still carry glyphs so lake names draw.
        assertEquals(MapStyles.GLYPHS, JSONObject(MapStyles.raster("t/{z}/{x}/{y}", "a")).getString("glyphs"))
    }
}
