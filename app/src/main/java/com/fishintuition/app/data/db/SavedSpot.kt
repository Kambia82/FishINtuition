package com.fishintuition.app.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** A water the angler saved from the map. Private: stays on the phone. */
@Entity(tableName = "saved_spots")
data class SavedSpot(
    /** The water's id from the search, or "pick:lat,lon" for a spot picked on the map. */
    @PrimaryKey val id: String,
    val name: String,
    /** WaterKind name: POND, LAKE, RIVER, CREEK. */
    val kind: String,
    val lat: Double,
    val lon: Double,
    val acres: Double?,
    /** Where the water came from, e.g. "USGS 3DHP". */
    val source: String,
    val note: String = "",
    val savedAtMillis: Long = System.currentTimeMillis()
)

@Dao
interface SavedSpotDao {
    @Query("SELECT * FROM saved_spots ORDER BY savedAtMillis DESC")
    fun all(): Flow<List<SavedSpot>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(spot: SavedSpot)

    @Query("DELETE FROM saved_spots WHERE id = :id")
    suspend fun remove(id: String)

    @Query("UPDATE saved_spots SET note = :note WHERE id = :id")
    suspend fun setNote(id: String, note: String)
}
