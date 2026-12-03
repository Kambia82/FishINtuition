package com.fishintuition.core

import com.fishintuition.core.engine.FishingIntelligenceEngine
import com.fishintuition.core.engine.UserLocationAnchor
import com.fishintuition.core.engine.WaterDiscoveryEngine
import com.fishintuition.core.model.AccessStatus
import com.fishintuition.core.model.EnvironmentalConditions
import com.fishintuition.core.model.PressureTrend
import com.fishintuition.core.model.SpeciesCatalog
import com.fishintuition.core.model.TimeOfDay
import com.fishintuition.core.model.WaterCatalog
import com.fishintuition.core.model.WaterClarity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 1 checks: the logic shows only what it actually knows. Plain JVM, no Android. */
class HonestyTest {

    private val engine = FishingIntelligenceEngine()
    private val bass = SpeciesCatalog.allSpecies.first { it.id == "largemouth_bass" }
    private val water = WaterCatalog.presetWaters.first()

    @Test
    fun `engine always returns plans A B C`() {
        val rec = engine.generateRecommendation(bass, water, EnvironmentalConditions(), emptyList())
        assertEquals(listOf("A", "B", "C"), rec.tacticalPlans.map { it.planLetter })
    }

    @Test
    fun `conditions start empty`() {
        val c = EnvironmentalConditions()
        assertNull(c.waterTempF); assertNull(c.barometerInHg); assertNull(c.pressureTrend)
        assertNull(c.waterClarity); assertNull(c.season); assertTrue(c.nothingSet)
    }

    @Test
    fun `time of day follows the clock`() {
        assertEquals(TimeOfDay.DAWN, TimeOfDay.fromHour(6))
        assertEquals(TimeOfDay.MORNING, TimeOfDay.fromHour(9))
        assertEquals(TimeOfDay.MIDDAY, TimeOfDay.fromHour(13))
        assertEquals(TimeOfDay.AFTERNOON, TimeOfDay.fromHour(16))
        assertEquals(TimeOfDay.DUSK, TimeOfDay.fromHour(19))
        assertEquals(TimeOfDay.NIGHT, TimeOfDay.fromHour(23))
        assertEquals(TimeOfDay.NIGHT, TimeOfDay.fromHour(2))
    }

    @Test
    fun `plan with nothing set never quotes a number it doesn't have`() {
        val rec = engine.generateRecommendation(bass, water, EnvironmentalConditions(timeOfDay = TimeOfDay.MIDDAY), emptyList())
        val all = listOf(rec.scientificExplanation, rec.primaryColors.rationale) + rec.tacticalPlans.map { it.conditionTrigger }
        all.forEach { text ->
            assertFalse(text, text.contains("null"))
            assertFalse(text, text.contains("inHg"))
            assertFalse(text, text.contains("°F"))
        }
        assertTrue(rec.scientificExplanation.contains("isn't set"))
        assertTrue(rec.primaryColors.rationale.contains("isn't set"))
    }

    @Test
    fun `set conditions still drive the plan`() {
        val falling = engine.generateRecommendation(
            bass, water,
            EnvironmentalConditions(pressureTrend = PressureTrend.FALLING_PREFRONTAL, waterClarity = WaterClarity.STAINED, waterTempF = 70),
            emptyList()
        )
        assertTrue(falling.primaryLureName.contains("ChatterBait"))
        assertTrue(falling.scientificExplanation.contains("70°F"))
        val cold = engine.generateRecommendation(bass, water, EnvironmentalConditions(waterTempF = 45), emptyList())
        assertTrue(cold.primaryLureName.contains("Finesse Jig"))
    }

    @Test
    fun `no invented waters and no made-up location`() {
        assertNull(WaterDiscoveryEngine.resolveLocation("Nowhereville"))
        assertNull(WaterDiscoveryEngine.resolveLocation("99999"))
        assertTrue(WaterDiscoveryEngine.resolveLocation("63101") != null)
        val phoenix = UserLocationAnchor("Phoenix", 33.4484, -112.0740)
        assertTrue(WaterDiscoveryEngine.findNearbyWaters(phoenix, WaterCatalog.presetWaters).isEmpty())
    }

    @Test
    fun `catalog makes no verified-access claims`() {
        WaterCatalog.presetWaters.forEach {
            assertEquals(AccessStatus.UNKNOWN_ACCESS, it.accessStatus)
            assertNull(it.maxDepthFt)
        }
        assertEquals(4, WaterCatalog.presetWaters.size)
    }
}
