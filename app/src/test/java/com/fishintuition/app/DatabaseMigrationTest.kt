package com.fishintuition.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fishintuition.app.data.db.NovaCastDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DatabaseMigrationTest {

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
            .addMigrations(NovaCastDatabase.MIGRATION_1_2, NovaCastDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
        runBlocking {
            assertEquals(listOf("My Own Spinner"), room.tackleDao().getAllTackle().first().map { it.name })
            val catches = room.catchDao().getAllCatches().first()
            assertEquals(listOf("Creve Coeur Lake"), catches.map { it.waterBodyName })
            assertEquals(listOf("My trip"), room.gamePlanDao().getAllGamePlans().first().map { it.title })
            // New rows can leave conditions and size empty.
            room.catchDao().insertCatch(
                com.fishintuition.core.model.CatchLog(
                    speciesName = "Bluegill", weightLbs = null, lengthInches = null, lureUsed = "Worm",
                    lureColor = "", waterBodyName = "Pond", waterTempF = null, barometricPressureInHg = null,
                    waterClarity = null, timeOfDay = "Morning"
                )
            )
            assertEquals(2, room.catchDao().getAllCatches().first().size)
            // Version 3 adds saved spots.
            room.savedSpotDao().save(com.fishintuition.app.data.db.SavedSpot("w1", "Suson Park Lake", "LAKE", 38.5, -90.3, 6.0, "USGS NHD"))
            room.savedSpotDao().setNote("w1", "north bank by the oak")
            assertEquals("north bank by the oak", room.savedSpotDao().all().first().single().note)
        }
        room.close()
    }
}
