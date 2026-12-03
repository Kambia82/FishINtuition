package com.fishintuition.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fishintuition.app.data.db.NovaCastDatabase
import com.fishintuition.app.data.repository.NovaCastRepository
import com.fishintuition.core.conditions.Sky
import com.fishintuition.core.conditions.WeatherReading
import com.fishintuition.core.conditions.WeatherSource
import com.fishintuition.core.model.PressureTrend
import com.fishintuition.core.model.WaterTempSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ApplyWeatherTest {

    private fun repo(): NovaCastRepository {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NovaCastDatabase::class.java).allowMainThreadQueries().build()
        return NovaCastRepository(db)
    }

    @Test
    fun `weather fills air wind sky pressure and never water temperature`() {
        val r = repo()
        r.updateWaterTemp(52)
        r.applyWeather(
            WeatherReading(
                source = WeatherSource.OPEN_METEO, observedAtMs = 0L, airTempF = 47, windMph = 10, windFromDeg = 315,
                sky = Sky.PARTLY, pressureHpa = 1018.6, pressureTrend = PressureTrend.RISING_POSTFRONTAL,
                waterTempEstimateF = 46
            )
        )
        val c = r.conditions.value
        assertEquals(47, c.airTempF)
        assertEquals(10, c.windSpeedMph)
        assertEquals("NW", c.windFrom)
        assertEquals("Partly cloudy", c.skyCover)
        assertEquals(30.08, c.barometerInHg!!, 0.001)
        assertEquals(PressureTrend.RISING_POSTFRONTAL, c.pressureTrend)
        assertTrue(c.weatherSource!!.startsWith("Open-Meteo"))
        // The angler's own water reading is untouched; the estimate is only offered.
        assertEquals(52, c.waterTempF)
        assertEquals(WaterTempSource.MEASURED, c.waterTempSource)
    }

    @Test
    fun `missing weather values become not set instead of leftovers`() {
        val r = repo()
        r.updatePressure(30.10, PressureTrend.STEADY_HIGH)
        r.applyWeather(
            WeatherReading(
                source = WeatherSource.NWS, observedAtMs = null, airTempF = 62, windMph = null, windFromDeg = null,
                sky = null, pressureHpa = null, pressureTrend = null, stationName = "St. Louis Downtown Airport"
            )
        )
        val c = r.conditions.value
        assertEquals(62, c.airTempF)
        assertNull(c.windSpeedMph)
        assertNull(c.skyCover)
        assertNull(c.barometerInHg)
        assertNull(c.pressureTrend)
        assertNull(c.waterTempF)
        assertEquals("National Weather Service (St. Louis Downtown Airport)", c.weatherSource)
    }
}
