package com.fishintuition.app.ui.screens

import android.content.Intent
import android.graphics.PointF
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.fishintuition.app.data.db.SavedSpot
import com.fishintuition.app.ui.ReconUi
import com.fishintuition.app.ui.SearchArea
import com.fishintuition.app.ui.components.rememberLocationAction
import com.fishintuition.app.ui.map.MapLook
import com.fishintuition.app.ui.map.MapStyles
import com.fishintuition.app.ui.theme.*
import com.fishintuition.core.water.AccessInfo
import com.fishintuition.core.water.AccessLevel
import com.fishintuition.core.water.FoundWater
import com.fishintuition.core.water.LatLng
import com.fishintuition.core.water.NameSource
import com.fishintuition.core.water.ReconList
import com.fishintuition.core.water.WaterSource
import com.fishintuition.core.water.WaterWords
import com.google.gson.JsonObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.gestures.MoveGestureDetector
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.*
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

/** Pin colors by public access. Blue = not known (not "private"). */
private val PinOpen = Color(0xFF2E9E4F)
private val PinLimited = Color(0xFFE0B21A)
private val PinClosed = Color(0xFFD0453A)
private val PinUnknown = Color(0xFF2F7FD8)
private val Selected = Color(0xFFFFB020)

private fun pinColor(a: AccessInfo?): Color = when (a?.level) {
    AccessLevel.OPEN -> PinOpen
    AccessLevel.LIMITED -> PinLimited
    AccessLevel.CLOSED -> PinClosed
    null -> PinUnknown
}

private fun hex(c: Color) = String.format("#%06X", 0xFFFFFF and c.toArgb())

/**
 * Recon: real lakes, ponds, rivers and creeks around the angler on a
 * satellite-first map, Fishbrain-style (pins colored by public land, filter
 * chips, layers button, pull-up list, a card for the tapped water).
 */
