package com.fishintuition.core.conditions

import com.fishintuition.core.model.PressureTrend
import com.squareup.moshi.Moshi
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

enum class Sky(val label: String) {
    SUNNY("Sunny"), PARTLY("Partly cloudy"), OVERCAST("Overcast"), RAINY("Rain or snow")
}

enum class WeatherSource(val label: String) {
    OPEN_METEO("Open-Meteo"),
    NWS("National Weather Service")
}

/**
 * One weather reading. Anything the service didn't send is null: nothing is
 * filled in with a default.
 */
data class WeatherReading(
    val source: WeatherSource,
    /** When the reading was taken (epoch ms), if the service says. */
    val observedAtMs: Long?,
    val airTempF: Int?,
    val windMph: Int?,
    /** Direction the wind blows *from*, in degrees. */
    val windFromDeg: Int?,
    val sky: Sky?,
    /** Sea-level pressure in hPa. */
    val pressureHpa: Double?,
    /** Null when there was no earlier reading of the same kind to compare. */
    val pressureTrend: PressureTrend?,
    /**
     * Rough shallow-water estimate from the last 7 days' average air
     * temperature. Never a measurement; only Open-Meteo provides the history.
     */
    val waterTempEstimateF: Int? = null,
    /** NWS station the reading came from, e.g. "St. Louis, Lambert Airport". */
    val stationName: String? = null
) {
    val pressureInHg: Double? get() = pressureHpa?.let { WeatherMath.hpaToInHg(it) }
    val windFrom: String? get() = windFromDeg?.let { WeatherMath.compass(it) }
}

object WeatherMath {
    /** `earlier` → `later` in hPa: a 1 hPa drop is falling, a 1 hPa rise is rising. */
    fun classifyPressureTrend(earlierHpa: Double, laterHpa: Double): PressureTrend {
        val delta = ((laterHpa - earlierHpa) * 10).roundToInt() / 10.0
        return when {
            delta <= -1.0 -> PressureTrend.FALLING_PREFRONTAL
            delta >= 1.0 -> PressureTrend.RISING_POSTFRONTAL
            laterHpa >= 1013.0 -> PressureTrend.STEADY_HIGH
            else -> PressureTrend.STEADY_LOW
        }
    }

    /** WMO weather code + cloud cover → sky. */
    fun skyFrom(code: Int?, cloudPct: Double?): Sky? = when {
        code != null && code >= 51 -> Sky.RAINY
        code == 45 || code == 48 -> Sky.OVERCAST
        cloudPct == null -> null
        cloudPct >= 80 -> Sky.OVERCAST
        cloudPct >= 30 -> Sky.PARTLY
        else -> Sky.SUNNY
    }

    /** NWS plain-text description → sky. Blank text gives null, not "sunny". */
    fun skyFromText(text: String?): Sky? {
        val t = text?.lowercase()?.trim().orEmpty()
        if (t.isEmpty()) return null
        return when {
            Regex("rain|drizzle|shower|storm|snow|sleet").containsMatchIn(t) -> Sky.RAINY
            Regex("overcast|cloudy|fog").containsMatchIn(t) && !Regex("partly|mostly clear").containsMatchIn(t) -> Sky.OVERCAST
            Regex("partly|mostly cloudy|scattered|broken").containsMatchIn(t) -> Sky.PARTLY
            Regex("clear|sunny|fair").containsMatchIn(t) -> Sky.SUNNY
            else -> null
        }
    }

    fun compass(deg: Int): String {
        val dirs = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        return dirs[(((deg % 360) + 360) % 360 + 22) / 45 % 8]
    }

    fun hpaToInHg(hpa: Double): Double = (hpa * 0.0295299830714 * 100).roundToInt() / 100.0

    /** Shallow water roughly follows the past week's average air temperature; it can't go below freezing. */
    fun waterEstimateFromAir(weekMeanAirF: Double): Int = maxOf(33, weekMeanAirF.roundToInt())

    internal fun cToF(c: Double) = c * 9 / 5 + 32
}

private val moshi = Moshi.Builder().build()
private val anyAdapter = moshi.adapter(Any::class.java)

@Suppress("UNCHECKED_CAST")
private fun parseJson(json: String): Map<String, Any?>? = try {
    anyAdapter.fromJson(json) as? Map<String, Any?>
} catch (e: Exception) {
    null
}

