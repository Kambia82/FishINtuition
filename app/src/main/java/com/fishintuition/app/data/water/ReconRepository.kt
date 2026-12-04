package com.fishintuition.app.data.water

import android.content.Context
import android.location.Geocoder
import com.fishintuition.app.data.weather.OkHttpGet
import com.fishintuition.core.water.AccessInfo
import com.fishintuition.core.water.FoundWater
import com.fishintuition.core.water.Geo
import com.fishintuition.core.water.LatLng
import com.fishintuition.core.water.Naming
import com.fishintuition.core.water.NearbyWater
import com.fishintuition.core.water.Osm
import com.fishintuition.core.water.PadUs
import com.fishintuition.core.water.ReconList
import com.fishintuition.core.water.WaterKind
import com.fishintuition.core.water.ViewportSearchPlanner
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.GeoPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume

/** What one search found, plus plain notes about anything that couldn't load. */
data class WaterSearch(
    val at: LatLng,
    val waters: List<FoundWater>,
    /** e.g. "Rivers and creeks couldn't load." Empty when everything answered. */
    val notes: List<String>,
    /** True when the main search failed and the list came from the OpenStreetMap backup. */
    val fromBackup: Boolean
)

sealed class SearchOutcome {
    data class Found(val search: WaterSearch) : SearchOutcome()
    /** Both the server and the backup failed: no water is shown rather than made up. */
    data class Failed(val message: String) : SearchOutcome()
}

/**
 * Finds real water near a point:
 *  - lakes and ponds from FishINtuition's server (USGS), else OpenStreetMap directly,
 *  - rivers and creeks from the server (USGS),
 *  - names for unnamed water from the FishINtuition list (Firestore) and OpenStreetMap.
 * Public land is checked per water with USGS PAD-US, plus OpenStreetMap for piers and ramps.
 */
class ReconRepository(private val context: Context) {
    private val slow = OkHttpGet(timeoutSeconds = 45)
    private val quick = OkHttpGet(timeoutSeconds = 15)

    private data class Cached(val at: LatLng, val time: Long, val search: WaterSearch)
    private val cache = mutableListOf<Cached>()
    private val accessCache = HashMap<String, AccessInfo>()
    private var curatedCache: List<Naming.Curated>? = null

    private fun get(http: OkHttpGet, url: String): String? = try { http.get(url, emptyMap()) } catch (e: Exception) { null }

    /**
     * Searches a visible map rectangle using a bounded set of overlapping point searches.
     * Partial service failures do not discard successful samples.
     */
    suspend fun searchViewport(
        southwest: LatLng,
        northeast: LatLng,
        force: Boolean = false
    ): SearchOutcome = coroutineScope {
        val center = LatLng(
            (southwest.lat + northeast.lat) / 2.0,
            (southwest.lon + northeast.lon) / 2.0
        )
        val samples = ViewportSearchPlanner.centers(southwest, northeast)
        val outcomes = samples.map { point -> async { search(point, force) } }.map { it.await() }
        val found = outcomes.filterIsInstance<SearchOutcome.Found>().map { it.search }
        if (found.isEmpty()) {
            return@coroutineScope outcomes.filterIsInstance<SearchOutcome.Failed>().firstOrNull()
                ?: SearchOutcome.Failed("No water results were returned for this map area.")
        }
        val waters = ReconList.dedupe(found.flatMap { it.waters })
            .sortedBy { Geo.miles(center, it.center) }
        SearchOutcome.Found(
            WaterSearch(
                at = center,
                waters = waters,
                notes = found.flatMap { it.notes }.distinct(),
                fromBackup = found.any { it.fromBackup }
            )
        )
    }

    suspend fun search(at: LatLng, force: Boolean = false): SearchOutcome = withContext(Dispatchers.IO) {
        if (!force) {
            cache.firstOrNull { Geo.miles(it.at, at) < 0.6 && System.currentTimeMillis() - it.time < 30 * 60_000 }
                ?.let { return@withContext SearchOutcome.Found(it.search) }
        }
        coroutineScope {
            val lakesJob = async { get(slow, NearbyWater.lakesUrl(at))?.let(NearbyWater::parseLakes) }
            val streamsJob = async { get(slow, NearbyWater.streamsUrl(at))?.let(NearbyWater::parseStreams) }
            val curatedJob = async { curated() }
            val namesJob = async { osmNames(at) }

            val notes = mutableListOf<String>()
            var fromBackup = false
            var lakes = lakesJob.await()
            if (lakes == null) {
                lakes = overpass(Osm.watersQuery(at))?.let { Osm.parseWaters(it, at) }
                fromBackup = lakes != null
            }
            val streams = streamsJob.await()
            if (lakes == null && streams == null) {
                return@coroutineScope SearchOutcome.Failed(
                    "Couldn't reach the water map services. Check your signal and try again. The USGS service is sometimes slow; a second try often works."
                )
            }
            if (lakes == null) notes += "Lakes and ponds couldn't load. Try again in a minute."
            if (streams == null) notes += "Rivers and creeks couldn't load."
            if (fromBackup) notes += "The USGS search was busy, so lakes and ponds come from OpenStreetMap for now."

            val named = Naming.apply(ReconList.dedupe(lakes.orEmpty()), curatedJob.await(), namesJob.await())
            val all = (named + streams.orEmpty()).sortedBy { it.milesFrom(at) }
            val result = WaterSearch(at, all, notes, fromBackup)
            if (lakes != null) {
                cache.removeAll { Geo.miles(it.at, at) < 0.6 }
                cache += Cached(at, System.currentTimeMillis(), result)
                if (cache.size > 6) cache.removeAt(0)
            }
            SearchOutcome.Found(result)
        }
    }