@Composable
fun ReconMapScreen(
    recon: ReconUi,
    searchArea: SearchArea?,
    origin: LatLng?,
    savedSpots: List<SavedSpot>,
    locating: Boolean,
    locationMessage: String?,
    hasLocationPermission: () -> Boolean,
    onUseMyLocation: () -> Unit,
    onSearchPlace: (String) -> Unit,
    onRetry: () -> Unit,
    onSelect: (String?) -> Unit,
    onPick: (LatLng) -> Unit,
    onOpenSpot: (SavedSpot) -> Unit,
    onSave: (FoundWater) -> Unit,
    onRemoveSpot: (String) -> Unit,
    onSetNote: (String, String) -> Unit,
    directionsUrl: (FoundWater) -> String,
    onFishHere: (FoundWater) -> Unit,
    onGamePlan: (FoundWater) -> Unit,
    onViewportChanged: (LatLng, LatLng) -> Unit,
    onAddCustomWater: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val useMyLocation = rememberLocationAction(hasLocationPermission, onUseMyLocation)
    var look by remember { mutableStateOf(MapLook.SATELLITE) }
    var showLayers by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(ReconList.Filter.ALL) }
    var query by remember { mutableStateOf("") }
    var sheetOpen by remember { mutableStateOf(false) }
    var showSmall by remember { mutableStateOf(false) }

    val savedIds = remember(savedSpots) { savedSpots.map { it.id }.toSet() }
    val all = recon.search?.waters.orEmpty().map { w -> recon.streets[w.id]?.let { w.copy(streetLabel = it) } ?: w }
    val shown = all.filter { ReconList.matches(it, filter, recon.access[it.id]?.level, it.id in savedIds, query) }
    val selected = recon.selected

    Box(modifier.fillMaxSize().background(NcBg)) {
        ReconMap(
            look = look,
            waters = shown,
            access = recon.access,
            selected = selected,
            origin = origin,
            fixAccuracyM = searchArea?.fix?.accuracyM,
            searchKey = recon.search?.at,
            onTap = { id -> onSelect(id) },
            onLongPress = onPick,
            onViewportChanged = onViewportChanged
        )

        // ---- Top: search + chips ----
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(10.dp)) {
            PlaceBar(searchArea, onSearchPlace, useMyLocation, locating)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(ReconList.Filter.entries.toList()) { f ->
                    val on = f == filter
                    Text(
                        f.label,
                        color = if (on) NcBg else TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (on) NcLime else Color(0xE6132529))
                            .clickable { filter = f; onSelect(null) }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                            .testTag("chip-${f.name}")
                    )
                }
            }
            locationMessage?.let {
                Spacer(Modifier.height(6.dp))
                Bubble(it)
            }
            if (searchArea?.fix?.accuracyM?.let { it > 150 } == true) {
                Spacer(Modifier.height(6.dp))
                Bubble("Your phone's location is rough right now (about ${searchArea.fix.accuracyM.toInt()} m). Long-press the map where you really are.")
            }
        }

        // ---- Right: layers ----
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 10.dp), horizontalAlignment = Alignment.End) {
            RoundButton(Icons.Default.Layers, "Map look") { showLayers = !showLayers }
            if (showLayers) {
                Spacer(Modifier.height(6.dp))
                Column(Modifier.clip(RoundedCornerShape(12.dp)).background(NcCardElevated).padding(6.dp)) {
                    MapLook.entries.forEach { l ->
                        Text(
                            l.label,
                            color = if (l == look) NcLime else TextPrimary,
                            fontWeight = if (l == look) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.clickable { look = l; showLayers = false }.padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            RoundButton(Icons.Default.MyLocation, "Use my location") { useMyLocation() }
            Spacer(Modifier.height(10.dp))
            RoundButton(Icons.Default.Add, "Add a water") { onAddCustomWater() }
        }

        // ---- Bottom: card or list ----
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            when {
                searchArea == null && selected == null -> StartCard(useMyLocation, savedSpots, onOpenSpot)
                selected != null -> WaterCard(
                    w = selected,
                    access = recon.access[selected.id],
                    checked = recon.access.containsKey(selected.id),
                    osmPending = selected.id in recon.osmPending,
                    origin = origin,
                    saved = savedSpots.firstOrNull { it.id == selected.id },
                    onClose = { onSelect(null) },
                    onDirections = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(directionsUrl(selected)))) },
                    onPhotos = {
                        val q = if (selected.hasRealName) Uri.encode(selected.displayName)
                        else "${selected.center.lat},${selected.center.lon}"
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=$q")))
                    },
                    onSave = { onSave(selected) },
                    onRemove = { onRemoveSpot(selected.id) },
                    onNote = { onSetNote(selected.id, it) },
                    onFishHere = { onFishHere(selected) },
                    onGamePlan = { onGamePlan(selected) }
                )
                else -> ListSheet(
                    open = sheetOpen,
                    onToggle = { sheetOpen = !sheetOpen },
                    recon = recon,
                    shown = shown,
                    origin = origin,
                    savedSpots = savedSpots,
                    showSmall = showSmall,
                    onShowSmall = { showSmall = true },
                    query = query,
                    onQuery = { query = it },
                    filter = filter,
                    onClearFilter = { filter = ReconList.Filter.ALL; query = "" },
                    onRetry = onRetry,
                    onSelect = { onSelect(it); sheetOpen = false },
                    onOpenSpot = { onOpenSpot(it); sheetOpen = false }
                )
            }
        }
    }
}

// =====================================================================
// The MapLibre map
// =====================================================================

