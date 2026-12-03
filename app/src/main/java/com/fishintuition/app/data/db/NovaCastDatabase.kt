package com.fishintuition.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.fishintuition.core.model.CatchLog
import com.fishintuition.core.model.GamePlan
import com.fishintuition.core.model.TackleItem

@Database(
    entities = [TackleItem::class, CatchLog::class, GamePlan::class, SavedSpot::class],
    version = 3,
    // Schemas are committed under app/schemas so every future change is reviewable
    // and migrations can be tested against the exact old shape.
    exportSchema = true
)
abstract class NovaCastDatabase : RoomDatabase() {
    abstract fun tackleDao(): TackleDao
    abstract fun catchDao(): CatchDao
    abstract fun gamePlanDao(): GamePlanDao
    abstract fun savedSpotDao(): SavedSpotDao

    companion object {
        const val DATABASE_NAME = "fishintuition.db"

        @Volatile
        private var INSTANCE: NovaCastDatabase? = null

        // A new install starts empty: no sample tackle, catches or plans.
        fun getDatabase(context: Context): NovaCastDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    NovaCastDatabase::class.java,
                    // New name with the new app ID (com.fishintuition.app): installs of the
                    // old AI Studio app keep their own separate database.
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                INSTANCE = instance
                instance
            }
        }

        /**
         * Version 1 seeded every install with sample tackle, two made-up catches
         * and a made-up plan, and stored catch conditions as required values.
         * This migration:
         *  - removes exactly those seeded rows (anything the angler added stays),
         *  - lets a catch's weight, length, water temp, pressure and clarity be empty ("Not set").
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for ((name, brand) in SEEDED_TACKLE) {
                    db.execSQL("DELETE FROM tackle_items WHERE name = ? AND brand = ?", arrayOf<Any>(name, brand))
                }
                db.execSQL(
                    "DELETE FROM catch_logs WHERE (waterBodyName = ? AND lureUsed = ?) OR (waterBodyName = ? AND lureUsed = ?)",
                    arrayOf<Any>(
                        "Lake Guntersville", "Z-Man ChatterBait Elite EVO",
                        "Mille Lacs Lake", "Ned Rig TRD with Finesse ShroomZ"
                    )
                )
                db.execSQL(
                    "DELETE FROM game_plans WHERE title = ? AND waterBodyName = ?",
                    arrayOf<Any>("Spring Pre-Spawn Blitz", "Lake Lanier")
                )

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `catch_logs_new` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`speciesName` TEXT NOT NULL, `weightLbs` REAL, `lengthInches` REAL, " +
                        "`lureUsed` TEXT NOT NULL, `lureColor` TEXT NOT NULL, `waterBodyName` TEXT NOT NULL, " +
                        "`waterTempF` INTEGER, `barometricPressureInHg` REAL, `waterClarity` TEXT, " +
                        "`timeOfDay` TEXT NOT NULL, `notes` TEXT NOT NULL, `timestampMillis` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "INSERT INTO catch_logs_new (id, speciesName, weightLbs, lengthInches, lureUsed, lureColor, " +
                        "waterBodyName, waterTempF, barometricPressureInHg, waterClarity, timeOfDay, notes, timestampMillis) " +
                        "SELECT id, speciesName, weightLbs, lengthInches, lureUsed, lureColor, waterBodyName, " +
                        "waterTempF, barometricPressureInHg, waterClarity, timeOfDay, notes, timestampMillis FROM catch_logs"
                )
                db.execSQL("DROP TABLE catch_logs")
                db.execSQL("ALTER TABLE catch_logs_new RENAME TO catch_logs")
            }
        }

        /** Version 3 adds the angler's saved spots (empty to start). */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `saved_spots` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL, " +
                        "`lat` REAL NOT NULL, `lon` REAL NOT NULL, `acres` REAL, `source` TEXT NOT NULL, `note` TEXT NOT NULL, " +
                        "`savedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
            }
        }

        /** (name, brand) of the sample tackle version 1 put in every tackle box. */
        private val SEEDED_TACKLE = listOf(
            "Senko 5\" Stick Worm" to "Gary Yamamoto",
            "KVD 1.5 Squarebill Crankbait" to "Strike King",
            "Z-Man ChatterBait Elite EVO" to "Z-Man",
            "Ned Rig TRD with Finesse ShroomZ" to "Z-Man",
            "Rapala Shad Rap (SR07)" to "Rapala",
            "Bobby's Perfect Frog" to "Snag Proof",
            "Keitech Swing Impact Fat 3.8\"" to "Keitech",
            "Rooster Tail Inline Spinner" to "Yakima Bait",
            "Micro Tube Jig" to "Strike King Mr. Crappie",
            "Weedless Gold Spoon" to "Johnson Silver Minnow",
            "Santee Cooper Rig with Circle Hook" to "Whisker Seeker",
            "Pheasant Tail Beadhead Nymph #16" to "Umpqua"
        )
    }
}
