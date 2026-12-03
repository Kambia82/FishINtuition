package com.fishintuition.core.conditions

import com.fishintuition.core.model.TimeOfDay
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.sin

/** Sunrise and sunset for one day at one place (epoch milliseconds). */
data class SunTimes(
    val sunriseMs: Long?,
    val sunsetMs: Long?,
    val solarNoonMs: Long,
    /** Above the Arctic/Antarctic circles the sun can stay up or down all day. */
    val polar: Polar? = null
) {
    enum class Polar { SUN_UP_ALL_DAY, SUN_DOWN_ALL_DAY }
}

enum class MoonPhaseName(val label: String, val tip: String) {
    NEW("New moon", "New moon: traditionally one of the strongest feeding periods. Dark nights; dawn and dusk matter most."),
    WAXING_CRESCENT("Waxing crescent", "Waxing crescent: an average moon. Focus on dawn and dusk."),
    FIRST_QUARTER("First quarter", "First quarter: an average moon. Fish structure at dawn and dusk."),
    WAXING_GIBBOUS("Waxing gibbous", "Waxing gibbous: building toward the full moon. Evenings can be good."),
    FULL("Full moon", "Full moon: traditionally a strong feeding period, including at night."),
    WANING_GIBBOUS("Waning gibbous", "Waning gibbous: still bright nights. Early morning can be good."),
    LAST_QUARTER("Last quarter", "Last quarter: an average moon. Focus on dawn and dusk."),
    WANING_CRESCENT("Waning crescent", "Waning crescent: an average moon, heading toward a strong new moon.")
}

data class MoonInfo(
    /** Days since the last new moon (0 to ~29.5). */
    val ageDays: Double,
    /** Lit fraction of the disc, 0 to 1. */
    val illumination: Double,
    val phase: MoonPhaseName,
    /** Within 2 days of a new or full moon: the traditional "strong" periods. */
    val strong: Boolean
)

/** The day's time-of-day slots, built around the real sunrise and sunset. */
data class DaySlots(
    val sun: SunTimes?,
    /** True when no location was known and the position is a rough guess. */
    val approximate: Boolean,
    /** [start, end) in epoch ms for each slot. NIGHT runs from evening's end to the next dawn. */
    val ranges: Map<TimeOfDay, LongRange>
) {
    /** Which slot a moment falls in. */
    fun slotAt(ms: Long): TimeOfDay {
        for (slot in listOf(TimeOfDay.DAWN, TimeOfDay.MORNING, TimeOfDay.MIDDAY, TimeOfDay.AFTERNOON, TimeOfDay.DUSK)) {
            val r = ranges.getValue(slot)
            if (ms >= r.first && ms < r.last) return slot
        }
        return TimeOfDay.NIGHT
    }
}

/**
 * Sun and moon from the standard astronomical formulas (the same ones the
 * SunCalc library uses). Ported from NovaCast `lib/astro.ts`. Accurate to a
 * couple of minutes against published tables; no network needed.
 */
object Astro {
    private const val RAD = PI / 180
    private const val DAY_MS = 86_400_000.0
    private const val J1970 = 2440588.0
    private const val J2000 = 2451545.0
    private const val J0 = 0.0009
    private val OBLIQUITY = RAD * 23.4397
    private val H0 = RAD * -0.833
    const val SYNODIC_DAYS = 29.530588853

    /** A known new moon: 2000-01-06 18:14 UTC. */
    private const val KNOWN_NEW_MOON_MS = 947_182_440_000L

    private fun toDays(ms: Long) = ms / DAY_MS - 0.5 + J1970 - J2000
    private fun fromJulian(j: Double) = round((j + 0.5 - J1970) * DAY_MS).toLong()