@Composable
private fun ReconMap(
    look: MapLook,
    waters: List<FoundWater>,
    access: Map<String, AccessInfo?>,
    selected: FoundWater?,
    origin: LatLng?,
    fixAccuracyM: Float?,
    searchKey: LatLng?,
    onTap: (String?) -> Unit,
    onLongPress: (LatLng) -> Unit,
    onViewportChanged: (LatLng, LatLng) -> Unit
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context).apply { onCreate(null) }
    }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val tap by rememberUpdatedState(onTap)
    val longPress by rememberUpdatedState(onLongPress)
    val viewportChanged by rememberUpdatedState(onViewportChanged)

    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        onDispose {
            lifecycle.removeObserver(obs)
            mapView.onPause(); mapView.onStop(); mapView.onDestroy()
        }
    }

    LaunchedEffect(Unit) {
        mapView.getMapAsync { m ->
            m.uiSettings.isRotateGesturesEnabled = false
            m.uiSettings.isCompassEnabled = false
            m.uiSettings.setAttributionMargins(16, 0, 0, 16)
            m.cameraPosition = org.maplibre.android.camera.CameraPosition.Builder()
                .target(org.maplibre.android.geometry.LatLng(39.5, -98.35)).zoom(3.4).build()
            m.addOnMapClickListener { ll ->
                val p: PointF = m.projection.toScreenLocation(ll)
                val box = android.graphics.RectF(p.x - 24, p.y - 24, p.x + 24, p.y + 24)
                val hits = m.queryRenderedFeatures(box, "pins", "lines", "fills")
                val id = hits.firstNotNullOfOrNull { it.getStringProperty("id") }
                tap(id)
                true
            }
            m.addOnMapLongClickListener { ll -> longPress(LatLng(ll.latitude, ll.longitude)); true }
            m.addOnMoveListener(object : MapLibreMap.OnMoveListener {
                override fun onMoveBegin(detector: MoveGestureDetector) = Unit
                override fun onMove(detector: MoveGestureDetector) = Unit
                override fun onMoveEnd(detector: MoveGestureDetector) {
                    val bounds = m.projection.visibleRegion.latLngBounds
                    viewportChanged(
                        LatLng(bounds.southWest.latitude, bounds.southWest.longitude),
                        LatLng(bounds.northEast.latitude, bounds.northEast.longitude)
                    )
                }
            })
            map = m
        }
    }

    // Load the look; then add our own layers on top.
    LaunchedEffect(map, look) {
        val m = map ?: return@LaunchedEffect
        style = null
        val json = MapStyles.json(look)
        m.setStyle(Style.Builder().fromJson(json)) { s -> installLayers(s); style = s }
    }

    // Data.
    LaunchedEffect(style, waters, access, selected, origin, fixAccuracyM) {
        val s = style ?: return@LaunchedEffect
        val selId = selected?.id
        val fills = mutableListOf<Feature>()
        val lines = mutableListOf<Feature>()
        val pins = mutableListOf<Feature>()
        val withSel = if (selected != null && waters.none { it.id == selId }) waters + selected else waters
        withSel.forEachIndexed { i, w ->
            val props = JsonObject().apply {
                addProperty("id", w.id)
                addProperty("sel", w.id == selId)
                addProperty("color", hex(if (w.id == selId) Selected else pinColor(access[w.id])))
                if (w.hasRealName && (i < 40 || w.id == selId)) addProperty("label", w.displayName)
            }
            w.rings.forEach { r ->
                fills += Feature.fromGeometry(Polygon.fromLngLats(listOf(r.map { Point.fromLngLat(it.lon, it.lat) })), props)
            }
            w.lines.forEach { l ->
                lines += Feature.fromGeometry(LineString.fromLngLats(l.map { Point.fromLngLat(it.lon, it.lat) }), props)
            }
            // Pins for the nearest 25 (and the tapped one), like the web app.
            if (i < 25 || w.id == selId) {
                val at = if (w.kind.isStream && origin != null) w.shoreTarget(origin) else w.center
                pins += Feature.fromGeometry(Point.fromLngLat(at.lon, at.lat), props)
            }
        }
        (s.getSource("fills") as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(fills))
        (s.getSource("lines") as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(lines))
        (s.getSource("pins") as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(pins))
        val me = origin?.let {
            listOf(Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat), JsonObject().apply { addProperty("acc", (fixAccuracyM ?: 0f).toDouble()) }))
        }.orEmpty()
        (s.getSource("me") as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(me))
    }

    // Camera: a new search frames you + the 3 nearest; a tap frames you + that water.
    LaunchedEffect(map, origin, selected?.id) {
        val m = map ?: return@LaunchedEffect
        val pts = mutableListOf<LatLng>()
        origin?.let { pts += it }
        if (selected != null) {
            pts += selected.rings.flatten() + selected.lines.flatten()
            if (selected.rings.isEmpty() && selected.lines.isEmpty()) pts += selected.center
        } else {
            searchKey?.let { pts += it }
            waters.filterNot { it.kind.isStream }.take(3).forEach { pts += it.rings.flatten().ifEmpty { listOf(it.center) } }
        }
        if (pts.isEmpty()) return@LaunchedEffect
        if (pts.size == 1 || pts.all { it == pts[0] }) {
            m.easeCamera(CameraUpdateFactory.newLatLngZoom(org.maplibre.android.geometry.LatLng(pts[0].lat, pts[0].lon), 14.0), 600)
        } else {
            val b = LatLngBounds.Builder()
            pts.forEach { b.include(org.maplibre.android.geometry.LatLng(it.lat, it.lon)) }
            runCatching { m.easeCamera(CameraUpdateFactory.newLatLngBounds(b.build(), 120, 260, 120, 520), 600) }
        }
    }

    AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize().testTag("recon-map"))
}