@Suppress("UNCHECKED_CAST")
private fun Map<String, Any?>.obj(key: String) = this[key] as? Map<String, Any?>
private fun Map<String, Any?>.num(key: String) = (this[key] as? Number)?.toDouble()
@Suppress("UNCHECKED_CAST")
private fun Map<String, Any?>.list(key: String) = this[key] as? List<Any?>

private fun parseUtc(pattern: String, s: String?): Long? {
    if (s == null) return null
    return try {
        SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(s)?.time
    } catch (e: Exception) {
        null
    }
}

private const val HOUR_MS = 3_600_000L
private fun inTrendWindow(nowMs: Long, thenMs: Long) = nowMs - thenMs in (25 * HOUR_MS / 10)..(4 * HOUR_MS)

/** Open-Meteo (free, no key, worldwide). Times are requested in GMT. */
object OpenMeteo {
    fun url(lat: Double, lon: Double): String =
        "https://api.open-meteo.com/v1/forecast?latitude=${"%.4f".format(Locale.US, lat)}&longitude=${"%.4f".format(Locale.US, lon)}" +
            "&current=temperature_2m,cloud_cover,wind_speed_10m,wind_direction_10m,weather_code,pressure_msl" +
            "&hourly=pressure_msl&past_hours=4&forecast_hours=1" +
            "&daily=temperature_2m_mean&past_days=7&forecast_days=1" +
            "&temperature_unit=fahrenheit&wind_speed_unit=mph&timezone=GMT"

    fun parse(json: String): WeatherReading? {
        val root = parseJson(json) ?: return null
        val cur = root.obj("current") ?: return null
        val nowMs = parseUtc("yyyy-MM-dd'T'HH:mm", cur["time"] as? String)
        val pressure = cur.num("pressure_msl")

        var earlier: Double? = null
        val hourly = root.obj("hourly")
        val times = hourly?.list("time").orEmpty()
        val values = hourly?.list("pressure_msl").orEmpty()
        if (nowMs != null) {
            times.forEachIndexed { i, t ->
                val tMs = parseUtc("yyyy-MM-dd'T'HH:mm", t as? String) ?: return@forEachIndexed
                val v = (values.getOrNull(i) as? Number)?.toDouble() ?: return@forEachIndexed
                if (inTrendWindow(nowMs, tMs)) earlier = v
            }
        }

        // Past 7 full days (today, the last entry, is incomplete and skipped).
        val means = root.obj("daily")?.list("temperature_2m_mean").orEmpty().mapNotNull { (it as? Number)?.toDouble() }
        val week = if (means.size >= 8) means.dropLast(1).takeLast(7) else emptyList()
        val waterEstimate = if (week.size == 7) WeatherMath.waterEstimateFromAir(week.average()) else null

        return WeatherReading(
            source = WeatherSource.OPEN_METEO,
            observedAtMs = nowMs,
            airTempF = cur.num("temperature_2m")?.roundToInt(),
            windMph = cur.num("wind_speed_10m")?.roundToInt(),
            windFromDeg = cur.num("wind_direction_10m")?.roundToInt(),
            sky = WeatherMath.skyFrom(cur.num("weather_code")?.roundToInt(), cur.num("cloud_cover")),
            pressureHpa = pressure,
            pressureTrend = earlier?.let { e -> pressure?.let { WeatherMath.classifyPressureTrend(e, it) } },
            waterTempEstimateF = waterEstimate
        )
    }
}

/** U.S. National Weather Service (free, no key, U.S. only): nearest station's observations. */
object Nws {
    fun pointsUrl(lat: Double, lon: Double) =
        "https://api.weather.gov/points/${"%.4f".format(Locale.US, lat)},${"%.4f".format(Locale.US, lon)}"

    fun stationsUrl(pointsJson: String): String? =
        parseJson(pointsJson)?.obj("properties")?.get("observationStations") as? String

    /** First (nearest) station: its URL and name. */
    fun firstStation(stationsJson: String): Pair<String, String?>? {
        val f = parseJson(stationsJson)?.list("features")?.firstOrNull() as? Map<*, *> ?: return null
        val id = f["id"] as? String ?: return null
        val name = (f["properties"] as? Map<*, *>)?.get("name") as? String
        return id to name
    }

    fun observationsUrl(stationUrl: String) = "$stationUrl/observations?limit=8"

