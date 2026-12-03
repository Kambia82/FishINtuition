package com.fishintuition.core

import com.fishintuition.core.conditions.Astro
import com.fishintuition.core.conditions.BroadSeason
import com.fishintuition.core.conditions.HttpGet
import com.fishintuition.core.conditions.MoonPhaseName
import com.fishintuition.core.conditions.Nws
import com.fishintuition.core.conditions.OpenMeteo
import com.fishintuition.core.conditions.SeasonGuide
import com.fishintuition.core.conditions.Sky
import com.fishintuition.core.conditions.SunTimes
import com.fishintuition.core.conditions.WeatherMath
import com.fishintuition.core.conditions.WeatherResult
import com.fishintuition.core.conditions.WeatherService
import com.fishintuition.core.conditions.WeatherSource
import com.fishintuition.core.model.PressureTrend
import com.fishintuition.core.model.Season
import com.fishintuition.core.model.TimeOfDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs

class ConditionsTest {
    private val chicago = TimeZone.getTimeZone("America/Chicago")
    private fun fixture(name: String) = javaClass.getResource("/weather/$name")!!.readText()

    private fun localMinutes(ms: Long, zone: TimeZone): Int {
        val c = Calendar.getInstance(zone).apply { timeInMillis = ms }
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    }

    private fun utc(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0) =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(y, mo - 1, d, h, mi) }.timeInMillis

    // --- Sun -------------------------------------------------------------

    @Test
    fun stLouisSunriseSunset_2026_11_27() {
        // Published: sunrise 6:57 AM, sunset 4:42 PM CST.
        val sun = Astro.sunTimes(2026, 11, 27, 38.627, -90.1994, chicago)
        assertTrue(abs(localMinutes(sun.sunriseMs!!, chicago) - (6 * 60 + 57)) <= 2)
        assertTrue(abs(localMinutes(sun.sunsetMs!!, chicago) - (16 * 60 + 42)) <= 2)
    }

    @Test
    fun arcticWinterHasNoSunrise() {
        val sun = Astro.sunTimes(2026, 12, 21, 71.29, -156.79, TimeZone.getTimeZone("America/Anchorage"))
        assertNull(sun.sunriseMs)
        assertEquals(SunTimes.Polar.SUN_DOWN_ALL_DAY, sun.polar)
    }

    @Test
    fun slotsFollowRealSunriseAndSunset() {
        val noon = utc(2026, 11, 27, 18) // 12:00 CST
        val slots = Astro.daySlots(noon, 38.627, -90.1994, chicago)
        assertFalse(slots.approximate)
        val sunrise = slots.sun!!.sunriseMs!!
        assertEquals(TimeOfDay.DAWN, slots.slotAt(sunrise))
        assertEquals(TimeOfDay.MIDDAY, slots.slotAt(noon))
        assertEquals(TimeOfDay.DUSK, slots.slotAt(slots.sun!!.sunsetMs!!))
        assertEquals(TimeOfDay.NIGHT, slots.slotAt(utc(2026, 11, 28, 4))) // 10 PM CST
        assertEquals(TimeOfDay.AFTERNOON, slots.slotAt(utc(2026, 11, 27, 21, 30))) // 3:30 PM CST
    }

    @Test
    fun noLocationUsesStandardTimeLongitude_NC_D5() {
        // In July, Chicago is on daylight time (UTC-5). The rough guess must
        // use the standard offset (UTC-6 → 90°W), not 75°W.
        val july = utc(2026, 7, 15, 17)
        val guess = Astro.daySlots(july, null, null, chicago)
        assertTrue(guess.approximate)
        val at90 = Astro.sunTimes(july, 38.5, -90.0, chicago)
        assertEquals(at90.sunriseMs, guess.sun!!.sunriseMs)
    }

    // --- Moon ------------------------------------------------------------

    @Test
    fun moonPhasesOnKnownDates() {
        assertEquals(MoonPhaseName.FULL, Astro.moon(utc(2026, 11, 24, 15)).phase) // full moon 2026-11-24
        assertEquals(MoonPhaseName.NEW, Astro.moon(utc(2026, 12, 9, 12)).phase) // new moon 2026-12-09
        val full = Astro.moon(utc(2026, 11, 24, 15))
        assertTrue(full.illumination > 0.99)
        assertTrue(full.strong)
        assertEquals(MoonPhaseName.WANING_GIBBOUS, Astro.moon(utc(2026, 11, 27, 18)).phase)
    }

    // --- Season (NC-D1) --------------------------------------------------

    @Test
    fun broadSeasonMonthRanges_NC_D1() {
        assertEquals(BroadSeason.WINTER, SeasonGuide.broad(2))
        assertEquals(BroadSeason.SPRING, SeasonGuide.broad(3))
        assertEquals(BroadSeason.SPRING, SeasonGuide.broad(5))
        assertEquals(BroadSeason.SUMMER, SeasonGuide.broad(6))
        assertEquals(BroadSeason.SUMMER, SeasonGuide.broad(8))
        assertEquals(BroadSeason.FALL, SeasonGuide.broad(9))
        assertEquals(BroadSeason.FALL, SeasonGuide.broad(11))
        assertEquals(BroadSeason.WINTER, SeasonGuide.broad(12))
    }

    @Test
    fun seasonTextAndLatitudeNote() {
        assertEquals("Late fall", SeasonGuide.seasonNow(11, 38.6).title)
        assertNull(SeasonGuide.seasonNow(11, 38.6).note)
        assertTrue(SeasonGuide.seasonNow(11, 30.3).note!!.contains("South"))
        assertTrue(SeasonGuide.seasonNow(11, 45.7).note!!.contains("North"))
        assertEquals(Season.SPAWN, SeasonGuide.estimateStage(5, 38.6))
        assertEquals(Season.POST_SPAWN, SeasonGuide.estimateStage(5, 30.0)) // South runs ahead
        assertEquals(Season.PRE_SPAWN, SeasonGuide.estimateStage(5, 46.0)) // North runs behind
        assertEquals(Season.WINTER, SeasonGuide.estimateStage(12, 38.6))
    }

    // --- Weather ---------------------------------------------------------

    @Test
    fun pressureTrendThresholds() {
        assertEquals(PressureTrend.FALLING_PREFRONTAL, WeatherMath.classifyPressureTrend(1015.0, 1014.0))
        assertEquals(PressureTrend.RISING_POSTFRONTAL, WeatherMath.classifyPressureTrend(1014.0, 1015.0))
        assertEquals(PressureTrend.STEADY_HIGH, WeatherMath.classifyPressureTrend(1016.0, 1016.5))
        assertEquals(PressureTrend.STEADY_LOW, WeatherMath.classifyPressureTrend(1008.0, 1008.4))
        assertEquals("NW", WeatherMath.compass(315))
        assertEquals("N", WeatherMath.compass(350))
        assertEquals(30.08, WeatherMath.hpaToInHg(1018.6), 0.001)
    }

    @Test
    fun openMeteoParse() {
        val r = OpenMeteo.parse(fixture("open_meteo_stl.json"))!!
        assertEquals(WeatherSource.OPEN_METEO, r.source)
        assertEquals(47, r.airTempF)
        assertEquals(10, r.windMph)
        assertEquals("NW", r.windFrom)
        assertEquals(Sky.PARTLY, r.sky)
        assertEquals(1018.6, r.pressureHpa!!, 0.001)
        // 18:45 now vs the 16:00 reading (1017.0): +1.6 hPa
        assertEquals(PressureTrend.RISING_POSTFRONTAL, r.pressureTrend)
        // Mean of the 7 full days before today: 323 / 7 = 46.1
        assertEquals(46, r.waterTempEstimateF)
    }

    @Test
    fun openMeteoMissingValuesStayNull() {
        val r = OpenMeteo.parse("""{"current":{"time":"2026-11-27T18:45","temperature_2m":50}}""")!!
        assertEquals(50, r.airTempF)
        assertNull(r.pressureHpa)
        assertNull(r.pressureTrend)
        assertNull(r.windMph)
        assertNull(r.sky)
        assertNull(r.waterTempEstimateF)
    }

    @Test
    fun nwsRealObservations_gapMeansNoTrend() {
        // Real KCPS observations: the newest is 17:53Z; there's no reading
        // 2.5–4 h earlier (gap from 10:53Z to 15:53Z), so no trend is claimed.
        val r = Nws.parseObservations(fixture("nws_kcps_observations_2026-12-03.json"), "St. Louis Downtown Airport")!!
        assertEquals(WeatherSource.NWS, r.source)
        assertEquals(62, r.airTempF) // 16.7 °C
        assertEquals(9, r.windMph) // 14.76 km/h
        assertEquals("SE", r.windFrom)
        assertEquals(Sky.SUNNY, r.sky) // "Clear"
        assertEquals(1016.3, r.pressureHpa!!, 0.001)
        assertNull(r.pressureTrend)
    }

    @Test
    fun nwsComparesLikeWithLike_NC_D4() {
        // Now: sea-level 1016.0 and station 990.0. Earlier (3 h): station 991.5 only.
        // Mixing would compare 991.5 → 1016.0 and invent a steep "rising".
        val json = """{"features":[
          {"properties":{"timestamp":"2026-12-03T18:00:00+00:00","textDescription":"","temperature":{"value":10},
            "windSpeed":{"value":null},"windDirection":{"value":null},
            "barometricPressure":{"value":99000},"seaLevelPressure":{"value":101600}}},
          {"properties":{"timestamp":"2026-12-03T15:00:00+00:00","textDescription":"Cloudy","temperature":{"value":9},
            "windSpeed":{"value":5},"windDirection":{"value":90},
            "barometricPressure":{"value":99150},"seaLevelPressure":{"value":null}}}]}"""
        val r = Nws.parseObservations(json)!!
        assertEquals(PressureTrend.FALLING_PREFRONTAL, r.pressureTrend) // station 991.5 → 990.0
        assertNull(r.sky) // blank description is not "sunny"
        assertNull(r.windMph) // missing wind is not 0
    }

    @Test
    fun serviceRetriesThenFallsBackToNws() {
        val calls = mutableListOf<String>()
        val http = HttpGet { url, _ ->
            calls += url
            when {
                url.contains("open-meteo") -> throw java.io.IOException("429")
                url.contains("/points/") -> fixture("nws_points_stl.json")
                url.endsWith("/stations") -> fixture("nws_stations_stl.json")
                url.contains("/observations") -> fixture("nws_kcps_observations_2026-12-03.json")
                else -> error(url)
            }
        }
        val slept = mutableListOf<Long>()
        val result = WeatherService(http) { slept += it }.fetch(38.627, -90.1994)
        assertTrue(result is WeatherResult.Ok)
        val reading = (result as WeatherResult.Ok).reading
        assertEquals(WeatherSource.NWS, reading.source)
        assertEquals("St. Louis Downtown Airport", reading.stationName)
        assertEquals(2, calls.count { it.contains("open-meteo") })
        assertEquals(listOf(1500L), slept)
        assertEquals("https://api.weather.gov/stations/KCPS/observations?limit=8", calls.last())
    }

    @Test
    fun serviceReportsFailureWithoutInventingWeather() {
        val result = WeatherService(HttpGet { _, _ -> throw java.io.IOException("offline") }) {}.fetch(38.6, -90.2)
        assertTrue(result is WeatherResult.Failed)
    }

    @Test
    fun openMeteoUrlAsksForWhatParseReads() {
        val url = OpenMeteo.url(38.627, -90.1994)
        assertTrue(url.contains("latitude=38.6270&longitude=-90.1994"))
        assertTrue(url.contains("timezone=GMT"))
        assertNotNull(Nws.stationsUrl(fixture("nws_points_stl.json")))
    }
}