private fun installLayers(s: Style) {
    s.addSource(GeoJsonSource("fills"))
    s.addSource(GeoJsonSource("lines"))
    s.addSource(GeoJsonSource("pins"))
    s.addSource(GeoJsonSource("me"))
    s.addLayer(FillLayer("fills", "fills").withProperties(
        fillColor(get("color")),
        fillOpacity(switchCase(get("sel"), literal(0.35f), literal(0.12f)))
    ))
    s.addLayer(LineLayer("outlines", "fills").withProperties(
        lineColor(switchCase(get("sel"), literal(hex(Selected)), literal("#7FD3FF"))),
        lineWidth(switchCase(get("sel"), literal(3f), literal(1.6f)))
    ))
    s.addLayer(LineLayer("lines", "lines").withProperties(
        lineColor(switchCase(get("sel"), literal(hex(Selected)), literal("#4FB4FF"))),
        lineWidth(switchCase(get("sel"), literal(5f), literal(3f))),
        lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)
    ))
    s.addLayer(CircleLayer("me-acc", "me").withProperties(
        circleColor("#4285F4"), circleOpacity(0.15f),
        circleRadius(interpolate(exponential(2f), zoom(), stop(10, 2f), stop(18, 120f)))
    ))
    s.addLayer(CircleLayer("me", "me").withProperties(
        circleColor("#4285F4"), circleRadius(7f), circleStrokeColor("#FFFFFF"), circleStrokeWidth(2.5f)
    ))
    s.addLayer(CircleLayer("pins", "pins").withProperties(
        circleColor(get("color")),
        circleRadius(switchCase(get("sel"), literal(13f), literal(10f))),
        circleStrokeColor("#FFFFFF"), circleStrokeWidth(2.5f)
    ))
    s.addLayer(SymbolLayer("pin-labels", "pins").withFilter(has("label")).withProperties(
        textField(get("label")),
        textFont(arrayOf(MapStyles.FONT)),
        textSize(12f),
        textColor("#FFFFFF"), textHaloColor("#000000"), textHaloWidth(1.6f),
        textOffset(arrayOf(0f, 1.5f)), textAnchor(Property.TEXT_ANCHOR_TOP),
        textOptional(true), textMaxWidth(9f)
    ))
}

// =====================================================================
// Overlays
// =====================================================================