    fun parseObservations(json: String, stationName: String? = null): WeatherReading? {
        @Suppress("UNCHECKED_CAST")
        val list = parseJson(json)?.list("features").orEmpty()
            .mapNotNull { (it as? Map<String, Any?>)?.obj("properties") }
            .filter { it.obj("temperature")?.num("value") != null }
        val now = list.firstOrNull() ?: return null
        val nowMs = parseUtc("yyyy-MM-dd'T'HH:mm:ssXXX", now["timestamp"] as? String)
        val sea = { p: Map<String, Any?> -> p.obj("seaLevelPressure")?.num("value") }
        val station = { p: Map<String, Any?> -> p.obj("barometricPressure")?.num("value") }

        // Compare like with like: sea-level with sea-level, or station with
        // station. NovaCast mixed the two, which can invent a trend (NC-D4).
        fun earlierOf(kind: (Map<String, Any?>) -> Double?): Double? = if (nowMs == null) null else list.drop(1).firstOrNull { p ->
            val t = parseUtc("yyyy-MM-dd'T'HH:mm:ssXXX", p["timestamp"] as? String)
            t != null && inTrendWindow(nowMs, t) && kind(p) != null
        }?.let(kind)

        val nowSea = sea(now)
        val nowStation = station(now)
        val trend = when {
            nowSea != null && earlierOf(sea) != null -> WeatherMath.classifyPressureTrend(earlierOf(sea)!! / 100, nowSea / 100)
            nowStation != null && earlierOf(station) != null -> {
                // Steady high/low needs sea-level pressure; station pressure only tells the direction.
                val t = WeatherMath.classifyPressureTrend(earlierOf(station)!! / 100, nowStation / 100)
                if (t == PressureTrend.FALLING_PREFRONTAL || t == PressureTrend.RISING_POSTFRONTAL || nowSea != null) t else null
            }
            else -> null
        }

        return WeatherReading(
            source = WeatherSource.NWS,
            observedAtMs = nowMs,
            airTempF = now.obj("temperature")?.num("value")?.let { WeatherMath.cToF(it).roundToInt() },
            windMph = now.obj("windSpeed")?.num("value")?.let { (it * 0.621371).roundToInt() },
            windFromDeg = now.obj("windDirection")?.num("value")?.roundToInt(),
            sky = WeatherMath.skyFromText(now["textDescription"] as? String),
            pressureHpa = nowSea?.let { it / 100 },
            pressureTrend = trend,
            stationName = stationName
        )
    }
}

/** A plain HTTP GET. Returns the body, or throws on any failure (timeout, non-2xx). */
fun interface HttpGet {
    fun get(url: String, headers: Map<String, String>): String
}

sealed class WeatherResult {
    data class Ok(val reading: WeatherReading) : WeatherResult()
    data class Failed(val message: String) : WeatherResult()
}

/**
 * Open-Meteo first (one retry after 1.5 s), then the National Weather Service.
 * Blocking: call it off the main thread.
 */
class WeatherService(
    private val http: HttpGet,
    private val sleep: (Long) -> Unit = { Thread.sleep(it) }
) {
    private val nwsHeaders = mapOf("Accept" to "application/geo+json", "User-Agent" to "FishINtuition Android app")

    fun fetch(lat: Double, lon: Double): WeatherResult {
        for (attempt in 0..1) {
            try {
                val r = OpenMeteo.parse(http.get(OpenMeteo.url(lat, lon), emptyMap()))
                if (r != null && r.airTempF != null) return WeatherResult.Ok(r)
            } catch (e: Exception) {
                // fall through to retry / backup
            }
            if (attempt == 0) sleep(1500)
        }
        return try {
            val stations = Nws.stationsUrl(http.get(Nws.pointsUrl(lat, lon), nwsHeaders))
                ?: return WeatherResult.Failed("Weather unavailable for this spot.")
            val station = Nws.firstStation(http.get(stations, nwsHeaders))
                ?: return WeatherResult.Failed("No weather station nearby.")
            val r = Nws.parseObservations(http.get(Nws.observationsUrl(station.first), nwsHeaders), station.second)
            if (r != null) WeatherResult.Ok(r) else WeatherResult.Failed("Weather unavailable for this spot.")
        } catch (e: Exception) {
            WeatherResult.Failed("Couldn't reach the weather services. Check your signal and try again.")
        }
    }
}