    /** Sun times for the calendar date [year]-[month]-[day] in [zone] at ([lat], [lon]). */
    fun sunTimes(year: Int, month: Int, day: Int, lat: Double, lon: Double, zone: TimeZone): SunTimes {
        val noonLocal = Calendar.getInstance(zone).apply {
            clear(); set(year, month - 1, day, 12, 0, 0)
        }.timeInMillis
        val lw = RAD * -lon
        val phi = RAD * lat
        val d = toDays(noonLocal)
        val n = round(d - J0 - lw / (2 * PI))
        val ds = J0 + lw / (2 * PI) + n
        val m = RAD * (357.5291 + 0.98560028 * ds)
        val c = RAD * (1.9148 * sin(m) + 0.02 * sin(2 * m) + 0.0003 * sin(3 * m))
        val l = m + c + RAD * 102.9372 + PI
        val dec = asin(sin(OBLIQUITY) * sin(l))
        val jNoon = J2000 + ds + 0.0053 * sin(m) - 0.0069 * sin(2 * l)
        val cosW = (sin(H0) - sin(phi) * sin(dec)) / (cos(phi) * cos(dec))
        if (cosW < -1) return SunTimes(null, null, fromJulian(jNoon), SunTimes.Polar.SUN_UP_ALL_DAY)
        if (cosW > 1) return SunTimes(null, null, fromJulian(jNoon), SunTimes.Polar.SUN_DOWN_ALL_DAY)
        val w = acos(cosW)
        val a = J0 + (w + lw) / (2 * PI) + n
        val jSet = J2000 + a + 0.0053 * sin(m) - 0.0069 * sin(2 * l)
        val jRise = jNoon - (jSet - jNoon)
        return SunTimes(fromJulian(jRise), fromJulian(jSet), fromJulian(jNoon))
    }

    fun sunTimes(atMs: Long, lat: Double, lon: Double, zone: TimeZone): SunTimes {
        val cal = Calendar.getInstance(zone).apply { timeInMillis = atMs }
        return sunTimes(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH), lat, lon, zone)
    }

    fun moon(atMs: Long): MoonInfo {
        val days = (atMs - KNOWN_NEW_MOON_MS) / DAY_MS
        val age = days - floor(days / SYNODIC_DAYS) * SYNODIC_DAYS
        val f = age / SYNODIC_DAYS
        val illumination = (1 - cos(2 * PI * f)) / 2
        val strong = age < 2 || age > SYNODIC_DAYS - 2 || abs(age - SYNODIC_DAYS / 2) < 2
        val phase = when {
            f < 0.0339 || f >= 0.9661 -> MoonPhaseName.NEW
            f < 0.2161 -> MoonPhaseName.WAXING_CRESCENT
            f < 0.2839 -> MoonPhaseName.FIRST_QUARTER
            f < 0.4661 -> MoonPhaseName.WAXING_GIBBOUS
            f < 0.5339 -> MoonPhaseName.FULL
            f < 0.7161 -> MoonPhaseName.WANING_GIBBOUS
            f < 0.7839 -> MoonPhaseName.LAST_QUARTER
            else -> MoonPhaseName.WANING_CRESCENT
        }
        return MoonInfo(age, illumination, phase, strong)
    }

    /**
     * Slots for the day containing [atMs]. With no position, uses a rough one:
     * mid-US latitude and the longitude of the time zone's *standard* offset.
     * (NovaCast used the offset including daylight saving, which put the
     * guess 15° too far east all summer: NC-D5.) Marked approximate.
     */
    fun daySlots(atMs: Long, lat: Double?, lon: Double?, zone: TimeZone): DaySlots {
        val approximate = lat == null || lon == null
        val pLat = lat ?: 38.5
        val pLon = lon ?: (zone.rawOffset / 3_600_000.0 * 15.0)
        val sun = sunTimes(atMs, pLat, pLon, zone)
        fun at(h: Int, m: Int = 0) = Calendar.getInstance(zone).apply {
            timeInMillis = atMs; set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val hour = 3_600_000L
        val sunrise = sun.sunriseMs ?: at(6, 30)
        val sunset = sun.sunsetMs ?: at(18, 30)
        val dawn = (sunrise - hour)..(sunrise + hour)
        val dusk = (sunset - hour)..(sunset + hour)
        val morningEnd = at(11).let { if (it > dawn.last) it else dawn.last + hour }
        val morning = dawn.last..morningEnd
        val middayEnd = at(15).let { if (it > morning.last) it else morning.last + hour }
        val midday = morning.last..middayEnd
        val afternoon = midday.last..maxOf(dusk.first, midday.last)
        val night = dusk.last..(dawn.first + 24 * hour)
        return DaySlots(
            sun = sun,
            approximate = approximate,
            ranges = mapOf(
                TimeOfDay.DAWN to dawn, TimeOfDay.MORNING to morning, TimeOfDay.MIDDAY to midday,
                TimeOfDay.AFTERNOON to afternoon, TimeOfDay.DUSK to dusk, TimeOfDay.NIGHT to night
            )
        )
    }
}