@Composable
private fun PlaceBar(searchArea: SearchArea?, onSearch: (String) -> Unit, useMyLocation: () -> Unit, locating: Boolean) {
    var text by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(NcCard).border(1.dp, NcBorder, RoundedCornerShape(28.dp))
            .padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Search, null, tint = TextSecondary)
        TextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text(searchArea?.anchor?.label?.let { "Near $it · search a town, ZIP or lake" } ?: "Search a town, ZIP or lake", maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (text.isNotBlank()) { onSearch(text.trim()); focus.clearFocus() } }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary
            ),
            modifier = Modifier.weight(1f).testTag("place-search")
        )
        if (locating) CircularProgressIndicator(Modifier.size(22.dp).padding(2.dp), color = NcLime, strokeWidth = 2.dp)
        else IconButton(onClick = useMyLocation) { Icon(Icons.Default.MyLocation, "Use my location", tint = NcLime) }
    }
}

@Composable
private fun Bubble(text: String) {
    Text(text, color = TextPrimary, fontSize = 13.sp,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xE6132529)).padding(horizontal = 12.dp, vertical = 8.dp))
}

@Composable
private fun RoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(46.dp).clip(CircleShape).background(NcCard).border(1.dp, NcBorder, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, label, tint = TextPrimary) }
}

@Composable
private fun SheetSurface(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(NcCard)
            .navigationBarsPadding().padding(16.dp).animateContentSize(),
        content = content
    )
}

@Composable
private fun StartCard(useMyLocation: () -> Unit, spots: List<SavedSpot>, onOpenSpot: (SavedSpot) -> Unit) {
    SheetSurface {
        Text("Find water near you", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text("Lakes, ponds, rivers and creeks from USGS maps, with public land marked. Or search a town above, or long-press the map on any water.",
            color = TextSecondary, fontSize = 14.sp)
        Spacer(Modifier.height(12.dp))
        Button(onClick = useMyLocation, colors = ButtonDefaults.buttonColors(containerColor = NcLime, contentColor = NcBg),
            modifier = Modifier.fillMaxWidth().testTag("use-location")) {
            Icon(Icons.Default.MyLocation, null); Spacer(Modifier.width(8.dp)); Text("Use my location", fontWeight = FontWeight.Bold)
        }
        if (spots.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text("My spots", color = NcLime, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            spots.take(5).forEach { s -> SpotRow(s, null, onOpenSpot) }
        }
    }
}

@Composable
private fun SpotRow(s: SavedSpot, origin: LatLng?, onOpen: (SavedSpot) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onOpen(s) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Star, null, tint = Selected, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(s.name, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (s.note.isNotBlank()) Text(s.note, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        origin?.let { Text(WaterWords.distance(com.fishintuition.core.water.Geo.miles(it, LatLng(s.lat, s.lon))), color = TextSecondary, fontSize = 13.sp) }
    }
}

@Composable
private fun Legend() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(PinOpen to "Public", PinLimited to "Limited", PinClosed to "Closed", PinUnknown to "Not known").forEach { (c, t) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(c)); Spacer(Modifier.width(4.dp))
                Text(t, color = TextSecondary, fontSize = 11.sp)
            }
        }
    }
    Text("Posted signs always win.", color = TextMuted, fontSize = 11.sp)
}

