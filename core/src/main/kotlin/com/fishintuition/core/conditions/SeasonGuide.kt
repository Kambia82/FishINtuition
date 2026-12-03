package com.fishintuition.core.conditions

import com.fishintuition.core.model.Season

/** What fish are doing this month, in plain words. */
data class SeasonNow(val title: String, val lines: List<String>, val note: String?)

/** The four calendar seasons by month, for anything that needs a coarse bucket. */
enum class BroadSeason { WINTER, SPRING, SUMMER, FALL }

/**
 * Season from the date and latitude. Ported from NovaCast `data/explain.ts`
 * (`seasonNow`), with the month ranges fixed: NovaCast's seasonal fallback
 * called April–June "spring" and so on, one month late (NC-D1).
 * Months here are 1–12.
 */
object SeasonGuide {
    private val SEASON: List<Pair<String, List<String>>> = listOf(
        "Winter" to listOf("Bass are deep and slow: crawl lures along the bottom.", "Crappie group up in deep brush.", "Many states stock trout in lakes now: a great time to try."),
        "Late winter" to listOf("Fish start moving up on warm, sunny afternoons.", "Crappie begin heading toward shallow brush.", "Trout are still stocked in many lakes."),
        "Early spring" to listOf("Water is warming: bass move shallow to get ready to spawn.", "Crappie spawn in shallow brush when water hits the 50s.", "Rivers can run high: fish slower, calmer edges."),
        "Spring" to listOf("Spawn time: bass and crappie are shallow and protective.", "One of the best times of year to catch fish from the bank.", "Bluegill start bedding in shallow, sandy spots."),
        "Late spring" to listOf("Bass are finishing the spawn and getting hungry.", "Bluegill are bedding: easy to find in the shallows.", "Topwater starts working early and late."),
        "Early summer" to listOf("Fish feed early and late; midday they go deeper.", "Topwater at dawn and dusk.", "Catfish are spawning and feeding well."),
        "Summer" to listOf("Fish early or late: midday heat pushes fish deep and into shade.", "Catfish bite well at night.", "Trout need cold water: high-mountain or spring-fed streams only."),
        "Late summer" to listOf("Still hot: early mornings are best.", "Fish hold on deeper edges and in shade.", "Bluegill are everywhere near cover: great for kids."),
        "Early fall" to listOf("Water cools and fish start feeding hard.", "Bass chase schools of baitfish: moving lures shine.", "A great month to fish all day."),
        "Fall" to listOf("Fall feed: bass and crappie are fattening up for winter.", "Follow the baitfish: shad-colored lures.", "Cooler days can be the best bite of the year."),
        "Late fall" to listOf("Bass are moving deeper and slowing down.", "Crappie are schooling in brush.", "Many lakes get stocked with trout as water turns cold."),
        "Winter" to listOf("Bass are deep and slow: crawl lures along the bottom.", "Crappie group up in deep brush.", "Stocked trout in many lakes: a good winter target.")
    )

    fun seasonNow(month: Int, lat: Double?): SeasonNow {
        val (title, lines) = SEASON[(month - 1).coerceIn(0, 11)]
        val note = when {
            lat == null -> null
            lat < 33 -> "You're in the South: seasons run a few weeks earlier, and winters are milder."
            lat > 44 -> "You're in the North: seasons run a few weeks later, and lakes may freeze."
            else -> null
        }
        return SeasonNow(title, lines, note)
    }

    /** March–May spring, June–August summer, September–November fall, December–February winter. */
    fun broad(month: Int): BroadSeason = when (month) {
        3, 4, 5 -> BroadSeason.SPRING
        6, 7, 8 -> BroadSeason.SUMMER
        9, 10, 11 -> BroadSeason.FALL
        else -> BroadSeason.WINTER
    }

    /**
     * A starting guess at the fish's seasonal stage. The South runs about a
     * month ahead and the North about a month behind. Always shown as an
     * estimate: the angler's own water decides.
     */
    fun estimateStage(month: Int, lat: Double?): Season {
        val shift = when {
            lat == null -> 0
            lat < 33 -> 1
            lat > 44 -> -1
            else -> 0
        }
        val m = ((month - 1 + shift) % 12 + 12) % 12 + 1
        return when (m) {
            12, 1, 2 -> Season.WINTER
            3 -> Season.EARLY_SPRING
            4 -> Season.PRE_SPAWN
            5 -> Season.SPAWN
            6 -> Season.POST_SPAWN
            7, 8 -> Season.SUMMER
            9, 10 -> Season.EARLY_FALL
            else -> Season.LATE_FALL
        }
    }
}
