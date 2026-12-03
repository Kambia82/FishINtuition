package com.fishintuition.core.model

enum class PressureTrend(val label: String, val shortDesc: String) {
    FALLING_PREFRONTAL("Falling (Pre-Frontal)", "Aggressive feeding window — fish actively chasing forage before storm/front."),
    RISING_POSTFRONTAL("Rising (Post-Frontal)", "Lockjaw / bluebird skies — fish push deep into thickest shade and cover. Finesse required."),
    STEADY_HIGH("Steady High (29.92+ inHg)", "Stable but cautious bite. Target secondary structure and edge shadows."),
    STEADY_LOW("Steady Low (under 29.92 inHg)", "Extended overcast or drizzle. Fish roam freely outside heavy cover.")
}

enum class WaterClarity(val label: String, val visibility: String) {
    CRYSTAL_CLEAR("Crystal Clear", "Visibility 6+ ft — requires natural translucent patterns and light line."),
    STAINED("Stained / Green Tint", "Visibility 2 to 4 ft — optimal compromise; high-action lures and pearlescent finishes."),
    MURKY("Murky / Off-Color", "Visibility 1 to 2 ft — needs contrast (dark silhouette or chartreuse) and vibration."),
    MUDDY("Muddy / Blown Out", "Visibility < 1 ft — relies strictly on sound, heavy thump, scent, and pitch-black profile.")
}

enum class TimeOfDay(val label: String) {
    DAWN("Dawn / First Light"),
    MORNING("Morning"),
    MIDDAY("Midday"),
    AFTERNOON("Afternoon"),
    DUSK("Dusk / Golden Hour"),
    NIGHT("Night / Twilight");

    companion object {
        /**
         * Rough slot from clock hours only. Used before the app knows where the
         * angler is; once it does, slots come from the real sunrise and sunset
         * (`Astro.daySlots`).
         */
        fun fromHour(hour: Int): TimeOfDay = when (hour) {
            in 5..6 -> DAWN
            in 7..10 -> MORNING
            in 11..14 -> MIDDAY
            in 15..17 -> AFTERNOON
            in 18..19 -> DUSK
            else -> NIGHT
        }

        fun fromClock(): TimeOfDay =
            fromHour(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY))
    }
}

enum class Season(val label: String) {
    EARLY_SPRING("Early Spring (Transitions)"),
    PRE_SPAWN("Pre-Spawn (Aggressive Staging)"),
    SPAWN("Spawn (Shallow Beds / Nesting)"),
    POST_SPAWN("Post-Spawn (Recovery & Feed)"),
    SUMMER("Summer (Thermoclines & Offshore)"),
    EARLY_FALL("Early Fall (Following Bait to Creeks)"),
    LATE_FALL("Late Fall (Wintering Holes)"),
    WINTER("Winter (Metabolic Slowdown / Deep)")
}

/** Where the water temperature came from. Never air temperature. */
enum class WaterTempSource(val label: String) {
    MEASURED("You entered it"),
    ESTIMATE("Estimate from the last 7 days of air temperature. A thermometer beats this.")
}

/**
 * What the app actually knows about today's conditions.
 *
 * Every value is either something the angler entered, something fetched
 * (with [weatherSource] saying from where), or `null` (not set). Nothing is a
 * default dressed up as a measurement.
 */
data class EnvironmentalConditions(
    val waterTempF: Int? = null,
    val airTempF: Int? = null,
    val barometerInHg: Double? = null,
    val pressureTrend: PressureTrend? = null,
    val waterClarity: WaterClarity? = null,
    val timeOfDay: TimeOfDay = TimeOfDay.fromClock(),
    val season: Season? = null,
    val windSpeedMph: Int? = null,
    val skyCover: String? = null,
    /** Compass direction the wind blows from, e.g. "NW". */
    val windFrom: String? = null,
    /** Set only when [waterTempF] is set. */
    val waterTempSource: WaterTempSource? = null,
    /** e.g. "Open-Meteo, 2:53 PM". Null when the angler typed the weather in. */
    val weatherSource: String? = null,
    /** True when [season] is the app's guess from the date and latitude. */
    val seasonIsEstimate: Boolean = false,
    /** True when [timeOfDay] comes from today's real sunrise and sunset. */
    val timeOfDayFromSun: Boolean = false
) {
    /** True when the angler hasn't entered any water or weather values yet. */
    val nothingSet: Boolean
        get() = waterTempF == null && airTempF == null && barometerInHg == null &&
            pressureTrend == null && waterClarity == null && season == null &&
            windSpeedMph == null && skyCover == null
}

/** Shared wording for a value the app doesn't have. */
const val NOT_SET = "Not set"