@Composable
private fun ListSheet(
    open: Boolean,
    onToggle: () -> Unit,
    recon: ReconUi,
    shown: List<FoundWater>,
    origin: LatLng?,
    savedSpots: List<SavedSpot>,
    showSmall: Boolean,
    onShowSmall: () -> Unit,
    query: String,
    onQuery: (String) -> Unit,
    filter: ReconList.Filter,
    onClearFilter: () -> Unit,
    onRetry: () -> Unit,
    onSelect: (String) -> Unit,
    onOpenSpot: (SavedSpot) -> Unit
) {
    SheetSurface {
        Box(Modifier.fillMaxWidth().clickable(onClick = onToggle), contentAlignment = Alignment.Center) {
            Box(Modifier.width(40.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(NcBorder))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().clickable(onClick = onToggle), verticalAlignment = Alignment.CenterVertically) {
            val title = when {
                recon.loading -> "Finding water near you…"
                recon.error != null -> "Couldn't load water"
                else -> "${shown.size} water${if (shown.size == 1) "" else "s"}" + (recon.search?.let { " within ~15 mi" } ?: "")
            }
            if (recon.loading) { CircularProgressIndicator(Modifier.size(18.dp), color = NcLime, strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }
            Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f).testTag("water-count"))
            Icon(if (open) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp, if (open) "Show map" else "Show list", tint = TextSecondary)
        }
        if (recon.loading) Text("USGS maps can take up to 30 seconds on a slow day.", color = TextSecondary, fontSize = 12.sp)
        recon.error?.let {
            Text(it, color = TextSecondary, fontSize = 13.sp)
            TextButton(onClick = onRetry) { Text("Try again", color = NcLime) }
        }
        recon.search?.notes?.forEach { Text(it, color = TextSecondary, fontSize = 12.sp) }
        Spacer(Modifier.height(4.dp))
        Legend()
        if (filter != ReconList.Filter.ALL || query.isNotBlank()) {
            TextButton(onClick = onClearFilter, contentPadding = PaddingValues(0.dp)) { Text("Clear filters", color = NcLime, fontSize = 13.sp) }
        }
        if (open) {
            OutlinedTextField(
                value = query, onValueChange = onQuery, singleLine = true,
                placeholder = { Text("Filter by name", fontSize = 14.sp) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary)
            )
            val (small, main) = shown.partition { ReconList.isSmallUnnamed(it) }
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                if (savedSpots.isNotEmpty() && filter != ReconList.Filter.SAVED) {
                    item { Text("My spots", color = NcLime, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
                    items(savedSpots.take(5), key = { "spot-" + it.id }) { SpotRow(it, origin, onOpenSpot) }
                    item { HorizontalDivider(color = NcBorder, modifier = Modifier.padding(vertical = 6.dp)) }
                }
                items(main, key = { it.id }) { w -> WaterRow(w, recon.access[w.id], origin, onSelect) }
                if (small.isNotEmpty()) {
                    if (showSmall) items(small, key = { it.id }) { w -> WaterRow(w, recon.access[w.id], origin, onSelect) }
                    else item {
                        TextButton(onClick = onShowSmall) { Text("Show ${small.size} small ponds (under an acre, no name)", color = NcLime, fontSize = 13.sp) }
                    }
                }
                if (shown.isEmpty() && !recon.loading && recon.search != null) item {
                    Text("Nothing matches. Clear the filters, or long-press the map on a lake that's missing.", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 10.dp))
                }
            }
        }
    }
}

@Composable
private fun WaterRow(w: FoundWater, access: AccessInfo?, origin: LatLng?, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onSelect(w.id) }.padding(vertical = 9.dp).testTag("water-row"), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(pinColor(access)))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(w.displayName, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (w.hasRealName) FontWeight.SemiBold else FontWeight.Normal)
            Text(WaterWords.size(w), color = TextSecondary, fontSize = 12.sp, maxLines = 1)
        }
        origin?.let { Text(WaterWords.distance(w.milesFrom(it)), color = TextSecondary, fontSize = 13.sp) }
    }
}