    /** OpenStreetMap, server first, then up to three public Overpass servers. */
    private fun overpass(query: String): String? {
        val q = URLEncoder.encode(query, "UTF-8")
        for (server in Osm.OVERPASS_SERVERS) {
            get(quick, "$server?data=$q")?.let { if (it.trimStart().startsWith("{")) return it }
        }
        return null
    }

    private fun osmNames(at: LatLng): List<Osm.NamedPoint> =
        (get(quick, NearbyWater.osmUrl("names", at))?.let(Osm::parseNames)
            ?: overpass(Osm.namesQuery(at))?.let(Osm::parseNames)).orEmpty()

    /** The FishINtuition list in Firestore. Empty until Firebase is set up for the app. */
    private suspend fun curated(): List<Naming.Curated> {
        curatedCache?.let { return it }
        if (FirebaseApp.getApps(context).isEmpty()) return emptyList()
        val list = withTimeoutOrNull(10_000) {
            suspendCancellableCoroutine<List<Naming.Curated>?> { cont ->
                FirebaseFirestore.getInstance().collection("waters").get()
                    .addOnSuccessListener { snap ->
                        cont.resume(snap.documents.mapNotNull { d ->
                            val name = d.getString("name") ?: return@mapNotNull null
                            val gp = d.get("coordinates") as? GeoPoint ?: return@mapNotNull null
                            @Suppress("UNCHECKED_CAST")
                            Naming.Curated(name, LatLng(gp.latitude, gp.longitude),
                                (d.get("species") as? List<String>).orEmpty(), d.getString("specialRegs"))
                        })
                    }
                    .addOnFailureListener { cont.resume(null) }
            }
        }
        if (list != null) curatedCache = list
        return list.orEmpty()
    }

    /** USGS PAD-US: public land at the water, and within ~half a mile. Null if the service failed. */
    suspend fun publicLand(w: FoundWater): AccessInfo? = withContext(Dispatchers.IO) {
        accessCache[w.id]?.let { return@withContext it }
        val point = w.center
        val at = get(quick, PadUs.url(point, PadUs.radiusFor(w.acres)))?.let(PadUs::parse) ?: return@withContext null
        val near = get(quick, PadUs.url(point, 800))?.let(PadUs::parse).orEmpty()
        val atNames = at.map { it.name.lowercase() }.toSet()
        val nearby = near.filter { it.name.lowercase() !in atNames && it.level != com.fishintuition.core.water.AccessLevel.CLOSED }
            .map { "${it.name} (${it.kind.lowercase()})" }.distinct().take(3)
        AccessInfo(at, nearbyPublic = nearby).also { accessCache[w.id] = it }
    }

    /** OpenStreetMap parks, piers and boat ramps at a water. Slow and sometimes down; null then. */
    suspend fun osmAccess(w: FoundWater): AccessInfo? = withContext(Dispatchers.IO) {
        val r = minOf(2500, maxOf(250, kotlin.math.sqrt(maxOf(w.acres ?: 1.0, 1.0) * 4047).toInt()))
        (get(quick, NearbyWater.osmUrl("access", w.center, r)) ?: overpass(Osm.accessQuery(w.center, r)))
            ?.let(Osm::parseAccess)
    }

    /** "off Durango Ct, Fenton" from the phone's own address lookup, for unnamed water. */
    @Suppress("DEPRECATION")
    suspend fun streetLabel(at: LatLng): String? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext null
        try {
            val a = Geocoder(context, Locale.US).getFromLocation(at.lat, at.lon, 1)?.firstOrNull() ?: return@withContext null
            val street = a.thoroughfare
            val town = a.locality ?: a.subLocality
            when {
                street != null && town != null -> "off $street, $town"
                street != null -> "off $street"
                town != null -> "near $town"
                else -> null
            }
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        /** A spot picked on the map, for water the databases don't have. */
        fun picked(at: LatLng) = FoundWater(
            id = "pick:${"%.5f".format(Locale.US, at.lat)},${"%.5f".format(Locale.US, at.lon)}",
            kind = WaterKind.POND,
            center = at,
            source = com.fishintuition.core.water.WaterSource.PICKED
        )
    }
}
