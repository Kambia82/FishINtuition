package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.NovaCastDatabase
import com.example.data.engine.FishingIntelligenceEngine
import com.example.data.engine.UserLocationAnchor
import com.example.data.engine.WaterDiscoveryEngine
import com.example.data.model.AccessStatus
import com.example.data.model.EnvironmentalConditions
import com.example.data.model.PressureTrend
import com.example.data.model.SpeciesCatalog
import com.example.data.model.TimeOfDay
import com.example.data.model.WaterCatalog
import com.example.data.model.WaterClarity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Phase 1 checks: the app shows only what it actually knows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HonestyTest {

    private val engine = FishingIntelligenceEngine()
    private val bass = SpeciesCatalog.allSpecies.first { it.id == "largemouth_bass" }
    private val water = WaterCatalog.presetWaters.first()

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

    @Test
    fun `migration removes seeded rows and keeps the angler's own`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-test.db"
        context.deleteDatabase(name)
        val path = context.getDatabasePath(name).also { it.parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            db.execSQL("CREATE TABLE IF NOT EXISTS `tackle_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `category` TEXT NOT NULL, `brand` TEXT NOT NULL, `color` TEXT NOT NULL, `weightOz` TEXT NOT NULL, `targetSpeciesSummary` TEXT NOT NULL, `bestWaterClarity` TEXT NOT NULL, `optimalDepthRange` TEXT NOT NULL, `presentationStyle` TEXT NOT NULL, `notes` TEXT NOT NULL, `inBox` INTEGER NOT NULL, `isFavorite` INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `catch_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `speciesName` TEXT NOT NULL, `weightLbs` REAL NOT NULL, `lengthInches` REAL NOT NULL, `lureUsed` TEXT NOT NULL, `lureColor` TEXT NOT NULL, `waterBodyName` TEXT NOT NULL, `waterTempF` INTEGER NOT NULL, `barometricPressureInHg` REAL NOT NULL, `waterClarity` TEXT NOT NULL, `timeOfDay` TEXT NOT NULL, `notes` TEXT NOT NULL, `timestampMillis` INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `game_plans` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `waterBodyName` TEXT NOT NULL, `targetSpecies` TEXT NOT NULL, `plannedDate` TEXT NOT NULL, `primaryPlanA` TEXT NOT NULL, `secondaryPlanB` TEXT NOT NULL, `emergencyFailsafePlanC` TEXT NOT NULL, `riggingChecklist` TEXT NOT NULL, `feedingWindowTarget` TEXT NOT NULL, `notes` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL)")
            val tackle = "INSERT INTO tackle_items (name, category, brand, color, weightOz, targetSpeciesSummary, bestWaterClarity, optimalDepthRange, presentationStyle, notes, inBox, isFavorite) VALUES (?, 'x', ?, 'x', 'x', 'x', 'Any', 'x', 'x', '', 1, 0)"
            db.execSQL(tackle, arrayOf("Senko 5\" Stick Worm", "Gary Yamamoto"))
            db.execSQL(tackle, arrayOf("Bobby's Perfect Frog", "Snag Proof"))
            db.execSQL(tackle, arrayOf("My Own Spinner", "Mepps"))
            val catch = "INSERT INTO catch_logs (speciesName, weightLbs, lengthInches, lureUsed, lureColor, waterBodyName, waterTempF, barometricPressureInHg, waterClarity, timeOfDay, notes, timestampMillis) VALUES ('Bass', 1, 1, ?, 'x', ?, 60, 30.0, 'Stained', 'Morning', '', 1)"
            db.execSQL(catch, arrayOf("Z-Man ChatterBait Elite EVO", "Lake Guntersville"))
            db.execSQL(catch, arrayOf("Ned Rig TRD with Finesse ShroomZ", "Mille Lacs Lake"))
            db.execSQL(catch, arrayOf("Senko", "Creve Coeur Lake"))
            val plan = "INSERT INTO game_plans (title, waterBodyName, targetSpecies, plannedDate, primaryPlanA, secondaryPlanB, emergencyFailsafePlanC, riggingChecklist, feedingWindowTarget, notes, createdAtMillis) VALUES (?, ?, 'Bass', '', '', '', '', '', '', '', 1)"
            db.execSQL(plan, arrayOf("Spring Pre-Spawn Blitz", "Lake Lanier"))
            db.execSQL(plan, arrayOf("My trip", "Simpson Park Lake"))
            db.version = 1
        }

        val room = Room.databaseBuilder(context, NovaCastDatabase::class.java, name)
            .addMigrations(NovaCastDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
        runBlocking {
            assertEquals(listOf("My Own Spinner"), room.tackleDao().getAllTackle().first().map { it.name })
            val catches = room.catchDao().getAllCatches().first()
            assertEquals(listOf("Creve Coeur Lake"), catches.map { it.waterBodyName })
            assertEquals(listOf("My trip"), room.gamePlanDao().getAllGamePlans().first().map { it.title })
            // New rows can leave conditions and size empty.
            room.catchDao().insertCatch(
                com.example.data.model.CatchLog(
                    speciesName = "Bluegill", weightLbs = null, lengthInches = null, lureUsed = "Worm",
                    lureColor = "", waterBodyName = "Pond", waterTempF = null, barometricPressureInHg = null,
                    waterClarity = null, timeOfDay = "Morning"
                )
            )
            assertEquals(2, room.catchDao().getAllCatches().first().size)
        }
        room.close()
    }
}