@Composable
private fun WaterCard(
    w: FoundWater,
    access: AccessInfo?,
    checked: Boolean,
    osmPending: Boolean,
    origin: LatLng?,
    saved: SavedSpot?,
    onClose: () -> Unit,
    onDirections: () -> Unit,
    onPhotos: () -> Unit,
    onSave: () -> Unit,
    onRemove: () -> Unit,
    onNote: (String) -> Unit,
    onFishHere: () -> Unit,
    onGamePlan: () -> Unit
) {
    SheetSurface {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(w.displayName, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("water-name"))
                val nameNote = when (w.nameSource) {
                    NameSource.OSM -> "Name from OpenStreetMap"
                    NameSource.CURATED -> "From the FishINtuition list"
                    NameSource.NONE, NameSource.STREET -> if (w.hasRealName) null else "No official name; labeled by the nearest street"
                    NameSource.OFFICIAL -> null
                }
                nameNote?.let { Text(it, color = TextMuted, fontSize = 12.sp) }
            }
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Close", tint = TextSecondary) }
        }
        val dist = origin?.let { " · ${WaterWords.distance(w.milesFrom(it))} away" } ?: ""
        Text(WaterWords.size(w) + dist, color = TextSecondary, fontSize = 14.sp)
        Text(
            if (w.source == WaterSource.PICKED) "Picked on the map (no outline)" else "Outline: ${w.source.label}",
            color = TextMuted, fontSize = 12.sp
        )
        w.curated?.let { c ->
            if (c.species.isNotEmpty()) Text("On file: ${c.species.joinToString()}", color = TextPrimary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            c.specialRegs?.takeIf { it.isNotBlank() }?.let { Text("Special rules: $it", color = PinLimited, fontSize = 13.sp) }
        }

        // ---- Can I fish here? ----
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(NcBg).padding(12.dp).testTag("access-box")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(pinColor(access)))
                Spacer(Modifier.width(8.dp))
                Text(access?.level?.label ?: "Public access not known", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Spacer(Modifier.height(4.dp))
            when {
                !checked -> Text("Checking public land…", color = TextSecondary, fontSize = 13.sp)
                access == null -> Text("Couldn't check public land right now. Check signs before fishing.", color = TextSecondary, fontSize = 13.sp)
                else -> {
                    Text(access.summary(), color = TextSecondary, fontSize = 13.sp)
                    if (access.nearbyPublic.isNotEmpty())
                        Text("Public land within about half a mile (not necessarily this water): ${access.nearbyPublic.take(3).joinToString()}", color = TextSecondary, fontSize = 12.sp)
                    if (access.facilities.isNotEmpty())
                        Text("Nearby: ${access.facilities.take(5).joinToString()}", color = TextSecondary, fontSize = 12.sp)
                }
            }
            if (osmPending) Text("Also checking OpenStreetMap for piers and ramps…", color = TextMuted, fontSize = 12.sp)
            Text("Sources: ${(access?.sources ?: listOf("USGS PAD-US")).joinToString()}. Community and government maps, not property lines. Posted signs always win.",
                color = TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
        }

        // ---- Actions ----
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onDirections, modifier = Modifier.weight(1f).testTag("directions"),
                colors = ButtonDefaults.buttonColors(containerColor = NcLime, contentColor = NcBg)) {
                Icon(Icons.Default.Directions, null); Spacer(Modifier.width(6.dp)); Text("Directions", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(onClick = if (saved != null) onRemove else onSave, modifier = Modifier.testTag("save-spot")) {
                Icon(if (saved != null) Icons.Default.Star else Icons.Default.StarBorder, null, tint = Selected)
                Spacer(Modifier.width(6.dp)); Text(if (saved != null) "Saved" else "Save", color = TextPrimary)
            }
        }
        Text("Directions go to the nearest bank, not the middle of the lake.", color = TextMuted, fontSize = 11.sp)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onFishHere, modifier = Modifier.weight(1f).testTag("fish-here")) { Text("Fish here", color = TextPrimary) }
            OutlinedButton(onClick = onGamePlan, modifier = Modifier.weight(1f)) { Text("Game plan", color = TextPrimary) }
        }
        TextButton(onClick = onPhotos, contentPadding = PaddingValues(0.dp)) { Text("See photos & reviews on Google Maps", color = NcLime, fontSize = 13.sp) }
        if (saved != null) {
            var note by remember(saved.id) { mutableStateOf(saved.note) }
            OutlinedTextField(
                value = note, onValueChange = { note = it; onNote(it) }, singleLine = true,
                label = { Text("Note (only on this phone)") },
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary)
            )
        }
    }
}
