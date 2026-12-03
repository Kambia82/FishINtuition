package com.fishintuition.core.model

enum class PressureTrend(val label: String, val shortDesc: String) {
    FALLING_PREFRONTAL("Falling (Pre-Frontal)", "Aggressive feeding window — fish actively chasing forage before storm/front."),
    RISING_POSTFRONTAL("Rising (Post-Frontal)", "Lockjaw / bluebird skies — fish push deep into thickest shade and cover. Finesse required."),
    STEADY_HIGH("Steady High (30.15+ inHg)", "Stable but cautious bite. Target secondary structure and edge shadows."),
    STEADY_LOW("Steady Low (<29.85 inHg)", "Extended overcast or drizzle. Fish roam freely outside heavy cover.")
}

enum class WaterClarity(val label: String, val visibility: String) {
    CRYSTAL_CLEAR("Crystal Clear", "Visibility 6+ ft — requires natural translucent patterns and light line."),
    STAINED("Stained / Green Tint", "Visibility 2 to 4 ft — optimal compromise; high-action lures and pearlescent finishes."),
    MURKY("Murky / Off-Color", "Visibility 1 to 2 ft — needs contrast (dark silhouette or chartreuse) and vibration."),
    MUDDY("Muddy / Blown Out", "Visibility < 1 ft — relies strictly on sound, heavy thump, scent, and pitch-black profile.")
}

enum class TimeOfDay(val label: String) {
    DAWN("Dawn / First Light"),
    MORNING("Morning (7 AM - 11 AM)"),
    MIDDAY("Midday (11 AM - 3 PM)"),
    AFTERNOON("Afternoon (3 PM - 6 PM)"),
    DUSK("Dusk / Golden Hour"),
    NIGHT("Night / Twilight");

    companion object {
        /**
         * Rough time-of-day slot from the phone's clock. Clock hours only:
         * real sunrise and sunset for the angler's location come later, so
         * "dawn" and "dusk" here are approximate.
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

/**
 * What the app actually knows about today's conditions.
 *
 * Every value is either something the angler entered, or `null` (not set).
 * Nothing here is a default dressed up as a measurement: there is no weather
 * service, moon or solunar calculation behind it yet. Time of day starts from
 * the phone's clock, and the angler can change it.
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
    val skyCover: String? = null
) {
    /** True when the angler hasn't entered any water or weather values yet. */
    val nothingSet: Boolean
        get() = waterTempF == null && airTempF == null && barometerInHg == null &&
            pressureTrend == null && waterClarity == null && season == null &&
            windSpeedMph == null && skyCover == null
}

/** Shared wording for a value the app doesn't have. */
const val NOT_SET = "Not set"
