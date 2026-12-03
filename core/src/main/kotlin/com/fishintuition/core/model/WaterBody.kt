package com.fishintuition.core.model

enum class WaterCategory(val label: String) {
    URBAN_POND("Pond"),
    RESERVOIR("Lake or reservoir"),
    NATURAL_LAKE("Natural lake"),
    RIVER("River"),
    COASTAL_ESTUARY("Coastal Bay / Inshore Estuary"),
    MOUNTAIN_STREAM("Creek or stream")
}

/** Where a water's record came from. Only real sources: no "verified" claim the app can't back up. */
enum class DataSourceOrigin(val label: String, val badgeColorHex: Long) {
    STARTER_LIST("FishINtuition list (not verified)", 0xFF06B6D4),
    USER_CUSTOM_SPOT("Added by you", 0xFFA855F7),
    USGS("USGS water data", 0xFF0EA5E9),
    OPENSTREETMAP("OpenStreetMap", 0xFF7EBC6F),
    PICKED_ON_MAP("Picked on the map", 0xFFA855F7)
}

/**
 * Public-access status, from the USGS public-lands database (PAD-US) when the
 * water came from the map. "Public land" means the water sits inside mapped
 * public land; posted signs and local rules still win.
 */
enum class AccessStatus(val label: String, val badgeColorHex: Long) {
    VERIFIED_PUBLIC("On public land (USGS)", 0xFF22C55E),
    LIMITED_PUBLIC("Public land, limited access (USGS)", 0xFFEAB308),
    RESTRICTED_OR_PRIVATE("Closed or private (USGS)", 0xFFEF4444),
    UNKNOWN_ACCESS("Access not known: check posted signs", 0xFFF59E0B)
}

data class WaterBody(
    val id: String,
    val name: String,
    val location: String,
    val category: WaterCategory,
    val surfaceArea: String,
    /** Null when no one has checked the depth. */
    val maxDepthFt: Int? = null,
    val primarySpecies: List<String>,
    val structures: List<String>,
    val accessType: String,
    val description: String,
    /** Null for a water the angler added by name without a map position. */
    val lat: Double?,
    val lng: Double?,
    val isLocalNeighborhood: Boolean = false,
    val dataOrigin: DataSourceOrigin = DataSourceOrigin.STARTER_LIST,
    val accessStatus: AccessStatus = AccessStatus.UNKNOWN_ACCESS
)

object WaterCatalog {
    val presetWaters: List<WaterBody> = listOf(
        // St. Louis-area starter list carried over from the NovaCast web app.
        // Names and positions are real places; descriptions, sizes and access
        // have not been checked, so the source badge says "not verified".
        WaterBody(
            id = "busch_wildlife_lake33",
            name = "August A. Busch Lake 33",
            location = "St. Charles County, MO",
            category = WaterCategory.URBAN_POND,
            surfaceArea = "85 Acres",
            primarySpecies = listOf("largemouth_bass", "black_crappie", "bluegill", "channel_catfish"),
            structures = listOf("Brush Piles along Dam", "Cattail Shorelines", "Fishing Jetties", "Submerged Wood"),
            accessType = "100% Walkable Bank Fishing, ADA Pier & Boat Rental",
            description = "The premier public fishing complex in the region. Lake 33 is stocked heavily and boasts multiple rock casting jetties and timbered coves.",
            lat = 38.7180,
            lng = -90.7380,
            isLocalNeighborhood = true
        ),
        WaterBody(
            id = "creve_coeur_lake",
            name = "Creve Coeur Lake",
            location = "Maryland Heights, MO",
            category = WaterCategory.NATURAL_LAKE,
            surfaceArea = "320 Acres",
            primarySpecies = listOf("largemouth_bass", "channel_catfish", "black_crappie", "bluegill", "common_carp"),
            structures = listOf("Riprap Causeway", "Dripping Springs Outflow", "Sandy Shoreline Flats", "Sailboat Harbor Docks"),
            accessType = "Full Shoreline Perimeter Trail, Bank Fishing & Kayak Launches",
            description = "Historic oxbow lake with high bank accessibility. Excellent catfish after summer rain and bass along the riprap shores.",
            lat = 38.7144,
            lng = -90.4950,
            isLocalNeighborhood = true
        ),
        WaterBody(
            id = "simpson_lake",
            name = "Simpson Park Lake",
            location = "Valley Park / Fenton, MO",
            category = WaterCategory.URBAN_POND,
            surfaceArea = "72 Acres",
            primarySpecies = listOf("largemouth_bass", "channel_catfish", "bluegill"),
            structures = listOf("Meramec River Overflow Chute", "Cattail Pockets", "Pier Overhangs", "Lily Pad Corners"),
            accessType = "Paved Bank Perimeter & Concrete Fishing Docks",
            description = "Gentle neighborhood lake nestled along the Meramec River valley. High bank accessibility perfect for quick evening sessions with a spinnerbait or Senko.",
            lat = 38.5492,
            lng = -90.4851,
            isLocalNeighborhood = true
        ),
        WaterBody(
            id = "forest_park_lakes",
            name = "Forest Park Urban Waterway (Jefferson Lake)",
            location = "St. Louis City, MO",
            category = WaterCategory.URBAN_POND,
            surfaceArea = "12 Acres",
            primarySpecies = listOf("largemouth_bass", "channel_catfish", "rainbow_trout", "bluegill"),
            structures = listOf("Stone Bridges", "Fountain Aerators", "Concrete Wall Edges", "Overhanging Willow Trees"),
            accessType = "100% Paved Urban Bank Access",
            description = "Historic inner-city gem with dedicated trout stocking in winter and hungry bass/panfish in the spring.",
            lat = 38.6369,
            lng = -90.2870,
            isLocalNeighborhood = true
        )
    )
}
